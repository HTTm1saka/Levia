# SPDX-License-Identifier: GPL-3.0-only

"""Launch the bundled engine with Levia's connection and output rules."""

import argparse
import functools
import http.client
import itertools
import re
import time
import importlib
import ipaddress
import json
import os
import ssl
import socket
import threading
import sys
import urllib.request
from pathlib import Path
from urllib.parse import urlsplit

PREFIX = "LEVIA:"
ALLOWED_PROTOCOLS = {"http", "https", "http_dash_segments", "m3u8_native"}
ALLOWED_DOWNLOADERS = {"HttpFD", "DashSegmentsFD", "HlsFD"}


class BlockedConnection(OSError):
    def __init__(self, code="PRIVATE_NETWORK", detail=None):
        self.code = code
        self.detail = detail
        super().__init__(code)


class NonPublicAddress(BlockedConnection):
    """A resolved address rejected locally, before opening a socket."""


ROUTE_PIPE = os.environ.get("LEVIA_ROUTE_PIPE") == "1"
route_lock = threading.Lock()
synthetic_net = ipaddress.ip_network("198.18.0.0/15")


def system_route(query):
    # Serialized across concurrent fragment workers. The parent answers from Android system APIs.
    with route_lock:
        print("LEVIA_ROUTE:" + query, flush=True)
        answer = sys.stdin.readline(64).strip()
    return answer


def proxy_endpoint(host):
    if not ROUTE_PIPE:
        return None
    if not host or not host.isascii() or not all(c.isalnum() or c in ".-" for c in host):
        raise BlockedConnection()
    reply = system_route("proxy " + host)
    if reply == "direct":
        return None
    if reply.startswith("deny "):
        reason = reply[5:]
        allowed = {"PROXY_PAC", "PROXY_SELECTION_MISSING", "PROXY_TYPE", "PROXY_NOT_LOCAL",
                   "PROXY_PORT_MISMATCH", "NO_ACTIVE_NETWORK", "VPN_NOT_ACTIVE",
                   "NETWORK_ACCESS_DENIED", "NETWORK_QUERY_FAILED", "PROXY_ROUTE_CHANGED"}
        raise BlockedConnection("SYSTEM_PROXY", reason if reason in allowed else "PROXY_INVALID_REPLY")
    row = getattr(request_context, "trace", None)
    if row is not None:
        row["route"] = "proxy"
    if not site_host(host):
        raise BlockedConnection("SYSTEM_PROXY", "PROXY_TARGET_NOT_ALLOWED")
    try:
        kind, literal, port = reply.split(" ")
        address = ipaddress.IPv4Address(literal)
        if (kind != "loopback" or not address.is_loopback or str(address) != literal
                or not port.isascii() or not port.isdecimal() or not 1 <= int(port) <= 65535):
            raise ValueError
    except ValueError:
        raise BlockedConnection("SYSTEM_PROXY", "PROXY_INVALID_REPLY") from None
    return literal, int(port)


def emit(kind, value):
    with route_lock:
        print(PREFIX + json.dumps([kind, value], ensure_ascii=True, separators=(",", ":")), flush=True)


def public_ip(value):
    address = ipaddress.ip_address(value.split("%", 1)[0])
    address = getattr(address, "ipv4_mapped", None) or address
    return address.is_global and not address.is_multicast and not address.is_reserved


def tunnel_route(address):
    """Recognize Windows IP Helper's route to a synthetic IPv4 address."""
    if ipaddress.ip_address(address) not in synthetic_net:
        return False
    if ROUTE_PIPE:
        return system_route("address " + address) == "vpn"
    if sys.platform != "win32":
        return False
    import ctypes
    from ctypes import wintypes

    class InterfaceRow(ctypes.Structure):
        # MIB_IFROW starts with the interface name, index and type.
        _fields_ = [("name", wintypes.WCHAR * 256), ("index", wintypes.DWORD),
                    ("type", wintypes.DWORD), ("remainder", ctypes.c_byte * 2048)]

    row = InterfaceRow()
    index = wintypes.DWORD()
    helper = ctypes.WinDLL("iphlpapi.dll")
    destination = wintypes.DWORD.from_buffer_copy(socket.inet_aton(address))
    if helper.GetBestInterface(destination, ctypes.byref(index)) != 0:
        return False
    row.index = index.value
    return helper.GetIfEntry(ctypes.byref(row)) == 0 and row.type in {53, 131}


BILI_SHORT = {"b23.tv", "bili2233.cn"}
BILI_NAV = "https://api.bilibili.com/x/web-interface/nav"
BILI_PLAY = "https://api.bilibili.com/x/player/wbi/playurl"
BILI_EPISODE = "https://api.bilibili.com/pgc/player/web/v2/playurl"
BILI_AUTH_ENDPOINTS = {BILI_NAV, BILI_PLAY, BILI_EPISODE}
BILI_AKAMAI = "upos-hz-mirrorakam.akamaized.net"
TRACE_VERSION = None
DY_TRACE = False
TRACE_SETTINGS = {}
TRANSFER_MODE = "extract"
TRANSFER_WORKERS = 1
trace_ids = itertools.count(1)
safe_segments = {"video", "play", "bangumi", "medialist", "x", "web-interface", "view", "player",
                 "wbi", "playurl", "nav", "api", "v1", "v2", "v3", "graphql", "status", "watch",
                 "lists", "index", "pagelist", "p", "i", "youtubei", "shorts", "media", "redirect"}


def safe_address(url):
    """No usernames, IP literals, IDs, query values, fragments, or arbitrary path text."""
    try:
        parsed = urlsplit(url)
        host = parsed.hostname or ""
        if (parsed.scheme not in ("http", "https") or len(host) > 253
                or not re.fullmatch(r"[a-z0-9.-]+[.][a-z]{2,63}", host)
                or any(not label or len(label) > 63 for label in host.split("."))):
            return "-"
        pieces = [p if p in safe_segments else "_" for p in parsed.path.split("/") if p][:6]
        port = parsed.port or (443 if parsed.scheme == "https" else 80)
        return f"{parsed.scheme}://{host}:{port}/" + "/".join(pieces)
    except ValueError:
        return "-"


def error_chain(error):
    seen = set()
    while isinstance(error, BaseException) and id(error) not in seen:
        seen.add(id(error))
        yield error
        info = getattr(error, "exc_info", None)
        error = (error.__cause__ or getattr(error, "cause", None)
                 or (info[1] if isinstance(info, tuple) and len(info) == 3 else None)
                 or getattr(error, "reason", None) or error.__context__)


def tls_reason(error):
    reason = getattr(error, "reason", None)
    if isinstance(error, ssl.SSLCertVerificationError) or reason == "CERTIFICATE_VERIFY_FAILED":
        return "CERTIFICATE_INVALID"
    if isinstance(error, ssl.SSLEOFError):
        return "TLS_EOF"
    return {
        "UNEXPECTED_EOF_WHILE_READING": "TLS_EOF",
        "SSLV3_ALERT_HANDSHAKE_FAILURE": "TLS_HANDSHAKE_FAILED",
        "TLSV1_ALERT_PROTOCOL_VERSION": "TLS_PROTOCOL_VERSION",
        "WRONG_VERSION_NUMBER": "TLS_PROTOCOL_VERSION",
        "TLSV1_ALERT_INTERNAL_ERROR": "TLS_PEER_ALERT",
        "TLSV1_UNRECOGNIZED_NAME": "TLS_PEER_ALERT",
    }.get(reason, "TLS_ERROR")


def trace_reason(error):
    for error in error_chain(error):
        if isinstance(error, BlockedConnection):
            return error.detail or error.code
        if isinstance(error, ssl.SSLError):
            return tls_reason(error)
        for kind, tag in ((socket.gaierror, "DNS_FAILURE"),
                          (TimeoutError, "TIMEOUT"), (ConnectionRefusedError, "CONNECTION_REFUSED"),
                          (ConnectionResetError, "CONNECTION_RESET")):
            if isinstance(error, kind):
                return tag
    return "TRANSPORT_ERROR"


def observe(row, *facts, **metrics):
    if row is None:
        return
    for fact in facts:
        if fact and fact not in row["facts"] and len(row["facts"]) < 32:
            row["facts"].append(fact)
    for key, value in metrics.items():
        if type(value) is int and 0 <= value < 2**63:
            row["metrics"][key] = value


def annotate(*facts, **metrics):
    # The extractor knows the result only after reading the response. Update the same
    # request number without delaying the initial failure event or inventing a request.
    row = getattr(request_context, "last", None)
    if TRACE_VERSION and row:
        observe(row, *facts, **metrics)
        emit("request", row)


def elapsed_ms(start):
    return max(0, int((time.monotonic() - start) * 1000))


def start_trace(request, rejected_url=None):
    if not TRACE_VERSION:
        return
    vpn = system_route("vpn") if ROUTE_PIPE else "unknown"
    method = request.get_method() if request is not None else "GET"
    request_context.trace = {
        "metrics": dict(TRACE_SETTINGS), "facts": [],
        "transport": TRANSFER_MODE, "workers": TRANSFER_WORKERS,
        "number": next(trace_ids), "version": TRACE_VERSION, "started": int(time.time() * 1000),
        "method": method if method in {"GET", "HEAD", "POST", "PUT", "OPTIONS", "PATCH", "DELETE"} else "OTHER",
        "address": safe_address(request.full_url if rejected_url is None else rejected_url),
        "parent": getattr(request, "_levia_parent" if rejected_url is None else "_levia_number", 0),
        "vpn": vpn if vpn in {"yes", "no"} else "unknown", "route": "pending", "sent": False,
    }
    request_context.start_time = time.monotonic()
    row = request_context.trace
    if ROUTE_PIPE:
        network = system_route("network").split()
        if network and network[0].isdecimal() and len(network[0]) <= 6:
            observe(row, *(s for s in network[1:] if s in {"wifi", "cellular", "ethernet", "metered",
                                                           "validated", "private_dns"}), mtu=int(network[0]))
    if hasattr(request, "header_items"):
        for key, value in request.header_items():
            key = key.lower()
            if key == "referer" and str(value).startswith("https://www.bilibili.com/"):
                observe(row, "bili_referer")
            observe(row, {"referer": "has_referer", "user-agent": "has_user_agent",
                          "cookie": "has_cookie", "authorization": "has_auth"}.get(key))
            if key == "range":
                m = re.fullmatch(r"bytes=(\d{1,18})-(\d{0,18})", str(value))
                if m:
                    observe(row, "range", range_start=int(m[1]), range_end=int(m[2]) if m[2] else None)


