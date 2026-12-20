// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import kotlin.test.*
import org.ravenmedia.core.*

class SelectionRangeTest {
    private fun entry(i: Int) = MediaItem("id$i", null, MediaType(MediaKind.UNKNOWN), null, emptyList(),
        position = i, available = i != 2)

    @Test fun togglingSecondPagePreservesOtherSelections() {
        val initial = mapOf(1 to "id1", 3 to "id3")
        val second = Panel(item = entry(0).copy(entries = (51..100).map(::entry)), selected = initial, offset = 50)
        val all = second.toggleRange()
        assertEquals(52, all.selected.size)
        assertEquals(Label.CLEAR_PAGE, all.selectionLabel)
        assertEquals(initial, all.toggleRange().selected)
        assertEquals(all, all.copy(selected = all.selected - 72).toggleRange())
        val onlyMissing = second.copy(item = entry(0).copy(entries = listOf(entry(2))))
        assertFalse(onlyMissing.canToggle)
        assertEquals(onlyMissing, onlyMissing.toggleRange())
    }

    @Test fun ranges() {
        val item = entry(0).copy(entries = (1..65).map(::entry))
        val page = Panel(item = item, selected = mapOf(51 to "id51", 1 to "wrong"))
        val full = page.toggleRange()
        assertEquals(50, full.selected.size)
        assertEquals("id1", full.selected[1])
        assertEquals(mapOf(51 to "id51"), full.toggleRange().selected)
        val album = page.copy(item = item.copy(album = true)).toggleRange()
        assertEquals(64, album.selected.size)
        assertFalse(2 in album.selected)
        assertEquals(Label.CLEAR_ALL, album.selectionLabel)
        assertTrue(album.toggleRange().selected.isEmpty())
        assertEquals(album.selected, album.copy(submitting = true).toggleRange().selected)
        assertFalse(Panel().canToggle)
    }
}
