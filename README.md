# fork

fork loads chunks ahead of elytra flights and generates terrain in the background on paper 26.3.

build with java 25 and `./gradlew build` (`gradlew.bat build` on windows). put `build/libs/fork-0.1.0.jar` in `plugins/` and restart. flight prediction is on by default.

```
/fork generate world --radius 2000 --center 0 0
/fork status
/fork generate pause
/fork generate resume
/fork generate cancel
```

radius is in blocks. add `--idle-only` to pause while players are online. settings live in [config.yml](src/main/resources/config.yml).
