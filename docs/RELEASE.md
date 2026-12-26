# 发布、构建与许可证

首发公开版本 1.0.0，全部已确认范围完成后统一发布。内部 CI 构建可按提交生成临时产物，但不发布公开阶段版本。正式渠道 GitHub Releases，不首发应用商店。实际创建仓库、公开推送、发布需要明确授权。

## 发布产物
- Windows x64 安装版（MSI 或 EXE，待打包验证）、ZIP 便携版，包含必要 JVM/原生运行时或安全安装流程，支持 Windows 10 22H2 与更新系统；便携数据目录行为在文档说明。
- Android arm64-v8a 签名 APK，minSdk31。正式签名密钥安全保管、备份并维持升级一致；不把密钥提交 Git。
- SHA-256 校验清单、版本和更新日志（中英）、安装/使用/构建文档、源代码及对应构建脚本、第三方许可与来源清单（按实际许可证提供必要对应源码/重链接或其他材料）。Windows 签名方式待定，未签名可能出现 SmartScreen 警告；不建议关闭系统防护。

## CI/CD
固定 Gradle Wrapper、JDK、Kotlin、AGP、Compose、SDK/NDK（若用）、依赖锁及组件清单，记录构建来源与版本。建议 jobs：validate -> shared tests -> Windows build/tests -> Android build/tests -> package -> license/security checks -> checksum -> manual approved publish。最小权限 token、受控签名 secrets、固定可信 actions 版本；PR 来自 fork 时不暴露密钥。发布仅从受保护 tag 或人工确认的工作流执行；失败不覆盖既有 release。

## 合规
Levia GPL-3.0，LICENSE 提供完整文本；实际代码采用一致的 SPDX 标识（GPL-3.0-only 为当前实施解释，若需 or-later 先确认兼容性）。复用 Seal 源码须保留许可、版权与修改说明，不使用 Seal 名称、图标作为本项目品牌。审查 youtubedl-android、yt-dlp 实际构建、FFmpeg 编译选项、编码器、Python/JS runtime、Kotlin、Compose、微软 SDK/控件及运行时的具体分发许可。GPL-3.0 不自动解决所有第三方许可兼容问题；遇到不兼容组件必须替换、调整集成方式或获得许可，不伪造兼容结论。见 THIRD_PARTY_NOTICES。

发布前核对 Android 应用 ID `org.ravenmedia.android`、签名和 Windows UpgradeCode，确保旧版可覆盖升级。源码命名空间 `org.leviamedia.android` 与应用 ID 分开维护。

## 1.0.0 起的本地签名

Android 使用独立的 Levia RSA 4096 证书，SHA-256 为 `936A5F377B5B6DB3C800B3B548035589B1ABD58C17374BE5C3D09922D60C83A3`。未做签名轮换。0.2.8 及以前使用调试证书的用户应先保存重要文件和设置，再卸载旧版并重装。卸载会清除应用私有数据，包括登录状态。发布说明及下载页须提示此事。此后始终沿用正式密钥。

在 Windows PowerShell 7 设置 JAVA_HOME（JDK 17）及 ANDROID_HOME（含 Build Tools 36.0.0），在仓库根目录依次执行，任何一步失败即停止。

```powershell
.\gradlew.bat --offline :androidApp:assembleRelease
if ($LASTEXITCODE) { throw 'Build failed' }
.\scripts\Sign-Android.ps1
```

仅分发 build/signed 下本次验证通过的 APK。不得再用 assembleDebug 加 compact 作为正式包。签名后生成 SHA256SUMS.txt。

**首次发布前备份**。本机目录为 `%LOCALAPPDATA%\LeviaSigning\Android`。password.dpapi 绑定当前 Windows 用户，单独复制目录不能保证换机恢复。在可信本机用下列命令将同一私钥导入离线介质上的新文件，按 keytool 提示设置独立强密码并另存至密码管理器。不要把密码发到聊天或写进脚本。用实际离线盘路径替换示例。恢复演练时核对备份的证书指纹并试签，保留原件。

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'LeviaSigning/Android'
$pass = Get-Content "$dir/password.dpapi" | ConvertTo-SecureString
try {
    $env:LEVIA_SOURCE_PASS = [Net.NetworkCredential]::new('', $pass).Password
    & "$env:JAVA_HOME/bin/keytool.exe" -importkeystore -srckeystore "$dir/levia.p12" -srcstorepass:env LEVIA_SOURCE_PASS -srcalias levia -destkeystore 'E:\Levia-backup.p12' -deststoretype PKCS12
    if ($LASTEXITCODE) { throw 'Backup failed' }
} finally { Remove-Item Env:LEVIA_SOURCE_PASS -ErrorAction SilentlyContinue }
& "$env:JAVA_HOME/bin/keytool.exe" -list -v -keystore 'E:\Levia-backup.p12'
```

Windows 暂时保留未签名 MSI，明确提示 SmartScreen 风险并提供 SHA-256。取得受信任代码签名证书后，将其安装到当前用户个人证书库，在 Windows SDK SignTool 可用时运行 `./scripts/Sign-Windows.ps1 -Msi <路径> -Thumbprint <证书指纹> -TimestampUrl <服务商的HTTPS时间戳地址>`，验签成功后重新生成校验清单。
