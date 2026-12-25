// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlin.test.*

class DiagnosticsTest {
    @Test fun lookupOnlyReportKeepsBoundedRequestContext() {
        val request = RequestTrace(1, 0, 1000, 32, "GET", "https://www.douyin.com:443/video/_",
            "direct", "no", true, 200, "OK", "2026.12.12")
        val events = (1..70).map {
            LookupFailure(1000L + it, Website.DOUYIN, FailureCode.TLS, NetworkDetail.TLS_EOF,
                false, null, listOf(request, request.copy(number = 2)))
        }
        val kept = Diagnostics.recentLookups(events, 2000)
        assertEquals(64, kept.size)
        assertEquals(64, kept.sumOf { it.requests.size })
        val plain = Diagnostics.preview(emptyList(), Client.ANDROID, true, 2000, lookups = events)
        assertContains(plain, "detail=TLS_EOF")
        assertContains(plain, "http=200")
        assertFalse("douyin.com" in plain)
        assertContains(Diagnostics.preview(emptyList(), Client.ANDROID, false, 2000, addresses = true,
            lookups = events), request.address)
        assertTrue(Diagnostics.preview(emptyList(), Client.ANDROID, true, 1500000000L, lookups = events).isEmpty())
    }

    @Test fun updatedEvidenceKeepsOneRequestAndTheAttemptBuild() {
        val request = RequestTrace(1, 0, 1000, 300, "GET", "https://api.bilibili.com:443/x/web-interface/nav",
            "proxy", "yes", false, null, "TLS_EOF", "2025.11.12", metrics = mapOf("connect_http" to 200L),
            facts = listOf("tunnel_ok", "tls_started"))
        val updated = request.copy(facts = request.facts + "html_no_playinfo")
        val older = request.copy(attempt = 0, run = 2)
        val rows = Diagnostics.record(listOf(request, older), updated)
        assertEquals(listOf(updated, older), rows)
        val text = Diagnostics.requestReport(rows, false)
        assertTrue("connect_http=200" in text && "html_no_playinfo" in text && "tls=failed" in text)
        assertFalse("api.bilibili.com" in text)
        assertFailsWith<IllegalArgumentException> { request.copy(metrics = mapOf("secret" to 1L)) }
        assertFailsWith<IllegalArgumentException> { request.copy(facts = listOf("cookie=secret")) }
        val task = TaskState(TaskSpec("12345678-aaaa-bbbb-cccc-123456789abc", SourceLink("https://example.org/", Website.OTHER),
            TaskCreation(0, "UTC", "197001010000"), DownloadOptions()))
        val state = Diagnostics.append(task, 1000, appBuild = "0.1.0-old+1")
        val report = Diagnostics.preview(listOf(state), Client.ANDROID, false, 2000, 37, version = "0.1.0-new")
        assertTrue("Levia 0.1.0-new" in report && "0.1.0-old+1" in report && "report v4" in report)
    }
    @Test fun tlsFailuresBeforeSendKeepTheirReason() {
        for (reason in NetworkDetail.entries.filter { it.name.startsWith("TLS_") || it == NetworkDetail.CERTIFICATE_INVALID }) {
            val request = RequestTrace(1, 0, 1000, 337, "GET", "https://api.bilibili.com:443/x/web-interface/nav",
                "proxy", "yes", false, null, reason.name, "2025.11.12")
            val report = Diagnostics.requestReport(listOf(request), false)
            assertTrue("before_send http=-" in report && "tls=failed ${reason.name}" in report)
            assertFalse("api.bilibili.com" in report)
        }
    }

