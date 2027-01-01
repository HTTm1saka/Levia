// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.windows

import java.nio.file.Path
import java.util.Locale
import java.util.prefs.Preferences
import org.leviamedia.core.Label
import org.leviamedia.core.Strings
import org.leviamedia.local.WebLinks
import org.leviamedia.local.Workspace

internal class QuickEntry private constructor() : AutoCloseable {
    private external fun open(labels: Array<String>, mode: Int, limit: Int)
    external fun cancelled(): Boolean
    private external fun take(): String?
    private external fun choice(): Int
    private var finished = false
    var resumeTyping = false
        private set

    private enum class Action { CLOSED, EDIT, QUICK, DETAILS, PASTE }

    companion object {
        fun start(settings: Preferences): QuickEntry? {
            val resources = System.getProperty("compose.application.resources.dir") ?: return null
            val chinese = settings.get("language", Locale.getDefault().language) == "zh"
            val strings = Strings(chinese)
            val labels = arrayOf(strings[Label.HOME], strings[Label.LINK], strings[Label.QUICK],
                strings[Label.DETAILS], strings[Label.PASTE], if (chinese) "正在加载下载引擎…" else "Loading download engine…",
                if (chinese) "无法粘贴，请检查剪贴板中的文字。" else "Could not paste. Check the text on the clipboard.")
            return try {
                System.load(Path.of(resources, "QuickEntry.dll").toString())
                QuickEntry().apply {
                    val mode = when (settings.get("mode", "")) {
                        Label.LIGHT.name -> 0
                        Label.DARK.name -> 1
                        else -> 2
                    }
                    open(labels, mode, WebLinks.maxInput)
                }
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        }
    }

    fun transfer(workspace: Workspace): Boolean {
        if (finished) return true
        finished = true
        val text = take().orEmpty().replace("\r\n", "\n")
        val action = Action.entries.getOrNull(choice() + 1)
        if (action == Action.CLOSED) return false
        if (action == Action.PASTE) workspace.receive(text)
        else if (text.isNotEmpty()) workspace.input(text)
        resumeTyping = action == Action.EDIT && text.isNotEmpty()
        when (action) {
            Action.QUICK -> workspace.submit()
            Action.DETAILS -> workspace.configure()
            else -> Unit
        }
        return true
    }

    override fun close() {
        if (!finished) take()
        finished = true
    }
}