def finish_trace(error=None, status=None, response=None):
    row = getattr(request_context, "trace", None)
    if row is None:
        return
    request_context.trace = None
    row["elapsed"] = max(0, int((time.monotonic() - request_context.start_time) * 1000))
    row["status"] = status
    row["reason"] = trace_reason(error) if error else ("HTTP_ERROR" if status and status >= 400 else "OK")
    for cause in error_chain(error):
        observe(row, errno=getattr(cause, "errno", None), cert_code=getattr(cause, "verify_code", None))
    if response is not None:
        headers = getattr(response, "headers", None) or {}
        size = str(headers.get("Content-Length", ""))
        mime = str(headers.get("Content-Type", "")).partition(";")[0].lower()
        kind = {"text/html": "content_html", "application/json": "content_json",
                "application/octet-stream": "content_binary"}.get(mime)
        if mime.startswith(("video/", "audio/")):
            kind = "content_" + mime.partition("/")[0]
        observe(row, kind, http_version=getattr(response, "version", None),
                content_length=int(size) if re.fullmatch(r"[0-9]{1,18}", size) else None)
        if hasattr(request_context, "sent_at") and row["sent"]:
            observe(row, response_ms=elapsed_ms(request_context.sent_at))
    if DY_TRACE:
        # Only a rejected CDN's domain suffix can appear in the opt-in address report.
        host = urlsplit(row["address"]).hostname or ""
        row["address"] = "-"
        if row["reason"] in {"DY_EDGE_MISMATCH", "DY_CDN_HOST_BLOCKED", "DY_EDGE_REDIRECT"}:
            suffix = re.search(r"(?:^|[.])([a-z][a-z0-9-]{0,30}[.](?:(?:com|net)[.]cn|com|cn|net|org))$", host)
            if suffix:
                row["address"] = "https://" + suffix[1] + ":443/_"
        row["facts"] = [fact for fact in row["facts"] if fact not in ("has_auth", "has_cookie")]
    request_context.last = row
    emit("request", row)


def install_trace(http_handler):
    # Called once in the isolated extractor. A response is recorded before urllib follows Location.
    original_request = http.client.HTTPConnection.request
    original_open = http_handler.do_open
    original_tunnel = http.client.HTTPConnection._tunnel
    original_wrap = ssl.SSLContext.wrap_socket

    def tunnel(conn, *args, **kwargs):
        row = getattr(request_context, "trace", None)
        start = time.monotonic()
        try:
            result = original_tunnel(conn, *args, **kwargs)
        except OSError as exc:
            match = re.match(r"Tunnel connection failed: (\d{3})\b", str(exc))
            observe(row, "tunnel_failed", connect_http=int(match[1]) if match else None)
            raise
        finally:
            observe(row, connect_ms=elapsed_ms(start))
        observe(row, "tunnel_ok", connect_http=200)
        return result

    def wrap(context, sock, *args, **kwargs):
        row = getattr(request_context, "trace", None)
        if row is None:
            return original_wrap(context, sock, *args, **kwargs)
        host = kwargs.get("server_hostname")
        observe(row, "tls_started", "sni_match" if host and host == getattr(request_context, "https_host", None)
                else "sni_mismatch")
        start = time.monotonic()
        try:
            secured = original_wrap(context, sock, *args, **kwargs)
        finally:
            observe(row, tls_ms=elapsed_ms(start))
        if secured.version():
            observe(row, "tls_ok", {"TLSv1.3": "tls13", "TLSv1.2": "tls12"}.get(secured.version()),
                    "cert_verified" if context.verify_mode == ssl.CERT_REQUIRED and context.check_hostname else None,
                    "resumed" if secured.session_reused else None,
                    "alpn_http11" if secured.selected_alpn_protocol() == "http/1.1" else None)
        return secured

    def send(conn, *args, **kwargs):
        result = original_request(conn, *args, **kwargs)
        row = getattr(request_context, "trace", None)
        if row is not None:
            row["sent"] = True
            request_context.sent_at = time.monotonic()
        return result

    def do_open(handler, factory, request, **kwargs):
        try:
            response = original_open(handler, factory, request, **kwargs)
        except Exception as error:
            finish_trace(error)
            raise
        finish_trace(status=response.status, response=response)
        return response

    http.client.HTTPConnection.request = send
    http.client.HTTPConnection._tunnel = tunnel
    ssl.SSLContext.wrap_socket = wrap
    http_handler.do_open = do_open


def bili_redirect(source, destination):
    # Keep short links within Bilibili's supported content. Never hand a space homepage
    # or an arbitrary third-party redirect to the generic extractor.
    if urlsplit(source).hostname not in BILI_SHORT:
        return destination
    target = urlsplit(destination)
    host = target.hostname
    if target.username is None and target.password is None and target.scheme in {"https", "http"} and target.port in {None, 443}:
        if host in BILI_SHORT and re.fullmatch(r"/[a-zA-Z0-9_-]+/?", target.path):
            return target._replace(scheme="https", fragment="").geturl()
        path = re.sub(r"^/zh-Han[st](?=/video/)", "", target.path)
        if host in {"www.bilibili.com", "bilibili.com", "m.bilibili.com"} and re.fullmatch(
                r"/(?:video/(?:BV[0-9A-Za-z]+|av[0-9]+)|bangumi/play/(?:ss|ep)[0-9]+|medialist/play/[0-9]+)/?", path):
            return target._replace(scheme="https", netloc="www.bilibili.com", path=path, fragment="").geturl()
        if host == "space.bilibili.com" and re.fullmatch(r"/[0-9]+/lists/[0-9]+/?", target.path):
            return target._replace(scheme="https", fragment="").geturl()
    raise BlockedConnection("UNSUPPORTED", "BILI_REDIRECT_BLOCKED")


def site_host(host):
    if host and host == getattr(request_context, "dy_host", None):
        return True
    if host == BILI_AKAMAI:
        return getattr(request_context, "bili_akamai", False)
    if host in BILI_SHORT:
        return True
    domains = ("x.com", "twitter.com", "twimg.com", "youtube.com", "youtu.be",
               "googlevideo.com", "ytimg.com", "bilibili.com", "bilivideo.com", "hdslb.com")
    return any(host == domain or host.endswith("." + domain) for domain in domains)


request_context = threading.local()


def protect_network():
    # Keep system proxy behavior explicit. Remote DNS and private proxy routes
    # require an adapter that can enforce the same origin policy.
    if urllib.request.getproxies().keys() - {"no"}:
        raise BlockedConnection

    lookup = socket.getaddrinfo
    connect = socket.socket.connect
    connect_ex = socket.socket.connect_ex

    def check_address(address):
        endpoint = getattr(request_context, "proxy", None)
        if endpoint is not None:
            if address[:2] == endpoint and proxy_endpoint(request_context.https_host) == endpoint:
                return
            raise BlockedConnection("SYSTEM_PROXY", "PROXY_ROUTE_CHANGED")
        if public_ip(address[0]):
            return
        if (address[1] == 443 and address[0] in getattr(request_context, "tunnel", ())
                and tunnel_route(address[0])):
            return
        if ipaddress.ip_address(address[0]) in synthetic_net:
            raise BlockedConnection("VPN_ROUTE")
        observe(getattr(request_context, "trace", None), "non_public_address")
        raise NonPublicAddress(detail="DY_NON_PUBLIC_ADDRESS" if getattr(request_context, "dy_host", None)
                               or getattr(request_context, "dy_edge", False) else None)

    def guarded_lookup(*args, **kwargs):
        start = time.monotonic()
        try:
            results = lookup(*args, **kwargs)
        finally:
            observe(getattr(request_context, "trace", None), lookup_ms=elapsed_ms(start))
        host = args[0] if args else kwargs.get("host")
        trusted = getattr(request_context, "https_host", None)
        if trusted and host == trusted and site_host(host) and not getattr(request_context, "proxy", None):
            virtual = [item for item in results if item[0] == socket.AF_INET and
                       item[4][1] == 443 and tunnel_route(item[4][0])]
            if virtual:
                request_context.tunnel = {item[4][0] for item in virtual}
                return virtual
        for address in results:
            if address[0] in {socket.AF_INET, socket.AF_INET6}:
                check_address(address[4])
        return results

    def guard_connection(method):
        @functools.wraps(method)
        def guarded(sock, address):
            if sock.family in {socket.AF_INET, socket.AF_INET6}:
                check_address(address)
            row = getattr(request_context, "trace", None)
            start = time.monotonic()
            try:
                result = method(sock, address)
                observe(row, "ipv6" if sock.family == socket.AF_INET6 else "ipv4", "tcp_ok" if not result else None)
                return result
            finally:
                observe(row, tcp_ms=elapsed_ms(start))
        return guarded

    socket.getaddrinfo = guarded_lookup
    socket.socket.connect = guard_connection(connect)
    socket.socket.connect_ex = guard_connection(connect_ex)


def remote_url(url):
    request_context.dy_host = None
    request_context.dy_edge = False
    request_context.bili_akamai = False
    parsed = urlsplit(url)
    if (parsed.scheme not in {"http", "https"} or not parsed.hostname
            or parsed.username is not None or parsed.password is not None
            or parsed.port not in {None, 80, 443}):
        raise BlockedConnection
    request_context.proxy = None
    request_context.bili_akamai = (parsed.hostname == BILI_AKAMAI and bili_cdn(url)
                                   and url == getattr(request_context, "bili_stream", None))
    request_context.https_host = parsed.hostname if parsed.scheme == "https" and parsed.port in {None, 443} else None
    request_context.tunnel = set()
    return url


def bili_cdn(url):
    if not isinstance(url, str) or re.search(r'[\s\\\x00-\x1f\x7f]', url):
        return False
    try:
        target = urlsplit(url)
        return (target.scheme == "https" and target.port in (None, 443)
                and target.username is None and not target.fragment
                and (target.hostname == BILI_AKAMAI
                     or bool(re.fullmatch(r'(?:[a-z0-9-]+\.)+bilivideo\.com', target.hostname or ""))))
    except ValueError:
        return False


def blocked_media_port(url):
    # This URL is only a lookup key, never a permitted connection target.
    try:
        target = urlsplit(url)
        return (target.scheme == "https" and target.hostname and target.username is None
                and target.port not in (None, 443, 80))
    except (ValueError, TypeError, AttributeError):
        return False


def bili_mirrors(play_info):
    from yt_dlp.utils import traverse_obj
    rows = traverse_obj(play_info, ('dash', (None, 'dolby'), ('video', 'audio'), ..., {dict}))
    rows.extend(traverse_obj(play_info, ('durl', ..., {dict})))
    flac = traverse_obj(play_info, ('dash', 'flac', 'audio', {dict}))
    if flac:
        rows.append(flac)
    for row in rows:
        primary = row.get("baseUrl") or row.get("base_url") or row.get("url")
        backups = row.get("backupUrl") or row.get("backup_url")
        if not bili_cdn(primary) and not (isinstance(primary, str) and blocked_media_port(primary)):
            continue
        if not isinstance(backups, list):
            backups = []
        # Preserve the site's signed URLs and stream choice. Never synthesize hosts.
        choices = []
        for url in backups:
            if bili_cdn(url) and url != primary and url not in choices:
                choices.append(url)
                if len(choices) == 2:
                    break
        yield primary, choices


