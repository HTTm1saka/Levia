# Levia 内部集成记录

## 2026-12-26 · Levia 0.2.6 Android 网页登录 B 站与最近下载手势

- Windows x64、JDK 17.0.12，离线执行 `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 通过 39 项。执行 `./gradlew.bat --offline --no-daemon --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-026-stable :shared:jvmTest --rerun :shared:testAndroidHostTest --rerun :windowsApp:test --rerun :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue` 成功（4 分钟，107 个任务）：共享 JVM 39、Android 主机 18、Windows 15 项通过，无失败或跳过；Lint 0 错误、22 条警告。`./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-026-stable/main/app` 启动退出通过。
- 以 `-PdeviceSuite -PemulatorTest -PauthorizedSmoke` 构建测试包，在本次启动的只读 RavenApi31（API 31、x86_64）无窗口模拟器验证：`BiliLoginTest` 2 项通过，`DeviceTest` 18 项通过；`BiliLoginSmoke` 在 1080x2200 / 字体 1.0 下 2 项通过，在 900x1600 / 字体 1.3 下 `mobileForm` 通过。小屏高字体完整运行时，`agreementLinks` 第二次进入协议页后收到 B 站「验证码_哔哩哔哩」风控页而失败，未记为通过，也未绕过验证。联网 smoke 仅在 `-PauthorizedSmoke` 时编入，测试未输入账号或提交登录。
- `Levia-0.2.6-arm64.apk`：21,660,825 字节，SHA-256 `c19d129022be5cf2d6f89719bd17127df771ce056658e4ad36f5d64716109204`。versionName 0.2.6、versionCode 20、minSdk 31、targetSdk 37，仅 arm64-v8a，已关闭调试；调试证书 SHA-256 `11631a4ec874076b45ce08dbd425c5b838fc6a4a2eb64000378d03d2d3cdbe56`，与 0.2.5 一致。相较 0.2.5 的 21,635,824 字节发布包增加 25,001 字节（约 0.12%）。
- `Levia-0.2.6-windows-x64.msi`：118,275,247 字节，SHA-256 `f79e30abacb4c8cb915adaf127bf15a490a99aa680625e6cf24be153cef2b758`。ProductVersion 0.2.6，未签名，UpgradeCode `{1EC6ECA3-8140-3336-95D5-459DF2AC0A10}` 与 0.2.5 一致。APK 与 Windows 分发包的归档 CRC 通过，内置引擎脚本与源码逐字节一致；测试、校验和产物记录保存在 `build/release-026/`。
- 发布后从公开 URL 回下载两个安装包和 `SHA256SUMS.txt` 均为 HTTP 200，散列与本地及 GitHub 资产摘要一致。用实时 Releases API 响应调用客户端 `Releases.evaluate`：Android 和 Windows 的 0.2.5 均返回 `NEW_VERSION` / `v0.2.6` 并指向各自安装包，0.2.6 均返回 `CURRENT`。较早的测试预发布 `v0.2.5-bili-login.1` 及其标签已清理。
- 未验证真实账号登录、短信/验证码、会员画质、Android 真机、Windows 实机安装或双端覆盖安装。登录流程的范围和回退见 [ADR 0009](adr/0009-android-bili-login.md)。

## 2026-12-26 · Levia 0.2.5 B 站可选授权与账号画质

- 在 Windows x64、JDK 17 下离线构建。`./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 通过 39 项；`./gradlew.bat --offline --no-daemon --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-025-stable :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue` 成功，共享 JVM 38 项、Android 主机 18 项、Windows 15 项通过，无跳过；Lint 0 错误、22 条警告。`./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-025-stable/main/app` 启动退出通过。
- 发布前补查修正直接粘贴含 `*` 的 `SESSDATA` 原始值被拒绝的问题。APK versionCode 19、仅 ARM64、已关闭调试，调试证书与 0.2.4 一致；MSI 0.2.5 未签名，升级码与 0.2.4 一致。两端打包的引擎与源码逐字节一致。产物、测试报告和日志保存在 `build/release-025/`；发布校验见[交接记录](HANDOFF.md)。
- 未使用真实账号，未测试 Android 真机、双端覆盖安装或真实账号可用画质。`fixtures/bili_engine.py` 的 2160p 列表是合成响应，仅验证选择、凭据隔离和传输。

## 2026-12-26 · Levia 0.2.4 图集入队失败清理

