// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.windows

import java.awt.AWTException
import java.awt.Frame
import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.TrayIcon
import javax.swing.JOptionPane
import org.ravenmedia.core.*

internal fun List<TaskState>.running() = filter { it.stage !in setOf(
    Stage.CANCELED, Stage.COMPLETED, Stage.FAILED, Stage.PAUSED,
) }

internal data class ShellProgress(val state: Taskbar.State, val value: Int? = null)

internal fun List<TaskState>.shellProgress(): ShellProgress {
    val active = running()
    if (active.isEmpty()) return ShellProgress(Taskbar.State.OFF)
    val download = active.singleOrNull()?.takeIf { it.stage == Stage.DOWNLOADING }
    val fraction = download?.progress?.fraction ?: return ShellProgress(Taskbar.State.INDETERMINATE)
    return ShellProgress(Taskbar.State.NORMAL, (fraction * 100).toInt())
}

internal class DesktopShell(
    private val window: Frame,
    icon: Image,
    private val show: () -> Unit,
    private val exit: () -> Unit,
) : AutoCloseable {
    private val openItem = MenuItem()
    private val exitItem = MenuItem()
    private val tray = if (!SystemTray.isSupported()) null else TrayIcon(icon, "Levia", PopupMenu().apply {
        add(openItem)
        addSeparator()
        add(exitItem)
    }).apply { isImageAutoSize = true }
    private val taskbar = if (Taskbar.isTaskbarSupported()) Taskbar.getTaskbar() else null
    private var registered = false
    private var previous = emptyMap<String, Stage>()

    init {
        openItem.addActionListener { show() }
        tray?.addActionListener { show() }
        exitItem.addActionListener { exit() }
    }

    fun register(): Boolean {
        if (registered) return true
        if (tray == null) return false
        registered = try {
            SystemTray.getSystemTray().add(tray)
            true
        } catch (_: AWTException) {
            false
        }
        return registered
    }

    fun confirmExit(strings: Strings, tasks: List<TaskState>): Boolean {
        if (tasks.running().isEmpty()) return true
        return JOptionPane.showConfirmDialog(window.takeIf { it.isVisible }, strings[Label.INTERRUPT],
            strings.appName, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION
    }

    fun update(tasks: List<TaskState>, strings: Strings, notifications: Boolean) {
        openItem.label = strings[Label.OPEN]
        exitItem.label = strings[Label.EXIT]
        val progress = tasks.shellProgress()
        if (window.isShowing && taskbar != null && taskbar.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW)) {
            taskbar.setWindowProgressState(window, progress.state)
            if (progress.value != null && taskbar.isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)) {
                taskbar.setWindowProgressValue(window, progress.value)
            }
        }
        val active = tasks.running()
        tray?.toolTip = active.firstOrNull()?.let { strings.appName + " · " + strings.stage(it.stage) } ?: strings.appName
        if (registered && notifications) {
            val completed = tasks.count { it.stage == Stage.COMPLETED &&
                previous[it.spec.id]?.let { before -> before != Stage.COMPLETED } == true }
            if (completed > 0) tray?.displayMessage(strings.appName, strings.stage(Stage.COMPLETED) + " × " + completed,
                TrayIcon.MessageType.INFO)
        }
        previous = tasks.associate { it.spec.id to it.stage }
    }

    override fun close() {
        if (registered) SystemTray.getSystemTray().remove(tray)
        registered = false
    }
}
