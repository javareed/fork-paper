package dev.javareed.fork.generation;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

final class Journal implements AutoCloseable {
    private final Path file;
    private final Logger log;
    private final ExecutorService writer =
            Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().name("fork-checkpoints").factory());

    Journal(Path file, Logger log) {
        this.file = file;
        this.log = log;
    }

    Job read() throws IOException {
        if (Files.notExists(file)) return null;
        String[] fields = Files.readString(file).strip().split(" ");
        try {
            if (fields.length != 11 || !fields[0].equals("v1"))
                throw new IllegalArgumentException();
            var area =
                    new Area(
                            Integer.parseInt(fields[2]),
                            Integer.parseInt(fields[3]),
                            Integer.parseInt(fields[4]),
                            Integer.parseInt(fields[5]),
                            Integer.parseInt(fields[6]));
            return new Job(
                    UUID.fromString(fields[1]),
                    area,
                    flag(fields[7]),
                    Integer.parseInt(fields[8]),
                    Long.parseLong(fields[9]),
                    flag(fields[10]));
        } catch (IllegalArgumentException ex) {
            throw new IOException("Cannot read checkpoint " + file, ex);
        }
    }

    private static boolean flag(String word) {
        return switch (word) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException();
        };
    }

    void save(Job job) {
        writer.execute(
                () -> {
                    try {
                        if (job == null) Files.deleteIfExists(file);
                        else write(job);
                    } catch (IOException ex) {
                        log.log(Level.SEVERE, "Could not save generation progress", ex);
                    }
                });
    }

    private void write(Job job) throws IOException {
        var area = job.area();
        var tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(
                tmp,
                "v1 %s %d %d %d %d %d %s %d %d %s%n"
                        .formatted(
                                job.world(),
                                area.x(),
                                area.z(),
                                area.width(),
                                area.height(),
                                area.stripWidth(),
                                job.idleOnly(),
                                job.budget(),
                                job.cursor(),
                                job.paused()));
        try {
            Files.move(tmp, file, REPLACE_EXISTING, ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tmp, file, REPLACE_EXISTING);
        }
    }

    @Override
    public void close() {
        writer.close();
    }
}
