// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import org.ravenmedia.local.LocalComponents
import org.ravenmedia.local.LocalProcesses

fun components(privateRoot: Path): LocalComponents {
    val root = System.getProperty("raven.tools")?.let { Path.of(it) }
        ?: Path.of(System.getProperty("compose.application.resources.dir")).resolve("components")
    val python = root.resolve("python")
    val bin = root.resolve("ffmpeg/ffmpeg-9.1-essentials_build/bin")
    val bridge = privateRoot.resolve("raven_engine.py")
    Files.createDirectories(privateRoot)
    LocalComponents::class.java.getResourceAsStream("/raven_engine.py")!!.use {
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
        windowsProcesses(environment),
    )
}

fun windowsProcesses(environment: Map<String, String>) = LocalProcesses(environment) { process ->
    process.descendants().use { children -> children.forEach { it.destroyForcibly() } }
    process.destroyForcibly()
}
