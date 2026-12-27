package dev.javareed.fork.generation;

import java.util.UUID;

public record Job(
        UUID world, Area area, boolean idleOnly, int budget, long cursor, boolean paused) {
    public Job {
        if (cursor < 0 || cursor >= area.size() || budget < 5 || budget > 45)
            throw new IllegalArgumentException();
    }

    Job checkpoint(long saved, boolean pause) {
        return new Job(world, area, idleOnly, budget, saved, pause);
    }
}
