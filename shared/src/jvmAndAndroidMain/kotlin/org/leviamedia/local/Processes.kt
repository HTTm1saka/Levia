// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.leviamedia.core.FailureCode
import org.leviamedia.core.LeviaException

class LocalProcesses(
    private val environment: Map<String, String>,
    private val systemRoute: ((String) -> String)? = null,
    private val terminate: (Process) -> Unit = { it.destroyForcibly() },
) {
    suspend fun execute(
        executable: Path,
        arguments: List<String>,
        directory: Path,
        timeoutMillis: Long,
        input: String? = null,
        select: (suspend (String) -> String)? = null,
        read: (String) -> Unit,
    ): Int = try {
        withTimeout(timeoutMillis) {
            withContext(Dispatchers.IO) {
                if (!Files.isRegularFile(executable)) throw LeviaException(FailureCode.COMPONENT_UNAVAILABLE)
                val process = try {
                    ProcessBuilder(listOf(executable.toString()) + arguments)
                        .directory(directory.toFile())
                        .redirectErrorStream(true)
                        .apply {
                            environment().clear()
                            environment().putAll(this@LocalProcesses.environment)
                            if (input != null && systemRoute != null) environment()["LEVIA_ROUTE_PIPE"] = "1"
                            environment()["TEMP"] = directory.toString()
                            environment()["TMP"] = directory.toString()
                            environment()["TMPDIR"] = directory.toString()
                        }
                        .start()
                } catch (_: IOException) {
                    throw LeviaException(FailureCode.COMPONENT_UNAVAILABLE)
                }
                try {
                    val control = process.outputStream.bufferedWriter(Charsets.UTF_8)
                    if (input != null) {
                        control.write(input + "\n")
                        control.flush()
                    }
                    if (input == null || (systemRoute == null && select == null)) control.close()
                    coroutineScope {
                        val worker = async(Dispatchers.IO) {
                            process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                                lines.forEach { line ->
                                    if (input != null && systemRoute != null && line.startsWith("LEVIA_ROUTE:")) {
                                        val answer = systemRoute(line.removePrefix("LEVIA_ROUTE:"))
                                        control.write(answer + "\n")
                                        control.flush()
                                    } else if (select != null && line.startsWith("LEVIA_SELECT:")) {
                                        val ids = select(line.removePrefix("LEVIA_SELECT:"))
                                        control.write(ids + "\n")
                                        control.flush()
                                    } else read(line)
                                }
                            }
                            process.waitFor()
                        }
                        try {
                            worker.await()
                        } finally {
                            if (!worker.isCompleted) {
                                withContext(NonCancellable + Dispatchers.IO) { terminate(process) }
                            }
                        }
                    }
                } finally {
                    if (process.isAlive) terminate(process)
                    runCatching { process.outputStream.close() }
                }
            }
        }
    } catch (_: TimeoutCancellationException) {
        throw LeviaException(FailureCode.INTERRUPTED)
    }
}

data class LocalComponents(
    val python: Path,
    val ytDlpArchive: Path,
    val ejsArchive: Path?,
    val jsRuntime: String?,
    val ffmpeg: Path,
    val ffprobe: Path,
    val bridge: Path,
    val processes: LocalProcesses,
    val onePass: Boolean = false,
    val aria2c: Path? = null,
    val browserPlayback: (suspend (String) -> String?)? = null,
)
