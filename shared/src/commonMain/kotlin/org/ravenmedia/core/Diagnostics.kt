// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.core

import kotlinx.serialization.Serializable

@Serializable
enum class NetworkDetail {
    PROXY_PAC, PROXY_SELECTION_MISSING, PROXY_TYPE, PROXY_NOT_LOCAL, PROXY_PORT_MISMATCH,
    NO_ACTIVE_NETWORK, VPN_NOT_ACTIVE, NETWORK_ACCESS_DENIED, NETWORK_QUERY_FAILED,
    PROXY_TARGET_NOT_ALLOWED, PROXY_REQUIRES_HTTPS, PROXY_ROUTE_CHANGED, PROXY_INVALID_REPLY,
    DY_NON_PUBLIC_ADDRESS, DY_CDN_HOST_BLOCKED, DY_PAGE_HOST_BLOCKED, DY_HTTPS_REQUIRED, DY_PORT_BLOCKED, DY_URL_INVALID,
    DY_EDGE_MISMATCH, DY_EDGE_REDIRECT,
    DY_DATA_MISSING, DY_WORK_MISSING, DY_NO_HTTPS_MEDIA,
    DNS_FAILURE, CONNECT_TIMEOUT, CONNECTION_REFUSED, CERTIFICATE_INVALID, BILI_REDIRECT_BLOCKED,
    TLS_ERROR, TLS_EOF, TLS_HANDSHAKE_FAILED, TLS_PROTOCOL_VERSION, TLS_PEER_ALERT
}

@Serializable
data class TaskEvent(
    val timestamp: Long, val stage: Stage, val failure: FailureCode?, val attempt: Int,
    val atStage: Stage? = null, val detail: NetworkDetail? = null, val site: Website? = null,
    val appBuild: String? = null,
) {
    init { require(appBuild == null || appBuild.matches(Regex("[a-zA-Z0-9.+_-]{1,64}"))) }
}

// A process starts a new sequence for each resolve or stream. No raw URL or exception text.
@Serializable
data class RequestTrace(
    val number: Int, val parent: Int, val started: Long, val elapsed: Long,
    val method: String, val address: String, val route: String, val vpn: String,
    val sent: Boolean, val status: Int?, val reason: String, val version: String,
    val attempt: Int = 0, val stage: Stage = Stage.RESOLVING, val run: Int = 0,
    val transport: String = "-", val workers: Int = 1,
    val metrics: Map<String, Long> = emptyMap(),
    val facts: List<String> = emptyList(),
) {
    init {
        require(transport in setOf("-", "extract", "range-probe", "aria2c", "fragments", "http") && workers in 1..8)
        require(number > 0 && parent in 0 until number && started >= 0 && elapsed >= 0)
        require(method in methods && route in routes && vpn in setOf("yes", "no", "unknown"))
        require(status == null || status in 100..599)
        require(versionPattern.matches(version) && reason in reasons)
        require(address == "-" || addressPattern.matches(address))
        require(metrics.all { (key, value) -> key in metricNames && value >= 0 })
        require(facts.size <= 32 && facts.all { it in allowedFacts })
    }

    companion object {
        private val metricNames = setOf("route_ms", "lookup_ms", "tcp_ms", "connect_ms", "connect_http",
            "tls_ms", "response_ms", "content_length", "errno", "cert_code", "proxy_port", "http_version",
            "openssl", "python", "socket_timeout_s", "redirect_count", "backup_count", "range_start", "range_end",
            "video_count", "audio_count", "page_count", "bili_code_abs", "rate_limit", "mtu")
        private val allowedFacts = setOf("tcp_ok", "ipv4", "ipv6", "tunnel_ok", "tunnel_failed",
            "tls_started", "tls_ok", "tls12", "tls13", "sni_match", "sni_mismatch", "alpn_http11", "resumed",
            "cert_verified", "range", "has_referer", "has_user_agent", "has_cookie", "has_auth",
            "content_html", "content_json", "content_video", "content_audio", "content_binary",
            "pages_api", "pages_html", "pages_missing", "play_api", "play_html", "html_missing",
            "html_no_playinfo", "html_wrong_part", "html_no_dash", "html_restricted", "html_invalid_stream",
            "api_retry_eof", "api_retry_failed", "api_retry_ok", "cdn_next", "cdn_exhausted",
            "media_port_blocked", "non_public_address", "url_blocked",
            "wifi", "cellular", "ethernet", "validated", "metered", "private_dns", "bili_code_negative", "bili_referer")
        private val methods = setOf("GET", "HEAD", "POST", "PUT", "PATCH", "OPTIONS", "DELETE", "OTHER")
        private val routes = setOf("system", "pending", "direct", "proxy")
        private val reasons = NetworkDetail.entries.map { it.name }.toSet() +
            FailureCode.entries.map { it.name } + setOf(
            "OK", "HTTP_ERROR", "TIMEOUT", "CONNECTION_RESET", "TRANSPORT_ERROR",
            "PRIVATE_NETWORK", "VPN_ROUTE", "SYSTEM_PROXY", "UNSUPPORTED")
        private val versionPattern = Regex("""[0-9.]{1,32}""")
        private val addressPattern = Regex("""https?://[a-z0-9.-]{1,250}[.][a-z]{2,63}:[0-9]{1,5}/(?:(?:_|video|play|bangumi|medialist|x|web-interface|view|player|wbi|playurl|nav|api|v1|v2|v3|graphql|status|watch|lists|index|pagelist|p|i|youtubei|shorts|media|redirect)/?){0,6}""")
    }
}

