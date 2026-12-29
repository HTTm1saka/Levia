# 第三方组件登记与待审事项

Windows 抖音播放兜底使用 [Microsoft.Web.WebView2 1.0.2903.40](https://www.nuget.org/packages/Microsoft.Web.WebView2/1.0.2903.40) 的 .NET Framework 绑定和 x64 加载器。版权归 Microsoft Corporation 所有。随包的 `components/playback/LICENSE.txt` 与 `NOTICE.txt` 包含许可及第三方声明。WebView2 Runtime 由系统提供。见 [ADR 0010](docs/adr/0010-douyin-browser.md)。

> 当前开发版的 Next 和 FFmpeg 9.1 组件变动、依赖来源及待核验分发材料见 [原生构建说明](docs/NATIVE_BUILD.md)。以下 Beta 清单仅供历史核对。

## Levia 0.1.0 Beta

见[组件清单、许可证文本与分发审核缺口](compliance/beta/README.md)。本次公开源码及本地构建脚本，未分发应用二进制。

## Android 下载组件 · 2026-12-14

- 新增 [youtubedl-android aria2c 0.18.1](https://repo.maven.apache.org/maven2/io/github/junkfood02/youtubedl-android/aria2c/0.18.1/aria2c-0.18.1.pom)。AAR 的 SHA-256 为 `1dc1fff42d18b42ba9a60a5688530d7f14dda8bf9450178b18ccd84a1bff4311`，POM 声明 GPL-3.0。与现有 library、ffmpeg 版本一致，锁定在 Android 模块。用于对已验证的 X MP4 进行多连接下载。minSdk 31 和应用权限不变。
- x86_64 测试 APK 中运行的 [aria2 1.37.0](https://github.com/aria2/aria2/tree/release-1.37.0) 上游[许可声明](https://github.com/aria2/aria2/blob/release-1.37.0/src/main.cc)为 GPL-2.0-or-later。ARM64 二进制已检查打包，未在真机运行。公开发布前须逐项核对 AAR 中的原生构建、依赖及对应源码和许可材料，含 GnuTLS、Nettle、GMP、libxml2、c-ares 等。
- 参考 [Seal 的 DownloadUtil](https://github.com/JunkFood02/Seal/blob/5a4f5fb920e668424b4ffffa321d36f269c2e019/app/src/main/java/com/junkfood/seal/util/DownloadUtil.kt#L732-L736) 选择 aria2c 或 yt-dlp 原生分片的策略。复用其采用的上游库，Levia 自行适配选流、网络检查和进度。未引入 Seal 的界面、品牌或整套应用代码。

## 内部构建记录 · 2026-12-13

| 依赖 | 来源、许可与用途 | 影响及剩余审计 |
|---|---|---|
| Kotlin 2.4.21，Compose Multiplatform 1.12.2，Coroutines 1.11.0，Serialization JSON 1.11.0 | JetBrains，Maven Central，Apache-2.0，业务、UI 和状态序列化 | JDK 17 编译。Skiko、Skia、传递依赖的版权文件待整理 |
| AGP 9.3.1，Activity Compose 1.11.0，Material3 1.5.0 | Google Maven，Apache-2.0，Android 构建、UI | min 31，compile/target 37 |
| Gradle 9.6.0，WiX 3.11.2 | Gradle Wrapper 与 Compose 打包插件工具，Apache-2.0、MS-RL | 构建工具。JVM 分发方式及 JDK 许可待独立核查 |
| Xerial SQLite JDBC 3.51.1.0，JNA Platform 5.17.0 | Maven Central，Apache-2.0，JNA 可选 Apache-2.0 或 LGPL，SQLite 公共领域 | SQLite 持久化及 Windows DPAPI、系统偏好读取。Windows 包内的 JNA 5.17.0 仅保留 win32-x86-64 的 jnidispatch.dll，保留 Java 类与许可文件。原生库及传递依赖另审 |
| [youtubedl-android](https://github.com/yausername/youtubedl-android/releases/tag/0.18.1) library、ffmpeg 0.18.1 | Maven Central 的 io.github.junkfood02.youtubedl-android，POM 声明 GPL-3.0 | AAR 内含 yt-dlp 2025.11.12、EJS、Python、QuickJS、FFmpeg 与 FFprobe。各原生库的具体构建参数、源码和许可须另审 |
| [Python 3.13.11](https://www.python.org/ftp/python/3.13.11/)，[Node 24.19.0](https://nodejs.org/dist/v24.19.0/) | Windows x64，PSF-2.0、MIT 及随附第三方许可 | Windows 本地解释器和 JS 引擎。需补充各自的第三方声明及对应材料 |
| [yt-dlp 2026.12.12](https://pypi.org/project/yt-dlp/2026.12.12/)，[yt-dlp-ejs 0.9.0](https://pypi.org/project/yt-dlp-ejs/0.9.0/) | PyPI wheel，元数据为 Unlicense 以及 Unlicense AND MIT AND ISC | 内置固定 wheel 与 Python 入口。两端可自动更新至 [yt-dlp 正式版](https://github.com/yt-dlp/yt-dlp/releases) 的跨平台 Python 包（含 EJS），保留内置版用于恢复 |
| [Gyan FFmpeg 9.1 Essentials](https://www.gyan.dev/ffmpeg/builds/) | Windows x64，实测 --enable-gpl --enable-version3 --enable-static | 需审查全部外部编码库、构建脚本、精确对应源码与版权材料 |

Windows 下载包散列固定在 [Prepare-Windows.ps1](scripts/Prepare-Windows.ps1)。Android 0.18.1 library AAR 的 SHA-256 为 579b5fb480892b1abc2b218c2089699d52759cc8d7ba256bf876453f0365faef，ffmpeg AAR 为 0a87ffa6cf912b0fe76c1a99b9107f543ee2f247935fae2c71f0822eb7bc5f49。当前图标为项目内绘制，系统字体从本机读取。尚无公开分发合规结论。

仅设备测试使用 [AndroidX Test runner 1.7.0、ext:junit 1.3.0](https://developer.android.com/jetpack/androidx/releases/test)（Apache-2.0，Google Maven）。测试 APK 与应用分离，保留 minSdk 31。CI 使用 [Android Emulator Runner 2.34.0](https://github.com/ReactiveCircus/android-emulator-runner/tree/v2.34.0) 启动 API 31 设备，已按标签解析提交固定，未在 GitHub 运行。它不打入双端安装包。

精简构建沿用 SQLite JDBC 3.51.1.0，Windows 目标只打入 org/sqlite/native/Windows/x86_64，保留 Java 类、服务声明与许可文件。新增 [Error Prone annotations 2.36.0](https://repo.maven.apache.org/maven2/com/google/errorprone/error_prone_annotations/2.36.0/)（Apache-2.0）仅供 Android 设备测试编译，解决 AndroidX Test 注解解析，不加入运行时，不改变 minSdk。NanaZip 7.0 仅作为开发机器压缩工具使用。正式分发前仍须复核再打包与全部第三方义务。

## 原始审计清单

当前为候选依赖，不是已安装组件或最终法律合规声明。正式分发前，以确切版本、源代码与二进制编译配置审查许可证并附完整声明、版权及必要源码。项目自身采用 GPL-3.0。

| 组件 | 预期/参考许可 | 必须核查 |
|---|---|---|
| Seal（如实际复用） | GPL-3.0 | 原始版权、源代码、修改声明、名称和图标不得复用 |
| yt-dlp | 源代码通常 Unlicense，发行二进制可能有 GPL 等依赖义务 | 实际下载构建、依赖、对应许可与源码 |
| youtubedl-android（候选） | GPL-3.0（核对实际版本） | Android 集成及随包二进制 |
| FFmpeg / FFprobe | LGPL/GPL 取决于构建 | configure flags、链接库、nonfree 不可分发风险、对应源码/重链接义务 |
| Python / JS runtime / EJS | 取决于实际组件 | 每个 runtime 和脚本的许可、随包分发要求 |
| Kotlin / Compose | 通常 Apache-2.0 | Kotlin runtime、Compose、Skiko/JVM/传递依赖 |
| Microsoft 原生控件/SDK/运行时（按需） | 取决于具体 SDK 和发布物 | 源码许可、二进制重分发权、GPL 兼容性、系统 DLL 不随意打包 |
| SQLite 与数据访问库 | 取决于所选库 | 版本及绑定/传递依赖 |
| 字体/图标/媒体测试样本 | 各自授权 | 不分发未授权字体、品牌素材、媒体；保留原创源文件 |

实际发布清单字段：组件名称、版本、commit/tag、来源、哈希、平台 ABI、SPDX 许可、版权文本、构建参数、是否修改、对应源码地址及义务执行方式。依赖变更时更新清单。若存在不兼容或未确认的许可，阻止公开分发并选择合规替代方案。
