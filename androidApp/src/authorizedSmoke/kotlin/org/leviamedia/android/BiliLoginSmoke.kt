// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.android

import android.os.SystemClock
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.webkit.WebView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.leviamedia.core.Label
import org.leviamedia.core.Strings
import org.leviamedia.core.Website
import org.leviamedia.local.SiteCookies

/** Anonymous, opt-in UI test. Never enter credentials or submit the form. */
class BiliLoginSmoke {
    @Test fun mobileForm() = checkLogin(readBody = true)
    @Test fun agreementLinks() = checkLogin(readBody = false)

    private fun checkLogin(readBody: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.packageName.endsWith(".integration"))
        val saved = SiteCookies(Website.BILIBILI, context.cacheDir.toPath().resolve("login-smoke.dat"), AndroidProtection())
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        fun hasForm(node: AccessibilityNodeInfo): Boolean {
            if (node.isEditable && node.isVisibleToUser) return true
            check(node.text?.toString() != Label.BILI_LOGIN_PAGE_ERROR.zh) { "Main page unavailable" }
            return (0 until node.childCount).any { node.getChild(it)?.let(::hasForm) == true }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { screen ->
                screen.setContent {
                    BiliLoginDialog(saved, Strings(true), false, screen::finish) { error("Unexpected save") }
                }
            }
            val deadline = SystemClock.elapsedRealtime() + 35000
            while (automation.rootInActiveWindow?.let(::hasForm) != true) {
                check(SystemClock.elapsedRealtime() < deadline) { "No visible login field" }
                SystemClock.sleep(400)
            }
            fun web(v: View): WebView? = when(v) {
                is WebView -> v
                is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { web(v.getChildAt(it)) }
                else -> null
            }
            fun inspect(script: String): String {
                val result = ArrayBlockingQueue<String>(1)
                instrumentation.runOnMainSync {
                    val browser = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::web)!!
                    browser.evaluateJavascript(script) { result.offer(it) }
                }
                return requireNotNull(result.poll(5,TimeUnit.SECONDS))
            }
            fun pageState(): String = inspect("""JSON.stringify({
                url: location.href,
                ready: document.readyState,
                title: document.title,
                inner: (document.body && document.body.innerText || '').length,
                text: (document.body && document.body.textContent || '').length
            })""")
            fun shell(command: String): String {
                val descriptor = automation.executeShellCommand(command)
                return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
            }
            fun activityLine(prefix: String): String? =
                shell("dumpsys activity activities").lineSequence().firstOrNull { it.trim().startsWith(prefix) }
            fun waitFor(expression: String) {
                val until = SystemClock.elapsedRealtime() + 65000
                while (inspect("Boolean($expression)") != "true") {
                    if (SystemClock.elapsedRealtime() >= until) {
                        error("Login layout or navigation did not settle: $expression; page=${pageState()}")
                    }
                    SystemClock.sleep(250)
                }
            }
            fun checkLayout() {
                waitFor("document.querySelector('.explain-tips a') && document.querySelector('.login-type-toggle')")
                waitFor("""(function(){
                    const agreement = document.querySelector('.explain-tips').getBoundingClientRect();
                    const controls = document.querySelectorAll('.login-btn,.login-type-toggle');
                    return agreement.height > 0 && Array.from(controls).every(c => c.getBoundingClientRect().bottom <= agreement.top);
                })()""")
            }
            val bounds = IntArray(2)
            var width = 0
            var height = 0
            instrumentation.runOnMainSync {
                val browser = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::web)!!
                browser.getLocationOnScreen(bounds)
                width = browser.width
                height = browser.height
            }
            fun tap(selector: String) {
                val point = org.json.JSONArray(inspect("""(function(){
                    const rect = document.querySelector('$selector').getBoundingClientRect();
                    const x = rect.x + rect.width / 2, y = rect.y + rect.height / 2;
                    const target = document.elementFromPoint(x,y);
                    if (!target || !target.closest('$selector')) return null;
                    return [x/innerWidth,y/innerHeight]
                })()"""))
                val x = point.getDouble(0).toFloat() * width
                val y = point.getDouble(1).toFloat() * height
                check(x in 0f..width.toFloat() && y in 0f..height.toFloat())
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x + bounds[0], y + bounds[1], 0)
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    check(automation.injectInputEvent(event, true))
                    event.recycle()
                    SystemClock.sleep(90)
                }
                SystemClock.sleep(500)
            }
            waitFor("document.getElementById('levia-login-layout')")
            checkLayout()
            tap(".login-type-toggle")
            waitFor("document.querySelector('.login-pwd-wrap')?.offsetHeight > 0")
            checkLayout()
            for (i in 1..2) {
                tap(".explain-tips a:nth-of-type($i)")
                waitFor("location.origin === 'https://www.bilibili.com' && location.pathname.startsWith('/blackboard/')")
                if (readBody) {
                    waitFor("location.origin === 'https://www.bilibili.com' && " +
                        "document.title.trim().length > 0 && document.body.textContent.trim().length > 200")
                } else {
                    fun findOpenControl(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                        val label = Label.BILI_TERMS_OPEN.zh
                        if (node.text?.toString() == label || node.contentDescription?.toString() == label) {
                            var candidate: AccessibilityNodeInfo? = node
                            while (candidate != null) {
                                if (candidate.isClickable || candidate.actionList.any {
                                        it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.id
                                    }) return candidate
                                candidate = candidate.parent
                            }
                        }
                        for (i in 0 until node.childCount) {
                            node.getChild(i)?.let { findOpenControl(it)?.let { found -> return found } }
                        }
                        return null
                    }
                    val deadline = SystemClock.elapsedRealtime() + 15000
                    var target: AccessibilityNodeInfo? = null
                    while (target == null && SystemClock.elapsedRealtime() < deadline) {
                        SystemClock.sleep(250)
                        val roots = automation.windows.mapNotNull { it.root } + listOfNotNull(automation.rootInActiveWindow)
                        target = roots.firstNotNullOfOrNull { findOpenControl(it) }
                    }
                    if (target == null) {
                        error("Open-in-browser control unavailable")
                    }
                    check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        "Open-in-browser control rejected click"
                    }
                    var browserIntent: String? = null
                    val launchDeadline = SystemClock.elapsedRealtime() + 15000
                    while (browserIntent == null && SystemClock.elapsedRealtime() < launchDeadline) {
                        SystemClock.sleep(200)
                        browserIntent = activityLine("Intent { act=android.intent.action.VIEW dat=")
                            ?.substringAfter("dat=")?.substringBefore(" cmp=")?.trim()
                    }
                    val uri = requireNotNull(browserIntent) { "Open-in-browser did not launch a browser" }
                    check(uri.startsWith("https://www.bilibili.com/blackboard/") && '?' !in uri && '#' !in uri) {
                        "Unexpected browser URI: $uri"
                    }
                    val browserPackage = activityLine("Intent { act=android.intent.action.VIEW dat=")
                        ?.substringAfter(" cmp=")?.substringBefore("/")
                    check(!browserPackage.isNullOrBlank()) { "Could not identify the browser package" }
                    shell("am force-stop $browserPackage")
                    val resumeDeadline = SystemClock.elapsedRealtime() + 5000
                    while (activityLine("mResumedActivity:")?.contains(context.packageName) != true &&
                        SystemClock.elapsedRealtime() < resumeDeadline) {
                        SystemClock.sleep(150)
                    }
                    check(activityLine("mResumedActivity:")?.contains(context.packageName) == true) {
                        "App did not resume after external agreement"
                    }
                }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                waitFor("location.origin === 'https://passport.bilibili.com' && document.getElementById('levia-login-layout')")
                checkLayout()
            }
            check(saved.updated.value == null)
        }
    }
}
