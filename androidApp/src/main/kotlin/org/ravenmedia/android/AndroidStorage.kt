// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.android

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.nio.file.Files
import java.nio.file.Paths
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.ravenmedia.core.*
import org.ravenmedia.local.*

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

    override fun remove(id: String) {
        db.delete("tasks", "id=?", arrayOf(id))
    }

    override fun close() = db.close()
}

class AndroidFiles(private val resolver: ContentResolver) : Publisher {
    private val gate = Mutex()
    private val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    private val nameColumn = MediaStore.MediaColumns.DISPLAY_NAME
    private val directory = Environment.DIRECTORY_DOWNLOADS + "/Raven/"

    override fun open(artifact: Artifact): java.io.InputStream {
        val uri = Uri.parse(artifact.location)
        require(uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY)
        return resolver.openInputStream(uri) ?: throw RavenException(FailureCode.STORAGE)
    }

    override suspend fun publish(file: java.nio.file.Path, base: String, extension: String): Artifact = gate.withLock {
        var collision = 0
        var name: String
        do {
            name = OutputNames.candidate(base, extension, collision++)
            val selection = "$nameColumn=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
            val exists = resolver.query(collection, arrayOf(nameColumn), selection, arrayOf(name, directory), null)
                ?.use { it.moveToFirst() } ?: throw RavenException(FailureCode.STORAGE)
        } while (exists)
        val values = ContentValues().apply {
            put(nameColumn, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                ?: "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, directory)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw RavenException(FailureCode.STORAGE)
        try {
            val bytes = resolver.openOutputStream(uri)?.use { Files.copy(file, it) }
            if (bytes != Files.size(file)) throw RavenException(FailureCode.VERIFICATION)
            // MediaStore may defer indexing SIZE until the pending row becomes visible.
            val actualSize = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
            if (actualSize != bytes) throw RavenException(FailureCode.VERIFICATION)
            val hash = resolver.openInputStream(uri)?.use { it.sha256() }
            if (hash == null || hash != Files.newInputStream(file).use { it.sha256() }) {
                throw RavenException(FailureCode.VERIFICATION)
            }
            val storedName = resolver.query(uri, arrayOf(nameColumn), null, null, null)
                ?.use {
                    if (!it.moveToFirst()) throw RavenException(FailureCode.STORAGE)
                    it.getString(0)
                } ?: throw RavenException(FailureCode.STORAGE)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            if (resolver.update(uri, values, null, null) != 1) throw RavenException(FailureCode.STORAGE)
            Artifact(storedName, uri.toString(), bytes, hash)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}

fun prepareComponents(context: Context, route: (String) -> String = SystemRoute(context)): LocalComponents {
    val root = context.noBackupFilesDir.toPath()
    val bin = Paths.get(context.applicationInfo.nativeLibraryDir)
    val packages = root.resolve("youtubedl-android/packages")
    val python = packages.resolve("python/usr")
    YoutubeDL.init(context)
    FFmpeg.init(context)
    // Optional acceleration must never prevent normal downloads, conversion or startup.
    val aria = try {
        Aria2c.init(context)
        bin.resolve("libaria2c.so").takeIf { Files.isExecutable(it) }
    } catch (_: Exception) {
        null
    }
    val bridge = root.resolve("raven_engine.py")
    context.assets.open("raven_engine.py").use { input ->
        Files.newOutputStream(bridge).use { input.copyTo(it) }
    }
    val environment = mapOf(
        "LD_LIBRARY_PATH" to "$python/lib:$packages/ffmpeg/usr/lib",
        "PATH" to "/system/bin:$bin",
        "PYTHONHOME" to python.toString(),
        "HOME" to root.toString(),
        // The aria2c AAR shares libz.so.1 with the bundled Python runtime.
        "RAVEN_ARIA_LIB" to "$packages/aria2c/usr/lib:$python/lib",
        "SSL_CERT_FILE" to "$python/etc/tls/cert.pem",
    )
    return LocalComponents(
        bin.resolve("libpython.so"), root.resolve("youtubedl-android/yt-dlp/yt-dlp"),
        null, "quickjs:$bin/libqjs.so", bin.resolve("libffmpeg.so"), bin.resolve("libffprobe.so"),
        bridge, LocalProcesses(environment, systemRoute = route), onePass = true, aria2c = aria,
    )
}

fun createQueue(context: Context): TaskQueue {
    val downloads = Files.createDirectories(context.noBackupFilesDir.toPath().resolve("work"))
    val engine = prepareComponents(context)
    val pipeline = Pipeline(downloads, engine, AndroidFiles(context.contentResolver), localName = { token ->
        context.contentResolver.query(Uri.parse(token), arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: ""
    }) { token, target ->
        val uri = Uri.parse(token)
        if (uri.scheme != "content") throw RavenException(FailureCode.INVALID_LINK)
        val stream = context.contentResolver.openInputStream(uri) ?: throw RavenException(FailureCode.STORAGE)
        stream.use { input -> Files.newOutputStream(target).use { input.copyTo(it) } }
    }
    return TaskQueue(ProtectedTasks(AndroidTasks(context), AndroidProtection()), pipeline, 2,
        appBuild = appBuildId())
}
