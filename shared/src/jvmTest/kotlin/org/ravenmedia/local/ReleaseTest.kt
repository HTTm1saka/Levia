// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.ravenmedia.core.Label

class ReleaseTest {
    private fun row(tag: String, name: String = "", vararg assets: String) = Json.parseToJsonElement(
        """{"tag_name":"$tag","name":"$name","draft":false,"prerelease":false,"assets":[""" +
            assets.joinToString { """{"name":"$it","browser_download_url":"https://github.com/HTTm1saka/Levia/releases/download/$tag/$it"}""" } + "]}")
    @Test fun versions() {
        val stable = row("v0.2.0", "", "arm64.apk", "arm64-debug.apk", "x64.msi")
        fun result(now: String) = Releases.evaluate(now, true, listOf(row("1.0.0", "RC1"), row("9.0.0-beta"), stable, row("0.1.0")))
        assertEquals(Label.NEW_VERSION, result("0.2.0-beta").status)
        assertNotNull(result("0.2.0").asset)
        assertEquals(Label.CURRENT, result("0.2.0+abc").status)
        assertEquals(Label.COMPARE_ERROR, result("?").status)
        assertEquals(Label.NO_STABLE, Releases.evaluate("1.2.3", false, listOf(row("0.1"), row("01.0.0"))).status)
        val newer = Releases.evaluate("0.9.9", false, listOf(row("0.10.0", "", "a-x64.msi", "b-x64.msi"), stable))
        assertEquals(Label.NEW_VERSION, newer.status)
        assertNull(newer.asset)
    }
    @Test fun trustedAssetsAndPagination() = runBlocking {
        val newest = row("v1.1.0", "Release", "Levia-x64.msi", "Levia-arm64.msi", "Levia-x64-test.msi")
        val result = Releases.check("1.0.0", false) {
            if (it == 1) Releases.Page(200, "[" + row("v1.0.0") + "]", true)
            else Releases.Page(200, "[$newest]")
        }
        assertEquals("v1.1.0", result.tag)
        assertTrue(result.asset!!.endsWith("/Levia-x64.msi"))
        val forged = Json.parseToJsonElement(newest.toString().replace("github.com", "github.com.example.org"))
        assertNull(Releases.evaluate("1.0.0", false, listOf(forged)).asset)
        assertNull(Releases.evaluate("1.0.0", true, listOf(newest)).asset)
        val hidden = listOf("beta", "Alpha", "Nightly", "Preview", "RC1").map { row("2.0.0", it) } +
            listOf("draft", "prerelease").map { field ->
                Json.parseToJsonElement(newest.toString().replace("\"$field\":false", "\"$field\":true"))
            }
        assertEquals(Label.NO_STABLE, Releases.evaluate("1.0.0", false, hidden).status)
    }

    @Test fun errors() = runBlocking {
        suspend fun status(fetch: (Int) -> Releases.Page) = Releases.check("1.0.0", true, fetch).status
        assertEquals(Label.API_ERROR, status { Releases.Page(200, "?") })
        assertEquals(Label.API_ERROR, status { Releases.Page(403) })
        assertEquals(Label.RATE_LIMIT, status { Releases.Page(429) })
        assertEquals(Label.RATE_LIMIT, status { Releases.Page(403, limited = true) })
        assertEquals(Label.UPDATE_NETWORK, status { throw java.net.SocketTimeoutException() })
        assertEquals(Label.API_ERROR, status { if (it == 1) Releases.Page(200, "[]", true) else Releases.Page(500) })
    }
}
