package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;
import java.util.LinkedHashMap;
import java.util.UUID;

final class RecentChunks {
    private record Key(UUID world, ChunkPos pos, boolean generate) {}

    private final LinkedHashMap<Key, Integer> visits = new LinkedHashMap<>();
    private int now;

    void tick(int tick) {
        now = tick;
        while (!visits.isEmpty() && now - visits.firstEntry().getValue() >= 24) {
            visits.pollFirstEntry();
        }
    }

    boolean firstVisit(UUID world, ChunkPos pos, boolean generate) {
        return visits.putIfAbsent(new Key(world, pos, generate), now) == null;
    }
}
