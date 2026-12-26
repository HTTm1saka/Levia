<p align="center"><img src="artwork/levia.png" width="88" alt="Levia"></p>
<h1 align="center">Levia</h1>
<p align="center"><a href="README.md">简体中文</a> · <a href="README.en.md">English</a></p>

<p align="center"><b>在 Android 和 Windows 上保存视频、音频和循环动图</b><br>
本地处理 · 无广告 · 零遥测 · 无需注册</p>

<p align="center">
  <a href="https://github.com/HTTm1saka/Levia/releases/tag/v0.2.7"><img src="https://img.shields.io/github/v/release/HTTm1saka/Levia?label=Release&color=3b82f6" alt="Release"></a>
  <img src="https://img.shields.io/badge/Platform-Android%2012%2B%20%7C%20Windows%20x64-10b981" alt="Platform">
  <img src="https://img.shields.io/badge/Core-Kotlin%20%2B%20yt--dlp%20%2B%20FFmpeg-7c3aed" alt="Kotlin, yt-dlp, FFmpeg">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/HTTm1saka/Levia?color=f59e0b" alt="License"></a>
  <a href="https://github.com/HTTm1saka/Levia/stargazers"><img src="https://img.shields.io/github/stars/HTTm1saka/Levia?style=social" alt="Stars"></a>
</p>

## 下载 Levia 0.2.7

