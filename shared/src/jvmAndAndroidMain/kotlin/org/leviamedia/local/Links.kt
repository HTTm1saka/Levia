// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.net.URI
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.leviamedia.core.LinkNormalizer
import org.leviamedia.core.SourceLink
import org.leviamedia.core.TaskClock
import org.leviamedia.core.TaskCreation
import org.leviamedia.core.Website

class DeviceClock(
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : TaskClock {
    override fun now(): TaskCreation {
        val instant = clock.instant()
        val currentZone = zone()
        return TaskCreation(instant.toEpochMilli(), currentZone.id, nameFormat.format(instant.atZone(currentZone)))
    }

    private companion object {
        val nameFormat = DateTimeFormatter.ofPattern("uuuuMMddHHmm", Locale.ROOT)
    }
}

object WebLinks : LinkNormalizer {
    const val maxInput = 65_536
    private val biliShort = setOf("b23.tv", "bili2233.cn")
    private val biliWebHosts = setOf("www.bilibili.com", "bilibili.com", "m.bilibili.com")
    private val biliLocale = Regex("""^/zh-Han[st](?=/video/)""")
    private val biliSharePrefix = Regex("""(?i)https\\?://www\\?\.bilibili\\?\.com/""")
    private val textLinks = Regex("""(?i)https?://[^\s<>"\u00a0\u200b\u3000，。！？；、【】（）《》“”「」『』]+""")
    private val targetHost = Regex("[a-zA-Z0-9](?:[a-zA-Z0-9.-]{0,251}[a-zA-Z0-9])?")
    private val ipv4Literal = Regex("[0-9.]+")
    private val xPost = Regex("""/(?:[A-Za-z0-9_]+/status|i/(?:web/)?status)/[0-9]+(?:/(?:video|photo)/[0-9]+)?/?""")
    private val bilibiliVideo = Regex("""/(?:video/(?:BV[0-9A-Za-z]+|av[0-9]+)|bangumi/play/(?:ep|ss)[0-9]+)/?""")
    private val shortPath = Regex("""/[A-Za-z0-9_-]+/?""")
    private val youtubeVideoPath = Regex("""/(?:shorts|live)/[A-Za-z0-9_-]+/?""")

    override fun parse(text: String): List<SourceLink> {
        if (text.length > maxInput) return emptyList()
        // Undo Markdown escapes only in the known share prefix, never in arbitrary URLs.
        val input = biliSharePrefix.replace(text) { it.value.replace("\\", "") }
        return textLinks.findAll(input).take(100).mapNotNull { match ->
            val raw = match.value.trimEnd('.', ',', ';', '!', '、', '」', '』')
            parseOne(raw) ?: parseOne(raw.trimEnd(')', ']', '}', '）', '】'))
        }.distinct().toList()
    }

    fun parseOne(value: String): SourceLink? {
        if (value.length !in 1..8192 || value.any { it.isISOControl() || it == '\\' }) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (scheme !in setOf("http", "https") || uri.userInfo != null || uri.port !in setOf(-1, 80, 443) ||
            !targetHost.matches(host) || '.' !in host || ipv4Literal.matches(host) ||
            host.substringAfterLast('.') in setOf("local", "localhost", "internal", "lan", "home", "test", "invalid")
        ) return null

        val website = when {
            host.belongsTo("douyin.com") || host == "www.iesdouyin.com" -> Website.DOUYIN
            host.belongsTo("bilibili.com") || host in biliShort -> Website.BILIBILI
            host.belongsTo("youtube.com") || host == "youtu.be" -> Website.YOUTUBE
            host.belongsTo("x.com") || host.belongsTo("twitter.com") -> Website.X
            else -> Website.OTHER
        }
        val rawPath = uri.rawPath.orEmpty()
        val videoPath = if (host in biliWebHosts) rawPath.replaceFirst(biliLocale, "") else rawPath
        val localized = videoPath != rawPath
        val path = if (localized) videoPath else uri.path.orEmpty()
        val supportedPath = when (website) {
            Website.DOUYIN -> uri.port == -1 && when (host) {
                "v.douyin.com" -> shortPath.matches(uri.rawPath.orEmpty())
                "www.iesdouyin.com" -> Regex("/share/(slides|note|video)/[0-9]{1,24}/?").matches(uri.rawPath.orEmpty())
                "douyin.com", "www.douyin.com" -> Regex("/(video|note)/[0-9]{1,24}/?").matches(uri.rawPath.orEmpty())
                else -> false
            }
            Website.X -> xPost.matches(path)
            Website.BILIBILI -> when {
                host in biliShort -> shortPath.matches(uri.rawPath.orEmpty())
                host == "space.bilibili.com" -> Regex("""/[0-9]+/lists/[0-9]+/?""").matches(path)
                else -> bilibiliVideo.matches(path) || Regex("""/medialist/play/[0-9]+/?""").matches(path)
            }
            Website.YOUTUBE -> if (host == "youtu.be") shortPath.matches(path) else {
                val queryKeys = uri.rawQuery.orEmpty().split('&').map { it.substringBefore('=') }
                (path == "/watch" && "v" in queryKeys) ||
                    (path == "/playlist" && "list" in queryKeys) || youtubeVideoPath.matches(path)
            }
            Website.OTHER -> true
            Website.LOCAL -> false
        }
        if (!supportedPath) return null
        val normalized = when {
            host == "www.iesdouyin.com" -> {
                val kind = if (path.startsWith("/share/video/")) "video" else "note"
                "https://www.douyin.com/$kind/" + path.trimEnd('/').substringAfterLast('/')
            }
            website == Website.DOUYIN -> "https://" + (if (host == "v.douyin.com") host else "www.douyin.com") + path.trimEnd('/') +
                if (host == "v.douyin.com") "/" else ""
            host in biliShort && uri.port == -1 -> "https://$host" + uri.rawPath +
                (uri.rawQuery?.let { "?$it" } ?: "")
            localized || (host == "m.bilibili.com" && bilibiliVideo.matches(path) && uri.port == -1) ->
                "https://www.bilibili.com" + videoPath + (uri.rawQuery?.let { "?$it" } ?: "")
            else -> uri.toASCIIString().substringBefore('#')
        }
        return SourceLink(URI(normalized).toASCIIString(), website)
    }

    fun shareText(value: String): String {
        val links = parse(value)
        return if (links.isNotEmpty() && links.all { it.website == Website.BILIBILI || it.website == Website.DOUYIN })
            links.joinToString("\n") { it.url } else value
    }

    private fun String.belongsTo(domain: String): Boolean = this == domain || endsWith(".$domain")
}
