# 测试与验收标准（R30=B）

## 0.2.8 发布构建（2026-12-26）

DeepSeek Harness 使用本地 `build/release-028/build.ps1` 运行 `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 和 `./gradlew.bat --offline --no-daemon --console=plain --max-workers=3 -Pcompact -PleviaOutputBase=levia-028-stable :shared:jvmTest --rerun :shared:testAndroidHostTest --rerun :windowsApp:test --rerun :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue`。全部通过，Lint 0 错误、22 条警告。`./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-028-stable/main/app` 启动退出正常。

本地 `build/release-028/verify.ps1` 验证 APK 和 Windows 分发目录的下载引擎及播放脚本与源码一致，Windows 浏览器辅助程序、绑定、加载器和许可文件齐全。Android ARM64 版本码 22，调试证书与 0.2.7 一致，已关闭调试。Windows MSI 未签名，升级码与 0.2.7 一致。下方浏览器联网测试使用发布前的本地测试包。本轮未验证 Android 真机、Windows 安装或双端覆盖升级。

## 抖音内置浏览器（本地测试包，2026-12-26）

- DeepSeek Harness 执行 `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 和 `./gradlew.bat --offline --console=plain --max-workers=3 -Pcompact -PleviaOutputBase=levia-browser :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test --rerun :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable --continue`。Python 41、共享 JVM 39、Android 主机 18（复用已有结果）、Windows 16 项通过。Lint 0 错误、22 条警告。Windows 分发目录启动退出正常。Windows 离线夹具验证预览、重新打开已选来源、传输及临时地址不入队列。
- 三条授权作品的普通解析都取得了抽帧未见抖音水印的文件。单独在 Windows 调用 WebView2，模拟静态数据不可用，三条都曾取得与普通解析逐字节一致的文件，部分尝试超时，重试后成功。测试使用独立 HTTP 客户端读取候选，未通过完整桌面 UI 运行三次下载。没有普通解析实际失败的样本，不能估计兜底增益。
- `-PdeviceSuite -PemulatorTest -PauthorizedSmoke` 下，在只读 Android 12 x86_64 模拟器运行 `AuthorizedSmoke#douyinBrowser`，从一条授权作品取得实际播放地址、尺寸和时长。测试从集成包私有 files/authorized-input 读取数字作品 ID 并删除。未验证 Android 真机或完整联网落盘。Windows ZIP 和 ARM64 APK 为本地测试包，未发布。

## 抖音分享链接（0.2.7，2026-12-26）

- 公开分享页的无签名播放地址仅额外识别单个 `logo_name=aweme_diversion_search`。原分享地址保持不变，派生播放地址移除此字段。离线测试覆盖重复值、空值、其他值、附带签名和播放 ID 不匹配。一个授权样本返回 576×768 的公开播放版，抽查五帧未见平台水印。未验证全部作品或真机下载。
- DeepSeek Harness 执行 `build/release-027/build.ps1`（离线、`-Pcompact -PleviaOutputBase=levia-027-stable`）。Python 39、共享 JVM 39、Android 主机 18 项通过。Lint 0 错误、22 条警告。首次 Windows 15 项中 `StorageTest.batchRollbackRetryAndLogCleanupSurviveRestart` 第 77 行失败，合并构建返回 1。未修改源码或断言，单独运行 `./gradlew.bat --offline --console=plain --max-workers=2 -Pcompact -PleviaOutputBase=levia-027-stable :windowsApp:test --rerun` 后 15 项全部通过，首次失败原因未确定。
- `./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-027-stable/main/app` 与本地 `build/release-027/verify.ps1` 通过。APK 与 Windows 分发目录中的引擎和源码一致。Android 版本码 21，调试证书与 0.2.6 一致，已关闭调试。Windows MSI 未签名，升级码不变。本轮未实测安装或覆盖升级。

## Android 网页登录 B 站（0.2.6，2026-12-26）

