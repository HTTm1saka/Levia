# 已确认决策与需求追踪

## B 站可选授权（2026-12-26）

- R35　用户确认增加 B 站 Cookie 导入，默认匿名，导入后可选择账号有权访问的最高画质。R09 的凭据例外现包括抖音和 B 站，详见 [ADR 0008](adr/0008-bili-cookie.md)。
- R35.1　Android 支持直接在手机上登录 B 站，优先控制包体积，复用系统 WebView，保留手动导入。见 [ADR 0009](adr/0009-android-bili-login.md)。

## GIF 文件大小控制

R06 增量。仅对编码生成的每个 GIF 独立限额，默认不限制。预设为 1、2、5、8、10、20、50 MB，自定义接受 1～100 的整数。每 MB 为 1,000,000 字节，等于目标可保存。最多完整编码五次。不得截短，超限失败保留任务源，支持改限重试。保留的源、原样保存的图集、普通视频和音频不参与限额。沿用 X 命名与冲突编号。

## Levia 0.2.0-beta 增量范围

- R32　分页合集按页切换全选，图集按整部作品切换。不可用位置不参与，空选不提交。
- R33　关于页展示实际版本与 GPL-3.0-only，按数字版本比较完整正式发布列表，用户自行打开浏览器。
- R34　大陆抖音单作品按 [0.2.0 交接](LEVIA_020_HANDOFF.md) 执行。

> 当前范围以 [Levia 轻量化规范](LEVIA_OPTIMIZATION_HANDOFF.md) 和[实施记录](LEAN_RESULTS.md)为准。下文旧版的本地转换、视频重编码、硬件管理、账号、额外附件导出和任意媒体命令规划均已取消。仅保留可选独立字幕和封面预览。

优先级：M = 首发必须；P = 在平台/网站允许范围内提供，限制需说明；D = 已确认方向但工程参数待验证。选择字母仅用于追踪原始讨论，不是可替换需求。所有条目均为目标，而非实现状态。

| ID / 选择 | 优先级 | 已确认要求 | 规范 / 验收 |
|---|---|---|---|
| R01 A | M | 完全本地运行，双端独立 | ARCHITECTURE / T01 |
| R02 B | M | Kotlin Multiplatform + Compose Multiplatform，共享业务，平台 UI 适配 | ARCHITECTURE / T01 |
| R03 C | M | yt-dlp 主引擎 + 自研补充引擎，FFmpeg | DOWNLOAD_ENGINE / T02 |
| R04 C | M/P | 三站重点支持，其他站通用 | DOWNLOAD_ENGINE / T02 |
| R05 C | M | 快速下载、详细配置、独立默认行为 | PRD / T03 |
| R06 | M | X GIF 自动识别、宽度、帧率、保留源 | MEDIA_PROCESSING / T04 |
| R07 | M | 按站点设置格式及画质，视频仅复制，同画质兼容优先 | MEDIA_PROCESSING / T05 |
| R08 | M | 独立音频优先，混合流逐任务确认，四种音频可调 | MEDIA_PROCESSING / T06 |
| R09 | M | 匿名下载及本地加密 | SECURITY / T07 |
| R10 A | M | 仅系统网络，无应用内代理 | DOWNLOAD_ENGINE / T08 |
| R11 C | M/P | 持久化多阶段队列、独立并发、后台、限速、恢复 | TASK_SCHEDULER / T09 |
| R12 B | M/P | 分P、合集、列表、X 多视频/动图、多链接；非全量频道/图片 | DOWNLOAD_ENGINE / T10 |
| R13 | M | 独立字幕默认关闭，保留封面预览 | MEDIA_PROCESSING / T11 |
| R14 C | M | 目录与模板、文件管理；X 视频/GIF 不用正文或普通变量 | STORAGE / T12 |
| R14.1 B | M | X 命名使用任务创建时设备本地时间 yyyyMMddHHmm | STORAGE / T12 |
| R15 C | M/P | 组件管理、更新、锁定、版本回滚与校验 | COMPONENT_MANAGER / T13 |
| R16 C（修改） | M | Windows Fluent Design 1，Android Material 3 Expressive | UI_WINDOWS/UI_ANDROID / T14 |
| R17 B（修改） | M | Windows 10 22H2 x64；Android 12/API31 ARM64 动态取色 | ARCHITECTURE / T01,T14 |
| R18 B | M | GitHub Releases、Actions、Windows 安装/便携包、APK | RELEASE / T15 |
| R19 A | M | GPL-3.0 开源，第三方许可合规 | RELEASE / T15 |
| R20 | M | 下载、任务、历史及设置，面板贴合键盘 | PRD / T14 |
| R21 B | M | 手动备份迁移，不自动同步，凭据默认排除 | STORAGE / T16 |
| R22 B | M | 零遥测、本地日志、脱敏报告手动导出 | SECURITY / T17 |
| R23 B | M | 简中、英语，国际化资源 | UI_WINDOWS/UI_ANDROID / T18 |
| R24 A | M | 完整功能后统一公开 1.0.0，允许内部迭代 | DEVELOPMENT_PLAN / T15 |
| R25 | M | Levia，保留旧包名及数据目录 | PRD / T15 |
| R26 | M | 鲸鱼图标与双端适配 | UI_ANDROID / T14 |
| R27 A | M/P | 主动输入/粘贴/分享/Windows 拖拽，无监听 | PRD / T03 |
| R28 C | M/D | 网站独立出厂预设 | PRD / T05 |
| R29 | M | 保留下载设置，禁止自定义 FFmpeg、FFprobe 命令 | SECURITY / T19 |
| R30 B | M | 完整功能与自动化测试，不要求完整真机矩阵 | TESTING / T15 |
| R31 补充 | M/P | Windows 增强动效，必要时可使用微软原生控件库，不牺牲 FD1 与最低系统 | UI_WINDOWS / T14,T20 |

## 待定（不是已授权改变架构）
- 原生桥接具体实现、依赖版本、数据库库、包名、仓库 owner、最终图标、签名方式、安装包具体格式、性能预算实测值、GIF 告警阈值、备份加密格式。
- 内置登录可用性、X GIF 可靠元数据、Android 可独立更新组件、Android 编码器能力、Windows 系统分享与代理行为均须技术验证。
- 同名自动编号 `_01` 起、时间固定在任务创建、默认路径等为已讨论的实施默认值；精细实现见 STORAGE。UI 动效时长为工程建议，不是用户指定的固定值。
