// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import java.nio.file.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.ravenmedia.core.*

class DouyinCookies(private val path: Path, private val protection: DataProtection) {
    private val timestamp = MutableStateFlow(if (Files.isRegularFile(path)) Files.getLastModifiedTime(path).toMillis() else null)
    val updated = timestamp.asStateFlow()

    @Synchronized fun replace(value: String, netscape: Boolean) {
        require(value.length in 1..65536)
        val stored = if (netscape) "file\n" + value.lineSequence().mapNotNull(::acceptedRow).joinToString("\n")
            else "header\n$value"
        parse(stored)
        val encrypted = protection.encrypt(stored.encodeToByteArray())
        val temp = Files.createTempFile(path.parent, "dy-", ".tmp")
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
    } catch (_: Exception) { throw RavenException(FailureCode.COOKIE_INVALID) }

    private fun acceptedRow(line: String): String? {
        val data = line.removePrefix("#HttpOnly_")
        if (data.startsWith('#') || data.isBlank()) return null
        val fields = data.split('\t')
        require(fields.size == 7)
        val host = fields[0].removePrefix(".").lowercase()
        if ((host != "www.douyin.com" && !(host == "douyin.com" && fields[1] == "TRUE")) ||
            fields[2] != "/") return null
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
            value.removePrefix("Cookie:").split(';').map { it.trim() }
        }
        require(pairs.isNotEmpty() && pairs.all { it.matches(Regex("[A-Za-z0-9_.-]{1,128}=[!-:<-~]*")) })
        return pairs.joinToString("; ").also { require(it.length <= 16384) }
    }
}
