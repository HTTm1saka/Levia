// SPDX-License-Identifier: GPL-3.0-only
package org.leviamedia.android

import androidx.test.platform.app.InstrumentationRegistry
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.leviamedia.core.*
import org.leviamedia.local.*

/** Local-only. Install with -PauthorizedSmoke -PdeviceSuite -PemulatorTest, send one authorized URL over stdin. */
class AuthorizedSmoke {
    @Test fun douyinBrowser() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".integration"))
        val input = context.filesDir.resolve("authorized-input")
        val id = try { input.readText().trim() } finally { input.delete() }
        check(id.matches(Regex("[0-9]{1,24}")))
        val result = prepareComponents(context).browserPlayback!!.invoke(id)
        checkNotNull(result) { "No active video returned by Android WebView" }
        val row = org.json.JSONObject(result)
        check(row.getString("src").startsWith("https://"))
        check(row.getInt("width") > 0 && row.getInt("height") > 0 && row.getInt("duration") > 0)
    }

    @Test fun animatedX() = sampleTest(Website.X)
    @Test fun biliVideo() = sampleTest(Website.BILIBILI)
    @Test fun youtubeVideo() = sampleTest(Website.YOUTUBE)
    @Test fun douyinVideo() = sampleTest(Website.DOUYIN, true)
    @Test fun biliPreview() = sampleTest(Website.BILIBILI, true)

    private fun sampleTest(site: Website, preview: Boolean = false) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".integration"))
        val sample = context.filesDir.resolve("authorized-input")
        val source = try { WebLinks.parse(sample.readText()).single() } finally { sample.delete() }
        check(source.website == site)
        val report = context.filesDir.resolve("authorized-result")
        report.delete()
        val work = Files.createTempDirectory(context.cacheDir.toPath(), "levia-live")
        val hostTunnel = InstrumentationRegistry.getArguments().getString("hostTunnel") == "true"
        val policy = SystemRoute(context)
        val tools = prepareComponents(context) { query ->
            // Only for an AVD whose host (not Android) owns the verified synthetic-address route.
            if (hostTunnel && (query.startsWith("address 198.18.") || query.startsWith("address 198.19."))) "vpn"
            else policy(query)
        }
        try {
            // Offline replay uses two explicitly supplied MP4s and the production parser and muxer.
            val replay = site == Website.DOUYIN && InstrumentationRegistry.getArguments().getString("replayPair") == "true"
            val engine = if (replay) {
                val script = work.resolve("replay.py")
                val transport = """
                    import io, sys, json, urllib.request
                    from pathlib import Path
                    sys.path.insert(0, sys.argv[1])
                    from yt_dlp import YoutubeDL
                    def replay(self, req):
                        if req.url == "https://www.iesdouyin.com/share/video/123/":
                            url = "https://aweme.snssdk.com/aweme/v1/playwm/?video_id=sample_video&ratio=720p&line=0"
                            video = {"play_addr":{"uri":"sample_video","url_list":[url]}}
                            data = ("<script>window._ROUTER_DATA=" + json.dumps({"aweme_id":"123","video":video}) + "</script>").encode()
                        else:
                            assert req.url.startswith("https://aweme.snssdk.com/aweme/v1/play/?")
                            name = "high.mp4" if "ratio=1080p" in req.url else "low.mp4"
                            data = (Path(__file__).parent / name).read_bytes()
                        start_trace(urllib.request.Request(req.url))
                        finish_trace(status=200)
                        response = io.BytesIO(data)
                        response.headers = {"Content-Length":str(len(data))}
                        response.status = 200
                        return response
                    YoutubeDL.urlopen = replay
                """.trimIndent()
                for (file in listOf("high.mp4", "low.mp4"))
                    Files.move(context.filesDir.resolve(file).toPath(), work.resolve(file))
                Files.write(script, (transport + "\n" + tools.bridge.toFile().readText()).toByteArray())
                tools.copy(bridge = script)
            } else tools
            val pipeline = Pipeline(work, engine, AndroidFiles(context.contentResolver))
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
                    if (site == Website.DOUYIN) check(ready.options.webParser)
                    else check(decodePoster(ready.poster, 320) != null) { "missing poster" }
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
                    if (site == Website.DOUYIN) {
                        check(state.requests.any { it.stage == Stage.DOWNLOADING && it.status == 200 })
                        check(state.requests.all { it.address == "-" })
                    } else if (preview) {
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
                    if (site == Website.DOUYIN) {
                        report.appendText("\nstreams=${state.spec.options.streams.size} video=${probe.width}x${probe.height} audio_bps=${probe.audioBps}")
                        if (InstrumentationRegistry.getArguments().getString("expectPair") == "true") {
                            check(state.spec.options.streams.size == 2)
                            check(probe.width == 1080 && probe.height == 1920 && (probe.audioBps ?: 0) > 120000)
                        }
                    }
                    report.appendText("\nverified frames=${probe.frames} duration=${probe.duration} bytes=${output.bytes}")
                    android.util.Log.i("LeviaSmoke", "frames=${probe.frames} duration=${probe.duration} bytes=${output.bytes}")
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
