# ADR 0001 · 双端工具链与本地适配

2026-12-13，内部采用。关联 R01–R03、R11、R16–R18、R31，T01、T09、T14、T15、T20。

## 背景与选择

规范包没有原工程。本地 Gradle 缓存中已有的 Android 插件版本超过所选 Kotlin 版本公开列出的兼容上限。选择 Gradle 9.6.0、Kotlin 2.4.21、AGP 9.3.1、JDK 17、Compose Multiplatform 1.12.2。使用 Google Android KMP library 插件和单独的 Android application，compile/target SDK 37、min 31。包名 org.ravenmedia.android 和内部版本 0.1.0-internal 是可逆的开发选择，正式身份待确认。

[兼容表](https://kotlinlang.org/docs/multiplatform-compatibility-guide.html)和 [Android KMP 插件](https://developer.android.com/kotlin/multiplatform/plugin)是版本和模块划分的依据。共享领域使用 commonMain。两个运行环境都提供的 JVM API 放在 jvmAndAndroidMain，文件发布、凭据保护、组件位置与 SQLite 后端由平台注入。Windows 采用 SQLite JDBC，Android 使用系统 SQLite。备选 Room KMP 或 SQLDelight，待多表和迁移需求验证后再决定。当前任务单行保存版本化状态与产物。

Windows 采用自绘 FD1 控件、Segoe UI、系统强调色、缩放与过渡，原生窗口使用 AWT 和受控 JNA 调用。XAML Islands 在现有环境缺 Win10 22H2 宿主和焦点、DPI、遮挡验证。维持 Compose 主窗口。Android 使用 AndroidX Material3 1.5.0 的 MaterialExpressiveTheme、波浪进度与动态配色。模拟器构建的 emulatorTest 选项仅改变 Debug ABI。

## 证据、恢复和限制

实际编译及运行见 BUILD_STATUS。Gradle Wrapper 的分发 SHA-256 已与官方文件逐字符核对。复原依赖时需同时恢复版本目录、构建脚本与锁文件。Android 系统备份规则排除应用数据。Windows DPAPI 用户范围和 Android Keystore AES-GCM 用于加密队列记录，并在首次读取时升级原型 JSON。数据库中丢失密钥的错误恢复、迁移中断、跨平台备份仍需验证。相关原生依赖及发布前审查见 THIRD_PARTY_NOTICES。
