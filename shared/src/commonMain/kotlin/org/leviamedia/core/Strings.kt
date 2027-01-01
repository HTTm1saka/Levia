// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

enum class Label(val en: String, val zh: String) {
    GIF_DEFAULT("GIF defaults", "GIF 默认设置"), GIF_LIMIT("GIF size limit", "GIF 文件大小限制"),
    GIF_NONE("Unlimited", "不限制"), GIF_CUSTOM("Custom", "自定义"),
    GIF_BALANCE("Balanced", "均衡"), GIF_CLARITY("Clarity first", "清晰优先"), GIF_MOTION("Motion first", "流畅优先"),
    GIF_WIDTH("Reduce width first", "先降宽度"), GIF_RATE("Reduce FPS first", "先降帧率"),
    GIF_COLORS("Palette limit", "调色板上限"), GIF_SOURCE("Source", "跟随源"),
    GIF_RETRY("Change limit and retry", "修改限制并重试"),
    GIF_HINT("Width, FPS and colors may decrease to meet the limit. 1 MB = 1,000,000 bytes.",
        "为满足大小限制，实际宽度、帧率和颜色数可能降低。1 MB = 1,000,000 字节。"),
    GIF_INVALID("Enter integers in range. Clear width or FPS to follow source. Invalid edits are not saved.",
        "请输入范围内的整数。宽度或帧率留空即跟随源。无效修改不会保存。"),
    DOUYIN("Douyin", "抖音"), CLEAN_SOURCE("No watermark", "无水印"), MARKED("Watermarked", "有水印"),
    MARK_UNKNOWN("Watermark unknown", "水印状态未知"), PREFER_CLEAN("Prefer unwatermarked", "无水印优先"),
    BROWSER_SOURCE("Browser playback · watermark unverified", "浏览器播放版 · 水印未确认"),
    NO_CLEAN("No confirmed unwatermarked source", "未找到明确无水印的版本"),
    IMAGE_ITEM("Image", "图片"), VIDEO_ITEM("Video", "视频"), MISSING_ITEM("Unavailable", "不可用"),
    SWITCH_PARSER("Switch parser", "切换解析方式"), USE_COOKIE("Use imported Cookie", "使用已导入的 Cookie"),
    ALBUM_RULE("Albums use a dated folder and original item numbers.", "图集按日期创建目录，保留原始序号。"),
    DATE_NAME("Date", "日期"), TITLE_NAME("Title", "标题"), TEMPLATE_NAME("Template", "模板"),
    TEMPLATE_HINT("Use only the fields shown. Missing values use the creation date.", "只支持下列字段，缺失值将使用创建日期。"),
    COOKIE_ERROR("Could not import or change Cookie. Check the file, domain and expiry.", "无法导入或修改 Cookie，请检查文件、域名和有效期。"),
    IMPORT_FILE("Import cookies.txt", "导入 cookies.txt"), NO_COOKIE("No Cookie imported", "未导入 Cookie"),
    COOKIE_DATE("Cookie updated", "Cookie 更新时间"), COOKIE_REMOVE("Delete Cookie", "删除 Cookie"),
    COOKIE_HINT("Paste Cookie header value", "粘贴 Cookie 请求头值"),
    BILI_COOKIE_HINT("Paste SESSDATA value or Cookie", "粘贴 SESSDATA 值或 Cookie"),
    BILI_LOGIN("Sign in to Bilibili", "网页登录 B 站"),
    BILI_RELOGIN("Sign in again", "重新登录 B 站"),
    BILI_LOGIN_NOTE("Sign in on Bilibili’s page, then tap Save. Levia verifies and encrypts only the session Cookie (SESSDATA) on this device.",
        "在 B 站官方页面登录后点「保存」。Levia 会验证登录状态，仅在本机加密保存登录凭据（SESSDATA）。"),
    BILI_LOGIN_SAVE("Save", "保存"),
    BILI_TERMS_OPEN("Open in browser", "在浏览器中查看"),
    BILI_LOGIN_USE("Save and use for this video", "保存并用于本次解析"),
    BILI_LOGIN_READY("Session saved on this device", "已在本机保存登录凭据"),
    BILI_LOGIN_REMOVE("Remove local session", "清除本机登录凭据"),
    BILI_LOGIN_MISSING("No valid session yet. Finish signing in, then try again.", "暂未检测到有效登录，请在网页完成登录后再点保存。"),
    BILI_LOGIN_FAILED("Could not verify your session. Check your connection and try again.", "暂时无法验证登录，请检查网络后重试。"),
    BILI_LOGIN_PAGE_ERROR("Could not open the login page. Check your network and Android System WebView, or import a Cookie manually.",
        "无法打开登录页，请检查网络和 Android 系统 WebView，也可手动导入 Cookie。"),
    BILI_LOGIN_SAVE_FAILED("Could not save the session on this device.", "无法在本机保存登录凭据。"),
    BILI_GUIDE("How to import", "导入教程"),
    BILI_GUIDE_TITLE("Import a Bilibili Cookie", "如何导入 B 站 Cookie"),
    BILI_GUIDE_CLOSE("Got it", "知道了"),
    BILI_GUIDE_PRIVACY("SESSDATA gives access to your session. Use only your own account. Never share the value or a screenshot.",
        "SESSDATA 是登录凭据。只使用自己的账号，别把这个值或包含它的截图发给他人。"),
    BILI_COOKIE_NOTE("Only SESSDATA is saved, encrypted on this device. Choose Cookie in download settings to access the quality available to your account.",
        "仅在本机加密保存 SESSDATA。导入后可在下载设置中选择使用 Cookie，画质取决于账号权限。"),
    BILI_COOKIE_DEFAULT("Use Cookie by default for Bilibili", "B 站默认使用 Cookie"),
    ANONYMOUS("Anonymous", "匿名"),
    BILI_COOKIE_BEST("Cookie · Best quality", "Cookie · 最高画质"),
    ABOUT("About Levia", "关于 Levia"), UPDATES("Check for updates", "检查更新"),
    ABOUT_UPDATES("About & updates", "关于与更新"),
    ENGINE_PROBE("Could not read the bundled yt-dlp version", "无法读取内置 yt-dlp 版本"),
    RETRY_AT("Retry after", "可重试时间"),
    CACHED_RELEASE("Last known release", "上次查到的正式版"),
    BROWSER_LATEST("View latest release in browser", "在浏览器查看最新正式版"),
    AUTO_APP("Check for Levia updates daily", "每天检查 Levia 更新"),
    AUTO_ENGINE("Auto-update yt-dlp daily", "每天自动更新 yt-dlp"),
    ENGINE_CHECK("Update yt-dlp now", "立即更新 yt-dlp"),
    ENGINE_RESET("Restore bundled version and turn off auto-update", "恢复内置版本并关闭组件自动更新"),
    ENGINE_FAILED("Update failed validation. Using the previous engine.", "更新校验或试运行失败，继续使用原组件"),
    ENGINE_DONE("Updated for new tasks", "已更新，新任务生效"),
    ENGINE_BUNDLED("Python, JS runtime and FFmpeg / FFprobe update with Levia", "Python、JS 运行时和 FFmpeg / FFprobe 随应用更新"),
    UPDATE_SAVE_FAILED("Could not save update settings", "无法保存更新设置"),
    RELEASES("All releases", "发布列表"), LATEST("Latest stable version", "最新正式版本"),
    LOOKING("Checking…", "正在检查…"), NEW_VERSION("Update available", "发现更新"),
    CURRENT("Up to date", "已是最新"), NO_STABLE("No stable releases", "暂无正式版"),
    UPDATE_NETWORK("Network error or timeout", "网络错误或超时"), RATE_LIMIT("Rate limited", "请求受限"),
    API_ERROR("Release API error", "发布接口错误"), COMPARE_ERROR("Cannot compare versions", "无法比较版本"),
    FULL_NOTES("Show full notes", "展开全文"), RELEASE_PAGE("Open release", "打开正式版页面"),
    INSTALLER("Open download in browser", "在浏览器中下载"),
    DOWNLOAD("Download", "下载"), DOWNLOAD_SETTINGS("Download settings", "下载设置"), QUALITY("Quality", "画质"),
    ARTWORK("Video cover", "视频封面"), EXPAND("Expand", "展开"), COLLAPSE("Collapse", "收起"),
    HOME("Home", "首页"), TASKS("Downloads", "下载"), HISTORY("History", "历史"),
    PRIVACY("Local diagnostics", "本地诊断"), ERRORS("Errors only", "仅错误"), ALL_EVENTS("All stages", "全部阶段"),
    EXPORT_LOG("Export log", "导出日志"), SAVE_LOG("Save as TXT", "保存为 TXT"),
    LOG_PREVIEW("Log preview", "日志预览"), CLOSE_LOG("Close", "关闭"),
    LOG_NOTICE("Only the preview is exported. Credentials and query values are excluded.", "仅导出预览内容，不含凭据和查询参数值。"),
    LOG_TRACE("Detailed request log", "详细请求日志"),
    LOG_TRACE_INFO("Record up to 64 requests per task, including domains and masked paths. Turns off when the app process exits.", "每个任务最多记录 64 次请求，包含域名和脱敏路径。应用进程结束后自动关闭。"),
    LOG_ADDRESSES("Include masked request URLs", "附加脱敏请求地址"),
    LOG_TRACE_RETRY("Retry with request log", "记录详细请求并重试"),
    LOG_LOCAL_IP("Include current device and proxy IPs", "附加当前本机和代理 IP"),
    LOG_IP_FAILED("Could not read local IPs. Uncheck to export without them.", "无法读取本机 IP，可取消勾选后导出。"),
    LOG_SAVED("Log saved", "日志已保存"), LOG_COPIED("Log copied", "日志已复制"),
    LOG_SAVE_FAILED("Could not save the log. Choose a new file or folder.", "日志保存失败，请更换文件名或保存位置。"),
    LOG_SAVING("Saving…", "正在保存…"),
    REPORT("Preview recent events", "预览最近记录"), COPY("Copy preview", "复制预览"),
    NO_EVENTS("No matching events", "暂无匹配记录"), CLEAR_LOGS("Clear local events", "清除本地日志"),
    LOG_POLICY("Up to 64 lookup failures and 64 events per task. Older events are pruned after 14 days on startup. Nothing is uploaded.", "解析失败最多 64 条，每项任务另存最多 64 条，启动时清理 14 天前的事件。不会自动上传。"),
    CHECK("Verify files", "校验文件"), VERIFIED("Files verified", "文件校验通过"),
    SIZE_ONLY("Size matches. No saved checksum.", "文件大小一致，旧记录无校验值。"),
    MISSING("File missing or inaccessible", "文件缺失或无法读取"), CHANGED("File changed", "文件已改变"),
    CHECKING("Verifying files…", "正在校验文件…"),
    EXIT("Exit", "退出"), TRAY("Keep running in the notification area on close", "关闭窗口后在托盘继续运行"),
    COMPLETION("Notify when tasks finish", "任务完成时通知"),
    INTERRUPT("Exiting will stop active tasks. Resume them manually next time. Exit?", "退出将中断当前任务，下次启动后可手动继续。确定退出？"),
    SETTINGS("Settings", "设置"), MENU("Navigation", "导航"), PASTE("Paste", "粘贴"),
    QUICK("Quick download", "快速下载"), DETAILS("Configure", "详细配置"), ADD("Download", "开始下载"),
    LINK("Paste links or shared text", "粘贴链接或分享文字"), RECENT("Recent downloads", "最近下载"),
    EMPTY("No downloads yet", "暂无下载任务"), OPEN("Open", "打开"), FOLDER("Show in folder", "打开所在目录"),
    REMOVE("Remove record", "移除记录"), PAUSE("Pause", "暂停"), RESUME("Resume", "继续"),
    RETRY("Retry", "重试"), CANCEL("Cancel", "取消"), CLEAR("Clear", "清空"),
    BEST("Best", "最高画质"), BALANCED("Up to 1080p", "最高 1080p"), COMPACT("Up to 720p", "最高 720p"),
    DATA_SAVER("Up to 480p", "最高 480p"), AUDIO("Audio only", "仅音频"), ASK("Ask", "询问"),
    PRESETS("Site presets", "网站预设"), FILE_NAME("Filename template", "文件名模板"),
    ADVANCED("Advanced options", "高级参数"), APPLY("Apply", "应用"),
    OPTIONS_ERROR("Invalid or conflicting option", "参数无效或冲突"),
    AUTO("Automatic", "自动"), STREAM("Media stream", "媒体流"),
    GIF("Animated GIF", "GIF 动图"), CHOOSE("Choose media", "选择媒体"),
    UNKNOWN("Media type unknown. Choose GIF for an animation.", "媒体类型未知。如需动图，请选择 GIF。"),
    CONFIRM_MIXED("Download full video", "确认下载完整视频"),
    REDOWNLOAD("Choose format and download again", "选择格式并重新下载"),
    SUBTITLES("Separate subtitle file", "独立字幕文件"), OFF("Off", "关闭"),
    NO_SUBS("No supported subtitle files available", "暂无可用的独立字幕文件"),
    AUDIO_SETTINGS("Audio encoding settings", "音频编码设置"),
    AUDIO_NOTE("Bitrates apply only when encoding. FLAC compression affects size and speed, not quality.",
        "码率仅用于需要编码的音轨。FLAC 压缩等级影响体积和速度，不提升音质。"),
    DYNAMIC("Dynamic color", "系统动态取色"), DARK("Dark", "深色"), LIGHT("Light", "浅色"),
    SYSTEM("System", "跟随系统"), LANGUAGE("Language", "语言"), APPEARANCE("Appearance", "外观"),
    LOCATION("Save to", "保存目录"), MOTION("Reduce motion", "减少动效"), ERROR("Operation failed", "操作失败"),
    CHOOSE_ONE("Configure one link at a time.", "请逐条配置链接。"),
    SIZE("Width in pixels", "宽度（像素）"), FPS("Frames per second", "帧率"),
    KEEP("Keep source", "保留源文件"), GROUP("Select an item", "选择条目"), BACK("Back", "返回"),
    SELECT_PAGE("Select page", "全选本页"), CLEAR_PAGE("Deselect page", "取消本页全选"),
    SELECT_ALL("Select all", "全选"), CLEAR_ALL("Deselect all", "取消全选"), SELECTED("Download selected", "下载所选"),
    NEXT("Next page", "下一页"), PREVIOUS("Previous page", "上一页"),
    PREVIEW("Output", "输出格式"), SHARE("Share", "分享"), LIMIT("First 50 entries", "仅显示前 50 项"),
    USE_DEFAULTS("Download when ready", "解析完成后按默认设置下载"),
    REVOKE_DEFAULTS("Cancel automatic download", "撤销自动下载"),
    SERVICE("Download progress", "下载进度"), ACTIVE("Download in progress", "正在处理下载任务"),
    NOTIFY("Allow notifications to follow background downloads.", "允许通知后可查看后台下载进度。")
}