- Windows x64、JDK 17。使用 `./gradlew.bat --offline --console=plain --max-workers=4 -PdeviceSuite -PemulatorTest :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest :windowsApp:test --tests "*DouyinTest"`，Windows 3 项通过。模拟第二行插入失败，确认数据库和队列无残留、空目录已撤销，随后在同一分钟重试并使用原名。另验证保留已有目录、用户文件和切换路径后的同名目录。
- Android 12 API 31 x86_64 只读模拟器运行下方列出的 3 项设备测试，全部通过。目录预留用例检查未提交的占位文件已删除、立即重试可复用原名、已提交的占位跨实例保留。
- 首次打包所用的 Gradle 后台进程退出。重试使用独立进程。运行 `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 通过 37 项，运行 `./gradlew.bat --offline --no-daemon --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-024-stable :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue` 成功。共享 JVM 34 项、Android 主机 16 项、Windows 14 项通过，无跳过。Lint 0 错误、22 条警告。
- `./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-024-stable/main/app` 通过。APK 的 versionCode 为 18，已关闭调试，调试证书与 0.2.3 一致。MSI 未签名，升级码与 0.2.3 一致。未测试强制终止、外部设备断开或系统拒绝删除的情况。未执行 ARM64 真机和双端覆盖安装测试。

## 2026-12-26 · 批量入队和后台进度

以 `1a05e8f` 为基线，在 Windows x64 使用 JDK 17 和本机 DSH 执行离线测试。版本号保持 0.2.3，未发布。

- Gradle 前缀为 `./gradlew.bat --offline --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=queue-check`。先执行 `:windowsApp:test --tests "*StorageTest" --tests "*DouyinTest"`，11 项通过。SQLite 触发器令第二条写入失败时，队列和数据库都没有残留任务。重试、加密、清理日志和恢复顺序通过。
- 执行 `:shared:jvmTest :shared:testAndroidHostTest :windowsApp:test :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable --continue`，共享 JVM 34 项、Android 主机 16 项、Windows 13 项通过，无跳过。另运行 `./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/queue-check/main/app`，启动和退出通过。
- Android 改用已有的 KTX 事务扩展后，运行 `./gradlew.bat --offline --console=plain --max-workers=4 -PdeviceSuite -PemulatorTest :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest`。在 API 31 x86_64 只读模拟器上用 `adb -s emulator-5584 shell am instrument -w -e class <测试列表> org.ravenmedia.android.integration.test/androidx.test.runner.AndroidJUnitRunner` 执行 `org.leviamedia.android.DeviceTest` 的 `batchRollbackKeepsExistingRowsAndOrder`、`albumSelectionAndAboutScreen`、`douyinProtectionAndReservations`，3 项通过。
- 最后使用上述精简构建前缀重新执行 `:androidApp:lintDebug :androidApp:assembleDebug`，Lint 0 错误、22 条警告。核对调试包的应用 ID 为 `org.ravenmedia.android`，原生库仅含 `arm64-v8a`。
- 测试使用本地样本。未在 ARM64 真机上验证系统通知，未手动验证 Windows 托盘，未测量网络吞吐。事务范围和图集目录预留限制见[任务调度](TASK_SCHEDULER.md)。

## 2026-12-25 · Levia 命名整理

- `./.raven-dev/python/python.exe -B fixtures/test_engine.py` 通过 35 项。Gradle 的 `:shared:jvmTest :shared:testAndroidHostTest :windowsApp:test` 分别通过 33、15、12 项。
- `:windowsApp:createDistributable` 和 `./scripts/Test-Windows.ps1` 通过。Windows 分发目录中的 Levia 能正常启动和退出。
- `:androidApp:assembleDebug :androidApp:assembleDebugAndroidTest :androidApp:lintDebug` 通过，Lint 有 22 条警告。API 31 x86_64 模拟器使用独立测试包，旧启动入口、两种文本分享入口和 B 站短链提取测试通过。
- 未在真实用户设备上覆盖安装，未验证旧加密数据的实际回读。保留旧应用 ID、密钥别名、偏好节点及存储路径。

## 历史构建

> 当前范围以 [Levia 轻量化规范](LEVIA_OPTIMIZATION_HANDOFF.md) 和[实施记录](LEAN_RESULTS.md)为准。下文旧版的本地转换、视频重编码、硬件管理、账号、额外附件导出和任意媒体命令规划均已取消。仅保留可选独立字幕和封面预览。

2026-12-13，工作区快照。原始目录没有 Git 元数据，无提交号。Windows 包版本 0.1.0，Android 0.1.0-internal，包名 org.ravenmedia.android 暂定。尚未满足 1.0.0 条件。未创建远程仓库、推送、操作正式签名或公开分发。

## Levia 0.1.0 Beta · 2026-12-15

用户选择方案 A，允许公开 Beta。https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta 已发布源码预览，提交 a8d2cf1。公开附件为源码包及 SHA256SUMS.txt，平台 SHA-256 与本地一致。源包解压到新目录，JDK 17 使用离线依赖缓存执行 :androidApp:assembleDebug :shared:jvmTest :shared:testAndroidHostTest :windowsApp:compileKotlin -Pcompact 成功，18+13 项通过。未公开内部文档、日志或应用二进制。原生依赖对应源码和运行时分发材料待核实。未发布 1.0.0。

## Levia 最近下载自动展开与收起 · 2026-12-15

Android versionCode 11，build/levia-snap/Levia-arm64.apk。用户确认版本 10 B 站直连成功。下载引擎脚本和签名与 10 一致。JDK 17 离线 :androidApp:assembleDebug -Pcompact 成功。-PemulatorTest -PdeviceSuite 构建后 API 31 模拟器运行 DeviceTest 13 项通过。移除悬停，按可移动距离三分之一判定，标题和列表顶部拖动验证短滑回弹、长滑完成，保留箭头和约 68% 最大高度。未实机测试新版。未发布。

## Levia B 站直连 · 2026-12-15

Android 0.1.0-internal.levia.direct (10)，build/levia-direct/Levia-arm64.apk。版本 9 用户日志两次 PRIVATE_NETWORK，重试 9 次请求覆盖解析与封面，无媒体地址，无法确定实际端口或 DNS 结果。现保留非标准端口 HTTPS 主地址作为同流查找键，绝不连接该端口。只使用播放响应中同流、通过既有 HTTPS/CDN 校验的备用地址，解析到非公网地址仍拦截。403、429、证书及代理策略错误不放行。新增 media_port_blocked、non_public_address、url_blocked 脱敏诊断。

JDK 17 离线 :androidApp:assembleDebug :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test -Pcompact 成功，18/13/8 项无失败。fixtures/test_engine.py 桌面及 Android 归档各 20 项通过，首次相对归档路径在测试切换目录后失效，改绝对路径重跑。APK CRC、引擎脚本、ABI 及与版本 9 的签名一致性已核对。Windows 主机加载 Android yt-dlp 2025.11.12 直连历史授权样本，音视频均 HTTP 206，FFprobe 81.100/81.084 秒。未触发备用地址，未测合并、手机或本次报错链接。未发布。
 
## Levia 最近下载箭头 · 2026-12-15

Android versionCode 9，build/levia-arrow/Levia-arm64.apk。JDK 17 离线 :androidApp:assembleDebug -Pcompact 成功，aapt 核对 ARM64，apksigner 与 8 同证书。-PemulatorTest -PdeviceSuite 构建后 API 31 模拟器通过 13 项 DeviceTest。拖动条居中后单独复测 recentSheetFollowsDragAndStaysAtRelease 通过，含收起、半展开、全展开点击及标题轻触、拖动停留，上限约 68%。未实机验证，未发布。

## Levia 最近下载悬停 · 2026-12-15

Android 0.1.0-internal.levia.sheet (8)，build/levia-sheet/Levia-arm64.apk。JDK 17 离线 :androidApp:assembleDebug -Pcompact 成功，aapt 核对 arm64-v8a，apksigner 核对与版本 7 同证书。:androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -PemulatorTest -PdeviceSuite 在 API 31 x86_64 执行 DeviceTest 全部 13 项通过。新增手势测试最初读取过期坐标，刷新无障碍节点后独立与整套均通过。验证点击不展开、拖动悬停、上限和收起，实测高度 67.98%。未验证真机及长列表联动。未发布。

## Levia 单色鲸图标 · 2026-12-15

内测目录 build/levia-mono。去掉箭头，单色 SVG 生成 Windows PNG 与 ICO。JDK 17 离线 :windowsApp:createDistributable :androidApp:assembleDebug -Pcompact 成功。Windows 启停、ICO 散列和 7z 测试通过。ARM64 versionCode 7，aapt 确认前景和主题图标引用一致，签名与 6 一致。未连接手机，未实机安装，未重跑业务测试。未发布。

## Levia · 2026-12-15

内测目录 build/levia。Android 0.1.0-internal.levia (6)，Levia-arm64.apk。Windows Levia-x64.7z。应用名统一，图标改为鲸鱼。支持预解析期间确认默认设置，详见 ADR 0007。保留包名、存储路径与签名。未发布。

JDK 17 离线临时同步目录执行 Gradle。首次联合构建 Android 按钮参数错误，改用具名 modifier。Windows 测试报告先后出现 EOF 和中间文件缺失，未确定原因。分开执行 :windowsApp:test --rerun 成功 8 项，:androidApp:assembleDebug -Pcompact 成功，aapt 核对 ARM64 及 Levia 名称，apksigner 与 Emperor 同证书。:shared:jvmTest 18 项、:shared:testAndroidHostTest 13 项无失败。:windowsApp:createDistributable 成功，启动关闭、ICO 散列和 7z 校验通过。:androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -PemulatorTest -PdeviceSuite 成功，API 31 x86_64 DeviceTest 全部 12 项通过，覆盖提前确认后关闭、输入替换及代理失败。未在 ARM64 实机执行提前确认后联网下载，未比较网速。

## Emperor · 2026-12-14

所有语言统一使用 Emperor，沿用企鹅图标。build/emperor 内测版 Android versionCode 5 与 4 签名一致，aapt 核对默认、zh、zh-CN 标签。JDK 17 compact 构建成功，共享 JVM 17 项、Android 宿主 13 项、Windows 8 项无失败，Windows 启停通过。未实机安装，未发布。

## 帝企鹅 Emperor Penguin · 2026-12-14

Android 内测版 0.1.0-internal.penguin (4)，Windows 内测版 0.1.0。保留应用 ID、签名、数据及下载路径。构建输出在 build/penguin。JDK 17 离线 compact 构建 assembleDebug、createDistributable 成功。共享 JVM 17 项、Android 宿主 13 项、Windows 8 项无失败。Windows 启停测试通过，发行目录 ICO 与设计文件散列一致。aapt 核对 ARM64、中文及默认名称、启动图标前景 penguin，apksigner 核对与 preview 证书一致。ADB 无设备，未覆盖安装或验证真机显示。未发布。

## Android ARM64 首页预解析与封面 · 2026-12-14

版本 0.1.0-internal.preview，versionCode 3。内部 APK `build/preview/android/Raven-arm64-v8a-preview.apk`，60,289,640 字节，SHA-256 为 `59415dd8e9e6c5453eecd1574b7cb933eb14aa39b0bf1403312e542b71ac2202`。apksigner 同证书，aapt 核对包名与单 ABI，ZIP CRC 及内置脚本比对通过。使用 adb install -r 在已连接的 ARM64 设备上从版本 2 覆盖安装，升级前后首次安装时间、UID 和应用存储 inode 一致。MainActivity 返回 ok。未读取原应用历史内容。未发布。设计见 [ADR 0007](adr/0007-android-preview.md)。

本轮在 Windows、JDK 17、本地同步目录测试。日志及模拟器首页截图见 `build/preview/reports`。

- `gradlew.bat :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -PauthorizedSmoke -PdeviceSuite --max-workers=4` 后通过 adb 运行 AuthorizedSmoke#biliPreview。测试使用独立包及已授权 B 站样本，API 37 ARM64 真机。第一次发现 Android BitmapFactory 默认采样值为 0，已显式初始化。第二次站点视频 206、第三方音频 403。按本次播放响应优先选择同流的站内节点后完整通过。模拟用户输入到 Workspace，确认之前队列没有新任务，预览与历史封面均解码成功。打开设置、关闭、重开并提交，9 次解析与封面请求，未重复提取，随后音视频各 206。入队到首个媒体 GET 316 毫秒，到完成 5466 毫秒。第一条解析请求到入队另有约 11.8 秒，结果仅为一次实测。文件回读 FFprobe 为 81.1 秒，2433 帧，3230039 字节。已清理真机的测试包与测试文件。
- `gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test --max-workers=4 -Pcompact --continue` 成功，lint 0 错误、13 警告，仍有 Kotlin 底部面板 API 弃用提示。共享 JVM 17、Android 宿主 13、Windows 8 项通过。两种 yt-dlp 归档运行 fixtures/test_engine.py 各 18 项通过，含首选同流自有节点与 403 停止。部分构建使用增量缓存。
- API 31 x86_64 模拟器使用 `gradlew.bat :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite --max-workers=4` 及指定模拟器的 adb instrumentation。首页测试早期错误地要求禁用按钮可点击，后遇到重建时活动窗口不可读。改为用可执行的无障碍操作填入双链接、验证打开和关闭面板并重建后重复，重建后刷新窗口事件。最终完整重跑 DeviceTest 12 项，0 失败、0 跳过。含单链接输入与取消、站点默认画质、多链接确认、未确认不提交的测试。报告见 `build/preview/reports/device-suite.txt`。
- 未在 X、YouTube 和全部输出格式上进行在线封面实测。站点未提供可用封面且本地缩略图不可读时记录保留文字。临时解析会话等待 120 秒，过期后确认将重新解析。

## Android ARM64 诊断 v4 与 B 站真机验证 · 2026-12-14

已按用户确认执行 adb install -r，版本 0.1.0-internal.diag4，versionCode 2，包名 org.ravenmedia.android。内测文件 `build/diag4/android/Raven-arm64-v8a-diag4.apk`，60,272,220 字节，SHA-256 为 `4a18f0ae11ffeae928e7523c0533fb1a239b001689fe0ab499d807ddd7e34970`。apksigner 和旧包同证书，aapt 单 ABI arm64-v8a，ZIP CRC 和 APK 内脚本比对通过。首次安装时间、UID、数据目录及存储 inode 均保持一致。升级后启动 MainActivity 返回 ok，4 秒后进程在运行。未读取原版用户数据库。未公开发布。

Windows、JDK 17、同步临时目录。报告见 `build/diag4/reports`，决策见 [ADR 0004](adr/0004-android-route.md)。

- `gradlew.bat :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -PauthorizedSmoke -PdeviceSuite --max-workers=4`，在 ARM64 API 37 手机通过 adb 运行独立 integration 包。保持原网络和系统代理。AuthorizedSmoke#biliVideo 首轮在发送前被 PROXY_TARGET_NOT_ALLOWED 拦截，增加受限的精确媒体地址支持后主节点 567、备用 403。增加 m4s 起始范围请求后，同一授权短链两次成功。两路 HTTP 206，MediaStore 写入后回读并 FFprobe 计帧，两次均为 81.1 秒、2433 帧、3230039 字节。已清理测试文件与两个测试包。真实在线验证使用相同引擎脚本的独立测试构建，未在用户主应用创建下载记录。未确认此前 TLS_EOF 的外部成因，未覆盖其他代理出口和全部媒体节点。
- 真机 DeviceTest 的 retryMigratesBiliAndCapturesOnlyOptedInRequests、proxyRefusalSurvivesQueueAndLogExport、loopbackSelectionAndDiagnosticAddressFiltering 全部通过。覆盖版本与请求指标、日志写入回读、清除与 IP 过滤。此次未重跑完整模拟器套件。
- `fixtures/test_engine.py` 桌面及 Android 归档各 18 项通过，包含本地 CONNECT 200 后 TLS 断开、同域重定向权限隔离及范围续传。`gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test --max-workers=4 -Pcompact --continue` 成功，lint 0 错误、12 警告。共享 JVM 17、Android 宿主 13、Windows 8 项通过，部分增量复用。本轮未做 Windows 分发包。

## Android ARM64 B 站 TLS 复测包 · 2026-12-14

内测包 `build/bili-tls/android/Raven-arm64-v8a-bili-tls.apk`，60,267,380 字节，SHA-256 为 `f777d36a735a480906db34cfc46c1452179d4b59d61c4e0ed6e8597236450746`。包名、开发签名同上一包，arm64-v8a 单 ABI，apksigner、APK CRC、内置脚本一致性检查通过。未公开发布。

新日志的 B 站 API 在发送前 TLS 失败，无法归因于特定代理或证书。引擎现展开 yt-dlp 包装的异常，传递有限的安全连接错误分类。分 P 接口 TLS 故障时可读取本次 HTTPS 视频网页中的列表。首次请求播放信息发生非证书类 TLS 故障时，尝试使用网页已有、匹配 BV 和 CID 的公开 DASH 数据。拒绝已标记的预览、受限、DRM 和非许可域名。缺少可用网页数据且 TLS 提前断开时额外重试一次。沿用系统路由与证书验证，保留 567 备用节点机制。

Windows / JDK 17，同步临时目录执行以下验证。构建及 lint 输出在 `build/bili-tls/reports`。

- `gradlew.bat :androidApp:connectedDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite :windowsApp:test :shared:jvmTest :shared:testAndroidHostTest --max-workers=4 --continue` 成功，API 31 x86_64 模拟器 11 项、Windows 8 项、共享 JVM 16 项、Android 宿主 12 项，失败及跳过均为零。
- `gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact --max-workers=4 --continue` 成功，lint 0 错误 12 警告。
- `fixtures/test_engine.py` 桌面和 Android 归档各 16 项通过。首次桌面测试暴露新版调用 fatal 参数差异，改为透传后重测。另用自制网页和注入 TLS 异常验证 Android 归档入口能提取音视频流，缺少播放数据时返回 TLS / TLS_EOF。未在真实 B 站、ARM64 手机及用户代理环境验证，未确认该页面是否提供可用播放数据，也未实测其 CDN 切换。

## Android ARM64 B 站 HTTP 567 复测包 · 2026-12-14

内测包 `build/cdn/android/Raven-arm64-v8a-cdn.apk`，SHA-256 为 `b09a9821d1496c842b0671675357f35070ff79f9f7e1184f468dd5eb87b5c4a5`。用户日志显示系统代理下解析成功，媒体同一节点连续返回 567，无法判断节点或代理出口的具体原因。仅在 B 站媒体 GET 返回 567 时尝试播放接口同流提供的最多两个 HTTPS bilivideo.com 备用地址。保留 Range，清除显式认证头，继续按系统路由和原网络安全校验处理。无备用地址或均失败仍可能失败。

JDK 17 临时构建目录执行 `gradlew.bat :androidApp:assembleDebug :windowsApp:test :shared:jvmTest :shared:testAndroidHostTest -Pcompact --max-workers=4 --continue` 成功，两个共享测试任务使用缓存，见 build/cdn/gradle.log。fixtures/test_engine.py 在桌面及 Android 内置 yt-dlp 2025.11.12 各通过 13 项。另以 Android 内置引擎及本地测试响应验证 BiliBiliIE 到 HttpFD 的 567 切换和文件字节。apksigner、ABI、APK CRC 和引擎脚本一致性通过，与提速包同证书。未复测真实站点、模拟器和 ARM64 手机。

## Android ARM64 速度测试包 · 2026-12-14

覆盖安装 `build/speed/android/Raven-arm64-v8a-speed.apk`，60,264,976 字节，57.47 MiB，较上一包增加 4.95 MiB。SHA-256 为 `8f62569b55ae4058519ffac0dcdfe0d5b922e0d9d5f999d610a6a59e1e3c210a`。aapt 检查包名 org.ravenmedia.android、0.1.0-internal、versionCode 1、minSdk 31、targetSdk 37、arm64-v8a 单 ABI。apksigner 验证通过，与上一版 bili 包开发证书相同。检查 ZIP CRC、引擎源码一致性、ARM64 libaria2c.so 的 ELF 架构及 16 KiB 加载段对齐、依赖压缩包完整性和测试文件隔离。未公开发布。设计见 [ADR 0006](adr/0006-android-transfers.md)，原始输出见 `build/speed/reports`。

### 测试与实际结果

- Windows、JDK 17，同步本地临时源码目录执行 `gradlew.bat :androidApp:connectedDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite :windowsApp:test :shared:jvmTest :shared:testAndroidHostTest --max-workers=4 --continue`，最终成功。Android API 31 x86_64 设备 11 项、Windows 8 项、共享 JVM 15 项、Android 宿主 11 项，无失败或跳过。Windows 自制 HTTP 样本增加一次解析后直接下载的文件比对。
- `.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 11 项通过，包括双流单次解析复用、并发与限速、区间不支持时回退和进度字节去重。连同上述各平台共 56 次测试执行，含跨平台重复。
- `gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact --max-workers=4 --continue` 成功，lint 0 错误、12 警告。
- 在 API 31 模拟器上用 FFmpeg 生成 27,749,034 字节 MP4。自制本机 HTTP 服务对每条连接施加 1 MiB/s 上限。相同文件，最终一轮 yt-dlp 单连接 26.491 秒，多连接 7.107 秒，传输耗时比约 3.73。两份文件的 SHA-256 与源文件一致，FFprobe 确认输出 MP4。原生 aria2 1.37.0 实际运行，含探测共 7 次区间请求，客户端上游读取并发上限为 4，服务端请求处理线程峰值为 5。两者统计口径不同，换段时旧处理线程可能尚未退出。测试未走公网或手机 VPN，不代表 X 下载提速倍数。
- 初次集成发现 aria2c 运行时缺 libz.so.1，已将同版本 Python 包的原生库目录加入子进程搜索路径。Windows 临时目录短路径比较误拒已改为规范化后比较。修正测试中上下文管理器的返回值后重跑通过。
- 未接入 ARM64 真机。未验证线上 X 视频、真实代理下的加速与续传、最新包 B 站和 X GIF 在线回归，未完成 1.0.0 发布验收。

