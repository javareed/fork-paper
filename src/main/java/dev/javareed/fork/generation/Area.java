package dev.javareed.fork.generation;

import dev.javareed.fork.ChunkPos;
import java.util.Objects;

public record Area(int x, int z, int width, int height, int stripWidth) {
    private static final int LIMIT = 29_999_984;

    public Area {
        if (width <= 0 || height <= 0 || stripWidth < 1 || stripWidth > 256)
            throw new IllegalArgumentException();
        check((long) x * 16);
        check((long) z * 16);
        check(((long) x + width) * 16 - 1);
        check(((long) z + height) * 16 - 1);
    }

    public static Area around(int x, int z, int radius, int stripWidth) {
        if (radius < 1) throw new IllegalArgumentException();
        int left = chunk((long) x - radius);
        int top = chunk((long) z - radius);
        return new Area(
                left,
                top,
                chunk((long) x + radius) - left + 1,
                chunk((long) z + radius) - top + 1,
                stripWidth);
    }

    private static int chunk(long block) {
        check(block);
        return (int) block >> 4;
    }

    private static void check(long block) {
        if (block < -LIMIT || block >= LIMIT) throw new IllegalArgumentException();
    }

    public long size() {
        return (long) width * height;
    }

    // flip z to avoid jumping back across the world
    public ChunkPos at(long index) {
        Objects.checkIndex(index, size());
        long full = (long) stripWidth * height;
        int strip = (int) (index / full);
        int start = strip * stripWidth;
        int span = Math.min(stripWidth, width - start);
        long local = index % full;
        int row = (int) (local / span);
        int col = (int) (local % span);
        int dx = (row & 1) == 0 ? col : span - 1 - col;
        int dz = (strip & 1) == 0 ? row : height - 1 - row;
        return new ChunkPos(x + start + dx, z + dz);
    }
}
