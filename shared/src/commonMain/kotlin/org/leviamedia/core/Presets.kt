// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlinx.serialization.Serializable

@Serializable
enum class Quality(val label: Label, val maxHeight: Int? = null) {
    BEST(Label.BEST), BALANCED(Label.BALANCED, 1080), COMPACT(Label.COMPACT, 720),
    DATA_SAVER(Label.DATA_SAVER, 480), AUDIO(Label.AUDIO)
}

@Serializable
enum class Reception(val label: Label) { ASK(Label.ASK), QUICK(Label.QUICK), DETAILS(Label.DETAILS) }

@Serializable
data class SitePreset(
    val action: Reception = Reception.ASK,
    val quality: Quality = Quality.BEST,
    val format: OutputFormat? = null,
    val nameTemplate: String = "{title}",
    val preferClean: Boolean = true,
    val useBiliCookie: Boolean = false,
) {
    init {
        require(nameTemplate.length in 1..160)
        require(nameTemplate.none { it.isISOControl() || it in "\\/:*?\"<>|" } && ".." !in nameTemplate)
        require(NameTemplate.valid(nameTemplate))
    }

    fun snapshot() = DownloadOptions(format = format, quality = quality, nameTemplate = nameTemplate, preferClean = preferClean)
}

fun Website.defaultPreset() = if (this == Website.DOUYIN) SitePreset(nameTemplate = "{download_date}") else SitePreset()

object NameTemplate {
    private val key = Regex("""\{([a-z_]+)\}""")
    private val keys = setOf("title", "platform", "id", "download_date", "resolution", "fps", "codec", "type", "index")

    fun valid(value: String): Boolean {
        val remainder = key.replace(value, "")
        return value.isNotBlank() && '{' !in remainder && '}' !in remainder &&
            key.findAll(value).all { it.groupValues[1] in keys }
    }

    fun render(spec: TaskSpec, media: MediaItem, stream: MediaStream?): String {
        if (spec.source.website == Website.X || media.website == Website.X) return spec.created.localFileBase
        if (spec.options.albumDirectory != null) return requireNotNull(spec.options.mediaIndex).toString().padStart(spec.options.albumDigits, '0')
        val values = mapOf(
            "title" to media.title, "platform" to spec.source.website.name, "id" to media.id,
            "download_date" to spec.created.localFileBase, "resolution" to stream?.height?.let { "${it}p" },
            "fps" to stream?.fps?.toString(), "codec" to stream?.videoCodec, "type" to media.type.kind.name,
            "index" to spec.options.mediaIndex?.toString(),
        )
        val rendered = key.replace(spec.options.nameTemplate) { match ->
            values[match.groupValues[1]]?.takeIf { it.isNotBlank() } ?: spec.created.localFileBase
        }
        return OutputNames.base(spec, rendered)
    }
}