## 上一轮 Android ARM64 B 站内测包 · 2026-12-14

`build/bili/android/Raven-arm64-v8a-bili.apk`，55,078,012 字节。SHA-256 为 `6de60cb38b18b88aff23f1c726d1e6895685bc6d91a3f4056edd4a8b9cc73eb4`。aapt 确认包名 org.ravenmedia.android，0.1.0-internal，versionCode 1，minSdk 31，targetSdk 37，仅 arm64-v8a。apksigner 校验通过，证书与上一轮 proxy-ip 内测包一致。已核对 APK 的 ZIP CRC、工作区引擎源码与 assets/raven_engine.py 字节一致。未公开发布。

修复 bili2233.cn 的站点识别和系统代理目标校验，支持旧任务重试重判、整段 B 站文案和 Android 系统分享。报告 v3 提供可选请求链、错误原因、状态、耗时、引擎版本和脱敏地址。设计与隐私范围见 [ADR 0005](adr/0005-bili-diagnostics.md)。本次在 Windows 上将源码同步到本地临时构建目录，JDK 17。原始 XML、Python 日志和 lint 报告见 `build/bili/reports`。

- `gradlew.bat :androidApp:connectedDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test --max-workers=4 --continue` 最终成功。API 31 x86_64 模拟器 10 项、共享 JVM 15 项、共享 Android 宿主 11 项、Windows 8 项均零失败零跳过。首轮分享 UI 测试无法通过文字查询定位 Compose 输入框，截图显示已提取短链。改为遍历可编辑节点并断言完整输入值后重跑通过。另覆盖旧任务重试、系统代理受控拒绝、脱敏地址开关、清理及导出回读。
- `.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 8 项通过。用本地测试端点验证 302 跳转与 429 响应、跳转拒绝和敏感信息过滤。以上共 52 次测试执行，包含跨平台重复用例。
- `gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact --max-workers=4 --continue` 成功，lint 0 错误、12 警告。未连接 ARM64 真机，没有收到可在线下载的 B 站授权样本。真实 B 站媒体下载、用户当前 VPN 下的运行结果及本版 X 在线回归待验证。未执行完整发布验收。

## 上一轮真机反馈 · 2026-12-13

用户反馈 X GIF 下载成功。B 站视频仍失败，日志显示站点为 `OTHER`，在解析阶段触发 `SYSTEM_PROXY / PROXY_TARGET_NOT_ALLOWED`。下次优先核查分享链接识别与代理目标限制，详见 [开发交接](HANDOFF.md)。

## 历史 Android ARM64 测试包 · 回环代理与本机 IP 导出

2026-12-13。覆盖安装 `build/proxy-ip/android/Raven-arm64-v8a-proxy-ip.apk`，55,066,728 字节。已通过 aapt 单 ABI、包名及 SDK 检查，apksigner 校验成功，与上一日志包使用同一开发证书。SHA-256 见 `build/proxy-ip/SHA256SUMS`，测试报告见 `build/proxy-ip/reports`。

- 两次新重试均在解析阶段报告 PROXY_NOT_LOCAL。修正 Android 与 Python 之间传递代理端点时写死地址的问题，增加导出前可选的本机 IP 快照，详见 [ADR 0004](adr/0004-android-route.md)。旧日志不能还原当时的地址。需保持网络状态不变，复测后在日志预览勾选“附加当前本机和代理 IP”。
- `gradlew.bat :androidApp:connectedDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test --max-workers=4 --continue` 成功。Android API 31 x86_64 模拟器 8 项、共享 JVM 13 项、Android 宿主 10 项、Windows 8 项均通过。新增端点校验、IP 过滤及内嵌提取器实际连接测试。测试路由指定非默认 IPv4 回环监听地址，测试端收到预期 HTTPS CONNECT 后返回受控 403。没有向外部站点转发请求。
- `.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 6 项通过。`gradlew.bat :androidApp:assembleDebug -Pcompact -PemulatorTest --max-workers=4` 成功。模拟器覆盖安装后，检查预览默认不勾选，分别勾选、取消后使用系统文件选择器保存 TXT，回读比对任务事件相同，仅开启时有网络信息。
- `gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact --max-workers=4 --continue` 成功。lint 0 错误、12 警告。构建时仅在模拟器上验证，后续用户真机反馈见上方交接记录。未公开发布。

