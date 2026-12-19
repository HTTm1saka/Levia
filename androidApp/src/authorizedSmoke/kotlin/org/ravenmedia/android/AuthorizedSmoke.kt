// SPDX-License-Identifier: GPL-3.0-only
package org.ravenmedia.android

import androidx.test.platform.app.InstrumentationRegistry
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.ravenmedia.core.*
import org.ravenmedia.local.*

/** Local-only. Install with -PauthorizedSmoke -PdeviceSuite -PemulatorTest, send one authorized URL over stdin. */
class AuthorizedSmoke {
    @Test fun animatedX() = sampleTest(Website.X)
    @Test fun biliVideo() = sampleTest(Website.BILIBILI)
    @Test fun youtubeVideo() = sampleTest(Website.YOUTUBE)
    @Test fun biliPreview() = sampleTest(Website.BILIBILI, true)

    private fun sampleTest(site: Website, preview: Boolean = false) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".integration"))
        val sample = context.filesDir.resolve("authorized-input")
        val source = try { WebLinks.parse(sample.readText()).single() } finally { sample.delete() }
        check(source.website == site)
        val report = context.filesDir.resolve("authorized-result")
        report.delete()
        val work = Files.createTempDirectory(context.cacheDir.toPath(), "raven-live")
        val hostTunnel = InstrumentationRegistry.getArguments().getString("hostTunnel") == "true"
        val policy = SystemRoute(context)
        val tools = prepareComponents(context) { query ->
            // Only for an AVD whose host (not Android) owns the verified synthetic-address route.
            if (hostTunnel && (query.startsWith("address 198.18.") || query.startsWith("address 198.19."))) "vpn"
            else policy(query)
        }
        try {
            val pipeline = Pipeline(work, tools, AndroidFiles(context.contentResolver))
            val queue = TaskQueue(ProtectedTasks(AndroidTasks(context), AndroidProtection()), pipeline, 1,
                appBuild = appBuildId())
            queue.use {
                queue.detailedLog.value = true
                var requests = 0
                val id = if (preview) {
                    val workspace = Workspace(this, queue, preconnect = true)
                    val before = queue.states.value.size
                    workspace.input(source.url)
                    check(!workspace.panel.value.configuring && workspace.panel.value.loading)
                    val ready = withTimeout(120_000) { workspace.panel.first { !it.loading } }
                    report.writeText(Diagnostics.requestReport(ready.requests, true))
                    check(ready.item != null && ready.problem == null) { "lookup=${ready.problem}" }
                    check(decodePoster(ready.poster, 320) != null) { "missing poster" }
                    check(queue.states.value.size == before)
                    requests = ready.requests.size
                    check(requests > 0 && ready.requests.none { it.stage == Stage.DOWNLOADING })
                    workspace.openDownload()
                    check(workspace.panel.value.configuring && !workspace.panel.value.loading)
                    workspace.closeDownload()
                    workspace.openDownload()
                    workspace.submit()
                    withTimeout(10_000) { queue.states.first { it.size > before }.first().spec.id }
                } else queue.submit(source, if (site == Website.YOUTUBE) DownloadOptions(quality = Quality.DATA_SAVER) else DownloadOptions())
                val state = withTimeout(240_000) {
                    queue.states.first { rows -> rows.any { it.spec.id == id && it.stage in setOf(Stage.COMPLETED, Stage.FAILED) } }
                        .single { it.spec.id == id }
                }
                try {
                    report.writeText(taskReport(listOf(state), false).detailed)
                    check(state.stage == Stage.COMPLETED) { "Stage=${state.events.map { it.stage }} error=${state.failure}" }
                    if (preview) {
                        check(state.requests.count { it.stage == Stage.RESOLVING } == requests) { "extracted twice" }
                        check(state.requests.any { it.stage == Stage.DOWNLOADING })
                        check(decodePoster(queue.cover(state.spec), 320) != null)
                        report.appendText("\npreview_requests=$requests extracted_once=true cover_verified=true")
                    }
                    val output = state.artifacts.single()
                    if (site == Website.X) check(output.name == state.spec.created.localFileBase + ".gif")
                    val copy = work.resolve(if (site == Website.X) "verify.gif" else "verify.mp4")
                    AndroidFiles(context.contentResolver).open(output).use { input -> Files.copy(input, copy) }
                    val probe = Ffmpeg(tools).probe(copy, true)
                    if (site == Website.X) check(probe.container == "gif")
                    check((probe.frames ?: 0) > 1 && (probe.duration ?: 0.0) > 0)
                    report.appendText("\nverified frames=${probe.frames} duration=${probe.duration} bytes=${output.bytes}")
                    android.util.Log.i("RavenSmoke", "frames=${probe.frames} duration=${probe.duration} bytes=${output.bytes}")
                } finally {
                    state.artifacts.forEach { context.contentResolver.delete(android.net.Uri.parse(it.location), null, null) }
                    if (state.stage == Stage.FAILED) queue.stop(id, true)
                    queue.forget(id)
                }
            }
        } finally { work.toFile().deleteRecursively() }
        Unit
    }
}
