package dev.javareed.fork;

import java.lang.reflect.Method;
import java.util.logging.Logger;
import org.bukkit.Bukkit;

// Only borrow idle CPU when Paper chose its own worker count.
final class WorkerBudget implements AutoCloseable {
  interface Pool {
    int size() throws ReflectiveOperationException;

    void resize(int threads) throws ReflectiveOperationException;
  }

  private final Pool pool;
  private final int original;
  private final int peak;
  private final Logger log;
  private int expected;
  private int cooldown;
  private boolean closed;

  WorkerBudget(Pool pool, int original, int peak, Logger log) {
    this.pool = pool;
    this.original = expected = original;
    this.peak = peak;
    this.log = log;
  }

  static int target(int workers, int cpus) {
    return Math.max(workers, Math.min(16, cpus / 2));
  }

  static WorkerBudget open(Logger log) {
    if (!Bukkit.getMinecraftVersion().equals("26.3")
        || System.getProperty("Paper.WorkerThreadCount") != null) return null;
    try {
      var config = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
      var system = config.getField("chunkSystem").get(config.getMethod("get").invoke(null));
      if (system.getClass().getField("workerThreads").getInt(system) > 0) return null;

      var moonrise = Class.forName("ca.spottedleaf.moonrise.common.util.MoonriseCommon");
      var executor = moonrise.getField("WORKER_POOL").get(null);
      var type = executor.getClass();
      var pool =
          new PaperPool(
              executor,
              type.getMethod("getCoreThreads"),
              type.getMethod("adjustThreadCount", int.class));
      int original = pool.size();
      int peak = target(original, Runtime.getRuntime().availableProcessors());
      if (original < 1 || peak <= original) return null;
      log.info("Chunk workers: " + original + " normally, up to " + peak + " during generation");
      return new WorkerBudget(pool, original, peak, log);
    } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
      log.warning("Using Paper's worker settings: " + e);
      return null;
    }
  }

  // Check once a second. Avoid a run of bad ticks repeatedly starting and retiring workers.
  void update(boolean busy, boolean pressure) {
    if (closed) return;
    if (pressure) cooldown = 5;
    else if (cooldown > 0) cooldown--;
    apply(busy && cooldown == 0 ? peak : original);
  }

  private void apply(int target) {
    if (target == expected || closed) return;
    try {
      if (pool.size() != expected) {
        log.info("Worker count changed elsewhere, leaving it alone");
        closed = true;
        return;
      }
      pool.resize(target);
      log.fine("Chunk workers " + expected + " -> " + target);
      expected = target;
    } catch (ReflectiveOperationException | RuntimeException e) {
      closed = true;
      log.warning("Couldn't set the worker count to " + target + ": " + e);
    }
  }

  @Override
  public void close() {
    apply(original);
    closed = true;
  }

  private record PaperPool(Object executor, Method threads, Method adjust) implements Pool {
    @Override
    public int size() throws ReflectiveOperationException {
      return ((Thread[]) threads.invoke(executor)).length;
    }

    @Override
    public void resize(int count) throws ReflectiveOperationException {
      adjust.invoke(executor, count);
    }
  }
}