## 上一轮 Android ARM64 日志导出内部测试包

2026-12-13。历史构建 `build/logs/android/Raven-arm64-v8a-logs.apk`，55,061,196 字节，SHA-256 `c9ca2e64bd008ac8c32e1bb28a33b907313f76eccfc43c7b4dad8847d8d72ba2`。aapt 验证单 ABI arm64-v8a、minSdk 31、targetSdk 37。apksigner 已验证 APK 签名，开发证书与旧内部包一致。构建来自同步到本地临时目录的工作区源码，未公开发布。

- 先重试，再从失败任务点“导出日志”，或在设置的本地诊断中筛选。预览后可复制或使用系统文件选择器保存 UTF-8 TXT。写入后逐字节回读验证。每次最多导出最近 30 条符合筛选条件的事件。
- v2 只导出固定字段，包括相对时间、报告内编号、站点、尝试次数、阶段、错误、失败前阶段和可识别的网络原因。无原始异常、链接、账号、路径、代理地址或端口。旧事件缺失的字段显示为横线。沿用现有网络策略，无自动上传。仅 Android 新增文件导出。
- `gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact :windowsApp:test --max-workers=4 --continue` 成功。lint 0 错误、12 警告。Windows 测试 8 项通过。
- `gradlew.bat :androidApp:connectedDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite :shared:jvmTest :shared:testAndroidHostTest --max-workers=4 --continue` 成功。API 31 x86_64 模拟器 6 项、共享 JVM 13 项、Android 宿主 10 项通过。测试专用路由返回代理端口不匹配，验证下载引擎、队列、脱敏报告和 MediaStore 文件读写，导出内容与预览相同。
- `gradlew.bat :androidApp:assembleDebug -Pcompact -PemulatorTest --max-workers=4` 成功。模拟器覆盖安装普通压缩包，在设置中选全部阶段，实测预览、系统选择器保存、成功提示及 Downloads 文件回读。`.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 5 项通过。报告在 `build/logs/reports`，校验值在 `build/logs/SHA256SUMS`。
- 本次未连接 ARM64 真机，未验证用户的 Clash 环境或在线 X 动图下载，尚不能确定具体拦截原因。未执行完整发布验收。

## 上一轮内部构建 · Android X 下载修复与体积优化

2026-12-13。本轮历史产物保存在 build/compact，原 build/internal 仅作基线。新旧 APK 同一开发证书，apksigner verify 验证成功。aapt 确认包名 org.ravenmedia.android、minSdk 31、target 37、ARM64 单一 ABI。没有使用正式密钥。完整哈希见 build/compact/SHA256SUMS，原始 XML、lint 文本和 Python 测试结果见 build/compact/reports。

| 产物 | 原体积 | 当前体积 | 文件 |
|---|---:|---:|---|
| Android ARM64 | 85.8 MiB | 52.5 MiB | android/Raven-arm64-v8a-compact-vpn-fix.apk |
| Android 模拟器 x86_64 | 88.7 MiB | 55.3 MiB | android/Raven-x86_64-compact.apk |
| Windows 目录 | 446.7 MiB | 412.1 MiB | 解压后含应用与运行时 |
| Windows 安装包 | 192.8 MiB | 185.0 MiB | windows/Raven-0.1.0-compact-x64.msi |
| Windows 便携压缩包 | 无 | 116.8 MiB | windows/Raven-0.1.0-compact-x64.7z |

- X 解析阶段的 PRIVATE_NETWORK 已在模拟器复现。增加系统 VPN 路由与本机代理校验。使用单独测试入口实测授权样本成功，Android 原生 GIF 回读 40 帧、4 秒。宿主 VPN 路由条件由测试入口提供，手机端 Clash 和 ARM64 仍需实测。详见 [ADR 0004](adr/0004-android-route.md)。在线测试命令为 `./gradlew.bat :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -PauthorizedSmoke -PemulatorTest -PdeviceSuite`，在独立测试应用私有目录经标准输入提供样本后用 AndroidJUnitRunner 单独执行 AuthorizedSmoke。默认构建不包含样本。
- `./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact :windowsApp:test :shared:jvmTest :shared:testAndroidHostTest --max-workers=4 --continue` 成功。共享 JVM 12、Android 宿主 9、Windows 8 项通过。Android lint 0 错误、12 警告，包括 ChromeOS ABI、KTX 建议和测试注解依赖版本、版本目录建议。
- `./gradlew.bat :androidApp:connectedDebugAndroidTest -Pcompact -PemulatorTest -PdeviceSuite --max-workers=4` 成功，独立应用 ID 下 5 项设备测试通过。另用 `./gradlew.bat :androidApp:assembleDebug -PemulatorTest -Pcompact --max-workers=4` 构建无测试保留规则的应用，在全新 RavenCompact31 模拟器启动成功，另在 RavenApi31 模拟器覆盖安装保留历史，转换后通过外部 FFprobe 核验 192×128、24 帧、2 秒。
- `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 5 项通过。上述四类测试加 Python 共 39 次执行，含跨平台重复用例，0 失败、0 跳过。单独授权在线测试未计入。未运行 GitHub Actions。
- Windows 使用 JDK 17 jlink --compress=2，保留原模块。SQLite JDBC 保留 Windows x64 本机库和 Java 服务。对比同版本 FFmpeg 共享库，所需文件合计 246,184,960 字节，超过 Essentials 的 220,965,888 字节，故沿用 Essentials。保留 Node、Python、yt-dlp 和 FFprobe。已执行 :windowsApp:createDistributable、:windowsApp:packageMsi、Test-Windows.ps1。MSI 只做了构建和散列核对。NanaZip 7.0 使用 128 MiB 字典固实压缩，7z t 成功，解压 233 个文件逐一核对 SHA-256 一致。

