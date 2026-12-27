package dev.javareed.fork.api;

public record Status(
        String world,
        Phase phase,
        long completed,
        long total,
        int pending,
        int limit,
        int budgetMs,
        double chunksPerSecond,
        double p95Millis) {
    public enum Phase {
        IDLE,
        RUNNING,
        PAUSED,
        WAITING_FOR_WORLD,
        WAITING_FOR_PLAYERS,
        COOLING
    }
}
