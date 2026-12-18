# android-wrapper

[English](./README.md)

在宿主 App 里直接运行未修改的 Mindustry 安卓 APK，按实例隔离数据目录。

要求 Android 11（API 30）及以上。以 `android.app.Activity` 为入口的 APK 都可以直接启动，前提是设备支持包里的 `.so` 架构。如果要用 Mixin、CopperLoader 或 Fabric，请用 `android-bridge`，这里不做 mod loader。

入口方法和启动参数见 `copper.wrapper.Wrapper`。

## 构建

需要 JDK 17 和 Android SDK（配置好 `ANDROID_HOME` 或 `ANDROID_SDK_ROOT`，确保包含 `platforms` 以及带 `d8.jar` 的 `build-tools`）：

```bash
./gradlew wrapperJar
```

Windows 使用 `gradlew.bat`。

构建产物在 `build/libs/wrapper-snapshot.jar`，正式版加上 `-Prelease`。

## 参与贡献

见 [CONTRIBUTING.zh-CN.md](CONTRIBUTING.zh-CN.md)。

## 许可

[MIT](LICENSE)
