package dev.javareed.fork.generation;

import dev.javareed.fork.ChunkRequests;
import dev.javareed.fork.ChunkRequests.Source;
import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;

public final class Generation implements AutoCloseable {
    private final ChunkRequests requests;
    private final Logger log;
    private final Journal journal;
    private final int window;
    private Job job;
    private Progress progress;

    public Generation(ChunkRequests requests, Logger log, Path file, int limit) throws IOException {
        this.requests = requests;
        this.log = log;
        journal = new Journal(file, log);
        window = limit * 4;
        job = journal.read();
        if (job != null) progress = new Progress(job.cursor(), window);
    }

    public boolean running() {
        return job != null && !job.paused() && Bukkit.getWorld(job.world()) != null;
    }

    public Job current() {
        return job == null ? null : job.checkpoint(progress.saved(), job.paused());
    }

    public int budget(int fallback) {
        return job == null || job.paused() ? fallback : job.budget();
    }

    public boolean start(Job next) {
        if (job != null) return false;
        job = next;
        progress = new Progress(job.cursor(), window);
        journal.save(job);
        return true;
    }

    public boolean pause(boolean paused) {
        if (job == null || job.paused() == paused) return false;
        job = job.checkpoint(progress.saved(), paused);
        journal.save(job);
        return true;
    }

    public boolean cancel() {
        if (job == null) return false;
        job = null;
        progress = null;
        journal.save(null);
        return true;
    }

    public void tick(int tick, int limit, boolean online) {
        if (job == null) return;
        if (tick % 200 == 0 && progress.saved() != job.cursor()) {
            job = current();
            journal.save(job);
        }
        if (job.paused() || (job.idleOnly() && online) || !requests.canStart(limit)) return;
        var world = Bukkit.getWorld(job.world());
        if (world == null) return;
        var batch = progress;
        var area = job.area();
        while (batch == progress
                && batch.hasRoom()
                && batch.next() < area.size()
                && requests.canStart(limit)) {
            long index = batch.claim();
            var pos = area.at(index);
            requests.request(world, pos, Source.GENERATION, true)
                    .whenComplete(
                            (ok, error) -> {
                                if (progress != batch) return;
                                if (error != null || !ok) {
                                    job = job.checkpoint(batch.saved(), true);
                                    progress = new Progress(job.cursor(), window);
                                    journal.save(job);
                                    log.log(
                                            Level.SEVERE,
                                            "Generation paused at "
                                                    + pos
                                                    + " in "
                                                    + world.getName(),
                                            error);
                                    return;
                                }
                                batch.finish(index);
                                if (batch.saved() == area.size()) {
                                    cancel();
                                    log.info(
                                            "Finished "
                                                    + area.size()
                                                    + " chunks in "
                                                    + world.getName());
                                }
                            });
        }
    }

    @Override
    public void close() {
        if (job != null) journal.save(current());
        progress = null;
        job = null;
        journal.close();
    }
}
