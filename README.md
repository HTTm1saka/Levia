# Levia

**0.1.0 Beta · 源码预览版**

面向 Android 12+ ARM64 和 Windows x64 的本地媒体下载与转换工具。支持识别 B 站分享文案、下载视频、将 X 动图保存为 GIF。仅处理你有权下载的内容。

本次仅提供源码和构建脚本。第三方原生库和运行时的分发材料仍待核对。YouTube 在线下载和不同网络下的表现仍需验证。账号管理、组件更新和备份尚未完成。

## Android 快速构建

使用 JDK 17、Android SDK Platform 37.0 和 Build Tools 36.0.0，设置 JAVA_HOME 与 ANDROID_HOME。

```powershell
./gradlew.bat :androidApp:assembleDebug -Pcompact
```

产物位于 `androidApp/build/outputs/apk/debug/androidApp-debug.apk`。本地调试签名无法覆盖使用其他密钥签名的包。卸载会删除应用私有数据。

## Windows 构建与测试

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

Levia is a local media downloader and converter for Android 12+ ARM64 and Windows x64. This source-only beta includes build scripts. Use JDK 17, Android SDK Platform 37.0 and Build Tools 36.0.0. Run `./gradlew :androidApp:assembleDebug -Pcompact` for Android. For Windows, use the PowerShell commands above. Use only media you have permission to download.

YouTube support and network performance need further testing. Account management, component updates and backups are incomplete. Remove private URLs, IP addresses and credentials from issue reports.

## License

Levia source code is licensed under [GPL-3.0-only](LICENSE). The Gradle Wrapper uses [Apache-2.0](gradle/wrapper/LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md).