@Serializable
data class LookupFailure(
    val timestamp: Long, val site: Website, val error: FailureCode, val detail: NetworkDetail?,
    val webParser: Boolean, val appBuild: String?, val requests: List<RequestTrace> = emptyList(),
) {
    init { require(appBuild == null || appBuild.matches(Regex("[a-zA-Z0-9.+_-]{1,64}"))) }
}

enum class Client { WINDOWS, ANDROID }

object Diagnostics {
    private const val retentionMillis = 14 * 24 * 60 * 60 * 1000L
    private const val limit = 64

    fun recentLookups(events: List<LookupFailure>, now: Long): List<LookupFailure> {
        var remaining = limit
        return events.filter { it.timestamp in (now - retentionMillis)..now }.takeLast(limit)
            .asReversed().map { event ->
                val requests = recentRequests(event.requests, now).takeLast(remaining)
                remaining -= requests.size
                event.copy(requests = requests)
            }.asReversed()
    }

    fun recent(events: List<TaskEvent>, now: Long) =
        events.filter { it.timestamp in (now - retentionMillis)..now }.takeLast(limit)

    fun append(task: TaskState, now: Long, previous: Stage? = null, detail: NetworkDetail? = null,
               appBuild: String? = null): TaskState {
        val entry = TaskEvent(now, task.stage, task.failure, task.attempt, previous?.takeIf { task.failure != null },
            detail, task.spec.source.website, appBuild)
        return task.copy(events = recent(task.events + entry, now))
    }

    fun recentRequests(requests: List<RequestTrace>, now: Long) =
        requests.filter { it.started in (now - retentionMillis)..now }.takeLast(limit)

    // Extractor decisions can arrive after the HTTP response, including after an intervening parallel request.
    fun record(requests: List<RequestTrace>, row: RequestTrace): List<RequestTrace> {
        val index = requests.indexOfLast { it.attempt == row.attempt && it.run == row.run &&
            it.number == row.number && it.started == row.started }
        return if (index < 0) (requests + row).takeLast(limit) else requests.toMutableList().also { it[index] = row }
    }

