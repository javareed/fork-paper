package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;
import dev.javareed.fork.ChunkRequests;
import dev.javareed.fork.ChunkRequests.Source;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

final class Flights {
  private record Track(UUID world, int x, int z, int view, int heading) {}

  private static final class Flight {
    final Track track;
    final double vx, vz;
    int sample;
    int expires;

    Flight(Track track, double vx, double vz) {
      this.track = track;
      this.vx = vx;
      this.vz = vz;
    }
  }

  private record Sample(double x, double z) {}

  private final HashMap<UUID, Sample> samples = new HashMap<>();
  private final LinkedHashMap<UUID, Flight> flights = new LinkedHashMap<>();
  private final RecentChunks recent = new RecentChunks();
  private final ChunkRequests requests;
  private final boolean generate;
  private final int depth;
  private int tick;
  private int active;

  Flights(ChunkRequests requests, boolean generate, int depth) {
    this.requests = requests;
    this.generate = generate;
    this.depth = depth;
  }

  void watch(Player player) {
    var id = player.getUniqueId();
    if (!player.isGliding() || player.isDead()) {
      forget(id);
      return;
    }
    var origin = player.getLocation();
    var last = samples.put(id, new Sample(origin.getX(), origin.getZ()));
    if (last == null) return;
    double vx = (origin.getX() - last.x()) / 4;
    double vz = (origin.getZ() - last.z()) / 4;
    if (vx * vx + vz * vz > 100) {
      flights.remove(id);
      return;
    }
    int view = player.getSendViewDistance();
    if (view <= 0) view = player.getWorld().getViewDistance();
    hint(id, origin, vx, vz, view);
  }

  void hint(UUID id, Location origin, double vx, double vz, int view) {
    if (vx * vx + vz * vz < .36 || !Double.isFinite(vx) || !Double.isFinite(vz)) {
      flights.remove(id);
      return;
    }
    var track =
        new Track(
            origin.getWorld().getUID(),
            origin.getBlockX() >> 4,
            origin.getBlockZ() >> 4,
            Math.clamp(view, 2, 64),
            (int) Math.round(Math.atan2(vz, vx) * 32 / Math.PI));
    var flight = flights.get(id);
    if (flight == null || !flight.track.equals(track)) {
      if (flight == null && flights.size() >= 1024) return;
      flight = new Flight(track, vx, vz);
      flights.put(id, flight);
    }
    flight.expires = tick + 10;
  }

  boolean busy() {
    return flights.size() >= 8;
  }

  void forget(UUID id) {
    flights.remove(id);
    samples.remove(id);
  }

  void tick(int now, int limit) {
    tick = now;
    recent.tick(now);
    // Expire stale hints even when this tick has no capacity to start a request.
    if (!flights.isEmpty()) flights.values().removeIf(flight -> now - flight.expires >= 0);
    boolean group = busy();
    int turns = Math.min(32, flights.size());
    while (turns-- > 0) {
      if (active >= 8 || !requests.canStart(limit)) break;
      var entry = flights.pollFirstEntry();
      var flight = entry.getValue();
      flights.putLast(entry.getKey(), flight);
      if (flight.sample >= (group ? depth : depth * 3)) continue;

      var path = flight.track;
      var world = Bukkit.getWorld(path.world());
      if (world == null) continue;
      ChunkPos offset;
      if (group) {
        // A missing column on the route matters more than the far edge of the view.
        var near = FlightPath.near(flight.vx, flight.vz, path.view());
        if (!world.isChunkLoaded(path.x() + near.x(), path.z() + near.z())) {
          offset = near;
          flight.sample = depth * 3;
        } else {
          offset = FlightPath.centre(flight.vx, flight.vz, path.view(), flight.sample++);
        }
      } else {
        offset = FlightPath.ahead(flight.vx, flight.vz, path.view(), flight.sample++);
      }
      var pos = new ChunkPos(path.x() + offset.x(), path.z() + offset.z());
      if (!recent.firstVisit(path.world(), pos)) continue;
      if (!world
          .getWorldBorder()
          .isInside(new Location(world, pos.x() * 16 + 8, 64, pos.z() * 16 + 8))) continue;
      if (world.isChunkLoaded(pos.x(), pos.z())) continue;
      active++;
      requests
          .request(world, pos, Source.FLIGHT, generate)
          .whenComplete((loaded, error) -> active--);
    }
  }
}
