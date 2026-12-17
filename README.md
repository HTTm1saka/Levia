<p align="center">
  <img src="artwork/raven.png" width="112" alt="Levia Logo">
</p>

<h1 align="center">Levia</h1>

<p align="center">
  <b>全本地、跨平台的媒体下载与格式转换器 — 专为 Android & Windows 打造</b><br>
  <sub>把分享链接直接变成离线视频，把 X (Twitter) 动图和视频片段一键压成高画质真 GIF。</sub>
</p>

<p align="center">
  <a href="https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta"><img src="https://img.shields.io/github/v/release/HTTm1saka/Levia?include_prereleases&label=Release&color=3b82f6" alt="Release"></a>
  <img src="https://img.shields.io/badge/Platform-Android%2012%2B%20%7C%20Windows%20x64-10b981" alt="Platform">
  <img src="https://img.shields.io/badge/Core-Kotlin%20%2B%20yt--dlp%20%2B%20FFmpeg-7c3aed" alt="Tech Stack">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/HTTm1saka/Levia?color=f59e0b" alt="License"></a>
  <a href="https://github.com/HTTm1saka/Levia/stargazers"><img src="https://img.shields.io/github/stars/HTTm1saka/Levia?style=social" alt="Stars"></a>
</p>

<p align="center">
  <a href="#-为什么选择-levia">核心亮点</a> ·
  <a href="#-界面预览">界面预览</a> ·
  <a href="#-功能速览">功能速览</a> ·
  <a href="#-快速获取与本地构建">本地构建</a> ·
  <a href="#english">English</a>
</p>

---

你是否也受够了这些烦恼？
- 想存一张 **X (Twitter) 里的搞笑动图**，保存下来却发现是个发不出去的 `.mp4` 视频？
- 复制了 **B 站分享文案**，还得手动删掉一长串标题、括号和短链前后缀才能去下载？
- 想把本地视频剪成 **GIF 表情包**或转个格式，在线转换网站却**限大小、画质糊、加水印、还要排队上传**？

**Levia 把“多站点媒体下载”和“专业级本地格式转换”合二为一。**  
所有链接解析、音视频流合并与转码 **100% 在你的设备上本地完成**——零遥测、无广告、无自有云端账号，不上传任何文件，也不在后台偷偷监听剪贴板。仅用于你有权下载和处理的内容。

> ⭐ 如果 Levia 刚好解决了你的痛点，欢迎点一个 **Star** 支持项目持续进化！

---

## ✨ 为什么选择 Levia？

### 1. X (Twitter) 动图，直接存成真正的 GIF
X 上的所谓“GIF”本质上是没有音轨的 MP4 视频，很多工具只能原样存下 MP4。  
Levia 会自动识别推文中的 `animated_gif` 媒体实体，下载后**无缝转为真正的 `.gif` 动图**，发聊天、贴表情、写文档直接可用；需要时还能勾选「保留源文件」同时留下一份原画质视频。

### 2. 不止一个网站：原生适配 + yt-dlp 多站引擎
- **B 站分享文案直接粘**：复制带标题、`【】` 和 `b23.tv` / `bili2233.cn` 短链的整段分享文字，Levia 自动洗链提取；支持单视频、番剧、播放列表与合集选集（支持分批勾选下载）。
- **Android 系统分享直达**：在任意 App 中点击“分享”并选择 Levia，无需手动复制粘贴，打开即自动预解析。
- **多站点广泛兼容**：针对 **Bilibili**、**X (Twitter)**、**YouTube**（端到端验收测试中）做了专属识别优化，同时依托内置 **yt-dlp** 引擎支持**大量其他主流视频与媒体站点**——粘贴即解析，音视频分离流自动无损合并（MP4 / MKV）。