    fun requestReport(requests: List<RequestTrace>, addresses: Boolean): String = buildString {
        for (r in requests.sortedWith(compareBy({ it.attempt }, { it.run }, { it.number }))) {
            val parent = if (r.parent > 0) " from=${r.parent}" else ""
            val sent = when {
                r.status != null -> "response"
                r.sent -> "sent"
                r.reason.startsWith("PROXY_") || r.reason in setOf("PRIVATE_NETWORK", "VPN_ROUTE", "BILI_REDIRECT_BLOCKED") -> "blocked"
                else -> "before_send"
            }
            val tls = when {
                r.reason == "CERTIFICATE_INVALID" || r.reason.startsWith("TLS_") -> "failed"
                "cert_verified" in r.facts -> "verified"
                "tls_ok" in r.facts -> "connected"
                else -> "-"
            }
            appendLine("attempt=${r.attempt} ${r.stage} yt-dlp/${r.version} run=${r.run} req=${r.number}$parent start_ms=${r.started}")
            appendLine("${r.method} $sent http=${r.status ?: "-"} ${r.elapsed}ms route=${r.route} vpn=${r.vpn} tls=$tls ${r.reason}")
            if (r.transport != "-") appendLine("transport=${r.transport} max_connections=${r.workers}")
            if (r.metrics.isNotEmpty()) appendLine(r.metrics.entries.joinToString(" ") { "${it.key}=${it.value}" })
            if (r.facts.isNotEmpty()) appendLine("observed=" + r.facts.joinToString(","))
            if (addresses) appendLine(r.address)
        }
    }.trimEnd()

    fun preview(states: List<TaskState>, client: Client, errorsOnly: Boolean, now: Long, androidApi: Int? = null,
                addresses: Boolean = false, version: String = "0.1.0",
                lookups: List<LookupFailure> = emptyList()): String {
        val failures = recentLookups(lookups, now).asReversed()
        val rows = states.asSequence().flatMapIndexed { index, task ->
            recent(task.events, now).asReversed().asSequence().filter { !errorsOnly || it.failure != null }
                .map { Triple(index, it.site ?: task.spec.source.website, it) }
        }.sortedByDescending { it.third.timestamp }.take(30).toList()
        val requests = states.flatMapIndexed { i, state ->
            recentRequests(state.requests, now).filter { !errorsOnly || it.reason != "OK" }.map { i to it }
        }.sortedBy { it.second.started }.takeLast(64)
        if (rows.isEmpty() && requests.isEmpty() && failures.isEmpty()) return ""
        return buildString {
            val api = if (client == Client.ANDROID && androidApi != null) " API $androidApi" else ""
            appendLine("Levia $version · $client$api · report v4")
            appendLine("preview_ms=$now scope=${if (errorsOnly) "errors" else "all"} addresses=$addresses requests=${requests.size} limit=$limit")
            if (failures.isNotEmpty()) {
                appendLine("lookup_failures=${failures.size} lookup_requests=${failures.sumOf { it.requests.size }}")
                for (failure in failures) {
                    val parser = if (failure.webParser) "web" else "default"
                    appendLine("lookup ${failure.site} FAILED RESOLVING error=${failure.error} detail=${failure.detail ?: "-"} " +
                        "parser=$parser event_ms=${failure.timestamp} app_build=${failure.appBuild ?: "-"}")
                    // An HTTP 200 can still be a failed parse. Keep the opted-in request context together.
                    if (failure.requests.isNotEmpty()) appendLine(requestReport(failure.requests, addresses))
                }
                appendLine()
            }
            appendLine("age_s  task  site  attempt  stage  error  at_stage  detail  event_ms  app_build")
            rows.forEach { (index, site, entry) ->
                appendLine("${(now - entry.timestamp) / 1000}  #${index + 1}  $site  ${entry.attempt}  ${entry.stage}  ${entry.failure ?: "-"}  ${entry.atStage ?: "-"}  ${entry.detail ?: "-"}  ${entry.timestamp}  ${entry.appBuild ?: "-"}")
            }
            requests.groupBy({ it.first }, { it.second }).forEach { (index, list) ->
                appendLine()
                appendLine("requests #${index + 1} ${states[index].spec.source.website}")
                appendLine(requestReport(list, addresses))
            }
        }.trimEnd()
    }
}
