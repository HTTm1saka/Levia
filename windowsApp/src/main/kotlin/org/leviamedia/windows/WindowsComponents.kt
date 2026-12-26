// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import org.leviamedia.local.LocalComponents
import org.leviamedia.local.LocalProcesses

fun components(privateRoot: Path): LocalComponents {
    val root = System.getProperty("levia.tools")?.let { Path.of(it) }
        ?: Path.of(System.getProperty("compose.application.resources.dir")).resolve("components")
    val python = root.resolve("python")
    val bin = root.resolve("media")
    val bridge = privateRoot.resolve("levia_engine.py")
    Files.createDirectories(privateRoot)
    LocalComponents::class.java.getResourceAsStream("/levia_engine.py")!!.use {
        Files.copy(it, bridge, StandardCopyOption.REPLACE_EXISTING)
    }
    val environment = System.getenv().filterKeys {
        it.lowercase() in setOf("systemroot", "windir", "http_proxy", "https_proxy", "no_proxy", "all_proxy")
    }
    val node = root.resolve("node/node.exe").takeIf { Files.isRegularFile(it) }
    return LocalComponents(
        python.resolve("python.exe"),
        python.resolve("yt_dlp-2026.12.12-py3-none-any.whl"),
        python.resolve("yt_dlp_ejs-0.9.0-py3-none-any.whl"),
        node?.let { "node:$it" },
        bin.resolve("ffmpeg.exe"),
        bin.resolve("ffprobe.exe"),
        bridge,
        windowsProcesses(environment), onePass = true,
        browserPlayback = { id -> readPlayback(root.resolve("playback/Playback.exe"), id) },
    )
}

private suspend fun readPlayback(helper: Path, id: String): String? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!Files.isRegularFile(helper)) return@withContext null
        val temp = Files.createTempDirectory("levia-playback-")
        try {
            val env = System.getenv().filterKeys { it.lowercase() in setOf(
                "systemroot", "windir", "localappdata", "appdata", "userprofile", "programfiles",
                "programfiles(x86)", "programdata", "path"
            ) }
            var result: String? = null
            val code = windowsProcesses(env).execute(helper, emptyList(), temp, 21000, id) {
                if (it.startsWith("{") && it.length <= 12000) result = it
            }
            result.takeIf { code == 0 }
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                for (attempt in 1..8) {
                    if (temp.toFile().deleteRecursively()) break
                    kotlinx.coroutines.delay(150)
                }
            }
        }
    }

fun windowsProcesses(environment: Map<String, String>) = LocalProcesses(environment) { process ->
    process.descendants().use { children -> children.forEach { it.destroyForcibly() } }
    process.destroyForcibly()
}