### 3. 比在线工具更强的内置本地转换器
不用额外装软件，也不用把视频传到陌生服务器上。打开「转换」页，直接把**刚下载的视频**或**手机/电脑里的本地文件**变成你想要的格式：
- **高画质视频转 GIF 引擎**：基于 FFmpeg 双通道调色盘（`palettegen` + `paletteuse`）与 Lanczos 缩放算法，告别传统转码的色块与噪点。
- **支持自由微调每一项参数**：自定义宽度（16–8192 px）、帧率（1–100 FPS）、色彩数（32 / 64 / 128 / 256 色）、4 种抖动算法（Automatic / Bayer / Floyd-Steinberg / None）、循环次数，以及精确到毫秒的片段截取。
- **全能音视频格式输出**：支持输出 **GIF、APNG、动态 WebP、MP4、MKV、WebM**，也支持一键提取高音质或无损音频（**MP3、FLAC、Opus、AAC/M4A**）。
- **硬件加速编码**：自动探测并调用 **NVIDIA NVENC / Intel QSV / AMD AMF / Android MediaCodec** 硬件编码，如遇驱动或环境不兼容会自动回退至 CPU (`libx264`)，兼顾速度与稳定性。

### 4. 为效率与隐私而生的细节体验
- **分站点独立预设**：例如设定「B 站默认最高 1080p」「其他站点默认仅提音频」，省去每次重复勾选；支持 `{title}`、`{platform}`、`{resolution}`、`{fps}`、`{codec}`、`{download_date}` 等自定义命名模板。
- **Android 现代原生体验**：Material 3 Expressive 设计，支持 **Material You 系统动态取色**、深浅色模式、最近下载上滑抽屉与封面预览、前台服务通知保活。
- **Windows 桌面级集成**：Windows 风格界面，支持**任务栏实时进度条**、关闭窗口自动缩小到**系统托盘后台运行**、任务完成系统弹窗提醒。
- **硬核隐私与安全边界**：仅使用系统网络与系统代理（不内置代理），支持 SHA-256 文件完整性校验、断点检查点恢复、内网/私有地址请求拦截，以及默认脱敏的本地诊断日志（绝不自动上传，14 天自动清理）。

---

## 📱 界面预览

<p align="center">
  <img width="29%" src="artwork/home.png" alt="粘贴分享文案与最近下载">
  <img width="29%" src="artwork/convert.png" alt="本地转换和 GIF 参数">
  <img width="29%" src="artwork/settings.png" alt="动态配色与站点预设">
</p>

<p align="center"><sub>Android 12 模拟器实拍 · 智能分享文案识别、专业级 GIF 参数调节、动态配色与站点预设</sub></p>

---

## 🛠 功能速览

| 能力模块 | 支持特性 |
| :--- | :--- |
| **链接识别** | B 站整段分享文案自动提取、`b23.tv`/`bili2233.cn` 短链、X 推文动图/视频、YouTube（测试中）、yt-dlp 通用站点 |
| **下载策略** | 快速预设（最高画质 / 1080p / 720p / 480p / 仅音频）与详细流选择、合集多 P 勾选、支持并发分片与限速参数 |
| **视频 & 动图格式** | `GIF`（调色盘优化 + 片段裁剪）、`APNG`、`WebP`、`MP4`、`MKV`、`WebM` |
| **音频提取** | `MP3`、`FLAC`（无损）、`Opus`、`AAC (M4A)` |
| **硬件加速** | 自动检测 `h264_nvenc` / `h264_qsv` / `h264_amf` / `h264_mediacodec`，失败自动无缝降级 `libx264` |
| **跨平台特性** | Android 12+ ARM64（分享菜单/动态取色/后台服务/封面抽屉）、Windows 10/11 x64（系统托盘/任务栏进度/完成通知）、中英双语 |

---

## 📦 快速获取与本地构建

> **当前版本状态（v0.1.0 Beta）**：本项目目前提供源码测试版与本地构建脚本（第三方原生库与运行时的分发合规材料仍在核对中，[查看分发材料核查进度](compliance/beta/README.md)）。下载页里的 `.ps1` 需要在 Windows 开发环境运行以生成 APK 和 MSI，手机无法直接安装脚本或源码 ZIP。

