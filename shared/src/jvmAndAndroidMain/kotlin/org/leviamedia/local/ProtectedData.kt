// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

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
                val state = taskJson.decodeFromString<org.leviamedia.core.TaskState>(stored)
                save(state.spec.id, stored)
                stored
            }
        }
    }

    private fun protect(data: String): String {
        val ciphertext = protection.encrypt(data.encodeToByteArray())
        return "v1:" + Base64.getEncoder().encodeToString(ciphertext)
    }

    override fun save(id: String, data: String) = table.save(id, protect(data))

    override fun saveAll(records: Map<String, String>) =
        table.saveAll(records.mapValues { protect(it.value) })
}
