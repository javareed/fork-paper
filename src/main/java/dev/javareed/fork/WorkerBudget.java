package dev.javareed.fork;

import java.lang.reflect.Method;
import java.util.logging.Logger;
import org.bukkit.Bukkit;

final class WorkerBudget implements AutoCloseable {
    enum Kind {
        GENERATION("workerThreads", "WORKER_POOL", "SERVER_GROUP", "Chunk workers"),
        IO("ioThreads", "IO_POOL", "SERVER_IO_GROUP", "Chunk I/O");
        final String setting, executor, queue, label;

        Kind(String setting, String executor, String queue, String label) {
            this.setting = setting;
            this.executor = executor;
            this.queue = queue;
            this.label = label;
        }
    }

    interface Pool {
        boolean queued() throws ReflectiveOperationException;

        int size() throws ReflectiveOperationException;

        void resize(int threads) throws ReflectiveOperationException;
    }

    private final Pool pool;
    private final int original;
    private final int peak;
    private final Logger log;
    private int expected;
    private int cooldown;
    private int samples;
    private int hold;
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

    static int ioTarget(int threads, int cpus) {
        return Math.max(threads, cpus >= 6 ? 2 : 1);
    }

    static WorkerBudget open(Logger log, Kind kind) {
        if (!Bukkit.getMinecraftVersion().equals("26.3")) return null;
        if (kind == Kind.GENERATION && System.getProperty("Paper.WorkerThreadCount") != null)
            return null;
        try {
            var config = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            var system = config.getField("chunkSystem").get(config.getMethod("get").invoke(null));
            if (system.getClass().getField(kind.setting).getInt(system) > 0) return null;

            var moonrise = Class.forName("ca.spottedleaf.moonrise.common.util.MoonriseCommon");
            var executor = moonrise.getField(kind.executor).get(null);
            var group = moonrise.getField(kind.queue).get(null);
            var type = executor.getClass();
            var pool =
                    new PaperPool(
                            executor,
                            type.getMethod("getCoreThreads"),
                            type.getMethod("adjustThreadCount", int.class),
                            group,
                            group.getClass().getMethod("hasAnyTasks"));
            int original = pool.size();
            int cpus = Runtime.getRuntime().availableProcessors();
            int peak = kind == Kind.IO ? ioTarget(original, cpus) : target(original, cpus);
            if (original < 1 || peak <= original) return null;
            log.info(kind.label + ": " + original + " normally, up to " + peak + " under load");
            return new WorkerBudget(pool, original, peak, log);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            log.warning("Using Paper's worker settings: " + e);
            return null;
        }
    }

    void sample() {
        if (closed || samples >= 2 || cooldown > 0) return;
        try {
            if (pool.queued()) samples++;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            log.warning("Can't read the chunk queue, restoring Paper's settings: " + e);
            close();
        }
    }

    void update(boolean busy, boolean pressure) {
        if (closed) return;
        if (pressure) {
            cooldown = 5;
            hold = 0;
        } else {
            if (cooldown > 0) cooldown--;
            if (samples >= 2) hold = 3;
            else if (hold > 0) hold--;
        }
        samples = 0;
        apply((busy || hold > 0) && cooldown == 0 ? peak : original);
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
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            closed = true;
            log.warning("Couldn't set the worker count to " + target + ": " + e);
        }
    }

    @Override
    public void close() {
        apply(original);
        closed = true;
    }

    private record PaperPool(
            Object executor, Method threads, Method adjust, Object group, Method hasTasks)
            implements Pool {
        @Override
        public boolean queued() throws ReflectiveOperationException {
            return (boolean) hasTasks.invoke(group);
        }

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
