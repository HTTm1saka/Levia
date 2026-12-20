# SPDX-License-Identifier: GPL-3.0-only
import sys
import socket
import urllib.request
from contextlib import ExitStack
import unittest
from pathlib import Path
from unittest.mock import patch

root = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(root / "shared/src/main/engine"),
                str(root / ".raven-dev/python/yt_dlp-2026.12.12-py3-none-any.whl")]
import raven_engine
from yt_dlp.extractor.twitter import TwitterIE


class EngineTests(unittest.TestCase):
    def test_douyin_short_link_and_destination_limits(self):
        canonical = "https://www.douyin.com/note/123"
        self.assertEqual(canonical, raven_engine.dy_canonical("https://www.iesdouyin.com/share/slides/123/?a=b"))
        for bad in ["https://www.douyin.com/user/123", "https://www.douyin.com/live/123",
                    "https://www.douyin.com.example.org/video/123", "http://douyin.com/video/123",
                    "https://127.0.0.1/video/123", "https://u@www.douyin.com/video/123"]:
            with self.assertRaises(raven_engine.BlockedConnection):
                raven_engine.dy_canonical(bad)

    def test_douyin_encoded_page_keeps_original_positions(self):
        from urllib.parse import quote
        import json
        source = "https://a.douyinpic.com/photo"
        obj = {"aweme_id": "123", "images": [None, {"url_list": [source + "?expires=1"]},
               {"video": {"play_addr": {"url_list": [source], "has_watermark": False}}}]}
        html = '<script id="RENDER_DATA">' + quote(json.dumps({"detail": obj})) + '</script>'
        with self.assertRaises(raven_engine.BlockedConnection):
            raven_engine.dy_detail(html, "456")
        canonical = "https://www.douyin.com/note/123"
        parsed = raven_engine.dy_work(raven_engine.dy_detail(html, "123"), canonical)
        entries = raven_engine.safe_media(parsed, {})["entries"]
        self.assertEqual([1, 2, 3], [row["position"] for row in entries])
        self.assertFalse(entries[0]["formats"])
        self.assertEqual("CLEAN", entries[2]["formats"][0]["watermark"])
        obj["images"][1]["url_list"] = [source + "?expires=2"]
        self.assertEqual(entries[1]["id"], raven_engine.dy_work(obj, canonical)["entries"][1]["id"])
        obj["images"][1]["url_list"] = [source + "-other"]
        self.assertNotEqual(entries[1]["id"], raven_engine.dy_work(obj, canonical)["entries"][1]["id"])

    def test_douyin_anonymous_first_and_cookie_isolation(self):
        from yt_dlp import YoutubeDL
        from yt_dlp.networking import Request
        from yt_dlp.networking._urllib import RedirectHandler
        from unittest.mock import Mock
        original = RedirectHandler.redirect_request
        work = "https://www.douyin.com/video/123"
        other = "https://a.douyinpic.com/image"
        with patch.object(YoutubeDL, "urlopen") as send:
            for cookie in ("", "sample=sentinel"):
                with raven_engine.configure_engine(True, cookie)({"quiet": True}) as client:
                    client.urlopen(work)
                    self.assertEqual(cookie, send.call_args.args[0].headers.get("Cookie", ""))
                    client.urlopen(Request(other, headers={"Cookie": "sample=sentinel"}))
                    self.assertNotIn("Cookie", send.call_args.args[0].headers)
                    client.urlopen("https://www.douyin.com/other")
                    self.assertNotIn("Cookie", send.call_args.args[0].headers)
                    with self.assertRaises(raven_engine.BlockedConnection):
                        client.urlopen("https://www.douyin.com.example.org/video/123")
                request = urllib.request.Request(work, headers={"Cookie": "sample=sentinel"})
                with self.assertRaises(raven_engine.BlockedConnection):
                    RedirectHandler.redirect_request(Mock(), request, None, 302, "Found", {}, "http://127.0.0.1/")
                request._dy_hops = 5
                with self.assertRaises(raven_engine.BlockedConnection):
                    RedirectHandler.redirect_request(Mock(), request, None, 302, "Found", {}, work)
                RedirectHandler.redirect_request = original

    def test_douyin_no_transfer_retry(self):
        from unittest.mock import Mock
        client = Mock()
        client.urlopen.side_effect = TimeoutError
        with self.assertRaises(TimeoutError):
            raven_engine.dy_transfer(client, {"url": "https://a.douyinpic.com/test"}, None)
        self.assertEqual(1, client.urlopen.call_count)

    def test_subtitle_selection_and_validation(self):
        import os
        import tempfile
        from unittest.mock import Mock
        info = {"subtitles": {"en": [{"ext": "vtt", "data": "WEBVTT\n\n00:00:00.000 --> 00:00:01.000\nHello"}]},
                "automatic_captions": {"zh-Hans": [{"ext": "srt", "url": "https://example.org/sub?token=secret"}]}}
        tracks = raven_engine.safe_media(info, {})["subtitles"]
        self.assertEqual(2, len(tracks))
        self.assertNotIn("secret", str(tracks))
        self.assertTrue(tracks[1]["automatic"])
        self.assertEqual([], raven_engine.safe_media({}, {})["subtitles"])
        with tempfile.TemporaryDirectory() as work:
            old = os.getcwd()
            try:
                os.chdir(work)
                self.assertTrue(raven_engine.save_subtitle(None, info, tracks[0]))
                self.assertTrue(Path("subtitle.vtt").read_bytes().startswith(b"WEBVTT"))
                with patch.object(raven_engine, "remote_url", wraps=raven_engine.remote_url) as check:
                    from io import BytesIO
                    client = Mock()
                    client.urlopen.return_value = BytesIO(b"1\n00:00:00,000 --> 00:00:01,000\nHello")
                    self.assertTrue(raven_engine.save_subtitle(client, info, tracks[1]))
                    check.assert_called_once()
                    client.urlopen.return_value = BytesIO(b"<html>Access denied</html>")
                    self.assertFalse(raven_engine.save_subtitle(client, info, tracks[1]))
                self.assertFalse(raven_engine.save_subtitle(None, info, {"language": "../"}))
            finally:
                os.chdir(old)

    def test_akamai_requires_exact_bili_stream_even_after_redirect(self):
        from yt_dlp.networking import Request
        host = raven_engine.BILI_AKAMAI
        url = f"https://{host}/clip?token=private"
        self.assertEqual(dict(raven_engine.bili_mirrors({"dash": {"video": [{"baseUrl": url}]}})), {url: []})
        self.assertFalse(raven_engine.bili_cdn(url.replace(host, "other.akamaized.net")))
        self.assertFalse(raven_engine.bili_cdn(url.replace(host, host + ".invalid")))
        self.assertFalse(raven_engine.bili_cdn(url.replace("https:", "http:")))
        def check(request):
            raven_engine.remote_url(request.url)
            self.assertTrue(raven_engine.site_host(host))
            self.assertEqual(raven_engine.proxy_endpoint(host), ("127.0.0.1", 7890))
            raven_engine.remote_url(request.url + "2")
            self.assertFalse(raven_engine.site_host(host))
            self.assertRaises(raven_engine.BlockedConnection, raven_engine.proxy_endpoint, host)
        with patch.object(raven_engine, "ROUTE_PIPE", True), patch.object(
                raven_engine, "system_route", return_value="loopback 127.0.0.1 7890"):
            raven_engine.remote_url(url)
            self.assertRaises(raven_engine.BlockedConnection, raven_engine.proxy_endpoint, host)
            raven_engine.bili_open(Request(url), [], check)
            self.assertFalse(raven_engine.site_host(host))

    def test_connect_success_followed_by_tls_eof(self):
        import http.client
        import threading
        import ssl
        import json
        from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
        from yt_dlp.networking._urllib import HTTPHandler

        class ClosingTunnel(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_CONNECT(self):
                self.send_response_only(200, "OK")
                self.end_headers()
                self.rfile.read(5)
                self.connection.shutdown(socket.SHUT_WR)

        events = []
        with ExitStack() as scope:
            server = scope.enter_context(ThreadingHTTPServer(("127.0.0.1", 0), ClosingTunnel))
            threading.Thread(target=server.serve_forever, daemon=True).start()
            scope.callback(server.shutdown)
            scope.enter_context(patch.object(raven_engine, "TRACE_VERSION", "2025.11.12"))
            scope.enter_context(patch.object(raven_engine, "emit", lambda kind, row: events.append(json.dumps(row))))
            scope.enter_context(patch.object(raven_engine.request_context, "last", None, create=True))
            for obj, key in [(HTTPHandler, "do_open"), (http.client.HTTPConnection, "request"),
                             (http.client.HTTPConnection, "_tunnel"), (ssl.SSLContext, "wrap_socket")]:
                scope.enter_context(patch.object(obj, key, getattr(obj, key)))
            raven_engine.install_trace(HTTPHandler)
            url = "https://api.bilibili.com/x/web-interface/nav?token=secret"
            raven_engine.remote_url(url)
            req = urllib.request.Request(url, headers={"Cookie": "secret", "Authorization": "secret"})
            raven_engine.start_trace(req)
            req.set_proxy("%s:%d" % server.server_address, "http")
            with self.assertRaises(urllib.error.URLError):
                HTTPHandler(context=ssl.create_default_context()).https_open(
                    self.with_timeout(req))
            raven_engine.annotate("html_no_playinfo")
            row = json.loads(events[-1])
            self.assertEqual(row["metrics"]["connect_http"], 200)
            self.assertIn("tls_ms", row["metrics"])
            self.assertIn("sni_match", row["facts"])
            self.assertIn("html_no_playinfo", row["facts"])
            self.assertNotIn("cert_verified", row["facts"])
            self.assertFalse(row["sent"])
            self.assertEqual(row["reason"], "TLS_EOF")
            self.assertNotIn("secret", str(events))

    @staticmethod
    def with_timeout(request):
        request.timeout = 3
        return request

    def test_tls_details_from_wrapped_download_errors(self):
        import ssl
        from yt_dlp.utils import DownloadError
        for failure, tag in ((ssl.SSLError(1, "private"), "TLS_ERROR"),
                             (ssl.SSLEOFError(8, "private"), "TLS_EOF"),
                             (ssl.SSLCertVerificationError(1, "private"), "CERTIFICATE_INVALID")):
            wrapped = urllib.error.URLError(failure)
            error = DownloadError("private", (type(wrapped), wrapped, None))
            self.assertEqual(raven_engine.trace_reason(error), tag)

    def test_bili_page_fallback_with_bundled_extractor(self):
        import io
        import ssl
        import json
        from yt_dlp import YoutubeDL
        from yt_dlp.networking import Response
        from yt_dlp.networking.exceptions import SSLError, CertificateVerifyError, HTTPError
        from yt_dlp.extractor.bilibili import BiliBiliIE
        from yt_dlp.utils import ExtractorError
        url = "https://www.bilibili.com/video/BV1234567890"
        media = "https://a.bilivideo.com/clip.m4s"
        state = {"videoData": {"bvid": "BV1234567890", "title": "fixture", "aid": 42, "cid": 7,
                               "pages": [{"cid": 7, "page": 1}]}}
        payload = {"code": 0, "data": {"dash": {"video": [
            {"baseUrl": media, "mimeType": "video/mp4", "id": 80, "codecs": "avc1"}]}}}
        calls = []

        def send(request):
            calls.append(request.url.split("?")[0])
            if request.url == url:
                html = f"window.__INITIAL_STATE__={json.dumps(state)};window.__playinfo__={json.dumps(payload)};"
                return Response(io.BytesIO(html.encode()), url, {}, status=200)
            if mode == "cert":
                raise CertificateVerifyError(cause=ssl.SSLCertVerificationError(1, "private"))
            if mode == "403":
                raise HTTPError(Response(io.BytesIO(), request.url, {}, status=403))
            raise SSLError(cause=ssl.SSLEOFError(8, "private"))

        with ExitStack() as scope:
            for key in ("_download_webpage_handle", "_download_json", "_download_playinfo"):
                scope.enter_context(patch.object(BiliBiliIE, key, getattr(BiliBiliIE, key)))
            raven_engine.install_bili_page_fallback()
            dl = scope.enter_context(YoutubeDL({"quiet": True, "logger": raven_engine.EngineLog()}))
            scope.enter_context(patch.object(dl, "urlopen", send))
            mode = "eof"
            ie = BiliBiliIE(dl)
            self.assertEqual(ie._real_extract(url)["formats"][0]["url"], media)
            self.assertTrue(any(path.endswith("/nav") for path in calls))
            for mode in ("cert", "403"):
                with self.assertRaises(ExtractorError):
                    ie._real_extract(url)
            mode = "eof"
            state["videoData"]["pages"].append({"cid": 8, "page": 2})
            self.assertEqual(len(list(ie._real_extract(url)["entries"])), 2)
            state["videoData"]["pages"].pop()
            payload["data"]["is_preview"] = 1
            calls.clear()
            with self.assertRaises(ExtractorError) as error:
                ie._real_extract(url)
            self.assertEqual(raven_engine.trace_reason(error.exception), "TLS_EOF")
            self.assertEqual(sum(path.endswith("/nav") for path in calls), 2)

    def test_page_rejects_wrong_part_and_protected_sources(self):
        state = {"videoData": {"bvid": "BV1", "cid": 7}}
        stream = {"base_url": "https://a.bilivideo.com/clip"}
        data = {"dash": {"video": [stream]}}
        def check(video_id="BV1", cid=7):
            return raven_engine.page_playback(state, {"code": 0, "data": data}, video_id, cid)
        self.assertIs(check(), data)
        self.assertIsNone(check(cid=8))
        self.assertIsNone(check(video_id="BV2"))
        for invalid in ({"base_url": "https://127.0.0.1/x"}, {"has_drm": True}, {"ContentProtection": ["x"]}):
            with patch.dict(stream, invalid):
                self.assertIsNone(check())
        with patch.dict(state["videoData"], is_upower_exclusive=True):
            self.assertIsNone(check())

    def test_bili_mirror_scope(self):
        v = "https://first.bilivideo.com/video"
        a = "https://first.bilivideo.com/audio"
        other = "https://other.bilivideo.com/stream?sig=test"
        bad = ["https://a.bilivideo.com.invalid/v", "https://127.0.0.1/v",
               "http://a.bilivideo.com/v", "https://x@a.bilivideo.com/v",
               "https://a.bilivideo.com:5000/v", None]
        info = {"dash": {"video": [{"baseUrl": v, "backupUrl": bad + [v, other, other]}],
                         "audio": [{"base_url": a, "backup_url": bad}]}}
        self.assertEqual(dict(raven_engine.bili_mirrors(info)), {v: [other], a: []})
        self.assertEqual(dict(raven_engine.bili_mirrors({"durl": [
            {"url": v, "backup_url": [other, a, a + "2"]}]})), {v: [other, a]})

    def test_bili_blocked_media_port_keeps_same_stream_backups(self):
        from yt_dlp.networking import Request
        from unittest.mock import Mock
        primary = "https://edge.bilivideo.com:4483/v.m4s?token=secret"
        alt = "https://backup.bilivideo.com/v.m4s?sig=test"
        bad = ["https://127.0.0.1/x", "https://edge.bilivideo.com:4483/x", "http://backup.bilivideo.com/v"]
        info = {"dash": {"video": [{"baseUrl": primary, "backupUrl": bad + [alt]}],
                         "audio": [{"base_url": primary + "2", "backup_url": bad}]}}
        mirrors = dict(raven_engine.bili_mirrors(info))
        self.assertEqual(mirrors, {primary: [alt], primary + "2": []})
        self.assertRaises(raven_engine.BlockedConnection, raven_engine.remote_url, primary)
        events = []
        send = Mock(return_value="ok")
        with patch.object(raven_engine, "TRACE_VERSION", "2025.11.12"), patch.object(
                raven_engine, "emit", lambda _, row: events.append(row)):
            result = raven_engine.bili_open(Request(primary, headers={"Cookie": "secret"}), mirrors[primary], send)
            self.assertEqual(result, "ok")
            with self.assertRaises(raven_engine.BlockedConnection):
                raven_engine.bili_open(Request(primary + "2"), [], send)
        send.assert_called_once()
        sent = send.call_args.args[0]
        self.assertEqual(sent.url, alt)
        self.assertEqual(dict(sent.headers), {"Range": "bytes=0-"})
        self.assertFalse(events[0]["sent"])
        self.assertIn("media_port_blocked", events[0]["facts"])
        self.assertIn("cdn_next", events[0]["facts"])
        self.assertIn("cdn_exhausted", events[1]["facts"])
        self.assertNotIn("secret", str(events))

    def test_bili_non_public_dns_tries_only_valid_backup(self):
        from yt_dlp.networking import Request
        from unittest.mock import Mock
        req = Request("https://first.bilivideo.com/v.m4s")
        alt = "https://second.bilivideo.com/v.m4s"
        wrapped = OSError()
        wrapped.__cause__ = raven_engine.NonPublicAddress()
        send = Mock(side_effect=[wrapped, "ok"])
        self.assertEqual(raven_engine.bili_open(req, ["https://127.0.0.1/v", alt], send), "ok")
        self.assertEqual(send.call_args.args[0].url, alt)
        for reason in ("VPN_ROUTE", "SYSTEM_PROXY", "PRIVATE_NETWORK"):
            send = Mock(side_effect=raven_engine.BlockedConnection(reason))
            with self.assertRaises(raven_engine.BlockedConnection):
                raven_engine.bili_open(req, [alt], send)
            send.assert_called_once()

    def test_bili_567(self):
        import io
        from unittest.mock import Mock
        from yt_dlp.networking import Request, Response
        from yt_dlp.networking.exceptions import HTTPError
        url = "https://first.bilivideo.com/video"
        alt = "https://other.bilivideo.com/video"
        request = Request(url, headers={"Range": "bytes=123-", "Cookie": "secret",
                                       "Authorization": "secret", "Referer": "https://www.bilibili.com/"})
        def failure(status):
            return HTTPError(Response(io.BytesIO(), url, {}, status=status))
        send = Mock(side_effect=[failure(567), "ok"])
        self.assertEqual(raven_engine.bili_open(request, [alt], send), "ok")
        retry = send.call_args.args[0]
        self.assertEqual(retry.url, alt)
        self.assertEqual(dict(retry.headers), {"Referer": "https://www.bilibili.com/", "Range": "bytes=123-"})
        self.assertEqual(request.url, url)
        initial = Request(url + ".m4s?signature=synthetic")
        ranged = Mock(side_effect=[failure(567), "ok"])
        self.assertEqual(raven_engine.bili_open(initial, [alt], ranged), "ok")
        self.assertEqual([call.args[0].headers["Range"] for call in ranged.call_args_list],
                         ["bytes=0-", "bytes=0-"])
        self.assertNotIn("Range", initial.headers)
        first_party = "https://cdn.bilivideo.com/audio.m4s?sig=test"
        third_party = Request("https://" + raven_engine.BILI_AKAMAI + "/audio.m4s", headers={"Cookie": "secret"})
        chosen = raven_engine.bili_open(third_party, [first_party], lambda req: req)
        self.assertEqual(chosen.url, first_party)
        self.assertNotIn("Cookie", chosen.headers)
        self.assertEqual(chosen.headers["Range"], "bytes=0-")
        refused = Mock(side_effect=failure(403))
        with self.assertRaises(HTTPError):
            raven_engine.bili_open(third_party, [first_party], refused)
        self.assertEqual(refused.call_count, 1)
        initial.headers["Range"] = "bytes=1024-"
        raven_engine.bili_open(initial, [], lambda req: self.assertEqual(req.headers["Range"], "bytes=1024-"))
        for status, count in ((403, 1), (429, 1), (567, 2)):
            send = Mock(side_effect=failure(status))
            with self.assertRaises(HTTPError):
                raven_engine.bili_open(request, [alt], send)
            self.assertEqual(send.call_count, count)

    def test_transfer_policy_and_range_fallback(self):
        from types import SimpleNamespace
        args = SimpleNamespace(limit_rate=None, concurrent_fragments=None, action="acquire")
        self.assertEqual(raven_engine.transfer_policy(args), 4)
        args.concurrent_fragments = 2
        self.assertEqual(raven_engine.transfer_policy(args), 2)
        args.limit_rate = 102400
        self.assertEqual(raven_engine.transfer_policy(args), 1)
        args.limit_rate, args.concurrent_fragments, args.action = None, None, "download"
        self.assertEqual(raven_engine.transfer_policy(args), 1)
        info = dict(url="https://video.twimg.com/owned.mp4", protocol="https", ext="mp4")
        for change in (dict(filesize=1000), dict(protocol="m3u8_native"), dict(is_live=True),
                       dict(url="https://video.twimg.com.evil.example/clip.mp4"), dict(ext="webm")):
            self.assertFalse(raven_engine.parallel_file(None, dict(info, **change), "unused", 4, 10))
        self.assertFalse(raven_engine.parallel_file(None, info, "unused", 1, 10))
        from unittest.mock import MagicMock
        for status, content_range in ((200, ""), (206, "bytes 0-1/8388608"), (206, "bytes 0-0/8388608")):
            opener = MagicMock()
            probe = opener.urlopen.return_value
            probe.status = status
            probe.headers = {"Content-Range": content_range}
            probe.read.return_value = b"x"
            with patch("subprocess.Popen") as launch:
                self.assertFalse(raven_engine.parallel_file(opener, info, "unused", 4, 10))
                launch.assert_not_called()
        raven_engine.TRANSFER_MODE = "extract"

    def test_progress_counts_non_overlapping_bytes_only(self):
        with patch.object(raven_engine, "progress") as report, patch("time.monotonic", side_effect=[0, .05, .20, .5]):
            meter = raven_engine.TransferMeter(1000)
            meter.record(200, 400)
            meter.record(0, 300)
            meter.record(100, 150)
            self.assertEqual(report.call_args.args[0]["downloaded_bytes"], 400)
            self.assertEqual(report.call_args.args[0]["speed"], 800)

    def test_acquire_reuses_extraction_for_selected_audio_and_video(self):
        import contextlib
        import io
        import tempfile
        import threading
        from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
        from types import SimpleNamespace
        from yt_dlp import YoutubeDL
        requests = []
        bodies = {"/a": b"own audio bytes" * 512, "/v": b"own video bytes" * 512}

        class Listener(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                requests.append(self.path)
                body = bodies[self.path]
                self.send_response(200)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

        with ThreadingHTTPServer(("127.0.0.1", 0), Listener) as server, tempfile.TemporaryDirectory() as folder:
            origin = "http://127.0.0.1:%d" % server.server_port
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                args = SimpleNamespace(action="acquire", concurrent_fragments=None, limit_rate=None,
                                       aria2c=None, socket_timeout=5)
                settings = {"quiet": True, "noprogress": True, "outtmpl": "raw.%(ext)s", "proxy": "",
                            "format": lambda ctx: [{}], "fixup": "never", "cachedir": False}
                source = {"id": "owned", "title": "fixture", "formats": [
                    {"format_id": "a", "url": origin + "/a", "ext": "m4a", "vcodec": "none", "acodec": "aac"},
                    {"format_id": "v", "url": origin + "/v", "ext": "mp4", "vcodec": "h264", "acodec": "none"}]}
                with contextlib.chdir(folder), YoutubeDL(settings) as downloader:
                    item = downloader.process_video_result(source, download=False)
                    with patch.object(sys, "stdin", io.StringIO('["v","a"]\n')), contextlib.redirect_stdout(io.StringIO()):
                        self.assertEqual(raven_engine.acquire(downloader, item, {}, args), 0)
                    self.assertEqual(requests, ["/v", "/a"])
                    self.assertEqual(Path("stream-0-v/raw.mp4").read_bytes(), bodies["/v"])
                    self.assertEqual(Path("stream-1-a/raw.m4a").read_bytes(), bodies["/a"])
            finally:
                server.shutdown()
                raven_engine.TRANSFER_MODE = "extract"

    def test_network_policy(self):
        for address in ("127.0.0.1", "10.0.0.1", "::1", "::ffff:192.168.1.1", "169.254.1.1", "198.18.0.1"):
            self.assertFalse(raven_engine.public_ip(address))
        for url in ("ftp://example.org", "file:///C:/example", "https://user@example.org"):
            self.assertRaises(raven_engine.BlockedConnection, raven_engine.remote_url, url)

    def test_tunnel_scope(self):
        self.assertTrue(raven_engine.site_host("api.x.com"))
        for host in ("x.com.example.org", "198.18.0.1", "localhost", "notx.com"):
            self.assertFalse(raven_engine.site_host(host))
        self.assertFalse(raven_engine.tunnel_route("192.168.0.1"))
        self.assertFalse(raven_engine.tunnel_route("127.0.0.1"))

    def test_android_virtual_address_requires_live_route_and_authorized_origin(self):
        fake = "198.18.2.5"
        def lookup(host, port):
            return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", (fake, port))]
        with ExitStack() as scope:
            scope.enter_context(patch.object(raven_engine, "ROUTE_PIPE", True))
            provider = scope.enter_context(patch.object(raven_engine, "system_route", return_value="vpn"))
            scope.enter_context(patch.object(urllib.request, "getproxies", return_value={}))
            scope.enter_context(patch.object(socket, "getaddrinfo", lookup))
            scope.enter_context(patch.object(socket.socket, "connect", lambda sock, addr: None))
            scope.enter_context(patch.object(socket.socket, "connect_ex", lambda sock, addr: 0))
            raven_engine.protect_network()
            raven_engine.remote_url("https://video.twimg.com/a")
            self.assertEqual(socket.getaddrinfo("video.twimg.com", 443), lookup("", 443))
            with socket.socket() as sock:
                sock.connect((fake, 443))
                provider.return_value = "deny"
                self.assertRaises(raven_engine.BlockedConnection, sock.connect, (fake, 443))
                provider.return_value = "vpn"
                for ip in ("127.0.0.1", "192.168.1.3", "169.254.169.254", "198.18.2.4"):
                    self.assertRaises(raven_engine.BlockedConnection, sock.connect_ex, (ip, 443))
                self.assertRaises(raven_engine.BlockedConnection, sock.connect, (fake, 80))
                for origin in ("http://video.twimg.com/a", "https://twimg.com.example.org/", "https://198.18.2.5/"):
                    raven_engine.remote_url(origin)
                    self.assertRaises(raven_engine.BlockedConnection, socket.getaddrinfo, urllib.parse.urlsplit(origin).hostname, 443)
                    self.assertRaises(raven_engine.BlockedConnection, sock.connect, (fake, 443))

    def test_android_system_proxy_is_not_a_general_loopback_exception(self):
        from yt_dlp.networking._urllib import ProxyHandler, RedirectHandler
        with ExitStack() as scope:
            scope.enter_context(patch.object(raven_engine, "ROUTE_PIPE", True))
            provider = scope.enter_context(patch.object(raven_engine, "system_route", return_value="loopback 127.0.0.1 7890"))
            scope.enter_context(patch.object(ProxyHandler, "proxy_open", ProxyHandler.proxy_open))
            scope.enter_context(patch.object(RedirectHandler, "redirect_request", RedirectHandler.redirect_request))
            scope.enter_context(patch.object(urllib.request, "getproxies", return_value={}))
            scope.enter_context(patch.object(socket, "getaddrinfo", socket.getaddrinfo))
            scope.enter_context(patch.object(socket.socket, "connect", lambda sock, addr: None))
            scope.enter_context(patch.object(socket.socket, "connect_ex", lambda sock, addr: 0))
            for module in ("yt_dlp.YoutubeDL", "yt_dlp.downloader.hls", "yt_dlp.downloader.dash"):
                obj = raven_engine.importlib.import_module(module)
                if hasattr(obj, "get_suitable_downloader"):
                    scope.enter_context(patch.object(obj, "get_suitable_downloader", obj.get_suitable_downloader))
            raven_engine.protect_network()
            raven_engine.configure_engine()
            handler = ProxyHandler({})
            request = urllib.request.Request("https://api.x.com/a")
            handler.proxy_open(request)
            self.assertEqual(request.host, "127.0.0.1:7890")
            self.assertEqual(request._tunnel_host, "api.x.com")
            with socket.socket() as sock:
                sock.connect(("127.0.0.1", 7890))
                self.assertRaises(raven_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7891))
                provider.return_value = "direct"
                self.assertRaises(raven_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7890))
                provider.return_value = "loopback 127.0.0.1 7890"
                provider.return_value = "loopback 127.42.18.7 7890"
                self.assertRaises(raven_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7890))
                request = urllib.request.Request("https://video.twimg.com/sample")
                handler.proxy_open(request)
                self.assertEqual(request.host, "127.42.18.7:7890")
                self.assertEqual(request._tunnel_host, "video.twimg.com")
                sock.connect(("127.42.18.7", 7890))
                self.assertRaises(raven_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7890))
                for url in ("https://127.0.0.1/", "https://api.x.com.example.org/", "http://api.x.com/", "https://x.com:80/"):
                    self.assertRaises(raven_engine.BlockedConnection, handler.proxy_open, urllib.request.Request(url))
            raven_engine.remote_url("https://example.org/")

    def test_proxy_reply_requires_literal_ipv4_loopback_and_valid_port(self):
        with patch.object(raven_engine, "ROUTE_PIPE", True), patch.object(raven_engine, "system_route") as route:
            for reply in ("loopback 7890", "loopback 10.0.0.1 7890", "loopback 127.1 7890",
                          "loopback 127.42.18.7 0", "loopback 127.42.18.7 65536", "loopback localhost 80",
                          "loopback 127.01.2.3 80", "loopback 127.1.2.3 80 extra", "loopback 8.8.8.8 80"):
                route.return_value = reply
                with self.assertRaises(raven_engine.BlockedConnection) as failure:
                    raven_engine.proxy_endpoint("x.com")
                self.assertEqual(failure.exception.detail, "PROXY_INVALID_REPLY")

    def test_bili_short_domains_and_redirects(self):
        for domain in ("bili2233.cn", "b23.tv"):
            self.assertTrue(raven_engine.site_host(domain))
            self.assertFalse(raven_engine.site_host(domain + ".example.org"))
            self.assertFalse(raven_engine.site_host("fake." + domain))
            source = "https://" + domain + "/AbC123"
            target = "https://www.bilibili.com/video/BVabc/?p=2"
            self.assertEqual(raven_engine.bili_redirect(source, target.replace("www.", "m.")), target)
            for blocked in ("https://bilibili.com.evil.org/video/BV1", "https://space.bilibili.com/123",
                            "https://u:p@www.bilibili.com/video/BV1", "https://127.0.0.1/", "file:///private"):
                self.assertRaises(raven_engine.BlockedConnection, raven_engine.bili_redirect, source, blocked)

    def test_trace_redirects_http_failures_and_secrets(self):
        # Test-only transport sends all requests to an owned HTTP listener. No external traffic.
        from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
        import threading
        import http.client
        from yt_dlp.networking._urllib import HTTPHandler, ProxyHandler, RedirectHandler

        class Listener(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                if self.path.startswith("/AbC"):
                    self.send_response(302)
                    self.send_header("Location", "https://m.bilibili.com/video/BVsecret/?signature=secret")
                elif self.path.startswith("/blocked"):
                    self.send_response(302)
                    self.send_header("Location", "https://blocked.example.org/private/secret")
                else:
                    self.send_response(429)
                self.send_header("Content-Length", "0")
                self.end_headers()

        class LocalHandler(HTTPHandler):
            handler_order = 101

            def https_open(self, req):
                def connect(*args, **kwargs):
                    return http.client.HTTPConnection(*server.server_address, timeout=3)
                return self.do_open(connect, req)

        events = []
        with ExitStack() as scope:
            server = scope.enter_context(ThreadingHTTPServer(("127.0.0.1", 0), Listener))
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            scope.callback(server.shutdown)
            scope.enter_context(patch.object(raven_engine, "TRACE_VERSION", "2026.12.12"))
            scope.enter_context(patch.object(raven_engine, "ROUTE_PIPE", True))
            scope.enter_context(patch.object(raven_engine, "emit", lambda kind, row: events.append(row)))
            scope.enter_context(patch.object(raven_engine, "system_route", side_effect=lambda q: "yes" if q == "vpn" else "direct"))
            for obj, key in [(HTTPHandler, "do_open"), (http.client.HTTPConnection, "request"),
                             (http.client.HTTPConnection, "_tunnel"), (raven_engine.ssl.SSLContext, "wrap_socket"),
                             (ProxyHandler, "proxy_open"), (RedirectHandler, "redirect_request")]:
                scope.enter_context(patch.object(obj, key, getattr(obj, key)))
            for module in ("yt_dlp.YoutubeDL", "yt_dlp.downloader.hls", "yt_dlp.downloader.dash"):
                obj = raven_engine.importlib.import_module(module)
                if hasattr(obj, "get_suitable_downloader"):
                    scope.enter_context(patch.object(obj, "get_suitable_downloader", obj.get_suitable_downloader))
            raven_engine.configure_engine()
            opener = urllib.request.build_opener(ProxyHandler({}), RedirectHandler(), LocalHandler())
            first = urllib.request.Request("https://bili2233.cn/AbC?token=secret#secret",
                                           headers={"Authorization": "Bearer secret", "Cookie": "secret"})
            with self.assertRaises(urllib.error.HTTPError) as failure:
                opener.open(first, timeout=3)
            failure.exception.close()
            self.assertEqual(failure.exception.code, 429)
            self.assertEqual([row["status"] for row in events], [302, 429])
            self.assertEqual(events[1]["parent"], events[0]["number"])
            self.assertEqual(events[1]["address"], "https://www.bilibili.com:443/video/_")
            self.assertTrue(all(row["sent"] for row in events))
            self.assertRaises(raven_engine.BlockedConnection, opener.open, "https://b23.tv/blocked")
            self.assertEqual(events[-1]["reason"], "BILI_REDIRECT_BLOCKED")
            self.assertEqual(events[-1]["parent"], events[-2]["number"])
            self.assertFalse(events[-1]["sent"])
            self.assertIsNone(events[-1]["status"])
            with patch.object(raven_engine, "system_route", return_value="loopback 127.0.0.1 7890"):
                self.assertRaises(raven_engine.BlockedConnection, opener.open, "https://untrusted.example.org/secret")
            self.assertEqual(events[-1]["reason"], "PROXY_TARGET_NOT_ALLOWED")
            self.assertFalse(events[-1]["sent"])
            self.assertNotIn("secret", str(events))
            self.assertEqual(raven_engine.trace_reason(urllib.error.URLError(TimeoutError("secret"))), "TIMEOUT")
            self.assertEqual(raven_engine.safe_address("https://user:secret@example.org/id%0Asecret?x=secret"),
                             "https://example.org:443/_")
            self.assertEqual(raven_engine.safe_address("https://127.0.0.1/"), "-")
            raven_engine.remote_url("https://example.org/")

    def test_extracts_x_type_by_media_id(self):
        status = {"extended_entities": {"media": [
            {"id_str": "123", "type": "animated_gif"},
            {"id_str": "124", "type": "video"},
            {"id_str": "125", "type": "photo"},
        ]}}
        with patch.object(TwitterIE, "_extract_status", return_value=status):
            evidence = raven_engine.capture_x_media()
            TwitterIE()._extract_status("100")
            self.assertEqual(evidence, {"123": "animated_gif", "124": "video"})
            result = raven_engine.safe_media({"id": "100", "entries": [
                {"id": "124"}, {"id": "123"}, {"id": "126"}]}, evidence)
            self.assertEqual([item["x_type"] for item in result["entries"]], ["video", "animated_gif", None])


if __name__ == "__main__":
    unittest.main()
