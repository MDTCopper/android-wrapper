# android-wrapper

[中文](./README.zh-CN.md)

Runs unmodified Mindustry Android APKs inside a host app on ART, with separate data directories per instance.

It works on Android 11 (API 30) and up. Any standard Android APK whose launcher activity inherits from `android.app.Activity` should work as long as the device supports its native libraries. If you need Mixin, CopperLoader, or Fabric, use `android-bridge` instead — this repo does not do mod loaders.

Entry points and CLI flags are in `copper.wrapper.Wrapper`.

## Building

Make sure you have JDK 17 and the Android SDK (`ANDROID_HOME` or `ANDROID_SDK_ROOT`, with `platforms` and `build-tools` installed).

```bash
./gradlew wrapperJar
```

On Windows, use `gradlew.bat`.

The output jar lands in `build/libs/wrapper-snapshot.jar`. Pass `-Prelease` if you want a release build.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[MIT](LICENSE)
