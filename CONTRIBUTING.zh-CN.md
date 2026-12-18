# 参与贡献

[English](./CONTRIBUTING.md)

### 上真机测过再提
提 PR 前先跑一遍 `./gradlew wrapperJar`，用编出来的包在真机（非 debuggable 宿主）上完整走通 `build` 和 `launch`。能编译过不代表真机能跑。

### 范围限制
本仓库只负责在 ART 上启动未修改的安卓 APK 并做好目录隔离。不接受以下改动：
- Mixin、Fabric、CopperLoader 支持
- 标题、图标、UI 相关修改，以及宿主回调接口
- 硬编码游戏类名，或针对个别机型、ROM 的特判

### 性能要求
补丁只重写入口 Activity 继承链上的几个类，生成极小的 overlay DEX，不要重写整个 APK 的 DEX。类加载统一使用系统原生的 `DelegateLastClassLoader` 或 `PathClassLoader`，不要继承重写 `loadClass`。

### 代码规范
仅使用 Java 17（不用 Kotlin），只调用 Android 公开 API；标识符、注释和日志统一用英文 ASCII。不接受纯格式化或顺手整理代码的 PR。

### 提交规范
commit 信息用一句话概括、英文动词开头，一次提交只做一件事。不要把 `build/`、`.gradle/`、`local.properties`、`*.apk`、`*.so` 或任何 `.jar` 提交进仓库。

### 反馈问题
提 Issue 时请附上：设备型号、Android 版本与 ABI、游戏 APK 版本、`wrapper_log.txt`；如果是在进入游戏后崩溃，一并附上 `last_log.txt` 尾部或 `crashes/` 目录下最新的崩溃报告。
