// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.leviamedia.core.Label
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

internal fun retryTime(reset: String?, retryAfter: String?, now: Instant = Instant.now()): Instant? {
    val retry = retryAfter?.toLongOrNull()?.takeIf { it in 1..86400 }?.let { now.plusSeconds(it) }
    val quota = reset?.toLongOrNull()?.takeIf { it > now.epochSecond && it <= now.epochSecond + 86400 }
        ?.let { Instant.ofEpochSecond(it) }
    return retry ?: quota
}

data class ReleaseResult(val status: Label, val tag: String? = null, val notes: String = "",
                         val asset: String? = null, val reset: Instant? = null,
                         val available: Boolean = status == Label.NEW_VERSION)

object Releases {
    private const val project = "HTTm1saka/Levia"
    const val repo = "https://github.com/$project"
    const val pages = "$repo/releases"
    private val version = Regex("""v?(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)*)?(?:\+[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)*)?""")
    private val unstable = Regex("(?i)(?<![a-z])(alpha|beta|rc|nightly|preview)(?![a-z])")
    private fun parse(text: String): List<String>? {
        val parts = version.matchEntire(text)?.groupValues ?: return null
        if (parts[4].drop(1).split('.').any { it.length > 1 && it.startsWith('0') && it.all(Char::isDigit) }) return null
        return parts.drop(1)
    }

    private fun compare(a: List<String>, b: List<String>): Int {
        for (i in 0..2) {
            val diff = compareValuesBy(a[i], b[i], String::length, { it })
            if (diff != 0) return diff
        }
        return a.last().isEmpty().compareTo(b.last().isEmpty())
    }

    internal fun cached(current: String, android: Boolean, tag: String, asset: String?): ReleaseResult? {
        if (tag.length > 100 || parse(tag) == null) return null
        val row = buildJsonObject {
            put("draft", false)
            put("prerelease", false)
            put("tag_name", tag)
            putJsonArray("assets") {
                if (!asset.isNullOrBlank()) addJsonObject {
                    put("name", asset.substringAfterLast('/'))
                    put("browser_download_url", asset)
                }
            }
        }
        return evaluate(current, android, listOf(row)).takeIf { it.tag != null }
    }

    fun evaluate(current: String, android: Boolean, rows: List<JsonElement>): ReleaseResult {
        val installed = parse(current) ?: return ReleaseResult(Label.COMPARE_ERROR)
        val latest = rows.mapNotNull {
            val row = it.jsonObject
            if (row.getValue("draft").jsonPrimitive.boolean || row.getValue("prerelease").jsonPrimitive.boolean) return@mapNotNull null
            val tag = row.getValue("tag_name").jsonPrimitive.content
            val key = parse(tag) ?: return@mapNotNull null
            if (key.last().isNotEmpty() || unstable.containsMatchIn(tag + " " + row.string("name"))) null else key to row
        }.maxWithOrNull { a, b -> compare(a.first, b.first) } ?: return ReleaseResult(Label.NO_STABLE)
        val row = latest.second
        val tag = row.getValue("tag_name").jsonPrimitive.content
        val asset = (row["assets"] as? JsonArray).orEmpty().mapNotNull {
            val name = it.jsonObject.string("name") ?: return@mapNotNull null
            if (!name.matches(Regex("[A-Za-z0-9_.+-]+")) || unstable.containsMatchIn(name) ||
                Regex("(?i)debug|test|x86(?!_64)|arm32|ia32|i[3-6]86").containsMatchIn(name)) return@mapNotNull null
            val tokens = name.lowercase().replace("x86_64", "x64").split('-', '_', '.')
            val arm = "arm64" in tokens || "aarch64" in tokens
            val win = "x64" in tokens || "amd64" in tokens
            if (arm == win || arm != android || tokens.last() != (if (android) "apk" else "msi")) return@mapNotNull null
            it.jsonObject.string("browser_download_url")?.takeIf { url -> url == "$pages/download/$tag/$name" }
        }.singleOrNull()
        return ReleaseResult(if (compare(latest.first, installed) > 0) Label.NEW_VERSION else Label.CURRENT,
            tag, row.string("body").orEmpty(), asset)
    }

    suspend fun check(current: String, android: Boolean, fetch: (Int) -> Page = ::request): ReleaseResult = withContext(Dispatchers.IO) {
        try {
            val rows = mutableListOf<JsonElement>()
            for (page in 1..30) {
                ensureActive()
                val response = fetch(page)
                if (response.status == 429 || response.status == 403 && response.limited)
                    return@withContext ReleaseResult(Label.RATE_LIMIT, reset = response.reset?.takeIf { it > Instant.now() })
                if (response.status != 200) return@withContext ReleaseResult(Label.API_ERROR)
                val data = Json.parseToJsonElement(response.body).jsonArray
                rows.addAll(data)
                if (!response.more && data.size < 100) return@withContext evaluate(current, android, rows)
            }
            ReleaseResult(Label.API_ERROR)
        } catch (e: CancellationException) { throw e }
        catch (_: java.io.IOException) { ReleaseResult(Label.UPDATE_NETWORK) }
        catch (_: Exception) { ReleaseResult(Label.API_ERROR) }
    }

    data class Page(val status: Int, val body: String = "", val more: Boolean = false,
                    val limited: Boolean = false, val reset: Instant? = null)

    private fun request(page: Int): Page {
        val http = URL("https://api.github.com/repos/$project/releases?per_page=100&page=$page").openConnection() as HttpURLConnection
        try {
            http.instanceFollowRedirects = false
            http.connectTimeout = 10000
            http.readTimeout = 15000
            http.setRequestProperty("User-Agent", "Levia")
            val status = http.responseCode
            val body = if (status == 200) http.inputStream.bufferedReader().use { it.readText() } else ""
            return Page(status, body, http.getHeaderField("Link")?.contains("rel=\"next\"") == true,
                http.getHeaderField("X-RateLimit-Remaining") == "0" || http.getHeaderField("Retry-After") != null,
                retryTime(http.getHeaderField("X-RateLimit-Reset"), http.getHeaderField("Retry-After")))
        } finally { http.disconnect() }
    }
}
