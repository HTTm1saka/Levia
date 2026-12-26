// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.android

import android.annotation.SuppressLint
import android.app.Service
import android.content.*
import android.os.*
import android.webkit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val browserLock = Mutex()

internal suspend fun browserPlayback(context: Context, id: String): String? = browserLock.withLock {
    withContext(Dispatchers.Main.immediate) {
        val result = CompletableDeferred<String?>()
        val listener = Messenger(Handler(Looper.getMainLooper()) { message ->
            result.complete(message.data.getString("data"))
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                try {
                    Messenger(binder).send(Message.obtain().apply {
                        replyTo = listener
                        data = Bundle().apply { putString("id", id) }
                    })
                } catch (_: RemoteException) { result.complete(null) }
            }
            override fun onServiceDisconnected(name: ComponentName) { result.complete(null) }
            override fun onBindingDied(name: ComponentName) { result.complete(null) }
            override fun onNullBinding(name: ComponentName) { result.complete(null) }
        }
        val bound = context.bindService(Intent(context, PlaybackService::class.java), connection, Context.BIND_AUTO_CREATE)
        try {
            if (bound) withTimeoutOrNull(21000) { result.await() } else null
        } finally {
            result.cancel()
            context.unbindService(connection)
        }
    }
}

// Separate app-private process and WebView data directory from Bilibili login.
class PlaybackService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var browser: WebView? = null
    private var reply: Messenger? = null
    private val requests by lazy {
        Messenger(Handler(Looper.getMainLooper()) { message ->
            val id = message.data.getString("id").orEmpty()
            finish(null)
            reply = message.replyTo
            if (id.matches(Regex("[0-9]{1,24}"))) {
                try { open(id) } catch (_: Exception) { finish(null) }
            } else finish(null)
            true
        })
    }

    override fun onBind(intent: Intent) = requests.binder
    override fun onUnbind(intent: Intent): Boolean { finish(null); return false }
    override fun onDestroy() { finish(null); super.onDestroy() }

    private fun finish(value: String?) {
        handler.removeCallbacksAndMessages(null)
        val recipient = reply
        reply = null
        val view = browser
        browser = null
        view?.let {
            it.stopLoading()
            it.clearHistory()
            it.clearCache(true)
            it.destroy()
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().removeAllCookies(null)
        }
        try {
            recipient?.send(Message.obtain().apply {
                data = Bundle().apply { putString("data", value) }
            })
        } catch (_: RemoteException) { }
    }

    private val domain = Regex("(^|[.])(iesdouyin|douyin|douyinstatic|douyinpic|douyinvod|douyincdn|zjcdn|byteimg|bytedance|snssdk|amemv|bytedancecdn|bytednsdoc|bytegoofy|ibytedtos|bytetos|bytecdn|bytescm|zijieapi)[.]com$")

    @SuppressLint("SetJavaScriptEnabled")
    private fun open(id: String) {
        val page = "https://www.iesdouyin.com/share/video/$id/"
        val script = assets.open("douyin-playback.js").bufferedReader().use { it.readText() }.replace("WORK_ID", id)
        val view = WebView(this)
        browser = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage) = true
        }
        view.setDownloadListener { _, _, _, _, _ -> }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !request.isForMainFrame || request.url.toString().substringBefore('?').substringBefore('#') != page

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url
                if (u.scheme == "https" && u.port in listOf(-1, 443) && u.userInfo == null &&
                    domain.containsMatchIn(u.host.orEmpty()) &&
                    (!request.isForMainFrame || u.toString().substringBefore('?').substringBefore('#') == page)) return null
                return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), null)
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                browser = null
                view.destroy()
                finish(null)
                return true
            }
        }
        val metrics = resources.displayMetrics
        view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        handler.postDelayed({ finish(null) }, 18000)
        fun poll() {
            if (view !== browser) return
            view.evaluateJavascript(script) { value ->
                if (view !== browser) return@evaluateJavascript
                if (value != null && value.startsWith("{") && value.length <= 12000) finish(value)
                else handler.postDelayed({ poll() }, 350)
            }
        }
        view.loadUrl(page)
        handler.postDelayed({ poll() }, 400)
    }
}
