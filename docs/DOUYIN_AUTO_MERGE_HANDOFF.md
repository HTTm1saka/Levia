# Levia 抖音无水印视频与高码率音频自动合并交接

> **发布规则**　自 `v0.2.1` 起，后续只发正式版，不再发布 Beta。下文旧版本号仅供历史核对。详见[正式版发布规则](HANDOFF.md#正式版发布规则)。

> **后续 AI 分工**　构建、跑测试、打包等例行工作交给其他 AI 执行，主 AI 负责排查、开发和验收。详见[交接分工](HANDOFF.md#后续-ai-分工)。

2026-12-20 · 0.2.0-beta+14 · 工作区基线 `1c47904`

**源码已完成，ARM64 安装包已生成。安卓端完整合并尚未验收。** 按用户要求在源码完成后停止追加测试。当前更改留在工作区，未提交、未推送。请保留其他已有改动，包括此前已修改的 `docs/LEVIA_020_HANDOFF.md`。新增的 `LookupLog.kt` 和本文也需随源码交接。

> **2026-12-20 构建发布后注**：以上“当前更改留在工作区”、APK 21,625,672 字节 / `6B8E…`、Windows 未打包 MSI 等为交接时快照。构建验收时在交接源码上补了三处小修并重新构建了全部交付包；最终产物、验证与发布记录见文末“构建与发布”。Android 端完整合并仍未验收。

## 交付物

- 项目根目录为 `H:\codex\downloader\Raven-development-spec\Raven-spec`。
- 手机安装包为 `H:\codex\downloader\Levia-0.2.0-beta-douyin-auto-merge-arm64.apk`。包名 `org.ravenmedia.android`，arm64-v8a，compact debug，21,625,672 字节，沿用版本号 14。已检查签名、架构和包内引擎与源码一致。
- APK SHA-256 为 `6B8E5D34DAFB5DE80DDBBF9C21CC674205AB1F51CEE1C425FA83AF5F6AB9E022`。
- 最后一次构建为模拟器测试包，`androidApp/build/outputs/apk/debug` 下的文件不能当作手机交付包。Windows 端有源码更改，未打包 MSI。

## 用户操作和行为

新建普通抖音视频任务，保持「无水印优先」「最高画质」和自动选流。若同一播放标识的另一个无水印版本有更高码率的可用 AAC 音轨，确认页会提示下载两个版本。两份文件都要完整下载，会增加流量和临时空间。最终只输出一个文件。旧任务保留已选流，需重新粘贴链接建任务才能按新策略选源。

手动选流、指定画质上限、仅音频或缺少可靠码率时不自动跨版本合并。两个版本时间轴不匹配、已选版本丢失或第二音轨不再更优时，任务会失败并要求重选。第二份下载中断也会导致整个任务失败。未启用失败自动重试。作者内嵌文字和标记保留。

## 代码入口

1. `shared/src/main/engine/raven_engine.py` 处理移动公开分享页、受控 CDN 跳转和无水印播放版。解析每档最多读 64 KiB，按 MP4 视频采样条目判断实际尺寸。音轨通过 `mdhd` 时长和 `stsz` 样本字节计算平均码率，表不完整时尝试 `btrt` 平均值。无法可靠识别的候选不参与音轨替换。只在首次解析或未固定流的自动任务中探测。未绕过验证、签名或权限限制。
2. 共享层 `Media.kt`、`YtDlp.kt`、`Selection.kt` 传递播放分组、音频码率和时长。竖屏按短边计画质。只在同组无水印源间比较，时长差最多 80 ms。`Workspace.kt` 固定视频和音频两个流 ID，重新解析后仍按原顺序下载。相同分辨率但音频码率不同的候选可保留。
3. `Pipeline.kt`、`Ffmpeg.kt` 用 FFprobe 复查实际起点、时长、AAC 编码和码率。配对成功时映射第一份视频和第二份音频，执行 `-map 0:V:0 -c:v copy -map 1:a:0 -c:a copy`，不重新编码。按原有 MP4/MKV 规则封装并检查输出。时间戳校验不能证明音频内容逐样本一致。
4. `Strings.kt`、Android `MainActivity.kt`、Windows `Details.kt` 展示合并提示。此前的解析失败持久化和下载诊断参见 `LookupLog.kt`、`Diagnostics.kt`、`docs/SECURITY.md`。不要将 Cookie、真实分享链接、媒体直链和用户样本提交到仓库或 CI。

## 已验证与未验证

- 离线 Python 测试 35 项通过。共享 JVM、Android 主机与 Windows 抖音测试合计 48 项通过。另用 ARM64 包内 yt-dlp 运行抖音专项 14 项通过，与前述测试有重叠。
- 电脑端用授权样本确认公开源提供 1080×1920、30 fps、约 51 kbps AAC 和 720×1280、约 129 kbps AAC。两条音轨均约 5.687 秒。引擎按测试脚本指定的两个流 ID 下载成功，与此前两个样本逐字节一致。此前手工无损合并的参考文件是工作区根目录的 `Douyin-1080p-HQ-audio.mp4`，不是本版 App 自动输出的验收文件。
- Android 12 x86_64 模拟器在线双流测试多次在下载阶段出现 `TLS_EOF` 或 `TLS_ERROR`，有一次第二个来源已收到 HTTP 200 后仍中断。未完成自动合并和保存读回验证。早期单流模拟器通过不能代替此次验收。无 ARM64 真机测试结果。
- 已为 `androidApp/src/authorizedSmoke/kotlin/org/ravenmedia/android/AuthorizedSmoke.kt` 增加本地双文件回放，测试包编译通过，按用户要求未运行该回放。已关闭本次只读模拟器。测试代码不会打入手机交付包。

## 复现与后续验收

依赖准备见 `NATIVE_BUILD.md`。使用 JDK 17、Android SDK 37，在项目根目录运行。

```powershell
./.raven-dev/python/python.exe -B fixtures/test_engine.py
./gradlew.bat --offline :androidApp:assembleDebug -Pcompact :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test --tests "*DouyinTest*" --continue
./gradlew.bat --offline :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest -PauthorizedSmoke -PdeviceSuite -PemulatorTest
```

先在隔离模拟器安装 integration 和 androidTest 两个 APK。向测试应用私有 `files` 目录写入 `authorized-input`，离线使用合成链接 `https://www.douyin.com/video/123`。将授权的 1080p 低码率音轨文件、720p 高码率音轨文件分别放为 `high.mp4`、`low.mp4`。测试会移动并清理输入，只提供副本。以下命令仅用于该隔离测试包。

```powershell
adb shell am instrument -w -e replayPair true -e expectPair true -e class 'org.ravenmedia.android.AuthorizedSmoke#douyinVideo' org.ravenmedia.android.integration.test/androidx.test.runner.AndroidJUnitRunner
adb shell run-as org.ravenmedia.android.integration cat files/authorized-result
```

预期为 `COMPLETED`、两个流、1080×1920、AAC 超过 120 kbps、171 帧、约 5.7 秒。离线通过后，再去掉 `replayPair` 并换成同一授权作品的短链做在线检查。若再次失败，保留脱敏的阶段、请求顺序和 TLS 详情，分别检查握手与响应体传输。不要关闭 TLS 验证或内网保护。最后用手机交付包新建任务实测。

## 2026-12-20 构建与发布（用户明确授权）

用户要求按本文完成构建并发布到 GitHub。构建验收时在交接源码上补了三处小修，并重新构建了全部交付包：

- `Pipeline.kt`：双流抖音任务按已固定的两个流 ID 判定为配对，不再取决于下载后第一份是否仍有音轨。第一份文件丢失 AAC 音轨时现在以 `SELECTION` 失败要求重选，不再落入未校验的双输入复制分支。
- Windows 诊断页新增「详细请求日志」开关，与此前仅 Android 可用的入口对齐。
- `Diagnostics.kt`：请求原因白名单纳入 `FailureCode` 名称，`SELECTION` 等被拦截请求行不再在 App 端被静默丢弃；匿名分享页 `playwm` → `play` 播放分组的水印口径同步到 `MEDIA_PROCESSING.md`、`DOWNLOAD_ENGINE.md`。
- 未新增自动化测试（按此前要求停止追加测试）。`render(copyPair = true)` 的真实合并路径仍未被自动化测试直接执行，见“仍未验证”。

### 最终产物

| 平台 | 文件 | 大小（字节） | SHA-256 |
|---|---|---|---|
| Android 12+ ARM64 | `Levia-0.2.0-beta.douyin-auto-merge-arm64-debug.apk` | 21,625,948 | `46DB3664FEFDD48F0A6709C478964C224F9856D3A2C80233BB49F523563A2FB7` |
| Windows 10 22H2+ x64 | `Levia-0.2.0-beta.douyin-auto-merge-windows-x64.msi` | 121,758,719 | `A6A4A1ACC19BDFFFB216CD79D0AA6A6C18FBF783F5E8D7CEE7F354558E2F6C1E` |

- 本机位于 `build/levia-douyin-beta1/release/`（另有 `SHA256SUMS.txt`）；工作区根目录 `H:\codex\downloader\` 各留一份。
- APK：包名 `org.ravenmedia.android`，versionCode 14，versionName `0.2.0-beta`，仅 arm64-v8a，minSdk 31；apksigner v2 通过，沿用证书 SHA-256 `11631A4EC874076B45CE08DBD425C5B838FC6A4A2EB64000378D03D2D3CDBE56`；包内 `assets/raven_engine.py` 与源码一致（`90F11AA3…A9EB`）。
- MSI：ProductVersion 0.2.0、ProductName Levia、UpgradeCode `{1EC6ECA3-8140-3336-95D5-459DF2AC0A10}`（与 0.1.0 一致）、ProductCode `{9352F505-DCDD-371A-A64C-0D655B8BDFD7}`；解包后 `Levia.cfg` 含 `-Dlevia.version=0.2.0-beta`，jar 内 `raven_engine.py` 与源码一致，`Levia.exe` 与可分发目录一致。
- 相比交接快照（APK 21,625,672 字节 / `6B8E…`），APK 增加 276 字节；MSI 为本次新打包产物，较 0.2.0-beta 的 121,730,048 字节增加 28,671 字节。

### 本次构建验收（全部实际运行）

| 项 | 结果 |
|---|---|
| `.raven-dev/python/python.exe -B fixtures/test_engine.py` | 35/35 通过 |
| 用 ARM64 包内 yt-dlp 2026.11.04.232659 运行抖音专项 | 14/14 通过 |
| `./gradlew.bat --offline :shared:jvmTest :shared:testAndroidHostTest :windowsApp:test` | 31 + 15 + 12 全部通过（0 失败 0 跳过） |
| `./gradlew.bat --offline :androidApp:assembleDebug :androidApp:lintDebug -Pcompact` | 成功；lint 0 错误、22 警告 |
| `./gradlew.bat --offline :windowsApp:createDistributable :windowsApp:packageMsi -PleviaOutputBase=levia-douyin-beta1` | 成功 |
| `scripts/Test-Windows.ps1 -AppRoot windowsApp/build/levia-douyin-beta1/main/app` | Python/FFprobe/FFmpeg/Node 可用，Levia 启动并正常退出 |

日志位于 `build/levia-douyin-beta1/`（`android-build-after-fixes.log`、`android-lint.log`、`tests-after-fixes.log`、`windows-build-after-fixes.log`、`windows-smoke-after-fixes.log`、`python-arm64-ytdlp-douyin.log` 等）。

### 仍未验证（与交接相比未变）

- Android 端完整自动合并仍未验收：API 31 模拟器在线双流在下载阶段 TLS 失败，未完成合并与保存读回；本地双文件回放未运行；没有 ARM64 真机结果。自动化测试未直接执行 `render(copyPair = true)`。
- 固定流（含自动合并对）的下载阶段不重新探测档位元数据，`{resolution}` 等依赖流元数据的自定义模板可能回退为 `{download_date}`；默认 `{download_date}` 不受影响。
- 其余未验证项保持上文所述。

### 发布记录

- 提交 `12310d1e6c28ad4f8a0e65bf2208fa048861a7ce`（29 文件，+1004/−70）已推送至 `origin/main`。
- 标签 `v0.2.0-beta.douyin-auto-merge` 指向上述提交；采用与 `v0.1.0-beta.lean` 相同的描述式后缀，应用内版本仍为 `0.2.0-beta`（versionCode 14），未改版本号。
- Release（`draft=false`、`prerelease=false`，沿用上一轮 Beta 发布标记为正式版的口径；标签含 beta，关于页更新检查仍会过滤）：https://github.com/HTTm1saka/Levia/releases/tag/v0.2.0-beta.douyin-auto-merge
- 资产：`Levia-0.2.0-beta.douyin-auto-merge-arm64-debug.apk`（21,625,948 字节，SHA-256 `46DB3664FEFDD48F0A6709C478964C224F9856D3A2C80233BB49F523563A2FB7`）、`Levia-0.2.0-beta.douyin-auto-merge-windows-x64.msi`（121,758,719 字节，SHA-256 `A6A4A1ACC19BDFFFB216CD79D0AA6A6C18FBF783F5E8D7CEE7F354558E2F6C1E`）、`SHA256SUMS.txt`。
- 已通过公开下载地址回下载两份安装包并核对大小、SHA-256 与 GitHub API 摘要一致；Release 为当前 Latest。
- 发布后追加本记录（不移动标签）：`origin/main` 随后包含这条发布记录提交。
