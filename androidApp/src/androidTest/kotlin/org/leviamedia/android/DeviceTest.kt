// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import android.content.Intent
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.leviamedia.core.*
import org.leviamedia.local.*

class DeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun batchRollbackKeepsExistingRowsAndOrder() {
        val db = SQLiteDatabase.create(null)
        val isolated = object : ContextWrapper(context) {
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) = db
        }
        AndroidTasks(isolated).use { table ->
            table.save("first", "original")
            db.execSQL("""CREATE TRIGGER reject_last BEFORE INSERT ON tasks
                WHEN NEW.id = 'last' BEGIN SELECT RAISE(ABORT, 'fixture'); END""")
            val batch = linkedMapOf("first" to "updated", "next" to "second", "last" to "third")
            try {
                table.saveAll(batch)
                fail("Expected the final row to fail")
            } catch (_: SQLiteException) {
                assertEquals(listOf("original"), table.load())
            }
            db.execSQL("DROP TRIGGER reject_last")
            table.saveAll(batch)
            assertEquals(listOf("third", "second", "updated"), table.load())
        }
    }

    @Test fun existingLauncherAndShareTargetsResolveToMainActivity() {
        val manager = context.packageManager
        val appId = context.packageName
        assertEquals("org.ravenmedia.android", appId.removeSuffix(".integration"))
        val launcher = requireNotNull(manager.getLaunchIntentForPackage(appId))
        val component = requireNotNull(launcher.component)
        assertEquals("org.ravenmedia.android.MainActivity", component.className)
        assertEquals(MainActivity::class.java.name, manager.getActivityInfo(component, 0).targetActivity)
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
            val share = Intent(action).setType("text/plain").setPackage(appId)
            assertEquals(component, share.resolveActivity(manager))
        }
    }

    private fun findNode(node: android.view.accessibility.AccessibilityNodeInfo,
                         match: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean): android.view.accessibility.AccessibilityNodeInfo? {
        if (match(node)) return node
        for (i in 0 until node.childCount) node.getChild(i)?.let { findNode(it, match)?.let { found -> return found } }
        return null
    }

    private fun waitForHomeNode(budget: Long = 16000,
                                match: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean): android.view.accessibility.AccessibilityNodeInfo {
        val timeout = SystemClock.elapsedRealtime() + budget
        val seen = mutableSetOf<String>()
        val automation = instrumentation.uiAutomation
        while (SystemClock.elapsedRealtime() < timeout) {
            val roots = automation.windows.mapNotNull { it.root } + listOfNotNull(automation.rootInActiveWindow)
            for (root in roots) findNode(root) { node ->
                val own = node.packageName?.toString() == context.packageName
                seen += "${node.className} own=$own editable=${node.isEditable} actions=${node.actionList.size}"
                own && match(node)
            }?.let { return it }
            SystemClock.sleep(180)
        }
        error("Home control unavailable $seen")
    }

    @Test fun bottomTabsOpenSettingsAndReturnHome() {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            fun tab(label: Label) = waitForHomeNode { node ->
                val names = setOf(label.zh, label.en)
                node.isClickable && findNode(node) {
                    it.text?.toString() in names || it.contentDescription?.toString() in names
                } != null
            }
            waitForHomeNode { it.text?.toString() in setOf(Label.RECENT.zh, Label.RECENT.en) }
            val history = tab(Label.HISTORY)
            val settings = tab(Label.SETTINGS)
            val historyBounds = android.graphics.Rect().also { history.getBoundsInScreen(it) }
            val settingsBounds = android.graphics.Rect().also { settings.getBoundsInScreen(it) }
            assertEquals(historyBounds.centerY(), settingsBounds.centerY())
            assertTrue(settings.performAction(AccessibilityAction.ACTION_CLICK.id))
            waitForHomeNode { it.text?.toString() in setOf(Label.APPEARANCE.zh, Label.APPEARANCE.en) }
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForHomeNode { node -> node.text?.toString() in setOf(Label.RECENT.zh, Label.RECENT.en) }
        }
    }

    @Test fun homeInfoButtonOpensAbout() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val info = waitForHomeNode { node ->
                val description = node.contentDescription?.toString().orEmpty()
                description.startsWith(Label.ABOUT_UPDATES.zh) ||
                    description.startsWith(Label.ABOUT_UPDATES.en)
            }
            // With an update badge, Compose exposes the description under the clickable button.
            val button = if (info.isClickable) info else requireNotNull(info.parent)
            assertTrue(button.performAction(AccessibilityAction.ACTION_CLICK.id))
            waitForHomeNode { node -> node.text?.toString() in setOf(Label.ABOUT.zh, Label.ABOUT.en) }
        }
    }

    @Test fun recentSheetTouchesImeAndWaitsToExpand() {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            // The arrow label changes at animation start. During motion the header
            // exposes both actions, and only the opposite action at each endpoint.
            fun waitForEndpoint(expanded: Boolean) {
                waitForHomeNode { node ->
                    if (node.text?.toString() !in setOf(Label.RECENT.zh, Label.RECENT.en)) return@waitForHomeNode false
                    val header = node.parent ?: return@waitForHomeNode false
                    header.refresh() &&
                        (AccessibilityAction.ACTION_EXPAND in header.actionList) == !expanded &&
                        (AccessibilityAction.ACTION_COLLAPSE in header.actionList) == expanded
                }
            }
            fun tap(node: android.view.accessibility.AccessibilityNodeInfo) {
                // API 31 can cache a virtual node at its mid-animation position.
                check(node.refresh())
                val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
                val start = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                        bounds.exactCenterX(), bounds.exactCenterY(), 0)
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) }
                    finally { event.recycle() }
                }
            }
            fun keyboardHeight(): Int {
                var height = 0
                activity.onActivity { screen ->
                    val view = screen.window.decorView
                    val ime = view.rootWindowInsets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                    if (ime > 0) height = view.height - ime
                }
                return height
            }
            instrumentation.waitForIdleSync()
            repeat(2) {
                waitForHomeNode { it.text?.toString() in setOf(Label.RECENT.zh, Label.RECENT.en) }
                SystemClock.sleep(600)
                tap(waitForHomeNode { it.actionList.contains(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT) })
                activity.onActivity { it.window.insetsController?.show(android.view.WindowInsets.Type.ime()) }
                val end = SystemClock.elapsedRealtime() + 8000
                while (keyboardHeight() == 0 && SystemClock.elapsedRealtime() < end) SystemClock.sleep(80)
                SystemClock.sleep(500)
                val top = keyboardHeight()
                assertTrue("Enable the on-screen keyboard on the test device", top > 0)
                val header = waitForHomeNode { it.text?.toString() in setOf(Label.RECENT.zh, Label.RECENT.en) }
                val panel = header.parent
                check(panel.refresh())
                val rect = android.graphics.Rect().also { panel.getBoundsInScreen(it) }
                android.util.Log.i("LeviaSheet", "panel bottom=${rect.bottom}, IME top=$top")
                assertEquals(top.toDouble(), rect.bottom.toDouble(), 1.0)
                tap(waitForHomeNode { it.contentDescription?.toString() in setOf(Label.EXPAND.zh, Label.EXPAND.en) })
                waitForHomeNode { it.contentDescription?.toString() in setOf(Label.COLLAPSE.zh, Label.COLLAPSE.en) }
                assertEquals(0, keyboardHeight())
                waitForEndpoint(expanded = true)
                tap(waitForHomeNode { it.contentDescription?.toString() in setOf(Label.COLLAPSE.zh, Label.COLLAPSE.en) })
                waitForEndpoint(expanded = false)
            }
        }
    }

    @Test fun recentSheetSnapsInBothDirections() {
        ActivityScenario.launch(MainActivity::class.java).use {
            fun header(): android.graphics.Rect {
                val node = waitForHomeNode { it.text?.toString() in setOf(Label.RECENT.en, Label.RECENT.zh) }
                check(node.refresh())
                return android.graphics.Rect().also { node.getBoundsInScreen(it) }
            }
            val metrics = context.resources.displayMetrics
            val h = metrics.heightPixels
            fun drag(distance: Int, bounds: android.graphics.Rect = header()) {
                val start = SystemClock.uptimeMillis()
                fun send(action: Int, dy: Int) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                        bounds.exactCenterX(), bounds.exactCenterY() + dy, 0)
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) }
                    finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, 0)
                if (distance != 0) for (step in 1..16) {
                    SystemClock.sleep(16)
                    send(MotionEvent.ACTION_MOVE, distance * step / 16)
                }
                send(MotionEvent.ACTION_UP, distance)
                instrumentation.waitForIdleSync()
                SystemClock.sleep(250)
            }
            fun tapArrow(action: Label) {
                val node = waitForHomeNode {
                    it.contentDescription?.toString() in setOf(action.en, action.zh)
                }
                check(node.refresh())
                drag(0, android.graphics.Rect().also { node.getBoundsInScreen(it) })
                SystemClock.sleep(650)
            }
            val bottom = header().centerY()
            drag(0)
            assertEquals(bottom, header().centerY())
            tapArrow(Label.EXPAND)
            val top = header().centerY()
            val ratio = (bottom - top + 68 * metrics.density) / h
            android.util.Log.i("LeviaSheet", "height ratio=$ratio")
            assertTrue("sheet ratio=$ratio", ratio in 0.64f..0.74f)
            tapArrow(Label.COLLAPSE)
            assertEquals(bottom, header().centerY())
            val travel = bottom - top
            fun swipe(distance: Int, expected: Int, bounds: android.graphics.Rect = header()) {
                drag(distance, bounds)
                SystemClock.sleep(450)
                assertEquals("drag=$distance", expected, header().centerY())
            }
            swipe(-travel / 8, bottom)
            swipe(-travel / 4, top)
            swipe(travel / 8, top)
            swipe(travel / 4, bottom)
            swipe(-travel * 2 / 5, top)
            swipe(travel * 2 / 5, bottom)
            swipe(-travel, top)
            // Drag the list at its leading edge rather than the handle.
            val list = header().apply { offset(0, (90 * metrics.density).toInt()) }
            swipe(travel / 8, top, list)
            swipe(travel / 4, bottom, list)
        }
    }

    @Test fun launchAndRecreate() {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            repeat(2) { round ->
                if (round == 1) {
                    activity.recreate()
                    // API 31 can retain the dismissed sheet as its active accessibility window.
                    instrumentation.waitForIdleSync()
                    activity.onActivity { screen ->
                        screen.window.decorView.sendAccessibilityEvent(
                            android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
                    }
                }
                // First launch after a fresh install extracts the Python engine; on a
                // software-rendered emulator under build load this can exceed the default
                // wait, so allow a cold-start budget. Functional assertions are unchanged.
                val input = waitForHomeNode(60000) { node ->
                    node.actionList.contains(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)
                }
                waitForHomeNode { it.text?.toString() in setOf(Label.RECENT.en, Label.RECENT.zh) }
                val text = android.os.Bundle().apply {
                    putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        "https://b23.tv/First\nhttps://b23.tv/Second")
                }
                assertTrue(input.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, text))
                waitForHomeNode { it.isEditable && it.text?.toString()?.contains("Second") == true }
                // Wait for the enabled semantics tree after the paste state has recomposed.
                val button = waitForHomeNode { node ->
                    node.isEnabled && node.isClickable &&
                        findNode(node) { it.text?.toString() in setOf(Label.DOWNLOAD.en, Label.DOWNLOAD.zh) } != null
                }
                assertTrue(button.isEnabled)
                assertTrue(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                waitForHomeNode { it.text?.toString() in setOf(Label.DOWNLOAD_SETTINGS.en, Label.DOWNLOAD_SETTINGS.zh) }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                instrumentation.waitForIdleSync()
                waitForHomeNode { it.isEditable && it.text?.toString()?.contains("Second") == true }
            }
        }
    }

    @Test fun pasteStartsLookupButNeverSubmitsWithoutConfirmation() = runBlocking {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "preview")
        val tools = prepareComponents(context) { "deny PROXY_PORT_MISMATCH" }
        val pipeline = Pipeline(root, tools, AndroidFiles(context.contentResolver))
        val queue = TaskQueue(ProtectedTasks(AndroidTasks(context), AndroidProtection()), pipeline, 1)
        try {
            val before = queue.states.value.size
            val home = Workspace(this, queue, preconnect = true)
            val link = "https://bili2233.cn/AbC123"
            home.preset(Website.BILIBILI, SitePreset(action = Reception.QUICK, quality = Quality.COMPACT))
            home.input("【fixture】 $link")
            assertTrue(home.panel.value.loading)
            assertFalse(home.panel.value.configuring)
            home.openDownload()
            assertTrue(home.panel.value.configuring)
            assertEquals(Quality.COMPACT, home.panel.value.options.quality)
            home.confirmDefaults(true)
            assertTrue(home.panel.value.useDefaults)
            home.closeDownload()
            assertFalse(home.panel.value.useDefaults)
            home.input("")
            assertFalse(home.panel.value.loading)
            home.input("$link\nhttps://b23.tv/Second")
            assertFalse(home.panel.value.loading)
            home.openDownload()
            assertTrue(home.panel.value.configuring)
            assertNull(home.panel.value.selection)
            home.input(link)
            val final = kotlinx.coroutines.withTimeout(30000) { home.panel.first { !it.loading } }
            assertEquals(FailureCode.SYSTEM_PROXY, final.problem)
            assertNull(final.item)
            assertEquals(before, queue.states.value.size)
            home.cancelPreview()
        } finally {
            queue.close()
            root.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun platformRouteSelectionRequiresAMatchingInterface() {
        val policy = SystemRoute(context)
        val network = context.getSystemService(android.net.ConnectivityManager::class.java)
        val link = requireNotNull(network.getLinkProperties(requireNotNull(network.activeNetwork)))
        val address = java.net.InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1))
        assertTrue(policy.routesThroughInterface(link, address))
        assertFalse(policy.routesThroughInterface(android.net.LinkProperties(), address))
        for (ip in listOf("192.168.1.2", "127.0.0.1", "169.254.169.254", "198.18.0.256")) {
            assertEquals("deny", policy("address $ip"))
        }
        assertEquals("deny", policy("proxy x.com/invalid"))
    }

    @Test fun loopbackSelectionAndDiagnosticAddressFiltering() {
        val policy = SystemRoute(context)
        fun reply(host: String, selected: String = host, port: Int = 7890) =
            policy.loopbackReply(host, 7890, InetSocketAddress.createUnresolved(selected, port))
        assertEquals("loopback 127.0.0.1 7890", reply("localhost", "127.0.0.1"))
        assertEquals("loopback 127.52.18.99 7890", reply("127.52.18.99"))
        assertEquals("deny PROXY_ROUTE_CHANGED", reply("127.52.18.99", "127.0.0.1"))
        assertEquals("deny PROXY_PORT_MISMATCH", reply("127.52.18.99", port = 7891))
        for (ip in listOf("127.0.0.1.example", "127.0.0.300", "127.1", "127.01.2.3", "192.168.1.2", "0.0.0.0", "1.1.1.1")) {
            assertEquals("deny PROXY_NOT_LOCAL", reply(ip))
        }
        for (ip in listOf("127.52.18.99", "192.168.1.2", "10.0.0.1")) assertEquals(ip, NetworkSnapshot.proxyIp(ip))
        for (ip in listOf("example.org", "1.1.1.1", "https://secret@localhost", "127.0.0.1\nsecret", "2001:db8::1")) {
            assertEquals("hidden", NetworkSnapshot.proxyIp(ip))
        }
        assertTrue(NetworkSnapshot.capture(context).contains("system_proxy_ip  "))
    }

    @Test fun embeddedExtractorConnectsToSelectedLoopbackListener() = runBlocking {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "proxy-listener")
        val policy = SystemRoute(context)
        val ip = "127.52.18.99"
        try {
            ServerSocket(0, 1, android.net.InetAddresses.parseNumericAddress(ip)).use { server ->
                server.soTimeout = 20000
                val port = server.localPort
                val route = policy.loopbackReply(ip, port, InetSocketAddress(ip, port))
                assertEquals("loopback $ip $port", route)
                val engine = YtDlp(prepareComponents(context) { route })
                val received = async(Dispatchers.IO) {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val line = socket.getInputStream().bufferedReader().readLine()
                        socket.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".encodeToByteArray())
                        line
                    }
                }
                val error = runCatching {
                    engine.resolve(SourceLink("https://video.twimg.com/sample.mp4", Website.OTHER), directory)
                }.exceptionOrNull()
                assertTrue(error is LeviaException)
                assertTrue(received.await().startsWith("CONNECT video.twimg.com:443 HTTP/"))
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun albumSelectionAndAboutScreen() = runBlocking {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "album-ui")
        try {
            val fixture = root.resolve("selection.py")
            Files.write(fixture, """
                import json
                rows = [{"id":str(i), "kind":"IMAGE", "position":i,
                         "formats":[] if i == 2 else [{"format_id":"original"}]} for i in range(1, 66)]
                print("LEVIA:" + json.dumps(["media", {"id":"123", "entries":rows,
                    "canonical":"https://www.douyin.com/note/123"}]))
            """.trimIndent().encodeToByteArray())
            val tools = prepareComponents(context).copy(bridge = fixture)
            val pipeline = Pipeline(root, tools, AndroidFiles(context.contentResolver))
            TaskQueue(ProtectedTasks(AndroidTasks(context), AndroidProtection()), pipeline, 1).use { queue ->
                val home = Workspace(this, queue)
                val before = queue.states.value.size
                home.input("分享 https://www.douyin.com/note/123")
                home.submit()
                val ready = kotlinx.coroutines.withTimeout(30000) { home.panel.first { !it.loading } }
                assertTrue(ready.item?.album == true)
                assertFalse(ready.canConfirmEarly)
                val strings = Strings(false)
                ActivityScenario.launch(MainActivity::class.java).use { activity ->
                    activity.onActivity { screen ->
                        screen.setContent { Configuration(home, home.panel.collectAsState().value, strings) }
                    }
                    // The album grid recomposes after each toggle; on API 31 the cached
                    // accessibility tree can hide the new label, so refresh roots here.
                    fun awaitNode(match: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean): android.view.accessibility.AccessibilityNodeInfo {
                        val timeout = SystemClock.elapsedRealtime() + 16000
                        val automation = instrumentation.uiAutomation
                        while (SystemClock.elapsedRealtime() < timeout) {
                            val roots = automation.windows.mapNotNull { it.root } + listOfNotNull(automation.rootInActiveWindow)
                            for (root in roots) {
                                root.refresh()
                                findNode(root) { node ->
                                    node.packageName?.toString() == context.packageName && match(node)
                                }?.let { return it }
                            }
                            SystemClock.sleep(300)
                        }
                        error("Album control unavailable")
                    }
                    fun click(label: Label) {
                        val button = awaitNode { node ->
                            node.isClickable && node.isEnabled && findNode(node) { it.text?.toString() == label.en } != null
                        }
                        assertTrue(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                    }
                    // Let the state settle before polling the accessibility tree so the
                    // recomposition that refreshes semantics is not starved by queries.
                    fun awaitLabel(label: Label) {
                        val end = SystemClock.elapsedRealtime() + 8000
                        while (SystemClock.elapsedRealtime() < end && home.panel.value.selectionLabel != label) SystemClock.sleep(80)
                        assertEquals(label, home.panel.value.selectionLabel)
                        // Quiet period: let the recomposition update semantics before any
                        // accessibility polling, which on API 31 can otherwise starve it.
                        SystemClock.sleep(700)
                        awaitNode { it.text?.toString() == label.en }
                    }
                    SystemClock.sleep(500)
                    click(Label.SELECT_ALL)
                    awaitLabel(Label.CLEAR_ALL)
                    assertEquals(64, home.panel.value.selected.size)
                    assertFalse(2 in home.panel.value.selected)
                    click(Label.CLEAR_ALL)
                    awaitLabel(Label.SELECT_ALL)
                    assertTrue(home.panel.value.selected.isEmpty())
                    home.submit()
                    assertEquals(before, queue.states.value.size)
                    activity.onActivity { screen -> screen.setContent { About(home, strings) } }
                    SystemClock.sleep(500)
                    awaitNode { it.text?.toString()?.contains(BuildConfig.VERSION_NAME) == true }
                    awaitNode { it.text?.toString() == Label.UPDATES.en }
                }
            }
        } finally { root.toFile().deleteRecursively() }
        Unit
    }

    @Test fun douyinProtectionAndReservations() {
        val dir = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "dy-test")
        try {
            val file = dir.resolve("vault")
            val cookies = DouyinCookies(file, AndroidProtection())
            cookies.replace("sample=sentinel", false)
            assertFalse(Files.readAllBytes(file).decodeToString().contains("sentinel"))
            cookies.replace(".douyin.com\tTRUE\t/\tTRUE\t0\tsample\tupdated", true)
            assertNotNull(DouyinCookies(file, AndroidProtection()).updated.value)
            cookies.delete()
            assertFalse(Files.exists(file))
            val publisher = AndroidFiles(context.contentResolver, dir)
            val date = "200001010001"
            val claim = dir.resolve("album-claims").resolve(date)
            publisher.reserveAlbum(date).use {
                assertEquals(date, it.name)
                assertTrue(Files.exists(claim))
            }
            assertFalse(Files.exists(claim))
            publisher.reserveAlbum(date).use {
                assertEquals(date, it.name)
                it.commit()
            }
            AndroidFiles(context.contentResolver, dir).reserveAlbum(date).use {
                assertEquals("${date}_01", it.name)
            }
            assertTrue(Files.exists(claim))
            assertFalse(Files.exists(claim.resolveSibling("${date}_01")))
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun authenticatesAndRejectsTampering() {
        val secret = UUID.randomUUID().toString().encodeToByteArray()
        val sealed = AndroidProtection().encrypt(secret)
        assertFalse(secret.contentEquals(sealed))
        assertArrayEquals(secret, AndroidProtection().decrypt(sealed))
        sealed[sealed.lastIndex] = (sealed.last().toInt() xor 1).toByte()
        assertTrue(runCatching { AndroidProtection().decrypt(sealed) }.isFailure)
    }

    @Test fun embeddedExtractorRejectsFileProtocol() = runBlocking {
        val work = Files.createTempDirectory(context.cacheDir.toPath(), "engine-policy")
        try {
            val engine = YtDlp(prepareComponents(context))
            val failure = runCatching {
                engine.resolve(SourceLink("file:///forbidden-synthetic-sample.mp4", Website.OTHER), work)
            }.exceptionOrNull()
            assertEquals(FailureCode.PRIVATE_NETWORK, (failure as? LeviaException)?.code)
        } finally {
            work.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun androidShareExtractsBiliShortUrl() {
        val shared = "https://bili2233.cn/AbC123"
        val intent = android.content.Intent(context, MainActivity::class.java)
            .setAction(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT, "【示例视频】哔哩哔哩\n（$shared）。")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            val timeout = SystemClock.elapsedRealtime() + 30000
            while (true) {
                val root = instrumentation.uiAutomation.rootInActiveWindow
                fun hasUrl(node: android.view.accessibility.AccessibilityNodeInfo): Boolean {
                    if (node.isEditable && node.text?.toString() == shared) return true
                    return (0 until node.childCount).any { node.getChild(it)?.let(::hasUrl) == true }
                }
                if (root != null && hasUrl(root)) break
                assertTrue("Short URL not shown", SystemClock.elapsedRealtime() < timeout)
                SystemClock.sleep(200)
            }
        }
    }

    @Test fun retryMigratesBiliAndCapturesOnlyOptedInRequests() = runBlocking {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "bili")
        val resolver = context.contentResolver
        val tools = prepareComponents(context) { query ->
            when (query) {
                "vpn" -> "yes"
                "proxy bili2233.cn" -> "deny PROXY_PORT_MISMATCH"
                else -> "deny"
            }
        }
        val pipeline = Pipeline(root, tools, AndroidFiles(resolver))
        val queue = TaskQueue(ProtectedTasks(AndroidTasks(context), AndroidProtection()), pipeline, 1)
        try {
            val id = queue.submit(SourceLink("https://bili2233.cn/secretID?token=synthetic", Website.OTHER))
            suspend fun failed(attempt: Int) = kotlinx.coroutines.withTimeout(30000) {
                queue.states.first { rows -> rows.any {
                    it.spec.id == id && it.stage == Stage.FAILED && it.attempt == attempt
                } }.single { it.spec.id == id }
            }
            assertTrue(failed(0).requests.isEmpty())
            queue.retry(id, traceOnce = true)
            val state = failed(1)
            assertEquals(Website.BILIBILI, state.spec.source.website)
            assertEquals(FailureCode.SYSTEM_PROXY, state.failure)
            assertFalse(queue.detailedLog.value)
            val row = state.requests.first()
            assertEquals("yes", row.vpn)
            assertFalse(row.sent)
            assertNull(row.status)
            assertEquals("PROXY_PORT_MISMATCH", row.reason)
            val report = taskReport(listOf(state), false)
            val installed = context.packageManager.getPackageInfo(context.packageName, 0)
            assertTrue(report.plain.contains("Levia ${installed.versionName} versionCode=${installed.longVersionCode}"))
            assertTrue(report.detailed.contains("route_ms=") && report.detailed.contains("openssl="))
            assertFalse(report.plain.contains("bili2233.cn"))
            assertTrue(report.detailed.contains("https://bili2233.cn:443/_"))
            assertFalse(report.detailed.contains("secretID") || report.detailed.contains("synthetic"))
            val uri = requireNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "levia-test-${UUID.randomUUID()}.txt")
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                }))
            try {
                saveReport(resolver, uri, report.detailed)
                assertEquals(report.detailed, resolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            } finally {
                resolver.delete(uri, null, null)
            }
            queue.clearEvents()
            assertTrue(queue.states.value.single { it.spec.id == id }.requests.isEmpty())
            queue.stop(id, true)
            queue.forget(id)
        } finally {
            queue.close()
            root.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun proxyRefusalSurvivesQueueAndLogExport() = runBlocking {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "report")
        val resolver = context.contentResolver
        val records = AndroidTasks(context)
        val tools = prepareComponents(context) { "deny PROXY_PORT_MISMATCH" }
        val pipeline = Pipeline(root, tools, AndroidFiles(resolver))
        val queue = TaskQueue(ProtectedTasks(records, AndroidProtection()), pipeline, 1)
        try {
            val id = queue.submit(SourceLink("https://example.org/sample.mp4?token=synthetic", Website.OTHER))
            val task = kotlinx.coroutines.withTimeout(30000) {
                queue.states.first { rows -> rows.any { it.spec.id == id && it.stage == Stage.FAILED } }
                    .single { it.spec.id == id }
            }
            assertEquals(FailureCode.SYSTEM_PROXY, task.failure)
            assertTrue(task.requests.isEmpty())
            val preview = taskReport(listOf(task), false).plain
            assertTrue("SYSTEM_PROXY  RESOLVING  PROXY_PORT_MISMATCH" in preview)
            assertFalse("synthetic" in preview || "example.org" in preview || id in preview)
            val uri = requireNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "levia-test-${UUID.randomUUID()}.txt")
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                }))
            try {
                saveReport(resolver, uri, preview)
                assertEquals(preview, resolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            } finally {
                resolver.delete(uri, null, null)
            }
            queue.stop(id, true)
            queue.forget(id)
        } finally {
            queue.close()
            root.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun bundledAriaTransfersRealRanges() = runBlocking {
        val work = Files.createTempDirectory(context.cacheDir.toPath(), "range-fixture")
        try {
            val tools = prepareComponents(context)
            val script = work.resolve("range_fixture.py")
            instrumentation.context.assets.open("range_fixture.py").use { Files.copy(it, script) }
            val source = work.resolve("owned.mp4")
            Files.newOutputStream(source).use { out ->
                instrumentation.context.assets.open("motion.mp4").use { it.copyTo(out) }
                // Pad the synthetic clip past the range threshold without an encoder in the app.
                java.io.DataOutputStream(out).apply {
                    writeInt(12 * 1024 * 1024 + 8)
                    writeBytes("free")
                    val block = ByteArray(65536)
                    repeat(192) { write(block) }
                }
            }
            val output = StringBuilder()
            val code = tools.processes.execute(tools.python, listOf("-s", "-B", script.toString(),
                tools.bridge.toString(), tools.ytDlpArchive.toString(), requireNotNull(tools.aria2c).toString()),
                work, 90000) { line ->
                if (line.startsWith("RANGE_TEST")) android.util.Log.i("LeviaRange", line)
                output.appendLine(line.take(450))
            }
            assertEquals(output.toString().takeLast(1200), 0, code)
            assertTrue("RANGE_TEST verified" in output)
            assertTrue("mp4" in Ffmpeg(tools).probe(work.resolve("raw.mp4")).container.split(','))
        } finally {
            work.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun nativeConversionAndMediaStoreRoundTrip() = runBlocking {
        val work = Files.createTempDirectory(context.cacheDir.toPath(), "device-suite")
        val published = mutableListOf<Uri>()
        val resolver = context.contentResolver
        try {
            val binaries = prepareComponents(context)
            val version = YtDlp(binaries).version(work)
            assertTrue(version.matches(Regex("[0-9]{4}[.][0-9]{1,2}[.][0-9]{1,2}.*")))
            val input = work.resolve("clip.mp4")
            instrumentation.context.assets.open("motion.mp4").use { Files.copy(it, input) }
            val gif = work.resolve("output.gif")
            val processor = Ffmpeg(binaries)
            processor.gif(input, gif, GifOptions(fps = 4))
            val probe = processor.probe(gif, countFrames = true)
            assertEquals("gif", probe.container)
            assertEquals(8L, probe.frames)
            val attempts = mutableListOf<GifReport>()
            processor.gif(input, gif, GifOptions(sizeLimitMb = 1), attempts::add)
            assertEquals(Files.size(gif), attempts.last().bytes)
            assertTrue(Files.size(gif) <= 1_000_000)
            val publisher = AndroidFiles(resolver)
            val base = "levia-suite-" + UUID.randomUUID()
            for (expected in listOf("$base.gif", "${base}_01.gif")) {
                val file = publisher.publish(gif, base, "gif")
                val uri = Uri.parse(file.location)
                published.add(uri)
                assertEquals(expected, file.name)
                assertEquals(FileCheck.VERIFIED, publisher.inspect(file))
                assertArrayEquals(Files.readAllBytes(gif), resolver.openInputStream(uri)!!.use { it.readBytes() })
            }
        } finally {
            published.forEach { resolver.delete(it, null, null) }
            work.toFile().deleteRecursively()
        }
        Unit
    }
}
