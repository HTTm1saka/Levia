// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.database.sqlite.transaction
import org.foss.youtube.next.YoutubeDL
import org.tukaani.xz.SingleXZInputStream
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.leviamedia.core.*
import org.leviamedia.local.*

class AndroidTasks(context: Context) : TaskTable {
    private val db = context.openOrCreateDatabase("queue.db", Context.MODE_PRIVATE, null)

    init {
        db.execSQL("CREATE TABLE IF NOT EXISTS tasks (id TEXT PRIMARY KEY, data TEXT NOT NULL)")
    }

    override fun load(): List<String> = db.rawQuery("SELECT data FROM tasks ORDER BY rowid DESC", null).use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(0)) }
    }

    override fun save(id: String, data: String) {
        db.execSQL("INSERT INTO tasks(id,data) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET data=excluded.data",
            arrayOf(id, data))
    }

    override fun saveAll(records: Map<String, String>) {
        if (records.isEmpty()) return
        db.transaction {
            for ((id, data) in records) save(id, data)
        }
    }

    override fun remove(id: String) {
        db.delete("tasks", "id=?", arrayOf(id))
    }

    override fun close() = db.close()
}

class AndroidFiles(private val resolver: ContentResolver,
                   private val reservations: java.nio.file.Path? = null,
                   private val subfolder: String = "") : Publisher {
    private companion object { val gate = Mutex() }

    override fun forTask(task: TaskSpec): Publisher = if (task.source.website != Website.DOUYIN) this
        else AndroidFiles(resolver, reservations, "Douyin/" + (task.options.albumDirectory?.plus("/") ?: ""))

    override fun reserveAlbum(date: String): AlbumReservation {
        val root = Files.createDirectories(requireNotNull(reservations).resolve("album-claims"))
        return allocateAlbum(date, root, directory = false) { name ->
            resolver.query(collection, arrayOf(nameColumn), MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                arrayOf(directory + "Douyin/$name/"), null)?.use { it.moveToFirst() }
                ?: throw LeviaException(FailureCode.STORAGE)
        }
    }
    private val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    private val nameColumn = MediaStore.MediaColumns.DISPLAY_NAME
    private val directory = Environment.DIRECTORY_DOWNLOADS + "/Raven/" + subfolder

    override fun open(artifact: Artifact): java.io.InputStream {
        val uri = Uri.parse(artifact.location)
        require(uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY)
        return resolver.openInputStream(uri) ?: throw LeviaException(FailureCode.STORAGE)
    }

    override suspend fun publish(file: java.nio.file.Path, base: String, extension: String): Artifact = gate.withLock {
        var collision = 0
        var name: String
        do {
            name = OutputNames.candidate(base, extension, collision++)
            val selection = "$nameColumn=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
            val exists = resolver.query(collection, arrayOf(nameColumn), selection, arrayOf(name, directory), null)
                ?.use { it.moveToFirst() } ?: throw LeviaException(FailureCode.STORAGE)
        } while (exists)
        val values = ContentValues().apply {
            put(nameColumn, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                ?: "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, directory)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw LeviaException(FailureCode.STORAGE)
        try {
            val bytes = resolver.openOutputStream(uri)?.use { Files.copy(file, it) }
            if (bytes != Files.size(file)) throw LeviaException(FailureCode.VERIFICATION)
            // MediaStore may defer indexing SIZE until the pending row becomes visible.
            val actualSize = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
            if (actualSize != bytes) throw LeviaException(FailureCode.VERIFICATION)
            val hash = resolver.openInputStream(uri)?.use { it.sha256() }
            if (hash == null || hash != Files.newInputStream(file).use { it.sha256() }) {
                throw LeviaException(FailureCode.VERIFICATION)
            }
            val storedName = resolver.query(uri, arrayOf(nameColumn), null, null, null)
                ?.use {
                    if (!it.moveToFirst()) throw LeviaException(FailureCode.STORAGE)
                    it.getString(0)
                } ?: throw LeviaException(FailureCode.STORAGE)
            if (subfolder.isNotEmpty() && name != storedName) throw LeviaException(FailureCode.STORAGE)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            if (resolver.update(uri, values, null, null) != 1) throw LeviaException(FailureCode.STORAGE)
            Artifact(storedName, uri.toString(), bytes, hash)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}

// The upstream initializer copies the raw resource on install or upgrade.
// Replace it atomically so an interrupted first launch can retry from XZ.
internal fun prepareZipApp(archive: Path) {
    Files.newInputStream(archive).buffered().use { input ->
        input.mark(2)
        if (input.read() == 'P'.code && input.read() == 'K'.code) return
        input.reset()
        val temp = Files.createTempFile(archive.parent, "yt-dlp", ".tmp")
        try {
            ZipInputStream(SingleXZInputStream(input)).use { source ->
                ZipOutputStream(Files.newOutputStream(temp).buffered()).use { output ->
                    output.setLevel(9)
                    var hasMain = false
                    while (true) {
                        val entry = source.nextEntry ?: break
                        if (entry.name == "__main__.py") hasMain = true
                        output.putNextEntry(ZipEntry(entry.name))
                        source.copyTo(output)
                        output.closeEntry()
                    }
                    check(hasMain) { "Missing yt-dlp entry point" }
                }
            }
            Files.move(temp, archive, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}

fun prepareComponents(context: Context, route: (String) -> String = SystemRoute(context)): LocalComponents {
    val root = context.noBackupFilesDir.toPath()
    val bin = Paths.get(context.applicationInfo.nativeLibraryDir)
    runBlocking { YoutubeDL.initializeLib(context) }
    val engineRoot = root.resolve(YoutubeDL.baseName)
    val archive = engineRoot.resolve(YoutubeDL.ytdlpDirName).resolve(YoutubeDL.ytdlpBin)
    prepareZipApp(archive)
    val python = engineRoot.resolve("packages/python/usr")
    val sharedLibraries = "${python.resolve("lib")}:${YoutubeDL.getFFLibPath()}"
    val aria = bin.resolve("libaria2c.so").takeIf { Files.isExecutable(it) }
    val bridge = root.resolve("levia_engine.py")
    context.assets.open("levia_engine.py").use { input ->
        Files.newOutputStream(bridge).use { input.copyTo(it) }
    }
    val environment = mapOf(
        "LD_LIBRARY_PATH" to sharedLibraries,
        "PATH" to "/system/bin:$bin",
        "PYTHONHOME" to python.toString(),
        "HOME" to root.toString(),
        "LEVIA_ARIA_LIB" to sharedLibraries,
        "SSL_CERT_FILE" to YoutubeDL.getCaCertPath(),
    )
    return LocalComponents(
        bin.resolve("libpython.so"), archive,
        null, "quickjs:$bin/libqjs-cli.so", YoutubeDL.getFFmpegBinary().toPath(), YoutubeDL.getFFprobeBinary().toPath(),
        bridge, LocalProcesses(environment, systemRoute = route), onePass = true, aria2c = aria,
        browserPlayback = { id -> browserPlayback(context.applicationContext, id) },
    )
}

fun createQueue(context: Context): TaskQueue {
    val downloads = Files.createDirectories(context.noBackupFilesDir.toPath().resolve("work"))
    val engine = prepareComponents(context)
    val protection = AndroidProtection()
    val pipeline = Pipeline(downloads, engine, AndroidFiles(context.contentResolver, downloads.parent),
        DouyinCookies(downloads.parent.resolve("douyin.dat"), protection),
        SiteCookies(Website.BILIBILI, downloads.parent.resolve("bilibili.dat"), protection))
    return TaskQueue(ProtectedTasks(AndroidTasks(context), protection), pipeline, 2,
        appBuild = appBuildId(), lookupLog = LookupLog(downloads.parent.resolve("lookups.dat"), protection))
}
