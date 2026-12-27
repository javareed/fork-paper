# Fork

Fork loads chunks ahead of fast elytra flights and can generate a world while nobody’s online.

Build with Java 25 using `./gradlew build` or `gradlew.bat build`. Drop `build/libs/fork-0.1.0.jar` into `plugins/` on Paper 26.3 and restart. Elytra preloading works out of the box.

This generates a square around 0, 0 while the server is empty.

```
/fork generate world --center 0 0 --radius 2000 --idle-only
/fork status
```

Radius is in blocks. Leave out `--idle-only` to keep going with players online. Jobs survive restarts. You can also pause, resume or cancel with `/fork generate <action>`.
