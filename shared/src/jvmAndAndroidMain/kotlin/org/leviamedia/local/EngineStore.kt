// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal data class EngineRelease(val version: String, val hash: String, val size: Int) {
    init {
        require(validVersion(version) && hash.matches(Regex("[0-9a-f]{64}")) && size in 1..16_777_216)
    }
    val url get() = "https://github.com/yt-dlp/yt-dlp/releases/download/$version/yt-dlp"

    companion object {
        fun validVersion(value: String) = value.matches(Regex("""20\d\d\.\d\d\.\d\d""")) &&
            runCatching { LocalDate.parse(value.replace('.', '-')) }.isSuccess

        fun parse(body: String): EngineRelease {
            val row = Json.parseToJsonElement(body).jsonObject
            require(row["draft"] == JsonPrimitive(false) && row["prerelease"] == JsonPrimitive(false))
            val asset = row.getValue("assets").jsonArray.map { it.jsonObject }
                .single { it.string("name") == "yt-dlp" }
            val digest = requireNotNull(asset.string("digest"))
            require(digest.startsWith("sha256:"))
            val release = EngineRelease(requireNotNull(row.string("tag_name")), digest.drop(7),
                asset.getValue("size").jsonPrimitive.int)
            require(asset.string("browser_download_url") == release.url)
            return release
        }
    }
}

internal class EngineRateLimit(val reset: java.time.Instant? = null) : Exception()

internal object EngineSource {
    suspend fun latest() = EngineRelease.parse(read(
        "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest", 1024 * 1024, false
    ).decodeToString())

    suspend fun download(release: EngineRelease) = read(release.url, release.size, true)

    private suspend fun read(address: String, limit: Int, asset: Boolean): ByteArray {
        var url = URL(address)
        repeat(3) {
            currentCoroutineContext().ensureActive()
            val http = url.openConnection() as HttpURLConnection
            try {
                http.instanceFollowRedirects = false
                http.connectTimeout = 10000
                http.readTimeout = 15000
                http.setRequestProperty("User-Agent", "Levia")
                http.setRequestProperty("Accept-Encoding", "identity")
                val code = http.responseCode
                if (asset && code in listOf(301, 302, 303, 307, 308)) {
                    url = URL(http.getHeaderField("Location"))
                    require(url.protocol == "https" && url.userInfo == null && url.port == -1 &&
                        url.host in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com"))
                } else {
                    if (code == 429 || code == 403 && (http.getHeaderField("X-RateLimit-Remaining") == "0" ||
                            http.getHeaderField("Retry-After") != null)) {
                        throw EngineRateLimit(retryTime(http.getHeaderField("X-RateLimit-Reset"), http.getHeaderField("Retry-After")))
                    }
                    if (code != 200) throw java.io.IOException()
                    require(http.contentLengthLong <= limit)
                    return http.inputStream.use { input ->
                        val data = ByteArray(limit + 1)
                        var length = 0
                        while (length <= limit) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(data, length, minOf(65536, data.size - length))
                            if (count < 0) break
                            length += count
                        }
                        require(length <= limit)
                        data.copyOf(length)
                    }
                }
            } finally { http.disconnect() }
        }
        error("Too many redirects")
    }
}

// Android may bundle a nightly build with an HHmmss suffix. Only the local
// baseline accepts it. Remote releases still require an exact stable date.
internal fun validBundledVersion(value: String): Boolean {
    if (!EngineRelease.validVersion(value.take(10))) return false
    return value.length == 10 || value.substring(10).matches(Regex("""\.(?:[01]\d|2[0-3])[0-5]\d[0-5]\d"""))
}

// Each extractor keeps its immutable LocalComponents snapshot until it exits.
internal class EngineStore(
    val root: Path,
    private val bundled: LocalComponents,
    private val inspect: suspend (LocalComponents, Path, Boolean) -> String =
        { tools, work, smoke -> YtDlp(tools).version(work, smoke) },
) {
    @Volatile var active = bundled
        private set
    val external get() = active !== bundled
    private val pointer = root.resolve("active")
    var version: String? = null
        private set
    private var base: String? = null

    private suspend fun probe(tools: LocalComponents, smoke: Boolean): String {
        val work = Files.createTempDirectory(root, "probe")
        return try { inspect(tools, work, smoke) } finally { work.toFile().deleteRecursively() }
    }

    suspend fun restore() {
        Files.createDirectories(root)
        val installed = probe(bundled, false)
        require(validBundledVersion(installed))
        base = installed
        version = installed
        if (Files.exists(pointer)) {
            val fields = Files.readAllLines(pointer)
            val release = EngineRelease(fields[0], fields[1], fields[2].toInt())
            if (release.version > installed) {
                val candidate = verify(root.resolve(release.hash), release)
                active = candidate
                version = release.version
            } else Files.delete(pointer)
        }
        // Only at first initialization, before any external archive has been leased.
        Files.newDirectoryStream(root).use { paths ->
            for (file in paths) if (file != active.ytDlpArchive &&
                file.fileName.toString().matches(Regex("[0-9a-f]{64}|stage.*[.]tmp"))) {
                runCatching { Files.deleteIfExists(file) }
            }
        }
    }

    private suspend fun verify(path: Path, release: EngineRelease): LocalComponents {
        require(Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            Files.size(path) == release.size.toLong())
        require(Files.newInputStream(path).use { it.sha256() } == release.hash)
        val candidate = bundled.copy(ytDlpArchive = path, ejsArchive = null)
        require(probe(candidate, true) == release.version)
        return candidate
    }

    suspend fun install(
        release: EngineRelease,
        allowed: () -> Boolean = { true },
        fetch: suspend (EngineRelease) -> ByteArray = EngineSource::download,
    ): Boolean {
        if (release.version <= requireNotNull(version)) return false
        val file = root.resolve(release.hash)
        val stage = Files.createTempFile(root, "stage", ".tmp")
        try {
            Files.write(stage, fetch(release))
            if (!allowed()) return false
            val candidate = verify(stage, release)
            currentCoroutineContext().ensureActive()
            if (!allowed()) return false
            if (Files.exists(file) && Files.newInputStream(file).use { it.sha256() } == release.hash) {
                Files.delete(stage)
            } else {
                Files.move(stage, file, ATOMIC_MOVE)
            }
            Files.write(stage, listOf(release.version, release.hash, release.size.toString()))
            Files.move(stage, pointer, ATOMIC_MOVE)
            active = candidate.copy(ytDlpArchive = file)
            version = release.version
            return true
        } finally { Files.deleteIfExists(stage) }
    }

    fun reset() {
        Files.deleteIfExists(pointer)
        active = bundled
        version = base
    }
}
