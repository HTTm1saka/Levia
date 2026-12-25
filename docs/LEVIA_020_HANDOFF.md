# Levia 0.2.0-beta 开发交接与验收规范

> **发布规则**　自 `v0.2.1` 起，后续只发正式版，不再发布 Beta。下文旧版本号仅供历史核对。详见[正式版发布规则](HANDOFF.md#正式版发布规则)。

> **后续 AI 分工**　构建、跑测试、打包等例行工作交给其他 AI 执行，主 AI 负责排查、开发和验收。详见[交接分工](HANDOFF.md#后续-ai-分工)。

项目根目录为 `H:\codex\downloader\Raven-development-spec\Raven-spec`。交接基线为 main 的 `4755007`，当时工作区干净。仓库 https://github.com/HTTm1saka/Levia 。原始需求在 `I:\IDM\text_\Levia-new-requirements-and-codex-brief.md`。本文可独立使用。

## 交接状态与执行边界

用户已选定问题 1、2 的 A 方案，随后确认 3–50 全部按推荐 A，在满足功能的前提下尽量轻量、降低开发难度。额外明确要求全选后再点一次即全不选。本轮仅输出文档，尚未实施以下新功能。新对话如明确要求按本文开发，即视为对本文设计的实施确认，无需重新做选项问答。仅在出现实证表明方案不可行或需要改变范围时提出具体问题。未授权自动发布、推送、改签或覆盖已安装应用。

先读 AGENTS.md、README、docs 下的 REQUIREMENTS、ARCHITECTURE、SECURITY、TESTING、LEVIA_OPTIMIZATION_HANDOFF、NATIVE_BUILD，检查 git status、最新代码和设备。本文覆盖旧版与本轮冲突的产品范围，例如仅为大陆抖音恢复独立 Cookie 支持。旧 Levia_Technical_Handoff.docx 主要记录 Android 键盘测试，已在 22469db 修复，不是本轮解析规范。没有额外的 Gemini 解析器实现或实测样本可供假定。

## 一、既有实现与缺口

| 区域 | 审查发现 | 改动方向 |
|---|---|---|
| Android 与 Windows | Kotlin Multiplatform，共享业务、Compose 双端 UI、Python yt-dlp 与 FFmpeg | 保持包名、鲸鱼图标、存储根目录、Android M3 Expressive 与动态取色、Windows Fluent Design 1 |
| 共享选择 | Workspace.selectPage 只累加前 50 个条目，selected 按位置保存 ID。submit 在空选择时有普通链接分支 | 双向切换，防止图集空选误提交 |
| 版本 | Android versionCode 13、0.1.0-beta.lean，Windows MSI 0.1.0。审查时 GitHub 两个 Release 都是预发布 | 增加正式版本查询，统一应用显示版本，安装器使用平台允许的格式 |
| 站点 | Website 只有 BILIBILI、YOUTUBE、X、OTHER、LOCAL。无抖音专用预设和图集模型 | 新增独立站点，沿用现有输入、任务和设置 |
| 引擎 | Windows yt-dlp 2026.12.12、Android nightly 2026.11.04.232659。两端 DouyinIE 匹配 /video/数字，可能要求新鲜 Cookie，未见完整图集支持 | 普通视频优先 yt-dlp，图集走补充解析。源码审查不代表真实在线验证 |
| 安全和队列 | 有 DataProtection、加密任务、诊断脱敏。没有可直接复用的抖音 Cookie 仓库。Python 引擎默认存在重试 | 新增最小凭据存储和抖音专属执行策略，保留其他站点行为 |
| 媒体 | 已支持 MP4、MKV、M4A、MP3、Opus、FLAC、GIF。精简 FFmpeg 有 AAC、libmp3lame、libopus、FLAC | 普通图片直接保存原始字节，不扩充 FFmpeg，不引入视频编码器 |

## 二、已确认的产品行为

### 1. 全选与取消全选（先独立完成）

- 现有分页合集只操作当前页，翻页时保留其他页的选择。抖音图集操作整个作品，包括屏幕外条目。不可用项保留位置且不可选。空列表或没有可选项时禁用。
- 共享层计算有效范围。未选或部分选中显示「全选」或「全选本页」，点击补齐。全部选中显示「取消全选」或「取消本页全选」，点击仅清除此范围。双端按钮及无障碍名称同步，中英文齐全。
- 以条目原始位置和稳定 ID 判断，避免仅比较数量。切换作品时清除旧选择，快速重复点击基于最新状态原子更新。提交中禁用修改。
- 示例：第一页选 1、3，第二页全选后再点取消，第一页仍为 1、3。图集 1、3 可用而 2 不可用，全选只选 1、3，再点清空。空选不可提交图集，包括快速下载、回车和提前确认路径。

### 2. 关于与更新检查（3–8、48–49）

设置底部打开独立「关于 Levia」页面，展示图标、名称、实际安装版本、可打开的仓库地址、GPL-3.0-only 和许可证入口。复用现有视觉组件。只在点击检查更新时访问 GitHub，不做启动请求、后台轮询、静默安装或自动下载。

- 仓库使用 HTTm1saka/Levia，统一配置。推荐用现有 HTTP 与 JSON 能力查询官方 Releases API。过滤草稿、预发布及标签或名称明确标为 Beta、Alpha、RC、Nightly、Preview 的版本。不能用字符串大小或发布时间判断。解析可选 v 前缀的规范语义版本，按数字比较，忽略构建元数据，同号正式版高于预发布版。列表分页未完整时不得误报最新。未知版本显示无法比较。
- 展示当前版本和最新正式版本。分开处理正在检查、发现更新、已是最新、暂无正式版、网络或超时错误、限流、其他 API 错误。限流时如有可靠重置时间则提示。失败仍能手动打开发布列表，不使用镜像。
- 更新日志用文本组件支持基本标题、列表、段落及展开全文，避免新增 Markdown 引擎、WebView 或执行远程 HTML。匹配当前平台的 ARM64 APK 或 Windows x64 MSI，排除调试、测试和错误架构包。仅对来源可信且匹配唯一的资产提供外部浏览器直链，始终保留正式 Release 页面入口，不猜测文件名。
- 目标应用版本 0.2.0-beta。建议 Android versionCode 在最新已用值基础上递增，Windows MSI 用 0.2.0，保留 UpgradeCode。两端显示同一预发布标识，尤其避免 Windows 把 Beta 当成正式版。将显示版本从构建配置引入，页面不写死。

### 3. 大陆抖音识别与解析（1–2、9–15、42、44）

- 从现有输入框、完整分享文案、已有 Android 分享接收路径自动识别普通视频、图集和混合图集。支持 v.douyin.com 短链、标准 /video/ 和 /note/ 链接。按域名边界匹配，每跳验证协议、目标地址和重定向次数，沿用内网限制，不把凭据带往非授权域名。TikTok 不新增适配。拒绝主页、作品列表、收藏、直播与回放等不支持类型，不能误走通用批量下载。
- 短链先规范化，再按内容类型确定初始解析器。普通视频首选已有 yt-dlp，图集直接用自研公开网页解析器。优先利用作品公开结构化数据，只有合法、可维护且无需绕过限制时才评估公开客户端接口。不调用第三方解析服务，不自动换解析器。失败时仅对确实可处理该类型的其他路径显示「切换解析方式」，由用户触发。不得伪造备用能力。
- 只提取下载需要的类型、原始位置、稳定标识、实际媒体源、画质及格式。标题仅按命名需要读取，不额外采集作者、简介、标签、评论、音乐、独立封面等。不得绕过验证码、签名验证、付费或访问控制。拿不到合法数据时如实提示。
- 无水印优先于画质，在同一优先级内选最高实际画质，用户可切换版本或画质。仅凭明确可靠的源标识判断，水印状态为无水印、有水印、未知。不能确定时显示「水印状态未知」。缺少明确无水印源时提示并提供实际可用版本。保留内嵌水印，不做抽帧检测、裁切、遮盖或重编码。只展示可信的分辨率、帧率、编码和大小，未知值不虚构。
- 默认自动优先 MP4，不兼容时用 MKV。显式指定不兼容格式时提示重选，保留视频原始编码。仅音频默认 M4A，也支持 MP3、Opus、FLAC。复用独立音轨优先、混合流先确认、兼容音轨直接复制、必要音频编码及质量设置，不宣称 FLAC 能改善有损源。
- 解析结果仅限当前界面和当次传输所需的内存生命周期，不写缓存。新任务开始前按原作品重新解析一次，媒体直链和敏感请求头不持久化。已有选择消失或媒体身份不匹配时请用户重选，不悄悄降级或下载其他条目。失败后禁止自动重试，用户手动重试也要重新定位原条目。

### 4. 图集体验与存储（16–30、39–41、45、47）

- 复用详情页，使用双端现有惰性网格和图片解码能力。只加载可见缩略图，离开释放内存。图集默认全不选，按原顺序统一展示图片和视频、序号、类型及选择状态。点击缩略图看大图，勾选框独立切换。视频用可取得的预览图，无预览时仍展示类型和序号，不添加播放器。
- 视频默认使用站点预设，允许逐项调整。动态照片仅展示实际提供的图片或视频，不合成。解析不到的条目标为不可用并保留位置。图片仅按真实文件特征确定扩展名，完整保留原始字节，不转码或重压缩。拒绝伪装图片的登录页和错误页面，不猜测未知格式。
- 选中项目按原始顺序提交，图片与视频各自独立任务，共用全局并发。无父子任务、独立队列或新任务页面。每项显示序号、进度、状态、取消和手动重试。已知大小显示真实百分比，未知大小显示实际字节。单项失败不阻止其他项，取消只清理当前任务临时文件。
- 现有下载根目录下建立 Douyin 子目录。单视频及音频默认用创建任务时的本地时间 yyyyMMddHHmm，固定公历和数字，不随重试、时区变化或跨午夜改变。允许用户切换标题或模板。若模板需要未授权采集的字段则限制可用字段并提示。过滤非法字符、保留设备名、路径穿越和超长名称，空标题回退日期。
- 每次图集提交只分配一次日期目录。图片与视频共用原始位置，至少两位，按原作品总条数扩展位宽。示例选中第 1、2、4 项时输出 Douyin/202612201145/01.jpg、02.mp4、04.webp。图集始终日期命名，不受普通视频标题或模板影响。
- 允许重复下载，文件与目录同名加 _01、_02 等。并发提交必须原子分配，不能先检查再无保护覆盖。Windows 采用排他创建和不覆盖提交。Android 按当前 MediaStore 或用户授权目录能力实现，跨图片和视频共享目录预留，验证系统实际返回的名字。可使用轻量持久化预留记录处理重启与并发，无需引入父任务。平台无法保证外部写入冲突时安全失败并记录限制。手动重试沿用原日期、目录、序号，不覆盖已完成文件。

### 5. Cookie、错误与设置（31–38、43、46、50）

- 设置 → 站点预设 → 抖音。仅一套预设，含默认画质、无水印优先、日期/标题/模板、音频格式、图集保存规则说明及 Cookie 管理。高级设置按需展开，不增加首页入口、专属分享入口、账号系统或独立并发配置。
- 默认匿名。匿名失败后由用户明确选择使用已导入 Cookie。支持粘贴原始 Cookie 请求头值及系统文件选择器导入 Netscape cookies.txt，支持更新和删除。仅一套抖音凭据，仅显示是否已导入和更新时间，不回显明文，不读取浏览器凭据。限制输入长度、域、过期时间及非法控制字符。
- 复用 DataProtection 和现有平台密钥保护，单独加密持久化。文档中的“不缓存 Cookie”指不额外留存明文、任务副本或解析器 Cookie 缓存。任务仅持有使用授权标记，不保存凭据本身。优先进程内或受控标准输入传递，禁止放进命令行、环境变量、日志、崩溃报告、诊断导出、备份或媒体 URL。使用后关闭会话并清理临时数据。删除后新任务不得复用旧凭据。
- Cookie 无效时提示重新导入并保留原配置，权限不足单独说明。仅有证据时区分链接错误、无法访问、内容已删除、Cookie 无效、权限不足、网络失败、不支持类型或解析器无法识别。未知原因显示通用错误。技术日志使用白名单字段并脱敏，禁止记录私人链接、响应正文和敏感头。
- 排查队列、yt-dlp 的 retries、fragment_retries、extractor_retries、HTTP 客户端及 aria2 的 max-tries 等隐式重试路径。只改变抖音行为，必要时对抖音禁用会自行重试的加速路径。合法重定向与用户触发的新请求不等于失败重试。

## 三、建议改动位置与实施顺序

下列为现有文件名，新增类型按现有模块边界安排。优先使用现有协程、序列化、网络和存储能力，不增加后台常驻服务、大型依赖或通用编辑功能。

1. 先在 shared 的 Workspace.kt、Strings.kt 和两端 MainActivity.kt、Details.kt 完成全选双向切换，补测试。分离当前页和整个图集的作用域，别让 take(50) 截断图集。
2. 独立实现关于页。共享纯函数负责版本解析、正式版筛选、资产匹配和错误映射。平台负责读版本、HTTP、打开外部链接。双端设置入口及构建配置同步。
3. 在 Media.kt、Links.kt、Presets.kt、Selection.kt、Tasks.kt 扩展站点、源状态、媒体类型、原始索引和最少的持久化定位信息。新增字段提供兼容默认值，检查旧枚举、穷尽分支、旧 SQLite 与检查点反序列化。优先不迁移表结构。
4. 先验证匿名解析能力，核实公开页面真实结构，再落地 shared/src/main/engine/raven_engine.py、YtDlp.kt 和统一媒体模型。脱敏离线样本只用于测试。尽早暴露站点访问限制，不为假定的接口设计复杂抽象。
5. 接入 ProtectedData.kt、AndroidProtection.kt 和 Windows 现有保护实现，完成凭据隔离与脱敏。接入 Workspace.kt、Queue.kt、PreparedDownload.kt、Pipeline.kt、AndroidStorage.kt 和 Windows Storage.kt，保证任务独立及原子命名。复用 Ffmpeg.kt，图片绕过视频处理。
6. 双端 SiteForm、详情、任务和错误提示接入。保留 Android 键盘 Insets 修复、最近下载面板和已修复的 DeviceTest。保留 Windows 原有动效和托盘。更新中英文 Strings。
7. 回归、构建和交接。同步 README、PRD、REQUIREMENTS、TESTING、SECURITY、DOWNLOAD_ENGINE、MEDIA_PROCESSING、UI_ANDROID、UI_WINDOWS 和交接记录。列出新增依赖及许可证、双端体积变化、真实验证结果与限制。

## 四、验收清单

- [ ] 两端验证空选、部分选择、全选再取消、单项取消后重选、翻页保留、不可用项、超过 50 项、切换作品及空选误提交。
- [ ] 关于页读取真实版本。覆盖 v0.2.0-beta → v0.2.0、0.9.9 → 0.10.0、旧版、同版、乱序发布、无正式版、错误标签、资产缺失/歧义、离线、403/429、超时和无效 JSON。无自动请求、下载或安装。
- [ ] 大陆抖音授权样本验证短链、文案、标准视频、纯图片及混合图集。核对可选源与真实画质、水印未知、失效链接、单条缺失、重定向风险、不支持类型。未取得授权真样本时明确标为未验证。
- [ ] FFprobe 核对 MP4/MKV 和四种音频的真实容器、编码、轨道及播放。图片对比原始字节哈希。测试原序号、并发同分钟冲突、重启重试、取消、网络中断、存储不足、失败隔离、全局并发及请求次数。
- [ ] Cookie 双端导入、更新、删除、过期、匿名优先、授权使用、跨域隔离、静态加密、临时文件清理。使用虚构哨兵值扫描日志、诊断、任务记录和备份，确认无泄露。
- [ ] 回归 B 站分享及合集、YouTube、X 真 GIF 和 yyyyMMddHHmm 命名、独立字幕、旧配置/任务、Android 键盘贴合与双轮展开收起、Windows 启动及历史文件。不得降低断言或跳过失败项。

### 本机验证命令（PowerShell，项目根目录）

先读 docs/NATIVE_BUILD.md。已有本地依赖时先核对，不覆盖用户自行重编的输入。生产 AAR 与模拟器 AAR 不同。先保存 ARM64 产物再构建模拟器，或使用隔离构建目录。不要改动 build/levia/artifacts 内已发布的 0.1.0 文件。

~~~powershell
./.raven-dev/python/python.exe -B fixtures/test_engine.py -v
./gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test
./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact
./gradlew.bat :windowsApp:createDistributable :windowsApp:packageMsi
./scripts/Test-Windows.ps1
./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite
~~~

旧版基线为 Android ARM64 APK 21,581,196 字节、Windows x64 MSI 120,102,052 字节。旧版 API 31 模拟器 14/14 仅作参考。记录新版本同条件大小和增量、测试数与失败原因。缺少真机、网络或授权样本时继续完成离线部分，交付时明确未覆盖内容，不将模拟结果宣称为在线成功。

## 2026-12-20 实施交接（优先于文首初始状态）

已在 4755007 的本地工作区编写 0.2.0-beta 源码、测试和专项文档。所有新增文件仍在工作区，接手时请包含 git status 中的未跟踪源码及 fixtures。没有提交、推送、发布或覆盖旧应用。按用户新指示已停止最终打包，两条 Gradle 构建均已取消，不要把停止时的 packageMsi FAILED 视为已查明的源码错误。

- Android versionCode 14，Windows 配置已核对安装器 0.2.0 和界面 0.2.0-beta。没有新增依赖、许可证或原生二进制，18 项原生输入哈希符合清单。日志在 build/levia020。
- Python 25 项、共享 JVM 28 项、Android Host 14 项、Windows 11 项通过。含自制混合图集、图片逐字节比对、错误隔离、凭据哨兵与域隔离、FFprobe 及历史恢复。首轮 API 31 x86_64 模拟器 15/15 通过，含键盘和目录预留。之后新增的 albumSelectionAndAboutScreen 尚未编译运行，最终设备套件应有 16 项。最新 lint 0 错误、22 警告。
- 首轮 ARM64 compact APK 21,616,196 字节，较基线增加 35,000 字节，位于 build/levia020，之后仍有改动，不能当作最终包。Windows createDistributable 已产出目录，最终 MSI、体积差值、安装器 UpgradeCode 比对及 Test-Windows.ps1 尚待完成。按上方命令从 ARM64 compact 构建与 lint 接手，先保存最终 APK，再跑独立模拟器套件。Windows 使用本机 WiX 3.14 和 build/license-audit/temurin 下的 JDK 17。勿改动 build/levia/artifacts。
- 无授权真实作品，抖音仅做匿名首页连通性检查与离线样本测试。未验证真实短链、网页字段、媒体 CDN、真实 Cookie、在线 B 站/YouTube/X 和 GitHub 实际更新交互。未覆盖 ARM64 真机、完整手动 UI、断网与低存储全矩阵、真实升级安装。抖音只处理可验证的 HTTPS 直连和已知公开 JSON，缺少数据时会失败。Android 外部目录冲突限制见 STORAGE.md。
- 补充核对 Gradle daemon 日志，packageMsi 的具体错误是无法清理 windowsApp/build/compose/binaries/main/msi 下的 Levia-0.1.0.msi。接手时先排查占用或隔离输出目录，本轮未手动删除该文件。

## 2026-12-20 验收交接（最终，优先于上方实施交接）

本轮在保留全部已修改与未跟踪源码的前提下完成剩余测试、构建与验收。未提交、推送、发布、改签或覆盖已安装应用；`build/levia/artifacts` 内已发布 0.1.0 产物哈希复核未变（APK `99B60939E317D879A1FEE47469AC63BD9FD6DBE88D7B8A95211B1D1D1B7A60CE`，MSI `F99BC17ACA873EA02B18FBAAC33903EE11A0AC4F8657751BC7DC7C9F8DDC6A08`）。

### 测试结果（全部实际运行，无跳过、无降低断言）

| 套件 | 命令 | 结果 |
|---|---|---|
| Python 引擎 | `.raven-dev/python/python.exe -B fixtures/test_engine.py -v` | 25/25 通过 |
| 共享 JVM | `:shared:jvmTest` | 28/28（Core 7、Release 3、Settings 2、SelectionRange 2、Platform 5、DouyinRules 4、Diagnostics 5） |
| Android Host | `:shared:testAndroidHostTest` | 14/14 |
| Windows | `:windowsApp:test` | 11/11（Storage 8、Douyin 1、Engine 2） |
| 模拟器设备 | `:androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite` | 16/16，0 失败 0 跳过（API 31 x86_64，含新增 albumSelectionAndAboutScreen） |
| Android lint | `:androidApp:lintDebug -Pcompact` | 0 错误、22 警告 |
| Windows 启动 | `scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia020/main/app`（pwsh 7.7.1） | 组件可用，窗口正常启动并退出 |

设备套件日志 `build/levia020/device-final8.log`，结果 XML `androidApp/build/outputs/androidTest-results/connected/debug/`。

### 本轮修复

- **新增专辑测试稳健性**（`androidApp/.../DeviceTest.kt` 的 `albumSelectionAndAboutScreen`）：API 31 无障碍树会缓存虚拟节点，且高频轮询会挤占重组所需帧。改为局部 `awaitNode`（刷新根节点、300ms 轮询）＋ `awaitLabel`（先等共享状态翻转，再留 700ms 安静期让重组更新语义，最后校验 UI 文本）。全部原始断言保留：64 项可选、第 2 项不可选、清空后空选不提交、关于页显示真实版本与检查更新入口。共享 `waitForHomeNode` 仅新增可选等待预算参数，默认 16s 不变，未改动其余 15 项测试逻辑。
- **冷启动等待预算**：`launchAndRecreate` 首个主页等待放宽到 60s。实测空闲冷启动约 8s，但每轮 connectedTest 全新安装（结束即卸载），首个测试需现场解压 Python 引擎，叠加构建负载会超过原 16s。这是时序预算调整，功能断言不变。
- **MSI 旧包占用**：`windowsApp/build/compose/binaries/main/msi/Levia-0.1.0.msi` 与已发布 0.1.0 MSI 逐字节相同。停止 Gradle daemon 后仍被锁定；Restart Manager 与全系统句柄对象指针比对均找不到持有句柄的进程，判定为残留内存映射（句柄已关闭、映射未释放），无法定位关闭。按交接预案改用隔离输出目录：`windowsApp/build.gradle.kts` 的 `nativeDistributions` 新增可选 `-PleviaOutputBase` 重定向 `outputBaseDir`，本轮用 `-PleviaOutputBase=levia020`。旧 MSI 未删除，移至 `build/levia020/backup/Levia-0.1.0-leftover.msi` 保留。
- **Test-Windows.ps1**：新增可选 `-AppRoot` 参数以指向隔离输出目录；默认路径不变。脚本需 PowerShell 7.4+（`Start-Process -Environment`），本机用 pwsh 7.7.1 运行通过。

### 构建产物（绝对路径、大小、SHA-256）

根目录 `H:\codex\downloader\Raven-development-spec\Raven-spec`。

- Android ARM64 精简 APK：`H:\codex\downloader\Raven-development-spec\Raven-spec\build\levia020\Levia-0.2.0-beta-arm64-debug.apk`
  - 21,615,068 字节，较 0.1.0 基线 21,581,196 增加 **33,872** 字节。
  - SHA-256 `B14E4387EFB07700EE258C168079B4EF1BF00A64C69B60EBBB5C9063FCDD1C7D`。
  - aapt 核对：versionCode 14、versionName 0.2.0-beta、native-code 仅 arm64-v8a、minSdk 31、label Levia；apksigner 验证通过（沿用原 Android 调试密钥，证书 SHA-256 `11631a4ec874076b45ce08dbd425c5b838fc6a4a2eb64000378d03d2d3cdbe56`，未改动密钥）。
  - 首轮中间包保留为 `Levia-0.2.0-beta-arm64-debug.intermediate.apk`（21,616,196 字节），非最终包。
- Windows x64 MSI：`H:\codex\downloader\Raven-development-spec\Raven-spec\build\levia020\Levia-0.2.0-windows-x64.msi`
  - 121,730,048 字节，较 0.1.0 基线 120,102,052 增加 **1,627,996** 字节。
  - SHA-256 `22EFCAE495BFED3967E1E76A35722BFB56D8E90D0DB1F3FD50D014D1BB2FFE6A`。
  - ProductVersion 0.2.0、ProductName Levia、UpgradeCode `{1EC6ECA3-8140-3336-95D5-459DF2AC0A10}`（与 0.1.0 一致，升级路径保留）、ProductCode 已更新。构建输出原件在 `windowsApp\build\levia020\main\msi\Levia-0.2.0.msi`。
- Windows x64 可分发目录：`H:\codex\downloader\Raven-development-spec\Raven-spec\windowsApp\build\levia020\main\app\Levia`（含 Levia.exe、精简 runtime、app/resources/components 与 licenses，解压后约 227,056,784 字节）。`Levia.cfg` 含 `-Djpackage.app-version=0.2.0` 与 `-Dlevia.version=0.2.0-beta`，界面显示版本由构建配置注入，未写死。

### 依赖、许可证与原生核对

- 无新增依赖、许可证或原生二进制。`scripts/native-inputs.sha256` 全部 **18/18** 哈希一致。
- 两端 FFmpeg/FFprobe 9.1、Python 3.13.11、Node v24.19.0 在可分发目录内实测可用。
- 许可证声明包 `Levia-Third-Party-Notices.zip` 已置于可分发目录 `app/resources/licenses`。NATIVE_BUILD.md 所述公开分发前仍需补齐精确版本许可证、对应源码与重链接材料的限制依旧适用。

### 已知限制与未验证项（沿用实施交接，本轮未新增在线验证）

- 无授权真实抖音作品：仅匿名首页连通性与离线自制样本测试。真实短链/文案、网页字段、媒体 CDN、真实 Cookie、水印真实判定均**未在线验证**。
- 未验证在线 B 站/YouTube/X 真实下载、GitHub 实际更新交互（关于页逻辑由 ReleaseTest 离线覆盖）。
- 未覆盖 ARM64 真机、完整手动 UI、断网与低存储全矩阵、真实升级安装（UpgradeCode 一致仅静态核对）。
- 设备套件在软件渲染模拟器＋构建负载下运行，冷启动时序已用等待预算适配；x86_64 模拟器结果不能冒充 ARM64 原生二进制验证。
- Android 外部目录全局互斥限制见 STORAGE.md（系统无法保证其他应用不可见文件的全局互斥，文件名不符时停止并清理）。
- 旧 MSI 的残留内存映射未消除，仅通过隔离输出目录绕过；默认 `windowsApp/build/compose/binaries/main/msi` 仍含该锁定文件，后续若需复用默认目录需重启释放映射。

### 发布记录（2026-12-20，用户明确授权）

用户授权提交、推送、打标签并公开发布，且指定为**正式版**（非预发布）。已执行：

- 提交 `1c47904`（51 文件，+1942/−108）推送至 `origin/main`（`4755007..1c47904`）。
- 标签 `v0.2.0-beta` 指向 `1c479043f3b2439543dd6340bf689e3c1d016a6a`，与源码一致。
- 正式版 Release（`prerelease=false`、`draft=false`）：https://github.com/HTTm1saka/Levia/releases/tag/v0.2.0-beta
- 资产：`Levia-0.2.0-beta-arm64-debug.apk`（21,615,068 字节）、`Levia-0.2.0-windows-x64.msi`（121,730,048 字节），大小与本地一致，SHA-256 见上表。
- 发布说明含功能、已知限制（在线未验证、许可证材料补齐中）与校验值。`build/levia/artifacts` 内 0.1.0 基线产物未改动。
- 注意：标签名含 `beta`，关于页更新检查按设计仍会过滤该标签（视为预发布），不会向用户提示"发现更新"；这是版本字符串与 GitHub 正式版标记并存的结果。