- Windows x64、JDK 17.0.12，离线执行 `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v` 通过 39 项。执行 `./gradlew.bat --offline --no-daemon --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-026-stable :shared:jvmTest --rerun :shared:testAndroidHostTest --rerun :windowsApp:test --rerun :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue` 成功：共享 JVM 39、Android 主机 18、Windows 15 项通过，无失败或跳过；Lint 0 错误、22 条警告。`./scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-026-stable/main/app` 启动退出通过。
- 以 `-PdeviceSuite -PemulatorTest -PauthorizedSmoke` 构建独立测试包，在本次启动的只读 RavenApi31（API 31 x86_64）无窗口模拟器、1080x2200 / 字体 1.0 下运行：`BiliLoginTest` 2 项全部通过（仅允许三个 B 站 HTTPS 页面；真实 CookieManager 保持 HttpOnly 和域范围并清理临时 Cookie；模拟登录检查失败时保留旧凭据；仅加密保存 SESSDATA）。`BiliLoginSmoke` 2 项全部通过：匿名打开官方登录页，检查切换密码登录后协议区不遮挡登录控件，实际点按两份协议并确认内容可见、系统返回回到表单，以及「在浏览器中查看」把去掉查询和片段的官方地址交给系统浏览器并能返回应用。测试没有填写账号、请求验证码或提交登录。
- 在 900x1600 / 字体 1.3 下，`BiliLoginSmoke#mobileForm` 通过；相同条件下完整运行 `BiliLoginSmoke` 时，`agreementLinks` 在第二次进入协议页后遇到 B 站「验证码_哔哩哔哩」风控页并失败，未将该项记为通过，也未尝试绕过验证。`BiliLoginSmoke` 仅在 `-PauthorizedSmoke` 时编入，联网结果不纳入离线回归门槛。`DeviceTest` 18 项全部通过，包括最近下载面板双向 20% 吸附、键盘 Insets，以及存储、加密、提取器和媒体回归。
- 0.2.6 最终包：`Levia-0.2.6-arm64.apk` 21,660,825 字节，versionCode 20，仅 arm64-v8a、已关闭调试，调试签名与 0.2.5 一致；`Levia-0.2.6-windows-x64.msi` 118,275,247 字节，ProductVersion 0.2.6，未签名，UpgradeCode 与 0.2.5 一致。APK 和 Windows 分发包内引擎脚本均与源码逐字节一致。相比 0.2.5 的发布 APK 21,635,824 字节增加 25,001 字节（约 0.12%）。
- 未验证真实账号登录、短信/验证码、会员画质、真机系统 WebView 或双端覆盖安装。详细构建记录见 [BUILD_STATUS](BUILD_STATUS.md) 和 [HANDOFF](HANDOFF.md)。

## B 站可选授权

`BiliCookiesTest` 覆盖域、路径、有效期、字段过滤、重复值及删除。引擎测试用合成响应验证短链、重定向、封面及媒体节点的凭据隔离。Windows 的 `BiliCookieTest` 使用 `fixtures/bili_engine.py` 替换网络传输，真实子进程和内置提取器处理模拟的匿名 1080p 与授权 2160p 列表，下载的是仓库测试短片。此用例验证选择与传输，不证明真实账号能获得 4K。

2026-12-26 在 Windows 本机执行 0.2.5 发布检查。

- `./.raven-dev/python/python.exe -B fixtures/test_engine.py -v`，39 项通过。
- `./gradlew.bat --offline --no-daemon --console=plain --max-workers=4 -Pcompact -PleviaOutputBase=levia-025-stable :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test :androidApp:lintDebug :androidApp:assembleDebug :windowsApp:createDistributable :windowsApp:packageMsi --continue`，共享 JVM 38 项、Android 主机 18 项、Windows 15 项通过，无跳过。构建成功，Lint 0 错误、22 条警告，Windows 分发包启动退出检查通过。
- `BiliCookiesTest` 额外覆盖原始 `SESSDATA` 值中的 `*`；`BiliCookieTest` 覆盖 B 站匿名/授权切换、默认 Cookie 快速下载、删除后失败以及切回匿名。APK 和 Windows 包中的引擎脚本均与 `shared/src/main/engine/levia_engine.py` 逐字节一致。未使用真实账号，未执行 Android 真机或双端覆盖安装测试。

## GIF 文件大小控制

GifPlanTest 覆盖旧默认值、自定义输入、严格字节边界、参数顺序、回调与失败。EngineTest 和 DeviceTest 在原有真实编码测试中增加限额断言。设备验收还需核对失败后重启改限、取消、存储不足、并发和同名编号。执行情况见 [GIF 限额验证记录](GIF_VALIDATION.md)。

## Levia 0.2.0-beta 增量范围

按 [交接清单](LEVIA_020_HANDOFF.md) 区分离线测试和授权在线验证。SelectionRangeTest 覆盖跨页、不可选项和大图集。ReleaseTest 注入分页响应、限流和超时。DouyinRulesTest 验证来源、凭据及选择。Windows DouyinTest 通过仅测试使用的 fixtures/douyin_engine.py 替代网络传输，在真实子进程内运行解析和下载，检查文件字节、FFmpeg、错误隔离、DPAPI 和删除后重试。设备测试使用 -PdeviceSuite 隔离包名。禁止将线上私人链接和 Cookie 写入 fixture。

> 当前范围以 [Levia 轻量化规范](LEVIA_OPTIMIZATION_HANDOFF.md) 和[实施记录](LEAN_RESULTS.md)为准。下文旧版的本地转换、视频重编码、硬件管理、账号、额外附件导出和任意媒体命令规划均已取消。仅保留可选独立字幕和封面预览。

本规范要求完整功能测试和自动化测试，GitHub Actions 执行共享单元测试、双端构建、集成、UI、异常、安全及国际化测试。自动化不等于所有真机、驱动或网站都已覆盖；不设置完整真机矩阵为发布硬性条件，关键平台能力应至少在实际可用环境验证或明确说明未验证范围。以下测试是待执行用例，不是结果。