class Strings(private val chinese: Boolean) {
    fun gifStatus(state: TaskState): String? {
        val report = state.gifReport ?: return null
        val target = state.spec.options.gif.sizeLimitMb ?: return null
        val p = report.params
        val encoding = state.stage == Stage.CONVERTING && report.bytes == null
        val count = report.sizes.size + if (encoding) 1 else 0
        val size = report.height?.let { "${p.width} × $it" } ?: "${p.width} px"
        val rate = p.fps?.let { "$it FPS" } ?: "FPS · ${this[Label.GIF_SOURCE]}"
        return buildString {
            append(if (encoding) choose("Optimizing GIF", "正在优化 GIF") else "GIF")
            append(" · $count/5 · ≤ $target MB · $size · $rate · ${this@Strings[Label.GIF_COLORS]} ${p.colors}")
            if (state.stage == Stage.COMPLETED) append(" · ${report.bytes} B")
            if (report.sizes.isNotEmpty()) append("\n" + choose("Attempts", "各次大小") + " · " +
                report.sizes.joinToString(" / ") { "$it B" })
        }
    }

    val appName get() = "Levia"
    operator fun get(label: Label) = if (chinese) label.zh else label.en

    fun biliCookieGuide(android: Boolean): List<Pair<String, String>> = buildList {
        if (android) add(choose("Sign in on this phone", "直接用手机登录") to choose(
            "Tap “Sign in to Bilibili”, sign in and save. The steps below are only for manual import.",
            "点「网页登录 B 站」，在手机上完成登录后点保存即可。只有手动导入才需要下面的步骤。"))
        add(choose("1. Sign in on a computer", "1. 在电脑上登录 B 站") to choose(
            "Open www.bilibili.com in Chrome or Edge and sign in. Right-click the page and select Inspect, or press F12.",
            "用 Chrome 或 Edge 打开 www.bilibili.com，登录自己的账号。右键网页选「检查」，或按 F12。"))
        add(choose("2. Find SESSDATA", "2. 找到 SESSDATA") to choose(
            "Open Application in DevTools. Under Storage, expand Cookies and select https://www.bilibili.com. Filter by SESSDATA. If it is missing, check that you are signed in and refresh.",
            "在开发者工具中打开「应用」或「应用程序」（Application）。在「存储」下展开 Cookie，选 https://www.bilibili.com，搜索 SESSDATA。找不到时，确认已登录并刷新网页。"))
        add(choose("3. Copy the original value", "3. 复制「值」这一列") to choose(
            "Select the SESSDATA row for .bilibili.com. Copy the entire Value as shown, including escapes such as %2C. Leave URL decoding off. You can omit SESSDATA=.",
            "选中域名为 .bilibili.com 的 SESSDATA 行，复制「值」（Value）列的完整内容。保留 %2C 等原始编码，不勾选网址解码。无需补上 SESSDATA=。"))
        if (android) add(choose("On Android", "在 Android 上使用") to choose(
            "Transfer the value privately between your own devices. If you already have a Netscape cookies.txt file, you can transfer it by USB and use “Import cookies.txt”. Delete temporary copies afterwards.",
            "请仅在自己的设备间安全传递这个值。已有 Netscape 格式的 cookies.txt 时，也可以用 USB 传到手机，再点「导入 cookies.txt」。用完请删除临时副本。"))
        add(choose("4. Save in Levia", "4. 在 Levia 中保存") to choose(
            "Open “Advanced options · Cookie”, paste the value and select “Apply”. The update time confirms local storage. Levia checks the session when you use it.",
            "展开「高级参数 · Cookie」，粘贴后点「应用」。出现「Cookie 更新时间」代表已在本机保存。选择使用 Cookie 时才会验证登录状态。"))
        val panel = this@Strings[if (android) Label.DOWNLOAD_SETTINGS else Label.DETAILS]
        val best = this@Strings[Label.BILI_COOKIE_BEST]
        add(choose("5. Choose account quality", "5. 选择账号画质") to choose(
            "Downloads stay anonymous by default. In “$panel”, select “$best” to refresh the available streams. Quality depends on the video and your account. If the session expires, sign in again and repeat these steps.",
            "导入后仍默认匿名。在「$panel」中点「$best」重新获取画质列表。最高画质取决于视频和账号权限。若提示已过期，重新登录后再导入。"))
    }