def bili_open(request, mirrors, send):
    from yt_dlp.networking.exceptions import HTTPError
    # Prefer first-party endpoints from this exact representation, preserving order
    # within each group. Never synthesize a URL or retry a permission rejection.
    urls = [url for url in mirrors if bili_cdn(url)]
    if bili_cdn(request.url):
        urls.insert(0, request.url)
    else:
        error = BlockedConnection()
        if TRACE_VERSION:
            start_trace(None, request.url)
            observe(request_context.trace, "media_port_blocked", "cdn_next" if urls else "cdn_exhausted",
                    backup_count=len(urls))
            finish_trace(error)
        if not urls:
            raise error
    urls.sort(key=lambda u: urlsplit(u).hostname == BILI_AKAMAI)
    candidates = iter(urls)
    current = request.copy()
    current.url = next(candidates)
    if current.url != request.url:
        for name in ("Cookie", "Authorization", "Proxy-Authorization", "Host"):
            current.headers.pop(name, None)
    if "Range" not in request.headers and urlsplit(current.url).path.endswith(".m4s"):
        current.headers["Range"] = "bytes=0-"
    while True:
        try:
            # Scope third-party CDN access to this exact GET from the official play response.
            request_context.bili_stream = current.url
            try:
                return send(current)
            finally:
                request_context.bili_stream = None
                request_context.bili_akamai = False
        except Exception as error:
            if isinstance(error, HTTPError):
                if error.status != 567:
                    raise
            elif not any(isinstance(cause, NonPublicAddress) for cause in error_chain(error)):
                raise
            url = next(candidates, None)
            annotate("cdn_next" if url else "cdn_exhausted", backup_count=len(mirrors))
            if not url:
                raise
            if isinstance(error, HTTPError):
                error.response.close()
            current = current.copy()
            current.url = url
            for name in ("Cookie", "Authorization", "Proxy-Authorization", "Host"):
                current.headers.pop(name, None)


def page_playback(state, payload, bvid, cid):
    """Accept only the public DASH presentation of the current page and part."""
    if not payload:
        annotate("html_no_playinfo" if state else "html_missing")
        return None
    video = state.get("videoData") or {}
    if (not isinstance(video, dict) or video.get("bvid") != bvid or not cid
            or (state.get("cid") or video.get("cid")) != cid):
        annotate("html_wrong_part")
        return None
    if (state.get("error") or video.get("is_upower_exclusive")
            or video.get("redirect_url") or payload.get("code") != 0):
        annotate("html_restricted")
        return None
    data = payload.get("data")
    if not isinstance(data, dict) or data.get("cid", cid) != cid or data.get("bvid", bvid) != bvid:
        annotate("html_wrong_part")
        return None
    if any(data.get(k) for k in ("is_preview", "is_drm", "drm", "durl", "need_login", "need_vip")):
        annotate("html_restricted")
        return None
    dash = data.get("dash")
    if not isinstance(dash, dict) or not isinstance(dash.get("video"), list) or not dash["video"]:
        annotate("html_no_dash")
        return None
    from yt_dlp.utils import traverse_obj
    streams = traverse_obj(dash, ((None, 'dolby'), ('video', 'audio'), ..., {dict}))
    flac = traverse_obj(dash, ('flac', 'audio'))
    if flac:
        streams.append(flac)
    if not streams or any(
            not isinstance(row, dict) or row.get("drm") or row.get("is_drm") or row.get("has_drm")
            or row.get("ContentProtection") or row.get("contentProtection")
            or not bili_cdn(row.get("baseUrl") or row.get("base_url") or row.get("url"))
            for row in streams):
        annotate("html_invalid_stream")
        return None
    annotate("play_html")
    return data


def bili_validate_session(client):
    from yt_dlp.networking import Request
    with client.urlopen(Request(BILI_NAV, headers={"Referer": "https://www.bilibili.com/"})) as response:
        payload = json.loads(response.read(262144))
    data = payload.get("data") or {}
    if payload.get("code") == -101 or data.get("isLogin") is False:
        raise BlockedConnection("COOKIE_INVALID")
    if payload.get("code") != 0 or data.get("isLogin") is not True:
        raise BlockedConnection("UNAVAILABLE")
    # Reuse the public part of nav for the bundled extractor's normal API request.
    return {"code": 0, "data": {"wbi_img": data["wbi_img"]}}


def install_bili_page_fallback():
    from yt_dlp.extractor.bilibili import BiliBiliIE
    from yt_dlp.utils import ExtractorError
    webpage = BiliBiliIE._download_webpage_handle
    download_json = BiliBiliIE._download_json
    playinfo = BiliBiliIE._download_playinfo

    def remember(ie, url, video_id, *args, **kwargs):
        if not isinstance(url, str) or not re.match(r'https?://(?:www\.)?bilibili\.com/', url):
            return webpage(ie, url, video_id, *args, **kwargs)
        ie._levia_page = None
        result = webpage(ie, url, video_id, *args, **kwargs)
        if result and re.fullmatch(r'https://(?:www\.)?bilibili\.com/video/(?:BV|av)[a-zA-Z0-9]+/?(?:[?#].*)?', result[1].url):
            ie._levia_page = result[0]
        return result

    def embedded(ie, field, video_id):
        page = getattr(ie, "_levia_page", None)
        if not page:
            return {}
        value = ie._search_json(r'window\.' + field + r'\s*=', page, field, video_id, default={})
        return value if isinstance(value, dict) else {}

    def pages(ie, url, video_id, *args, **kwargs):
        if url == BILI_NAV and getattr(ie._downloader, "bili_nav", None):
            return ie._downloader.bili_nav
        if url != "https://api.bilibili.com/x/player/pagelist" or kwargs.get("fatal") is not False:
            result = download_json(ie, url, video_id, *args, **kwargs)
            if isinstance(url, str) and url.startswith("https://api.bilibili.com/") and isinstance(result, dict):
                code = result.get("code")
                if url == BILI_PLAY and code == -101 and getattr(ie._downloader, "bili_nav", None):
                    raise BlockedConnection("COOKIE_INVALID")
                if type(code) is int:
                    annotate("bili_code_negative" if code < 0 else None, bili_code_abs=abs(code))
            return result
        try:
            # Surface the transport cause before yt-dlp discards this optional error.
            result = download_json(ie, url, video_id, *args, **dict(kwargs, fatal=True))
            if isinstance(result, dict) and isinstance(result.get("data"), list):
                annotate("pages_api", page_count=len(result["data"]))
            else:
                annotate("pages_missing")
            return result
        except ExtractorError as error:
            if trace_reason(error).startswith("TLS_"):
                video = embedded(ie, "__INITIAL_STATE__", video_id).get("videoData") or {}
                if isinstance(video, dict) and video.get("bvid") == video_id and isinstance(video.get("pages"), list):
                    annotate("pages_html", page_count=len(video["pages"]))
                    return {"data": video["pages"]}
            annotate("pages_missing")
            ie.report_warning("Optional Bilibili page list unavailable")
            return None

    def playback(ie, bvid, cid, headers=None, query=None, **kwargs):
        # Ask for the full DASH ladder on the initial call. Keep explicit
        # legacy per-quality requests and the original TLS fallback predicate.
        request_query = (dict(query, qn=127, fourk=1, fnval=4048)
                         if query == {"try_look": 1} else query)
        authenticated = bool(getattr(ie._downloader, "bili_nav", None))
        if authenticated:
            # The cookie never enters yt-dlp's global jar. Explicitly request
            # account playback and never substitute anonymous page data.
            request_query = dict(request_query or {})
            request_query.pop("try_look", None)
            kwargs["fatal"] = True
        try:
            result = playinfo(ie, bvid, cid, headers=headers, query=request_query, **kwargs)
            if result:
                annotate("play_api")
            return result
        except ExtractorError as error:
            reason = trace_reason(error)
            if not reason.startswith("TLS_") or query != {"try_look": 1}:
                raise
            if not authenticated:
                data = page_playback(embedded(ie, "__INITIAL_STATE__", bvid),
                                     embedded(ie, "__playinfo__", bvid), bvid, cid)
                if data:
                    return data
            if reason != "TLS_EOF":
                raise
        # One fresh request for a prematurely closed connection, same TLS and proxy policy.
        annotate("api_retry_eof")
        try:
            result = playinfo(ie, bvid, cid, headers=headers, query=request_query, **kwargs)
        except ExtractorError:
            annotate("api_retry_failed")
            raise
        annotate("api_retry_ok" if result else "api_retry_failed")
        return result

    BiliBiliIE._download_webpage_handle = remember
    BiliBiliIE._download_json = pages
    BiliBiliIE._download_playinfo = playback


DY_HOSTS = {"www.douyin.com", "douyin.com", "v.douyin.com", "www.iesdouyin.com"}
DY_CDNS = ("douyinvod.com", "douyinpic.com", "douyinstatic.com", "byteimg.com",
           "bytecdn.cn", "bytedance.com", "snssdk.com", "amemv.com", "douyin.com")


def dy_video_cdn(host):
    return bool(re.fullmatch(r"v[0-9]+(?:-[a-z0-9]+)*[.](?:zjcdn|douyincdn)[.]com", host)
                or re.fullmatch(r"(?:[a-z0-9-]+[.])+douyinvod[.]com", host))


def dy_media_host(host):
    return any(host.endswith("." + domain) for domain in DY_CDNS) or dy_video_cdn(host)


def dy_redirect(source, destination):
    origin = urlsplit(source)
    target = urlsplit(destination)
    # Some playback locations specify HTTP. Never send a cleartext request.
    # Only normalize the scheme for a video CDN on the standard port.
    if (origin.scheme == "https" and origin.hostname not in DY_HOSTS
            and dy_media_host(origin.hostname or "") and target.scheme == "http"
            and target.port is None and dy_video_cdn(target.hostname or "")):
        destination = target._replace(scheme="https").geturl()
    checked = dy_url(destination, origin.hostname in DY_HOSTS)
    if origin.hostname == "v.douyin.com" and checked.hostname != "v.douyin.com":
        dy_canonical(destination)
    return destination


def dy_url(url, page=False):
    try:
        parsed = urlsplit(url)
        if parsed.port not in (None, 443):
            raise BlockedConnection(detail="DY_PORT_BLOCKED")
        remote_url(url)
    except ValueError as error:
        raise BlockedConnection(detail="DY_URL_INVALID") from error
    if parsed.scheme != "https":
        raise BlockedConnection(detail="DY_HTTPS_REQUIRED")
    if parsed.hostname not in DY_HOSTS and (page or not dy_media_host(parsed.hostname)):
        raise BlockedConnection(detail="DY_PAGE_HOST_BLOCKED" if page else "DY_CDN_HOST_BLOCKED")
    return parsed


def dy_video_object(path):
    # CDN-specific signature and expiry precede the storage path. Never log either.
    marker, sep, key = path.partition("/video/tos/")
    if (sep and re.fullmatch(r"(?:/[a-zA-Z0-9_-]+)*", marker)
            and re.fullmatch(r"(?:[a-zA-Z0-9_-]+/){1,6}[a-zA-Z0-9_-]{20,128}/?", key)):
        return key.rstrip("/")


def dy_edge_url(source, destination):
    # Only a first-party video CDN may delegate the same storage object once.
    origin = urlsplit(source)
    target = urlsplit(remote_url(destination))
    key = dy_video_object(origin.path)
    if (not key or not dy_video_cdn(origin.hostname or "") or origin.scheme != "https"
            or target.scheme != "https" or target.port not in (None, 443)
            or target.fragment or len(destination) > 8192
            or target.netloc.lower() != target.hostname + (":443" if target.port else "")
            or not re.fullmatch(r"(?:[a-z0-9][a-z0-9-]{0,62}[.]){1,10}[a-z]{2,24}", target.hostname)
            or target.hostname.endswith((".local", ".internal", ".localhost", ".home", ".arpa"))
            or dy_video_object(target.path) != key):
        raise BlockedConnection(detail="DY_EDGE_MISMATCH")
    return target


