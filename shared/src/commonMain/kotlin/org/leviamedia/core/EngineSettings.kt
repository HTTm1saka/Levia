// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlinx.serialization.Serializable

@Serializable
enum class EngineOption(val token: String, val bounds: IntRange) {
    RATE("--limit-rate", 1024..1_000_000_000),
    TIMEOUT("--socket-timeout", 5..120),
    FRAGMENTS("--concurrent-fragments", 1..8),
    THREADS("-threads", 1..64),
    PROBE_BYTES("-probesize", 32768..100_000_000),
    ANALYZE_MICROS("-analyzeduration", 100000..60_000_000),
}

@Serializable
data class EngineSettings(val values: Map<EngineOption, Int> = emptyMap()) {
    init {
        require(values.all { (option, value) -> value in option.bounds })
        require(EngineOption.RATE !in values || (values[EngineOption.FRAGMENTS] ?: 1) == 1)
    }

    fun tokens(vararg allowed: EngineOption): List<String> = allowed.flatMap { option ->
        values[option]?.let { listOf(option.token, it.toString()) } ?: emptyList()
    }

    fun preview(): String = tokens(EngineOption.RATE, EngineOption.TIMEOUT, EngineOption.FRAGMENTS).joinToString(" ")

    companion object {
        fun parse(input: String, legacy: Boolean = false): EngineSettings {
            require(input.length <= 512)
            if (input.isBlank()) return EngineSettings()
            val tokens = input.trim().split(Regex("\\s+"))
            require(tokens.size % 2 == 0)
            val values = mutableMapOf<EngineOption, Int>()
            for ((name, raw) in tokens.chunked(2)) {
                val option = requireNotNull(EngineOption.entries.find { it.token == name })
                require(option !in values && raw.matches(Regex("[0-9]{1,10}")))
                values[option] = raw.toInt()
            }
            val download = values.filterKeys { it.token.startsWith("--") }
            require(legacy || download.size == values.size)
            return EngineSettings(download)
        }
    }
}