    fun stage(stage: Stage) = when (stage) {
        Stage.QUEUED -> choose("Queued", "等待中")
        Stage.RESOLVING -> choose("Resolving", "解析中")
        Stage.READY -> choose("Ready", "已就绪")
        Stage.DOWNLOADING -> choose("Downloading", "下载中")
        Stage.MERGING -> choose("Merging", "合并中")
        Stage.CONVERTING -> choose("Converting", "转换中")
        Stage.FINALIZING -> choose("Saving", "保存中")
        Stage.PAUSING -> choose("Pausing", "正在暂停")
        Stage.PAUSED -> choose("Paused", "已暂停")
        Stage.CANCELING -> choose("Canceling", "正在取消")
        Stage.CANCELED -> choose("Canceled", "已取消")
        Stage.COMPLETED -> choose("Completed", "已完成")
        Stage.FAILED -> choose("Failed", "失败")
        Stage.RETRY_WAIT -> choose("Retrying", "等待重试")
    }

    fun error(code: FailureCode) = when (code) {
        FailureCode.GIF_LIMIT -> choose("GIF exceeds limit. Source retained.", "GIF 仍超出限制，已保留源文件。")
        FailureCode.GIF_CACHE -> choose("Cached source invalid. Retry to download again.", "缓存源文件已失效，请重试以重新下载。")
        FailureCode.MIXED_AUDIO -> choose("No separate audio. Download the full video to extract audio? This uses more data.",
            "没有独立音轨。提取音频需要下载完整视频，会额外消耗流量。是否继续？")
        FailureCode.INCOMPATIBLE -> choose("Choose MKV or another quality for this video codec.", "该视频编码不兼容，请选择 MKV 或其他画质。")
        FailureCode.REMOVED -> choose("This conversion or format was removed.", "此转换功能或输出格式已移除。")
        FailureCode.SUBTITLE -> choose("Subtitle unavailable. Select another track or turn subtitles off.", "字幕不可用，请重新选择或关闭字幕。")
        FailureCode.INVALID_LINK -> choose("No supported link found", "未找到支持的链接")
        FailureCode.VPN_ROUTE -> choose("Virtual address outside a verified VPN route. Check that the VPN includes Levia.", "虚拟地址未匹配系统 VPN 路由，请检查 VPN 是否包含 Levia。")
        FailureCode.SYSTEM_PROXY -> choose("Cannot use the current system proxy. Check VPN and proxy settings.", "当前系统代理不可用，请检查 VPN 和系统代理设置。")
        FailureCode.TLS -> choose("Secure connection failed (TLS). Check the network, proxy and clock.", "安全连接失败（TLS），请检查网络、代理和系统时间。")
        FailureCode.PRIVATE_NETWORK -> choose("Network route unavailable or blocked", "网络路径不可用或已被阻止")
        FailureCode.COMPONENT_UNAVAILABLE -> choose("Media engine unavailable", "媒体组件不可用")
        FailureCode.NETWORK -> choose("Network error", "网络错误")
        FailureCode.COOKIE_INVALID -> choose("Cookie invalid or expired. Import again.", "Cookie 无效或已过期，请重新导入")
        FailureCode.DENIED -> choose("Permission denied", "权限不足")
        FailureCode.DELETED -> choose("Work deleted", "作品已删除")
        FailureCode.PARSER -> choose("Unrecognized page", "无法识别作品页面")
        FailureCode.UNSUPPORTED_WORK -> choose("Unsupported work or collection", "不支持此类作品或合集")
        FailureCode.UNAVAILABLE -> choose("Media unavailable or access restricted", "媒体不可用或访问受限")
        FailureCode.SELECTION -> choose("Select an item or stream in Configure", "请在详细配置中重新选择条目或媒体流")
        FailureCode.UNSUPPORTED -> choose("Unsupported format", "不支持此格式")
        FailureCode.STORAGE -> choose("File access failed", "文件访问失败")
        FailureCode.PROCESS -> choose("Media processing failed", "媒体处理失败")
        FailureCode.VERIFICATION -> choose("Media verification failed", "媒体验证失败")
        FailureCode.CLEANUP -> choose("Could not remove temporary files", "无法清理临时文件")
        FailureCode.INTERRUPTED -> choose("Interrupted", "任务中断")
    }

