// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import com.sun.jna.platform.win32.Crypt32Util
import org.leviamedia.core.*
import org.leviamedia.local.*

object WindowsProtection : DataProtection {
    override fun encrypt(data: ByteArray): ByteArray = Crypt32Util.cryptProtectData(data)
    override fun decrypt(data: ByteArray): ByteArray = Crypt32Util.cryptUnprotectData(data)
}

class WindowsTasks(path: Path) : TaskTable {
    private val db = DriverManager.getConnection("jdbc:sqlite:$path")
    private val upsert = "INSERT INTO tasks(id,data) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET data=excluded.data"

    init {
        db.createStatement().use {
            it.execute("PRAGMA secure_delete=ON")
            it.execute("CREATE TABLE IF NOT EXISTS tasks (id TEXT PRIMARY KEY, data TEXT NOT NULL)")
        }
    }

    override fun load(): List<String> = db.createStatement().use { statement ->
        statement.executeQuery("SELECT data FROM tasks ORDER BY rowid DESC").use { rows ->
            buildList { while (rows.next()) add(rows.getString(1)) }
        }
    }

    override fun save(id: String, data: String) {
        db.prepareStatement(upsert).use {
            it.setString(1, id)
            it.setString(2, data)
            it.executeUpdate()
        }
    }

    override fun saveAll(records: Map<String, String>) {
        if (records.isEmpty()) return
        db.autoCommit = false
        try {
            db.prepareStatement(upsert).use { statement ->
                for ((id, data) in records) {
                    statement.setString(1, id)
                    statement.setString(2, data)
                    statement.executeUpdate()
                }
            }
            db.commit()
        } catch (error: Throwable) {
            db.rollback()
            throw error
        } finally {
            db.autoCommit = true
        }
    }

    override fun remove(id: String) {
        db.prepareStatement("DELETE FROM tasks WHERE id=?").use {
            it.setString(1, id)
            it.executeUpdate()
        }
    }

    override fun close() = db.close()
}

class WindowsFiles(private val destination: () -> Path) : Publisher {
    private fun douyin(): Path {
        val root = Files.createDirectories(destination()).toRealPath()
        val child = Files.createDirectories(root.resolve("Douyin"))
        if (child.toRealPath() != child) throw LeviaException(FailureCode.STORAGE)
        return child
    }

    override fun reserveAlbum(date: String) = allocateAlbum(date, douyin(), directory = true)

    override fun forTask(task: TaskSpec): Publisher {
        if (task.source.website != Website.DOUYIN) return this
        val root = douyin()
        val folder = task.options.albumDirectory?.let { root.resolve(it) } ?: root
        if (folder != folder.toRealPath()) throw LeviaException(FailureCode.STORAGE)
        return WindowsFiles { folder }
    }

    override fun open(artifact: Artifact): java.io.InputStream {
        val file = Path.of(artifact.location)
        require(Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS))
        return Files.newInputStream(file)
    }

    override suspend fun publish(file: Path, base: String, extension: String): Artifact {
        val folder = Files.createDirectories(destination()).toRealPath()
        val temp = Files.createTempFile(folder, ".levia-", ".part")
        try {
            Files.newOutputStream(temp).use { Files.copy(file, it) }
            if (Files.mismatch(temp, file) != -1L) throw LeviaException(FailureCode.VERIFICATION)
            val size = Files.size(temp)
            val hash = Files.newInputStream(temp).use { it.sha256() }
            var collision = 0
            while (true) {
                val name = OutputNames.candidate(base, extension, collision)
                val target = folder.resolve(name)
                try {
                    Files.move(temp, target)
                    return Artifact(name, target.toString(), size, hash)
                } catch (_: FileAlreadyExistsException) {
                    collision++
                }
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
