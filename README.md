<p align="center"><img src="artwork/raven.png" width="104" alt="Levia 蓝鲸"></p>

<h1 align="center">Levia</h1>

<p align="center">把分享链接变成能离线看的视频，把喜欢的片段存成真正的 GIF。</p>
<p align="center"><a href="https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta">0.1.0 Beta</a> · <a href="#本地构建">本地构建</a> · <a href="https://github.com/HTTm1saka/Levia/issues">反馈问题</a> · <a href="#english">English</a></p>

Levia 是一款面向 **Android 12+ 和 Windows x64** 的开源媒体下载与转换工具。链接在设备上解析，转换也在本地完成，无需把文件上传到转换网站。仅用于你有权下载和处理的内容。

> **当前提供源码测试版和本地构建脚本。** 下载页里的 `.ps1` 需要在 Windows 开发环境运行。它能生成 APK 和 MSI，手机无法直接安装脚本或源码 ZIP。[查看分发材料核查进度](compliance/beta/README.md)

<p align="center">
  <img width="29%" src="artwork/home.png" alt="粘贴分享文案与最近下载">
  <img width="29%" src="artwork/convert.png" alt="本地转换和 GIF 参数">
  <img width="29%" src="artwork/settings.png" alt="动态配色与站点预设">
</p>

<p align="center"><sub>Android 12 模拟器实拍 · 首页、格式转换和站点预设</sub></p>

## 试试这几个用法

- **直接粘贴 B 站分享文案。** 复制带标题、括号和短链接的整段文字，Levia 会识别其中的链接。在 Android 上粘贴后就开始解析，可以先确认站点预设，也可以等画质列表出现再选。
- **把 X 动图存成 GIF。** 对已识别的动图，Levia 会转换媒体格式。想让动图小一些，可以在转换页调低宽度、帧率或颜色数。
- **给每个站点设不同偏好。** 例如 B 站默认最高 1080p，另一个站点默认只提取音频。每次开始前仍可调整。
- **随手查看最近下载。** Android 首页上滑或点箭头展开记录，下滑收起。可用时会显示封面。支持系统动态配色、深色模式和中英文界面。

已有本地视频？打开「转换」，选好 GIF、MP4、WebM 或音频格式和参数，再选择文件即可。可用的编码器和格式组合取决于平台组件。

## 本地构建

在 Windows x64 上准备 **PowerShell 7.4+、完整 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0**。设置 `JAVA_HOME`、`ANDROID_HOME`。两个目标共用同一 Gradle 工程。首次构建需要联网，并预留磁盘空间。

1. 在 [Beta 发布页](https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta) 下载 [Build-Levia-Beta.ps1](https://github.com/HTTm1saka/Levia/releases/download/v0.1.0-beta/Build-Levia-Beta.ps1) 和 `SHA256SUMS.txt`。
2. 在下载目录运行 `Get-FileHash ./Build-Levia-Beta.ps1 -Algorithm SHA256`，核对清单并阅读脚本。
3. 按需运行下方一条命令。脚本会下载并校验固定版本的源码 ZIP，调用 Gradle 编译，把结果写入当前目录的 `Levia-local`。不会自动安装或上传。

| 目标 | PowerShell 命令 | 输出 |
|---|---|---|
| Android ARM64 | `./Build-Levia-Beta.ps1 -Target Android` | 本地调试签名 APK |
| Windows x64 | `./Build-Levia-Beta.ps1 -Target Windows` | 本地 MSI |
| 两端 | `./Build-Levia-Beta.ps1 -Target Both` | APK 和 MSI |

**升级前请注意签名。** 自编译 APK 使用本机调试密钥，可能无法覆盖原内测包。请先备份重要数据，卸载会删除应用私有记录。脚本会打印临时工作区目录，构建后可自行清理。请勿将自建安装包直接用于再分发。

## 当前限制

YouTube 的端到端验收和不同网络下的速度对比尚未完成。账号管理、组件更新和备份仍在开发。站点限制、地区及网络环境可能影响下载。项目沿用早期名称 Raven 的应用 ID 和存储目录，以便保留原有数据。

## 从源码手动构建


### Android ARM64

使用 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0，设置 JAVA_HOME 与 ANDROID_HOME。

```powershell
./gradlew.bat :androidApp:assembleDebug -Pcompact
```

产物位于 `androidApp/build/outputs/apk/debug/androidApp-debug.apk`。本地调试签名无法覆盖使用其他密钥签名的包。卸载会删除应用私有数据。

### Windows 构建与测试

使用 PowerShell 7.4+、JDK 17 和上述 Android SDK。准备脚本会下载依赖并校验哈希。请阅读[组件说明](THIRD_PARTY_NOTICES.md)。

```powershell
./scripts/Prepare-Windows.ps1
./gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test
./.raven-dev/python/python.exe -B fixtures/test_engine.py -v
./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :windowsApp:createDistributable
./scripts/Test-Windows.ps1
```

精简版使用 `./gradlew.bat :androidApp:assembleDebug -Pcompact`，可加 `-PemulatorTest` 构建独立的 x86_64 产物。Windows 便携目录完成构建和启动检查后可用 `./scripts/Compress-Windows.ps1` 生成 7z 包，要求 PATH 中有 7z.exe。解压完整目录后运行 Levia.exe。

Windows 可用 `./gradlew.bat :windowsApp:run` 启动。Android 默认构建 ARM64，API 31 x86_64 模拟器单独执行 `./gradlew.bat :androidApp:assembleDebug -PemulatorTest`。两种调试构建使用相同输出文件名，核对 ABI 后再安装。开发组件目录 .raven-dev 与构建产物已从版本控制排除。

在独立 API 31 x86_64 模拟器上执行 `./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite`。该命令使用独立应用 ID，测试后需重新执行默认 assembleDebug 恢复 ARM64 输出。设备测试生成自制媒体、检查同名保存后清理本次测试文件。

主动粘贴链接后，快速下载采用站点预设，详细配置可以选择媒体条目、流和格式。转换页读取主动选择的本地媒体。默认导出到用户下载目录下的 Raven 文件夹。Windows 本地状态保存在 LOCALAPPDATA 下的 Raven 子目录，Android 状态保存在应用私有目录。移除记录会保留媒体。

仅在拥有下载授权的本机环境执行 `./gradlew.bat :windowsApp:authorizedSmoke`，任务启动后从标准输入读取一条链接。该集成检查使用独立临时目录，退出时清理测试媒体。默认 CI 仅使用自制素材。

## 反馈

请提供系统版本、应用版本和复现步骤。公开反馈前请删除 IP、私人链接和凭据，切勿公开原始诊断日志。

## English

Levia is a local media downloader and converter for Android 12+ ARM64 and Windows x64. This source-only beta includes a [Windows build helper](https://github.com/HTTm1saka/Levia/releases/download/v0.1.0-beta/Build-Levia-Beta.ps1) for locally generating an ARM64 debug APK and an x64 MSI. No prebuilt installer is attached. Use JDK 17, Android SDK Platform 37.0 and Build Tools 36.0.0. Run `./gradlew :androidApp:assembleDebug -Pcompact` for Android. For Windows, use the PowerShell commands above. Use only media you have permission to download.

YouTube support and network performance need further testing. Account management, component updates and backups are incomplete. Remove private URLs, IP addresses and credentials from issue reports.

## License

Levia source code is licensed under [GPL-3.0-only](LICENSE). The Gradle Wrapper uses [Apache-2.0](gradle/wrapper/LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md).

