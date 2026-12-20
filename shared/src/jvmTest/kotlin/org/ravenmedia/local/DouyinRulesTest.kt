// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import java.nio.file.Files
import org.ravenmedia.core.*
import kotlin.test.*

class DouyinRulesTest {
    @Test fun links() {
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
        assertEquals(high, item.select(DownloadOptions(preferClean = false)).single())
        assertFailsWith<RavenException> { item.select(DownloadOptions(streams = listOf("gone"))) }
        assertFailsWith<RavenException> { item.select(DownloadOptions(mediaId = "456")) }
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
            assertFailsWith<RavenException> { originalImageExtension(path) }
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
            assertFailsWith<RavenException> { vault.header() }
        } finally { Files.deleteIfExists(path) }
    }
}
