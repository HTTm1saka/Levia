# ADR 0011 · Android 与 Windows 自动更新

## 运行策略

两端共用队列生命周期。主界面初始化后，应用正式版检查、yt-dlp 稳定版自动更新默认开启，可在「关于 Levia」分别关闭。自动检查依次执行。临时网络错误延迟 1.5 秒重试一次，限流不立即重试。每项成功后间隔 24 小时，失败后间隔 1 小时，进程运行时每分钟判断是否到期。程序退出不唤醒系统，下一次启动补查。手动操作不受开关和间隔限制。检查不会发送任务、站点凭据或设备标识。Levia 仍由用户在浏览器下载、确认安装，缓存的标签和安装包链接再次经过平台和仓库校验。

## 组件来源和切换

只查询 GitHub 官方 yt-dlp/yt-dlp 的 releases/latest，选择唯一名为 yt-dlp 的稳定版 Python zipapp（含 EJS）。固定仓库、日期标签和下载路径，仅允许 HTTPS 跳转到 GitHub 发布资产域名。必须具备 GitHub API 提供的 SHA-256 和文件长度，最大 16 MiB。可信根是系统 HTTPS 信任链和上游发布仓库。同源摘要防止传输错误和资产错配，无法抵御发布账号或上游同时被攻破，未提供独立签名认证。

Android 使用 noBackupFilesDir，Windows 使用用户本地应用目录。使用内置 Python 直接导入归档，不解压，不安装 APK 或原生库。先校验再试运行，核对版本和模块来源并加载站点适配。每个解析器持有不可变版本快照，按摘要存储归档，原子更新活动指针。启动时重新检查，失败使用内置版。手动恢复会关闭自动更新。旧文件等到下次启动再清理。应用原生运行时、FFmpeg、FFprobe 和自研桥接脚本继续随安装包更新。

## 验证边界

本地 Windows Python 已对 Android 随包 2025.11.12 和 GitHub 2026.12.12 跨平台归档执行 smoke 操作。后者大小 3080686 字节，SHA-256 为 64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf。试运行不访问媒体网站，无法保证上游各站点持续可用。Android 真机兼容性仍需实际设备验证。

## 双端更新验证

- 使用内置 Python 执行 `-B fixtures/test_engine.py -v`，41 项通过。对两个真实归档分别运行 `levia_engine.py <归档绝对路径> - - smoke`，均通过。
- `./gradlew.bat --offline :shared:jvmTest :shared:testAndroidHostTest` 通过 44 项和 18 项。UpdatesTest 覆盖开关与定时缓存、手动检查、拒绝错误来源与坏包、切换与恢复。
- `./gradlew.bat --offline :androidApp:assembleDebug :androidApp:lintDebug :windowsApp:createDistributable :windowsApp:test` 通过，Windows 16 项。未在 Android ARM64 真机测试。
- Windows 打包运行时需要 jdk.crypto.mscapi，HTTPS 使用 Windows-ROOT 系统信任库，保留主机名和证书链验证。仅使用测试机自带 JDK 信任库时两个端点均报告证书链错误，使用系统信任库后两个端点均返回 HTTP 200。
- 最终 Windows 便携版使用独立 LOCALAPPDATA 启动。首次应用检查失败、引擎检查成功，换全新目录复测两项均成功，正式版标签 v1.0.0。未定位间歇性失败的确切原因。Windows 随包版本与上游相同，未触发实际升级。单独调用打包代码 EngineSource.latest 和 download 已取得匹配 SHA-256 的真实归档。内置 Windows 两份独立 wheel 使用 version 检查，smoke 仅适用于同时包含 yt-dlp 和 EJS 的外部归档。