    @Test fun failureIncludesTheRejectedStepAndReadsExistingEvents() {
        val old = kotlinx.serialization.json.Json.decodeFromString<TaskEvent>(
            """{"timestamp":1000,"stage":"FAILED","failure":"SYSTEM_PROXY","attempt":0}""")
        assertNull(old.detail)
        val task = TaskState(TaskSpec("12345678-aaaa-bbbb-cccc-123456789abc",
            SourceLink("https://x.com/sample/status/999999?token=secret", Website.X),
            TaskCreation(0, "UTC", "197001010000"), DownloadOptions()),
            stage = Stage.FAILED, failure = FailureCode.SYSTEM_PROXY, events = listOf(old), attempt = 1)
        val updated = Diagnostics.append(task, 2000, Stage.RESOLVING, NetworkDetail.PROXY_PORT_MISMATCH)
        val text = Diagnostics.preview(listOf(updated), Client.ANDROID, true, 3000, 31)
        assertTrue("ANDROID API 31" in text)
        assertTrue("X  1  FAILED  SYSTEM_PROXY  RESOLVING  PROXY_PORT_MISMATCH" in text)
        assertTrue("X  0  FAILED  SYSTEM_PROXY  -  -" in text)
        assertFalse("999999" in text || "secret" in text || "https" in text)
    }

    @Test fun traceReportsHideAddressesAndDistinguishRemoteAndLocalErrors() {
        val request = RequestTrace(1, 0, 1000, 32, "GET", "https://bili2233.cn:443/_",
            "proxy", "yes", true, 302, "OK", "2026.12.12")
        val next = request.copy(number = 2, parent = 1, started = 1120, status = null, sent = false,
            address = "https://www.bilibili.com:443/video/_", reason = "PROXY_TARGET_NOT_ALLOWED")
        val requestList = listOf(next, request)
        val task = TaskState(TaskSpec("12345678-aaaa-bbbb-cccc-123456789abc",
            SourceLink("https://bili2233.cn/secret?sign=secret", Website.BILIBILI),
            TaskCreation(0, "UTC", "197001010000"), DownloadOptions()), requests = requestList)
        val plain = Diagnostics.preview(listOf(task), Client.ANDROID, false, 2000, 37)
        assertTrue("http=302" in plain && "blocked http=-" in plain && "req=2 from=1" in plain)
        assertFalse("https" in plain || "bili2233" in plain)
        val masked = Diagnostics.preview(listOf(task), Client.ANDROID, false, 2000, 37, true)
        assertTrue(masked.indexOf("bili2233.cn") in 0 until masked.indexOf("www.bilibili.com"))
        assertFalse("secret" in masked)
        val errors = Diagnostics.preview(listOf(task), Client.ANDROID, true, 2000, 37, true)
        assertFalse("http=302" in errors)
        assertTrue("PROXY_TARGET_NOT_ALLOWED" in errors)
        assertTrue(Diagnostics.recentRequests(requestList, 15 * 86400000L).isEmpty())
        for (unsafe in listOf("https://u:p@example.org/", "https://example.org:443/secret",
                "https://example.org:443/_?token=secret", "https://example.org:443/_\nforged")) {
            assertFailsWith<IllegalArgumentException> { request.copy(address = unsafe) }
        }
    }

    @Test fun previewContainsOnlyStructuredEvents() {
        val spec = TaskSpec("12345678-aaaa-bbbb-cccc-123456789abc",
            SourceLink("https://example.org/clip?token=secret", Website.OTHER),
            TaskCreation(0, "UTC", "197001010000"), DownloadOptions(nameTemplate = "secret"))
        val start = TaskState(spec, artifacts = listOf(Artifact("cookie=secret", "/private/path\nlog", 4)))
        val first = Diagnostics.append(start, 1000)
        val failed = Diagnostics.append(first.copy(stage = Stage.FAILED, failure = FailureCode.NETWORK), 2000)
        val preview = Diagnostics.preview(listOf(failed), Client.WINDOWS, true, 3000)
        assertTrue("FAILED  NETWORK" in preview)
        for (text in listOf("QUEUED", "secret", "12345678", "example", "private", "cookie", "token")) {
            assertFalse(text in preview)
        }
        assertTrue("QUEUED" in Diagnostics.preview(listOf(failed), Client.ANDROID, false, 3000))
        assertTrue(Diagnostics.recent(failed.events, 15 * 86400000L).isEmpty())
        val many = List(100) { TaskEvent(it.toLong(), Stage.DOWNLOADING, null, it) }
        assertEquals(64, Diagnostics.recent(many, 100).size)
        val limited = Diagnostics.preview(listOf(start.copy(events = many)), Client.ANDROID, false, 100)
        assertEquals(30, limited.lines().count { "#1  OTHER" in it })
        assertEquals(33, limited.lines().size)
    }
}
