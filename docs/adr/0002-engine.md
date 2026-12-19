# ADR 0002 · 本地下载与媒体验证

2026-12-13，内部采用，发布前复审。关联 R03–R08、R10、R14、R14.1、R15、R29，T02、T04–T06、T08、T12、T13、T19。

## 实现和权衡

Windows 使用 Python 嵌入版、固定 yt-dlp 和 EJS wheel。Android 从 Maven Central 的 youtubedl-android AAR 初始化 Python、QuickJS、FFmpeg 和 FFprobe。当前 Android 原生组件随 APK 安装，尚无独立更新。曾尝试的 JitPack 坐标返回 404，上游实际发布方式见 [项目说明](https://github.com/yausername/youtubedl-android)。Windows 组件准备脚本核对下载散列，散列与发布源的可信度仍需独立审查。

比较过直接执行 yt-dlp 可执行文件。Twitter 提取器的最终 JSON 丢失原始实体类型。受控 Python 入口在提取器获取状态时按媒体 ID 保留类型，提供给 Kotlin 的结构化数据仅含必要字段。未知类型允许显式选择。采用内部接口会产生版本耦合，升级须运行混合条目测试和授权样本回归，接口缺失时返回组件错误。参见 [Twitter 提取器源码](https://github.com/yt-dlp/yt-dlp/blob/2026.12.12/yt_dlp/extractor/twitter.py)。

外部进程使用固定 argv，来源链接经 stdin 传递。下载子进程限制到 urllib 和 HTTP(S) 原生下载器。普通私网、环回、文件协议及不受支持的代理路径会失败。测试机的 Windows 系统隧道返回基准测试网段的虚拟地址。新增分支要求原始 HTTPS 主机属于明确的站点域名、端口 443、DNS 结果位于 198.18.0.0/15、Windows IP Helper 路由指向虚拟或隧道接口，在连接前重新检查，保留 TLS 验证。此行为仍需在更多系统网络环境复验。普通系统代理的完整继承及 Android VPN 实测待完成。测试中的回环服务器适配只存在于 fixtures。

GIF 使用 palettegen 与 paletteuse，读取 GIF 签名和 NETSCAPE 循环扩展、FFprobe 帧数、尺寸与时长。失败保留输入，成功登记后清理任务工作区。音视频分轨优先合并复制，明确选择转换时才编码。硬件能力由真实的三帧编码检测决定，失败时仅自动模式允许 CPU 回退。待验证 Android 实际编码器矩阵、预览、HDR、长视频的资源预算及体积预警阈值。

Windows 先在目标目录核对临时文件内容，按文件系统的无覆盖移动结果递增编号。Android 采用 MediaStore 的 IS_PENDING，文件描述符提供提交前长度。API 31 实测待提交行的 SIZE 可能尚未索引，直接查询会导致已生成的 GIF 被判为失败。已在原任务重试中验证修复。发布完成与 SQLite 记录之间的进程中断对账仍待完成。
