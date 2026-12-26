// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leviamedia.core.*
import org.leviamedia.core.Strings
import org.leviamedia.local.Workspace

@Composable
fun SiteForm(workspace: Workspace, strings: Strings) {
    val saved by workspace.sites.collectAsState()
    var site by remember { mutableStateOf(Website.BILIBILI) }
    val preset = saved[site] ?: site.defaultPreset()
    var template by remember(site, preset.nameTemplate) { mutableStateOf(preset.nameTemplate) }
    var rejected by remember(site) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings[Label.PRESETS])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (item in Website.entries - Website.LOCAL) {
                FilterChip(site == item, onClick = { site = item }, label = { Text(if (item == Website.DOUYIN) strings[Label.DOUYIN] else item.name) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (mode in Reception.entries) {
                FilterChip(preset.action == mode, onClick = { workspace.preset(site, preset.copy(action = mode)) }, label = { Text(strings[mode.label]) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (quality in Quality.entries) {
                FilterChip(preset.quality == quality, onClick = { workspace.preset(site, preset.copy(quality = quality, format = preset.snapshot().withQuality(quality).format)) }, label = { Text(strings[quality.label]) })
            }
        }
        Text(strings[Label.PREVIEW])
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (format in listOf(null) + outputs.filterNot { site == Website.DOUYIN && it == OutputFormat.GIF }) {
                val title = format?.title ?: strings[Label.AUTO]
                val next = preset.copy(format = format, quality = preset.snapshot().withFormat(format).quality)
                FilterChip(preset.format == format, { workspace.preset(site, next) }, label = { Text(title) })
            }
        }
        if (site == Website.DOUYIN || site == Website.BILIBILI) {
            key(site) { CookieSettings(workspace, strings, site, preset) }
        }
        if (site == Website.X) {
            Text("yyyyMMddHHmm")
        } else {
            if (site == Website.DOUYIN) Text(strings[Label.TEMPLATE_HINT])
            OutlinedTextField(template, { template = it.take(160); rejected = false },
                modifier = Modifier.fillMaxWidth(), label = { Text(strings[if (site == Website.DOUYIN) Label.TEMPLATE_NAME else Label.FILE_NAME]) }, isError = rejected)
            Text("{title}   {platform}   {id}   {download_date}   {resolution}   {fps}   {codec}   {type}   {index}")
            val apply = {
                rejected = runCatching { workspace.preset(site, preset.copy(nameTemplate = template)) }.isFailure
            }
            TextButton(onClick = apply) { Text(strings[Label.APPLY]) }
        }
    }
}
