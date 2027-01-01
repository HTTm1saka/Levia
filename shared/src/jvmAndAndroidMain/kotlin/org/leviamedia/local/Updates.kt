// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.Properties
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.leviamedia.core.Label

data class UpdateState(
    val ready: Boolean = false,
    val autoApp: Boolean = true,
    val autoEngine: Boolean = true,
    val release: ReleaseResult? = null,
    val engineVersion: String? = null,
    val external: Boolean = false,
    val engineStatus: Label? = null,
    val engineReset: Instant? = null,
    val saveFailed: Boolean = false,
)

internal fun due(last: Long, now: Long, success: Boolean): Boolean =
    last <= 0 || now < last || now - last >= (if (success) 86_400_000L else 3_600_000L)

class Updates internal constructor(
    private val scope: CoroutineScope,
    private val store: EngineStore,
    private val releases: suspend (String, Boolean) -> ReleaseResult = { version, android -> Releases.check(version, android) },
    private val latest: suspend () -> EngineRelease = EngineSource::latest,
) {
    private val mutable = MutableStateFlow(UpdateState())
    val state = mutable.asStateFlow()
    private val prefs = Properties()
    private val file = store.root.resolve("settings")
    private val writeLock = Mutex()
    private val engineLock = Mutex()
    private val appLock = Mutex()
    private lateinit var current: String
    private var android = false
    private var started = false

    @Synchronized fun start(version: String, mobile: Boolean) {
        if (started) return
        started = true
        current = version
        android = mobile
        scope.launch {
            try {
                if (Files.exists(file)) Files.newInputStream(file).use { prefs.load(it) }
            } catch (_: Exception) {
                mutable.update { it.copy(autoApp = false, autoEngine = false, saveFailed = true) }
            }
            fun retryAt(key: String) = prefs.getProperty(key + "Retry")?.toLongOrNull()?.let {
                Instant.ofEpochMilli(it).takeIf { time -> time > Instant.now() }
            }
            val appRetry = retryAt("app")
            val engineRetry = retryAt("engine")
            mutable.update { it.copy(
                autoApp = prefs.getProperty("autoApp")?.toBoolean() ?: it.autoApp,
                autoEngine = prefs.getProperty("autoEngine")?.toBoolean() ?: it.autoEngine,
                release = if (prefs["appVersion"] == current) {
                    val cached = Releases.cached(current, android, prefs.getProperty("tag").orEmpty(), prefs.getProperty("asset"))
                    if (appRetry == null) cached else ReleaseResult(Label.RATE_LIMIT, cached?.tag,
                        asset = cached?.asset, reset = appRetry, available = cached?.available == true)
                } else null,
                engineStatus = if (engineRetry != null) Label.RATE_LIMIT else null,
                engineReset = engineRetry
            ) }
            try {
                store.restore()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                mutable.update { it.copy(engineStatus = if (store.version == null) Label.ENGINE_PROBE else Label.ENGINE_FAILED,
                    engineReset = null) }
            }
            mutable.update { it.copy(ready = true, engineVersion = store.version, external = store.external) }
            while (isActive) {
                // Avoid competing for the first connection to api.github.com on a cold start.
                if (state.value.autoApp) checkApp(false).join()
                if (state.value.autoEngine) checkEngine(false).join()
                delay(60_000)
            }
        }
    }

    private suspend fun save(change: Properties.() -> Unit) = writeLock.withLock {
        prefs.change()
        try {
            Files.createDirectories(store.root)
            val temp = Files.createTempFile(store.root, "stage", ".tmp")
            try {
                Files.newOutputStream(temp).use { prefs.store(it, null) }
                Files.move(temp, file, ATOMIC_MOVE)
            } finally { Files.deleteIfExists(temp) }
            mutable.update { it.copy(saveFailed = false) }
        } catch (_: Exception) { mutable.update { it.copy(saveFailed = true) } }
    }

    fun automatic(app: Boolean, enabled: Boolean) {
        mutable.update { if (app) it.copy(autoApp = enabled) else it.copy(autoEngine = enabled) }
        scope.launch {
            save {
                setProperty("autoApp", state.value.autoApp.toString())
                setProperty("autoEngine", state.value.autoEngine.toString())
            }
            if (enabled) {
                if (app) checkApp(false) else checkEngine(false)
            }
        }
    }

    private fun pending(key: String): Boolean {
        val retry = prefs.getProperty(key + "Retry")?.toLongOrNull()
        val now = System.currentTimeMillis()
        if (retry != null && retry <= now + 86_400_000L) return now >= retry
        return due(prefs.getProperty(key)?.toLongOrNull() ?: 0L, now, prefs.getProperty(key + "Ok").toBoolean())
    }

    private fun Properties.record(key: String, ok: Boolean, retry: Instant? = null) {
        if (retry == null) remove(key + "Retry") else setProperty(key + "Retry", retry.toEpochMilli().toString())
        setProperty(key, System.currentTimeMillis().toString())
        setProperty(key + "Ok", ok.toString())
    }

    fun checkApp(manual: Boolean = true): Job {
        return scope.launch {
            if (!appLock.tryLock()) return@launch
            try {
                if (!manual && (!state.value.autoApp || prefs["appVersion"] == current && !pending("app"))) return@launch
                val previous = state.value.release
                mutable.update { it.copy(release = ReleaseResult(Label.LOOKING)) }
                var result = releases(current, android)
                if (!manual && result.status == Label.UPDATE_NETWORK) {
                    delay(1500)
                    if (state.value.autoApp) result = releases(current, android)
                }
                // A temporary failure must not erase a validated upgrade or its installer.
                if (result.status in listOf(Label.RATE_LIMIT, Label.UPDATE_NETWORK, Label.API_ERROR) &&
                    previous?.available == true) {
                    result = result.copy(tag = previous.tag, asset = previous.asset, available = previous.available)
                }
                mutable.update { it.copy(release = result) }
                save {
                    record("app", result.status in listOf(Label.CURRENT, Label.NEW_VERSION, Label.NO_STABLE), result.reset)
                    setProperty("appVersion", current)
                    setProperty("tag", result.tag.orEmpty())
                    setProperty("asset", result.asset.orEmpty())
                }
            } finally { appLock.unlock() }
        }
    }

    private suspend fun <T> engineRequest(manual: Boolean, request: suspend () -> T): T {
        return try { request() } catch (failure: java.io.IOException) {
            if (manual) throw failure
            delay(1500)
            if (!state.value.autoEngine) throw failure
            request()
        }
    }

    fun checkEngine(manual: Boolean = true, reset: Boolean = false): Job {
        return scope.launch {
            if (!engineLock.tryLock()) return@launch
            try {
                if (!manual && (!state.value.autoEngine || !pending("engine"))) return@launch
                mutable.update { it.copy(engineStatus = Label.LOOKING, engineReset = null) }
                var retry: Instant? = null
                val status = try {
                    if (reset) {
                        store.reset()
                        automatic(false, false)
                        null
                    } else {
                        if (store.version == null) store.restore()
                        val release = engineRequest(manual, latest)
                        if (!manual && !state.value.autoEngine) {
                            mutable.update { it.copy(engineStatus = null) }
                            return@launch
                        }
                        val installed = store.install(release, allowed = { manual || state.value.autoEngine }) {
                            engineRequest(manual) { EngineSource.download(it) }
                        }
                        when {
                            installed -> Label.ENGINE_DONE
                            !manual && !state.value.autoEngine -> null
                            else -> Label.CURRENT
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: EngineRateLimit) {
                    retry = e.reset
                    Label.RATE_LIMIT
                }
                catch (_: java.io.IOException) { if (store.version == null) Label.ENGINE_PROBE else Label.UPDATE_NETWORK }
                catch (_: Exception) { if (store.version == null) Label.ENGINE_PROBE else Label.ENGINE_FAILED }
                mutable.update { it.copy(engineStatus = status, engineReset = retry, engineVersion = store.version, external = store.external) }
                if (status != null) save { record("engine", status == Label.CURRENT || status == Label.ENGINE_DONE, retry) }
            } finally { engineLock.unlock() }
        }
    }
}