## 需求验收矩阵
| ID | 测试内容 | 通过条件 |
|---|---|---|
| T01 | 双端安装/启动、共享模块、平台兼容 | Windows x64 与 Android arm64 构建成功；minSdk31/Win10 22H2 目标一致；无需自有服务器或另一端设备 |
| T02 | 三站链接、短链、通用站、补充引擎 | 自制/授权样本成功解析下载；缺失能力显式错误；fallback 有限且可解释 |
| T03 | 快速/详细模式、分享、粘贴、拖拽、多链接 | 只在主动操作后读取文本；预设与配置正确生效；分享取消无误任务；无剪贴板监听 |
| T04 | X GIF、静音普通视频、未知类型、转换失败 | 类型正确或提示未知；GIF 签名/多帧/循环/时长验证通过；失败可重用源；不同转换参数有效 |
| T05 | 流选择/预设/容器/转码 | 符合实际流与配置；默认 stream copy 优先；不支持的组合显式提示；无伪造画质/体积 |
| T06 | 仅音频 | 四种输出可播放，优先独立流，批量混合流确认前无媒体流量，取消无下载 |
| T07 | 匿名下载 | 无登录及凭据入口，旧加密数据可读，诊断脱敏 |
| T08 | 系统网络、断网、超时、系统代理 | 无内置代理；组件系统网络行为符合已验证范围；不静默改变路由 |
| T09 | 并发/限速/重试/重启/暂停/取消/后台 | 阶段与产物一致；持久化恢复；任务失败不污染其他任务；不支持续传时提示；不伪造百分比 |
| T10 | B站分P/合集、YT列表/Shorts、X多媒体、多链接 | 选择范围正确；父子状态独立；列表大时确认；不全量抓用户主页、不下载X静态图 |
| T11 | 字幕 | 默认关闭，选择后独立保存，校验格式和文件名，缺失明确提示 |
| T12 | 日期/命名/路径/并发冲突/重试 | X 用固定任务创建时间（本地时区），同名不覆盖；超长正文不进入任何路径；重试不改基名；其他站模板与非法字符处理有效 |
| T13 | 更新、锁定、回滚、坏包、兼容性、任务 lease | 无可信校验则拒绝；坏包不替换；活动任务版本不变；Android 不支持独立更新的组件说明原因 |
| T14 | 双端 UI、图标、主题、动效、无障碍 | FD1/M3E 正确呈现，Android API31 动态取色；导航/键盘/焦点/字体缩放/深色可用；品牌独立 |
| T15 | CI、安装包、文档、许可证 | 全部首发必需功能测试通过，构建可复现配置、哈希、正确许可及发布物；无已知阻断问题 |
| T16 | 备份迁移与错误导入 | 选择性合并/覆盖，平台路径适配，凭据排除，无恶意导入副作用，历史不冒充真实文件 |
| T17 | 隐私及脱敏 | 无自动遥测；合成秘密不出现在日志/导出；用户可预览与清理 |
| T18 | 中英国际化 | 无关键硬编码文本，英文不溢出，日期命名跨语言不变 |
| T19 | 下载设置 | 限速、超时和分片生效，不能注入命令或越权写入 |
| T20 | Windows 增强动效/原生桥接 | 导航/按钮/列表/进度等真实状态驱动，快速交互可打断；减少动效生效；桥接启用时焦点、DPI、遮挡、释放、主题及回退通过 |

## 必测边界样本
- X 超长正文（多字节、emoji、换行）、同分钟多个同扩展名并发、跨午夜及 DST 重复时段、改变时区/locale、重试后文件名稳定。测试 clock 注入，避免依赖真实时间。
- GIF 样本多帧/不同 fps、静音 MP4 不误判、无类型证据手动选、取消、磁盘不足、失败后保留源；用 FFprobe/解码或对应格式解析验证真实输出。
- 路径穿越、Windows 保留名、超长路径、SAF 授权撤销、跨卷移动失败、外部文件丢失、进程中断发生在写入/提交/数据库更新之间。
- 请求限流、失效 URL、格式 ID 变化、网络中断、引擎异常输出、无可用编码器、签名/哈希错误、恶意 ZIP、日志伪造注入、参数冲突。
- UI 大量任务、快速切换页面、键盘/IME/高 DPI、屏幕阅读器语义、系统减少动效；原生控件仅在采用时测试真实宿主，禁用时功能可用。

## CI 分层
每次 PR：共享单元、lint/静态分析、Windows 与 Android 构建、确定性 fixture 集成、UI smoke、安全回归。完整测试：Windows runner 上真实引擎集成；Android emulator/可用设备运行 instrumentation，注意 x86 模拟器不能冒充 ARM64 原生二进制验证；可用 ARM64 环境或另行记录验证。外部网站 live smoke 使用明确授权样本，单独任务执行、限制频率，外部波动单独报告而非永久关闭测试。真实凭据不得用于公开 CI。结果记录 commit、系统/ABI、组件版本、命令、通过/失败/跳过原因及覆盖限制。

正式发布：所有必需功能已实现并通过适用测试；条件能力有明确平台限制；无已知阻断性崩溃、严重安全漏洞、意外覆盖或丢失；双端构建、许可证、文档与校验值齐备。不能承诺 100% 网站成功率，不要求完整真机矩阵，但不得把未运行的测试报告为通过。
