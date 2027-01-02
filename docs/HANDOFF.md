# Levia 开发交接

## 正式版发布规则

自 `v0.2.1` 起，后续公开发布一律使用正式版，不再发布 Beta 或其他预发布版本。客户端会过滤预发布标签和标题，仅将 GitHub Release 标为 Latest 仍可能导致用户查不到更新。旧交接记录中的 Beta 命名仅供历史核对。

1. 双端统一使用递增的三段式版本号 `X.Y.Z`，同步更新 `gradle.properties` 中的 `leviaVersion` 并递增 Android `versionCode`。
2. **发布前先压缩应用体积。** Android 用 `:androidApp:assembleRelease` 构建，确认已启用 R8 代码压缩、资源裁剪和 `compactEngine` 引擎压缩。按[正式签名流程](RELEASE.md#100-起的本地签名)签名后，对待上传的 ARM64 APK 运行 `python scripts/check-apk-size.py <APK 路径>`。APK 上限为 21,000,000 字节，首次启动后可计文件的估算上限为 100,000,000 字节。超限时先优化、重新构建并复检，通过后再上传。记录 APK 和 Windows MSI 的实际大小，与上一正式版比较。
3. GitHub 标签使用 `vX.Y.Z`，标题使用 `Levia X.Y.Z` 加更新摘要。正式发布时关闭 Draft 和 Pre-release，设为 Latest。
4. 每个平台各上传一个安装包，分别命名为 `Levia-X.Y.Z-arm64.apk` 和 `Levia-X.Y.Z-windows-x64.msi`。更新检查会排除文件名含 `debug` 或 `test` 的附件。同步上传 `SHA256SUMS.txt`，更新 README 中英文下载链接，并如实说明签名状态。
5. 发布后用 GitHub 实际返回的发布数据验证双端更新检查。旧版应识别新版本并取得对应安装包链接，当前版应显示已是最新。回下载两个安装包并核对 SHA-256。

## 0.2.6 · 2026-12-26 · Android 网页登录 B 站与最近下载手势

[Levia v0.2.6](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.6) 对应提交 `88e7b1a3c27bb70fe5381b699407bf5dce91b392`，标签 `v0.2.6`，GitHub Release 为非 Draft、非 Pre-release 的 Latest 正式版。同日较早的 `v0.2.5-bili-login.1` 测试预发布及其标签已清理，远端仅保留正式版记录。

- Android 可在「设置 → 网站预设 → BILIBILI」或视频的「下载设置」中打开 B 站手机网页登录，复用系统 WebView。保存前通过 HTTPS 登录接口校验会话，失败保留旧凭据；只将 `SESSDATA` 加密保存在本机，默认匿名。Windows 和 Android 保留手动导入。用户协议和隐私政策链接随表单排列、可点开阅读并返回，也可在系统浏览器打开去参数后的官方地址。详见 [ADR 0009](adr/0009-android-bili-login.md)。
- 最近下载面板按可拖动距离的 20% 双向吸附；键盘打开时先收起键盘再展开。实际实现和验证边界见 [测试记录](TESTING.md) 与 [构建记录](BUILD_STATUS.md)。
- 发布前在 Windows x64、JDK 17.0.12 离线通过 Python 39、共享 JVM 39、Android 主机 18、Windows 15 项测试，Lint 0 错误、22 条警告；Windows 分发包启动退出正常。只读 RavenApi31（API 31 x86_64）模拟器通过 `BiliLoginTest` 2 项、`DeviceTest` 18 项；`BiliLoginSmoke` 在 1080x2200 / 字体 1.0 下 2 项通过，在 900x1600 / 字体 1.3 下 `mobileForm` 通过。小屏高字体的 `agreementLinks` 在重复进入协议后遇到 B 站「验证码_哔哩哔哩」风控页并失败，未绕过验证，也未记为通过。
- APK 为 `Levia-0.2.6-arm64.apk`，21,660,825 字节，SHA-256 `c19d129022be5cf2d6f89719bd17127df771ce056658e4ad36f5d64716109204`；versionCode 20、versionName 0.2.6、仅 ARM64，已关闭调试，调试证书 SHA-256 `11631a4ec874076b45ce08dbd425c5b838fc6a4a2eb64000378d03d2d3cdbe56`，与 0.2.5 一致。Windows 安装包为 `Levia-0.2.6-windows-x64.msi`，118,275,247 字节，SHA-256 `f79e30abacb4c8cb915adaf127bf15a490a99aa680625e6cf24be153cef2b758`，ProductVersion 0.2.6，未签名，UpgradeCode `{1EC6ECA3-8140-3336-95D5-459DF2AC0A10}` 与 0.2.5 一致。归档和引擎校验通过，记录在 `build/release-026/`。
- 发布后从公开 URL 回下载两个安装包与 `SHA256SUMS.txt` 均得到 HTTP 200，散列同本地并且与 GitHub 资产摘要一致。以实时 Releases API 响应调用客户端 `Releases.evaluate`：Android 和 Windows 的 0.2.5 均返回 `NEW_VERSION` / `v0.2.6` 并指向各自安装包，0.2.6 均返回 `CURRENT`。未验证真实账号登录、会员画质、Android 真机、Windows 实机安装或双端覆盖安装。

## 0.2.5 · 2026-12-26 · B 站可选授权与账号画质

[Levia v0.2.5](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.5) 对应提交 `a55d940c2bdd765fca9d5543f31c78331e8e51b5`，标签 `v0.2.5`，GitHub Release 为非 Draft、非 Pre-release 的 Latest 正式版。用户手动导入 `SESSDATA` 值、完整 Cookie 请求头或 Netscape `cookies.txt`；凭据独立加密保存，默认匿名，可在 B 站预览中切换匿名/账号画质，并可在站点预设中单独开启快速下载默认使用 Cookie。实现边界见 [ADR 0008](adr/0008-bili-cookie.md) 与[安全规范](SECURITY.md)。

- 发布前补查修正了直接粘贴 DevTools 原始值中带 `*` 的 `SESSDATA` 被拒绝的问题，`BiliCookiesTest` 与测试令牌覆盖该格式；离线引擎测试 39 项、共享 JVM 38 项、Android 主机 18 项、Windows 15 项通过，无跳过。使用 `./gradlew.bat --offline --no-daemon --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-025-stable :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue` 构建成功，Lint 0 错误、22 条警告；`./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-025-stable/main/app` 启动退出通过。记录在 `build/release-025/`。
- APK 为 `Levia-0.2.5-arm64.apk`，21,635,824 字节，SHA-256 `5487a7aecedc083da55177794ee60851387db1c33436bf9f17f60bbd812bc625`；versionCode 19，仅 ARM64，已关闭调试，调试证书 SHA-256 `11631a4ec874076b45ce08dbd425c5b838fc6a4a2eb64000378d03d2d3cdbe56`，与 0.2.4 一致。Windows 安装包为 `Levia-0.2.5-windows-x64.msi`，118,275,251 字节，SHA-256 `2a2d102738295fe377521d5ef22532d7e7580dc873f9618622a0797c743f708c`；版本 0.2.5，未签名，UpgradeCode `{1EC6ECA3-8140-3336-95D5-459DF2AC0A10}` 与 0.2.4 一致。`SHA256SUMS.txt` 上传并由公开 URL 回下载核对，两个安装包与本地构建字节哈希一致。
- 发布后使用 GitHub Releases API 的实时响应调用客户端 `Releases.evaluate`：Android 与 Windows 的 0.2.4 均返回 `NEW_VERSION` / `v0.2.5` 并指向各自安装包，0.2.5 均返回 `CURRENT`；三个公开下载 URL 返回 HTTP 200。未使用真实账号验证，未实测 Android 真机、覆盖安装或真实账号可得画质；离线引擎夹具的画质列表为合成数据。

## 0.2.3 · 抖音图集与安装包精简

移动分享链接现在进入抖音图集流程。匿名读取公开 `/share/note/` 页面，用户选择使用凭据时读取标准作品页。图片来源优先级和字段见 [下载引擎](DOWNLOAD_ENGINE.md)。新增离线样本验证缺项保留、原图优先、文件名 `02.png` 和逐字节一致性。

修复 `DY_WORK_MISSING`。早期测试包错误地用 `/share/slides/` 请求图集，该路径可返回 HTTP 200 但不含作品。保留 slides 输入兼容，内部请求统一走 note。使用授权短链和从新 APK 提取的脚本、yt-dlp 在 Windows 上匿名解析并下载 2 张 WebP，重新提取的条目 ID 均一致。首个区域节点出现连接超时后，改为优先选取同一对象的标准节点，复测两张都成功。未验证 Android 真机。

使用 `-Pcompact -PleviaOutputBase=levia-023-stable` 构建。Android versionCode 17。Windows 仅打包 JNA 的 win32-x86-64 原生库，保留许可证和全部 Java 类。

## 0.2.2 · 2026-12-25

[Levia v0.2.2](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.2) 统一双端命名。Android versionCode 16，调试签名与 0.2.1 一致，已禁用调试。Windows MSI 未签名，升级码与 0.2.1 一致。未实测真机覆盖安装及 Windows 安装升级。

DeepSeek Flash 通过本地执行器安排构建、校验及汇总。使用 `./gradlew.bat --offline --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-022-stable :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:packageMsi`，构建成功。产物与校验清单保存在本机 `build/release-022/`。APK 启动别名需从编译后的清单读取，单看 aapt badging 会漏报。

## 0.2.1 · 2026-12-25

[Levia v0.2.1](https://github.com/HTTm1saka/Levia/releases/tag/v0.2.1) 对应提交 `2083a75`，修复了 X 独立音轨漏选问题，优化了抖音选源及水印提示。Android ARM64 的 versionCode 为 15，沿用上一版调试签名，已禁用调试。Windows x64 MSI 版本为 0.2.1，未签名。

已用 GitHub 实际发布数据验证双端从 `0.2.0-beta` 检查更新时能取得正确链接，两个安装包回下载校验通过。尚未验证实际覆盖安装及 Android 真机原帖下载。

## 后续 AI 分工

主 AI 负责诊断、设计、改代码和最终验收。构建、运行已有测试、打包、校验和日志整理等例行工作一律交给 DeepSeek Harness（DSH）直接执行。DSH 收到任务后自行调用本地工具，不再递归委派。不要让同平台子代理代跑，也不要让模型只返回任务顺序。DSH 不可用时先排查，仍受阻则向用户说明，征得同意再改用其他方式。

### Windows 调用方式

在仓库根目录用 PowerShell 7 执行。本机 PATH 中的 `dsh.exe` 是另一个 Python 聊天工具。下面从桌面版安装记录定位 `dsh.cmd`。实测版本为 0.3.0-rc.5，配置为 `deepseek-official` / `deepseek-flash`。

```powershell
$install = Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*',
    'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*' |
    Where-Object DisplayName -eq 'DeepSeek Harness' | Select-Object -First 1
if (!$install.InstallLocation) { throw '找不到 DeepSeek Harness 桌面版' }
$dsh = Join-Path $install.InstallLocation 'resources\runtime\cli\bin\dsh.cmd'
$run = New-Item -ItemType Directory -Force -Path 'build/dsh-check'
$patch = Join-Path $run.FullName 'credentials.yml'
"- id: credentials`n  disabled: false" | Set-Content -LiteralPath $patch -Encoding utf8
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$mode = 'danger-full-access'
$task = @'
你是 DSH 执行方。直接用本地工具执行，不再委派。不改源码、Git 或系统配置，不发布，不接触真机或凭据文件。
将 TEMP 和 TMP 指向仓库 build/dsh-check/tmp，先建目录。运行 ./.raven-dev/python/python.exe -B fixtures/test_engine.py -v。
原始日志留在 build/dsh-check，仅返回脱敏摘要、实际命令、退出码、测试数、失败信息和产物路径。遇阻说明原因，不放宽权限。
'@
$task | & $dsh headless --patch $patch --permission-mode $mode --approval-policy never - 1>"$run/result.txt" 2>"$run/diagnostics.log"
if ($LASTEXITCODE -ne 0) { throw "DSH 退出码 $LASTEXITCODE，检查本地诊断日志" }
Get-Content "$run/result.txt"
```

- `headless` 默认禁用了本地凭据插件。临时补丁只启用插件，不含密钥。出现 `MISSING_CREDENTIAL` 时核对补丁和 DSH 模型设置，不读取或借用 Claude Code 的密钥。不要把凭据、签名材料、私人链接、未公开源码或原始日志传给模型。诊断日志只留本地。
- 按实际任务替换 `$task`。此机即使通过 `--add-dir` 授权用户 Gradle 缓存，工作区模式仍无法写入锁文件。用户已长期授权本仓库的 DSH 例行任务每次使用完整权限（`danger-full-access`），无需逐次确认。仅执行当前任务范围内的操作，不改全局权限配置。不要复制整个 Gradle 缓存。签名密钥操作、推送和发布仍需单独授权。
- 双端构建可要求 DSH 用 `./gradlew.bat --offline --console=plain --max-workers=4 -PleviaOutputBase=dsh-check` 分批执行 `:windowsApp:createDistributable :windowsApp:packageMsi`、`:androidApp:assembleDebug :androidApp:assembleDebugAndroidTest :androidApp:lintDebug`、`:shared:jvmTest --rerun :shared:testAndroidHostTest --rerun :windowsApp:test --rerun`。再运行 `./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/dsh-check/main/app`，归档产物和 SHA-256。设备测试仅用本次启动的独立只读模拟器，明确指定序列号。
- 主 AI 核对各任务日志、测试报告和实际产物。DSH 进程即使返回 0，也可能只报告任务受阻。

### 2026-12-25 实测

使用 DSH 本地凭据完成 Python 35 项、共享 JVM 33 项、Android 主机 15 项、Windows 12 项测试。Windows MSI、可分发目录和启动退出检查通过。Android ARM64 调试包与测试包构建通过，Lint 0 错误、22 条警告。产物在 `build/dsh-check/artifacts/`，校验记录在 `build/dsh-check/native-artifacts-sha256.txt`。按用户要求在模拟器测试包构建期间停止，未完成设备测试及精简版复测，未发布。

> 当前范围以 [Levia 轻量化规范](LEVIA_OPTIMIZATION_HANDOFF.md) 和[实施记录](LEAN_RESULTS.md)为准。下文旧版的本地转换、视频重编码、硬件管理、账号、额外附件导出和任意媒体命令规划均已取消。仅保留可选独立字幕和封面预览。

## 历史记录 · Hydrogen 接手 · 2026-12-17

用户把后续构建交给 Hydrogen。当前 Windows Beta 安装包已公开，Android 的 ARM64 原生源码构建还在跑。优先查下面的运行状态，再继续本地打包。下方旧暂停点仅作历史参考。

### 已发布和已验证

- GitHub 预发布 v0.1.0-beta 已含 Windows x64 MSI、对应源码 ZIP、许可通知 ZIP、原 Beta 源码 ZIP、构建脚本和 SHA256SUMS.txt。发布 https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta 。MSI 为 182416228 字节，公开地址完整回下载 SHA-256 已核对。安装依赖用户设备通过微软官方渠道安装的 VC++ x64 Redistributable。MSI 解包、运行库 DLL 排除、通知 ZIP、应用启停和 B 站下载已验证，未实机安装新版 MSI。
- main 最新关联提交 c0bf7ad1050dcc195b0a2162ed01a881301f6836，包含公开许可核查。Beta 标签仍是 a8d2cf16fee18102643c2cba69ef995e9f908c2d。用户要求保留 Gemini 的项目 README。
- Android Next 原型用上游附带原生文件打包，体积 28050743 字节。旧 Beta 为 60296684 字节，原型小 53.5%。API 31 x86_64 模拟器 13 项通过，API 37 ARM64 真机的转换、分段下载、回环代理 3 项通过。B 站媒体直连通过，X 直连超时而开启代理后通过，YouTube Shorts 通过。真机独立测试包已卸载，正式包及历史记录保留。原型尚未公开，测试日志留在 build/license-audit。

### 首先完成 Android 原生构建

- 运行 https://github.com/HTTm1saka/Levia/actions/runs/50033580213 在交接时仍为 in_progress。来自 android-runtime-audit 分支提交 65ce07d81ed5b5e94cbf7176d56e2715594744ae。前几次构建分次修复缺少 lld、/data 权限和 Fontconfig 所需的 autopoint。当前运行保留，本机定时等待并自动构建的进程已停止。
- 原生库源码固定为 youtubedl-android-next 提交 ba0ca5e71bdfc5664311aeb0df11a9e70f7c53c2。相关锁定源码、检查值及读取结果位于 build/license-audit/android-source-files。GitHub Actions 日志和 build-provenance.env 用来对应实际构建。只有工作流和 Build ARM64 runtime 步骤都成功才可用其原生产物。失败作业也可能上传源码仓库里的预编译文件，不能误用。
- 从仓库根目录设置 JAVA_HOME 为 JDK 17、ANDROID_HOME 为本机 SDK 路径。API 37 平台和 Build Tools 36.0.0 已装。Python 3.12 和 C:/msys64/usr/bin/xz.exe 用于产物校验。CI 任务成功后，运行下方命令。脚本会验证 CI 结果和固定 Beta 源码 SHA-256，下载 AAR 并核对 AArch64、嵌套归档、16 KiB ELF 对齐及固定构建来源，应用经过预检的适配补丁，生成独立集成包及测试 APK。
 
```powershell
$buildAuditRoot = Join-Path (Get-Location) 'build/license-audit'
$betaSource = Join-Path (Get-Location) 'build/beta-publish-1217/after/Levia-0.1.0-beta-source.zip'
& (Join-Path $buildAuditRoot 'Build-Verified-Android-Candidate.ps1') -RunId 50033580213 -AuditRoot $buildAuditRoot -BetaSource $betaSource
```

- 上面三个本地输入必须保留。build/license-audit/verify-android-runtime.py 已用结构测试夹具验证。build/license-audit/android-integration-inputs/android-next.patch 已应用测试。Next 的 Java 主库 AAR 在 build/license-audit/android-next 的 main-lib/build/outputs/aar，已从固定源码编译。若 GitHub 运行失败，执行 gh run view <ID> -R HTTm1saka/Levia --log-failed，按真实错误修复隔离分支，再把脚本命令的 RunId 换成成功运行号。
- 输出工作区在 build/license-audit/android-built-<ID>/app-source。脚本尚未用成功的 CI 产物完整走通。构建后用独立包做同一套真机回归，确认 B 站直连、X 动图和 YouTube、系统代理、本地转换、分段传输和封面。已授权样本按此前测试复用，勿写进公开仓库和日志。校验 APK 签名、包名、ABI、压缩产物和升级。核对所选 APK 中原生库确实来自成功的构建，准备伴随源码档、补丁、构建命令和许可证后再上传到同一 Beta。不要从独立测试包直接上传。
- 只退出此次自行启动的模拟器和测试包。ADB 用 -d 指向真实手机，避免默认 adb 命令误选设备。若需要用户为 X 或 YouTube 开启代理，请让用户切换。不要改系统网络设置或覆盖原 Levia 以便测试。

### 分发核齐后再做的维护

1. 构建项目名、资源、引擎和 Kotlin 命名空间已统一为 Levia。保留 Android 应用 ID 和桌面入口、Keystore 别名、Windows 偏好节点和双端原有目录。不要批量改写旧记录中的路径或加密数据。
2. 按实测优化体积。Android 原型的减幅来自原生运行时替换，最终以实际源码构建并验证的正式包为准。Windows 已公开版本相比原本地 Beta MSI 小约 6%。代码优化优先合并重复平台逻辑并保留安全边界、断点续传和进度的现有行为。
3. 继续执行 AGENTS.md 与 docs/TESTING.md。变更后复测旧版本覆装、B 站/X/YouTube、MediaStore、Windows 安装启动和文件完整性。当前授权只涵盖 Beta，1.0.0 正式版仍需另行授权。
 

## 2026-12-17 · Beta 附件与 ARM64 真机验证

GitHub v0.1.0-beta 已补齐 Build-Levia-Beta.ps1、SHA256SUMS.txt 和中英文说明。用公开地址回下载三个附件，脚本和原源码 ZIP 校验通过。标签仍指向 a8d2cf1，Gemini README 所在 main 为 509a631。未上传预编译 APK 或 MSI。分发核查缺口见 compliance/beta/README.md。

在线验证已从上游下载五个指定组件并通过准备脚本的哈希检查。上次暂停中止了那次 Gradle 构建。本次用重新取得的 GitHub 脚本和源码，以下载并校验的组件及本机 Gradle 缓存执行 -Target Both -Offline 成功，输出 build/beta-publish-1217/local。APK 已验签且为 ARM64，版本 12。MSI 数据库模板为 x64，未实机安装。损坏的源码 ZIP 在解压前按哈希拒绝。

Pixel 9 Pro XL、API 37 ARM64 从 Beta 源码构建独立测试包，通过 B 站预览、封面、音视频下载和回读。音视频 HTTP 206，单次提取，81.1 秒、2433 帧。X 首次解析 TLS_EOF，在同一网络复试成功，GIF 40 帧、4 秒。两站测试时系统代理及 VPN 均开启。本地转换和 MediaStore 回读、aria2 分段下载共 2 项通过。首次喂入样本的命令产生空输入，修正传入方式后才开始实际联网。原应用 v11 保留。上述日志在 build/beta-publish-1217。用户随后确认，本地 Android Beta 覆盖升级后关闭代理，重试之前失败的 B 站链接成功。此结果由用户真机反馈，未附日志。用户随后确认 YouTube 在线下载和 Windows MSI 安装启动均成功。验收以用户反馈为准，本次未提供日志、样本链接或 Windows 版本。

以下 12 月 15 日暂停点仅作历史记录。

## 暂停点 · GitHub Beta 发布

用户要求暂停，恢复前不要继续发布。以下状态优先于下方旧记录。用户先选择方案 A 公开 Beta，随后同意在许可材料无法核齐时保留源码版，额外在同一 Release 提供本地构建脚本并明确用途。没有批准发布 1.0.0。

- [公开仓库](https://github.com/HTTm1saka/Levia) 的 main 已推送到 9ce68dce196c3d4910e0fae2d8ac0ea36a32c1bd。README 已改写并加入三张 Android 12 中文模拟器截图。scripts/Build-Levia-Beta.ps1、scripts/Inspect-Beta.py、compliance/beta/ 和第三方登记表已提交。
- [v0.1.0-beta](https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta) 是公开 Pre-release，标签固定在 a8d2cf16fee18102643c2cba69ef995e9f908c2d。仅有 Levia-0.1.0-beta-source.zip 和 SHA256SUMS.txt 两个手动附件。源码包 SHA-256 为 7855687313672f78e29118e8c8a698b33232c5571bb8c874da0555f0b0640f6e。
- **暂停时尚未上传脚本，README 中指向 Release 的脚本链接暂时不可用。** 脚本可从[已推送的提交](https://github.com/HTTm1saka/Levia/blob/9ce68dce196c3d4910e0fae2d8ac0ea36a32c1bd/scripts/Build-Levia-Beta.ps1)查看。尚未更新 Release 说明或校验文件，未上传 APK、MSI、密钥或内部记录。不要重打标签或替换原始源码 ZIP，脚本固定校验其哈希。
- 工作目录 H:\codex\downloader\Raven-development-spec\Raven-spec 位于不记录文件所有权的磁盘。Git 命令可使用单次参数 git -c safe.directory=H:/codex/downloader/Raven-development-spec/Raven-spec status -sb。未全局放宽检查。AGENTS.md、docs/ 保存在本地，提交请逐路径选择，避免上传内部交接及日志。

## 本地验证

在 Windows x64、PowerShell 7、JDK 17、Android SDK Platform 37.0、Build Tools 36.0.0 下，运行 ./scripts/Build-Levia-Beta.ps1 -ToolCache .raven-dev -OutputDirectory build/beta-local。脚本从 GitHub 获取并校验原 Beta 源码包，在新临时目录构建成功。复用了校验过的 Windows 组件和本机 Gradle 缓存，未验证全新机器下载全部依赖。日志 build/beta-helper.log 首行记录保留的临时目录。独立 MSI 构建日志 build/beta-msi.log。

- build/beta-local/Levia-0.1.0-beta-arm64-local-debug.apk，60,296,684 字节。versionCode 12，调试签名、版本和 ABI 检查通过。
- build/beta-local/Levia-0.1.0-beta-x64-local.msi，194,119,810 字节。已生成，未实测安装和卸载。
- 未将上述本地产物作为发布附件。模拟器截图来自单独的 x86_64 集成构建，未做本次 ARM64 真机安装。原始源码包的干净构建与 31 项共享测试记录见 build/beta-check.log。没有重新跑全部发布验收。

## 恢复后的顺序

1. 先核对 gh repo 和 gh release view v0.1.0-beta -R HTTm1saka/Levia 的实时状态。若仍缺脚本，上传已验证的 scripts/Build-Levia-Beta.ps1。以实际上传字节计算 SHA-256，在原始 ZIP 哈希基础上增加脚本行，更新 SHA256SUMS.txt。不要误用旧 build/beta-notes.md 覆盖新说明。
2. 编辑同一 Release 的中英文说明，链接 main 的 README 和 compliance/beta/README.md。明确脚本不是安装包，需要 Windows x64、PowerShell 7.4+、完整 JDK 17 及 Android SDK，支持 -Target Android、Windows、Both。原标签下的 README 不含新脚本。下载附件回读比对，验证两项哈希、链接和预发布状态。脚本使用本机调试签名，不承诺覆盖其他密钥签名的安装。
3. 二进制分发仍有缺口，详见 compliance/beta/README.md。已整理 217 条锁定坐标、52 个 Windows JAR、38 项 Gyan 外部组件版本和 390 条 Android 文件记录。八个 ARM64 文件与上游 Git blob 匹配，仍缺原生库对应源码、补丁及构建脚本的完整对应关系。Windows FFmpeg 静态依赖需进一步核对，Oracle JDK 17.0.12 裁剪运行时需核实权利或换用可核验的 OpenJDK。清单不是分发许可结论。材料核齐且安装验证完成前，按用户接受的源码加构建脚本方案处理。
4. 保留功能验收待办。用户曾确认 B 站 v10 直连成功，v11 面板已改为三分之一阈值自动展开收起。YouTube 在线验收、与 Seal 同条件成功测速、账号、组件更新和备份仍未完成。

## 以下为历史记录


现用名称 Levia，深蓝鲸图标。保留原包名、签名和存储位置。内测产物在 build/levia。Android 增加解析期间提前确认默认下载，见 ADR 0007。下一步实机复测 B 站和 X。此前 Seal 测试匹配到同标题视频，但短码不同，第二次请求网页后媒体 HTTP 567 重试 20 次，无法比较成功下载速度。脱敏记录在 build/preview/reports/seal-failure-20261214.txt。后续应确保相同链接、画质、编码、代理与缓存条件，分别计时首个请求、可用画质、传输和保存。未发布。
## 历史进度 · Android 单入口、预解析和记录封面

当前版本 0.1.0-internal.preview (3)，已在 ARM64 手机上覆盖安装并启动。内测 APK 位于 `build/preview/android/Raven-arm64-v8a-preview.apk`。首页粘贴单链接预解析，确认后复用同一进程；多链接保留按站提交。首页“最近下载”在下方，点击或上下拖动切换。授权 B 站样本预览、选择、下载、封面回读验证通过。详见 [实测结果](BUILD_STATUS.md) 和 [ADR 0007](adr/0007-android-preview.md)。下方旧版仅作历史参考。

## 历史 · ARM64 真机通过并已覆盖安装

当前包 `build/diag4/android/Raven-arm64-v8a-diag4.apk`，版本 0.1.0-internal.diag4 (2)。用户授权链接在手机独立测试包连续两次下载及回读通过，原应用已按要求原位升级并启动。未改动代理。详见 [实测结果](BUILD_STATUS.md) 和 [网络决策](adr/0004-android-route.md)。复发时从失败任务选“记录详细请求并重试”，导出任务报告，视需要勾选脱敏请求地址。检查各次执行版本、connect_http 和 tls_ms、observed、API 和 CDN 状态。不要将此前 TLS_EOF 归因于单一因素。下文旧包只作历史参考。

## 历史 · B 站 API 安全连接失败

ARM64 复测使用 `build/bili-tls/android/Raven-arm64-v8a-bili-tls.apk`。用户新日志的 3 次失败均在 RESOLVING。保留请求明细的后两次中，网页 200，pagelist 和 nav 均为 before_send / TLS_ERROR，未请求媒体节点，尚无法评价 567 切换效果。请保持网络、代理、画质和链接不变，观察是否进入 DOWNLOADING。如仍失败，查看失败阶段、TLS 分类和脱敏域名，区分 API 连接问题、站点响应和 CDN 故障。不能仅凭 route=proxy 判断是代理故障。

## B 站媒体节点 567

上一包 `build/cdn/android/Raven-arm64-v8a-cdn.apk` 包含提速包更改。等待同一网络与画质下的真机复测，检查 567 后是否出现备用节点及其状态。证据与限制见 [构建记录](BUILD_STATUS.md)。

## Android ARM64 下载速度复测

2026-12-14。优先使用 `build/speed/android/Raven-arm64-v8a-speed.apk`，签名与上版一致，可覆盖安装。已保留 B 站分享文本识别、详细请求日志、X GIF、系统代理和原有界面。新增单次提取、yt-dlp 并发分片及适用 X MP4 的 aria2c 多连接下载，去掉单纯进度刷新的数据库写入。详见 [ADR 0006](adr/0006-android-transfers.md) 和 [实际测试结果](BUILD_STATUS.md)。

手机测试请选相同 X 链接和画质，保持代理设置一致，两个应用分开下载，核对文件大小和总耗时。原高级设置中的限速或手动单并发会影响结果。若仍慢，开启“详细请求日志”后新建任务，导出时选择“全部阶段”和“附加脱敏请求地址”，查看 transport、max_connections、请求耗时、状态码和实际选择的协议。未对用户手机速度作结论。

## 上一轮 · B 站分享与诊断

已完成分享文本提取和详细请求日志的本地开发与自动测试，修复了 bili2233.cn 被归类为 OTHER 且无法通过系统代理目标检查的问题。用户提供的域名线索为 bili2233，未提供具体视频样本。以下旧记录用于保留问题背景，不能据此认定手机上的每一跳均已解决。

请使用 `build/bili/android/Raven-arm64-v8a-bili.apk` 覆盖安装。先在“设置 → 本地诊断”开启“详细请求日志”，再粘贴 B 站完整分享文案或通过系统分享。如果使用旧失败任务，可直接点“记录详细请求并重试”。失败后从任务导出日志，勾选“附加脱敏请求地址”，保留成功跳转和失败目标。IP 独立可选。优先核对站点、req、from、route、http、reason 和每一跳脱敏地址。详见 [决策与限制](adr/0005-bili-diagnostics.md) 和 [构建记录](BUILD_STATUS.md)。

尚未验证实际 B 站视频的在线下载、手机端代理链和本版真机 X 回归。若失败，依据日志判断短链、跳转、接口、媒体 CDN、网络或权限问题，避免无依据扩大代理范围。若需要实际样本，只使用用户获授权的公开内容。

## 2026-12-13 的问题记录

当前为 Android ARM64 内部包 `build/proxy-ip/android/Raven-arm64-v8a-proxy-ip.apk`，版本 0.1.0-internal。构建、测试与其他未完成需求见 [BUILD_STATUS.md](BUILD_STATUS.md)，网络策略见 [ADR 0004](adr/0004-android-route.md)。尚未准备或公开发布 1.0.0。

- **X 动图**。用户反馈手机上已成功下载 GIF。保留对系统 VPN 随机 IPv4 回环代理地址的支持。此次成功来自用户实测，本轮未独立检查 GIF 文件或帧数。
- **B 站视频**。用户反馈下载失败。已读取 `Raven-log-1797162804178.txt`，报告 v2，Android API 37，预览时 VPN 开启。仅记录一项任务，站点为 `OTHER`，首次尝试由 `QUEUED` 进入 `RESOLVING`，约 2 秒后 `FAILED`。错误为 `SYSTEM_PROXY / PROXY_TARGET_NOT_ALLOWED`，尚未进入媒体下载阶段。此错误与此前 X 的 `PROXY_NOT_LOCAL` 不同。
- **证据边界**。日志未记录原始链接和被拒绝的主机名，无法判断是分享入口、短链跳转还是后续解析请求触发限制。不要把任何具体域名当作已确认根因。未将原始日志或本机 IP 复制到项目中。

## 已确认需求 · 从 B 站整段分享文案提取短链接（已实现，待手机验收）

用户希望参考 Seal 的分享文本处理体验。从 B 站点击“分享 → 复制链接”后，用户可将带视频标题、站点署名、换行和短链的整段文字直接粘贴到 Raven，无需手动删标题或选中网址。Android 系统分享入口也应使用同一套提取规则。仅在用户主动粘贴或分享时处理。

**合成验收样例**（仅用于文本解析）

```text
【示例视频标题｜第一集】哔哩哔哩
https://b23.tv/AbC123。
```

预期只提取 `https://b23.tv/AbC123`，保留短码大小写，识别为 `BILIBILI`，按现有模式进入解析流程。标题、署名和末尾句号不传给下载引擎。

- 验收覆盖标题与链接同行、跨行、中文括号和标点、带查询参数的短链、重复及多条链接。沿用现有去重和多链接流程。纯标题不创建任务，仿冒域名不得识别为 B 站。
- 现有 `WebLinks.parse` 已能提取部分混合文本。先用合成样例验证，再检查粘贴、系统分享、任务入队各环节是否保留正确的站点类型。短链提取和跳转后的网络访问分别验收，当前日志无法证明本次代理错误由分享文案导致。

## 已确认需求 · 详细请求日志（已实现，待手机验收）

用户希望参考 Seal 的日志查看体验，能从一次失败追溯到具体请求。优先覆盖 B 站短链解析、重定向和系统代理拒绝。当前 v2 报告未记录请求地址，旧事件无法补录。

- **请求地址与顺序**。在任务详情提供可选的详细日志，按尝试次数、请求序号和时间顺序展示入口链接、每次跳转的来源与目标、解析接口和媒体请求。显示脱敏后的协议、主机、端口和路径，标明站点识别结果与最终失败的目标。记录时区分准备请求、发送前被拒绝、已发送及收到响应。代理策略在发出请求前就阻止访问时，也应能定位被拒绝的主机和规则。
- **排查数据**。建议记录请求方法、请求发生时的系统代理或直连选择、VPN 状态、DNS 和连接错误、TLS 校验结果、HTTP 状态码、耗时、重试次数、下载引擎及版本、失败阶段、错误码和脱敏异常摘要。未收到响应时明确标记，不能把本地拦截写成 HTTP 错误。预览时采集的 IP 快照与请求发生时的网络信息分开标注。
- **隐私与导出**。遵循 [SECURITY.md](SECURITY.md)。详细地址采集由用户主动开启，写入前去除用户信息、查询参数值、片段及路径中的敏感标识。不记录 Cookie、授权头、密码、令牌、签名、代理凭据、原始请求或响应正文。导出默认隐藏地址，允许用户单独勾选附加脱敏请求地址，与现有 IP 选项分开。支持按任务或仅错误筛选、预览、复制、保存 TXT 和清理，绝不自动上传。
- **验收**。用合成样例覆盖首个目标被拒、短链跳转后被拒、接口超时和真实 HTTP 错误，确认能分辨出错的请求及阶段。加入含签名参数、敏感路径、授权头和换行注入的测试，检查本地记录、预览、剪贴板和导出文件均无秘密。核对关闭详细日志和关闭地址导出时的行为。

## 上一轮排查计划（历史）

1. 优先核对用户实际分享的链接形式。如需复现，请使用获授权的公开样本，或只确认域名和去掉标识符、查询参数的路径格式。检查 `shared/src/jvmAndAndroidMain/kotlin/org/leviamedia/local/Links.kt` 中的 `WebLinks` 对分享文本和多链接的提取。现有规则把 bilibili.com 及子域、b23.tv 识别为 BILIBILI，本次记录却是 OTHER。
2. 先补齐上述详细请求日志，利用脱敏记录定位失败目标。核对 `shared/src/main/engine/levia_engine.py` 的 `proxy_endpoint`、`site_host` 和重定向路径，分清首个目标与后续请求。按证据补充站点识别与必要的受信目标，保持 HTTPS、证书校验、私网限制与系统代理端点复核，不全局放行，不自动切换直连。
3. 按 [TESTING.md](TESTING.md) 补充 B 站分享、短链、重定向和伪造域名测试，回归 X GIF 及代理限制。重新构建 ARM64 内测包，分开记录自动测试和用户真机结果。本轮只交接，未改代码、重打包或复测 B 站。


## 分发核查续办

build/license-audit 内含 Temurin 17.0.21.1+2 两个校验过的上游归档、jlink 通知 ZIP 和 Temurin Windows x64 候选 MSI。以 0.1.0 Beta 构建脚本保留的工作区，强制 Gradle 使用该 JDK，禁用其他 JDK 自动发现和下载，执行 Windows packageMsi、createDistributable、test 与 Test-Windows.ps1。结果见 temurin-msi.log、temurin-check.log、temurin-startup.log。候选 MSI 未公开，原 Gyan FFmpeg 及其依赖仍待闭合。Android Next 固定源码已下载到 android-next，尚未编译切换。本机没有可用 WSL 发行版或 Docker 命令，候选的完整源码构建需要 Linux runner 或开发容器。用户要求先补分发材料，再清理 Raven 命名和优化代码与软件体积。按实际 APK 归档体积优先处理原生组件，并验证已安装包与历史数据兼容。

## Windows FFmpeg 候选 · MSYS2

现有 Gyan 替代候选使用 MSYS2 FFmpeg 9.1-3 动态构建。候选 APK 无变化。Windows 本地候选为 build/license-audit/msys2/Levia-0.1.0-beta-msys2-x64.msi，182039460 字节，SHA-256 8317f3e0ad7db948c469e9b455fa322c0600a605ebd33a15295c04ae78824a0a。Temurin JDK 保持上一步的版本及校验。原本地 Beta MSI 为 194119810 字节，缩小约 6.2%。未上传。

开发机 MSYS2 仓库同步指定项目内数据库和缓存目录，原有 MSYS2 环境未安装包。pacman 镜像出现限流和连接超时，用仓库数据库 SHA-256 检查并补取全部 117 个包。build/license-audit/msys2/stage-ffmpeg.py 通过 PE 普通与延迟导入扫描生成最小文件集合，包含 114 个 DLL 和两个可执行文件。初次并发源码检查因多个 GCC 子包共享一个源码 ZIP 而抢占同一个临时文件，按源码 URL 去重后重跑。88 个包的源码配方哈希全部与 .BUILDINFO 一致，见 compliance/beta/windows-msys2-ffmpeg.csv。各源码归档留在 build/license-audit/msys2/sources；主 FFmpeg 源码归档在其父目录。还需审查动态加载项和随包分发通知，关联候选 MSI、构建脚本和源码材料。

独立测试源码工作区在 TEMP/Levia-MSYS2-FFmpeg-audit。只在该工作区改动 Windows 打包任务，纳入媒体 DLL。Windows 自动化 8 项通过，验证便携目录启停。MSI 从本机规范路径执行管理镜像解包成功，FFprobe 启动，旁有 114 个 DLL。早期从 H 盘和混合分隔符路径用 msiexec 打开出现 1619，复制至本机并使用反斜杠规范路径后通过。尚未试装该候选 MSI。Android Next 上游 CI 没有提供可下载的构建产物，其源码构建说明需要 Linux Docker 环境。本轮未切换 Android 库。

## 暂停点 · Windows 首个公开安装包

用户要求暂停，恢复前不要继续上传或发布。此轮尚未上传 Windows 或 Android 安装包，也未修改 Release。现有 MSYS2 候选解出的安装镜像带五份 VC++ DLL，Python 目录两份、Temurin runtime/bin 三份。已追加 CPython 3.13.11 Windows 条款及 Skiko 0.150.2 LICENSE、NOTICE，保存在 compliance/beta。Skiko 指向 Skia m150-a3f509bf52，对应 Windows Release x64 SDK 已下载至 build/license-audit/release-windows-review，下一轮核对官方哈希及伴随通知。

仅在 TEMP/Levia-MSYS2-FFmpeg-audit 修改 Windows 候选打包。新版排除 Python 目录中列出的 VC++ DLL，并从 jlink 镜像移除三份运行库，改用用户设备从 Microsoft 官方安装的 VC++ x64 Redistributable。本机 System32 已有对应运行库。首次 Gradle 脚本因 java 名称冲突失败，改用 File API 后 createDistributable 生成成功；整体复测和 MSI 打包在用户暂停时中止，状态以 build/license-audit/release-windows-review/system-crt-retest.log 为准。恢复后需完成启动、安装包解包及剩余分发材料核验，明确 Microsoft 运行库前置条件，才将 Windows 安装包关联对应源码与通知上传。未更改 Gemini 的 README。

## Windows 已公开，Android 原生构建仍在验证

GitHub v0.1.0-beta 已上传 Levia-0.1.0-beta-windows-x64.msi、其对应源码 ZIP 和许可通知 ZIP，并更新校验清单及中英文 Release 说明。原 tag 和项目 README 保留。main 的 c0bf7ad 添加 Windows 合规材料。Windows 安装包为 182416228 字节，下载校验清单与 GitHub 附件摘要相符。安装包需 Microsoft Visual C++ x64 系统运行库，包内无对应 VC++ DLL；通知已嵌入。MSI 解包回读和 FFprobe 启动通过，独立应用目录启动关闭通过，新候选组件在 Windows 的 B 站授权样本下载回读通过。Windows 已授权测试样本不保存于公开日志。

Android Next 固定提交 ba0ca5e 已在本机生成 main-lib、ARM 与 x86_64 AAR。此处打包的是上游附带的原生文件，仅用于兼容测试。Android ARM64 compact 原型包 28050743 字节，旧 Beta 60296684 字节，减少 53.5%。ZIP CRC 通过，检查实际 APK 与内层归档共 85 个 ELF，装载段均至少 16 KiB 对齐。真机当前 4 KiB 页，未实测 16 KiB 设备。x86_64 模拟器 13 项通过，ARM64 真机本地转换、分段传输、回环网络 3 项通过。真实样本 B 站 2433 帧、81.1 秒，媒体流在关闭代理后直连成功。X 直连超时，用户启用代理后 GIF 40 帧、4 秒。YouTube Shorts 下载 765 帧、25.541 秒。测试包已从手机清理。该原型尚未公开。

可发布 Android 原生文件候选在 GitHub 独立分支 android-runtime-audit 上构建，运行 50030508125 对应 9b1f2c2。前两次分别因缺少 lld 和 Termux 构建路径权限失败，已在后续运行补齐。当前构建无生产签名或发布权限。取回原生产物后，把它与原型 AAR 区分，按产物 provenance 和补丁归档补齐许可证，重新构建并在真机复测。不要把原型通过视为从源码生成的产物也通过。审核本机证据位于 build/license-audit，Android 适配分别在 TEMP/Levia-Android-Next-audit 和 TEMP/Levia-Android-Next-audit-x64。源码准备完成后才进入 Raven 清理与后续重构。Android 已安装包名 org.ravenmedia.android 继续作为升级 ID，不能通过直接改名覆盖。Windows 已存数据与用户选择的目录要兼容旧版本。

### Android CI 更新

Windows MSI 已从 GitHub 完整回下载，SHA-256 与本地验证通过。Android 第三次原生构建 50030508125 在 Fontconfig 的 autoreconf 阶段因缺少 autopoint 失败。已在隔离分支追加 autopoint、gperf、help2man、bison 和 flex，新运行 50033580213。构建脚本来源预检和原型测试已完成。从失败运行取回的工件可能同时包含上游随源码附带的预编译文件，只有 Build ARM64 runtime 步骤和作业整体成功后，才可以按本机 build/license-audit/verify-android-runtime.py 校验并接入原生产物。此前失败工件不得用于公开 APK。已缓存 6 个锁定 Git 源码归档、11 个运行时源码归档和各自的 SHA-256 清单，位于 build/license-audit/android-source-files。
