// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import android.net.Uri
import android.webkit.CookieManager
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.leviamedia.core.Label
import org.leviamedia.core.Website
import org.leviamedia.local.SiteCookies

class BiliLoginTest {
    @Test fun onlyBilibiliHttpsPages() {
        assertTrue(biliLoginPage(Uri.parse(BILI_LOGIN_PAGE)))
        assertTrue(biliLoginPage(Uri.parse("https://m.bilibili.com/")))
        for (url in listOf("http://passport.bilibili.com", "https://passport.bilibili.com.example.org",
                "https://passport.bilibili.com@other.invalid", "https://other.invalid@www.bilibili.com",
                "https://m.bilibili.com:444", "file:///x", "content://test", "intent://test", "javascript:void(0)")) {
            assertFalse(biliLoginPage(Uri.parse(url)))
        }
    }

    @Test fun isolatedWebViewImportAndCleanup() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.packageName.endsWith(".integration"))
        val ready = CountDownLatch(1)
        lateinit var page: BiliLoginPage
        lateinit var cookies: CookieManager
        val path = context.cacheDir.toPath().resolve("login-test.dat")
        val saved = SiteCookies(Website.BILIBILI, path, AndroidProtection())
        saved.delete()
        instrumentation.runOnMainSync {
            page = BiliLoginPage(context) { if (it == null) ready.countDown() }
            page.view.settings.blockNetworkLoads = true
            cookies = CookieManager.getInstance()
            cookies.setCookie(BILI_COOKIE_SCOPE, "SESSDATA=stale; Secure")
            page.open()
        }
        try {
            assertTrue(ready.await(10, TimeUnit.SECONDS))
            assertNull(cookies.getCookie(BILI_COOKIE_SCOPE))
            assertEquals(Label.BILI_LOGIN_MISSING, page.save(saved) { error("Unexpected request") })
            cookies.setCookie(BILI_LOGIN_PAGE, "SESSDATA=passportOnly; Path=/; Secure")
            cookies.setCookie(BILI_COOKIE_SCOPE, "other=ignored; Secure")
            assertEquals(Label.BILI_LOGIN_MISSING, page.save(saved) { true })
            cookies.setCookie(BILI_LOGIN_PAGE, "SESSDATA=fixture%2C*81; Domain=.bilibili.com; Path=/; Secure; HttpOnly")
            assertEquals(Label.BILI_LOGIN_FAILED, page.save(saved) { throw java.io.IOException() })
            assertEquals(Label.BILI_LOGIN_MISSING, page.save(saved) { false })
            assertNull(saved.updated.value)
            assertNull(page.save(saved) { it == "SESSDATA=fixture%2C*81" })
            assertNotNull(saved.updated.value)
            assertFalse(Files.readAllBytes(path).decodeToString().contains("fixture"))
        } finally {
            instrumentation.runOnMainSync { page.close() }
            saved.delete()
        }
        withTimeout(5000) {
            while (cookies.getCookie(BILI_COOKIE_SCOPE) != null || cookies.getCookie(BILI_LOGIN_PAGE) != null) delay(50)
        }
    }
}
