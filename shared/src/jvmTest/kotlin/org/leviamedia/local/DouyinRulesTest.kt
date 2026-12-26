// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.nio.file.Files
import org.leviamedia.core.*
import kotlin.test.*

class DouyinRulesTest {
    @Test fun links() {
        assertEquals("https://www.douyin.com/note/123", WebLinks.shareText(
            "分享 https://www.iesdouyin.com/share/slides/123/?from=share，复制"))
        assertNull(WebLinks.parseOne("https://www.iesdouyin.com/share/slides/123/other"))
        assertEquals("https://www.douyin.com/video/123",
            WebLinks.parseOne("https://www.iesdouyin.com/share/video/123/")?.url)
        assertEquals("https://v.douyin.com/a_B/", WebLinks.shareText("分享 https://v.douyin.com/a_B/，复制"))
        assertEquals(Website.DOUYIN, WebLinks.parseOne("https://douyin.com/video/123?share=abc")?.website)
        for (path in listOf("user/a", "live/1", "collection/2", "video/1/other"))
            assertNull(WebLinks.parseOne("https://www.douyin.com/$path"))
        assertNull(WebLinks.parseOne("https://live.douyin.com/video/12"))
        assertEquals(Website.OTHER, WebLinks.parseOne("https://douyin.com.example.org/video/1")?.website)
        assertFalse(Panel(configuring = true, loading = true, selection = WebLinks.parseOne("https://v.douyin.com/abc/")).canConfirmEarly)
    }

    @Test fun priority() {
        val clean = MediaStream("lo", "mp4", "h264", "aac", 720, 720, null, null, null, Watermark.CLEAN)
        val high = clean.copy(id = "hi", height = 1080, watermark = Watermark.UNKNOWN)
        val item = MediaItem("123", null, MediaType(MediaKind.VIDEO), null, listOf(high, clean), website = Website.DOUYIN)
        assertEquals(clean, item.select(DownloadOptions()).single())
        val marked = high.copy(id = "wm", height = 1920, watermark = Watermark.MARKED)
        val fallback = item.copy(streams = listOf(high, marked))
        val browser = clean.copy(id = "browser_sample", watermark = Watermark.BROWSER)
        assertEquals(browser, fallback.copy(streams = listOf(high, marked, browser)).select(DownloadOptions()).single())
        assertEquals(clean, item.copy(streams = listOf(clean, browser)).select(DownloadOptions()).single())
        assertEquals(high, fallback.select(DownloadOptions()).single())
        assertEquals(marked, fallback.select(DownloadOptions(preferClean = false)).single())
        assertContains(Strings(true).douyinMerge(fallback, DownloadOptions())!!, "无法确认")
        assertContains(Strings(true).douyinMerge(fallback, DownloadOptions(streams = listOf("wm")))!!, "带水印")
        assertEquals(high, item.select(DownloadOptions(preferClean = false)).single())
        assertFailsWith<LeviaException> { item.select(DownloadOptions(streams = listOf("gone"))) }
        assertFailsWith<LeviaException> { item.select(DownloadOptions(mediaId = "456")) }
    }

    @Test fun portraitQualityUsesShortSide() {
        val hd = MediaStream("lo", "mp4", "h264", "aac", 720, 1280, null, null, null, Watermark.CLEAN)
        val full = hd.copy(id = "hi", width = 1080, height = 1920)
        val item = MediaItem("123", null, MediaType(MediaKind.VIDEO), null, listOf(full, hd), website = Website.DOUYIN)
        assertEquals(full, item.select(DownloadOptions()).single())
        assertEquals(full, item.select(DownloadOptions(quality = Quality.BALANCED)).single())
        assertEquals(hd, item.select(DownloadOptions(quality = Quality.COMPACT)).single())
        assertEquals(hd, item.select(DownloadOptions(streams = listOf("lo"))).single())
    }

    @Test fun highestCleanPictureAndSoundArePinnedTogether() {
        val picture = MediaStream("hi", null, null, null, 1080, 1920, null, null, null, Watermark.CLEAN,
            playbackGroup = "matching", audioBps = 50756, audioMillis = 5687)
        val sound = picture.copy(id = "lo", width = 720, height = 1280, audioBps = 129134)
        val item = MediaItem("123", null, MediaType(MediaKind.VIDEO), null, listOf(
            sound.copy(id = "wrong", playbackGroup = "different", audioBps = 220000),
            sound.copy(id = "long", audioMillis = 8687, audioBps = 210000),
            sound.copy(id = "wm", watermark = Watermark.MARKED, audioBps = 260000),
            sound, picture), website = Website.DOUYIN)
        val selected = item.select(DownloadOptions())
        assertEquals(listOf(picture, sound), selected)
        assertEquals(selected, item.select(DownloadOptions(streams = selected.map { it.id })))
        assertEquals(listOf(picture), item.select(DownloadOptions(streams = listOf("hi"))))
        assertEquals(listOf(picture), item.select(DownloadOptions(quality = Quality.BALANCED)))
        assertEquals(listOf(picture), item.copy(streams = listOf(picture, sound.copy(audioBps = 50000)))
            .select(DownloadOptions()))
        assertContains(Strings(true).douyinMerge(item, DownloadOptions())!!, "129 kbps")
    }

    @Test fun imageSignatures() {
        val path = Files.createTempFile("image", ".bin")
        try {
            for ((header, ext) in mapOf("ffd8ffe0" to "jpg", "89504e470d0a1a0a0000000d49484452" to "png",
                "52494646400000005745425056503820" to "webp", "000000186674797061766966" to "avif")) {
                Files.write(path, header.padEnd(64, '0').hexToByteArray())
                assertEquals(ext, originalImageExtension(path))
            }
            Files.writeString(path, "<html>please log in</html>")
            assertFailsWith<LeviaException> { originalImageExtension(path) }
        } finally { Files.deleteIfExists(path) }
    }

    @Test fun cookies() {
        val path = Files.createTempFile("cookie", ".dat")
        val vault = DouyinCookies(path, object : DataProtection {
            override fun encrypt(data: ByteArray) = data.reversedArray()
            override fun decrypt(data: ByteArray) = data.reversedArray()
        })
        try {
            vault.replace(".douyin.com\tTRUE\t/\tTRUE\t0\ta\tone\n.other.org\tTRUE\t/\tTRUE\t0\tb\ttwo", true)
            assertEquals("a=one", vault.header())
            assertFails { vault.replace(".douyin.com\tTRUE\t/\tTRUE\t1\ta\told", true) }
            assertFails { vault.replace("a=x\r\nInjected: bad", false) }
            assertEquals("a=one", vault.header())
            vault.replace("a=two; b=three", false)
            assertEquals("a=two; b=three", vault.header())
            vault.delete()
            assertFailsWith<LeviaException> { vault.header() }
        } finally { Files.deleteIfExists(path) }
    }
}
