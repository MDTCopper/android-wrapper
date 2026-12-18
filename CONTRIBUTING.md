# Contributing

[中文](./CONTRIBUTING.zh-CN.md)

### Test your changes on a real device.
Run `./gradlew wrapperJar` and actually go through `build` and `launch` on a phone (with a non-debuggable host build) before opening a PR. Compiling does not mean it runs.

### Stay in scope.
This repo only wraps unmodified Android APKs on ART and isolates their storage. Do not add Mixin/Fabric/CopperLoader support, title/icon/UI tweaks, host callback interfaces, hardcoded game class names, or single-device/ROM workarounds.

### Do not break performance.
Only emit a small overlay DEX for the launcher-to-Activity inheritance chain — do not rewrite the whole APK DEX. Keep using Android's native `DelegateLastClassLoader` / `PathClassLoader` instead of subclassing `ClassLoader` to override `loadClass`.

### Code style.
Use Java 17 (no Kotlin) and Android public APIs only. Keep identifiers, comments, and logs in English ASCII. Do not submit formatting-only or cleanup PRs.

### Commits.
One sentence starting with a verb, one change per commit. Never commit `build/`, `.gradle/`, `local.properties`, `*.apk`, `*.so`, or any `.jar`.

### Bug reports.
Include your device model, Android version, ABI, game APK version, `wrapper_log.txt`, and (if the game crashed) the tail of `last_log.txt` or the latest file under `crashes/`.
