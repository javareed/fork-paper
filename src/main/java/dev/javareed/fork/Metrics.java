package dev.javareed.fork;

import java.util.Arrays;

final class Metrics {
    private final double[] ticks = new double[100];
    private int size, index;
    private long lastTime;
    private long lastCount;
    private double rate;

    Metrics(long now) {
        lastTime = now;
    }

    void tick(double ms, long now, long completed) {
        ticks[index] = ms;
        index = (index + 1) % ticks.length;
        size = Math.min(ticks.length, size + 1);
        if (now - lastTime >= 1_000_000_000L) {
            rate = (completed - lastCount) * 1e9 / (now - lastTime);
            lastCount = completed;
            lastTime = now;
        }
    }

    double rate() {
        return rate;
    }

    double p95() {
        if (size == 0) return 0;
        var sorted = Arrays.copyOf(ticks, size);
        Arrays.sort(sorted);
        return sorted[(int) Math.ceil(size * .95) - 1];
    }
}
