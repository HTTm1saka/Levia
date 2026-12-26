// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.leviamedia.core.*
import kotlin.test.*

class BiliCookiesTest {
    @Test fun webLoginValidatesBeforeReplacing() = runBlocking {
        val path = Files.createTempFile("bili-web", ".dat")
        val protection = object : DataProtection {
            override fun encrypt(data: ByteArray) = data.reversedArray()
            override fun decrypt(data: ByteArray) = data.reversedArray()
        }
        val vault = SiteCookies(Website.BILIBILI, path, protection)
        try {
            vault.replace("original", false)
            for (bad in listOf(null, "", "unlabelled", "other=1", "SESSDATA=", "SESSDATA=a; SESSDATA=b",
                    "SESSDATA=a\rb", "SESSDATA=" + "x".repeat(16376))) {
                assertEquals(FailureCode.COOKIE_INVALID, assertFailsWith<LeviaException> {
                    vault.saveBiliLogin(bad) { fail("Invalid login reached verification") }
                }.code)
            }
            val header = "other=discard; SESSDATA=test%2C*81==; bili_jct=discard"
            assertFailsWith<LeviaException> { vault.saveBiliLogin(header) { false } }
            assertFailsWith<java.io.IOException> { vault.saveBiliLogin(header) { throw java.io.IOException() } }
            assertFailsWith<IllegalArgumentException> { DouyinCookies(path, protection).saveBiliLogin(header) { true } }
            assertEquals("SESSDATA=original", vault.header())
            vault.saveBiliLogin(header) { it == "SESSDATA=test%2C*81==" }
            assertEquals("SESSDATA=test%2C*81==", vault.header())
        } finally { vault.delete() }
    }

    @Test fun valueColumnAndHeadersHaveTheSameStoredForm() {
        val path = Files.createTempFile("bili-value", ".dat")
        val protection = object : DataProtection {
            override fun encrypt(data: ByteArray) = data.reversedArray()
            override fun decrypt(data: ByteArray) = data.reversedArray()
        }
        val vault = SiteCookies(Website.BILIBILI, path, protection)
        val token = "synthetic%2Ctest%2Bfixture*81"
        try {
            for (input in listOf(token, " $token ", "SESSDATA=$token", "Cookie: other=x; SESSDATA=$token")) {
                vault.replace(input, false)
                assertEquals("SESSDATA=$token", vault.header())
                assertEquals("header\nSESSDATA=$token", protection.decrypt(Files.readAllBytes(path)).decodeToString())
            }
            for (bad in listOf(" ", "SESSDATA", "SESSDATA=", "other=wrong", "a;b", "a b", "a\nb", "x".repeat(16376))) {
                assertFails { vault.replace(bad, false) }
            }
            assertEquals("SESSDATA=$token", vault.header())
            assertFails { DouyinCookies(path, protection).replace(token.substringBefore('='), false) }
        } finally { Files.deleteIfExists(path) }
    }

    @Test fun scopedImportAndExpiry() {
        val path = Files.createTempFile("bili", ".dat")
        val protection = object : DataProtection {
            override fun encrypt(data: ByteArray) = data.reversedArray()
            override fun decrypt(data: ByteArray) = data.reversedArray()
        }
        val vault = SiteCookies(Website.BILIBILI, path, protection)
        try {
            vault.replace("Cookie: other=discard; SESSDATA=synthetic%2Ctoken*81; bili_jct=discard;", false)
            assertEquals("SESSDATA=synthetic%2Ctoken*81", vault.header())
            assertFalse("discard" in protection.decrypt(Files.readAllBytes(path)).decodeToString())
            val row = "#HttpOnly_.bilibili.com\tTRUE\t/\tTRUE\t0\tSESSDATA\tfixture"
            val wrong = row.replace(".bilibili.com", ".bilibili.com.invalid")
            vault.replace("$wrong\n$row\n" + row.replace("SESSDATA", "unused"), true)
            assertEquals("SESSDATA=fixture", vault.header())
            for (bad in listOf(wrong, row.replace("0", "1"), row.replace("/", "/x/"),
                row.replace(".bilibili.com", "www.bilibili.com"), row.replace("SESSDATA", "other"))) {
                assertFails { vault.replace(bad, true) }
            }
            for (bad in listOf("a=b", "SESSDATA=", "SESSDATA=x\r\nx=y", "SESSDATA=x; SESSDATA=y")) {
                assertFails { vault.replace(bad, false) }
            }
            assertEquals("SESSDATA=fixture", vault.header())
            Files.write(path, protection.encrypt(("file\n" + row.replace("0", "1")).encodeToByteArray()))
            assertEquals(FailureCode.COOKIE_INVALID, assertFailsWith<LeviaException> { vault.header() }.code)
            vault.delete()
            assertNull(vault.updated.value)
            assertFailsWith<LeviaException> { vault.header() }
        } finally { Files.deleteIfExists(path) }
    }
}
