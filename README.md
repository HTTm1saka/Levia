<p align="center">
  <img src="artwork/levia.png" width="88" alt="Levia Logo">
</p>

<h1 align="center">Levia</h1>

<p align="center">
  <b>把 X（Twitter）上的动图，直接存成会循环播放的 GIF</b><br>
  <sub>Android 和 Windows 上的视频、音频与动图下载器 · 本地处理 · 无广告 · 零遥测</sub>
</p>

<p align="center">
  <a href="https://github.com/HTTm1saka/Levia/releases/tag/v0.2.4"><img src="https://img.shields.io/github/v/release/HTTm1saka/Levia?label=Release&color=3b82f6" alt="Release"></a>
  <img src="https://img.shields.io/badge/Platform-Android%2012%2B%20%7C%20Windows%20x64-10b981" alt="Platform">
  <img src="https://img.shields.io/badge/Core-Kotlin%20%2B%20yt--dlp%20%2B%20FFmpeg-7c3aed" alt="Tech Stack">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/HTTm1saka/Levia?color=f59e0b" alt="License"></a>
  <a href="https://github.com/HTTm1saka/Levia/stargazers"><img src="https://img.shields.io/github/stars/HTTm1saka/Levia?style=social" alt="Stars"></a>
</p>

<p align="center">
  <a href="https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/Levia-0.2.4-arm64.apk"><b>下载 Android APK · 21.6 MB</b></a> ·
  <a href="https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/Levia-0.2.4-windows-x64.msi"><b>下载 Windows MSI · 118.3 MB</b></a><br><br>
  <a href="#gif">动图示例</a> ·
  <a href="#-界面预览">界面预览</a> ·
  <a href="#-功能速览">功能速览</a> ·
  <a href="#-快速获取与本地构建">下载与构建</a> ·
  <a href="#english">English</a>
</p>

<p align="center">
  <sub>0.2.4 · Android 12+ ARM64 调试签名 · Windows 10 22H2+ x64 未签名</sub>
</p>

<a id="gif"></a>
<p align="center">
  <img src="artwork/sunset.gif" width="640" alt="像素风帆船在落日下随波起伏，海面反光不断闪烁">
  <br><sub>自制示例 · 使用 Levia 的 GIF 编码参数生成 · 4 秒 · 15 帧/秒 · 139 KiB</sub>
</p>

## 从一条帖子到一张 GIF

X 上的动图常以 MP4 传输。Levia 识别到 X 标记的动图后，默认在你的设备上生成 **可以直接插进聊天、笔记和文档的 `.gif` 文件**。

1. **分享帖子**　Android 上点「分享」选择 Levia，或在电脑上粘贴帖子链接。
2. **选好尺寸**　想快点发出去，就用默认设置。聊天有文件大小限制时，可以调小宽度或降低帧率。
3. **保存动图**　Levia 自动生成调色板并设置无限循环。想把原视频也留下，勾选「保留源文件」即可。

普通静音视频仍按视频保存。X 视频和动图按下载任务创建时间命名，同一分钟保存多张会自动编号，文件名里不会塞进整段推文。

## 只下你想要的部分

| 你想做什么 | Levia 怎么帮你 |
| --- | --- |
| **收藏 B 站教程里的几集** | 整段粘贴分享文案，标题和短链一起复制也行。解析后勾选想看的分 P 或合集条目。 |
| **把访谈带上地铁听** | 选「仅音频」，优先只下载音轨。如果必须下载完整视频才能提取音频，会先问你。 |
| **保留视频原有画质** | 直接复制选中的视频流，省去重新编码的时间和画质损失。自动模式优先 MP4，必要时用 MKV。 |
| **单独保存字幕** | 选择一条可用字幕，和视频分开保存。可以直接打开字幕文件查找台词。 |

常用的选择可以**按站点记住**。比如 B 站最高下到 1080p，另一个常听访谈的网站默认只下音频。

链接解析和媒体处理都在本机完成。Levia 不监听剪贴板，也无需注册 Levia 账号。请仅下载和处理你有权使用的内容。

## 📱 界面预览

<p align="center">
  <img width="29%" src="artwork/home.png" alt="粘贴分享文案与最近下载">
  <img width="29%" src="artwork/settings.png" alt="动态配色与站点预设">
</p>

<p align="center"><sub>Android 界面预览 · 左图为首页与最近下载，右图为设置与站点预设</sub></p>

---

## 0.2.4 · 批量下载与图集重试