def dy_route(url, edge_source=None):
    if edge_source is not None:
        # Do not mark an external edge as a trusted proxy or synthetic VPN host.
        target = dy_edge_url(edge_source, url)
        request_context.dy_edge = True
        return target
    # Only the validated HTTPS target of this individual Douyin request.
    target = dy_url(url)
    request_context.dy_host = target.hostname
    return target


def dy_canonical(url):
    parsed = dy_url(url, True)
    match = re.fullmatch(r"/(?:share/)?(video|note|slides)/([0-9]{1,24})/?", parsed.path)
    if not match or parsed.hostname == "v.douyin.com":
        raise BlockedConnection("UNSUPPORTED_WORK")
    kind = "video" if match[1] == "video" else "note"
    return f"https://www.douyin.com/{kind}/{match[2]}"


def dy_detail(html, work_id):
    from urllib.parse import unquote
    # Decode structured data only. Never evaluate script expressions.
    scripts = re.findall(r"<script\b([^>]*)>(.*?)</script\s*>", html, re.I | re.S)
    decoded = False
    for attrs, body in scripts:
        if "RENDER_DATA" in attrs:
            body = unquote(body)
        elif "application/json" not in attrs and "__NEXT_DATA__" not in attrs:
            match = re.match(r"\s*window\._ROUTER_DATA\s*=\s*", body)
            if not match:
                continue
            body = body[match.end():]
        try:
            pending = [json.JSONDecoder().raw_decode(body.strip())[0]]
        except ValueError:
            continue
        decoded = True
        while pending:
            value = pending.pop()
            if isinstance(value, list):
                pending.extend(value)
            elif isinstance(value, dict):
                if str(value.get("aweme_id") or value.get("awemeId")) == work_id and (
                        "video" in value or "images" in value or "image_post_info" in value or "imagePostInfo" in value):
                    if value.get("is_delete") is True:
                        raise BlockedConnection("DELETED")
                    if value.get("is_live") or value.get("live_replay_info") or value.get("is_paid"):
                        raise BlockedConnection("UNSUPPORTED_WORK")
                    return value
                pending.extend(value.values())
    raise BlockedConnection("PARSER", "DY_WORK_MISSING" if decoded else "DY_DATA_MISSING")


def dy_source(obj):
    if not isinstance(obj, dict):
        return None
    urls = obj.get("url_list") or obj.get("urlList")
    if not isinstance(urls, list):
        return None
    for url in urls:
        if isinstance(url, str):
            try:
                dy_url(url)
                return url
            except (BlockedConnection, ValueError):
                pass


def dy_id(value):
    import hashlib
    return hashlib.sha256(str(value).encode()).hexdigest()[:24]


def dy_public_playback(addr, url):
    # Only unsigned public share records bound to the same video.
    from urllib.parse import parse_qs, urlencode
    if not url.startswith("https://aweme.snssdk.com/") or any(c.isspace() for c in url):
        return None
    parsed = urlsplit(url)
    if (parsed.scheme != "https" or parsed.netloc != "aweme.snssdk.com"
            or parsed.path != "/aweme/v1/playwm/" or parsed.fragment
            or not isinstance(addr.get("uri"), str)
            or not re.fullmatch(r"[a-zA-Z0-9_&=-]{1,256}", parsed.query)):
        return None
    fields = parse_qs(parsed.query, keep_blank_values=True)
    # This share-page label belongs only to the original playwm rendition.
    if "logo_name" in fields:
        if fields.pop("logo_name") != ["aweme_diversion_search"]:
            return None
        parsed = parsed._replace(query=urlencode(fields, doseq=True))
    if (set(fields) - {"video_id", "ratio", "line"} or any(len(v) != 1 for v in fields.values())
            or fields.get("video_id") != [addr.get("uri")]
            or not re.fullmatch(r"[a-zA-Z0-9_-]{8,128}", addr.get("uri") or "")
            or not re.fullmatch(r"[0-9]{3,4}p", fields.get("ratio", [""])[0])
            or not re.fullmatch(r"[0-9]{1,3}", fields.get("line", ["0"])[0])):
        return None
    return parsed._replace(path="/aweme/v1/play/").geturl()


def dy_boxes(buf):
    while len(buf) >= 8:
        size = int.from_bytes(buf[:4], "big")
        if size < 8:
            break
        yield bytes(buf[4:8]), buf[8:size]
        buf = buf[size:]


def dy_descend(buf, path):
    if not path:
        yield buf
        return
    for name, payload in dy_boxes(buf):
        if name == path[0]:
            yield from dy_descend(payload, path[1:])


def dy_audio_info(data):
    # The sample byte count and media timescale give the encoded track's mean bitrate.
    for mdia in dy_descend(memoryview(data), (b"moov", b"trak", b"mdia")):
        handler = next(dy_descend(mdia, (b"hdlr",)), None)
        if handler is None or handler[8:12] != b"soun":
            continue
        header = next(dy_descend(mdia, (b"mdhd",)), None)
        table = next(dy_descend(mdia, (b"minf", b"stbl")), None)
        if not header or header[0] not in (0, 1) or not table:
            return {}
        offset = 20 if header[0] else 12
        end = offset + (12 if header[0] else 8)
        if len(header) < end:
            return {}
        scale = int.from_bytes(header[offset:offset+4], "big")
        ticks = int.from_bytes(header[offset+4:end], "big")
        if not scale or not 0 < ticks <= 86400 * scale:
            return {}
        stsd = next(dy_descend(table, (b"stsd",)), None)
        if not stsd or stsd[12:16] != b"mp4a":
            return {}
        sizes = next(dy_descend(table, (b"stsz",)), None)
        rate = 0
        if sizes and len(sizes) >= 12:
            fixed = int.from_bytes(sizes[4:8], "big")
            count = int.from_bytes(sizes[8:12], "big")
            if fixed or 12 + 4 * count <= len(sizes):
                total = fixed * count if fixed else sum(int.from_bytes(sizes[i:i+4], "big")
                                                       for i in range(12, 12 + count * 4, 4))
                rate = round(total * 8 * scale / ticks)
        if not rate:
            # Large sample tables may extend beyond the probe. Use the average btrt field.
            entry = next(dy_descend(stsd[8:], (b"mp4a",)), None)
            box = next(dy_descend(entry[28:], (b"btrt",)), None) if entry else None
            if box and len(box) >= 12:
                rate = int.from_bytes(box[8:12], "big")
        if 0 < rate <= 10000000:
            return {"dy_audio_bps": rate, "dy_audio_ms": round(1000 * ticks / scale)}
        return {}
    return {}


def dy_video_size(data):
    # Read the VisualSampleEntry. Never guess dimensions from a requested ratio.
    for stsd in dy_descend(memoryview(data), (b"moov", b"trak", b"mdia", b"minf", b"stbl", b"stsd")):
        for name, sample in dy_boxes(stsd[8:]):
            if name not in (b"avc1", b"avc3", b"hev1", b"hvc1", b"av01", b"vp09") or len(sample) < 28:
                continue
            width = int.from_bytes(sample[24:26], "big")
            height = int.from_bytes(sample[26:28], "big")
            if 1 <= width <= 16384 and 1 <= height <= 16384:
                return width, height


def dy_probe(client, url):
    from yt_dlp.networking import Request
    from yt_dlp.networking.exceptions import RequestError
    global TRANSFER_MODE
    previous = TRANSFER_MODE
    TRANSFER_MODE = "range-probe"
    try:
        with client.urlopen(Request(url, headers={"Referer": "https://www.douyin.com/",
                                                 "Range": "bytes=0-65535"})) as response:
            data = response.read(65536)
            if response.status not in (200, 206) or data[4:8] != b"ftyp":
                return None
            return (dy_video_size(data) or (None, None)), dy_audio_info(data)
    except (RequestError, OSError):
        return None
    finally:
        TRANSFER_MODE = previous


def dy_video(video, playback=False):
    formats = []
    if not isinstance(video, dict):
        return formats
    for row in list(video.get("bit_rate") or video.get("bitRate") or []) + [video]:
        if not isinstance(row, dict) or video.get("is_drm") or video.get("is_encrypted") or row.get("is_drm") or row.get("is_encrypted"):
            continue
        for field in ("play_addr", "playAddr", "download_addr", "downloadAddr"):
            addr = row.get(field)
            url = dy_source(addr)
            if not url:
                continue
            mark = addr.get("has_watermark", row.get("has_watermark"))
            watermark = "CLEAN" if mark is False or type(mark) is int and mark == 0 else (
                "MARKED" if mark is True or type(mark) is int and mark == 1 else "UNKNOWN")
            key = (field, addr.get("uri") or urlsplit(url).path, row.get("gear_name"), row.get("bit_rate") if row is not video else None,
                   addr.get("width"), addr.get("height"), watermark)
            formats.append(dict(format_id=dy_id(key), protocol="https", url=url, ext="bin",
                                # The work canvas can differ from the renditions served by the CDN.
                                width=addr.get("width") or (row.get("width") if row is not video else None),
                                height=addr.get("height") or (row.get("height") if row is not video else None),
                                fps=row.get("fps"),
                                filesize=addr.get("data_size"), watermark=watermark,
                                vcodec=row.get("codec_type"), acodec=row.get("audio_codec")))
            if playback and field in ("play_addr", "playAddr") and watermark == "UNKNOWN" and mark is None:
                # Keep the ID above stable even if the share URL cannot yield a playback variant.
                if urlsplit(url).path == "/aweme/v1/playwm/":
                    formats[-1]["watermark"] = "MARKED"
                # A CDN mirror can precede the public playback endpoint in the same record.
                alternate = next((candidate for link in addr.get("url_list") or addr.get("urlList") or []
                                  if isinstance(link, str)
                                  and (candidate := dy_public_playback(addr, link))), None)
                if alternate:
                    formats.append(dict(formats[-1], url=alternate, format_id=dy_id((key, "play")),
                                        watermark="CLEAN", filesize=None, public_playback=True,
                                        dy_group=dy_id(addr["uri"])))
    return list({f["format_id"]: f for f in formats}.values())


def dy_quality_candidates(formats, video):
    from urllib.parse import parse_qs, urlencode
    base = next((fmt for fmt in formats if fmt.get("public_playback")), None)
    if not base:
        return
    source = urlsplit(base["url"])
    fields = parse_qs(source.query)
    current = int(fields["ratio"][0][:-1])
    dims = [video.get(k) for k in ("width", "height")]
    ceiling = min(dims) if all(type(n) is int and n > 0 for n in dims) else 0
    for tier in (1080, 1440, 2160):
        if tier <= current or tier > max(1080, ceiling):
            continue
        fields["ratio"] = [f"{tier}p"]
        candidate = source._replace(query=urlencode(fields, doseq=True)).geturl()
        formats.append(dict(base, url=candidate, width=None, height=None, extra_tier=True,
                            format_id=dy_id((base["format_id"], tier))))


