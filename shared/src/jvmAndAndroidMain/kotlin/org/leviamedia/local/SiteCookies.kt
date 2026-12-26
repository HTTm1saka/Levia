// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.nio.file.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.leviamedia.core.*

class SiteCookies(val site: Website, private val path: Path, private val protection: DataProtection) {
    init { require(site == Website.BILIBILI || site == Website.DOUYIN) }
    private val timestamp = MutableStateFlow(if (Files.isRegularFile(path)) Files.getLastModifiedTime(path).toMillis() else null)
    val updated = timestamp.asStateFlow()

    // A WebView returns a Cookie header, never a bare DevTools value. Validate
    // just the API-scoped session before replacing the user's previous login.
    suspend fun saveBiliLogin(header: String?, verify: (String) -> Boolean) {
        require(site == Website.BILIBILI)
        val session = try {
            parse("header\n" + requireNotNull(header))
        } catch (_: IllegalArgumentException) {
            throw LeviaException(FailureCode.COOKIE_INVALID)
        }
        if (!verify(session)) throw LeviaException(FailureCode.COOKIE_INVALID)
        currentCoroutineContext().ensureActive()
        replace(session, false)
    }

    @Synchronized fun replace(value: String, netscape: Boolean) {
        require(value.length in 1..65536)
        val stored = if (netscape) {
            val filtered = "file\n" + value.lineSequence().mapNotNull(::acceptedRow).joinToString("\n")
            parse(filtered)
            filtered
        } else {
            val header = if (site == Website.BILIBILI) biliHeader(value) else value
            "header\n" + parse("header\n$header")
        }
        val encrypted = protection.encrypt(stored.encodeToByteArray())
        val temp = Files.createTempFile(path.parent, "cookie-", ".tmp")
        try {
            Files.write(temp, encrypted)
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            timestamp.value = Files.getLastModifiedTime(path).toMillis()
        } finally { Files.deleteIfExists(temp) }
    }

    @Synchronized fun delete() {
        Files.deleteIfExists(path)
        timestamp.value = null
    }

    @Synchronized internal fun header(): String = try {
        parse(protection.decrypt(Files.readAllBytes(path)).decodeToString())
    } catch (_: Exception) { throw LeviaException(FailureCode.COOKIE_INVALID) }

    // DevTools' Value column omits the name. Preserve percent escapes and trailing padding.
    private fun biliHeader(value: String): String {
        require(value.length <= 16384 && value.none(Char::isISOControl))
        val input = value.trim(' ')
        if (input.startsWith("Cookie:", ignoreCase = true) || ';' in input ||
            input.substringBefore('=').equals("SESSDATA", ignoreCase = true)) return input
        require(input.matches(Regex("[A-Za-z0-9%_.,+~/*-]+={0,2}")))
        return "SESSDATA=$input"
    }

    private fun acceptedRow(line: String): String? {
        val data = line.removePrefix("#HttpOnly_")
        if (data.startsWith('#') || data.isBlank()) return null
        val fields = data.split('\t')
        require(fields.size == 7)
        val host = fields[0].removePrefix(".").lowercase()
        if (fields[2] != "/") return null
        if (site == Website.BILIBILI) {
            if (fields[5] != "SESSDATA" || (host != "api.bilibili.com" &&
                    !(host == "bilibili.com" && fields[1] == "TRUE"))) return null
        } else if (host != "www.douyin.com" && !(host == "douyin.com" && fields[1] == "TRUE")) return null
        require(fields[1] in setOf("TRUE", "FALSE") && fields[3] in setOf("TRUE", "FALSE"))
        val expiry = fields[4].toLong()
        if (expiry != 0L && expiry <= System.currentTimeMillis() / 1000) return null
        return data
    }

    private fun parse(stored: String): String {
        val value = stored.substringAfter('\n')
        require(value.length in 1..65536)
        val pairs = if (stored.startsWith("file\n")) value.lineSequence().mapNotNull(::acceptedRow).map { line ->
            val fields = line.split('\t')
            fields[5] + "=" + fields[6]
        }.toList() else {
            require(value.none(Char::isISOControl))
            require(value.length <= 16384)
            value.replaceFirst(Regex("(?i)^cookie:"), "").split(';').map { it.trim() }
        }
        if (site == Website.BILIBILI) {
            val session = requireNotNull(pairs.singleOrNull { it.startsWith("SESSDATA=") })
            require(session.matches(Regex("SESSDATA=[!-:<-~]{1,16375}")))
            return session
        }
        require(pairs.isNotEmpty() && pairs.all { it.matches(Regex("[A-Za-z0-9_.-]{1,128}=[!-:<-~]*")) })
        return pairs.joinToString("; ").also { require(it.length <= 16384) }
    }
}

fun DouyinCookies(path: Path, protection: DataProtection) = SiteCookies(Website.DOUYIN, path, protection)
