// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

object OutputNames {
    private val reservedNames = Regex(
        "^(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])$",
        RegexOption.IGNORE_CASE,
    )
    private val extensionPattern = Regex("[a-z0-9]{1,12}")

    fun base(spec: TaskSpec, title: String?): String = when (spec.source.website) {
        Website.X -> spec.created.localFileBase
        else -> sanitize(title.orEmpty()).ifEmpty { spec.created.localFileBase }
    }

    fun candidate(base: String, extension: String, collision: Int, partBytes: Int = 180): String {
        val normalizedExtension = extension.lowercase()
        require(extensionPattern.matches(normalizedExtension))
        require(collision >= 0)
        val suffix = if (collision == 0) "" else "_" + collision.toString().padStart(2, '0')
        val ending = "$suffix.$normalizedExtension"
        val limit = partBytes - ending.length
        require(limit >= 1)
        val stem = truncate(sanitize(base), limit).trimEnd('.', ' ').ifEmpty { "_" }
        return stem + ending
    }

    fun sanitize(value: String): String {
        val clean = buildString {
            for (symbol in value) {
                append(
                    if (symbol in charArrayOf('<', '>', ':', '"', '/', '\\', '|', '?', '*') ||
                        symbol.isISOControl() || symbol in '\u202A'..'\u202E' || symbol in '\u2066'..'\u2069'
                    ) '_' else symbol,
                )
            }
        }.trim(' ', '.')
        return if (reservedNames.matches(clean.substringBefore('.').trimEnd())) "_$clean" else clean
    }

    private fun truncate(value: String, byteLimit: Int): String {
        var index = 0
        var bytes = 0
        while (index < value.length) {
            val symbol = value[index]
            val pair = symbol.isHighSurrogate() && value.getOrNull(index + 1)?.isLowSurrogate() == true
            val bytesForSymbol = when {
                pair -> 4
                symbol.code < 128 -> 1
                symbol.code < 2048 -> 2
                else -> 3
            }
            if (bytes + bytesForSymbol > byteLimit) break
            bytes += bytesForSymbol
            index += if (pair) 2 else 1
        }
        return value.substring(0, index)
    }
}
