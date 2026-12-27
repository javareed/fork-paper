package dev.javareed.fork.api;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;

/** Registered with Bukkit's ServicesManager. Call from the server thread. */
public interface Fork {
  Status status();

  /**
   * Load or generate a square around the destination. Radius is measured in chunks, from 0 to 3.
   * The future completes on the server thread. No permanent tickets are added. Use teleportAsync
   * for the actual move. Cancellation drops work that hasn't reached Paper yet.
   */
  CompletableFuture<Void> prepare(Location destination, int radius);

  default CompletableFuture<Void> prepare(Location destination) {
    return prepare(destination, 1);
  }

  /**
   * Hint at a moving view, for example a camera or a vehicle. Velocity is in blocks per tick.
   * Repeat every four ticks. A changed direction replaces unsubmitted work for the same id.
   */
  void anticipate(UUID id, Location origin, double vx, double vz, int viewDistance);
}
