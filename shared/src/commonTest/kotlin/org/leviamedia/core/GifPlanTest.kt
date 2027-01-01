// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.core

import kotlin.test.*
import kotlinx.serialization.json.Json

class GifPlanTest {
    @Test fun draftAndTaskRoundTrip() {
        val old = GifDraft(GifOptions(96, 5))
        assertNull(old.copy(limited = true, mb = "10").value)
        assertEquals(old.original, old.value)
        val custom = old.copy(limited = true, custom = true, mb = "100", width = "8192", fps = "100",
            colors = 64, preference = GifPreference.CUSTOM, order = GifOrder.FPS_FIRST)
        assertNull(custom.copy(mb = "1.2").value)
        assertNull(custom.copy(width = "8193").value)
        assertNull(custom.copy(fps = "101").value)
        val gif = assertNotNull(custom.value)
        assertEquals(gif, custom.copy(preference = GifPreference.MOTION).copy(preference = GifPreference.CUSTOM).value)
        val task = TaskState(TaskSpec("00000000-0000-0000-0000-000000000001",
            SourceLink("https://example.org/item", Website.OTHER), TaskCreation(0, "UTC", "197001010000"),
            DownloadOptions(gif = gif)), gifReport = GifReport(GifParams(160, 8, 64), listOf(900L), 90, 900))
        assertEquals(task, Json.decodeFromString<TaskState>(Json.encodeToString(task)))
    }

    @Test fun limits() {
        assertEquals(GifOptions(), Json.decodeFromString<GifOptions>("{}"))
        for (raw in listOf("", " ", "-1", "1.5", "0", "101", "00001", "9".repeat(200)))
            assertNull(parseGifNumber(raw, 1..100))
        for (mb in listOf(1, 100)) assertEquals(mb, parseGifNumber("$mb", 1..100))
        for (n in 9_999_999L..10_000_001L) {
            val plan = GifPlan(GifOptions(sizeLimitMb = 10), 800, 30.0)
            assertEquals(n <= 10_000_000, plan.record(n))
            assertEquals(n <= 10_000_000, plan.next == null)
        }
        assertFailsWith<IllegalArgumentException> { GifOptions(width = 96, sizeLimitMb = 1) }
        assertFailsWith<IllegalArgumentException> { GifOptions(fps = 5, sizeLimitMb = 1) }
    }

    @Test fun retainsWinner() {
        val plan = GifPlan(GifOptions(sizeLimitMb = 10), 800, 30.0)
        val tried = mutableListOf<GifParams>()
        for (size in listOf(150, 40, 90, 110, 102)) {
            tried.add(assertNotNull(plan.next))
            plan.record(size * 100_000L)
        }
        assertEquals(tried[2], plan.best)
        assertNull(plan.next)
    }

    @Test fun lowerBoundsAndOrder() {
        for (preference in GifPreference.entries) {
            val options = GifOptions(640, 24, sizeLimitMb = 1, preference = preference, maxColors = 128, order = GifOrder.WIDTH_FIRST)
            val plan = GifPlan(options, 800, 30.0)
            assertEquals(if (preference == GifPreference.CUSTOM) 128 else 256, plan.next?.colors)
            val tried = mutableSetOf<GifParams>()
            while (plan.next != null) {
                assertTrue(tried.add(plan.next!!))
                plan.record(2_000_000L)
                if (tried.size == 1) when (preference) {
                    GifPreference.CLARITY -> assertEquals(640, plan.next?.width)
                    GifPreference.MOTION, GifPreference.CUSTOM -> assertEquals(24, plan.next?.fps)
                    else -> assertTrue(plan.next!!.width < 640 && plan.next!!.fps!! < 24)
                }
            }
            assertTrue(tried.size <= 5)
            assertEquals(GifParams(160, 8, 64), tried.last())
            assertNull(plan.best)
        }
        val small = GifPlan(GifOptions(sizeLimitMb = 1), 99, 4.0)
        for (colors in listOf(256, 128, 64)) {
            assertEquals(GifParams(99, null, colors), small.next)
            small.record(1_000_001)
        }
        assertNull(small.next)
    }
}
