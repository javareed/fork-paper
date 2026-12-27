package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;

final class PathAhead {
    private PathAhead() {}

    static ChunkPos near(double vx, double vz, int view) {
        double speed = Math.max(Math.abs(vx), Math.abs(vz));
        int chunks = Math.clamp((int) Math.ceil(speed * 20 / 16), 1, view);
        return ahead(vx, vz, chunks - 1, 0);
    }

    static ChunkPos centre(double vx, double vz, int view, int sample) {
        return ahead(vx, vz, view, sample * 3);
    }

    static ChunkPos ahead(double vx, double vz, int view, int sample) {
        int distance = view + 1 + sample / 3;
        int side =
                switch (sample % 3) {
                    case 1 -> -1;
                    case 2 -> 1;
                    default -> 0;
                };
        double scale = distance / Math.max(Math.abs(vx), Math.abs(vz));
        int x = (int) Math.round(vx * scale);
        int z = (int) Math.round(vz * scale);
        if (Math.abs(x) == distance && Math.abs(z) == distance) {
            if (side < 0) x -= Integer.signum(x);
            if (side > 0) z -= Integer.signum(z);
        } else if (Math.abs(vx) >= Math.abs(vz)) z += side;
        else x += side;
        return new ChunkPos(x, z);
    }
}
