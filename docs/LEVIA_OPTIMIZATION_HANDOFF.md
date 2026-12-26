# Levia 双端轻量化与 Android UI 修复 — 完整交接需求

> **发布规则**　自 `v0.2.1` 起，后续只发正式版，不再发布 Beta。下文旧版本号仅供历史核对。详见[正式版发布规则](HANDOFF.md#正式版发布规则)。

日期：2026-12-19。本文汇总用户原始需求、项目审查和全部 brainstorming 确认结果，是新 AI 接手本轮优化的统一需求基线。所有已确认事项无需重新询问。用户授权开始开发后按本文执行，若出现会改变已确认需求的重大技术限制，再逐项询问用户。

## 1. 项目目标及基本约束

Levia 回归轻量级本地媒体下载器，同时修复 Android 键盘弹出时最近下载面板与键盘之间的异常空白。Android 和 Windows 同步实施功能轻量化及各自 FFmpeg 裁剪。

- 保留 Kotlin Multiplatform 共享业务、Android Jetpack Compose Material 3 Expressive、Windows Compose Desktop Fluent Design 1、yt-dlp 与现有自研补充引擎。
- 保留 Levia 品牌、鲸鱼图标、动态取色、深浅色模式、现有包名/签名升级身份、存储目录及用户数据。Android applicationId 为 org.ravenmedia.android。
- 保留现有分享接收、下载、任务管理、历史记录、封面预览、设置、站点预设、诊断、用户文件及其他与本轮删除范围无关的功能。保留数据保护加密和现有网络安全边界。
- 完全本地运行，无遥测、广告、应用内代理或剪贴板监听。使用系统网络，禁止绕过访问权限或 DRM。
- 不做无关的大规模重构，不随意更换技术栈或引入依赖，不使用占位实现、模拟功能或编造测试结果。
- 保护现有未提交 Git 修改及未跟踪文档；严禁破坏性 Git 操作。公开推送、正式发布与签名密钥操作须获得相应授权。
- 本文已确认的新需求优先于旧 AGENTS.md、README、PRD、REQUIREMENTS 和专项规范中冲突的产品要求。实施时同步更新规范、README、验收矩阵及交接文档。不得把尚未实现的旧规划描述为已实现功能。

## 2. 已确认决策汇总

| 项目 | 用户最终确认 |
|---|---|
| FFmpeg | 先建立可复现的 Next 运行时基线，再重新编译专用精简 FFmpeg，双端分别验证 |
| 账号 | 删除账号管理，包括内置登录、Cookie 导入、多账号切换和相关未来规划；默认匿名下载；保留本地数据加密 |
| 视频容器不兼容 | 优先选择同画质的兼容源流；不可用时让用户选择 MKV 或其他画质；删除视频重新编码 |
| GIF 参数 | 保留分辨率、帧率、保留源 MP4；自动调色板、默认 256 色、自动抖动、无限循环；移除片段截取、颜色数、抖动和循环次数的高级调节入口 |
| 音频质量 | 应用有默认参数，用户可以在设置中详细调整各音频格式的质量和码率；默认保留源采样率及声道 |
| 字幕 | 支持独立字幕文件下载；取消软字幕嵌入及字幕烧录 |
| 自定义命令 | 删除 FFmpeg/FFprobe 自定义参数入口；保留与下载有关的限速、超时、并发分片等设置 |
| Windows | 同步删除废弃功能，同步裁剪 Windows FFmpeg |
| Android 键盘 | 键盘弹出时最近下载面板自动收起并贴合键盘；主动展开时先收起键盘，再展开面板 |
| 默认输出 | 自动优先 MP4，必要时选择 MKV；X 动图默认 GIF；仅音频默认 M4A；允许按网站设置默认输出格式 |
| 无独立音频流 | 提示并征得用户确认，才下载含视频的完整媒体再提取音频；批量任务也不能静默消耗额外流量 |
| 旧任务 | 保留全部历史、文件及未完成任务数据；废弃功能任务显示明确提示；旧网络任务允许重新选择受支持格式 |
| 附加媒体 | 保留独立字幕、已有首页与历史封面预览；取消 B 站弹幕、独立封面、简介、章节和媒体元数据导出的额外功能规划 |

## 3. Android UI Bug 修复

用户截图显示在首页选中链接输入框后，最近下载面板底部至键盘上沿之间出现大块异常空白。

源码审查：
- androidApp/src/main/kotlin/org/leviamedia/android/MainActivity.kt 的 MainActivity 使用 enableEdgeToEdge()，App 页面使用 Scaffold(bottomBar = { NavigationBar ... })；其 AnimatedContent 仅使用 Modifier.padding(inset)，未消费 Scaffold 已应用的 Insets。
- androidApp/src/main/kotlin/org/leviamedia/android/DownloadHome.kt 的 DownloadHome 使用 BoxWithConstraints(Modifier.fillMaxSize().imePadding())；其底部 RecentSheet 相对可用内容区域对齐。
- AndroidManifest.xml 中 Activity 没有显式声明 adjustResize。
- 高度可疑根因是 Scaffold 仍预留底部导航栏空间，父子 Insets 应用/消费不一致，又叠加 IME Insets。必须用设备布局和实际 Insets 测量确认，不能仅靠猜测结案。

实现要求：
1. 统一 Scaffold、系统导航栏和 IME 的 Insets 处理；合理应用并消费 PaddingValues，使用 Compose/系统 IME 动画提供的 Insets 驱动布局。检查 adjustResize、Edge-to-Edge、父容器约束、系统导航模式及 ModalBottomSheet 自己的 Insets。
2. 键盘弹出时，最近下载面板自动收起为标题栏，底部紧贴键盘上沿，平滑跟随系统键盘弹出与收起动画；底部应用导航栏不得留下额外空白。键盘消失后恢复正常：首页及底部导航可用。
3. 输入框和主要下载按钮保持可见及可操作；小屏、横屏、高字体缩放等约束下允许合理滚动，确保可达。
4. 键盘打开时主动点击箭头或拖动展开面板，先收起键盘，然后展开。保留原有箭头、拖拽、列表嵌套滚动、系统返回、无障碍展开收起、约 70% 的正常展开上限。松手时按[首页手势规则](UI_ANDROID.md)自动展开或收起。
5. 保留 M3 Expressive、动态取色、深色模式、品牌及交互风格。禁止通过固定键盘高度、固定负偏移或特殊设备硬编码掩盖问题。
6. 验证不同输入法、屏幕尺寸、手势导航及三键导航；验证重复弹收、面板原已展开、焦点切换、键盘收起后的首页与导航，以及不同主题。

参考：Android 官方 Compose Insets：https://developer.android.com/develop/ui/compose/system/insets-ui  与 Material 3 Insets：https://developer.android.com/develop/ui/compose/system/material-insets 。

## 4. 下载能力与轻量化范围

### 保留的输出格式

- 视频：MP4、MKV。
- 仅音频：M4A（AAC）、MP3、Opus、FLAC。
- 动图：GIF。

保留自动及手动选择视频画质、原有可用流选择、按站点默认配置、多链接及分 P/合集等已实现功能。普通视频自动选择优先 MP4，必要时选择 MKV；用户显式选择 MP4/MKV 时不得偷偷更换格式或降低画质。优先选择同画质兼容视频流，不兼容时提供 MKV 或其他画质供用户选择。默认和手动选择的规则应贯穿预览、快速下载、详细配置、分享、多链接、批量、重试和检查点恢复。

优先直接下载、无损重新封装或音视频 stream copy 合并，不允许普通视频重新编码。允许必要的音频编码（包括目标容器要求的兼容音轨）、GIF 所需解码及编码。判定格式兼容性应基于真实编码和容器，而不是文件扩展名；MP4 中不同编码的支持情况应按实际 FFmpeg/播放器兼容性验证。不得以修改文件名扩展名伪造格式。自动模式若选择 MKV，界面、历史、扩展名与实际容器一致。

### 仅音频

- 选择仅音频或任一音频输出格式时，优先选择真实独立音频流，实际下载请求不得包含无用视频流；需覆盖手动流选择和站点默认预设。
- 如果源已经符合目标格式，直接保存或无损重新封装。需要转换时，按用户设置编码为真实 M4A/MP3/Opus/FLAC。
- 网站仅有音视频混合流时，在完整媒体下载前明确提示并取得用户确认，确认后才下载及提取；不能后台静默消耗额外流量。批量下载时单独标记此类任务，其他正常任务继续。
- 默认预设在设置中可按格式详细调整质量和码率；默认保留源声道及采样率。可采用已讨论的高质量参数作为初始工程默认值，例如 M4A 192 kbps、MP3 320 kbps、Opus 160 kbps，并按原生编码器实际支持范围验证。FLAC 为无损编码，若提供压缩等级须解释只影响体积/速度，不等于音质等级。
- 不得宣传将有损音源转换为 FLAC 会提升音质。不要把码率设定成源质量的保证或强行重新编码已经符合目标格式的源。

### 删除范围

双端移除独立本地视频/音频转换入口和页面、本地文件选取/拖放转换入口、视频重新编码、硬件编码器检测/管理、编码器选择和 CPU 回退逻辑；移除 WebM、APNG、动态 WebP 等废弃输出能力及仅服务这些功能的 UI、代码、资源、依赖。仍可能需要对应解码/解封装能力作为下载源的输入。

移除 GIF 高级调节入口中的时间截取、颜色数、抖动算法、循环次数，保留宽度/分辨率、帧率、保留源 MP4 选项。默认自动调色板、256 色、自动抖动、无限循环。

删除账号管理、登录、Cookie 导入、多账号相关规划及仅供其使用的实现；现有项目中账号功能本身尚未完整实现。删除 FFmpeg/FFprobe 自定义参数入口，保留原有下载限速、超时、分片等下载设置；避免任意 Shell。

独立字幕保留并实现必要下载能力，支持站点实际可用的字幕轨和可用文件格式，默认关闭、独立保存。取消软字幕嵌入、烧录字幕、弹幕导出、独立封面、简介、章节及元数据导出功能的规划。保留已实现的封面预览及历史封面，不主动损坏源自带的必要元数据。

## 5. FFmpeg / FFprobe 真实精简

不得直接删除 FFmpeg，也不得仅删 UI 宣称安装包轻量化。先验证可复现的 Android Next 原生运行时，建立基线，再按新需求裁剪双端 FFmpeg，并记录实际能力、安装包尺寸、运行开销、维护成本和许可证影响。

必须保留：
- 音视频合并；多种输入容器解封装、输出 MP4/MKV 的无损重新封装、必要 bitstream filter/解析器。
- 支持实际下载输入的必要视频和音频解码，例如 H.264、HEVC、VP9、AV1、AAC、Opus 等，经测试确定最终范围。移除某格式作为输出不意味着可删除其输入解码能力。
- M4A/AAC、MP3、Opus、FLAC 所需编码、复用、音频提取、重采样或其他必要处理。
- GIF 真编码、palettegen、paletteuse、scale、fps、split、相关颜色转换和必要像素格式、循环设置及验证。
- FFprobe 容器、编码、音视频流、分辨率、时长、帧数等必要检测能力。
- 现有下载依赖的其他必要媒体处理能力，独立字幕、yt-dlp、Python、QuickJS/EJS、aria2、网络/证书等必要组件不得误删。

优先裁剪视频输出编码器（x264、x265、硬件编码器、专业视频重编码等），APNG/WebP 动图输出、字幕烧录及字体依赖、不使用的设备接口和滤镜；验证其依赖图和实际使用后决定精确配置。保留必要输入容器/解码器及网络安全、ABI/16 KiB 对齐与最低系统版本支持。根据具体编译选项复核 LGPL/GPL 分发条件、外部依赖对应源代码、构建脚本、补丁、哈希、许可通知；不得采用来源不明或失败 CI 产物。记录所有启用与禁用组件及原因，构建配置需可重现、可维护。出现显著兼容性或许可证问题时再请用户决策，不能为达体积目标而破坏核心下载。

测量：用相同 ABI、构建模式及压缩选项比较修改前后 APK/MSI 字节数、FFmpeg/FFprobe 二进制与配套 DLL/SO 的打包和解包体积；同一受权样本/自制媒体比较耗时、CPU、峰值内存、临时空间及文件大小，并记录硬件、版本、测试方法。不得只报告入口二进制大小而忽略运行库，也不得把历史原型的体积缩减算成本轮成果。

## 6. Twitter/X 专属行为

- 使用与具体媒体实体绑定的可靠 animated_gif 类型证据自动识别，不能用静音、短时长或 MP4 后缀判断。
- 自动把 X 的 MP4 动图转换为真正 GIF，使用优化调色板；检测 GIF87a/GIF89a 签名、容器、帧数、尺寸、时长和循环。
- 转换失败保留并验证源下载检查点，可从处理阶段重试；成功后按保留源设置清理。
- 所有 X 视频及 GIF 的文件基名强制采用创建下载任务时设备本地时间 yyyyMMddHHmm，例如 202608081445.gif、202608081445_01.gif；使用公历、ASCII 数字、24 小时制。
- 禁止使用推文正文、作者、普通命名模板参与命名。名称在任务创建时冻结，不受后续时区、语言、跨午夜、重试影响；同名自动追加 _01、_02 等，原子或等效无覆盖提交，避免并发冲突。
- 保留多媒体选择、可靠类型识别、重试、发布检查点和已有数据。

## 7. 数据及旧版本兼容

Android SQLite 任务记录采用加密/序列化 JSON，Windows 采用 SQLite 与对应保护机制。共享 TaskState、TaskSpec、DownloadOptions 和 SourceCheckpoint 包含旧 OutputFormat、AvcEncoder、GifOptions、EngineSettings 等枚举及字段，直接删除序列值可能导致旧数据库加载失败。

- 保留旧序列化值的读取兼容或实现可靠、幂等、可验证的迁移。保存原记录 ID、历史状态、文件 URI/实际路径、SHA-256、任务创建时间及命名规则；禁止清空数据库、重置设置或批量改写下载路径。
- 已完成的废弃格式及本地转换历史可正常查看并打开已有文件。
- 未完成的废弃本地转换任务保留并明确显示该功能已移除，用户可自行取消；禁止悄悄执行旧编码或删除既有文件。
- 未完成的旧网络下载任务允许重新选择合法输出格式，保护既有数据及已发布产物；复用的源检查点必须通过完整性与格式验证，必要时明确重新下载。旧时间命名保持稳定。
- 保留现有配置、站点预设、外观、日志、存储目录和升级身份；迁移移除的设置，不影响剩余设置。覆盖旧配置、旧数据库、恢复中的历史和失败任务，确保安全重启。
- 不擅自覆盖用户手机现有正式包或卸载应用；使用独立测试包及安全备份方式验证升级兼容。

## 8. 接手位置、实际实现与审查证据

仓库：H:/codex/downloader/Raven-development-spec/Raven-spec
审查时 main 与 origin/main 指向 c0bf7ad，工作树没有已跟踪文件修改，AGENTS.md 与 docs/ 是已有未跟踪文件；本交接文件也在 docs/。仓库所在磁盘无所有权元数据，Git 可用单次参数：
git -c safe.directory=H:/codex/downloader/Raven-development-spec/Raven-spec status -sb
不要全局放宽 Git ownership 检查。

先阅读 AGENTS.md、README.md、docs/HANDOFF.md、BUILD_STATUS.md、PRD.md、REQUIREMENTS.md、ARCHITECTURE.md、DEVELOPMENT_PLAN.md、MEDIA_PROCESSING.md、DOWNLOAD_ENGINE.md、UI_ANDROID.md、UI_WINDOWS.md、STORAGE.md、TESTING.md、SECURITY.md、RELEASE.md 和 THIRD_PARTY_NOTICES.md，结合本文修正旧规范。历史 Gemini README 在提交 509a631，未找到单独标记 Gemini 的交接文件，现有 HANDOFF.md 足够定位历史工作。若还有未合并代码、最新手机 APK 对应提交或额外测试记录需 Gemini 补充，先检查真实证据。

实际技术栈：KMP，Kotlin 2.4.21、Compose 1.12.2、Android Material3 1.5.0、AGP 9.3.1、JDK 17；Android minSdk31、compile/target37、ARM64；Windows 10 22H2+ x64。详见 gradle/libs.versions.toml、各模块 build.gradle.kts 和锁文件。不得默认文档描述已实现。

关键源码位置：
- androidApp/src/main/kotlin/org/leviamedia/android/MainActivity.kt：Scaffold、首页导航、转换入口、Configuration、Formats、GifOptionsForm。
- 同目录 DownloadHome.kt：imePadding、RecentSheet、面板拖动/展开/收起。
- 同目录 AndroidStorage.kt：Android 媒体运行库及 MediaStore、SQLite；AndroidProtection.kt 与 TransferService.kt。
- shared/src/commonMain/kotlin/org/leviamedia/core/Media.kt：OutputFormat、AvcEncoder、GifOptions、DownloadOptions；Selection.kt：流选择；Presets.kt：站点预设及模板；Tasks.kt：任务与检查点；OutputNames.kt：日期基名、同名编号；EngineSettings.kt：参数白名单。
- shared/src/jvmAndAndroidMain/kotlin/org/leviamedia/local/Ffmpeg.kt：真实 FFprobe、GIF、stream copy 合并、媒体重新编码、硬件编码器探测。
- 同目录 Pipeline.kt：下载源、输出路径、检查点、发布，当前显式 MP4/MKV 走 convert() 并重新编码；SOURCE 自动分轨合并使用 -c copy；这是重点修正。
- 同目录 Workspace.kt、Queue.kt、ProtectedData.kt：预览、选项、任务、重试、保存及旧数据。
- shared/src/main/engine/levia_engine.py：yt-dlp 结构化提取下载、X 类型补充及网络策略；保留分享短链/网络安全/取消和现有一阶段复用机制。
- windowsApp/src/main/kotlin/org/leviamedia/windows/Main.kt、Details.kt、WindowsComponents.kt、Storage.kt：转换页、文件拖放、格式/编码器、运行库及 Windows 发布。
- androidApp/src/androidTest/kotlin/org/leviamedia/android/DeviceTest.kt、shared/src/commonTest、shared/src/jvmTest、windowsApp/src/test、fixtures/test_engine.py：已有测试。DeviceTest 已有 recentSheetSnapsInBothDirections，尚需键盘专门回归。
- 构建：androidApp/build.gradle.kts、windowsApp/build.gradle.kts、scripts/Prepare-Windows.ps1、scripts/Build-Levia-Beta.ps1、.github/workflows/verify.yml。

审查结论：视频下载、画质选择、无损合并、音频编码、X GIF 识别/命名、GIF 调色板、独立转换和硬件编码探测存在真实实现。显式 MP4/MKV 正在重编码；音频优先独立流在部分路径存在，但默认 SOURCE、手动选流、仅混合流等仍需修正。FFprobe 当前部分格式识别依赖文件名提示，需强化真实性/音轨校验。账号、独立字幕、组件更新、备份等旧规范功能尚未完整实现。此次保留并开发独立字幕，取消账号及已确认其他附加规划；无关未完成事项如实记录，不能宣称已完成。

## 9. 原生组件历史基线及紧急接手事项

Android 主仓库仍使用 Maven Central youtubedl-android 0.18.1：library、ffmpeg、aria2c。原 Beta FFmpeg 为 Termux 风格动态构建，实际嵌套配置启用 GPL/version3、x264、x265、libvpx、libwebp、libdav1d、libmp3lame、libopus、MediaCodec、libass、fontconfig、freetype 等大量外部组件。

本机实际文件（字节）：

| 产物 | APK/MSI | FFmpeg 归档 | FFmpeg 运行库归档解包 |
|---|---:|---:|---:|
| build/beta-local/Levia-0.1.0-beta-arm64-local-debug.apk | 60,296,684 | 35,624,931 | 78,092,771 |
| build/license-audit/Levia-next-prototype-arm64.apk | 28,050,743 | 8,458,032 | 25,309,768 |
| build/license-audit/release-windows-review/Levia-0.1.0-beta-windows-x64.msi | 182,416,228 | — | 175,919,523（MSYS2 候选完整媒体运行库 116 文件） |

以上为既有产物实测，Next 原型减小约 53.5%，使用上游附带原生库，不能当作源码构建新的正式产物。归档体积不含外部 FFmpeg/FFprobe 启动器；旧 APK 内启动器分别 317,120 / 233,664 字节，Next 原型分别 402,625 / 201,713 字节。

Windows 主仓库准备脚本仍指向 Gyan FFmpeg 9.1 Essentials 静态构建，ffmpeg.exe 110,590,976 字节，ffprobe.exe 110,374,912 字节。公开 Beta 实际已采用 MSYS2 9.1-3 动态运行库和 Temurin，注意先以公开版本部署配置建立可比基线，不要回退到旧 Gyan 大体积配置或重引入被排除的运行库。对应材料位于 build/license-audit/msys2 和 release-windows-review 及 compliance/beta。

Android Next 原生源码固定 ba0ca5e71bdfc5664311aeb0df11a9e70f7c53c2，源码、配方、补丁、缓存和验证工具位于 build/license-audit。之前 HANDOFF.md 写运行 50033580213 尚在进行，实际该运行已失败；后续 ARM64 原生产物构建 50037073582 已成功（分支 android-runtime-audit，提交 628d2096b41f2b2777699bbd51c6617051adcef3）。之后 Verify Levia 工作流 50065371919 在 SDK/工具准备阶段失败，未执行设备测试。成功构建工件仍可用时应优先保全并核验，已查询到同名两份工件，成功运行的最新成功工件约 64,791,035 字节，预计 2026-12-24 过期，必须以成功步骤、时间、工件 ID、provenance 和内部实际产物确认，旧失败工件不得用于发布。

成功运行：https://github.com/HTTm1saka/Levia/actions/runs/50037073582
工具：build/license-audit/Build-Verified-Android-Candidate.ps1、verify-android-runtime.py、android-integration-inputs/android-next.patch。历史脚本尚未用该成功产物完整验证，执行前读脚本、检查固定来源、SHA256、ABI、ELF 对齐及对应源码。
Windows 与 Android 的历史测试、真实授权样本回归结果见 docs/HANDOFF.md、docs/BUILD_STATUS.md、build/license-audit 本地日志。历史测试仅作参考，当前源码优化后需要重新实测。

## 10. 建议实施顺序

1. 保护已有改动，记录 Git 状态、现有安装包/FFmpeg 尺寸与哈希，查询和保全成功的 Next 候选及构建材料；确认真实工具链和可用设备。
2. 建立 Android Next 与 Windows 可复现的原生组件、应用构建基线，分别验证来源、许可证、核心下载和旧数据身份。
3. 修复 Android IME 布局与面板行为，先单独完成键盘、主题、导航和现有交互回归。
4. 修改共享媒体输出、流选择、站点预设、音频质量配置、仅混合流确认、无损容器策略及 FFmpeg 处理逻辑；兼容旧任务、历史、配置和检查点。
5. 双端同步调整 UI、删除本地转换/硬件管理/废弃格式和高级参数；清理资源及仅用于废弃功能的依赖；保留现有设置、主题、下载交互和封面。
6. 实现独立字幕，关闭/取消其他已确认移除的附加功能规划；验证 X 自动 GIF、日期命名和异常恢复。
7. 按实际完整处理路径裁剪双端原生 FFmpeg，并进行真实能力测试与尺寸、运行开销对比；维护精确对应源码、配置、补丁和依赖清单。
8. 执行回归和真实站点测试、生成双端安装包、验证旧版本数据与升级；按照实测更新文档及最终交接。

## 11. 测试与验收标准

至少执行并记录以下项目（实际环境、命令、样本、期望、结果、失败或跳过理由）；使用用户有授权的样本及自制测试媒体，不公开私人链接、凭据、原始诊断日志或密钥。

- Android 键盘弹出、收起、反复切换时面板贴合键盘及动画，展开时先收键盘；至少检查不同输入法、屏幕尺寸、手势导航、三键导航、深浅色、动态取色、小屏/字体缩放、拖动/箭头/返回/无障碍及输入框、下载按钮可达。
- Bilibili、YouTube、Twitter/X 视频真实下载，包括 B 站分享短链、Android 分享接收、原有多链接/分 P/合集路径；系统网络、既有代理/VPN 适配不回归。
- MP4、MKV 真实输出，匹配源编码且无需视频重编码时实际使用 stream copy，无兼容组合时明确给出选择；最佳质量和手动画质生效。验证容器、音视频轨、编码、时长及文件可播放。
- M4A、MP3、Opus、FLAC 真实仅音频输出；有独立流时核验实际下载未请求视频流；已有兼容源直接/无损封装；必要音频编码遵守质量选项；只有混合流时验证用户确认前不会下载媒体，取消及批量行为正确。
- X 动图自动识别，静音普通视频不会误判；真实 GIF 签名、多帧、循环、时长、分辨率及调色板；宽度/帧率、保留源选项有效；失败后保留源，恢复及重试正常。
- X 视频/GIF 命名 yyyyMMddHHmm，同分钟同扩展名冲突 _01、_02，跨午夜、时区及区域语言变化、超长推文正文、任务重试、并发下载无覆盖。
- 独立字幕实际下载、正确文件格式及命名，默认关闭，无字幕的媒体明确提示。不存在烧录或内嵌字幕入口。
- 下载失败、网络中断、重试、取消、已有检查点、文件校验失败、存储失败/不足、并发冲突及恢复；保留原有文件安全及诊断脱敏。
- 旧数据库/配置加载、应用升级不丢失历史及媒体，旧废弃格式历史可读取，旧未完成任务正确处理；现有分享、任务管理、历史、设置、封面预览及主题回归。
- 运行受影响共享测试、引擎 fixtures、Windows 测试和 Android instrumentation；按需增加针对上述具体回归的测试，禁止用模拟功能冒充真实在线测试。
- 构建 Android ARM64 APK（如有条件另测 API 31 x86_64），Windows x64 MSI 或便携产物；验证 ABI、包名、构建配置、安装/启动及签名兼容、FFmpeg 实际能力和分发材料。
- 对比修改前后 APK/MSI、FFmpeg/FFprobe 完整体积和实际运行耗时、内存/临时空间，注明可信基线与测量方式。

无法验证的项目必须列出具体原因与仍需验证的内容，不得编造结果、降低验收标准或把旧测试视作本轮通过。不擅自使用正式包覆盖用户已有数据，不自动公开发布。

## 12. 最终交付

- 修改总结及 Android UI 根本原因（说明测量证据）。
- 主要文件变更、删除的功能与依赖。
- 双端 FFmpeg 保留、裁剪能力、实际构建选项、组件来源及许可证清单。
- 修改前后安装包及 FFmpeg/FFprobe 完整二进制、依赖库体积与实际运行开销对比。
- 项目构建及最终安装包的具体路径与校验信息。
- 实际测试结果、未验证项、已知问题、兼容性及维护限制。
- 更新后的项目规范、需求追踪、README、测试矩阵及交接文档，以本文新需求为准。

当前开发进度、历史测试包与未验证范围见 [实施记录](LEAN_RESULTS.md)。后续构建见 [原生依赖说明](NATIVE_BUILD.md)。
