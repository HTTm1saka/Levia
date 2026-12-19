# 发布、构建与许可证

首发公开版本 1.0.0，全部已确认范围完成后统一发布。内部 CI 构建可按提交生成临时产物，但不发布公开阶段版本。正式渠道 GitHub Releases，不首发应用商店。实际创建仓库、公开推送、发布需要明确授权。

## 发布产物
- Windows x64 安装版（MSI 或 EXE，待打包验证）、ZIP 便携版，包含必要 JVM/原生运行时或安全安装流程，支持 Windows 10 22H2 与更新系统；便携数据目录行为在文档说明。
- Android arm64-v8a 签名 APK，minSdk31。正式签名密钥安全保管、备份并维持升级一致；不把密钥提交 Git。
- SHA-256 校验清单、版本和更新日志（中英）、安装/使用/构建文档、源代码及对应构建脚本、第三方许可与来源清单（按实际许可证提供必要对应源码/重链接或其他材料）。Windows 签名方式待定，未签名可能出现 SmartScreen 警告；不建议关闭系统防护。

## CI/CD
固定 Gradle Wrapper、JDK、Kotlin、AGP、Compose、SDK/NDK（若用）、依赖锁及组件清单，记录构建来源与版本。建议 jobs：validate -> shared tests -> Windows build/tests -> Android build/tests -> package -> license/security checks -> checksum -> manual approved publish。最小权限 token、受控签名 secrets、固定可信 actions 版本；PR 来自 fork 时不暴露密钥。发布仅从受保护 tag 或人工确认的工作流执行；失败不覆盖既有 release。

## 合规
Raven GPL-3.0，LICENSE 提供完整文本；实际代码采用一致的 SPDX 标识（GPL-3.0-only 为当前实施解释，若需 or-later 先确认兼容性）。复用 Seal 源码须保留许可、版权与修改说明，不使用 Seal 名称、图标作为本项目品牌。审查 youtubedl-android、yt-dlp 实际构建、FFmpeg 编译选项、编码器、Python/JS runtime、Kotlin、Compose、微软 SDK/控件及运行时的具体分发许可。GPL-3.0 不自动解决所有第三方许可兼容问题；遇到不兼容组件必须替换、调整集成方式或获得许可，不伪造兼容结论。见 THIRD_PARTY_NOTICES。

首发前检查 Raven 商标/同名项目与包名冲突；`io.github.misaka.raven` 只是早期候选，不假定 GitHub owner 已验证。中文名渡鸦、最终图标、仓库 owner、Android applicationId、签名方式及安装包格式待确认/技术验证。