### 本轮发现并修复的问题

R8 压缩测试 APK 时缺 Error Prone 编译期注解，补充 androidTestCompileOnly 后通过。独立设备测试调用的追踪 API 曾被优化，设备测试变体增加专用保留规则。Lint 指出 RouteInfo.getType 最低 API 33，Android 12 改用接口与路由匹配，API 33 起再检查路由类型。首次安装在 Commons Compress 反射创建 AsiExtraField 时失败，旧覆盖安装因已有解压文件未触发。已在所有压缩构建保留 ZipExtraField 实现类与公开无参构造方法，撤下有问题的早期包。最终 ARM64 文件 SHA-256 为 `60df29521ba9348b20f4df69c459303173b8516859cf88bf424dc1c69931da7b`。

以下是压缩和 VPN 修复前的历史基线，原验收表的未完成项继续保留。

## 验证环境

- Windows x64，系统报告 NT 10.0.26300，PowerShell 7，指定 JDK 17.0.12。Gradle 9.6.0、Kotlin 2.4.21、AGP 9.3.1、Compose Multiplatform 1.12.2、Material3 1.5.0。Windows 10 22H2 尚未实测。
- SDK Platform 37.0，Build Tools 36.0.0。Android 12 模拟器 RavenApi31，API 31 x86_64。普通调试 APK 仅 arm64-v8a，模拟器测试变体显式指定 x86_64。设备测试启用独立 .integration 应用 ID，避免改动开发版历史。没有可用 ARM64 设备。
- Windows 本地 Python 3.13.11、yt-dlp 2026.12.12、EJS 0.9.0、Node.js 24.19.0、FFmpeg/FFprobe 9.1 Essentials。Android 使用 youtubedl-android 0.18.1 的 Python、yt-dlp、QuickJS 和 FFmpeg 工具。Android 与 Windows 所用提取器版本不同，升级与兼容风险见 [ADR 0002](adr/0002-engine.md)。
- H 盘构建曾遇到 R.jar 文件锁。后续使用本机 C 盘临时目录同步源文件、Gradle 锁和已准备的工具进行验证。忽略构建缓存、AVD 与用户数据。未执行 GitHub Actions。未把测试素材、授权链接和参数写入版本控制或测试报告。

