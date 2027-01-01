# Levia 1.1.3 发布交接

**当前状态：已发布，发布后核验已完成，README 核验说明、既有流程规范与本交接文档均已提交并推送（2027-01-01）。** GitHub 已将 [v1.1.3](https://github.com/HTTm1saka/Levia/releases/tag/v1.1.3) 标为 Latest 正式版，标签仍指向发布提交 [fb539c6](https://github.com/HTTm1saka/Levia/commit/fb539c697a70b9be66bcf38c9cabc68b4d224783)。本轮先补完发布后核验，随后按用户要求在中英文 README 增加发布后核验说明，提交为 [0bd73e7](https://github.com/HTTm1saka/Levia/commit/0bd73e7d81edfe5ea117cd0e21346db953934a97) 并经用户明确授权推送到远端 `main`；最后按用户“都提交”的要求，把原有 `AGENTS.md` 本地变更与本交接文档一并提交推送。未重新发布，未修改源码或安装包，远端 `main` 相对 v1.1.3 只新增文档与交接记录提交。

## 发布后核验（2027-01-01 恢复并完成）

DSH 的两项核验任务均退出码 0。主 AI 已核对原始日志、实际文件和公开响应，结果为 **PASS**。原先 `build/release-113/downloaded/` 中 35,807,232 字节的残缺 MSI 仅作为暂停时的证据保留，未用于本轮核验；全新回下载位于 `build/release-113-resume-network/downloads/`。

1. **回下载与哈希通过。** 新下载三个公开附件均为 HTTP 200：Windows x64 MSI 为 113,361,638 字节，SHA-256 `2f8e3500403b8e1e571d18e07eed96c9a998ec54c686fde5b039bea6d0a13d34`；Android ARM64 APK 为 21,714,181 字节，SHA-256 `35727dc743548a348bcd9a04a492d7408fe1b96d128acb06a120f95b77313962`；校验清单为 182 字节，SHA-256 `0c88de6585b3cd0f68ea5be71320b6ce7ae751e915dda69e8a13d7060f2bf539`。新下载件的实测字节数和哈希，与清单中对应值、实时 GitHub API `size`/`digest`、`build/release-113/public/` 本地产物均一致。详见 `build/release-113-resume-network/verification.log`。
2. **回下载 APK 验签通过。** 用 Android SDK Build Tools 36.0.0 的 `apksigner verify --verbose --print-certs` 检查回下载的 APK 和 1.1.2 正式 APK，均退出码 0、结果为 `Verifies`。两者只有一个签名者，DN 均为 `CN=Levia`，证书 SHA-256 均为 `936a5f377b5b6db3c800b3b548035589b1abd58c17374be5c3d09922d60c83a3`，均使用 v3 正式证书。`aapt dump badging` 确认回下载件为 `versionCode=27`、`versionName=1.1.3`。详见 `apksigner-downloaded.log`、`apksigner-1.1.2.log`、`signature-summary.log`。
3. **双端更新检测通过。** 使用本次实时 GitHub releases 数据（20 条 release，`releases.json` SHA-256 `a066be99f3c3774237e173d4ece4cc29dd5277bc8ce88283098b83d9b0dbc7b8`）和真实客户端 JAR，分别以 `windowsApp/build/levia-112-stable/main/app/Levia/app` 与 `levia-113-stable/main/app/Levia/app` 建立旧、新两套类路径；日志记录了各自 `shared-jvm` JAR 的哈希及 `Releases`/`ReleaseResult` 的实际加载来源。两套客户端在 Android、Windows 下对 1.1.2 均返回 `NEW_VERSION` / `v1.1.3`，并指向对应平台的安装包 URL；对 1.1.3 均返回 `CURRENT` / `v1.1.3`，共 8/8 条通过。详见 `build/release-113-resume-network/update-check.log` 与 `VerifyUpdateLive.java`。
4. **默认分支 README 线上核对通过。** DSH 从 GitHub 实际确认默认分支为 `main`，核对时提交为 `fb539c697a70b9be66bcf38c9cabc68b4d224783`，与当时的本地 HEAD、v1.1.3 发布提交一致。Contents API 解码正文及 raw.githubusercontent.com 的默认分支/提交抓取均为 Markdown 正文（HTTP 200、`text/plain; charset=utf-8`），不是 JSON 包装或错误页，且与发布提交及核验当时的本地工作区逐字节一致：`README.md` 10,407 字节，SHA-256 `1e2b6811ba375203b68b7458c25c317633d5823d295f497f10d85253a4ea16ad`；`README.en.md` 11,660 字节，SHA-256 `34137f7d51b6a08622854473edd92ef230b5748babc6249ceca27f15ebb03ddb`。两份线上 README 的版本、版本码 27、Android 正式证书签名说明、Windows MSI 未签名提示、升级及更新说明、APK/MSI/校验清单/发行说明链接均正确且中英文一致，无 1.1.2 或版本码 26 残留；内容检查 69/69 项通过。四个去重公开链接均以 HEAD 返回最终 HTTP 200，三个附件最终响应的文件名、长度及 API digest 匹配，链接检查 10/10 项通过。详见 `build/release-113-resume-readmes/online-summary.md`、`verification.log`、`link-check.log`。以上为发布提交版本的核对记录；核验后的 README 增补已另行提交并推送，见“工作区”。

备注：未认证 GitHub API 在核验中曾返回短时 403 限流；重试后的最终证据均来自 HTTP 200 的实时响应，失败尝试原样保留。完整实际命令、响应头、下载状态、哈希、JAR 来源和逐项结果见上述摘要目录。

## 已修复的范围

- **抖音混合图集**。原失败发生在详细日志断言。首张图片已保存并通过内容校验，但脱敏 HTTP 记录偶发为空。离线夹具将首张图片的请求时间提前到接收时间之后约 250 ms，旧代码复现第 1 项记录为空、第 3 和 4 项均正常。修复位于共享层 YtDlp.kt 的 TraceClock。每次引擎运行独立处理 1–1000 ms 的正时差，后续证据复用校正时间。保留既有日志脱敏、历史过滤、条数限制和文件验证。原始复现摘要在 `build/album-red/status.txt`。未用真实用户链接做联网验证。
- **Windows 启动**。Win32 快速输入窗口接收链接和操作，Compose 主窗口就绪后接管。再次启动可恢复已运行的窗口。构建条件与实现详见 [ADR 0012](adr/0012-windows-startup.md)。**完整主窗口冷启动仍未达到 0.5 秒**。正式分发包在本机用独立 LOCALAPPDATA 测得如下结果，单位为毫秒。

| 轮次 | 可输入 | 完整窗口显示 | 恢复最小化窗口 |
| --- | ---: | ---: | ---: |
| 1 | 533 | 2999 | 231 |
| 2 | 344 | 2617 | 248 |
| 3 | 369 | 2923 | 414 |

## 构建与验证

- 运行环境为 Windows x64、JDK 17。Python 离线测试 43 项通过。共享 JVM、Android 主机、Windows 测试、Android 发布版 lint、双端构建和 Windows 启动退出检查通过。混合图集修复后又连续复测 5 轮通过，日志在 `build/release-113/douyin-round1.log` 至 `douyin-round5.log`。
- Android 1.1.3，版本码 27，沿用正式证书。Windows MSI 未签名，升级码与 1.0.0 一致，MSI 解包后的 QuickEntry.dll 与分发目录一致。本轮未在 Android 真机或现有 Windows 安装上执行覆盖升级。
- 本地发布附件在 `build/release-113/public/`。构建、签名核验、启动与校验结果分别见同级上层目录的 `gradle.log`、`verify.log`、`startup.log`、`smoke.log`。以下为发布时校验值。

```text
35727dc743548a348bcd9a04a492d7408fe1b96d128acb06a120f95b77313962  Levia-1.1.3-arm64.apk
2f8e3500403b8e1e571d18e07eed96c9a998ec54c686fde5b039bea6d0a13d34  Levia-1.1.3-windows-x64.msi
```

## 工作区

仓库位于 `H:\codex\downloader\Raven-development-spec\Raven-spec`。原有 `AGENTS.md` 本地变更未纳入 v1.1.3 发布提交，本轮未改其内容；它新增了 DSH 在发布提交前同步更新中英文 README、发布后核对默认分支的职责。按用户最后“都提交”的要求，该 `AGENTS.md` 变更与本交接文档已一并提交并推送到 `origin/main`，不再只留在本地。核验后按用户后续要求，仅在 `README.md` 和 `README.en.md` 的“本次更新”/“What's new”段后各加入一段“发布后核验”/“Post-release verification”，沿用原粗体标签体例并保持双语一致，概括本轮实测的公开件哈希、APK 正式证书验签与 1.1.2 客户端更新检测结果；未改其他文案。两份 README 的增补已提交为 `0bd73e7d81edfe5ea117cd0e21346db953934a97`（提交信息 `Document Levia 1.1.3 post-release verification`，只含这两个文件），并按用户后续明确授权推送到 `origin/main`。推送后再次抓取确认远端 `main` 与本地 HEAD 一致；GitHub raw `main` 两份正文与本地逐字节一致，含新增段，SHA-256 分别为 `README.md` `3289035aea19350a7fe2ef7c4d5f87c7c8a63025cad31275b6da0d5c0952dc69`、`README.en.md` `5f9226bcee13cf5dca8cb6609de60770bc2ea43cb6b08aec0f992e6c55ec98fc`。推送只更新文档，GitHub Release 资产、标签、源码和安装包未改动。新增核验日志、下载件与推送后复核记录位于被 Git 忽略的 `build/release-113-resume-network/`、`build/release-113-resume-readmes/`，未提交进 Git。发布后核验与文档推送均已完成，无待恢复进程；后续按本文件与 [HANDOFF.md](HANDOFF.md) 的执行分工继续。
