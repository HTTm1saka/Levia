// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import java.util.Base64

interface DataProtection {
    fun encrypt(data: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
}

class ProtectedTasks(
    private val table: TaskTable,
    private val protection: DataProtection,
) : TaskTable by table {
    override fun load(): List<String> {
        val records = table.load()
        return records.map { stored ->
            if (stored.startsWith("v1:")) {
                protection.decrypt(Base64.getDecoder().decode(stored.removePrefix("v1:"))).decodeToString()
            } else {
                // Internal prototype queues stored unencrypted JSON. Migrate on first read.
                val state = kotlinx.serialization.json.Json.decodeFromString<org.ravenmedia.core.TaskState>(stored)
                save(state.spec.id, stored)
                stored
            }
        }
    }

    override fun save(id: String, data: String) {
        val ciphertext = protection.encrypt(data.encodeToByteArray())
        table.save(id, "v1:" + Base64.getEncoder().encodeToString(ciphertext))
    }
}
