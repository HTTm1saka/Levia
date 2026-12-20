# 技术架构

## Levia 0.2.0-beta 增量范围

Panel 统一计算可选范围和按钮状态。Workspace 在提交前冻结作品、序号、流标识和命名设置。图集用一个目录预留和多个独立 TaskSpec，共用 TaskQueue 的信号量。抖音详情不保留 PreparedDownload，任务使用独立的一次提取与传输会话。SQLite 表结构不变，新增序列化字段均有缺省值。Releases 复用 JVM/Android 的 HTTPS 与现有 JSON 库。

> 当前范围以 [Levia 轻量化规范](LEVIA_OPTIMIZATION_HANDOFF.md) 和[实施记录](LEAN_RESULTS.md)为准。下文旧版的本地转换、视频重编码、硬件管理、账号、额外附件导出和任意媒体命令规划均已取消。仅保留可选独立字幕和封面预览。

## 模块与依赖
建议采用以下 Gradle 结构，具体插件和 SDK 版本在技术验证后锁定。

```text
Raven/
  AGENTS.md  README.md  LICENSE
  docs/
  gradle/libs.versions.toml
  shared/                  # KMP commonMain/commonTest，jvmMain/androidMain 平台实现
  androidApp/              # Jetpack Compose + Material 3 Expressive
  windowsApp/              # Compose Desktop / JVM + FD1 组件
  windowsNative/           # 可选 C++/Win32 或 .NET 原生桥接，按 ADR 建立
  fixtures/                # 授权或生成的测试媒体和脱敏 JSON
  .github/workflows/
```

共享代码可先采用一个 KMP 模块内清晰分包，后续按需要拆分 domain/application/data。Android 和 Windows 各自提供 adapter；不要为了形式强行拆分几十个 Gradle module。Compose 只共享适宜的状态与无平台依赖组件，平台主题、导航、布局独立。Windows 原生桥接是扩展点，不替换 KMP 核心。

```text
Platform UI -> ViewModel / use case -> domain + task scheduler
                                    -> repository interfaces
                                    -> extractor / downloader / processor ports
                                    -> platform adapters (engine, storage, credentials, network, notifications)
```

## 共享领域契约（示意，非完整源码）
| 类型 | 关键字段 / 职责 |
|---|---|
| SourceLink | rawText（不默认写日志）, canonicalUrl, platform, sourceId? |
| MediaItem | id, kind(VIDEO/AUDIO/ANIMATED_GIF/UNKNOWN), kindEvidence, title?, uploader?, duration?, streams, subtitleTracks, children |
| StreamInfo | formatId, codec, container, width/height, fps, HDR, language, bitrate, sizeEstimate?, protocol |
| DownloadPreset | platform?, streamPolicy, transcodePolicy, GIF options, metadata flags, advancedArgs |
| TaskSpec | UUID, source reference, selected item/stream IDs, preset snapshot, createdInstant, createdZoneId, createdLocalName, storageTarget, credentialRef? |
| TaskState | stage, progress?, bytes?, rate?, ETA?, attempt, error?, artifacts, revision |
| Artifact | role(source/temp/final/subtitle/etc), URI/path token, size?, verified, ownerTaskId |
| ComponentVersion | name, version, ABI, channel, hash, path, compatibility, state |
| EngineError | code, component, stage, recoverable, safeMessageKey, redactedDetail |

接口建议：LinkNormalizer、Extractor、DownloadEngine、MediaProcessor、HardwareCapabilities、TaskRepository、StorageGateway、CredentialVault、ComponentRegistry、NetworkPolicy、PlatformNotifications、Clock、Diagnostics。用 suspend/Flow 表达操作与状态；取消应传播到子进程/原生任务。平台异常转换为共享错误类型。依赖方向由 UI 指向领域接口；领域不反向引用 UI。

## 持久化与并发
SQLite 保存任务、历史、预设及组件索引，事务更新状态和文件记录；选择支持 KMP 的成熟库（如 SQLDelight 或适用的 Room KMP）前先核实版本兼容性。设置使用版本化序列化，密钥与 Cookie 分开。单机协调器避免多实例同时操作同一数据库或组件；引擎版本在任务期间租用锁定。后台线程与 UI 生命周期分离；任务取消/恢复状态可审计。

## 平台集成
Windows：JVM runtime 随安装包分发；yt-dlp/FFmpeg 等以独立进程运行，捕获结构化输出、限制环境变量和工作目录，使用参数数组。可选微软原生 API/控件见 UI_WINDOWS。
Android：通过经过验证的 youtubedl-android 或等效本地桥接运行 yt-dlp；native 库、Python、JS 运行时、FFmpeg 的 ABI 与 Android 版本必须实际验证，不能照搬桌面二进制。前台服务或适用任务机制负责用户发起的长任务；MediaStore/SAF 处理公共文件，Keystore 加密凭据。

## 设计约束
- 所有任务本地运行；无自有网络服务、远程同步、内置代理。用户主动访问网站及检查更新属于必要联网。
- 媒体真实格式由探测结果判定，不信任扩展名；数据与秘密分离。
- 对外部组件使用版本化适配器；自研模块提供 X 类型补充、链接处理或弹幕等经验证功能，不重复实现所有网站。
- UI 不直接拼接引擎命令；高级参数走统一验证层。错误代码可本地化并附脱敏细节。