### 方式一：使用一键构建助手（推荐）

在 **Windows x64** 上准备：**PowerShell 7.4+、完整 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0**，并设置 `JAVA_HOME`、`ANDROID_HOME`。两个目标共用同一 Gradle 工程，首次构建需要联网并预留磁盘空间。

1. 在 [Beta 发布页](https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta) 下载 [Build-Levia-Beta.ps1](https://github.com/HTTm1saka/Levia/releases/download/v0.1.0-beta/Build-Levia-Beta.ps1) 和 `SHA256SUMS.txt`。
2. 在下载目录运行 `Get-FileHash ./Build-Levia-Beta.ps1 -Algorithm SHA256`，核对清单并阅读脚本。
3. 按需运行下方一条命令。脚本会下载并校验固定版本的源码 ZIP，调用 Gradle 编译，把结果写入当前目录的 `Levia-local`，不会自动安装或上传：

| 目标 | PowerShell 命令 | 输出 |
|---|---|---|
| **Android ARM64** | `./Build-Levia-Beta.ps1 -Target Android` | 本地调试签名 APK |
| **Windows x64** | `./Build-Levia-Beta.ps1 -Target Windows` | 本地 MSI |
| **两端** | `./Build-Levia-Beta.ps1 -Target Both` | APK 和 MSI |

**升级前请注意签名。** 自编译 APK 使用本机调试密钥，可能无法覆盖原内测包。请先备份重要数据，卸载会删除应用私有记录。脚本会打印临时工作区目录，构建后可自行清理。请勿将自建安装包直接用于再分发。

---

### 方式二：从源码手动构建与测试

<details>
<summary>展开查看完整的 Android / Windows 手动构建、单元测试与便携版打包命令</summary>

#### Android ARM64

使用 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0，设置 `JAVA_HOME` 与 `ANDROID_HOME`。

```powershell
./gradlew.bat :androidApp:assembleDebug -Pcompact
```

产物位于 `androidApp/build/outputs/apk/debug/androidApp-debug.apk`。本地调试签名无法覆盖使用其他密钥签名的包。卸载会删除应用私有数据。

#### Windows 构建与测试

使用 PowerShell 7.4+、JDK 17 和上述 Android SDK。准备脚本会下载依赖并校验哈希。请阅读[组件说明](THIRD_PARTY_NOTICES.md)。

```powershell
./scripts/Prepare-Windows.ps1
./gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test
./.raven-dev/python/python.exe -B fixtures/test_engine.py -v
./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :windowsApp:createDistributable
./scripts/Test-Windows.ps1
```

精简版使用 `./gradlew.bat :androidApp:assembleDebug -Pcompact`，可加 `-PemulatorTest` 构建独立的 x86_64 产物。Windows 便携目录完成构建和启动检查后可用 `./scripts/Compress-Windows.ps1` 生成 7z 包，要求 PATH 中有 `7z.exe`。解压完整目录后运行 `Levia.exe`。

Windows 可用 `./gradlew.bat :windowsApp:run` 启动。Android 默认构建 ARM64，API 31 x86_64 模拟器单独执行 `./gradlew.bat :androidApp:assembleDebug -PemulatorTest`。两种调试构建使用相同输出文件名，核对 ABI 后再安装。开发组件目录 `.raven-dev` 与构建产物已从版本控制排除。

在独立 API 31 x86_64 模拟器上执行 `./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite`。该命令使用独立应用 ID，测试后需重新执行默认 `assembleDebug` 恢复 ARM64 输出。设备测试生成自制媒体、检查同名保存后清理本次测试文件。

主动粘贴链接后，快速下载采用站点预设，详细配置可以选择媒体条目、流和格式。转换页读取主动选择的本地媒体。默认导出到用户下载目录下的 `Raven` 文件夹。Windows 本地状态保存在 `LOCALAPPDATA` 下的 `Raven` 子目录，Android 状态保存在应用私有目录。移除记录会保留媒体。

仅在拥有下载授权的本机环境执行 `./gradlew.bat :windowsApp:authorizedSmoke`，任务启动后从标准输入读取一条链接。该集成检查使用独立临时目录，退出时清理测试媒体。默认 CI 仅使用自制素材。

</details>

---

## 🗺 当前限制

- YouTube 的端到端验收和不同网络下的速度对比尚未完成。
- 账号管理、组件更新和备份仍在开发。
- 站点限制、地区及网络环境可能影响下载。
- 项目沿用早期名称 Raven 的应用 ID 和存储目录，以便保留原有数据。

## 💬 反馈

欢迎在 [Issues](https://github.com/HTTm1saka/Levia/issues) 反馈问题或建议，请提供系统版本、应用版本和复现步骤。公开反馈前请删除 IP、私人链接和凭据，切勿公开原始诊断日志。

---

## English

<p align="center">
  <b>A local-first media downloader and converter for Android 12+ (ARM64) and Windows (x64).</b>
</p>

**Levia** combines a multi-site media downloader (powered by `yt-dlp`) and a full-featured local converter (powered by `FFmpeg`) into one clean, privacy-respecting app. All link resolution, stream merging, and transcoding happen **100% locally on your device** — zero telemetry, no ads, no cloud accounts, and no web uploads.

### Key Highlights
- **True GIFs from X (Twitter)**: Automatically detects `animated_gif` entities on X and converts them into real, ready-to-share `.gif` files (with an option to keep the original video).
- **Local Video-to-GIF & Media Converter**: Two-pass `palettegen`/`paletteuse` GIF pipeline with Lanczos scaling, customizable width, FPS, color count (32–256), dithering algorithms, loop count, and millisecond-accurate trimming. Also converts local or downloaded files to **MP4, MKV, WebM, APNG, WebP**, or extracts audio to **MP3, FLAC, Opus, AAC (M4A)**.
- **Hardware-Accelerated Encoding**: Detects and uses NVIDIA NVENC, Intel QSV, AMD AMF, and Android MediaCodec with automatic CPU (`libx264`) fallback.
- **Smart Link & Share-Text Parsing**: Paste full share text (including Bilibili `b23.tv` / `bili2233.cn` short links, X/Twitter posts, YouTube, and other yt-dlp supported sites) or share directly via the Android Share Sheet. Supports per-site quality presets, filename templates, and multi-entry selection.
- **Polished Native UX**: Android 12+ Material You dynamic color, expandable recent downloads drawer with covers, and foreground transfer notifications; Windows taskbar progress bar, system tray mode, and completion alerts.

### Build Locally (Source Preview Beta)
This source-only beta includes a [Windows build helper](https://github.com/HTTm1saka/Levia/releases/download/v0.1.0-beta/Build-Levia-Beta.ps1) for locally generating an ARM64 debug APK and an x64 MSI. No prebuilt installer is attached while third-party native redistribution notices are finalized. Use **JDK 17**, **Android SDK Platform 37.0**, and **Build Tools 36.0.0**:

1. Download `Build-Levia-Beta.ps1` and `SHA256SUMS.txt` from the [v0.1.0-beta release page](https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta) and verify the SHA-256 hash.
2. Run `./Build-Levia-Beta.ps1 -Target Android`, `-Target Windows`, or `-Target Both`.
3. Or build manually with `./gradlew :androidApp:assembleDebug -Pcompact` (Android) / `./scripts/Prepare-Windows.ps1` and the Windows commands above. Use only media you have permission to download.

> **Current Limitations**: YouTube end-to-end support and network performance need further testing. Account management, component updates, and backups are incomplete. Remove private URLs, IP addresses, and credentials from issue reports.

---

## License

Levia source code is licensed under [GPL-3.0-only](LICENSE). The Gradle Wrapper uses [Apache-2.0](gradle/wrapper/LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md).