## 执行命令与最近结果

在项目目录显式指定 JAVA_HOME、ANDROID_HOME。完整构建与测试已分别执行，后续增量构建重用了 Gradle 缓存，不重复计数。XML、Python 输出和 lint 文本在本机 build/internal/reports。组件准备脚本本次复验使用已下载且校验匹配的归档。

| 命令或检查 | 结果 |
|---|---|
| `./scripts/Prepare-Windows.ps1` | 缓存哈希检查和重新解压成功。 |
| `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` | 3 项通过，涵盖提取器媒体 ID、网络拒绝和隧道范围。 |
| `./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite :windowsApp:test :shared:jvmTest :shared:testAndroidHostTest --continue` | 17 秒，成功。JVM 12、Android 宿主 9、Windows 8、模拟器 4，XML 记录 0 失败、0 错误、0 跳过。宿主与 JVM 有重复的共享用例。 |
| `./gradlew.bat :windowsApp:authorizedSmoke` | 授权样本单独运行，两次成功。运行在后续缓存指纹、诊断与托盘变更前，未重复访问。 |
| `./gradlew.bat :androidApp:assembleDebug -PemulatorTest :windowsApp:packageMsi --continue` | 51 秒，成功。模拟器调试包通过 adb install -r 更新安装、冷启动、实际转换和历史校验。MSI 仅构建，未执行系统安装。 |
| `./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug :shared:jvmTest :shared:testAndroidHostTest :windowsApp:createDistributable :windowsApp:test --continue` | 34 秒成功，补充测试后再次运行 4 秒成功。aapt 核对 minSdk 31，target 37，默认产物仅 arm64-v8a。lint 0 错误、10 警告，ChromeOsAbiSupport 1 项，UseKtx 9 项。AGP 另提示原生库未剥离调试符号、assets 源集旧 API 弃用。 |
| `./scripts/Test-Windows.ps1` | 包内 Python、Node、FFmpeg 和 FFprobe 启动成功。隔离状态目录下 Raven 窗口响应，关闭请求成功，退出码 0。 |