def dy_check_formats(client, formats):
    verified = {}
    seen = set()
    for fmt in formats[:]:
        if not fmt.get("public_playback"):
            continue
        source = fmt["url"]
        if source not in verified:
            verified[source] = dy_probe(client, source)
        probe = verified[source]
        if probe is None:
            formats.remove(fmt)
            continue
        size, audio = probe
        identity = (size, audio.get("dy_audio_bps"))
        if fmt.get("extra_tier") and (not size[0] or identity in seen):
            formats.remove(fmt)
            continue
        fmt["width"], fmt["height"] = size
        fmt.update(audio)
        seen.add(identity)


def dy_picture_source(picture):
    first = dy_source(picture)
    if not first:
        return None
    original = urlsplit(first)
    if not original.hostname.endswith(".douyinpic.com"):
        return first
    key, _, variant = original.path.partition("~")
    if key in ("", "/"):
        return first
    # Some mobile pages put a regional, resized rendition first. Use only
    # signed URLs supplied for the same object, without probing or retrying.
    for url in picture.get("url_list") or picture.get("urlList"):
        if not isinstance(url, str):
            continue
        try:
            target = dy_url(url)
        except (BlockedConnection, ValueError):
            continue
        if not re.fullmatch(r"p[0-9]+-sign\.douyinpic\.com", target.hostname):
            continue
        if target.path == original.path or (
                variant.startswith("tplv-dy-shrink:") and
                target.path.startswith(key + "~tplv-dy-aweme-images:") and
                target.path.endswith(".webp")):
            return url
    return first


def dy_work(detail, canonical):
    work_id = canonical.rsplit("/", 1)[1]
    info = {"id": work_id, "canonical": canonical, "extractor_key": "Douyin"}
    post = detail.get("image_post_info") or detail.get("imagePostInfo")
    images = detail.get("images") or (post.get("images") if isinstance(post, dict) else None)
    if not images:
        if "/note/" in canonical:
            raise BlockedConnection("PARSER")
        info["formats"] = dy_video(detail.get("video"), playback=True)
        dy_quality_candidates(info["formats"], detail.get("video"))
        if not info["formats"]:
            raise BlockedConnection("PARSER", "DY_NO_HTTPS_MEDIA")
        info["title"] = detail.get("desc")
        return info
    if not isinstance(images, list) or len(images) > 1000:
        raise BlockedConnection("PARSER")
    entries = info["entries"] = []
    for position, entry in enumerate(images, 1):
        row = entry if isinstance(entry, dict) else {}
        image = None
        for picture in (row.get("origin_image"), row.get("originImage"),
                        row.get("display_image"), row.get("displayImage"), row):
            image = dy_picture_source(picture)
            if image:
                break
        video = row["video"] if isinstance(row.get("video"), dict) else {}
        formats = dy_video(video)
        is_video = bool(formats or (video and not image))
        if not is_video and image:
            formats = [dict(format_id="original", ext="img", protocol="https", url=image)]
        identity = row.get("image_id") or row.get("imageId") or row.get("id")
        if is_video and formats:
            identity = identity or video.get("vid") or (video.get("play_addr") or {}).get("uri")
        if not identity and formats:
            identity = picture.get("uri") or urlsplit(formats[0]["url"]).path.split("~")[0]
            if identity in ("", "/"):
                formats = []
        entries.append({"id": dy_id((work_id, is_video, identity)), "playlist_index": position,
                        "kind": "VIDEO" if is_video else "IMAGE", "formats": formats,
                        "preview": dy_source(row.get("thumbnail")) or dy_source(row.get("thumbnail_image"))
                        or dy_source(row.get("thumbnailImage")) or image or dy_source(video.get("cover"))})
    return info


def dy_transfer(client, stream, rate):
    from yt_dlp.networking import Request
    url = stream["url"]
    dy_url(url)
    with client.urlopen(Request(url, headers={"Referer": "https://www.douyin.com/"})) as response:
        total = int(response.headers.get("Content-Length") or 0) or None
        if response.status != 200:
            raise BlockedConnection("NETWORK")
        final_host = urlsplit(getattr(response, "url", url)).hostname or ""
        if final_host not in DY_HOSTS and not dy_media_host(final_host):
            mime = response.headers.get("Content-Type", "").partition(";")[0].strip().lower()
            if not (mime.startswith("video/") or mime == "application/octet-stream"):
                raise BlockedConnection("VERIFICATION")
        size = 0
        start = time.monotonic()
        with Path("raw." + stream["ext"]).open("xb") as output:
            while chunk := response.read(131072):
                output.write(chunk)
                size += len(chunk)
                if rate:
                    time.sleep(max(0, size / rate - (time.monotonic() - start)))
                emit("progress", {"bytes": size, "total": total})
        if not size or total is not None and size != total:
            raise BlockedConnection("NETWORK")


def dy_browser_format(client, work_id, video, formats):
    # A second, anonymous playback session. Never send the share URL, headers or
    # credentials to the renderer, or publish its temporary media URL as metadata.
    if not re.fullmatch(r"[0-9]{1,24}", work_id):
        return None
    try:
        with route_lock:
            print("LEVIA_SELECT:browser:" + work_id, flush=True)
            row = json.loads(sys.stdin.readline(16385))
        if not isinstance(row, dict):
            return None
        url = row.get("src")
        if not isinstance(url, str) or len(url) > 8192 or re.search(r"[\s\\\x00-\x1f\x7f]", url):
            return None
        parsed = dy_url(url)
        from urllib.parse import parse_qs
        fields = parse_qs(parsed.query, keep_blank_values=True)
        addr = video.get("play_addr") or video.get("playAddr") or {}
        expected = addr.get("uri") if isinstance(addr, dict) else None
        if expected and row.get("uri") and expected != row["uri"]:
            return None
        expected = expected or row.get("uri")
        if not video and not expected:
            return None
        derived = parsed.path == "/aweme/v1/playwm/"
        if derived:
            if parsed.netloc not in ("www.iesdouyin.com", "aweme.snssdk.com"):
                return None
            # Only the same validated, unsigned public record accepted by the static parser.
            url = dy_public_playback({"uri": expected}, parsed._replace(netloc="aweme.snssdk.com").geturl())
            if not url:
                return None
        elif (parsed.fragment or "playwm" in parsed.path.lower() or "logo_name" in fields
              or any(k in fields and fields[k] != ["0"] for k in ("watermark", "wm", "has_watermark"))
              or any(f.get("url") == url and f.get("watermark") == "MARKED" for f in formats)):
            return None
        elif not dy_video_cdn(parsed.hostname or ""):
            if (parsed.hostname != "aweme.snssdk.com" or parsed.path != "/aweme/v1/play/"
                    or not expected or fields.get("video_id") != [expected]):
                return None
        if expected and "video_id" in fields and fields["video_id"] != [expected]:
            return None
        ms = row.get("duration")
        if type(ms) is not int or ms <= 0:
            return None
        duration = video.get("duration") or row.get("originalMs")
        if derived and type(duration) is int and duration > 0:
            # The marked share rendition may have an extra promotional tail.
            ms = duration
        elif type(duration) is int and duration > 0 and abs(duration - ms) > 500:
            return None
        probe = dy_probe(client, url)
        if not probe:
            return None
        (width, height), audio = probe
        if audio.get("dy_audio_ms") and abs(audio["dy_audio_ms"] - ms) > 500:
            return None
        if not width or not height or sorted([width, height]) != sorted([row.get("width"), row.get("height")]):
            return None
        return dict(format_id="browser_" + dy_id((work_id, width, height, ms)), protocol="https",
                    url=url, ext="bin", width=width, height=height,
                    watermark="CLEAN" if derived else "BROWSER", **audio)
    except (OSError, ValueError, TypeError):
        return None


def dy_web_video(client, html, work_id, url, args):
    browser = (getattr(args, "browser", False) and not client.dy_has_cookie and "/video/" in url)
    detail = {}
    failure = None
    try:
        detail = dy_detail(html, work_id)
        info = dy_work(detail, url)
    except BlockedConnection as error:
        if not browser or error.detail not in ("DY_NO_HTTPS_MEDIA", "DY_DATA_MISSING", "DY_WORK_MISSING"):
            raise
        failure = error
        info = dict(id=work_id, canonical=url, extractor_key="Douyin", formats=[])
    if "formats" not in info:
        return info
    formats = info["formats"]
    video = detail.get("video") or {}
    if (getattr(args, "action", None) == "resolve" or getattr(args, "auto_quality", False)):
        dy_check_formats(client, formats)
    if (browser and isinstance(video, dict) and not video.get("is_drm") and not video.get("is_encrypted")
            and not any(isinstance(r, dict) and (r.get("is_drm") or r.get("is_encrypted"))
                        for r in video.get("bit_rate") or video.get("bitRate") or [])
            and (getattr(args, "browser_pinned", False) or not any(f["watermark"] == "CLEAN" for f in formats))):
        candidate = dy_browser_format(client, work_id, video, formats)
        if candidate:
            formats.append(candidate)
    if not formats:
        raise failure or BlockedConnection("PARSER", "DY_NO_HTTPS_MEDIA")
    return info


def dy_extract(client, url, args):
    if dy_url(url, True).hostname == "v.douyin.com":
        with client.urlopen(url) as response:
            url = response.url
    url = dy_canonical(url)
    emit("canonical", url)
    work_id = url.rsplit("/", 1)[1]
    if args.web or "/note/" in url:
        # Anonymous lookups use the public share page's structured router data.
        # Imported credentials remain confined to the original www.douyin.com page.
        page = url
        if not client.dy_has_cookie:
            kind = "video" if "/video/" in url else "note"
            page = f"https://www.iesdouyin.com/share/{kind}/{work_id}/"
        with client.urlopen(page) as response:
            html = response.read(8 * 1024 * 1024).decode("utf-8", "replace")
        info = dy_web_video(client, html, work_id, url, args)
    else:
        client.dy_detail_status = None
        try:
            info = client.extract_info(url, download=False, ie_key="Douyin")
        except Exception as error:
            # The extractor can replace an HTTP error with a generic "no detail" error.
            if client.dy_detail_status == 403:
                raise BlockedConnection("DENIED") from error
            raise
        if not info or str(info.get("id")) != work_id or info.get("entries") is not None:
            raise BlockedConnection("PARSER")
        info["canonical"] = url
        formats = []
        for f in info.get("formats") or []:
            if f.get("protocol") != "https" or f.get("has_drm"):
                continue
            try:
                dy_url(f["url"])
            except (BlockedConnection, ValueError):
                continue
            marked = "watermarked" in str(f.get("format_note", "")).lower().split()
            f["watermark"] = "MARKED" if marked else "UNKNOWN"
            f["format_id"] = dy_id((f.get("format_id"), f.get("width"), f.get("height"), f.get("vcodec"), f["watermark"]))
            formats.append(f)
        if not formats:
            raise BlockedConnection("PARSER", "DY_NO_HTTPS_MEDIA")
        info["formats"] = formats
    if not args.title or info.get("entries") is not None:
        info.pop("title", None)
    info.pop("subtitles", None)
    info.pop("automatic_captions", None)
    return info


