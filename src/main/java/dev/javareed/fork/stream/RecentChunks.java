package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;
import java.util.LinkedHashMap;
import java.util.UUID;

// Remember hints, never chunks or tickets. Only speculative flight reads use this filter.
final class RecentChunks {
  private record Key(UUID world, ChunkPos pos) {}

  private final LinkedHashMap<Key, Integer> visits = new LinkedHashMap<>();
  private int now;

  void tick(int tick) {
    now = tick;
    while (!visits.isEmpty() && now - visits.firstEntry().getValue() >= 24) {
      visits.pollFirstEntry();
    }
  }

  boolean firstVisit(UUID world, ChunkPos pos) {
    return visits.putIfAbsent(new Key(world, pos), now) == null;
  }
}