- 图集、分 P 和普通多链接按批入队。写入失败时整批回滚，重试不会重复添加前几项。
- 抖音图集入队失败时自动撤销本次目录预留。Windows 仅清理本次创建的空图集目录，Android 释放私有占位文件。已有文件和已入队任务的目录不受影响。
- Android 通知和 Windows 托盘优先显示正在下载的任务。批量入队、启动恢复和清空任务日志时减少重复写入与界面刷新。

### 抖音图集下载

- 可粘贴抖音图文分享文案、短链或移动分享链接。修复部分图集提示找不到作品的问题。
- 下载图片时优先使用同一图片的常规节点，减少区域节点连接超时。图片不重新编码，按作品中的位置编号。单张失败时可手动重试。
- Windows 安装包只保留 x64 所需的 JNA 原生库，移除了文档截图。升级后原有下载目录不变。

### 抖音自动无损合并

- **自动无损合并**：新建普通抖音视频任务并保持「无水印优先」「最高画质」和自动选流时，如果同一播放标识的另一个无水印版本有更高码率的可用 AAC 音轨，确认页会提示下载两个版本。视频和音频都直接复制，不重新编码，最终只输出一个文件。
- **谨慎触发**：只在同一播放标识、时长差不超过 80 ms、音轨可验证且码率更高时配对；手动选流、指定画质上限、仅音频或缺少可靠码率时不跨版本合并。两个版本时间轴不匹配、已选版本丢失或第二音轨不再更优时任务失败并要求重选；第二份下载中断也会使任务失败，未启用失败自动重试。
- **其他更新**：解析失败（尚未生成任务）也会留在本地诊断中；开启详细请求日志后记录解析与下载请求的脱敏轨迹。合集全选、关于页与大陆抖音图集等 0.2.0 功能保持不变。
- **尚未验收**：API 31 模拟器在线双流测试在下载阶段遇到 `TLS_EOF` / `TLS_ERROR`，未完成自动合并与保存读回；未运行本地双文件回放，也没有 ARM64 真机结果。电脑端已用授权样本确认两档公开源与双流下载，但自动合并成品尚未完成 App 级验收。详见 [抖音自动合并交接](docs/DOUYIN_AUTO_MERGE_HANDOFF.md)。

## 🛠 功能速览

| 能力模块 | 支持特性 |
| :--- | :--- |
| **链接识别** | B 站整段分享文案自动提取、`b23.tv`/`bili2233.cn` 短链、X 推文动图/视频、YouTube（测试中）、yt-dlp 通用站点 |
| **下载策略** | 快速预设（最高画质 / 1080p / 720p / 480p / 仅音频）与详细流选择、合集多 P 勾选、支持并发分片与限速参数 |
| **视频与动图** | MP4、MKV、GIF |
| **音频提取** | `MP3`、`FLAC`、`Opus`、`AAC (M4A)` |
| **字幕** | 可选独立文件，默认关闭 |
| **跨平台特性** | Android 12+ ARM64（分享菜单/动态取色/后台服务/封面抽屉）、Windows 10/11 x64（系统托盘/任务栏进度/完成通知）、中英双语 |

---

## 📦 快速获取与本地构建

### 下载安装包 · v0.2.4

| 平台 | 直接下载 | 签名 |
| --- | --- | --- |
| Android 12 及以上 · ARM64 | [APK（21.63 MB）](https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/Levia-0.2.4-arm64.apk) | Android 调试签名 |
| Windows 10 22H2 及以上 · x64 | [MSI（118.25 MB）](https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/Levia-0.2.4-windows-x64.msi) | 未签名 |

可在「关于」页检查更新，或使用上方链接手动下载。安装前可用 [SHA-256 校验清单](https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/SHA256SUMS.txt) 核对文件。Android 旧版签名不同会导致覆盖安装失败，卸载前请先备份数据。Windows 可能显示安全提示。

[查看更新日志、对应源码和第三方许可](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.4)

### 从源码构建

从源码构建需要单独准备原生组件。请先阅读[构建说明](docs/NATIVE_BUILD.md)，再运行下方命令。旧版构建助手仅用于历史版本。

在项目根目录运行 `python scripts/restore-native.py`，校验并恢复本地依赖。

### 开发环境

在 **Windows x64** 上准备：**PowerShell 7.4+、完整 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0**，并设置 `JAVA_HOME`、`ANDROID_HOME`。两个目标共用同一 Gradle 工程，首次构建需要联网并预留磁盘空间。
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