def configure_engine(douyin=False, cookie="", bili_cookie=""):
    from yt_dlp import YoutubeDL
    from yt_dlp.extractor.bilibili import BilibiliBaseIE
    from yt_dlp.networking import Request
    if bili_cookie:
        from yt_dlp.extractor.bilibili import BiliBiliBangumiIE
        search_json = BiliBiliBangumiIE._search_json

        def episode_json(ie, pattern, *args, **kwargs):
            # The page is anonymous. Let the extractor use its playback API.
            if pattern == r'playurlSSRData\s*=' and getattr(ie._downloader, "bili_nav", None):
                return None
            return search_json(ie, pattern, *args, **kwargs)

        BiliBiliBangumiIE._search_json = episode_json
    original_formats = BilibiliBaseIE.extract_formats

    def extract_formats(ie, play_info):
        formats = original_formats(ie, play_info)
        if isinstance(ie._downloader, LeviaDL):
            ie._downloader.bili_backups.update(bili_mirrors(play_info))
            annotate(video_count=sum(f.get("vcodec") != "none" for f in formats),
                     audio_count=sum(f.get("vcodec") == "none" for f in formats))
        return formats

    BilibiliBaseIE.extract_formats = extract_formats
    from yt_dlp.downloader import get_suitable_downloader
    from yt_dlp.networking._urllib import ProxyHandler, RedirectHandler, UrllibRH

    if TRACE_VERSION:
        from yt_dlp.networking._urllib import HTTPHandler
        install_trace(HTTPHandler)

    if ROUTE_PIPE or TRACE_VERSION or douyin:
        def platform_open(handler, request):
            start_trace(request)
            try:
                edge = getattr(request, "_dy_edge_source", None) if douyin else None
                if edge is not None:
                    for key in ("Cookie", "Authorization", "Proxy-Authorization", "Referer"):
                        request.remove_header(key)
                target = dy_route(request.get_full_url(), edge) if douyin else urlsplit(remote_url(request.get_full_url()))
                row = getattr(request_context, "trace", None)
                if row is not None:
                    request._levia_number = row["number"]
                    row["route"] = "system" if ROUTE_PIPE else "direct"
                start = time.monotonic()
                try:
                    endpoint = proxy_endpoint(target.hostname)
                finally:
                    observe(row, route_ms=elapsed_ms(start))
                if endpoint:
                    observe(row, proxy_port=endpoint[1])
                if row is not None:
                    row["route"] = "proxy" if endpoint else "direct"
                if endpoint:
                    if not request_context.https_host:
                        raise BlockedConnection("SYSTEM_PROXY", "PROXY_REQUIRES_HTTPS")
                    request_context.proxy = endpoint
                    request.set_proxy("%s:%s" % endpoint, "http")
            except Exception as error:
                finish_trace(error)
                raise
        ProxyHandler.proxy_open = platform_open

    # Keep URL validation in the HTTP redirect path. Only urllib uses the
    # guarded CPython sockets above. Native networking modules stay disabled.
    original_redirect = RedirectHandler.redirect_request

    def redirect(handler, request, fp, code, message, headers, new_url):
        parent = getattr(request, "_levia_number", 0)
        try:
            if douyin:
                hops = getattr(request, "_dy_hops", 0)
                if hops >= 5:
                    raise BlockedConnection("INVALID_LINK")
                if getattr(request, "_dy_edge_source", None) is not None:
                    raise BlockedConnection(detail="DY_EDGE_REDIRECT")
                if (urlsplit(request.full_url).hostname == "aweme.snssdk.com"
                        and urlsplit(request.full_url).path == "/aweme/v1/play/"
                        and urlsplit(new_url).path == "/aweme/v1/playwm/"):
                    raise BlockedConnection("SELECTION")
                edge_source = None
                try:
                    target = dy_redirect(request.full_url, new_url)
                except BlockedConnection as blocked:
                    if (blocked.detail != "DY_CDN_HOST_BLOCKED" or not getattr(request, "_dy_playback", False)
                            or hops != 1 or code != 302 or request.get_method() != "GET"):
                        raise
                    dy_edge_url(request.full_url, new_url)
                    target = new_url
                    edge_source = request.full_url
            else:
                target = bili_redirect(request.full_url, new_url)
            result = original_redirect(handler, request, fp, code, message, headers, remote_url(target))
        except (BlockedConnection, ValueError) as error:
            if TRACE_VERSION:
                start_trace(request, new_url)
                finish_trace(error)
            raise
        if result is not None:
            result._levia_parent = parent
            if bili_cookie:
                result.remove_header("Cookie")
            if douyin:
                result._dy_hops = hops + 1
                result.remove_header("Cookie")
                if edge_source is not None:
                    result._dy_edge_source = edge_source
                elif hops == 0 and TRANSFER_MODE in ("http", "range-probe") and code == 302:
                    source = urlsplit(request.full_url)
                    result._dy_playback = (source.scheme == "https" and source.hostname == "aweme.snssdk.com"
                                           and source.path in ("/aweme/v1/playwm/", "/aweme/v1/play/"))
        return result

    class LeviaDL(YoutubeDL):
        dy_has_cookie = bool(cookie)
        bili_nav = None
        bili_session = bili_cookie

        def __init__(self, *args, **kwargs):
            self.bili_backups = {}
            super().__init__(*args, **kwargs)

        def build_request_director(self, handlers, *args, **kwargs):
            return super().build_request_director([UrllibRH], *args, **kwargs)

        def urlopen(self, request):
            if (isinstance(request, Request) and request.method == "GET"
                    and request.data is None and request.url in self.bili_backups):
                return bili_open(request, self.bili_backups[request.url], self.checked_open)
            return self.checked_open(request)

        def checked_open(self, request):
            url = request if isinstance(request, str) else request.url
            if bili_cookie:
                request = Request(url) if isinstance(request, str) else request.copy()
                request.headers.pop("Cookie", None)
                if (self.bili_session and request.method == "GET" and request.data is None and
                        url.partition("?")[0] in BILI_AUTH_ENDPOINTS and
                        (url == BILI_NAV or self.bili_nav)):
                    from yt_dlp.cookies import YoutubeDLCookieJar
                    request.extensions["cookiejar"] = YoutubeDLCookieJar()
                    request.headers["Cookie"] = self.bili_session
            if douyin:
                target = dy_url(url)
                if isinstance(request, str):
                    request = Request(url)
                request.headers.pop("Cookie", None)
                request_context.authenticated = False
                if cookie and target.hostname == "www.douyin.com" and (
                        target.path == "/aweme/v1/web/aweme/detail/" or re.fullmatch(r"/(video|note)/[0-9]+", target.path)):
                    request.headers["Cookie"] = cookie
                    request_context.authenticated = True
            try:
                remote_url(url)
            except BlockedConnection as error:
                if TRACE_VERSION:
                    start_trace(None, url)
                    observe(request_context.trace, "media_port_blocked" if blocked_media_port(url) else "url_blocked")
                    finish_trace(error)
                raise
            if douyin and target.hostname == "www.douyin.com" and target.path == "/aweme/v1/web/aweme/detail/":
                from yt_dlp.networking.exceptions import HTTPError
                try:
                    return super().urlopen(request)
                except HTTPError as error:
                    self.dy_detail_status = error.status
                    raise
            return super().urlopen(request)

    def native_downloader(*args, **kwargs):
        downloader = get_suitable_downloader(*args, **kwargs)
        if downloader is not None and downloader.__name__ not in ALLOWED_DOWNLOADERS:
            raise BlockedConnection
        return downloader

    RedirectHandler.redirect_request = redirect
    for module_name in ("yt_dlp.YoutubeDL", "yt_dlp.downloader.hls", "yt_dlp.downloader.dash"):
        module = importlib.import_module(module_name)
        if hasattr(module, "get_suitable_downloader"):
            module.get_suitable_downloader = native_downloader

    return LeviaDL


def capture_x_media():
    from yt_dlp.extractor.twitter import TwitterIE
    evidence = {}
    extract = TwitterIE._extract_status

    def remember(extractor, tweet_id):
        status = extract(extractor, tweet_id)
        # An empty GraphQL result becomes a mapping of empty nested objects in
        # yt-dlp. Only retry that shape, never a denial, transport error or real post.
        if (isinstance(status, dict) and set(status) <= {"user", "card", "quoted_status", "retweeted_status"}
                and not any(status.values())
                and getattr(extractor, "_selected_api", None) == "graphql"
                and not extractor.is_logged_in and callable(getattr(extractor, "_call_syndication_api", None))):
            alternate = extractor._call_syndication_api(tweet_id)
            if not isinstance(alternate, dict) or alternate.get("id_str") != tweet_id:
                raise BlockedConnection("PARSER")
            status = alternate
        for record in (status, status.get("quoted_status")):
            if not isinstance(record, dict):
                continue
            for media in (record.get("extended_entities") or {}).get("media") or ():
                media_id = media.get("id_str", media.get("id"))
                kind = media.get("type")
                if media_id and kind in {"video", "animated_gif"}:
                    evidence[str(media_id)] = kind
        return status

    TwitterIE._extract_status = remember
    return evidence


class EngineLog:
    def debug(self, message):
        pass

    def warning(self, message):
        pass

    def error(self, message):
        pass


def subtitle_tracks(info):
    # Signed URLs stay inside this extractor session. Only direct text tracks qualify.
    for key in ("subtitles", "automatic_captions"):
        for language, rows in (info.get(key) or {}).items():
            if not re.fullmatch(r"[a-zA-Z0-9_-]{1,48}", language) or language == "live_chat":
                continue
            seen = set()
            for row in rows:
                ext = row.get("ext")
                if ext not in {"srt", "vtt", "ass", "ssa", "ttml", "json3", "srv1", "srv2", "srv3", "lrc"} or ext in seen:
                    continue
                if row.get("has_drm") or row.get("fragments") or row.get("protocol") not in (None, "https", "http"):
                    continue
                if not (row.get("data") or row.get("url")):
                    continue
                seen.add(ext)
                yield {"language": language, "ext": ext, "automatic": key == "automatic_captions"}, row


def valid_json_subtitle(text):
    try:
        value = json.loads(text)
        return isinstance(value, dict) and isinstance(value.get("events"), list)
    except (ValueError, TypeError):
        return False


def save_subtitle(downloader, info, selection):
    from yt_dlp.networking import Request
    limit = 16 * 1024 * 1024
    if not isinstance(selection, dict):
        return False
    selection.setdefault("automatic", False)
    row = next((row for track, row in subtitle_tracks(info) if track == selection), None)
    if row is None:
        return False
    if row.get("data"):
        data = row["data"].encode("utf-8")
    else:
        # Reuse the selected extractor's headers without exposing them to Kotlin or logs.
        url = row["url"]
        parsed = urlsplit(url)
        if parsed.scheme not in {"http", "https"} or not parsed.hostname or parsed.username is not None or parsed.password is not None:
            return False
        remote_url(url)
        headers = row.get("http_headers") or {}
        with downloader.urlopen(Request(url, headers=headers)) as response:
            data = response.read(limit + 1)
    if not data or len(data) > limit:
        return False
    text = data.decode("utf-8-sig", "replace").strip()
    ext = selection["ext"]
    if not (ext == "vtt" and text.startswith("WEBVTT")
            or ext == "srt" and re.search(r"\d+:\d+:\d+[,.]\d+\s+-->", text)
            or ext in ("ssa", "ass") and "[Events]" in text
            or ext == "ttml" and re.search(r"<(?:\w+:)?tt[\s>]", text)
            or ext.startswith("srv") and re.search(r"<(?:timedtext|transcript)[\s>]", text)
            or ext == "lrc" and re.search(r"\[\d+:\d+", text)
            or ext == "json3" and valid_json_subtitle(text)):
        return False
    temp = Path("subtitle.part")
    temp.unlink(missing_ok=True)
    with temp.open("xb") as out:
        out.write(data)
    temp.replace("subtitle." + ext)
    return True