本轮 36 次自动化用例执行通过，含共享用例在不同测试目标的重复执行。设备端实际覆盖主页首次加载和重建、Keystore 验证篡改、内置 Python 提取器拒绝 file 协议、FFmpeg 生成 8 帧 GIF 及 MediaStore 同名编号、回读比对和校验。上述数字不代表 20 项整体验收通过。

## 本机内部产物

以 build/internal 为基准。Windows 目录下的 Raven.exe 必须与其 app 和 runtime 一起使用。源目录与构建副本共有 74 个非 Markdown 输入文件经 SHA-256 比对一致。已核对复制后的 Windows 目录全部 233 个文件及 MSI、APK。完整清单位于同目录 SHA256SUMS。

| 文件 | SHA-256 |
|---|---|
| windows/Raven-0.1.0.msi | 8efbf65d1fa4bf4ca55899b812ecaea5d12b84469c421826d404e2cdc6ea4f5f |
| android/Raven-arm64-v8a-debug.apk | 6ab67b68654145136378382cac0643402b80ad940033c0e2bd754068fce81519 |
| android/Raven-x86_64-debug.apk | 3aa9a387366c48e05df3ecd8123c42c041b2155b2d727bcb41bdbbfbb4c8080e |

## 验收范围

各行仅陈述已观察到的行为。缺少验证、尚未实现和有条件支持的部分保留原要求，不能据此判定整个测试项通过。

