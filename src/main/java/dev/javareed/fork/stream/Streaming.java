package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;
import dev.javareed.fork.ChunkRequests;
import dev.javareed.fork.ChunkRequests.Source;
import dev.javareed.fork.api.Fork;
import dev.javareed.fork.api.Status;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

public final class Streaming implements Fork, Listener, AutoCloseable {
    private static final class Destination {
        final UUID world;
        final int x, z, width, deadline;
        final CompletableFuture<Void> result = new CompletableFuture<>();
        int next, ready;

        Destination(Location location, int radius, int deadline) {
            world = location.getWorld().getUID();
            x = (location.getBlockX() >> 4) - radius;
            z = (location.getBlockZ() >> 4) - radius;
            width = radius * 2 + 1;
            this.deadline = deadline;
        }

        ChunkPos take() {
            int index = next++;
            return new ChunkPos(x + index % width, z + index / width);
        }

        void loaded(Boolean loaded, Throwable error) {
            if (error != null) result.completeExceptionally(error);
            else if (!loaded)
                result.completeExceptionally(new IllegalStateException("Chunk unavailable"));
            else if (++ready == width * width) result.complete(null);
        }
    }

    private final ArrayDeque<Destination> queue = new ArrayDeque<>();
    private final Set<Destination> waiting = new HashSet<>();
    private final ChunkRequests requests;

    public record Options(
            boolean flight,
            boolean generateFlight,
            int depth,
            boolean walking,
            boolean generateWalking) {}

    private final Routes routes;
    private final Supplier<Status> status;
    private int tick;
    private int active;
    private boolean closed;

    public Streaming(
            Plugin plugin, ChunkRequests requests, Options options, Supplier<Status> status) {
        this.status = status;
        this.requests = requests;
        routes = new Routes(plugin, requests, options);
    }

    @Override
    public Status status() {
        if (!Bukkit.isPrimaryThread() || closed)
            throw new IllegalStateException("Fork requires the running server thread");
        return status.get();
    }

    @Override
    public CompletableFuture<Void> prepare(Location location, int radius) {
        check(location);
        if (radius < 0 || radius > 3) throw new IllegalArgumentException("Expected 0..3 chunks");
        if (waiting.size() >= 128)
            return CompletableFuture.failedFuture(
                    new RejectedExecutionException("Too many destinations"));
        var request = new Destination(location, radius, tick + 300);
        queue.add(request);
        waiting.add(request);
        return request.result;
    }

    @Override
    public void anticipate(UUID id, Location origin, double vx, double vz, int viewDistance) {
        check(origin);
        routes.hint(Objects.requireNonNull(id), origin, vx, vz, viewDistance);
    }

    private void check(Location location) {
        if (!Bukkit.isPrimaryThread() || closed)
            throw new IllegalStateException("Fork requires the running server thread");
        location.checkFinite();
        if (location.getWorld() == null
                || Math.abs(location.getX()) > 29_999_900
                || Math.abs(location.getZ()) > 29_999_900)
            throw new IllegalArgumentException("Invalid destination");
    }

    public void tick(int now, int limit) {
        tick = now;
        if (!waiting.isEmpty()) dispatch(limit);
        routes.tick(now, limit);
    }

    private void dispatch(int limit) {
        for (var target : waiting.toArray(Destination[]::new)) {
            if (tick - target.deadline >= 0)
                target.result.completeExceptionally(new TimeoutException("Preparation timed out"));
            if (target.result.isDone()) {
                waiting.remove(target);
                queue.remove(target);
            }
        }
        while (!queue.isEmpty() && active < 8 && requests.canStart(limit)) {
            var target = queue.remove();
            if (target.result.isDone()) continue;
            var world = Bukkit.getWorld(target.world);
            if (world == null) {
                target.result.completeExceptionally(new IllegalStateException("World unloaded"));
                continue;
            }
            var pos = target.take();
            if (target.next < target.width * target.width) queue.add(target);
            active++;
            requests.request(world, pos, Source.PREPARE, true)
                    .whenComplete(
                            (loaded, error) -> {
                                active--;
                                target.loaded(loaded, error);
                            });
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        routes.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void change(PlayerChangedWorldEvent event) {
        routes.forget(event.getPlayer().getUniqueId());
    }

    @Override
    public void close() {
        closed = true;
        routes.close();
        for (var target : waiting) target.result.cancel(false);
        queue.clear();
        waiting.clear();
    }
}