主动粘贴链接后，快速下载采用站点预设，详细配置可以选择媒体条目、流和格式。默认导出到用户下载目录下的 `Raven` 文件夹。Windows 本地状态保存在 `LOCALAPPDATA` 下的 `Raven` 子目录，Android 状态保存在应用私有目录。移除记录会保留媒体。

仅在拥有下载授权的本机环境执行 `./gradlew.bat :windowsApp:authorizedSmoke`，任务启动后从标准输入读取一条链接。该集成检查使用独立临时目录，退出时清理测试媒体。默认 CI 仅使用自制素材。

</details>

---

## 🗺 当前限制

- YouTube 的端到端验收和不同网络下的速度对比尚未完成。
- 默认匿名下载，开发版仅对抖音提供手动授权。组件更新和备份尚未完成。
- 站点限制、地区及网络环境可能影响下载。
- 为支持覆盖升级和读取原有数据，Levia 保留 Android 应用 ID `org.ravenmedia.android`、桌面快捷方式入口、密钥别名、Windows 偏好节点和原有存储目录。开发目录 `.raven-dev` 与已校验的构建输入压缩包路径一致。

## 💬 反馈

欢迎在 [Issues](https://github.com/HTTm1saka/Levia/issues) 反馈问题或建议，请提供系统版本、应用版本和复现步骤。公开反馈前请删除 IP、私人链接和凭据，切勿公开原始诊断日志。

---

## English

### What's new in 0.2.4

Levia saves each confirmed batch of album items, playlist entries or ordinary links in one transaction. If saving fails, retrying no longer duplicates earlier entries. Windows removes the empty album folder created for that submission. Android releases the private name reservation. Existing files and committed downloads stay intact.

Android notifications and the Windows tray now prioritize active downloads over waiting items. Batch submission, startup recovery and log cleanup require fewer writes and UI updates.

### Douyin photo posts

Douyin photo posts now resolve through the mobile note page. When available, Levia selects a standard CDN address for the same image to reduce connection timeouts. Images keep their positions and are saved without re-encoding. You can retry individual failed items. The Windows installer drops unused JNA binaries and documentation images.

### Douyin lossless audio pairing

With the default "no watermark first", "highest quality" and automatic stream selection, Levia downloads a second clean rendition when it carries a higher-bitrate AAC track for the same playback, then copies the best video and audio without re-encoding. Manual selection, quality caps, audio-only mode and missing audio data skip pairing. Failed lookups now persist locally in diagnostics. Android end-to-end merge validation is still pending: the API 31 emulator run hit TLS errors during download and no ARM64 device run was performed; the desktop app was verified to download both authorized sample renditions. See [the Douyin auto-merge handoff](docs/DOUYIN_AUTO_MERGE_HANDOFF.md).

### Save X animations as looping GIFs

Share an X (Twitter) post to Levia on Android or paste the link on Windows. When X identifies the clip as an animation, Levia creates a looping GIF on your device. Adjust the width and frame rate to fit a chat upload limit, or keep the original MP4 alongside it. [See the sample GIF](#gif).

- **Pick individual episodes.** Paste a full Bilibili share message and select the parts you want.
- **Save data on audio downloads.** Levia prefers separate audio tracks and asks before fetching a full video to extract audio.
- **Keep the selected video quality.** Levia copies the video stream into MP4 or MKV without re-encoding it. Save a subtitle track as a separate file if available.

No ads, telemetry or clipboard monitoring. Use only media you have permission to download.

### Download v0.2.4

- [Android 12+ ARM64 · APK](https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/Levia-0.2.4-arm64.apk) — debug-signed. Back up your data before uninstalling a build with a different signature.
- [Windows 10 22H2+ x64 · MSI](https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/Levia-0.2.4-windows-x64.msi) — unsigned. Windows may display a security warning.

[SHA-256 checksums](https://github.com/HTTm1saka/Levia/releases/download/v0.2.4/SHA256SUMS.txt) · [Release notes, sources and licenses](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.4)

### Build locally

Prepare the [pinned native inputs](docs/NATIVE_BUILD.md) before running the Gradle commands above. Use only authorized media.
YouTube end-to-end validation and network performance checks remain open. Remove personal data from issue reports.

---

## License

Levia source code is licensed under [GPL-3.0-only](LICENSE). The Gradle Wrapper uses [Apache-2.0](gradle/wrapper/LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md).