| 系统 | 安装包 | 签名 |
| --- | --- | --- |
| Android 12+ · ARM64 | [下载 APK](https://github.com/HTTm1saka/Levia/releases/download/v0.2.7/Levia-0.2.7-arm64.apk) | 调试证书签名，已关闭调试，版本码 21 |
| Windows 10 22H2+ · x64 | [下载 MSI](https://github.com/HTTm1saka/Levia/releases/download/v0.2.7/Levia-0.2.7-windows-x64.msi) | 未签名，Windows 可能显示安全提示 |

[校验 SHA-256](https://github.com/HTTm1saka/Levia/releases/download/v0.2.7/SHA256SUMS.txt) · [发行说明与源码](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.7)

在「关于」页可手动检查更新。Android 签名不一致时无法覆盖安装，卸载会删除应用私有数据，请先备份。

## 0.2.7 更新 · 抖音分享链接

部分分享链接带有 `logo_name=aweme_diversion_search`，旧版会漏掉同一作品的公开播放版。新版能识别这个参数，仍会校验播放 ID，并保留原分享版供手动选择。

1. 复制整段抖音分享文案或短链，粘贴到 Levia 新建任务。旧任务会保留之前选定的版本。
2. 开启「无水印优先」，选择「最高画质」和自动选流。若同一播放组的另一档有更高码率的兼容 AAC 音轨，Levia 会提示下载两个版本并在本地合并为一个文件。
3. 确认所选版本再保存。没有合适的播放版时，自动选流可能回退到水印状态未知或带水印的版本。已嵌入画面的标记会保留。

## 把 X 动图存成循环 GIF

<p align="center">
  <img src="artwork/sunset.gif" width="640" alt="落日下的像素帆船">
  <br><sub>自制示例，使用 Levia 的 GIF 编码参数 · 4 s · 15 fps · 139 KiB</sub>
</p>

X（Twitter）经常用 MP4 传输动图。在 Android 分享菜单选择 Levia，或在 Windows 粘贴帖子链接。对 X 标为动图的内容，Levia 默认在本机生成调色板，导出无限循环的 GIF。聊天有大小限制时，可以调小宽度或降低帧率。勾选「保留源文件」可同时保存原视频。

普通静音视频仍按视频保存。X 视频和动图按任务创建时间命名，同一分钟内自动编号。

## 下载选项

| 用途 | 可用选项 |
| --- | --- |
| 识别链接 | B 站分享文案、`b23.tv` 和 `bili2233.cn` 短链、抖音单条视频和图集、X、YouTube（测试中）及 yt-dlp 通用站点 |
| 挑选内容 | 勾选分 P、合集条目或图集图片。可按站点记住最高画质、1080p、720p、480p 或仅音频预设，也可手动选流、设置分片并发和限速。 |
| 保留画质 | 直接复制选中的视频流，自动模式优先 MP4，必要时用 MKV。 |
| 仅音频 | 优先下载独立音轨，需要下载完整视频时先询问。支持 MP3、FLAC、Opus 和 AAC (M4A)。 |
| 字幕 | 可选一条字幕单独保存，默认关闭。 |
| 系统集成 | Android 支持分享菜单、动态配色、后台服务和封面抽屉。Windows 支持系统托盘、任务栏进度和完成通知。两端均支持中英文。 |

### B 站账号画质

Android 可在「设置 → 网站预设 → BILIBILI」选择「网页登录 B 站」，在官方页面登录后保存。也可在视频的「下载设置」中登录，选择「保存并用于本次解析」。系统 WebView 打开登录页，保存前通过 HTTPS 验证会话，失败时保留原凭据。

两端都可在「高级参数 → Cookie」粘贴 `SESSDATA` 值、含该值的 Cookie 请求头，或导入 `cookies.txt`。Levia 只将 `SESSDATA` 加密保存在本机，请勿分享。默认匿名，可切换到「Cookie · 最高画质」。若希望快速下载使用账号，在站点预设中开启「B 站默认使用 Cookie」并选择最高画质。实际档位取决于视频和账号权限。

## Android 界面预览

<p align="center">
  <img width="29%" src="artwork/home.png" alt="首页与最近下载">
  <img width="29%" src="artwork/settings.png" alt="设置与站点预设">
</p>

左图为首页与最近下载，右图为设置与站点预设。向上或向下拖动最近下载面板，达到可拖动距离的 20% 后松手即可展开或收起。键盘打开时会先收起键盘。

## 从源码构建

在 Windows x64 上安装 PowerShell 7.4+、完整 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0。设置 `JAVA_HOME` 和 `ANDROID_HOME`。两个平台共用 Gradle 工程，首次构建需要网络和足够的磁盘空间。

先阅读[原生组件构建说明](docs/NATIVE_BUILD.md)和[第三方组件说明](THIRD_PARTY_NOTICES.md)，准备指定组件，再从项目根目录校验并恢复依赖。旧版构建助手只适用于历史版本。

```powershell
python scripts/restore-native.py
```

<details>
<summary>展开 Android 和 Windows 构建、测试与打包命令</summary>

### Android ARM64

```powershell
./gradlew.bat :androidApp:assembleDebug -Pcompact
```

精简版输出到 `androidApp/build/outputs/apk/debug/androidApp-debug.apk`。默认 ABI 是 ARM64。添加 `-PemulatorTest` 可构建 API 31 x86_64 模拟器版本，文件名相同，安装前请核对 ABI。

以下设备测试使用独立应用 ID 和自制素材，验证重名保存后清理测试文件。请在独立模拟器上运行，之后重新构建 ARM64 版。

```powershell
./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite
```

### Windows 与跨平台测试

准备脚本会下载依赖并核对哈希。

```powershell
./scripts/Prepare-Windows.ps1
./gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test
./.raven-dev/python/python.exe -B fixtures/test_engine.py -v
./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :windowsApp:createDistributable :windowsApp:packageMsi
./scripts/Test-Windows.ps1
```

运行 `./gradlew.bat :windowsApp:run` 启动桌面版。启动检查通过后，若 PATH 中有 `7z.exe`，可用 `./scripts/Compress-Windows.ps1` 生成便携包。完整解压后运行 `Levia.exe`。开发目录 `.raven-dev` 和构建产物已排除在版本控制之外。

仅对获授权的内容运行 `./gradlew.bat :windowsApp:authorizedSmoke`。从标准输入提供一个链接，检查结束后会清理独立临时目录中的测试媒体。默认 CI 仅使用自制素材。

</details>

## 数据与限制

- 链接解析和媒体处理在本机完成。Levia 不监听剪贴板。抖音和 B 站支持可选本地授权，默认匿名。请仅下载和处理有权使用的内容。
- 默认保存到下载目录下的 `Raven` 文件夹。移除记录会保留媒体。Windows 状态位于 `LOCALAPPDATA` 下的 `Raven` 子目录，Android 状态位于应用私有目录。
- 为兼容升级和已有数据，保留 Android 应用 ID `org.ravenmedia.android`、桌面快捷方式入口、密钥别名、Windows 偏好节点及原存储目录。
- 站点限制、地区和网络可能影响下载。YouTube 端到端验证、跨网络速度对比、组件更新和备份尚未完成。详见[测试记录](docs/TESTING.md)。

## 反馈

请在 [Issues](https://github.com/HTTm1saka/Levia/issues) 提供系统版本、应用版本和复现步骤。公开前移除 IP 地址、私人链接和凭据，请勿上传原始诊断日志。

## 许可

Levia 源码采用 [GPL-3.0-only](LICENSE)，Gradle Wrapper 采用 [Apache-2.0](gradle/wrapper/LICENSE)。另见[第三方组件说明](THIRD_PARTY_NOTICES.md)。
