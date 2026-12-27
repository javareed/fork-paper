package dev.javareed.fork;

import dev.javareed.fork.stream.Streaming;
import org.bukkit.configuration.file.FileConfiguration;

record Settings(
        int limit,
        int onlineLimit,
        int starts,
        int micros,
        int budget,
        int stripWidth,
        boolean warmEntityTypes,
        Streaming.Options routes) {
    static Settings read(FileConfiguration config) {
        return new Settings(
                value(config, "max-in-flight", 4, 256),
                value(config, "online-generation-limit", 1, 256),
                value(config, "starts-per-tick", 1, 128),
                value(config, "dispatch-micros", 100, 5000),
                value(config, "tick-budget-ms", 5, 45),
                value(config, "strip-width", 1, 256),
                config.getBoolean("warm-entity-types", true),
                new Streaming.Options(
                        config.getBoolean("flight.enabled"),
                        config.getBoolean("flight.generate"),
                        value(config, "flight.depth", 1, 5),
                        config.getBoolean("walking.enabled", true),
                        config.getBoolean(
                                "walking.generate", config.getBoolean("flight.generate"))));
    }

    private static int value(FileConfiguration config, String key, int min, int max) {
        int value = config.getInt(key);
        if (value < min || value > max)
            throw new IllegalArgumentException(key + " must be in " + min + ".." + max);
        return value;
    }
}
