# Raven 实施基线

以 2026-12-13 规范包为起点，产品范围以 REQUIREMENTS 的 R01–R31 为准。本目录首次检查时只有规范和许可证，无源码、Git 元数据或现成的构建、CI、测试产物。内部版本单独编号。正式 1.0.0 依赖 T01–T20 及发布产物验收。

## 环境与工具链

| 项目 | 实际观察与选择 |
|---|---|
| Windows | x64 构建主机报告 NT 10.0.26300。Win10 22H2 的最低版本需另外实测。Compose Desktop 承载独立 FD1 UI。 |
| JDK | 默认 PATH 为 JDK 27。本地验证显式使用已安装的 JDK 17.0.12，包含 jpackage。未发现 WiX、VS 或 .NET SDK。 |
| Gradle / Kotlin | 候选 Gradle 9.6.0、Kotlin 2.4.21、AGP 9.3.1，采用官方 Android KMP library 插件。Maven Central、Google Maven 与 Gradle Plugin Portal 的对应端点已连通，完整依赖图以实际构建验证。 |
| Android | SDK 37.0、Build Tools 36.0.0、API 31 x86_64 镜像；ADB 无设备，未配置 AVD。compile/target 37、min 31，release 仅 ARM64。使用 AndroidX Material3 1.5.0 的官方 Expressive 主题与组件，动态配色走系统 API。 |
| 媒体工具 | PATH 无 yt-dlp、FFmpeg、FFprobe、Deno 或 Python。需独立落实可信来源、哈希、版本、运行验证和分发义务。JitPack 的 0.18.1 候选 Maven 路径返回 404，继续核对上游发布方式。 |
| 原生集成 | Microsoft 文档列出 Win32、WPF 和 WinForms 作为 XAML Islands 宿主。先用 Compose 实现 FD1，窄接口读取系统状态；只有原生嵌入在 Win10 与 Win11 实测通过才采用。 |

官方依据 [KMP 兼容矩阵](https://kotlinlang.org/docs/multiplatform-compatibility-guide.html)、[AGP 9.3](https://developer.android.com/build/releases/agp-9-3-0-release-notes)、[Compose 兼容性](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html)、[Material 3 版本](https://developer.android.com/jetpack/androidx/releases/compose-material3)、[XAML Islands](https://learn.microsoft.com/en-us/windows/apps/desktop/modernize/host-controls-existing-desktop-apps)、[yt-dlp EJS](https://github.com/yt-dlp/yt-dlp/wiki/EJS) 与 [FFmpeg 许可](https://ffmpeg.org/legal.html)。

## 内部实施顺序

| 工作 | 实施与退出证据 |
|---|---|
| 0 · 工具链 | 固定 Wrapper、JDK、依赖图及 ABI。实际运行 Gradle、双端编译和共享测试。分别探测 Windows 进程、Android 本地 Python/FFmpeg/QuickJS，以及实际 FFmpeg 配置。记录许可来源与未验证点。 |
| 1 · 契约及文件安全 | 建立共享链接、媒体、选项与任务契约。注入时间与时区，冻结 X 日期基名；先通过跨时区、重名与安全的自动化测试。Windows 和 Android 各自接入本地存储。 |
| 2 · 真实引擎通路 | 先接真实 yt-dlp 结构化解析和下载、FFmpeg 调色板转码、FFprobe 校验。验证 X 的逐媒体类型证据，使用授权样本测试三站、短链、静音视频与失败重用源。实现快速/详细与按站行为。T02–T05、T12。 |
| 3 · 队列与产物 | SQLite 持久化、有界并发、真实进度、降速、暂停取消、重试、历史及系统后台机制。文件与数据库对账、迁移、跨卷、SAF 和完成通知。T09、T12。 |
| 4 · 账号与批量 | DPAPI/Keystore、Cookie 范围与临时文件、账号检查、受允许的登录。分 P、合集、播放列表、X 多媒体，独立附件与 B 站弹幕。T07、T10、T11。 |
| 5 · 专属引擎与转换 | 完成补充引擎缺口、进程与系统代理验证、精确高级参数、转码预览、硬件能力短测试和 CPU 回退。T06、T08、T19。 |
| 6 · 更新与隐私 | 可信清单、验证、活动租约、锁定与回滚，Android 签名 APK 边界，版本化备份与脱敏诊断。T13、T16、T17。 |
| 7 · 完整双端体验 | Windows FD1 实际动效、系统减少动效、高对比、键盘、DPI、原生对话框、托盘。Android Expressive、API31 动态色、分享及无障碍。原创图标及双语资源。T03、T14、T18、T20。 |
| 8 · 集成与发布物 | 按 TESTING 的完整矩阵跑 CI 与平台验收，锁定组件合规，构建 Windows 安装/便携包与 Android 签名 APK，准备校验、源码和双语说明。T01、T15。只有通过首发门槛才准备 1.0.0。 |

## 关键风险的判断条件

- Android ARM64 必须在实际可用的 ARM64 环境验证。x86_64 可用于 UI 和 API 31 功能测试。若桥接附件缺少可核查的来源或 FFprobe 仍缺失，保留选型待验证并改用经过验证的本地运行方案。
- yt-dlp 对 X 的类型证据必须关联到具体媒体条目。无证据的输入保持未知。两种路径都要用受授权样本验收。
- 通用提取器需要验证重定向及实际连接目标。高级参数白名单、受控存储及媒体/凭据隔离在接入 UI 前生效。外部组件的系统代理行为需实测。
- 硬件加速记录 FFmpeg 构建、驱动和真实探测。WiX、Win10、ARM64、网站授权样本和正式签名环境各自记录验证状态。
- 所有构建和验收结果写入 BUILD_STATUS，测试有明确范围及失败原因。依赖、许可、组件分发和架构决策写入 ADR 及第三方清单。
