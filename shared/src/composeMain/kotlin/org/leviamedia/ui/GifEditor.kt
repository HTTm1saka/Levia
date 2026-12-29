// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import org.leviamedia.core.*
import org.leviamedia.local.Workspace

@Composable
fun GifDefaults(workspace: Workspace, strings: Strings) {
    val defaults by workspace.gifDefaults.collectAsState()
    var draft by remember { mutableStateOf(GifDraft(defaults)) }
    GifText(strings[Label.GIF_DEFAULT])
    GifEditor(draft, strings) {
        draft = it
        it.value?.let(workspace::setGif)
    }
}

@Composable
fun GifStatus(workspace: Workspace, state: TaskState, strings: Strings) {
    strings.gifStatus(state)?.let { GifText(it) }
    if (state.failure != FailureCode.GIF_LIMIT) return
    var draft by remember(state.spec) { mutableStateOf(GifDraft(state.spec.options.gif)) }
    GifEditor(draft, strings) { draft = it }
    draft.value?.let { value ->
        GifButton(strings[Label.GIF_RETRY], true) { workspace.retryGif(state, value) }
    }
}

@Composable
fun GifEditor(d: GifDraft, strings: Strings, change: (GifDraft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GifText(strings[Label.GIF_LIMIT])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            GifButton(strings[Label.GIF_NONE], !d.limited) { change(d.copy(limited = false)) }
            for (n in gifLimits) GifButton("$n MB", d.limited && !d.custom && d.mb == "$n") {
                change(d.copy(limited = true, custom = false, mb = "$n"))
            }
            GifButton(strings[Label.GIF_CUSTOM], d.limited && d.custom) {
                change(d.copy(limited = true, custom = true))
            }
        }
        if (d.limited && d.custom) GifInput("MB · 1–100", d.mb) { change(d.copy(mb = it)) }
        if (d.limited) {
            GifText(strings[Label.GIF_HINT])
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (p in GifPreference.entries) {
                    val label = when (p) {
                        GifPreference.BALANCED -> Label.GIF_BALANCE
                        GifPreference.CLARITY -> Label.GIF_CLARITY
                        GifPreference.MOTION -> Label.GIF_MOTION
                        GifPreference.CUSTOM -> Label.GIF_CUSTOM
                    }
                    GifButton(strings[label], d.preference == p) { change(d.copy(preference = p)) }
                }
            }
            if (d.preference == GifPreference.CUSTOM) {
                GifText(strings[Label.GIF_COLORS])
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (n in listOf(256, 128, 64)) GifButton("$n", d.colors == n) { change(d.copy(colors = n)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (order in GifOrder.entries) {
                        val label = when (order) {
                            GifOrder.BALANCED -> Label.GIF_BALANCE
                            GifOrder.WIDTH_FIRST -> Label.GIF_WIDTH
                            GifOrder.FPS_FIRST -> Label.GIF_RATE
                        }
                        GifButton(strings[label], d.order == order) { change(d.copy(order = order)) }
                    }
                }
            }
        }
        for (width in listOf(true, false)) {
            val value = if (width) d.width else d.fps
            val range = if (width) d.widthRange else d.fpsRange
            val title = strings[if (width) Label.SIZE else Label.FPS]
            val update: (String) -> Unit = { change(if (width) d.copy(width = it) else d.copy(fps = it)) }
            GifInput("$title · ${range.first}–${range.last}", value, update)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GifButton(strings[Label.GIF_SOURCE], value.isEmpty()) { update("") }
                val choices = if (width) listOf(320, 480, 720, 1080) else listOf(10, 15, 24, 30)
                for (n in choices) GifButton("$n", value == "$n") { update("$n") }
            }
        }
        if (d.value == null) GifText(strings[Label.GIF_INVALID])
    }
}
