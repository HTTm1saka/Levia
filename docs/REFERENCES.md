# 参考资料与核查说明

基线日期 2026-12-13。以下官方资料用于实现与版本核查，不代表已完成兼容性实验。实际开发时应锁定依赖版本并核对对应版本文档。

## 已核对的公开资料
- Seal: https://github.com/JunkFood02/Seal — 项目说明、yt-dlp/youtubedl-android 架构与 GPLv3、独立命名限制。
- Microsoft WinUI 3: https://learn.microsoft.com/windows/apps/winui — Windows App SDK 原生 UI 框架。
- Microsoft XAML Islands: https://learn.microsoft.com/windows/apps/desktop/modernize/host-controls-existing-desktop-apps — 支持的宿主包含 Win32、WPF、Windows Forms；并不证明 Compose JVM 可直接嵌入。
- Microsoft Visual Layer: https://learn.microsoft.com/en-us/windows/apps/desktop/modernize/visual-layer-in-desktop-apps — 桌面应用合成层与原生动效方向。
- Android Material 3 in Compose: https://developer.android.com/develop/ui/compose/designsystems/material3 — Material 3 Expressive 与 Android 12+ 动态色。
- yt-dlp EJS: https://github.com/yt-dlp/yt-dlp/wiki/EJS — YouTube JS challenge 所需运行时与 EJS 依赖。

## 实施时进一步核查
- Kotlin Multiplatform: https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html
- Compose Multiplatform: https://www.jetbrains.com/compose-multiplatform/
- Microsoft Windows design: https://learn.microsoft.com/en-us/windows/apps/design/ （需区分当前 Fluent 与 Windows 10 时代 FD1）
- Material 3: https://m3.material.io/
- yt-dlp: https://github.com/yt-dlp/yt-dlp
- youtubedl-android: https://github.com/yausername/youtubedl-android
- FFmpeg: https://ffmpeg.org/documentation.html ; https://ffmpeg.org/legal.html
- Android storage: https://developer.android.com/training/data-storage
- Android foreground services: https://developer.android.com/develop/background-work/services/fgs
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- Microsoft DPAPI: https://learn.microsoft.com/en-us/windows/win32/api/dpapi/nf-dpapi-cryptprotectdata
- GPLv3: https://www.gnu.org/licenses/gpl-3.0.html
- GitHub Actions: https://docs.github.com/actions
