// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import java.awt.AWTException
import java.awt.Frame
import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.TrayIcon
import javax.swing.JOptionPane
import org.leviamedia.core.*

internal data class ShellProgress(val state: Taskbar.State, val value: Int? = null)

internal fun QueueActivity?.shellProgress(): ShellProgress = when {
    this == null -> ShellProgress(Taskbar.State.OFF)
    multiple || percent == null -> ShellProgress(Taskbar.State.INDETERMINATE)
    else -> ShellProgress(Taskbar.State.NORMAL, percent)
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
    private var previousActive = emptySet<String>()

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
        if (tasks.none { it.stage.isActive }) return true
        return JOptionPane.showConfirmDialog(window.takeIf { it.isVisible }, strings[Label.INTERRUPT],
            strings.appName, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION
    }

    fun update(tasks: List<TaskState>, strings: Strings, notifications: Boolean) {
        openItem.label = strings[Label.OPEN]
        exitItem.label = strings[Label.EXIT]
        val active = tasks.queueActivity()
        val progress = active.shellProgress()
        if (window.isShowing && taskbar != null && taskbar.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW)) {
            taskbar.setWindowProgressState(window, progress.state)
            if (progress.value != null && taskbar.isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)) {
                taskbar.setWindowProgressValue(window, progress.value)
            }
        }
        tray?.toolTip = active?.let { strings.appName + " · " + strings.stage(it.stage) } ?: strings.appName
        if (registered && notifications && previousActive.isNotEmpty()) {
            val completed = tasks.count { it.stage == Stage.COMPLETED && it.spec.id in previousActive }
            if (completed > 0) tray?.displayMessage(strings.appName, strings.stage(Stage.COMPLETED) + " × " + completed,
                TrayIcon.MessageType.INFO)
        }
        previousActive = if (active == null) emptySet() else buildSet {
            for (task in tasks) if (task.stage.isActive) add(task.spec.id)
        }
    }

    override fun close() {
        if (registered) SystemTray.getSystemTray().remove(tray)
        registered = false
    }
}