    fun douyinMerge(media: MediaItem, options: DownloadOptions): String? {
        if (media.website != Website.DOUYIN) return null
        val pair = runCatching { media.select(options) }.getOrNull() ?: return null
        if (options.preferClean && !options.image && !options.output(media).audioOnly) {
            when (pair.first().watermark) {
                Watermark.MARKED -> return choose("The selected video has a watermark.", "当前选中的视频源带水印。")
                Watermark.UNKNOWN -> return choose("The selected video may have a watermark.", "当前视频源无法确认是否带水印。")
                Watermark.BROWSER -> return this[Label.BROWSER_SOURCE]
                Watermark.CLEAN -> Unit
            }
        }
        if (pair.size != 2 || pair.first().playbackGroup == null) return null
        val rate = pair.last().audioBps?.let { (it + 500) / 1000 } ?: return null
        val quality = pair.first().shortSide?.let { "${it}p" }.orEmpty()
        return choose("Downloads two versions to combine $quality video and $rate kbps audio without re-encoding.",
            "将下载两个版本，无损合并 $quality 视频与 $rate kbps 音频。")
    }

    private fun choose(en: String, zh: String) = if (chinese) zh else en
}

fun TaskState.label(): String = spec.options.albumDirectory?.let { "Douyin/$it/" + (artifacts.firstOrNull()?.name ?: spec.options.mediaIndex.toString().padStart(spec.options.albumDigits, '0')) } ?: artifacts.firstOrNull()?.name ?: "${spec.source.website}   ${spec.created.localFileBase}"

fun TaskState.metrics(): String {
    val data = progress ?: return ""
    return buildString {
        data.fraction?.let { append("  ${(it * 100).toInt()}%") }
        data.bytes?.let { append(if (data.totalBytes == null) "  $it B" else "  ${it / 1024} KiB") }
        data.bytesPerSecond?.let { append("  ${it / 1024} KiB/s") }
        data.secondsRemaining?.let { append("  ETA ${it}s") }
    }
}

fun MediaStream.display(site: Website?, strings: Strings) = if (site != Website.DOUYIN) description()
    else listOfNotNull(copy(height = shortSide).description().substringAfter("  ·  ", "").ifBlank { null },
        audioBps?.let { "${(it + 500) / 1000} kbps" }, strings[watermark.label]).joinToString("  ·  ")

fun MediaStream.description() = listOfNotNull(
    id, extension, height?.let { "${it}p" }, fps?.let { "$it fps" }, videoCodec?.takeUnless { it == "none" },
    audioCodec?.takeUnless { it == "none" }, language, sizeEstimate?.let { "${it / 1024} KiB" },
).joinToString("  ·  ")