def safe_media(info, evidence, depth=0):
    fields = ("format_id", "ext", "vcodec", "acodec", "width", "height", "fps",
              "filesize", "filesize_approx", "language", "watermark", "dy_group", "dy_audio_bps", "dy_audio_ms")
    formats = [
        {key: row.get(key) for key in fields}
        for row in (info.get("formats") or [info])[-500:]
        if row.get("format_id") and row.get("protocol") in ALLOWED_PROTOCOLS and not row.get("has_drm")
    ]
    children = [] if depth >= 1 else [
        safe_media(row, evidence, depth + 1)
        for row in (info.get("entries") or ())
        if row is not None
    ]
    media_id = str(info.get("id", ""))
    return {
        "id": media_id,
        "position": info.get("playlist_index"),
        "kind": info.get("kind"),
        "canonical": info.get("canonical"),
        "preview": info.get("preview") if depth and info.get("kind") in ("IMAGE", "VIDEO") else None,
        "title": str(info["title"])[:10000] if info.get("title") is not None else None,
        "duration": info.get("duration"),
        "x_type": evidence.get(media_id),
        "extractor": info.get("extractor_key"),
        "formats": formats,
        "subtitles": [] if depth else [t for t, _ in subtitle_tracks(info)][:3000],
        "entries": children,
        "has_more": len(children) == 51,
    }


def progress(status):
    if status.get("status") == "downloading":
        emit("progress", {
            "bytes": status.get("downloaded_bytes"),
            "total": status.get("total_bytes"),
            "speed": status.get("speed"),
            "eta": status.get("eta"),
        })


def transfer_policy(args):
    # Same choice as Seal's DownloadUtil: external file downloader or native fragments.
    # A configured rate is a task budget, not an independent allowance per connection.
    if args.limit_rate:
        return 1
    return args.concurrent_fragments or (4 if args.action == "acquire" else 1)


class TransferMeter:
    """Count unique ranges accepted by the local reader, never sparse file length."""
    def __init__(self, total):
        self.total = total
        self.lock = threading.Lock()
        self.intervals = []
        self.since = self.last = time.monotonic()
        self.previous = 0

    def record(self, start, stop):
        with self.lock:
            merged = []
            for a, b in sorted(self.intervals + [(start, stop)]):
                if merged and a <= merged[-1][1]:
                    merged[-1] = (merged[-1][0], max(b, merged[-1][1]))
                else:
                    merged.append((a, b))
            self.intervals = merged
            now = time.monotonic()
            if now - self.last < 0.25:
                return
            done = sum(b - a for a, b in merged)
            speed = (done - self.previous) / (now - self.last)
            self.last, self.previous = now, done
            progress({"status": "downloading", "downloaded_bytes": done, "total_bytes": self.total,
                      "speed": speed, "eta": (self.total - done) / speed if speed > 0 else None})


def parallel_file(downloader, info, executable, workers, timeout):
    """One private file endpoint for the bundled aria2c. Never accepts URLs, headers or proxy commands."""
    global TRANSFER_MODE, TRANSFER_WORKERS
    if not executable or workers < 2 or info.get("protocol") != "https" or info.get("is_live"):
        return False
    url = info.get("url", "")
    target = urlsplit(url)
    if (target.hostname != "video.twimg.com" or target.port not in (None, 443)
            or target.scheme != "https" or info.get("ext") != "mp4"
            or info.get("fragments") or info.get("requested_formats")
            or (info.get("filesize") is not None and info["filesize"] < 2 * 1024**2)
            or Path("raw.mp4.part").exists() or Path("raw.mp4").exists()):
        return False

    import hashlib
    import secrets
    import select
    import socketserver
    import subprocess
    from http.server import BaseHTTPRequestHandler
    from yt_dlp.networking import Request

    headers = {k: v for k, v in info.get("http_headers", {}).items()
               if k.lower() not in ("range", "if-range", "accept-encoding")}
    headers["Accept-Encoding"] = "identity"

    def read_range(start, end, validator=None):
        request_headers = {**headers, "Range": f"bytes={start}-{end}"}
        if validator:
            request_headers["If-Range"] = validator
        return downloader.urlopen(Request(url, headers=request_headers))

    # A byte probe must prove range support. Never concatenate different entity versions.
    TRANSFER_MODE, TRANSFER_WORKERS = "range-probe", 1
    from yt_dlp.networking.exceptions import HTTPError
    try:
        probe = read_range(0, 0)
    except HTTPError as error:
        if error.status not in (400, 405, 416, 501):
            raise
        error.response.close()
        return False
    with probe:
        match = re.fullmatch(r"bytes 0-0/([0-9]+)", probe.headers.get("Content-Range", ""))
        if probe.status != 206 or not match or len(probe.read(2)) != 1:
            return False
        total = int(match[1])
        validator = probe.headers.get("ETag")
        if not validator or validator.startswith("W/"):
            validator = probe.headers.get("Last-Modified")
        if not validator or total < 2 * 1024**2:
            return False
    workers = min(workers, 4, total // (1024 * 1024))
    TRANSFER_MODE, TRANSFER_WORKERS = "aria2c", workers
    token = "/" + secrets.token_hex(24)
    meter = TransferMeter(total)
    failed = []
    slots = threading.BoundedSemaphore(workers)
    # The hash binds resume metadata to this stream without storing a signed URL.
    fingerprint = hashlib.sha256(f"{target.path}\n{validator}\n{total}".encode()).hexdigest()
    partial = Path("parallel.part")
    control = Path("parallel.part.aria2")
    identity = Path("parallel.id")
    if any(p.is_symlink() for p in (partial, control, identity)):
        raise BlockedConnection()
    resume = (control.is_file() and partial.is_file() and identity.is_file()
              and identity.read_text() == fingerprint and partial.stat().st_size <= total)
    if not resume:
        partial.unlink(missing_ok=True)
        control.unlink(missing_ok=True)
        identity.write_text(fingerprint)

    class Reader(BaseHTTPRequestHandler):
        timeout = 15
        def log_message(self, *args):
            pass

        def do_GET(self):
            if self.path != token or self.headers.get("Host") != authority:
                self.send_error(404)
                return
            value = self.headers.get("Range")
            part = re.fullmatch(r"bytes=([0-9]{1,20})-([0-9]{0,20})", value or "")
            if value is not None and not part:
                self.send_error(416)
                return
            start = int(part[1]) if part else 0
            end = int(part[2]) if part and part[2] else total - 1
            if not 0 <= start <= end < total:
                self.send_error(416)
                return
            expected = f"bytes {start}-{end}/{total}"
            try:
                with slots, read_range(start, end, validator) as response:
                    if (response.status != 206 or response.headers.get("Content-Range") != expected
                            or response.headers.get("Content-Encoding", "identity") != "identity"
                            or validator not in (response.headers.get("ETag"), response.headers.get("Last-Modified"))):
                        self.send_error(502)
                        return
                    self.send_response(206 if part else 200)
                    self.send_header("Accept-Ranges", "bytes")
                    self.send_header("Content-Length", str(end - start + 1))
                    if part:
                        self.send_header("Content-Range", expected)
                    self.end_headers()
                    offset = start
                    while offset <= end:
                        if select.select([self.connection], [], [], 0)[0] and not self.connection.recv(1, socket.MSG_PEEK):
                            break
                        data = response.read(min(65536, end - offset + 1))
                        if not data:
                            break
                        try:
                            self.wfile.write(data)
                        except (BrokenPipeError, ConnectionResetError):
                            # aria2 closes the original connection when a sibling owns the next piece.
                            break
                        meter.record(offset, offset + len(data))
                        offset += len(data)
            except Exception as error:
                failed.append(error)
                self.close_connection = True

    class FileServer(socketserver.ThreadingTCPServer):
        daemon_threads = False
        clients = threading.BoundedSemaphore(workers * 2)

        def process_request(self, request, client_address):
            if not self.clients.acquire(blocking=False):
                self.shutdown_request(request)
                return
            try:
                super().process_request(request, client_address)
            except BaseException:
                self.clients.release()
                raise

        def process_request_thread(self, request, client_address):
            try:
                super().process_request_thread(request, client_address)
            finally:
                self.clients.release()

        def handle_error(self, request, client_address):
            pass

    try:
        endpoint = FileServer(("127.0.0.1", 0), Reader)
    except OSError:
        return False
    with endpoint as server:
        authority = f"127.0.0.1:{server.server_address[1]}"
        cmd = [executable, "--no-conf", "--input-file=-", "--out=" + partial.name,
               "--file-allocation=none", "--auto-file-renaming=false", "--auto-save-interval=1",
               "--enable-http-keep-alive=false", "--max-tries=2", "--retry-wait=1",
               "--disable-ipv6=true", "--min-split-size=1M", "--piece-length=1M",
               f"--split={workers}", f"--max-connection-per-server={workers}",
               f"--timeout={min(600, timeout + 10)}", f"--stop-with-process={os.getpid()}",
               "--enable-rpc=false", "--follow-metalink=false", "--follow-torrent=false",
               "--quiet=true"]
        env = {"LD_LIBRARY_PATH": os.environ.get("LEVIA_ARIA_LIB", ""), "PATH": "/system/bin"}
        thread = threading.Thread(target=server.serve_forever, args=(0.05,), daemon=True)
        thread.start()
        try:
            with subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                                  stderr=subprocess.DEVNULL, env=env) as child:
                try:
                    child.communicate(f"http://{authority}{token}\n  out={partial.name}\n".encode(), timeout=3500)
                except BaseException:
                    child.kill()
                    raise
                result = child.returncode
        except OSError:
            return False
        finally:
            server.shutdown()
            thread.join()
    if result != 0 or control.exists() or not partial.is_file() or partial.stat().st_size != total:
        if failed:
            raise failed[0]
        return False
    partial.replace("raw.mp4")
    identity.unlink(missing_ok=True)
    return True


def preview_cover(downloader, info):
    # Keep thumbnail URLs inside the guarded extractor. No external image loader.
    from yt_dlp.networking import Request
    url = info.get("thumbnail")
    if not isinstance(url, str):
        return
    try:
        if url.startswith("//"):
            url = "https:" + url
        parsed = urlsplit(url)
        if not (parsed.hostname or "").endswith((".hdslb.com", ".ytimg.com", ".twimg.com")):
            return
        if parsed.scheme not in ("https", "http") or parsed.port not in (None, 443):
            return
        req = Request(parsed._replace(scheme="https").geturl(), extensions={"timeout": 5})
        with downloader.urlopen(req) as response:
            if not response.headers.get("Content-Type", "").lower().startswith("image/"):
                return
            data = response.read(2 * 1024 * 1024 + 1)
            if len(data) <= 2 * 1024 * 1024 and data.startswith((b"\xff\xd8\xff", b"\x89PNG", b"RIFF", b"GIF8")):
                with open("poster.img", "xb") as out:
                    out.write(data)
    except Exception:
        # Missing or inaccessible artwork must not invalidate the media.
        return