| ID | 实测或代码范围 | 待完成与风险 |
|---|---|---|
| T01 | KMP 共享代码、Windows 自带运行时目录和 Android 调试 APK 构建。桌面启动，API 31 模拟器安装及重启。 | Win10 最低版本、ARM64 原生运行、全新机器安装卸载。 |
| T02 | Windows 获授权的同一 X 动图两次实际下载转换。自制 MP4 由测试专用回环 HTTP 服务传输，逐字节相符。 | 无 B 站和 YouTube 授权样本。三站短链、更多站点、补充引擎和 Android 外网仍需验证。 |
| T03 | 双端具有主动粘贴、快速和详细配置入口，Windows 拖拽、Android 文本分享接收已接线。模拟器系统选择器读取自制 MP4。 | 自动审批以策略阻止为由拒绝通过 ADB 注入分享意图。分享、拖拽、取消、多链接和默认行为仍需完整端到端验证。 |
| T04 | X 媒体实体类型 animated_gif，产物 320×206、40 帧、4 秒、2,094,205 字节。通过 GIF 头、循环、帧数、尺寸及时长检查。自制 192×128 的 24 帧素材，调整为 5 fps 后 10 帧。 | 静音普通 X 视频及未知类型在线样本、长视频资源上限、精细预览、磁盘不足与中途取消。 |
| T05 | 实验素材用 CPU 转出 MP4、MKV、WebM、APNG、WebP、MP3、FLAC、Opus 和 AAC，FFprobe 校验容器及帧数或音频时长。手动选择失效流会失败。 | 分轨在线合并、HDR、复杂音轨和完整预设矩阵未验收。 |
| T06 | 本机三帧实编码探测中 h264_nvenc 和 libx264 成功，QSV 会话失败 -9，AMF 缺 DLL。GIF 使用调色板滤镜。 | 需实测硬件中途失败、CPU 回退、Android MediaCodec 及驱动变化。 |
| T07 | 匿名访问，Windows DPAPI 与 Android Keystore 保护任务数据。 | Cookie 导入、多账号、过期处理、支持登录和登出未完成。队列加密不代表账号功能完成。 |
| T08 | 当前系统隧道下 X 下载成功，私网限制有自动化用例。 | 普通系统代理兼容未完成，当前拒绝不支持的路径。断网、限流、超时、重定向及 Android VPN 需复验。 |
| T09 | SQLite 队列、并发约束、暂停取消重试和前台服务。Windows 重启后原文件被移走仍可复用缓存，篡改缓存同长度字节会拒绝提交。Android 保存失败后同一记录重试成功。Windows 排队取消、复制时暂停恢复、意外退出再打开、任务栏进度计算有自动化验证。托盘、通知与退出确认尚待实际交互测试。 | 调度排序、多选、全局限速、自动退避、Wi-Fi 限制、定时、跨阶段中断对账、后台时限与通知操作。 |
| T10 | 有按页选取和媒体 ID 校验，限制主页与非媒体输入。 | 分 P、合集、列表、Shorts 和 X 混合条目在线样本、父子聚合及大列表确认。 |
| T11 | 默认下载不请求附件。 | 字幕、弹幕、封面、章节、简介、元数据各自选择、保存、嵌入或烧录尚未完成。 |
| T12 | X 基名按本地创建时间冻结，实测输出名匹配。跨午夜、DST 重复时间、阿拉伯语环境、长正文和保留名测试。已有同名时 12 个 Windows 并发写入无覆盖。历史可校验文件，区分篡改、缺失、无散列旧记录。 | 全部模板变量、分级目录、移动重命名删除、SAF 输出、授权撤销、重解析点和跨卷故障。 |
| T13 | 依赖锁、Wrapper 校验和 Windows 下载包 SHA-256。 | 运行时可信清单、更新、回滚、锁定、活动版本租约与恶意包测试。 |
| T14 | Windows FD1 控件与双端自绘图标。模拟器 M3 Expressive 深浅色、动态和固定色切换、深色状态栏白色图标。 | Win10 视觉和输入交互、焦点、读屏、字体缩放和高 DPI 矩阵。 |
| T15 | 已编写本地准备脚本和 Actions 工作流。 | CI 云端、干净环境安装测试、依赖源码及许可审计、发布材料和签名未完成。 |
| T16 | 暂无导入导出验收。 | 选择性备份迁移、预览、验证、回退与恶意数据测试。 |
| T17 | 链接经 stdin 传递，已检查加密记录中不含样本文件名。 诊断预览仅输出结构化字段，合成敏感信息排除、日志清理后重启有测试。 | 手动复制交互、完整报告导出、崩溃日志和全库上限仍待验证。 |
| T18 | 模拟器实切简体中文和英语，跨语言文件名测试通过。 | 所有页面、通知、错误、英文溢出与语言切换后状态复验。 |
| T19 | 有受限参数白名单和预览，拒绝越权选项、格式 ID 注入和模板路径穿越。 | 三引擎完整高级参数、作用域、冲突说明和诊断验证。 |
| T20 | Compose Desktop 导航展开、页面切换、列表、按钮和进度动画，系统与应用减少动效入口。 | 高负载交互、打断、帧时间、对比度、DPI、键盘与减少动效实测。未采用 XAML Islands 或 Composition 原生宿主。 |

## 问题与修复

初期仓库仅有规范和许可证。首次 Wrapper 校验串末尾误含 HTTP 状态码，修正后按 SHA-256 核对。Android 原生依赖的 JitPack 路径返回 404，实际使用 Maven Central。调整 KMP 源集后以 XML 执行数量核对测试，排除 NO-SOURCE。Windows 修复文件对话框宿主类型及反斜杠文件名。WiX 由打包插件获取。构建记录按以下实际命令和任务范围解读。

模拟器第一次转换在 MediaStore 提交前读取 SIZE 失败，改用文件描述符长度。更新安装后重试，公共下载目录 GIF 由外部 FFprobe 读得 192×128、24 帧、2 秒、165,365 字节。队列加密迁移后重启仍可加载历史。深色状态栏图标问题修复后已重新安装检查。

设备测试第一轮下载 javax.annotation-api 时 Maven Central TLS 握手中断，保留 TLS 验证重试。首次运行 3 项中首页检查失败，页面截图有按钮，系统按文本检索未找到 Compose 虚拟节点。改为遍历无障碍树查找同一操作，修复后通过。Windows 新增托盘时代码中 AWT Label 与本地枚举同名，调整为显式导入后重建成功。

最新模拟器调试版在系统选择器再次选择同一自制文件，设置宽 320、10 fps、64 色和循环 2 次。历史新增 raven-sample_01.gif，旧记录显示大小一致、无校验值，新记录显示校验通过。独立拉取后 FFprobe 报告 320×213、20 帧、2 秒、278,896 字节。验证后关闭本次启动的模拟器。

## 发布判断

核心三站端到端验收缺 B 站及 YouTube 授权样本，Android 外网和分享仍缺实测。账号、附件、队列调度、组件管理、备份、文件管理、动效验收、安全和许可审核等仍有首发缺口。保留 REQUIREMENTS 的全部范围。继续内部开发，不能准备 1.0.0 或公开发布。恢复、校验和诊断取舍见 [ADR 0003](adr/0003-recovery.md)。

## 2026-12-26 · 正式签名演练

在 0.2.8 源码上运行 gradlew.bat --offline :androidApp:assembleRelease 和 scripts/Sign-Android.ps1 成功。apksigner verify --verbose --print-certs 通过，v3 单签名，证书与 RELEASE.md 一致。build/signed 内的 0.2.8 仅供演练，不替换线上同版本。未测试真机安装、离线密钥恢复或 Windows 签名（无受信任代码签名证书）。未发布。

## 1.0.0 · 2026-12-26

Android versionCode 23，assembleRelease 后使用 Sign-Android.ps1 正式签名。旧调试签名版需备份后卸载重装。Windows MSI 未签名，UpgradeCode 与 0.2.8 一致。运行 fixtures/test_engine.py（41 项）、离线 Gradle :shared:jvmTest、:shared:testAndroidHostTest、:windowsApp:test、:androidApp:lintRelease（0 错误，19 警告）、:androidApp:assembleRelease、:windowsApp:createDistributable、:windowsApp:packageMsi 及 scripts/Test-Windows.ps1 通过。双端引擎、浏览器组件和安装包元数据校验通过。日志位于 build/release-100。未进行真机安装或 Windows 覆盖安装测试。
