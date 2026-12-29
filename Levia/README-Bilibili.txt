## Windows x64 · B 站分享链接修复
完整解压 ZIP，退出正在运行的 Levia，再启动解压目录中的 Levia.exe。无需覆盖原安装目录。此版本仍使用原应用的数据目录，关于页显示 1.1.0。

- 支持带 /zh-Hans/ 和 /zh-Hant/ 的 B 站视频网址，兼容分享文本中网址前缀的 Markdown 转义。
- 保留分 P 参数，支持短链接跳转到上述视频路径。
- 基于本仓库 v1.1.0 Windows MSI 的程序文件，使用 Kotlin 2.4.21 重新编译 WebLinks，并更新内置 levia_engine.py。未签名。已通过 6 项 JVM 平台测试、41 项 Python 引擎测试及包完整性检查。尚未在 Windows 上实机启动或进行在线下载验证。
- 此预发布仅提供 Windows x64 ZIP。正式版和 Android 安装包保持不变。

## Windows x64 · Bilibili share links
Extract the entire ZIP, close Levia and run Levia.exe. This build shares the existing app data directory and displays 1.1.0. It normalizes localized video links and escaped share prefixes, preserves part selection and handles localized short-link destinations.

Unsigned preview based on the verified v1.1.0 Windows MSI, with WebLinks recompiled using Kotlin 2.4.21 and the embedded Python engine updated. Six JVM platform tests and 41 engine tests passed. Windows launch and live downloads remain unverified.
