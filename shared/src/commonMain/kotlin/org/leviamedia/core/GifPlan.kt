// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.core

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.sqrt

enum class GifPreference { BALANCED, CLARITY, MOTION, CUSTOM }
enum class GifOrder { BALANCED, WIDTH_FIRST, FPS_FIRST }

fun parseGifNumber(raw: String, range: IntRange): Int? =
    raw.takeIf { it.length in 1..range.last.toString().length && it.all { c -> c in '0'..'9' } }
        ?.toIntOrNull()?.takeIf { it in range }

val GifOptions.limitBytes get() = sizeLimitMb?.times(1_000_000L)

@Serializable
data class GifParams(val width: Int, val fps: Int?, val colors: Int)

@Serializable
data class GifReport(val params: GifParams, val sizes: List<Long>, val height: Int? = null, val bytes: Long? = null)

// Every refinement stays between the best accepted point and a rejected point
// that dominates it. A rejected refinement never displaces the saved candidate.
class GifPlan(options: GifOptions, sourceWidth: Int, private val sourceRate: Double?) {
    private val limit = requireNotNull(options.limitBytes)
    private val order = when (options.preference) {
        GifPreference.CLARITY -> GifOrder.FPS_FIRST
        GifPreference.MOTION -> GifOrder.WIDTH_FIRST
        GifPreference.CUSTOM -> options.order
        else -> GifOrder.BALANCED
    }
    private val start = GifParams(minOf(sourceWidth, options.width ?: sourceWidth),
        options.fps?.takeIf { sourceRate == null || it < sourceRate },
        if (options.preference == GifPreference.CUSTOM) options.maxColors else 256)
    private val floor = GifParams(minOf(160, start.width),
        if ((sourceRate ?: start.fps?.toDouble() ?: 0.0) > 8) 8 else start.fps, 64)
    private val tried = mutableSetOf<GifParams>()
    private var rejected: GifParams? = null
    var best: GifParams? = null
        private set
    var next: GifParams? = start
        private set

    private fun rate(p: GifParams) = p.fps?.toDouble() ?: sourceRate ?: 1.0

    fun record(bytes: Long): Boolean {
        require(bytes > 0)
        val point = requireNotNull(next)
        check(tried.add(point))
        val fits = bytes <= limit
        if (fits) best = point else rejected = point
        val good = best
        next = when {
            tried.size >= 5 || fits && (bytes == limit || point == start) -> null
            good != null -> {
                val high = requireNotNull(rejected)
                val w = (good.width + high.width) / 2
                val f = ((rate(good) + rate(high)) / 2).toInt()
                val c = if (high.colors >= good.colors * 4) good.colors * 2 else good.colors
                val mid = GifParams(w, if (f > rate(good)) f else good.fps, c)
                listOf(mid, mid.copy(width = high.width), mid.copy(fps = high.fps), mid.copy(colors = high.colors))
                    .firstOrNull { it !in tried }
            }
            point == floor -> null
            tried.size == 4 -> floor
            else -> reduce(point, limit.toDouble() / bytes).takeUnless { it in tried } ?: floor
        }
        return fits
    }

    private fun reduce(p: GifParams, ratio: Double): GifParams {
        val target = p.width.toDouble() * p.width * rate(p) * ratio
        val w = when (order) {
            GifOrder.BALANCED -> p.width * ratio.pow(1.0 / 3)
            GifOrder.WIDTH_FIRST -> p.width * sqrt(ratio)
            GifOrder.FPS_FIRST -> sqrt(target / rate(floor))
        }.toInt().coerceIn(floor.width, p.width)
        val fps = (target / w / w).toInt().coerceAtLeast(rate(floor).toInt())
        val width = minOf(w, sqrt(target / rate(floor)).toInt().coerceAtLeast(floor.width))
        val frequency = if (floor.fps != null && fps < rate(p)) fps else p.fps
        val colors = if (width == p.width && frequency == p.fps) maxOf(64, p.colors / 2) else p.colors
        return GifParams(width, frequency, colors)
    }
}
