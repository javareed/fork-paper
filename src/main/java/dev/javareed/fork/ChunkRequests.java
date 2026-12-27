package dev.javareed.fork;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.World;

public final class ChunkRequests {
    public enum Source {
        GENERATION,
        MOVEMENT,
        PREPARE
    }

    private record Request(UUID world, ChunkPos pos, boolean generate) {}

    private final Map<Request, CompletableFuture<Boolean>> pending = new HashMap<>();
    private long completed;
    private int remaining;
    private long deadline;
    private boolean closed;

    long completed() {
        return completed;
    }

    public int active() {
        return pending.size();
    }

    void beginTick(int starts, long micros) {
        remaining = starts;
        deadline = System.nanoTime() + micros * 1000;
    }

    public boolean canStart(int limit) {
        return !closed && remaining > 0 && pending.size() < limit && System.nanoTime() < deadline;
    }

    public CompletableFuture<Boolean> request(
            World world, ChunkPos pos, Source source, boolean generate) {
        var key = new Request(world.getUID(), pos, generate);
        var shared = pending.get(key);
        if (shared != null) return shared;
        if (world.isChunkLoaded(pos.x(), pos.z())) {
            completed++;
            return CompletableFuture.completedFuture(true);
        }

        remaining--;
        var result = new CompletableFuture<Boolean>();
        // paper can finish this call inline
        pending.put(key, result);
        try {
            world.getChunkAtAsync(pos.x(), pos.z(), generate, source == Source.PREPARE)
                    .whenComplete(
                            (chunk, error) -> {
                                if (pending.remove(key) == null) return;
                                if (chunk != null) completed++;
                                if (error != null) result.completeExceptionally(error);
                                else result.complete(chunk != null);
                            });
        } catch (RuntimeException error) {
            pending.remove(key);
            result.completeExceptionally(error);
        }
        return result;
    }

    void close() {
        closed = true;
        var active = List.copyOf(pending.values());
        pending.clear();
        active.forEach(future -> future.cancel(false));
    }
}
