// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.time.*
import java.util.Locale
import kotlin.test.*
import kotlinx.serialization.json.Json
import org.leviamedia.core.*

class PlatformTest {
    @Test fun liveTraceClockKeepsLateEvidenceAndRejectsImplausibleTimes() {
        val clock = TraceClock()
        val response = RequestTrace(1, 0, 1001L, 0L, "GET", "-", "direct", "unknown", true,
            200, "OK", "2026.12.12")
        val first = response.copy(started = clock.start(response, 1000L))
        assertEquals(1000L, first.started)
        val requests = Diagnostics.recentRequests(listOf(first), 1000L)
        assertEquals(listOf(first), requests)
        val update = response.copy(started = clock.start(response, 1200L), elapsed = 4L)
        assertEquals(listOf(first.copy(elapsed = 4L)), Diagnostics.record(requests, update))
        assertEquals(1001L, TraceClock().start(response, 1200L))
        assertEquals(900L, clock.start(response.copy(number = 2, started = 900L), 1000L))
        val future = response.copy(number = 3, started = 2500L)
        assertEquals(2500L, clock.start(future, 1000L))
        assertTrue(Diagnostics.recentRequests(listOf(response, future), 1000L).isEmpty())
    }

    @Test fun earlyConfirmationOnlyAcceptsOneKnownItem() {
        val panel = Panel(loading = true, configuring = true, selection = SourceLink("https://b23.tv/example", Website.BILIBILI))
        val stream = MediaStream("1", "mp4", "avc1", null, null, null, null, null, null)
        val item = MediaItem("v", null, MediaType(MediaKind.VIDEO), null, listOf(stream))
        assertFalse(panel.acceptsDefault(item))
        val confirmed = panel.copy(useDefaults = true)
        assertTrue(confirmed.acceptsDefault(item))
        assertFalse(confirmed.copy(configuring = false).acceptsDefault(item))
        assertFalse(confirmed.copy(offset = 50).acceptsDefault(item))
        assertFalse(confirmed.copy(problem = FailureCode.UNAVAILABLE).acceptsDefault(item))
        assertFalse(confirmed.acceptsDefault(item.copy(entries = listOf(item))))
        assertFalse(confirmed.acceptsDefault(item.copy(streams = emptyList())))
        assertFalse(confirmed.acceptsDefault(item.copy(type = MediaType(MediaKind.UNKNOWN))))
    }

    @Test
    fun datesStayFrozenThroughDstMidnightAndLanguageChanges() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            var zone = ZoneId.of("America/New_York")
            fun at(time: String) = DeviceClock(Clock.fixed(Instant.parse(time), ZoneOffset.UTC)) { zone }.now()
            val first = at("2026-11-01T05:30:00Z")
            val second = at("2026-11-01T06:30:00Z")
            assertEquals("202611010130", first.localFileBase)
            assertEquals(first.localFileBase, second.localFileBase)
            assertNotEquals(first.instantMillis, second.instantMillis)
            val snapshot = Json.encodeToString(first)
            zone = ZoneId.of("Asia/Taipei")
            assertEquals("202612312359", at("2026-12-31T15:59:59Z").localFileBase)
            assertEquals("202701010000", at("2026-12-31T16:00:00Z").localFileBase)
            assertEquals(first, Json.decodeFromString<TaskCreation>(snapshot))
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test
    fun validatesHostsAndPreservesSelection() {
        val parsed = WebLinks.parse("片段 https://b23.tv/abcd，https://www.bilibili.com/video/BV123?p=2 " +
            "https://youtu.be/abc https://x.com/u/status/123 https://x.com.evil.org/path")
        assertEquals(listOf(Website.BILIBILI, Website.BILIBILI, Website.YOUTUBE, Website.X, Website.OTHER),
            parsed.map { it.website })
        assertTrue(parsed[1].url.endsWith("?p=2"))
        listOf("file:///C:/bad", "https://x.com/u", "https://www.youtube.com/@user",
            "https://127.0.0.1/", "http://[::1]/", "https://x.com@evil.org/path", "http://a.local/",
            "https://space.bilibili.com/123").forEach { assertNull(WebLinks.parseOne(it)) }
    }

    @Test
    fun extractsBiliSharesWithoutIncludingCaptionsOrLookalikeHosts() {
        for (host in listOf("b23.tv", "bili2233.cn")) {
            val url = "https://$host/AbC123"
            for (text in listOf("【标题｜第一集】哔哩哔哩\n$url。", "【长标题】-哔哩哔哩 （$url）",
                    "复制《$url》打开", "标题\u200b$url\u200b分享", "$url，$url")) {
                assertEquals(url, WebLinks.shareText(text))
                assertEquals(Website.BILIBILI, WebLinks.parse(text).single().website)
            }
            assertEquals("$url?p=2&x=1", WebLinks.shareText("标题【$url?p=2&x=1】"))
            assertEquals("$url\n$url-z", WebLinks.shareText("$url、$url-z"))
            assertEquals(Website.OTHER, WebLinks.parse("https://$host.example.org/abc").single().website)
            assertNull(WebLinks.parseOne("https://$host/abc/def"))
            assertEquals(url, WebLinks.parseOne("http://$host/AbC123")?.url)
        }
        assertTrue(WebLinks.parse("【纯标题】哔哩哔哩").isEmpty())
        assertEquals("https://www.bilibili.com/video/BV123?p=3",
            WebLinks.parseOne("https://m.bilibili.com/video/BV123?p=3")?.url)
    }

    @Test
    fun normalizesLocalizedBiliShares() {
        val expected = "https://www.bilibili.com/video/BV123/?p=2&share_source=copy_web"
        val localized = expected.replace("/video/", "/zh-Hans/video/")
        val escaped = localized.replace("https://www.", """https\://www\.""")
        for (url in listOf(localized, escaped, localized.replace("Hans", "Hant"))) {
            assertEquals(expected, WebLinks.shareText("【示例标题】 $url"))
            assertEquals(WebLinks.parseOne(expected), WebLinks.parse(url).single())
        }
        assertNull(WebLinks.parseOne("https://www.bilibili.com/zh-Hans/video/BV123/extra"))
        assertTrue(WebLinks.parse("""https\://www\.bilibili.com.evil.org/zh-Hans/video/BV123""").isEmpty())
        assertNull(WebLinks.parseOne("""https://www.bilibili.com/video/BV\123"""))
    }

    @Test
    fun invalidFormatIdsAndInvalidGifOptionsAreRejected() {
        for (id in listOf("--exec", "a+b", "a/b", "a\nb", "all[ext=mp4]")) {
            assertFailsWith<IllegalArgumentException> { DownloadOptions(streams = listOf(id)) }
        }
        assertFailsWith<IllegalArgumentException> { AudioSettings(mp3 = 17) }
        assertFailsWith<IllegalArgumentException> { GifOptions(width = -1) }
    }
}
