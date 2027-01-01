# Levia 本地构建

Windows 运行和打包任务会调用 `scripts/Prepare-Playback.ps1`，需要 PowerShell 7、Windows .NET Framework 4.x 的 x64 C# 编译器和首次下载 WebView2 SDK 所需的网络连接。离线构建前可先执行该脚本准备缓存。抖音浏览器兜底使用系统 WebView2 Runtime。详见 [ADR 0010](adr/0010-douyin-browser.md)。

在项目根目录使用 Python 3.10+ 执行 `python scripts/restore-native.py`。本机的 `build/levia/runtime-inputs.zip` SHA-256 为 `625e5be84cdf888cf4fda307f817abbc081cccb3f810ed844250e5fcc1166b55`。可用第一个参数指定其他路径。脚本按 scripts/native-inputs.sha256 校验全部 18 个文件后恢复三个 AAR、14 个 Windows 组件及旧版声明包。会替换同路径不同内容的文件，请先另存自行编译的版本。

二进制输入未入库。干净检出需另备本地归档。CI 支持仓库变量 LEVIA_RUNTIME_URL 指向同内容的 HTTPS 归档，目前未发布归档、未配置远端，直接运行可能缺少输入。不要在变量中放入凭据。

使用 PowerShell 7.4+、Temurin 17、SDK Platform 37.0、Build Tools 36.0.0，设置 JAVA_HOME 和 ANDROID_HOME。使用 Windows x64 和 WiX 构建 MSI。

Android `debug` 构建默认启用 compact（R8 代码与资源压缩，并关闭应用调试），本地附加调试器时使用 `-Pcompact=false`。`compactEngine` 任务需要带 `lzma` 的 Python 3.10+，优先使用本地 `.raven-dev/python/python.exe`，其次使用 PATH 中的 `python`。脚本在构建目录生成 AAR 副本，对 yt-dlp 的全部文件统一做 XZ 压缩，并允许 R8 裁剪未调用的封装库接口。应用首次初始化或引擎升级时将其还原成 Python 可加载的 ZIP。更换上游 AAR 时，在全新安装的压缩构建上运行 `EngineArchiveTest`，检查初始化、模块导入和二次启动复用。`python scripts/check-apk-size.py <ARM64 APK>` 核对 21 MB 的 APK 上限，并按 4 KiB 块估算首次启动后的可计文件占用（不含系统优化产物与缓存）。验收体积时，分别统计 ARM64 APK 以及安装目录与首次启动后的私有数据，计入系统提取的原生库和展开的 Python、FFmpeg。

```powershell
python scripts/restore-native.py
./scripts/Prepare-Windows.ps1
./.raven-dev/python/python.exe -B fixtures/test_engine.py -v
./gradlew.bat :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test
./gradlew.bat :androidApp:assembleDebug :androidApp:lintDebug -Pcompact
./gradlew.bat :windowsApp:createDistributable :windowsApp:packageMsi
./scripts/Test-Windows.ps1
```

输出位于 androidApp/build/outputs/apk/debug 和 windowsApp/build/compose/binaries/main/msi。另测 API 31 时在隔离模拟器启用软键盘，运行 `./gradlew.bat :androidApp:connectedDebugAndroidTest -PemulatorTest -PdeviceSuite`。模拟器使用独立上游 x86_64 库，构建前另存 ARM64 包。

## 原生来源与重编

