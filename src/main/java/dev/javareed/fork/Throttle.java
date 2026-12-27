package dev.javareed.fork;

final class Throttle {
    private final int ceiling;
    private int target;
    private int cooldown;
    private int healthy;
    private double average;
    private boolean pressure;

    Throttle(int ceiling) {
        this.ceiling = ceiling;
        target = Math.min(8, ceiling);
    }

    void observe(double ms, int budget, boolean memoryPressure) {
        average += (ms - average) * .15;
        pressure = memoryPressure || average >= budget;
        if (pressure || ms >= 50) {
            if (cooldown == 0) target = Math.max(1, target / 2);
            healthy = 0;
            cooldown = 10;
        } else if (cooldown > 0) {
            cooldown--;
        } else if (ms >= budget) {
            target = Math.max(1, target * 3 / 4);
            healthy = 0;
        } else if (average < budget * .8 && ++healthy >= 5) {
            target = Math.min(ceiling, target + Math.max(1, ceiling / 32));
            healthy = 0;
        }
    }

    boolean sustainedPressure() {
        return pressure;
    }

    int background(boolean online, int onlineLimit) {
        return online ? Math.min(onlineLimit, limit()) : limit();
    }

    int limit() {
        return cooldown == 0 ? target : 0;
    }
}
