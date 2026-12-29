# GIF 体积控制验证

## 可重复的离线样本

需要支持 lavfi、libx264 的完整 FFmpeg 来生成测试视频。应用内精简版不负责生成样本。下列命令使用 Linux 主机的 FFmpeg 和 FFprobe，无需网络媒体。将 Kotlin 2.4.21 编译器、标准库、序列化插件、kotlin-test-junit、JUnit 4、Hamcrest、项目锁定的协程和序列化 JVM 依赖放入测试类路径 CP。SERIALIZATION_PLUGIN 为序列化编译器插件的 jar 路径。

```bash
samples=$(bash fixtures/gif_samples.sh)
classes=$(mktemp -d)
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -classpath "$CP" -Xplugin="$SERIALIZATION_PLUGIN" \
  -jvm-target 17 -d "$classes" fixtures/GifIntegration.kt \
  $(find shared/src/{commonMain,jvmAndAndroidMain,commonTest,jvmTest} -name '*.kt')
java -cp "$classes:$CP" -Dgif.samples="$samples" \
  -Dgif.ffmpeg="$(command -v ffmpeg)" -Dgif.ffprobe="$(command -v ffprobe)" \
  org.junit.runner.JUnitCore org.leviamedia.local.GifIntegration org.leviamedia.core.GifPlanTest
```

测试表在内存中保存真实任务 JSON，重新创建队列时重新反序列化。模拟发布器只写测试目录，下载器不可用，因此成功重试可以验证缓存复用。取消测试在第二次编码前抛出取消异常。真实子进程取消、平台持久化与存储仍需单独验证。

## 设计约束

- 复用两端原有一次只处理一个媒体任务的许可，整轮优化只获取一次。Windows 也服从该限制。
- 按全片计数和视频轨时长计算源平均帧率。若标称帧率与计数明显不符且需要降帧，采用可变帧率输出和时间基量化。未指定降帧时保留源时间戳。显示的 FPS 是编码参数。
- 限制只对 GIF 编码路径生效。每个任务保存独立设置和报告。没有引入新的运行时依赖。

## 1.1.1-preview.2

- 在预览版 1 代码上集成 GIF 体积控制。JDK 17 和 Gradle 9.6.0 运行 `:shared:jvmTest`，49 项通过，无失败、错误或跳过。使用打包的 yt-dlp 执行 `python3 -B fixtures/test_engine.py`，本地监听测试关闭环境代理，43 项通过。
- 使用本次 Gradle 编译的 JVM 共享模块与 Linux FFmpeg/FFprobe 7.1.5 运行 GifIntegration，4 项通过。覆盖静态背景、快速运动、竖屏、小尺寸低帧率、可变帧率、100 FPS 和高噪声样本。覆盖两轮间取消、并发任务模拟写入失败、超限后重建队列和修改限制重试。
- 快速运动样本在 1 MB 限制下依次产生 4,800,142、1,337,017、994,732、1,135,071 和 1,028,326 字节。系统保留第 3 次的合格结果。高噪声样本降至最低档仍超限，保留源后改为 5 MB 重试成功。
- 尚未在手机上验证安装、实际下载、系统存储、应用重启和运行中终止子进程。Windows 未在本次 Android 预览发布中打包。