- Android Next 源码 ba0ca5e71bdfc5664311aeb0df11a9e70f7c53c2。主库与模拟器 AAR 来自 build/license-audit/android-next。ARM64 基线来自[成功运行](https://github.com/HTTm1saka/Levia/actions/runs/50037073582)提交 628d2096b41f2b2777699bbd51c6617051adcef3，工件 17120093229。build/levia/17120093229.zip 的 SHA-256 为 270c21ceff7820a5c136b773cb7879d849afb1ba76308417ff740004053653bf。原 natives-release.aar 为 9b5858dbb062813401cf142665cc1c9d7b7b5398f5d117958057241d0f346c09。用 `python scripts/verify-android-runtime.py build/levia/native --xz C:/msys64/usr/bin/xz.exe` 核验来源及 84 个 ELF 的架构和对齐。基线 FFmpeg 9.0.2。
- 两端使用 MSYS2 9.1-3 源码包内 ffmpeg-9.1.tar.xz，SHA-256 为 1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433。精确 configure 选项见 scripts/build-media.sh。使用 MSYS2 Bash、GCC 15.2 UCRT、make、diffutils、pkgconf、nasm、xz。将两个构建 shell 脚本和 ffmpeg-9.1 源码目录置于同一工作目录。
- Windows 将 MSYS2 UCRT64 包 libgcc、libwinpthread、mpg123、dav1d、lame、opus 解到 tool/ucrt64，添加 tool/usr/bin 和 tool/ucrt64/bin 到 PATH。新建 win 目录，在其中运行 `bash ../build-media.sh`，仅复制 out/bin 下的 EXE 和 DLL 到 .raven-dev/media。
- Android 在工作目录展开 NDK r30 Windows 30.0.16248370、dav1d 1.5.3、LAME 3.100 和 Opus 1.6.1。在 venv 安装 Meson 1.12.1、CMake 4.5.1 和 Ninja 1.13.2。运行 `bash build-arm-codecs.sh`，新建 android 目录，在其中运行 `bash ../build-media.sh arm`。回到仓库，使用实际路径执行 `python scripts/package-next.py ORIGINAL_AAR STAGE/android/out androidApp/libs/next-natives.aar STAGE/android-ndk-r30/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-nm.exe`。保留 aria2 所需 libc++，检查启动器依赖符号和 16 KiB 对齐。自行重编的二进制需单独核对，不能假定逐字节相同。

## 分发限制

两端 FFmpeg 配置报告 LGPL 2.1 或更高，保留文件和管道、复制封装、音频及 GIF 处理，编码器为 AAC、libmp3lame、libopus、FLAC、GIF。关闭 FFmpeg 网络、硬件加速、普通视频编码及播放器。Android 启用 zlib，Windows 缺少 PNG/APNG 解码。LAME、mpg123 属 LGPL 系列，Opus、dav1d 使用 BSD 类许可，另需核对 GCC 运行库例外和 winpthreads 声明。Android 解包依赖含 Apache Commons Compress、Commons IO、Jackson 和 XZ。历史 Beta 声明包未覆盖全部变化，公开分发前还需补齐精确版本的许可证、对应源码、重链接材料和依赖审查。

## Android 独立预览版

在准备好原生依赖后执行 `./gradlew.bat :androidApp:assembleDebug -Ppreview`。输出为 `androidApp/build/outputs/apk/debug/androidApp-debug.apk`。该配置使用调试签名和独立包名 `org.ravenmedia.android.preview2`，启用压缩并关闭应用调试。桌面显示「Levia 预览版 2」。它与原版的应用数据分开，不能覆盖正式版。后续覆盖预览版需要相同的签名证书。不得将此 APK 作为正式更新分发。

1.1.1-preview.1 云端构建使用 JDK 17、Gradle 9.6.0、SDK 37.0 和 Build Tools 36.0.0。因本地 AAR 归档未公开，在隔离构建目录中用以下输入替代两项文件依赖，正式构建配置保持不变。

- 从 [Next 固定提交](https://github.com/hussain-najeb/youtubedl-android-next/tree/ba0ca5e71bdfc5664311aeb0df11a9e70f7c53c2/main-lib) 将 main-lib 的 Kotlin 源码和 raw 资源并入 Android 主源码集。YoutubeDL.kt 导入 org.leviamedia.android.R 来引用同一份 ytdlp 资源。将上游 proguard-rules.pro 追加到构建目录的 levia-r8.pro。
- 取 [Levia 1.1.0](https://github.com/HTTm1saka/Levia/releases/tag/v1.1.0) 的 ARM64 APK（SHA-256 为 `3a043be6dbe4d608627cab31520a6b0ddc27d5b9647fbf6ceb15a44d8a70771f`）中 lib/arm64-v8a 下的七个非 AndroidX 运行库作为 jniLibs/arm64-v8a 输入。AndroidX 依赖由 Gradle 提供。应用代码、资源和清单重新编译。

### 1.1.1-preview.2

预览版 2 的 versionCode 为 26。保留正式版的包名、版本和签名配置。由于当前构建环境没有预览版 1 的调试私钥，本版使用新的调试证书和独立包名。两版可共存，登录状态、设置和任务记录各自独立。

云端构建使用与预览版 1 相同的 Next 提交，在单独的构建目录中按上述步骤编入 Kotlin 源文件、资源和混淆规则。七个非 AndroidX ARM64 原生库取自已发布的 [预览版 1 APK](https://raw.githubusercontent.com/HTTm1saka/Levia/refs/tags/android-arm64-1.1.1-preview.1/Levia-1.1.1-preview.1-arm64.apk)，输入 APK 的 SHA-256 为 `87ea5cca7fd00ab1990c96af4fc77d0465ae834df05c717d825cd0a032226643`。使用 JDK 17、Android SDK 37.0、Build Tools 36.0.0 执行 `bash gradlew -Ppreview :shared:jvmTest :androidApp:assembleDebug`。
