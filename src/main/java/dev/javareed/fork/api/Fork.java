package dev.javareed.fork.api;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;

/** call on the server thread */
public interface Fork {
    Status status();

    /** radius in chunks, 0 to 3, no ticket after completion */
    CompletableFuture<Void> prepare(Location destination, int radius);

    default CompletableFuture<Void> prepare(Location destination) {
        return prepare(destination, 1);
    }

    /** send every four ticks with velocity in blocks per tick */
    void anticipate(UUID id, Location origin, double vx, double vz, int viewDistance);
}
