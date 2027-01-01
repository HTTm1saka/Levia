// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.local

import java.nio.file.Files
import java.time.Instant
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceTimeBy
import org.leviamedia.core.Label

class UpdatesTest {
    @Test fun androidBundledNightlyCanUpgradeToStable() = runBlocking {
        val version = "2026.11.04.232659"
        assertFalse(EngineRelease.validVersion(version))
        assertFalse(validBundledVersion("2026.11.04.250000"))
        assertFalse(validBundledVersion("2026.02.30.232659"))
        val root = Files.createTempDirectory("levia-nightly")
        val bundled = LocalComponents(root, root, null, null, root, root, root, LocalProcesses(emptyMap()))
        val bytes = "2026.12.12".encodeToByteArray()
        val release = EngineRelease("2026.12.12", bytes.inputStream().sha256(), bytes.size)
        val store = EngineStore(root, bundled) { _, _, smoke -> if (smoke) release.version else version }
        try {
            store.restore()
            assertEquals(version, store.version)
            assertFalse(store.install(release.copy(version = "2026.11.04")) { error("downgrade") })
            assertTrue(store.install(release) { bytes })
            assertEquals(release.version, store.version)
            store.reset()
            assertEquals(version, store.version)
        } finally { root.toFile().deleteRecursively() }
        Unit
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun rateLimitAndLocalVersionFailureAreDistinct() = runTest {
        val now = Instant.now()
        val retry = now.plusSeconds(120)
        assertEquals(retry, retryTime(null, "120", now))
        assertEquals(retry, retryTime(retry.epochSecond.toString(), "120", now))
        assertNull(retryTime("0", "-1", now))
        val root = Files.createTempDirectory("levia-limit")
        val bundled = LocalComponents(root, root, null, null, root, root, root, LocalProcesses(emptyMap()))
        var probes = 0
        var requests = 0
        var checks = 0
        val updates = Updates(backgroundScope, EngineStore(root, bundled) { _, _, _ ->
            if (++probes <= 2) error("startup failed")
            "2025.11.12"
        }, { _, _ ->
            if (++checks == 1) ReleaseResult(Label.NEW_VERSION, "v2.0.0")
            else ReleaseResult(Label.RATE_LIMIT, reset = retry)
        },
            { requests++; throw EngineRateLimit(retry) })
        try {
            updates.start("1.0.0", true)
            runCurrent()
            assertEquals(Label.ENGINE_PROBE, updates.state.value.engineStatus)
            assertEquals(0, requests)
            updates.checkApp()
            runCurrent()
            val limited = assertNotNull(updates.state.value.release)
            assertEquals(Label.RATE_LIMIT, limited.status)
            assertTrue(limited.available)
            assertEquals("v2.0.0", limited.tag)
            updates.checkEngine()
            runCurrent()
            assertEquals(Label.RATE_LIMIT, updates.state.value.engineStatus)
            assertEquals(retry, updates.state.value.engineReset)
            assertEquals("2025.11.12", updates.state.value.engineVersion)
            updates.checkEngine(false)
            runCurrent()
            assertEquals(1, requests)
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun officialAssetOnly() {
        val release = EngineRelease("2026.12.12", "a".repeat(64), 32)
        val asset = """{"name":"yt-dlp","browser_download_url":"${release.url}","size":32,"digest":"sha256:${release.hash}"}"""
        val body = """{"tag_name":"2026.12.12","draft":false,"prerelease":false,"assets":[$asset]}"""
        assertEquals(release, EngineRelease.parse(body))
        for (bad in listOf(body.replace("false", "true"), body.replace("github.com", "example.com"),
            body.replace("sha256:", ""), body.replace(":32", ":20000000"), body.replace(asset, "$asset,$asset"),
            body.replace("2026.12.12", "2026.02.30"), body.replace("2026.12.12", "../escape"))) {
            assertFails { EngineRelease.parse(bad) }
        }
    }

    @Test fun intervalAndCache() {
        val start = 1_000L
        assertTrue(due(0, start, true))
        assertTrue(due(start, start - 1, true))
        assertFalse(due(start, start + 86_399_999, true))
        assertTrue(due(start, start + 86_400_000, true))
        assertTrue(due(start, start + 3_600_000, false))
        assertFalse(due(start, start + 3_599_999, false))
        val url = Releases.pages + "/download/v2.0.0/Levia-arm64.apk"
        assertEquals(url, Releases.cached("1.0.0", true, "v2.0.0", url)?.asset)
        assertNull(Releases.cached("1.0.0", false, "v2.0.0", url)?.asset)
        assertNull(Releases.cached("1.0.0", true, "v2.0.0", "https://example.com/Levia-arm64.apk")?.asset)
        assertEquals(Label.CURRENT, Releases.cached("2.0.0", true, "v2.0.0", url)?.status)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun schedulingPersistsAndManualChecksBypassSwitches() = runTest {
        val root = Files.createTempDirectory("levia-scheduler")
        val bundled = LocalComponents(root, root, null, null, root, root, root, LocalProcesses(emptyMap()))
        var apps = 0
        var engines = 0
        val release = EngineRelease("2026.12.12", "a".repeat(64), 32)
        fun controller() = Updates(backgroundScope, EngineStore(root, bundled) { _, _, _ -> release.version },
            { _, _ -> apps++; ReleaseResult(Label.NEW_VERSION, "v2.0.0") }, { engines++; release })
        try {
            val first = controller()
            first.start("1.0.0", true)
            first.start("1.0.0", true)
            runCurrent()
            assertEquals(1, apps)
            assertEquals(1, engines)
            val cached = controller()
            cached.start("1.0.0", true)
            runCurrent()
            assertEquals(Label.NEW_VERSION, cached.state.value.release?.status)
            assertEquals(1, apps)
            assertEquals(1, engines)
            cached.automatic(true, false)
            cached.automatic(false, false)
            runCurrent()
            val disabled = controller()
            disabled.start("1.0.1", true)
            runCurrent()
            assertFalse(disabled.state.value.autoApp)
            assertFalse(disabled.state.value.autoEngine)
            assertEquals(1, apps)
            disabled.checkApp()
            disabled.checkEngine()
            runCurrent()
            assertEquals(2, apps)
            assertEquals(2, engines)
        } finally { root.toFile().deleteRecursively() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun startupRetriesNetworkFailuresOnceInOrder() = runTest {
        val root = Files.createTempDirectory("levia-retry")
        val bundled = LocalComponents(root, root, null, null, root, root, root, LocalProcesses(emptyMap()))
        val calls = mutableListOf<String>()
        val updates = Updates(backgroundScope, EngineStore(root, bundled) { _, _, _ -> "2026.12.12" },
            { _, _ -> calls.add("app"); ReleaseResult(Label.UPDATE_NETWORK) },
            { calls.add("engine"); throw java.io.IOException() })
        try {
            updates.start("1.0.0", false)
            advanceTimeBy(4000)
            assertEquals(listOf("app", "app", "engine", "engine"), calls)
            assertEquals(Label.UPDATE_NETWORK, updates.state.value.engineStatus)
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun atomicInstallAndRecovery() = runBlocking {
        val root = Files.createTempDirectory("levia-updates")
        val bundled = LocalComponents(root, root, null, null, root, root, root, LocalProcesses(emptyMap()))
        val bytes = "2026.12.12".encodeToByteArray()
        val release = EngineRelease("2026.12.12", bytes.inputStream().sha256(), bytes.size)
        fun store() = EngineStore(root, bundled) { tools, _, smoke ->
            if (smoke) Files.readString(tools.ytDlpArchive) else "2025.11.12"
        }
        try {
            val first = store()
            first.restore()
            val lease = first.active
            assertFails { first.install(release) { ByteArray(bytes.size) } }
            assertFails { first.install(release.copy(version = "2026.12.13")) { bytes } }
            assertSame(lease, first.active)
            assertFalse(first.install(release, allowed = { false }) { bytes })
            assertSame(lease, first.active)
            assertTrue(first.install(release) { bytes })
            assertFalse(first.install(release) { error("unexpected download") })
            assertSame(bundled, lease)
            assertNotEquals(lease, first.active)
            val second = store()
            second.restore()
            assertEquals(first.active, second.active)
            assertFails { second.install(release.copy(version = "2026.12.14")) { ByteArray(2) } }
            assertEquals(first.active, second.active)
            Files.write(second.active.ytDlpArchive, ByteArray(bytes.size))
            val third = store()
            assertFails { third.restore() }
            assertSame(bundled, third.active)
            assertTrue(third.install(release) { bytes })
            third.reset()
            assertSame(bundled, third.active)
            assertTrue(Files.exists(first.active.ytDlpArchive))
            val fourth = store()
            fourth.restore()
            assertFalse(fourth.external)
            assertFalse(Files.exists(first.active.ytDlpArchive))
        } finally { root.toFile().deleteRecursively() }
    }
}
