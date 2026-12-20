// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.*
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.awt.Toolkit
import java.io.File

data class Fluent(
    val dark: Boolean,
    val reduced: Boolean,
    val contrast: Boolean,
    val accent: Color,
) {
    val surface = if (dark) Color(0xff191919) else Color.White
    val rail = if (dark) Color(0xff262626) else Color(0xfff2f2f2)
    val ink = if (dark) Color.White else Color(0xff191919)
    val secondary = if (contrast) ink else if (dark) Color(0xffcccccc) else Color(0xff595959)
    val edge = if (contrast) ink else secondary.copy(alpha = .45f)
    val accentText = if (accent.luminance() > .18f) Color.Black else Color.White
    fun duration(ms: Int) = if (reduced) 0 else ms
}

val LocalFluent = staticCompositionLocalOf { Fluent(false, true, false, Color(0xff0067b8)) }
val Segoe = FontFamily(Font(File(System.getenv("WINDIR"), "Fonts/segoeui.ttf")))
val Symbols = FontFamily(Font(File(System.getenv("WINDIR"), "Fonts/segmdl2.ttf")))

fun systemTheme(): Fluent {
    val toolkit = Toolkit.getDefaultToolkit()
    fun registry(path: String, key: String) = runCatching {
        Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, path, key)
    }.getOrNull()
    val dark = registry("Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme") == 0
    val accent = registry("Software\\Microsoft\\Windows\\DWM", "ColorizationColor")
    val contrast = toolkit.getDesktopProperty("win.highContrast.on") == true
    val reduced = runCatching {
        Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER,
            "Control Panel\\Desktop\\WindowMetrics", "MinAnimate") == "0"
    }.getOrDefault(false) || toolkit.getDesktopProperty("win.animation.disabled") == true
    return Fluent(dark, reduced, contrast, when {
        contrast -> if (dark) Color.Yellow else Color(0xff000080)
        accent != null -> Color(accent or 0xff000000.toInt())
        else -> Color(0xff0067b8)
    })
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Command(
    label: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    icon: String? = null,
    showText: Boolean = true,
    quiet: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val theme = LocalFluent.current
    val state = remember { MutableInteractionSource() }
    val hover by state.collectIsHoveredAsState()
    val pressed by state.collectIsPressedAsState()
    val focused by state.collectIsFocusedAsState()
    var cursor by remember { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(if (pressed) .965f else 1f, tween(theme.duration(90)))
    val light by animateFloatAsState(if (hover && !theme.contrast) .14f else 0f, tween(theme.duration(110)))
    val fill by animateColorAsState(when {
        primary -> theme.accent
        pressed -> theme.ink.copy(alpha = .20f)
        hover -> theme.ink.copy(alpha = .10f)
        quiet -> Color.Transparent
        else -> theme.ink.copy(alpha = .075f)
    }, tween(theme.duration(100)))
    val ink = if (primary) theme.accentText else theme.ink
    Row(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else .5f }
            .background(fill)
            .border(if (focused) 2.dp else 1.dp, when {
                focused -> theme.ink
                hover || theme.contrast -> theme.edge
                else -> Color.Transparent
            })
            .onPointerEvent(PointerEventType.Move) { cursor = it.changes.first().position }
            .drawWithContent {
                if (light > 0) drawRect(Brush.radialGradient(
                    listOf(ink.copy(alpha = light), Color.Transparent), center = cursor, radius = 90.dp.toPx()
                ))
                drawContent()
            }
            .clickable(state, enabled = enabled, indication = null, role = Role.Button, onClick = onClick)
            .semantics { if (!showText) contentDescription = label }
            .defaultMinSize(minHeight = 34.dp)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Text(icon, fontFamily = Symbols, fontSize = 16.sp, color = ink)
        if (showText) Text(label, fontSize = 14.sp, color = ink, maxLines = 1)
    }
}
