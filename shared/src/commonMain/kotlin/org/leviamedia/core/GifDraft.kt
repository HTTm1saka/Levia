// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.core

val gifLimits = listOf(1, 2, 5, 8, 10, 20, 50)

// Keep unfinished input separate from validated, serializable task snapshots.
data class GifDraft(
    val original: GifOptions,
    val limited: Boolean = original.sizeLimitMb != null,
    val custom: Boolean = limited && original.sizeLimitMb !in gifLimits,
    val mb: String = original.sizeLimitMb?.toString().orEmpty(),
    val width: String = original.width?.toString().orEmpty(),
    val fps: String = original.fps?.toString().orEmpty(),
    val preference: GifPreference = original.preference,
    val colors: Int = original.maxColors,
    val order: GifOrder = original.order,
) {
    val widthRange get() = (if (limited) 160 else 16)..8192
    val fpsRange get() = (if (limited) 8 else 1)..100
    val value: GifOptions? get() {
        val limit = if (limited) parseGifNumber(mb, 1..100) ?: return null else null
        val w = if (width.isEmpty()) null else parseGifNumber(width, widthRange) ?: return null
        val f = if (fps.isEmpty()) null else parseGifNumber(fps, fpsRange) ?: return null
        return original.copy(width = w, fps = f, sizeLimitMb = limit, preference = preference,
            maxColors = colors, order = order)
    }
}
