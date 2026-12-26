// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import org.json.JSONObject
import org.leviamedia.core.FailureCode
import org.leviamedia.core.Label
import org.leviamedia.core.LeviaException
import org.leviamedia.core.Strings
import org.leviamedia.local.SiteCookies

internal const val BILI_LOGIN_PAGE =
    "https://passport.bilibili.com/h5-app/passport/login?gourl=https%3A%2F%2Fm.bilibili.com%2F"
internal const val BILI_COOKIE_SCOPE = "https://api.bilibili.com/"
private const val NAV = BILI_COOKIE_SCOPE + "x/web-interface/nav"

// Keep the site's own agreement controls in document flow. With absolute
// positioning the notice can cover both the button and the mode switch.
private const val LOGIN_LAYOUT = """
    (() => {
        if (location.origin !== 'https://passport.bilibili.com' ||
            location.pathname !== '/h5-app/passport/login' ||
            document.getElementById('levia-login-layout')) return;
        const style = document.createElement('style');
        style.id = 'levia-login-layout';
        style.textContent = '.login-wrap .explain-tips { position: static !important; margin: 20px 0 24px !important; }' +
            '.login-wrap .explain-tips a { display: inline-block; padding: 8px 2px; }';
        document.head.appendChild(style);
    })()
"""

internal fun biliLoginPage(uri: Uri): Boolean =
    uri.scheme == "https" && uri.encodedAuthority in setOf("passport.bilibili.com", "m.bilibili.com", "www.bilibili.com")

// Only send the filtered session to the fixed HTTPS endpoint. Never follow
// redirects with it, cache the response, or report account details.
private fun verifyLogin(session: String): Boolean {
    val connection = URL(NAV).openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("Referer", "https://www.bilibili.com/")
        connection.setRequestProperty("Cookie", session)
        check(connection.responseCode == 200)
        val json = connection.inputStream.bufferedReader().use { reader ->
            val buf = CharArray(4096)
            buildString {
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    check(length + n <= 262144)
                    append(buf, 0, n)
                }
            }
        }
        val result = JSONObject(json)
        if (result.optInt("code") == -101) return false
        check(result.get("code") == 0)
        return result.getJSONObject("data").get("isLogin") == true
    } finally {
        connection.disconnect()
    }
}

// The app's WebView store is reserved for this login. Only one dialog may
// own it at a time, including when two share activities are open.
internal class BiliLoginPage(context: Context, private val status: (Label?) -> Unit) {
    companion object { private var inUse = false }
    init { check(!inUse) }
    val view = WebView(context)
    private val cookies = CookieManager.getInstance()
    private var closed = false
    var termsUrl by mutableStateOf<String?>(null)
        private set

    fun returnToLogin() {
        if (view.canGoBack()) view.goBack() else view.loadUrl(BILI_LOGIN_PAGE)
        status(null)
    }

    fun open() {
        check(!inUse)
        inUse = true
        try {
            configure()
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        view.apply {
            isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_NO_CACHE
                // target="_blank" agreements must use the same restricted view.
                setSupportMultipleWindows(false)
            }
            cookies.setAcceptThirdPartyCookies(this, false)
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage) = true
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    // Only expose the public document path. Never transfer the
                    // login URL, query, fragment, or session to another app.
                    termsUrl = url.substringBefore('?').substringBefore('#')
                        .takeIf { it.startsWith("https://www.bilibili.com/blackboard/") }
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!closed && url.substringBefore('?').substringBefore('#') == BILI_LOGIN_PAGE.substringBefore('?'))
                        view.evaluateJavascript(LOGIN_LAYOUT, null)
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    if (request.isForMainFrame) !biliLoginPage(request.url) else request.url.scheme != "https"

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.scheme != "https" || request.isForMainFrame && !biliLoginPage(request.url))
                        return WebResourceResponse("text/plain", "UTF-8", null)
                    return null
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) status(Label.BILI_LOGIN_PAGE_ERROR)
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                    if (request.isForMainFrame) status(Label.BILI_LOGIN_PAGE_ERROR)
                }
            }
        }
        WebStorage.getInstance().deleteAllData()
        cookies.removeAllCookies {
            if (!closed) {
                view.loadUrl(BILI_LOGIN_PAGE)
                status(null)
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        try {
            view.stopLoading()
            view.clearCache(true)
            view.clearHistory()
            view.destroy()
        } finally {
            inUse = false
            cookies.removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
    }

    suspend fun save(saved: SiteCookies, verify: (String) -> Boolean = ::verifyLogin): Label? =
        withContext(Dispatchers.IO) {
            try {
                saved.saveBiliLogin(cookies.getCookie(BILI_COOKIE_SCOPE)) {
                    try { verify(it) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { throw LeviaException(FailureCode.NETWORK) }
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: LeviaException) {
                if (e.code == FailureCode.COOKIE_INVALID) Label.BILI_LOGIN_MISSING else Label.BILI_LOGIN_FAILED
            } catch (_: Exception) {
                Label.BILI_LOGIN_SAVE_FAILED
            }
        }
}

@Composable
internal fun BiliLoginDialog(saved: SiteCookies, strings: Strings, useNow: Boolean,
                            dismiss: () -> Unit, onSaved: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var page by remember(attempt) { mutableStateOf<BiliLoginPage?>(null) }
    val termsUrl = page?.termsUrl
    val readingTerms = termsUrl != null
    val back: () -> Unit = {
        if (!busy) {
            if (readingTerms) page?.returnToLogin() else dismiss()
        }
    }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = back, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn,
        dismissOnClickOutside = false, decorFitsSystemWindows = false,
    )) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                var message by remember(attempt) { mutableStateOf<Label?>(Label.LOOKING) }
                val context = LocalContext.current
                DisposableEffect(attempt) {
                    val browser = runCatching { BiliLoginPage(context) { message = it }.also { it.open() } }
                        .getOrElse { message = Label.BILI_LOGIN_PAGE_ERROR; null }
                    page = browser
                    onDispose { browser?.close() }
                }
                val browser = page
                val links = LocalUriHandler.current
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(back, enabled = !busy) { Text(strings[if (readingTerms) Label.BACK else Label.CANCEL]) }
                    if (termsUrl != null) TextButton({
                        runCatching { links.openUri(termsUrl) }.onFailure { message = Label.ERROR }
                    }) { Text(strings[Label.BILI_TERMS_OPEN]) }
                    if (message == Label.BILI_LOGIN_PAGE_ERROR) {
                        TextButton({ attempt++ }, enabled = !busy) { Text(strings[Label.RETRY]) }
                    }
                    if (!readingTerms) Button({
                        if (browser != null && !busy) {
                            busy = true
                            scope.launch {
                                message = browser.save(saved)
                                busy = false
                                if (message == null) onSaved()
                            }
                        }
                    }, enabled = browser != null && !busy && message != Label.LOOKING) {
                        Text(strings[when {
                            busy -> Label.LOOKING
                            useNow -> Label.BILI_LOGIN_USE
                            else -> Label.BILI_LOGIN_SAVE
                        }])
                    }
                }
                if (!readingTerms || message != null) Text(strings[message ?: Label.BILI_LOGIN_NOTE], Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message == null || message == Label.LOOKING) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error)
                if (browser != null) key(browser) {
                    AndroidView({ browser.view }, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}
