# Fork

Fork loads chunks ahead of you when you walk, sprint or fly with an elytra.

At view distance 6, Paper already loads 8 chunks ahead. Walk a few blocks east and Fork will queue the middle three chunks in the ninth row. It stops queuing chunks when ticks take too long.

## Setup

Build with Java 25 using `./gradlew build` or `gradlew.bat build`. Drop `build/libs/fork-0.1.0.jar` into `plugins/` on Paper 26.3 and restart.

Preloading works out of the box. You can tweak walking and flying separately in [config.yml](src/main/resources/config.yml).

## Pregen

```
/fork generate world --radius 2000 --idle-only
/fork status
```

This generates a square around 0, 0 with a radius of 2000 blocks. `--idle-only` pauses the job while someone's online. Jobs survive restarts.

Use `/fork generate <pause|resume|cancel>` to manage a job. All commands require `fork.admin`.
