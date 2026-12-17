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


## 后续核查 · Temurin 候选包和原生依赖

本地用 Eclipse Temurin 17.0.21.1+2 重建了 Windows x64 候选 MSI。强制 Gradle 使用校验过的 Temurin JDK，禁用自动发现和下载其他 JDK，并检查 jlink 镜像的版本。源码归档和运行时通知已保存在 build/license-audit。候选包仍使用原 Gyan FFmpeg，构建成功仅覆盖 JDK 替换验证。

- [Temurin 官方发行](https://github.com/adoptium/temurin17-binaries/releases/tag/jdk-17.0.21.1%2B2) 的 Windows x64 JDK ZIP SHA-256 为 eafba0944f777abdc74d5aad16049c9b5a1275b6ce99e2939ba9f7f3e6f08c87。对应源码 tar.gz SHA-256 为 8f1f079f28e006318c4f79f0736dbc1300cb4a07f8b7e3ff4d8efc3ef914ea73。两个归档均已校验，源码归档含 LICENSE、ASSEMBLY_EXCEPTION、源码和构建入口。
- JDK 的 release 文件指向 [OpenJDK 源码提交](https://github.com/adoptium/jdk17u/commit/41b754a575400c3a2caa2685b0edabbd1f7c6e68)及 [Temurin 构建脚本提交](https://github.com/adoptium/temurin-build/commit/8d9fd6fa96e5066571a13823b07c2934e5958d8b)。Temurin-linked-runtime-notices.zip 提取自实际 jlink 运行时的 legal 目录。候选 MSI 目录及构建步骤见本地交接。
- 现有 [Android 上游构建溯源问题](https://github.com/yausername/youtubedl-android/issues/358) 记录了候选 Termux 提交，仍待证实。与之相关的 [后续讨论](https://github.com/yausername/youtubedl-android/issues/363) 提到了 [youtubedl-android-next v1.5.0](https://github.com/hussain-najeb/youtubedl-android-next/tree/ba0ca5e71bdfc5664311aeb0df11a9e70f7c53c2)。已检查该提交的源码及脚本，含固定版本 checkout、补丁和原生库打包步骤。它采用不同的 API、原生库和打包格式，需先从源码构建并验证与 Levia 的选流、媒体转换、分段下载和系统代理策略兼容。
- 当前 ARM64 Beta APK 为 60,296,684 字节，FFmpeg、Python、aria2 的内嵌归档在 APK 中合计占约 89%。代码重构着眼可维护性，包体优化优先验证原生依赖构建和压缩。现有已安装应用 ID、Windows 用户数据目录、偏好键及已记录的下载路径需兼容迁移。


候选 MSI 已构建，Windows 测试 8 项通过，独立应用目录的启动与关闭验证通过。未安装候选 MSI。候选 MSI SHA-256 为 93d0972eff8d06973fcade7df445f2ec79e35b4c1b3e18dd64ec530369aea1ba。

## Windows FFmpeg 替换验证 · MSYS2 UCRT64

候选构建使用 [MSYS2 FFmpeg 9.1-3](https://packages.msys2.org/packages/mingw-w64-ucrt-x86_64-ffmpeg) 和 Temurin。FFmpeg 的二进制归档 SHA-256 为 bab3d20a1fe44f160fc6bf270e393c71857f486b7b341b3398003a5c8e781df5，源码归档 SHA-256 为 72c67b3a9461d9c1a6e5df0c886b756e117f0dbcca83c53747fd1be5f6103a1f。源码归档内有上游源码、MSYS2 补丁和 PKGBUILD。该 PKGBUILD 的 SHA-256 与包内 .BUILDINFO 一致。

从匹配仓库数据库 SHA-256 的依赖归档提取 FFmpeg、FFprobe 及其 PE 普通与延迟导入的 DLL，排除本机提供的系统 DLL。实际候选为 116 个文件、88 个包。[来源与校验表](windows-msys2-ffmpeg.csv)逐项列出包版本、二进制 SHA-256、源码归档 URL、源码 SHA-256 和匹配的配方 SHA-256。88 个包的源码归档均已下载并复核配方。阶段性材料和日志位于 build/license-audit/msys2。仍需核查运行时动态插件和软件对外分发需要随包提供的完整通知。

Windows 8 项自动化测试和独立便携目录启停通过。两端工具输出版本均为 9.1，编码器列表保留 libx264、libvpx-vp9、libopus、libmp3lame、AMF、NVENC 和 QSV。未测试硬件编码设备。候选 MSI 为 182,039,460 字节，Windows Installer 元数据为 x64。管理镜像解包通过，解出的 FFprobe 可运行，旁有 114 个 DLL。实际安装尚未测试。原本地 Beta MSI 为 194,119,810 字节。候选仅在临时源码目录改变打包规则，正式源码分支及 GitHub Release 暂未切换。

## Windows Beta 安装包已发布

同一 [v0.1.0-beta](https://github.com/HTTm1saka/Levia/releases/tag/v0.1.0-beta) 下已提供 Windows x64 MSI、对应源码 ZIP、许可通知 ZIP 和 SHA-256 清单。MSI 内也包含许可通知 ZIP。对应源码 ZIP 含实际打包所用的 Levia 工程、MSYS2 源码归档、Temurin 对应源码和复现步骤。Windows 安装前需要系统提供 Microsoft Visual C++ x64 Redistributable。[微软运行库说明](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist)

最终 MSI 为 182416228 字节，SHA-256 为 419a2a5302716098fe2751f67f840596031f18570f534027d344a6b7138d1321。相较原 MSI 缩小约 6.0%。实际 MSI 管理镜像解包、随包许可 ZIP 哈希、VC++ DLL 缺席和 FFprobe 运行均已核对。独立候选应用目录启停通过。新版 MSI 尚未试装到独立 Windows 系统。对应源码 ZIP 经 ZIP CRC 检查并包含 88 个包对应的源码，哈希为 7fa8797f866a7909095b24d93d454c12c16fb1dfe062d3ef459886f0cfb30ab7。GitHub API 返回的各附件 SHA-256 与下载的清单一致。

Android APK 暂未公开。原生源码验证在 [独立 ARM64 CI](https://github.com/HTTm1saka/Levia/actions/runs/50030508125) 进行。
