# Levia 0.1.0 Beta · 组件核查记录

核查对象为 [a8d2cf1](https://github.com/HTTm1saka/Levia/tree/a8d2cf16fee18102643c2cba69ef995e9f908c2d) 的本地构建。**未完成二进制分发审核**。本目录提供溯源证据，不能作为安装包的完整许可材料。

## 复核方式

使用 [构建脚本](../../scripts/Build-Levia-Beta.ps1) 生成两端产物后，在仓库根目录用 Python 3.12 运行 `python scripts/Inspect-Beta.py <脚本打印的临时工作区路径>`，可重新提取下列四张表和 wheel 许可文件。构建产物因本地签名、时间戳或工具链而异。另附的上游声明和 Git 对象清单独立获取。

- [runtime.csv](runtime.csv) 收录 Android debugRuntimeClasspath 的 122 条及 Windows runtimeClasspath 的 95 条锁定坐标。POM 是声明来源，不能替代对实际嵌入内容的核查，也不能据此推断每个依赖都被打入安装包。
- 三项未直接给出许可证的 POM 已另查。listenablefuture 1.0 的 [Guava 父 POM](https://repo.maven.apache.org/maven2/com/google/guava/guava-parent/26.0-android/guava-parent-26.0-android.pom) 声明 Apache-2.0。Commons IO 2.5 和 Commons Compress 1.12 的 LICENSE 与 NOTICE 从对应 JAR 的 META-INF 提取，见本目录。
- [android-native.csv](android-native.csv) 记录 4 个 youtubedl-android AAR、APK 内 ARM64 库和嵌套库的 SHA-256；[windows-jars.csv](windows-jars.csv) 记录 jpackage 输入映射中的 52 个 JAR。Windows SQLite JDBC 经过项目[打包任务](../../windowsApp/build.gradle.kts)裁剪。
- [ffmpeg-windows.csv](ffmpeg-windows.csv) 按 Gyan 发行包 README 记录 38 项外部组件版本。下载地址与固定哈希见 [Prepare-Windows.ps1](../../scripts/Prepare-Windows.ps1)。

## Android ARM64

[youtubedl-android 0.18.1](https://github.com/yausername/youtubedl-android/tree/d725d5c9a18c3a99a13ee0308bf78275dc310760) 的八个 ARM64 文件逐一与 APK 比对，Git blob ID 一致，见[清单](upstream-git-blobs.tsv)。可追溯至 [FFmpeg 7.1.1](https://github.com/yausername/youtubedl-android/commit/f2280ae7d8bc8d59590c8727a89f047983867c10)、[aria2 1.37.0-2](https://github.com/yausername/youtubedl-android/commit/4b2f569f498554ee7519b4788125384182ce12dd) 和 [Python / QuickJS 更新](https://github.com/yausername/youtubedl-android/commit/4e2bb8b4dbe15d13f57cf37c72e155b9f359d3fb)。

**未闭合项**　这些提交包含编译产物。上游的 [FFmpeg 构建说明](https://github.com/yausername/youtubedl-android/blob/0.18.1/BUILD_FFMPEG.md) 和 [Python 构建说明](https://github.com/yausername/youtubedl-android/blob/0.18.1/BUILD_PYTHON.md) 不足以确认每个内嵌库的源码版本、补丁和构建脚本。包括 x264、x265、GnuTLS、Readline 等。需取得匹配的对应源码和通知，或改用有可核验源码的自建组件。公开前还要核对 AndroidX、字体与其他传递依赖的通知。APK 仅本地调试签名。

## Windows x64

- [Python 3.13.11](Python-LICENSE.txt) 取自嵌入包， [Node.js 24.19.0](Node-LICENSE.txt) 取自[对应标签](https://github.com/nodejs/node/blob/v24.19.0/LICENSE)。yt-dlp 及 EJS 的许可文件来自锁定 wheel。仍需审查各项目内嵌代码与第三方声明。
- Gyan 9.1 essentials 静态构建标注 GPLv3，FFmpeg 源码指向 [74e4393595](https://github.com/FFmpeg/FFmpeg/commit/74e4393595cf2b5857f0da925c4e0dd74ea306e5)。本地已找到外部库的版本表，尚未核齐全部对应源码、补丁、构建脚本及许可通知。[FFmpeg 许可说明](https://ffmpeg.org/legal.html)与 [GPL 第 6 条](../../LICENSE)供复核。
- 本次验证用 Oracle JDK 17.0.12 生成裁剪过的 jlink 镜像。[随附条款](https://www.oracle.com/downloads/licenses/no-fee-license.html)中的未修改程序再分发授权不能直接作为本次裁剪镜像的审核结论。需确认镜像权利或换用可核验的 OpenJDK 发行版，并补齐对应源码、版权通知和 Skiko、Skia 等原生依赖的许可材料。

