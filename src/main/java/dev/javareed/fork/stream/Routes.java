package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;
import dev.javareed.fork.ChunkRequests;
import dev.javareed.fork.ChunkRequests.Source;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class Routes {
    private record Track(UUID world, int x, int z, int view, int heading) {}

    private static final class Route {
        final Track track;
        final double vx, vz;
        int sample;
        int expires;

        Route(Track track, double vx, double vz) {
            this.track = track;
            this.vx = vx;
            this.vz = vz;
        }

        ChunkPos next(World world, boolean crowded) {
            if (!crowded) return PathAhead.ahead(vx, vz, track.view(), sample++);
            var near = PathAhead.near(vx, vz, track.view());
            if (!world.isChunkLoaded(track.x() + near.x(), track.z() + near.z())) {
                sample = Integer.MAX_VALUE;
                return near;
            }
            return PathAhead.centre(vx, vz, track.view(), sample++);
        }
    }

    private record Ticket(Route route, ChunkPos pos) {
        boolean releaseIfExpired(RowTickets rows, int now) {
            if (now - route.expires < 0) return false;
            release(rows);
            return true;
        }

        void release(RowTickets rows) {
            World world = Bukkit.getWorld(route.track.world());
            if (world != null) rows.release(world, pos);
        }
    }

    private static final int MAX_TICKETS = 48;
    private final RowTickets rows;
    private final ArrayList<Ticket> tickets = new ArrayList<>();
    private final HashMap<UUID, Motion> motion = new HashMap<>();
    private final LinkedHashMap<UUID, Route> flights = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, Route> walks = new LinkedHashMap<>();
    private final RecentChunks recent = new RecentChunks();
    private final ChunkRequests requests;
    private final Streaming.Options options;
    private int tick, active, onFoot;

    Routes(Plugin plugin, ChunkRequests requests, Streaming.Options options) {
        rows = options.walking() ? RowTickets.open(plugin) : null;
        this.requests = requests;
        this.options = options;
    }

    private void watch(Player player) {
        UUID id = player.getUniqueId();
        boolean gliding = player.isGliding();
        boolean enabled =
                gliding ? options.flight() : options.walking() && !player.isInsideVehicle();
        if (!enabled || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
            forget(id);
            return;
        }
        Location pos = player.getLocation();
        Motion movement = motion.computeIfAbsent(id, key -> new Motion());
        boolean moving =
                gliding
                        ? movement.glide(pos.getX(), pos.getZ())
                        : movement.walk(pos.getX(), pos.getZ());
        if (!moving) {
            flights.remove(id);
            walks.remove(id);
            return;
        }
        int view = gliding ? player.getSendViewDistance() : player.getViewDistance();
        if (view <= 0) view = player.getWorld().getViewDistance();
        // paper loads two rows past the view distance
        if (!gliding) view += 2;
        track(id, pos, movement.vx(), movement.vz(), view, gliding);
    }

    void hint(UUID id, Location pos, double vx, double vz, int view) {
        if (vx * vx + vz * vz < .36 || !Double.isFinite(vx) || !Double.isFinite(vz)) {
            flights.remove(id);
            return;
        }
        track(id, pos, vx, vz, view, true);
    }

    private void track(UUID id, Location pos, double vx, double vz, int view, boolean gliding) {
        var routes = gliding ? flights : walks;
        (gliding ? walks : flights).remove(id);
        int resolution = gliding ? 32 : 8;
        var track =
                new Track(
                        pos.getWorld().getUID(),
                        pos.getBlockX() >> 4,
                        pos.getBlockZ() >> 4,
                        Math.clamp(view, 2, 64),
                        (int) Math.round(Math.atan2(vz, vx) * resolution / Math.PI));
        Route route = routes.get(id);
        if (route == null || !route.track.equals(track)) {
            if (route == null && routes.size() >= 1024) return;
            route = new Route(track, vx, vz);
            routes.put(id, route);
        }
        route.expires = tick + 10;
    }

    void forget(UUID id) {
        flights.remove(id);
        walks.remove(id);
        motion.remove(id);
    }

    void tick(int now, int limit) {
        tick = now;
        recent.tick(now);
        if (!tickets.isEmpty()) tickets.removeIf(ticket -> ticket.releaseIfExpired(rows, tick));
        if (limit == 0 && tickets.isEmpty()) return;
        if ((now & 3) == 0 && (options.flight() || options.walking())) {
            for (Player player : Bukkit.getOnlinePlayers()) watch(player);
        }
        dispatch(flights, limit, false);
        if (tickets.size() < MAX_TICKETS) dispatch(walks, limit, true);
    }

    // paper can unload the row before we get there
    private void keepLoaded(Route route, World world, ChunkPos pos) {
        if (tickets.size() >= MAX_TICKETS || tick - route.expires >= 0) return;
        if (rows == null || !world.isChunkLoaded(pos.x(), pos.z())) return;
        if (rows.hold(world, pos)) tickets.add(new Ticket(route, pos));
    }

    void close() {
        tickets.forEach(ticket -> ticket.release(rows));
        tickets.clear();
    }

    private void dispatch(LinkedHashMap<UUID, Route> routes, int limit, boolean walking) {
        if (routes.isEmpty()) return;
        routes.values().removeIf(route -> tick - route.expires >= 0);
        boolean crowded = !walking && routes.size() >= 8;
        int samples = walking ? 3 : options.depth() * (crowded ? 1 : 3);
        boolean generate = walking ? options.generateWalking() : options.generateFlight();
        int turns = Math.min(32, routes.size());
        while (turns-- > 0 && active < 8 && (!walking || onFoot < 2) && requests.canStart(limit)) {
            var entry = routes.pollFirstEntry();
            Route route = entry.getValue();
            routes.putLast(entry.getKey(), route);
            if (route.sample >= samples) continue;
            Track path = route.track;
            World world = Bukkit.getWorld(path.world());
            if (world == null) continue;
            ChunkPos offset = route.next(world, crowded);
            ChunkPos pos = new ChunkPos(path.x() + offset.x(), path.z() + offset.z());
            if (!recent.firstVisit(path.world(), pos, generate)) continue;
            if (!world.getWorldBorder()
                    .isInside(new Location(world, pos.x() * 16 + 8, 64, pos.z() * 16 + 8)))
                continue;

            active++;
            if (walking) onFoot++;
            requests.request(world, pos, Source.MOVEMENT, generate)
                    .whenComplete(
                            (loaded, error) -> {
                                active--;
                                if (walking) {
                                    onFoot--;
                                    if (Boolean.TRUE.equals(loaded)) keepLoaded(route, world, pos);
                                }
                            });
        }
    }
}
