// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.nio.file.*
import kotlinx.serialization.json.Json
import org.leviamedia.core.*

// Independent of task rows, so a failed preview never becomes a download.
class LookupLog(private val path: Path, private val protection: DataProtection) {
    @Volatile var entries: List<LookupFailure> = emptyList()
        private set

    @Synchronized internal fun restore(now: Long) {
        if (!Files.isRegularFile(path)) return
        val saved = runCatching {
            taskJson.decodeFromString<List<LookupFailure>>(protection.decrypt(Files.readAllBytes(path)).decodeToString())
        }.getOrNull() ?: return
        entries = Diagnostics.recentLookups(saved, now)
        if (entries != saved) runCatching { persist() }
    }

    @Synchronized internal fun record(event: LookupFailure) {
        entries = Diagnostics.recentLookups(entries + event, event.timestamp)
        // A storage failure must not replace the original error. Keep the in-memory report available.
        runCatching { persist() }
    }

    @Synchronized internal fun clear() {
        Files.deleteIfExists(path)
        entries = emptyList()
    }

    private fun persist() {
        if (entries.isEmpty()) return clear()
        val bytes = protection.encrypt(Json.encodeToString(entries).encodeToByteArray())
        val temp = Files.createTempFile(path.parent, "lookup-", ".tmp")
        try {
            Files.write(temp, bytes)
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temp) }
    }
}
