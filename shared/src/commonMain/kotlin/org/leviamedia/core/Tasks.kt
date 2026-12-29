// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlinx.serialization.Serializable

@Serializable
data class TaskCreation(val instantMillis: Long, val zoneId: String, val localFileBase: String) {
    init {
        require(localFileBase.matches(Regex("[0-9]{12}")))
    }
}

fun interface TaskClock {
    fun now(): TaskCreation
}

@Serializable
data class TaskSpec(
    val id: String,
    val source: SourceLink,
    val created: TaskCreation,
    val options: DownloadOptions,
) {
    init {
        require(id.matches(Regex("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")))
    }
}

@Serializable
enum class Stage {
    QUEUED, RESOLVING, READY, DOWNLOADING, MERGING, CONVERTING, FINALIZING,
    PAUSING, PAUSED, RETRY_WAIT, CANCELING, COMPLETED, CANCELED, FAILED
}

val Stage.isActive: Boolean
    get() = when (this) {
        Stage.PAUSED, Stage.FAILED, Stage.CANCELED, Stage.COMPLETED -> false
        else -> true
    }

/** Progress belongs to the displayed transfer, never to the whole batch. */
data class QueueActivity(val stage: Stage, val percent: Int?, val multiple: Boolean)

fun List<TaskState>.queueActivity(): QueueActivity? {
    var primary: TaskState? = null
    var count = 0
    for (task in this) {
        if (!task.stage.isActive) continue
        count++
        // Rows are newest first, so queued items often precede the transfer holding a slot.
        if (primary == null || task.stage.priority > primary.stage.priority) primary = task
        if (count > 1 && primary.stage == Stage.DOWNLOADING) break
    }
    val current = primary ?: return null
    val percent = if (current.stage == Stage.DOWNLOADING) current.progress?.fraction?.let { (it * 100).toInt() } else null
    return QueueActivity(current.stage, percent, count > 1)
}

private val Stage.priority: Int
    get() = when (this) {
        Stage.DOWNLOADING -> 2
        Stage.QUEUED, Stage.RETRY_WAIT, Stage.CANCELING, Stage.PAUSING -> 0
        else -> 1
    }

@Serializable
data class Progress(
    val bytes: Long? = null,
    val totalBytes: Long? = null,
    val bytesPerSecond: Long? = null,
    val secondsRemaining: Long? = null,
    val gif: GifReport? = null,
) {
    val fraction: Float?
        get() = if (bytes != null && totalBytes != null && totalBytes > 0 && bytes in 0..totalBytes) {
            (bytes.toDouble() / totalBytes).toFloat()
        } else {
            null
        }
}

@Serializable
enum class FailureCode {
    GIF_LIMIT, GIF_CACHE,
    INVALID_LINK, PRIVATE_NETWORK, VPN_ROUTE, SYSTEM_PROXY, TLS, COMPONENT_UNAVAILABLE, NETWORK, UNAVAILABLE, SELECTION,
    MIXED_AUDIO, INCOMPATIBLE, REMOVED, SUBTITLE, UNSUPPORTED, STORAGE, PROCESS, VERIFICATION, INTERRUPTED, CLEANUP, COOKIE_INVALID, DENIED, DELETED, PARSER, UNSUPPORTED_WORK
}

class LeviaException(val code: FailureCode, val detail: NetworkDetail? = null) : Exception(code.name)

@Serializable
data class Artifact(val name: String, val location: String, val bytes: Long, val sha256: String? = null)

@Serializable
data class CachedStream(val relativeName: String, val size: Long, val sha256: String) {
    init {
        require(relativeName == "local.media" || relativeName.matches(Regex("""subtitle\.[a-z0-9]{1,6}""")) ||
            relativeName.matches(Regex("""stream-[01]-[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}/raw\.[a-z0-9]{1,12}""")))
        require(size > 0 && sha256.matches(Regex("[a-f0-9]{64}")))
    }
}

@Serializable
data class SourceCheckpoint(
    val streams: List<CachedStream>,
    val base: String,
    val format: OutputFormat,
    val mergeAsMp4: Boolean = false, // Read legacy checkpoints only.
    val subtitle: CachedStream? = null,
) {
    init {
        require(streams.size in 1..2)
    }
}

@Serializable
data class TaskState(
    val spec: TaskSpec,
    val stage: Stage = Stage.QUEUED,
    val progress: Progress? = null,
    val failure: FailureCode? = null,
    val artifacts: List<Artifact> = emptyList(),
    val attempt: Int = 0,
    val revision: Long = 0,
    val events: List<TaskEvent> = emptyList(),
    val requests: List<RequestTrace> = emptyList(),
    val checkpoint: SourceCheckpoint? = null,
    val previousArtifacts: List<Artifact> = emptyList(),
    val gifReport: GifReport? = null,
)

fun interface LinkNormalizer {
    fun parse(text: String): List<SourceLink>
}
