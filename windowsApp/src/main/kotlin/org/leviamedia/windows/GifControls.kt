// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.material.*
import org.leviamedia.windows.Command

@Composable
fun GifButton(title: String, active: Boolean, click: () -> Unit) {
    Command(title, active) { click() }
}

@Composable
fun GifText(title: String) { Text(title) }

@Composable
fun GifInput(title: String, value: String, edit: (String) -> Unit) {
    OutlinedTextField(value, edit, Modifier.fillMaxWidth(), singleLine = true, label = { Text(title) })
}