def acquire(downloader, info, evidence, args):
    global TRANSFER_MODE, TRANSFER_WORKERS
    if info.get("entries") is not None:
        emit("error", "SELECTION")
        return 1
    with route_lock:
        print("LEVIA_SELECT:" + json.dumps(safe_media(info, evidence), ensure_ascii=True), flush=True)
        ids = json.loads(sys.stdin.readline(1024))
    if isinstance(ids, dict):
        if not save_subtitle(downloader, info, ids.get("subtitle")):
            emit("error", "SUBTITLE")
            return 1
        ids = ids.get("streams")
    if not isinstance(ids, list) or not 1 <= len(ids) <= 2 or len(set(ids)) != len(ids):
        emit("error", "SELECTION")
        return 1
    root = Path.cwd().resolve()
    for i, selected in enumerate(ids):
        matches = [f for f in info.get("formats") or [info] if f.get("format_id") == selected]
        if len(matches) != 1 or not re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}", selected):
            emit("error", "SELECTION")
            return 1
        stream = dict(info, **matches[0])
        if (stream.get("protocol") not in ALLOWED_PROTOCOLS or stream.get("has_drm")
                or not re.fullmatch("[a-z0-9]{1,12}", str(stream.get("ext", "")))):
            emit("error", "UNSUPPORTED")
            return 1
        folder = root / f"stream-{i}-{selected}"
        folder.mkdir(exist_ok=True)
        if folder.is_symlink() or folder.resolve().parent != root:
            raise BlockedConnection()
        emit("transfer", stream["protocol"])
        os.chdir(folder)
        try:
            if getattr(args, "douyin", False):
                TRANSFER_MODE = "http"
                dy_transfer(downloader, stream, args.limit_rate)
            elif not parallel_file(downloader, stream, args.aria2c, transfer_policy(args), args.socket_timeout):
                fragments = stream["protocol"] in ("http_dash_segments", "m3u8_native")
                TRANSFER_MODE = "fragments" if fragments else "http"
                TRANSFER_WORKERS = transfer_policy(args) if fragments else 1
                downloader.process_info(stream)
        finally:
            os.chdir(root)
    emit("downloaded", True)
    return 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("wheel")
    parser.add_argument("ejs")
    parser.add_argument("js_runtime")
    parser.add_argument("action", choices=("smoke", "version", "resolve", "download", "acquire"))
    parser.add_argument("format_id", nargs="?")
    sites = parser.add_mutually_exclusive_group()
    sites.add_argument("--douyin", action="store_true")
    sites.add_argument("--bili-cookie", action="store_true")
    parser.add_argument("--web", action="store_true")
    parser.add_argument("--auto-quality", action="store_true")
    parser.add_argument("--browser", action="store_true")
    parser.add_argument("--browser-pinned", action="store_true")
    parser.add_argument("--title", action="store_true")
    parser.add_argument("--thumbnail", action="store_true")
    parser.add_argument("--trace", action="store_true")
    parser.add_argument("--preview", action="store_true")
    parser.add_argument("--index", type=int)
    parser.add_argument("--offset", type=int, default=0)
    parser.add_argument("--media-id")
    parser.add_argument("--limit-rate", type=int)
    parser.add_argument("--socket-timeout", type=int, default=20)
    parser.add_argument("--concurrent-fragments", type=int, choices=range(1, 9))
    parser.add_argument("--aria2c")
    args = parser.parse_args()
    sys.path[:0] = [args.wheel] + ([args.ejs] if args.ejs != "-" else [])
    from yt_dlp.version import __version__
    if args.action == "smoke":
        import yt_dlp_ejs
        if not all(module.__file__.startswith(args.wheel + os.sep)
                   for module in (sys.modules["yt_dlp"], yt_dlp_ejs)):
            raise RuntimeError("Unexpected engine origin")
        configure_engine()
        install_bili_page_fallback()
        capture_x_media()
    if args.action in ("version", "smoke"):
        emit("version", __version__)
        return 0

    global TRACE_VERSION, DY_TRACE
    DY_TRACE = args.douyin
    if args.trace:
        TRACE_VERSION = __version__
        TRACE_SETTINGS.update(python=sys.hexversion, openssl=ssl.OPENSSL_VERSION_NUMBER,
                              socket_timeout_s=args.socket_timeout, rate_limit=args.limit_rate or 0)
    url = sys.stdin.readline(8194).rstrip("\n")
    protect_network()
    cookie = sys.stdin.readline(16386).rstrip("\n") if args.douyin else ""
    bili_cookie = sys.stdin.readline(16386).rstrip("\n") if args.bili_cookie else ""
    if args.bili_cookie and not re.fullmatch(r"SESSDATA=[!-:<-~]{1,16375}", bili_cookie):
        raise BlockedConnection("COOKIE_INVALID")
    engine = configure_engine(args.douyin, cookie, bili_cookie)
    install_bili_page_fallback()
    evidence = capture_x_media()
    workspace = Path.cwd()
    options = {
        "logger": EngineLog(),
        "noprogress": True,
        "socket_timeout": args.socket_timeout,
        "ratelimit": args.limit_rate,
        "concurrent_fragment_downloads": transfer_policy(args),
        "retries": 1,
        "fragment_retries": 1,
        "continuedl": True,
        "fixup": "never",
        "ffmpeg_location": str(workspace / "disabled"),
        "cachedir": False,
        "no_color": True,
        "load_info_filename": None,
        "enable_file_urls": False,
        "noplaylist": False,
        "playlist_items": f"{args.offset + 1}:{args.offset + 51}",
        "extract_flat": "in_playlist" if args.action in ("resolve", "acquire") and args.index is None else False,
        "ignoreerrors": False,
        "allow_unplayable_formats": False,
        "remote_components": [],
        "js_runtimes": {},
        "outtmpl": "raw.%(ext)s",
    }
    if args.douyin:
        if args.web and not cookie:
            # Request the mobile public share layout for both preview and acquisition.
            options["http_headers"] = {"User-Agent": "Levia/0.2.0 (Mobile)"}
        options.update(retries=0, fragment_retries=0, extractor_retries=0, file_access_retries=0,
                       continuedl=False, noplaylist=True, skip_unavailable_fragments=False)
    if args.js_runtime != "-":
        name, path = args.js_runtime.split(":", 1)
        options["js_runtimes"] = {name: {"path": path}}

    if args.index is not None:
        options["playlist_items"] = str(args.index)
    if args.action == "download":
        options["format"] = args.format_id
        options["progress_hooks"] = [progress]
    if args.action == "acquire":
        # Keep metadata separate from the best format. Levia selects from the sorted formats
        # after extraction, then uses the same session and in-memory headers for each stream.
        options["format"] = lambda ctx: [{}]
        options["progress_hooks"] = [progress]
    with engine(options) as downloader:
        if args.bili_cookie:
            downloader.bili_nav = bili_validate_session(downloader)
        if args.thumbnail and args.douyin:
            import base64
            with downloader.urlopen(url) as response:
                data = response.read(4194305)
                if len(data) > 4194304:
                    raise BlockedConnection("UNSUPPORTED")
                emit("thumbnail", base64.b64encode(data).decode("ascii"))
                return 0
        if args.douyin:
            info = dy_extract(downloader, url, args)
            if args.action == "resolve":
                emit("media", safe_media(info, evidence))
                return 0
            if args.index is not None:
                entries = info.get("entries") or []
                if not 1 <= args.index <= len(entries):
                    raise BlockedConnection("SELECTION")
                info = entries[args.index - 1]
        else:
            info = downloader.extract_info(remote_url(url), download=False)
            downloader.bili_nav = None
            downloader.bili_session = None
        if info is None:
            emit("error", "UNAVAILABLE")
            return 1
        if args.index is not None and info.get("entries") is not None:
            entries = [row for row in info["entries"] if row is not None]
            if len(entries) != 1:
                emit("error", "SELECTION")
                return 1
            info = entries[0]
        if args.action == "acquire" and args.preview and info.get("entries") is not None:
            if info.get("extractor_key") not in {"Twitter", "YoutubeTab", "YoutubePlaylist", "Youtube", "BiliBili",
                                                 "BilibiliCollectionList", "BilibiliPlaylist", "BilibiliSeriesList",
                                                 "BiliBiliBangumi", "BiliBiliBangumiSeason"}:
                emit("error", "UNSUPPORTED")
                return 1
            print("LEVIA_SELECT:" + json.dumps(safe_media(info, evidence), ensure_ascii=True), flush=True)
            sys.stdin.readline(512)
            emit("error", "SELECTION")
            return 1
        if args.action == "acquire":
            if ROUTE_PIPE and not args.douyin and info.get("entries") is None:
                preview_cover(downloader, info)
            return acquire(downloader, info, evidence, args)
        if args.action == "resolve":
            if info.get("entries") is not None:
                extractor = info.get("extractor_key") or ""
                supported = extractor in {"Twitter", "YoutubeTab", "YoutubePlaylist", "Youtube", "BiliBili",
                                          "BilibiliCollectionList", "BilibiliPlaylist", "BilibiliSeriesList", "BiliBiliBangumi", "BiliBiliBangumiSeason"}
                if not supported:
                    emit("error", "UNSUPPORTED")
                    return 1
            emit("media", safe_media(info, evidence))
            return 0
        if info.get("entries") is not None or str(info.get("id")) != args.media_id:
            emit("error", "SELECTION")
            return 1
        if (info.get("protocol") not in ALLOWED_PROTOCOLS or info.get("has_drm")
                or info.get("format_id") != args.format_id
                or not str(info.get("ext", "")).isalnum()):
            emit("error", "UNSUPPORTED")
            return 1
        downloader.process_info(info)
        emit("downloaded", True)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except BlockedConnection as blocked:
        if blocked.detail:
            emit("detail", blocked.detail)
        emit("error", blocked.code)
    except (ImportError, FileNotFoundError, AttributeError):
        emit("error", "COMPONENT_UNAVAILABLE")
    except Exception as error:
        # Only stable error classes cross the process boundary.
        from yt_dlp.networking.exceptions import HTTPError
        code = "UNAVAILABLE"
        for chain in error_chain(error):
            if "--douyin" in sys.argv and isinstance(chain, HTTPError) and chain.status in (401, 403, 410):
                code = {401: "COOKIE_INVALID" if getattr(request_context, "authenticated", False) else "UNAVAILABLE", 403: "DENIED", 410: "DELETED"}[chain.status]
                break
            if isinstance(chain, HTTPError) and chain.status == 567:
                code = "NETWORK"
                break
            if isinstance(chain, BlockedConnection):
                code = chain.code
                if chain.detail:
                    emit("detail", chain.detail)
                break
            if isinstance(chain, ssl.SSLError):
                code = "TLS"
                emit("detail", tls_reason(chain))
                break
            if isinstance(chain, (socket.gaierror, ConnectionError, TimeoutError)):
                code = "NETWORK"
                if isinstance(chain, socket.gaierror):
                    emit("detail", "DNS_FAILURE")
                elif isinstance(chain, TimeoutError):
                    emit("detail", "CONNECT_TIMEOUT")
                elif isinstance(chain, ConnectionRefusedError):
                    emit("detail", "CONNECTION_REFUSED")
        emit("error", code)
    sys.exit(1)
