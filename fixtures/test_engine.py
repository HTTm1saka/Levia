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
import levia_engine
from yt_dlp.extractor.twitter import TwitterIE


class EngineTests(unittest.TestCase):
    def test_browser_playback_validates_identity_and_fails_closed(self):
        import io
        from types import SimpleNamespace
        engine = levia_engine
        url = "https://www.douyin.com/video/321"
        args = SimpleNamespace(browser=True, action="resolve")
        client = SimpleNamespace(dy_has_cookie=False)
        src = "https://www.iesdouyin.com/aweme/v1/playwm/?video_id=sample123&ratio=720p&line=0"
        data = dict(src=src, width=320, height=240, duration=4000, originalMs=1000, uri="sample123")

        def resolve(row, html=""):
            with patch.object(sys, "stdin", io.StringIO(engine.json.dumps(row))), patch.object(sys, "stdout", io.StringIO()):
                return engine.dy_web_video(client, html, "321", url, args)

        with patch.object(engine, "dy_probe", return_value=((320, 240), {"dy_audio_ms": 1000})) as probe:
            item = resolve(data)
            self.assertEqual("CLEAN", item["formats"][0]["watermark"])
            self.assertIn("aweme.snssdk.com/aweme/v1/play/", probe.call_args.args[1])
            self.assertNotIn("snssdk", str(engine.safe_media(item, {})))
            direct = dict(data, src="https://a.douyinvod.com/clip?token=sentinel", duration=1000)
            self.assertEqual("BROWSER", resolve(direct)["formats"][0]["watermark"])
            self.assertNotIn("sentinel", str(engine.safe_media(resolve(direct), {})))
            for bad in (None, dict(data, uri="other1234"), dict(data, width=720),
                        dict(data, src=src + "&signature=sentinel"), dict(direct, duration=3000),
                        dict(direct, src="https://localhost/clip"), dict(direct, src="blob:https://a.douyinvod.com/clip"),
                        dict(direct, src=direct["src"] + "&wm=1")):
                with self.assertRaises(engine.BlockedConnection):
                    resolve(bad)

    def test_browser_skips_clean_restricted_and_authenticated_media(self):
        from types import SimpleNamespace
        args = SimpleNamespace(browser=True, action="resolve")
        client = SimpleNamespace(dy_has_cookie=False)
        def resolve(video):
            detail = {"aweme_id": "321", "video": video}
            html = "<script>window._ROUTER_DATA=" + levia_engine.json.dumps(detail) + "</script>"
            return levia_engine.dy_web_video(client, html, "321", "https://www.douyin.com/video/321", args)
        with patch.object(levia_engine, "dy_browser_format", return_value=None) as browser:
            addr = {"url_list": ["https://a.douyinvod.com/clip"], "has_watermark": False}
            resolve({"play_addr": addr})
            with self.assertRaises(levia_engine.BlockedConnection):
                resolve({"play_addr": addr, "is_drm": True})
            client.dy_has_cookie = True
            addr["has_watermark"] = True
            resolve({"play_addr": addr})
            browser.assert_not_called()
            client.dy_has_cookie = False
            self.assertEqual("MARKED", resolve({"play_addr": addr})["formats"][0]["watermark"])
            browser.assert_called_once()

    def test_douyin_proxy_is_scoped_to_validated_target(self):
        with patch.object(levia_engine, "ROUTE_PIPE", True), patch.object(
                levia_engine, "system_route", return_value="loopback 127.0.0.1 7890"):
            for host in ("v.douyin.com", "www.douyin.com", "www.iesdouyin.com", "a.douyinvod.com"):
                levia_engine.dy_route("https://" + host + "/")
                self.assertEqual(levia_engine.proxy_endpoint(host), ("127.0.0.1", 7890))
                self.assertRaises(levia_engine.BlockedConnection, levia_engine.proxy_endpoint, "other.example.org")
                levia_engine.remote_url("https://" + host + "/")
                self.assertRaises(levia_engine.BlockedConnection, levia_engine.proxy_endpoint, host)
            for url in ("http://www.douyin.com/", "https://www.douyin.com.fake.org/", "https://127.0.0.1/"):
                self.assertRaises(levia_engine.BlockedConnection, levia_engine.dy_route, url)

    def test_douyin_trace_excludes_addresses_and_auth(self):
        req = urllib.request.Request("https://www.douyin.com/video/123?token=sentinel",
                                     headers={"Cookie": "sentinel", "Authorization": "sentinel"})
        with patch.object(levia_engine, "TRACE_VERSION", "2026.12.12"), patch.object(
                levia_engine, "DY_TRACE", True), patch.object(levia_engine, "emit") as emit:
            levia_engine.start_trace(req)
            levia_engine.finish_trace(status=403)
            row = emit.call_args.args[1]
            self.assertEqual(row["status"], 403)
            self.assertEqual(row["address"], "-")
            self.assertNotIn("sentinel", str(row))
            self.assertNotIn("has_cookie", row["facts"])
            self.assertNotIn("has_auth", row["facts"])

    def test_douyin_share_video_and_error_details(self):
        import io
        from types import SimpleNamespace
        from unittest.mock import Mock
        work = "https://www.douyin.com/video/123"
        args = SimpleNamespace(web=True, title=False)
        for use_cookie in (True, False):
            client = Mock(dy_has_cookie=use_cookie)
            client.urlopen.return_value = io.BytesIO(
                b'<script>window._ROUTER_DATA = {"loaderData":{"aweme_id":"123","video":'
                b'{"play_addr":{"uri":"clip","url_list":["https://a.douyinvod.com/clip"]}}}};</script>')
            with patch.object(levia_engine, "emit"):
                info = levia_engine.dy_extract(client, work, args)
            client.urlopen.assert_called_once_with(work if use_cookie else "https://www.iesdouyin.com/share/video/123/")
            self.assertEqual(info["canonical"], work)
            self.assertEqual(len(info["formats"]), 1)
        for html, reason in [("<html></html>", "DY_DATA_MISSING"),
                             ('<script type="application/json">{}</script>', "DY_WORK_MISSING")]:
            with self.assertRaises(levia_engine.BlockedConnection) as failed:
                levia_engine.dy_detail(html, "123")
            self.assertEqual(failed.exception.detail, reason)
        with self.assertRaises(levia_engine.BlockedConnection) as failed:
            levia_engine.dy_work({"video": {}}, work)
        self.assertEqual(failed.exception.detail, "DY_NO_HTTPS_MEDIA")

    def test_douyin_video_redirect_requires_safe_https(self):
        source = "https://aweme.snssdk.com/aweme/v1/playwm/"
        for host in ("v3-default.zjcdn.com", "v5-dy-ov-experiment.zjcdn.com", "v3-dy.douyincdn.com", "a.douyinvod.com"):
            location = host + "/clip?token=sentinel"
            self.assertEqual(levia_engine.dy_redirect(source, "http://" + location), "https://" + location)
            self.assertEqual(levia_engine.dy_redirect(source, "https://" + location), "https://" + location)
        for url, detail in [("https://v3-default.zjcdn.com.example.org/v", "DY_CDN_HOST_BLOCKED"),
                            ("https://127.0.0.1/x", "DY_CDN_HOST_BLOCKED"),
                            ("http://unknown.example.org/v", "DY_HTTPS_REQUIRED"),
                            ("https://v3-default.zjcdn.com:8443/v", "DY_PORT_BLOCKED")]:
            with self.assertRaises(levia_engine.BlockedConnection) as failed:
                levia_engine.dy_redirect(source, url)
            self.assertEqual(failed.exception.detail, detail)
        for url in ("http://user@v3-default.zjcdn.com/x", "http://a.douyinvod.com:80/x"):
            self.assertRaises(levia_engine.BlockedConnection, levia_engine.dy_redirect, source, url)
        self.assertRaises(levia_engine.BlockedConnection, levia_engine.dy_redirect,
                          "https://v.douyin.com/x/", "https://v3-default.zjcdn.com/v")

    def test_douyin_cdn_and_rendition_dimensions(self):
        cdn = "https://v5-dy-ov-experiment.zjcdn.com/clip"
        levia_engine.dy_url(cdn)
        for invalid in (cdn.replace("https:", "http:"), cdn.replace("v5-dy-", "other-"),
                        cdn.replace(".com/", ".com.example.org/")):
            self.assertRaises(levia_engine.BlockedConnection, levia_engine.dy_url, invalid)
        self.assertRaises(levia_engine.BlockedConnection, levia_engine.dy_url, cdn, True)
        video = {"width": 1080, "height": 1920, "play_addr": {"url_list": [cdn]}}
        self.assertIsNone(levia_engine.dy_video(video)[0]["height"])
        video["play_addr"].update(width=720, height=1280)
        self.assertEqual(levia_engine.dy_video(video)[0]["height"], 1280)

    def test_douyin_short_link_and_destination_limits(self):
        canonical = "https://www.douyin.com/note/123"
        self.assertEqual(canonical, levia_engine.dy_canonical("https://www.iesdouyin.com/share/slides/123/?a=b"))
        for bad in ["https://www.douyin.com/user/123", "https://www.douyin.com/live/123",
                    "https://www.douyin.com.example.org/video/123", "http://douyin.com/video/123",
                    "https://127.0.0.1/video/123", "https://u@www.douyin.com/video/123"]:
            with self.assertRaises(levia_engine.BlockedConnection):
                levia_engine.dy_canonical(bad)

    def test_douyin_picture_prefers_same_object_on_standard_cdn(self):
        first = "https://p5-ex-zone-sign.douyinpic.com/album/key~tplv-dy-shrink:1440:1981.webp"
        preferred = "https://p11-sign.douyinpic.com/album/key~tplv-dy-aweme-images:q75.webp?s=1"
        urls = [first, preferred.replace("/key", "/other"), preferred.replace("https:", "http:"),
                preferred.replace(".com/", ".com.example.org/")]
        self.assertEqual(first, levia_engine.dy_picture_source({"url_list": urls}))
        self.assertEqual(preferred, levia_engine.dy_picture_source({"urlList": urls + [preferred]}))
        self.assertEqual(first, levia_engine.dy_source({"url_list": urls + [preferred]}))

    def test_douyin_slides_and_original_image_selection(self):
        import io
        import json
        from types import SimpleNamespace
        from unittest.mock import Mock
        canonical = "https://www.douyin.com/note/123"
        note = "https://www.iesdouyin.com/share/note/123/"
        cdn = "https://a.douyinpic.com/"
        rows = [
            {"originImage": {"urlList": [cdn + "original"]}, "displayImage": {"urlList": [cdn + "display"]},
             "thumbnailImage": {"urlList": [cdn + "thumb"]}},
            {"display_image": {"url_list": ["https://example.org/blocked"]}, "url_list": [cdn + "second"]},
            {"displayImage": {"urlList": 123}, "thumbnail": {"url_list": [cdn + "small"]}},
            {"displayImage": {"urlList": [cdn + "fourth"]}},
        ]
        detail = {"awemeId": "123", "imagePostInfo": {"images": rows}}
        page = {"itemId": "123", "videoInfoRes": {"item_list": [detail]}}
        router = {"loaderData": {"note_(id)/page": page}}
        body = ("<script>window._ROUTER_DATA = " + json.dumps(router) + ";</script>").encode()
        for cookie in (False, True):
            client = Mock(dy_has_cookie=cookie)
            client.urlopen.return_value = io.BytesIO(body)
            with patch.object(levia_engine, "emit"):
                info = levia_engine.dy_extract(client, canonical, SimpleNamespace(web=False, title=False))
            client.urlopen.assert_called_once_with(canonical if cookie else note)
            self.assertEqual(canonical, info["canonical"])
            entries = info["entries"]
            self.assertEqual(cdn + "thumb", entries[0]["preview"])
            self.assertEqual([cdn + "original", cdn + "second", None, cdn + "fourth"],
                             [r["formats"][0]["url"] if r["formats"] else None for r in entries])

    def test_douyin_encoded_page_keeps_original_positions(self):
        from urllib.parse import quote
        import json
        source = "https://a.douyinpic.com/photo"
        obj = {"aweme_id": "123", "images": [None, {"url_list": [source + "?expires=1"]},
               {"video": {"play_addr": {"url_list": [source], "has_watermark": False}}}]}
        html = '<script id="RENDER_DATA">' + quote(json.dumps({"detail": obj})) + '</script>'
        with self.assertRaises(levia_engine.BlockedConnection):
            levia_engine.dy_detail(html, "456")
        canonical = "https://www.douyin.com/note/123"
        parsed = levia_engine.dy_work(levia_engine.dy_detail(html, "123"), canonical)
        entries = levia_engine.safe_media(parsed, {})["entries"]
        self.assertEqual([1, 2, 3], [row["position"] for row in entries])
        self.assertFalse(entries[0]["formats"])
        self.assertEqual("CLEAN", entries[2]["formats"][0]["watermark"])
        obj["images"][1]["url_list"] = [source + "?expires=2"]
        self.assertEqual(entries[1]["id"], levia_engine.dy_work(obj, canonical)["entries"][1]["id"])
        obj["images"][1]["url_list"] = [source + "-other"]
        self.assertNotEqual(entries[1]["id"], levia_engine.dy_work(obj, canonical)["entries"][1]["id"])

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
                with levia_engine.configure_engine(True, cookie)({"quiet": True}) as client:
                    client.urlopen(work)
                    self.assertEqual(cookie, send.call_args.args[0].headers.get("Cookie", ""))
                    client.urlopen(Request(other, headers={"Cookie": "sample=sentinel"}))
                    self.assertNotIn("Cookie", send.call_args.args[0].headers)
                    client.urlopen("https://www.douyin.com/other")
                    self.assertNotIn("Cookie", send.call_args.args[0].headers)
                    with self.assertRaises(levia_engine.BlockedConnection):
                        client.urlopen("https://www.douyin.com.example.org/video/123")
                request = urllib.request.Request(work, headers={"Cookie": "sample=sentinel"})
                with self.assertRaises(levia_engine.BlockedConnection):
                    RedirectHandler.redirect_request(Mock(), request, None, 302, "Found", {}, "http://127.0.0.1/")
                request._dy_hops = 5
                with self.assertRaises(levia_engine.BlockedConnection):
                    RedirectHandler.redirect_request(Mock(), request, None, 302, "Found", {}, work)
                RedirectHandler.redirect_request = original

    def test_douyin_two_hop_delivery(self):
        from yt_dlp.networking._urllib import ProxyHandler, RedirectHandler
        from unittest.mock import Mock
        player = "https://aweme.snssdk.com/aweme/v1/playwm/"
        key = "/video/tos/cn/bucket/123456789012345678901234/"
        first = "https://v3-default.zjcdn.com/sig1/expiry" + key
        last = "https://node.example.net/sig2/expiry" + key
        with ExitStack() as scope:
            for obj, name in [(RedirectHandler, "redirect_request"), (ProxyHandler, "proxy_open")]:
                scope.enter_context(patch.object(obj, name, getattr(obj, name)))
            scope.enter_context(patch.object(levia_engine, "TRANSFER_MODE", "http"))
            scope.enter_context(patch.object(levia_engine, "ROUTE_PIPE", True))
            route = scope.enter_context(patch.object(levia_engine, "system_route", return_value="direct"))
            levia_engine.configure_engine(True)
            def redirect(req, url):
                return RedirectHandler.redirect_request(Mock(), req, None, 302, "Found", {}, url)
            start = urllib.request.Request(player, headers={"Cookie": "sentinel", "Referer": "sentinel",
                                                           "Authorization": "sentinel"})
            middle = redirect(start, first)
            for invalid in [last.replace("1234", "0000"), last.replace("node.example.net", "127.0.0.1"),
                            last.replace("node.example.net", "node.local"), last.replace("https:", "http:"),
                            last.replace("node.example.net", "a@node.example.net"), last.replace(".net/", ".net:8443/")]:
                self.assertRaises(levia_engine.BlockedConnection, redirect, middle, invalid)
            self.assertRaises(levia_engine.BlockedConnection, redirect, start, last)
            self.assertRaises(levia_engine.BlockedConnection, redirect, urllib.request.Request(first), last)
            final = redirect(middle, last)
            ProxyHandler.proxy_open(Mock(), final)
            self.assertEqual(final.full_url, last)
            self.assertFalse(final.header_items())
            self.assertFalse(levia_engine.site_host("node.example.net"))
            route.return_value = "loopback 127.0.0.1 7890"
            self.assertRaises(levia_engine.BlockedConnection, ProxyHandler.proxy_open, Mock(), final)
            self.assertRaises(levia_engine.BlockedConnection, redirect, final, first)
            self.assertRaises(levia_engine.BlockedConnection, levia_engine.dy_route, last)

    def test_douyin_blocked_edge_report(self):
        with patch.object(levia_engine, "TRACE_VERSION", "2026.12.12"), patch.object(
                levia_engine, "DY_TRACE", True), patch.object(levia_engine, "emit") as emit:
            levia_engine.start_trace(None, "https://sentinel.example.net/private?signature=sentinel")
            levia_engine.finish_trace(levia_engine.BlockedConnection(detail="DY_EDGE_MISMATCH"))
            row = emit.call_args.args[1]
            self.assertEqual(row["address"], "https://example.net:443/_")
            self.assertNotIn("sentinel", str(row))
            self.assertNotIn("private", str(row))

    def test_douyin_public_playback_and_original(self):
        import io
        from types import SimpleNamespace
        from unittest.mock import Mock
        uri = "sample_video_123"
        original = "https://aweme.snssdk.com/aweme/v1/playwm/?video_id=" + uri + "&ratio=720p&line=0"
        addr = {"uri": uri, "url_list": [original]}
        video = {"play_addr": addr}
        label = "&logo_name=aweme_diversion_search"
        labeled = original.replace("&ratio", label + "&ratio")
        variants = levia_engine.dy_video({"play_addr": dict(addr, url_list=[labeled])}, True)
        self.assertEqual([("MARKED", labeled), ("CLEAN", original.replace("playwm", "play"))],
                         [(v["watermark"], v["url"]) for v in variants])
        for bad in (labeled + label, labeled + "&signature=sentinel", original + "&logo_name=other",
                    original + "&logo_name=", labeled.replace(uri, "different_video")):
            self.assertIsNone(levia_engine.dy_public_playback(addr, bad))
        for bad in (original + "&signature=sentinel", original + "&video_id=other",
                    original.replace(uri, "another_video"), original.replace("snssdk.com", "example.org"),
                    original.replace("https:", "http:"), original.replace("playwm", "download")):
            self.assertIsNone(levia_engine.dy_public_playback(addr, bad))
        self.assertEqual(1, len(levia_engine.dy_video({"play_addr": dict(addr, has_watermark=True)}, True)))
        self.assertFalse(levia_engine.dy_video(dict(video, is_drm=True), True))
        self.assertEqual(1, len(levia_engine.dy_video(video)))
        mirror = "https://a.douyinvod.com/video.mp4"
        signed = dict(addr, url_list=[original + "&signature=sentinel"])
        self.assertEqual(["MARKED"], [v["watermark"] for v in levia_engine.dy_video({"play_addr": signed}, True)])
        mirrors = dict(addr, url_list=[mirror, original + "&signature=sentinel", original])
        variants = levia_engine.dy_video({"play_addr": mirrors}, True)
        self.assertEqual(["UNKNOWN", "CLEAN"], [v["watermark"] for v in variants])
        self.assertEqual(original.replace("playwm", "play"), variants[1]["url"])
        work = "https://www.douyin.com/video/123"
        html = ('<script>window._ROUTER_DATA=' + levia_engine.json.dumps({"aweme_id":"123","video":video}) + '</script>').encode()
        client = Mock(dy_has_cookie=False)
        args = SimpleNamespace(action="resolve", web=True, title=False)
        with patch.object(levia_engine, "emit"):
            probe = io.BytesIO(b"1234ftypisom")
            probe.status = 206
            client.urlopen.side_effect = [io.BytesIO(html), probe, TimeoutError()]
            formats = levia_engine.dy_extract(client, work, args)["formats"]
            self.assertEqual(["MARKED", "CLEAN"], [row["watermark"] for row in formats])
            self.assertNotEqual(formats[0]["format_id"], formats[1]["format_id"])
            self.assertEqual(original, formats[0]["url"])
            self.assertEqual(original.replace("playwm", "play"), formats[1]["url"])
            self.assertEqual("bytes=0-65535", client.urlopen.call_args.args[0].headers["Range"])
            self.assertIn("ratio=1080p", client.urlopen.call_args.args[0].url)
            self.assertNotIn("snssdk", str(levia_engine.safe_media({"formats":formats}, {})))
            client.urlopen.side_effect = [io.BytesIO(html), TimeoutError(), TimeoutError()]
            self.assertEqual(formats[:1], levia_engine.dy_extract(client, work, args)["formats"])
            args.action = "acquire"
            client.urlopen.side_effect = [io.BytesIO(html)]
            refreshed = levia_engine.dy_extract(client, work, args)["formats"]
            self.assertEqual(formats, refreshed[:2])
            self.assertEqual(3, len(refreshed))
            self.assertEqual(3, len({f["format_id"] for f in refreshed}))
            args.auto_quality = True
            client.urlopen.side_effect = [io.BytesIO(html), TimeoutError(), TimeoutError()]
            self.assertEqual(formats[:1], levia_engine.dy_extract(client, work, args)["formats"])

    def test_douyin_audio_rate_from_samples_or_average(self):
        import struct
        def box(kind, body):
            return struct.pack(">I4s", len(body) + 8, kind) + body
        def track(count, fixed=0, average=0):
            mdhd = box(b"mdhd", bytes(12) + struct.pack(">II", 44100, 44100))
            hdlr = box(b"hdlr", bytes(8) + b"soun")
            rate = box(b"btrt", bytes(8) + struct.pack(">I", average))
            stsd = box(b"stsd", bytes(8) + box(b"mp4a", bytes(28) + rate))
            stsz = box(b"stsz", bytes(4) + struct.pack(">IIII", fixed, count, 7000, 9000))
            table = box(b"minf", box(b"stbl", stsd + stsz))
            return box(b"moov", box(b"trak", box(b"mdia", mdhd + hdlr + table)))
        self.assertEqual({"dy_audio_ms": 1000, "dy_audio_bps": 128000}, levia_engine.dy_audio_info(track(2)))
        self.assertEqual(96000, levia_engine.dy_audio_info(track(12, 1000))["dy_audio_bps"])
        self.assertEqual(64000, levia_engine.dy_audio_info(track(99999999, average=64000))["dy_audio_bps"])
        self.assertEqual({}, levia_engine.dy_audio_info(track(2)[:-1]))
        self.assertEqual({}, levia_engine.dy_audio_info(track(2).replace(b"mp4a", b"enca")))

    def test_douyin_actual_video_dimensions_and_duplicate_tiers(self):
        def box(kind, body):
            return (len(body) + 8).to_bytes(4, "big") + kind + body
        sample = box(b"avc1", bytes(24) + (1080).to_bytes(2, "big") + (1920).to_bytes(2, "big"))
        video = box(b"stsd", bytes(8) + sample)
        for kind in (b"stbl", b"minf", b"mdia", b"trak"):
            video = box(kind, video)
        data = box(b"ftyp", b"isom") + box(b"moov", box(b"trak", bytes(16)) + video)
        self.assertEqual((1080, 1920), levia_engine.dy_video_size(data))
        for truncated in (data[:-1], bytes(8), box(b"mdat", video)):
            self.assertIsNone(levia_engine.dy_video_size(truncated))
        formats = [dict(url="https://aweme.snssdk.com/aweme/v1/play/?ratio=720p",
                        public_playback=True, format_id="base")]
        levia_engine.dy_quality_candidates(formats, dict(width=2160, height=3840))
        self.assertEqual(len(formats), 4)
        with patch.object(levia_engine, "dy_probe", side_effect=[((720, 1280), {}), ((1080, 1920), {}),
                                                                ((1080, 1920), {}), ((None, None), {})]):
            levia_engine.dy_check_formats(None, formats)
        self.assertEqual([720, 1080], [f["width"] for f in formats])

    def test_douyin_no_transfer_retry(self):
        from unittest.mock import Mock
        client = Mock()
        client.urlopen.side_effect = TimeoutError
        with self.assertRaises(TimeoutError):
            levia_engine.dy_transfer(client, {"url": "https://a.douyinpic.com/test"}, None)
        self.assertEqual(1, client.urlopen.call_count)

    def test_subtitle_selection_and_validation(self):
        import os
        import tempfile
        from unittest.mock import Mock
        info = {"subtitles": {"en": [{"ext": "vtt", "data": "WEBVTT\n\n00:00:00.000 --> 00:00:01.000\nHello"}]},
                "automatic_captions": {"zh-Hans": [{"ext": "srt", "url": "https://example.org/sub?token=secret"}]}}
        tracks = levia_engine.safe_media(info, {})["subtitles"]
        self.assertEqual(2, len(tracks))
        self.assertNotIn("secret", str(tracks))
        self.assertTrue(tracks[1]["automatic"])
        self.assertEqual([], levia_engine.safe_media({}, {})["subtitles"])
        with tempfile.TemporaryDirectory() as work:
            old = os.getcwd()
            try:
                os.chdir(work)
                self.assertTrue(levia_engine.save_subtitle(None, info, tracks[0]))
                self.assertTrue(Path("subtitle.vtt").read_bytes().startswith(b"WEBVTT"))
                with patch.object(levia_engine, "remote_url", wraps=levia_engine.remote_url) as check:
                    from io import BytesIO
                    client = Mock()
                    client.urlopen.return_value = BytesIO(b"1\n00:00:00,000 --> 00:00:01,000\nHello")
                    self.assertTrue(levia_engine.save_subtitle(client, info, tracks[1]))
                    check.assert_called_once()
                    client.urlopen.return_value = BytesIO(b"<html>Access denied</html>")
                    self.assertFalse(levia_engine.save_subtitle(client, info, tracks[1]))
                self.assertFalse(levia_engine.save_subtitle(None, info, {"language": "../"}))
            finally:
                os.chdir(old)

    def test_akamai_requires_exact_bili_stream_even_after_redirect(self):
        from yt_dlp.networking import Request
        host = levia_engine.BILI_AKAMAI
        url = f"https://{host}/clip?token=private"
        self.assertEqual(dict(levia_engine.bili_mirrors({"dash": {"video": [{"baseUrl": url}]}})), {url: []})
        self.assertFalse(levia_engine.bili_cdn(url.replace(host, "other.akamaized.net")))
        self.assertFalse(levia_engine.bili_cdn(url.replace(host, host + ".invalid")))
        self.assertFalse(levia_engine.bili_cdn(url.replace("https:", "http:")))
        def check(request):
            levia_engine.remote_url(request.url)
            self.assertTrue(levia_engine.site_host(host))
            self.assertEqual(levia_engine.proxy_endpoint(host), ("127.0.0.1", 7890))
            levia_engine.remote_url(request.url + "2")
            self.assertFalse(levia_engine.site_host(host))
            self.assertRaises(levia_engine.BlockedConnection, levia_engine.proxy_endpoint, host)
        with patch.object(levia_engine, "ROUTE_PIPE", True), patch.object(
                levia_engine, "system_route", return_value="loopback 127.0.0.1 7890"):
            levia_engine.remote_url(url)
            self.assertRaises(levia_engine.BlockedConnection, levia_engine.proxy_endpoint, host)
            levia_engine.bili_open(Request(url), [], check)
            self.assertFalse(levia_engine.site_host(host))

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
            scope.enter_context(patch.object(levia_engine, "TRACE_VERSION", "2025.11.12"))
            scope.enter_context(patch.object(levia_engine, "emit", lambda kind, row: events.append(json.dumps(row))))
            scope.enter_context(patch.object(levia_engine.request_context, "last", None, create=True))
            for obj, key in [(HTTPHandler, "do_open"), (http.client.HTTPConnection, "request"),
                             (http.client.HTTPConnection, "_tunnel"), (ssl.SSLContext, "wrap_socket")]:
                scope.enter_context(patch.object(obj, key, getattr(obj, key)))
            levia_engine.install_trace(HTTPHandler)
            url = "https://api.bilibili.com/x/web-interface/nav?token=secret"
            levia_engine.remote_url(url)
            req = urllib.request.Request(url, headers={"Cookie": "secret", "Authorization": "secret"})
            levia_engine.start_trace(req)
            req.set_proxy("%s:%d" % server.server_address, "http")
            with self.assertRaises(urllib.error.URLError):
                HTTPHandler(context=ssl.create_default_context()).https_open(
                    self.with_timeout(req))
            levia_engine.annotate("html_no_playinfo")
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
            self.assertEqual(levia_engine.trace_reason(error), tag)

    def test_bili_cookie_scope_and_session_validation(self):
        import io
        from yt_dlp import YoutubeDL
        from yt_dlp.networking import Request
        from yt_dlp.networking._urllib import RedirectHandler
        from yt_dlp.extractor.bilibili import BiliBiliBangumiIE
        from unittest.mock import Mock
        session = "SESSDATA=synthetic"
        with ExitStack() as scope:
            for obj, key in [(RedirectHandler, "redirect_request"), (BiliBiliBangumiIE, "_search_json")]:
                scope.enter_context(patch.object(obj, key, getattr(obj, key)))
            send = scope.enter_context(patch.object(YoutubeDL, "urlopen"))
            client = scope.enter_context(levia_engine.configure_engine(bili_cookie=session)({"quiet": True}))
            send.return_value = io.BytesIO(b'{"code":-101,"data":{"isLogin":false}}')
            with self.assertRaises(levia_engine.BlockedConnection) as failure:
                levia_engine.bili_validate_session(client)
            self.assertEqual("COOKIE_INVALID", failure.exception.code)
            self.assertEqual(session, send.call_args.args[0].headers["Cookie"])
            client.bili_nav = {"code": 0}
            for endpoint in [levia_engine.BILI_PLAY, levia_engine.BILI_EPISODE]:
                req = Request(endpoint + "?cid=1")
                client.urlopen(req)
                self.assertNotIn("Cookie", req.headers)
                self.assertEqual(session, send.call_args.args[0].headers["Cookie"])
                self.assertIsNot(send.call_args.args[0].extensions["cookiejar"], client.cookiejar)
            for url in ["https://b23.tv/clip", "https://www.bilibili.com/video/BV1234567890",
                        "https://api.bilibili.com.invalid/x/player/wbi/playurl",
                        "https://api.bilibili.com/x/player/pagelist", "https://a.bilivideo.com/v.m4s",
                        "https://img.hdslb.com/poster", "http://api.bilibili.com/x/web-interface/nav",
                        "https://www.douyin.com/video/123"]:
                client.urlopen(Request(url, headers={"Cookie": session}))
                self.assertNotIn("Cookie", send.call_args.args[0].headers)
            redirect = RedirectHandler.redirect_request(Mock(), urllib.request.Request(
                levia_engine.BILI_PLAY, headers={"Cookie": session}), None, 302, "Found", {}, "https://example.org/")
            self.assertIsNone(redirect.get_header("Cookie"))

    def test_bili_highest_dash_request_keeps_only_returned_streams(self):
        from yt_dlp import YoutubeDL
        from yt_dlp.extractor.bilibili import BiliBiliIE
        from unittest.mock import Mock
        play = {"accept_quality": [127, 120, 80], "dash": {"video": [
            {"id": 80, "width": 1920, "height": 1080, "codecs": "avc1",
             "baseUrl": "https://a.bilivideo.com/clip.m4s", "mimeType": "video/mp4"}]}}
        with ExitStack() as scope:
            for key in ("_download_webpage_handle", "_download_json", "_download_playinfo"):
                scope.enter_context(patch.object(BiliBiliIE, key, getattr(BiliBiliIE, key)))
            levia_engine.install_bili_page_fallback()
            dl = scope.enter_context(YoutubeDL({"quiet": True, "logger": levia_engine.EngineLog()}))
            ie = BiliBiliIE(dl)
            ie._sign_wbi = lambda params, _: params
            ie._download_json = Mock(return_value={"code": 0, "data": play})
            data = ie._download_playinfo("BV1234567890", 7, query={"try_look": 1})
            query = ie._download_json.call_args.kwargs["query"]
            self.assertEqual([127, 1, 4048, 1, 7], [query[k] for k in ("qn", "fourk", "fnval", "try_look", "cid")])
            self.assertEqual([1080], [f["height"] for f in ie.extract_formats(data)])
            ie._download_playinfo("BV1234567890", 7, query={"qn": 64})
            self.assertEqual(64, ie._download_json.call_args.kwargs["query"]["qn"])
            dl.bili_nav = {"code": 0}
            ie._download_playinfo("BV1234567890", 7, query={"try_look": 1}, fatal=False)
            query = ie._download_json.call_args.kwargs["query"]
            self.assertNotIn("try_look", query)
            self.assertEqual(127, query["qn"])
            ie._download_json.return_value = {"code": -101}
            from yt_dlp.utils import ExtractorError
            with self.assertRaises(ExtractorError):
                ie._download_playinfo("BV1234567890", 7, query={"try_look": 1}, fatal=False)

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
            levia_engine.install_bili_page_fallback()
            dl = scope.enter_context(YoutubeDL({"quiet": True, "logger": levia_engine.EngineLog()}))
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
            self.assertEqual(levia_engine.trace_reason(error.exception), "TLS_EOF")
            self.assertEqual(sum(path.endswith("/nav") for path in calls), 2)

    def test_page_rejects_wrong_part_and_protected_sources(self):
        state = {"videoData": {"bvid": "BV1", "cid": 7}}
        stream = {"base_url": "https://a.bilivideo.com/clip"}
        data = {"dash": {"video": [stream]}}
        def check(video_id="BV1", cid=7):
            return levia_engine.page_playback(state, {"code": 0, "data": data}, video_id, cid)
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
        self.assertEqual(dict(levia_engine.bili_mirrors(info)), {v: [other], a: []})
        self.assertEqual(dict(levia_engine.bili_mirrors({"durl": [
            {"url": v, "backup_url": [other, a, a + "2"]}]})), {v: [other, a]})

    def test_bili_blocked_media_port_keeps_same_stream_backups(self):
        from yt_dlp.networking import Request
        from unittest.mock import Mock
        primary = "https://edge.bilivideo.com:4483/v.m4s?token=secret"
        alt = "https://backup.bilivideo.com/v.m4s?sig=test"
        bad = ["https://127.0.0.1/x", "https://edge.bilivideo.com:4483/x", "http://backup.bilivideo.com/v"]
        info = {"dash": {"video": [{"baseUrl": primary, "backupUrl": bad + [alt]}],
                         "audio": [{"base_url": primary + "2", "backup_url": bad}]}}
        mirrors = dict(levia_engine.bili_mirrors(info))
        self.assertEqual(mirrors, {primary: [alt], primary + "2": []})
        self.assertRaises(levia_engine.BlockedConnection, levia_engine.remote_url, primary)
        events = []
        send = Mock(return_value="ok")
        with patch.object(levia_engine, "TRACE_VERSION", "2025.11.12"), patch.object(
                levia_engine, "emit", lambda _, row: events.append(row)):
            result = levia_engine.bili_open(Request(primary, headers={"Cookie": "secret"}), mirrors[primary], send)
            self.assertEqual(result, "ok")
            with self.assertRaises(levia_engine.BlockedConnection):
                levia_engine.bili_open(Request(primary + "2"), [], send)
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
        wrapped.__cause__ = levia_engine.NonPublicAddress()
        send = Mock(side_effect=[wrapped, "ok"])
        self.assertEqual(levia_engine.bili_open(req, ["https://127.0.0.1/v", alt], send), "ok")
        self.assertEqual(send.call_args.args[0].url, alt)
        for reason in ("VPN_ROUTE", "SYSTEM_PROXY", "PRIVATE_NETWORK"):
            send = Mock(side_effect=levia_engine.BlockedConnection(reason))
            with self.assertRaises(levia_engine.BlockedConnection):
                levia_engine.bili_open(req, [alt], send)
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
        self.assertEqual(levia_engine.bili_open(request, [alt], send), "ok")
        retry = send.call_args.args[0]
        self.assertEqual(retry.url, alt)
        self.assertEqual(dict(retry.headers), {"Referer": "https://www.bilibili.com/", "Range": "bytes=123-"})
        self.assertEqual(request.url, url)
        initial = Request(url + ".m4s?signature=synthetic")
        ranged = Mock(side_effect=[failure(567), "ok"])
        self.assertEqual(levia_engine.bili_open(initial, [alt], ranged), "ok")
        self.assertEqual([call.args[0].headers["Range"] for call in ranged.call_args_list],
                         ["bytes=0-", "bytes=0-"])
        self.assertNotIn("Range", initial.headers)
        first_party = "https://cdn.bilivideo.com/audio.m4s?sig=test"
        third_party = Request("https://" + levia_engine.BILI_AKAMAI + "/audio.m4s", headers={"Cookie": "secret"})
        chosen = levia_engine.bili_open(third_party, [first_party], lambda req: req)
        self.assertEqual(chosen.url, first_party)
        self.assertNotIn("Cookie", chosen.headers)
        self.assertEqual(chosen.headers["Range"], "bytes=0-")
        refused = Mock(side_effect=failure(403))
        with self.assertRaises(HTTPError):
            levia_engine.bili_open(third_party, [first_party], refused)
        self.assertEqual(refused.call_count, 1)
        initial.headers["Range"] = "bytes=1024-"
        levia_engine.bili_open(initial, [], lambda req: self.assertEqual(req.headers["Range"], "bytes=1024-"))
        for status, count in ((403, 1), (429, 1), (567, 2)):
            send = Mock(side_effect=failure(status))
            with self.assertRaises(HTTPError):
                levia_engine.bili_open(request, [alt], send)
            self.assertEqual(send.call_count, count)

    def test_transfer_policy_and_range_fallback(self):
        from types import SimpleNamespace
        args = SimpleNamespace(limit_rate=None, concurrent_fragments=None, action="acquire")
        self.assertEqual(levia_engine.transfer_policy(args), 4)
        args.concurrent_fragments = 2
        self.assertEqual(levia_engine.transfer_policy(args), 2)
        args.limit_rate = 102400
        self.assertEqual(levia_engine.transfer_policy(args), 1)
        args.limit_rate, args.concurrent_fragments, args.action = None, None, "download"
        self.assertEqual(levia_engine.transfer_policy(args), 1)
        info = dict(url="https://video.twimg.com/owned.mp4", protocol="https", ext="mp4")
        for change in (dict(filesize=1000), dict(protocol="m3u8_native"), dict(is_live=True),
                       dict(url="https://video.twimg.com.evil.example/clip.mp4"), dict(ext="webm")):
            self.assertFalse(levia_engine.parallel_file(None, dict(info, **change), "unused", 4, 10))
        self.assertFalse(levia_engine.parallel_file(None, info, "unused", 1, 10))
        from unittest.mock import MagicMock
        for status, content_range in ((200, ""), (206, "bytes 0-1/8388608"), (206, "bytes 0-0/8388608")):
            opener = MagicMock()
            probe = opener.urlopen.return_value
            probe.status = status
            probe.headers = {"Content-Range": content_range}
            probe.read.return_value = b"x"
            with patch("subprocess.Popen") as launch:
                self.assertFalse(levia_engine.parallel_file(opener, info, "unused", 4, 10))
                launch.assert_not_called()
        levia_engine.TRANSFER_MODE = "extract"

    def test_progress_counts_non_overlapping_bytes_only(self):
        with patch.object(levia_engine, "progress") as report, patch("time.monotonic", side_effect=[0, .05, .20, .5]):
            meter = levia_engine.TransferMeter(1000)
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
                        self.assertEqual(levia_engine.acquire(downloader, item, {}, args), 0)
                    self.assertEqual(requests, ["/v", "/a"])
                    self.assertEqual(Path("stream-0-v/raw.mp4").read_bytes(), bodies["/v"])
                    self.assertEqual(Path("stream-1-a/raw.m4a").read_bytes(), bodies["/a"])
            finally:
                server.shutdown()
                levia_engine.TRANSFER_MODE = "extract"

    def test_network_policy(self):
        for address in ("127.0.0.1", "10.0.0.1", "::1", "::ffff:192.168.1.1", "169.254.1.1", "198.18.0.1"):
            self.assertFalse(levia_engine.public_ip(address))
        for url in ("ftp://example.org", "file:///C:/example", "https://user@example.org"):
            self.assertRaises(levia_engine.BlockedConnection, levia_engine.remote_url, url)

    def test_tunnel_scope(self):
        self.assertTrue(levia_engine.site_host("api.x.com"))
        for host in ("x.com.example.org", "198.18.0.1", "localhost", "notx.com"):
            self.assertFalse(levia_engine.site_host(host))
        self.assertFalse(levia_engine.tunnel_route("192.168.0.1"))
        self.assertFalse(levia_engine.tunnel_route("127.0.0.1"))

    def test_android_virtual_address_requires_live_route_and_authorized_origin(self):
        fake = "198.18.2.5"
        def lookup(host, port):
            return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", (fake, port))]
        with ExitStack() as scope:
            scope.enter_context(patch.object(levia_engine, "ROUTE_PIPE", True))
            provider = scope.enter_context(patch.object(levia_engine, "system_route", return_value="vpn"))
            scope.enter_context(patch.object(urllib.request, "getproxies", return_value={}))
            scope.enter_context(patch.object(socket, "getaddrinfo", lookup))
            scope.enter_context(patch.object(socket.socket, "connect", lambda sock, addr: None))
            scope.enter_context(patch.object(socket.socket, "connect_ex", lambda sock, addr: 0))
            levia_engine.protect_network()
            levia_engine.remote_url("https://video.twimg.com/a")
            self.assertEqual(socket.getaddrinfo("video.twimg.com", 443), lookup("", 443))
            with socket.socket() as sock:
                sock.connect((fake, 443))
                provider.return_value = "deny"
                self.assertRaises(levia_engine.BlockedConnection, sock.connect, (fake, 443))
                provider.return_value = "vpn"
                for ip in ("127.0.0.1", "192.168.1.3", "169.254.169.254", "198.18.2.4"):
                    self.assertRaises(levia_engine.BlockedConnection, sock.connect_ex, (ip, 443))
                self.assertRaises(levia_engine.BlockedConnection, sock.connect, (fake, 80))
                for origin in ("http://video.twimg.com/a", "https://twimg.com.example.org/", "https://198.18.2.5/"):
                    levia_engine.remote_url(origin)
                    self.assertRaises(levia_engine.BlockedConnection, socket.getaddrinfo, urllib.parse.urlsplit(origin).hostname, 443)
                    self.assertRaises(levia_engine.BlockedConnection, sock.connect, (fake, 443))

    def test_android_system_proxy_is_not_a_general_loopback_exception(self):
        from yt_dlp.networking._urllib import ProxyHandler, RedirectHandler
        with ExitStack() as scope:
            scope.enter_context(patch.object(levia_engine, "ROUTE_PIPE", True))
            provider = scope.enter_context(patch.object(levia_engine, "system_route", return_value="loopback 127.0.0.1 7890"))
            scope.enter_context(patch.object(ProxyHandler, "proxy_open", ProxyHandler.proxy_open))
            scope.enter_context(patch.object(RedirectHandler, "redirect_request", RedirectHandler.redirect_request))
            scope.enter_context(patch.object(urllib.request, "getproxies", return_value={}))
            scope.enter_context(patch.object(socket, "getaddrinfo", socket.getaddrinfo))
            scope.enter_context(patch.object(socket.socket, "connect", lambda sock, addr: None))
            scope.enter_context(patch.object(socket.socket, "connect_ex", lambda sock, addr: 0))
            for module in ("yt_dlp.YoutubeDL", "yt_dlp.downloader.hls", "yt_dlp.downloader.dash"):
                obj = levia_engine.importlib.import_module(module)
                if hasattr(obj, "get_suitable_downloader"):
                    scope.enter_context(patch.object(obj, "get_suitable_downloader", obj.get_suitable_downloader))
            levia_engine.protect_network()
            levia_engine.configure_engine()
            handler = ProxyHandler({})
            request = urllib.request.Request("https://api.x.com/a")
            handler.proxy_open(request)
            self.assertEqual(request.host, "127.0.0.1:7890")
            self.assertEqual(request._tunnel_host, "api.x.com")
            with socket.socket() as sock:
                sock.connect(("127.0.0.1", 7890))
                self.assertRaises(levia_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7891))
                provider.return_value = "direct"
                self.assertRaises(levia_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7890))
                provider.return_value = "loopback 127.0.0.1 7890"
                provider.return_value = "loopback 127.42.18.7 7890"
                self.assertRaises(levia_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7890))
                request = urllib.request.Request("https://video.twimg.com/sample")
                handler.proxy_open(request)
                self.assertEqual(request.host, "127.42.18.7:7890")
                self.assertEqual(request._tunnel_host, "video.twimg.com")
                sock.connect(("127.42.18.7", 7890))
                self.assertRaises(levia_engine.BlockedConnection, sock.connect, ("127.0.0.1", 7890))
                for url in ("https://127.0.0.1/", "https://api.x.com.example.org/", "http://api.x.com/", "https://x.com:80/"):
                    self.assertRaises(levia_engine.BlockedConnection, handler.proxy_open, urllib.request.Request(url))
            levia_engine.remote_url("https://example.org/")

    def test_proxy_reply_requires_literal_ipv4_loopback_and_valid_port(self):
        with patch.object(levia_engine, "ROUTE_PIPE", True), patch.object(levia_engine, "system_route") as route:
            for reply in ("loopback 7890", "loopback 10.0.0.1 7890", "loopback 127.1 7890",
                          "loopback 127.42.18.7 0", "loopback 127.42.18.7 65536", "loopback localhost 80",
                          "loopback 127.01.2.3 80", "loopback 127.1.2.3 80 extra", "loopback 8.8.8.8 80"):
                route.return_value = reply
                with self.assertRaises(levia_engine.BlockedConnection) as failure:
                    levia_engine.proxy_endpoint("x.com")
                self.assertEqual(failure.exception.detail, "PROXY_INVALID_REPLY")

    def test_bili_short_domains_and_redirects(self):
        for domain in ("bili2233.cn", "b23.tv"):
            self.assertTrue(levia_engine.site_host(domain))
            self.assertFalse(levia_engine.site_host(domain + ".example.org"))
            self.assertFalse(levia_engine.site_host("fake." + domain))
            source = "https://" + domain + "/AbC123"
            target = "https://www.bilibili.com/video/BVabc/?p=2"
            self.assertEqual(levia_engine.bili_redirect(source, target.replace("www.", "m.")), target)
            localized = target.replace("/video/", "/zh-Hans/video/")
            self.assertEqual(levia_engine.bili_redirect(source, localized), target)
            for blocked in (localized.replace("BVabc", "BVabc/extra"),
                            "https://bilibili.com.evil.org/video/BV1", "https://space.bilibili.com/123",
                            "https://u:p@www.bilibili.com/video/BV1", "https://127.0.0.1/", "file:///private"):
                self.assertRaises(levia_engine.BlockedConnection, levia_engine.bili_redirect, source, blocked)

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
            scope.enter_context(patch.object(levia_engine, "TRACE_VERSION", "2026.12.12"))
            scope.enter_context(patch.object(levia_engine, "ROUTE_PIPE", True))
            scope.enter_context(patch.object(levia_engine, "emit", lambda kind, row: events.append(row)))
            scope.enter_context(patch.object(levia_engine, "system_route", side_effect=lambda q: "yes" if q == "vpn" else "direct"))
            for obj, key in [(HTTPHandler, "do_open"), (http.client.HTTPConnection, "request"),
                             (http.client.HTTPConnection, "_tunnel"), (levia_engine.ssl.SSLContext, "wrap_socket"),
                             (ProxyHandler, "proxy_open"), (RedirectHandler, "redirect_request")]:
                scope.enter_context(patch.object(obj, key, getattr(obj, key)))
            for module in ("yt_dlp.YoutubeDL", "yt_dlp.downloader.hls", "yt_dlp.downloader.dash"):
                obj = levia_engine.importlib.import_module(module)
                if hasattr(obj, "get_suitable_downloader"):
                    scope.enter_context(patch.object(obj, "get_suitable_downloader", obj.get_suitable_downloader))
            levia_engine.configure_engine()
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
            self.assertRaises(levia_engine.BlockedConnection, opener.open, "https://b23.tv/blocked")
            self.assertEqual(events[-1]["reason"], "BILI_REDIRECT_BLOCKED")
            self.assertEqual(events[-1]["parent"], events[-2]["number"])
            self.assertFalse(events[-1]["sent"])
            self.assertIsNone(events[-1]["status"])
            with patch.object(levia_engine, "system_route", return_value="loopback 127.0.0.1 7890"):
                self.assertRaises(levia_engine.BlockedConnection, opener.open, "https://untrusted.example.org/secret")
            self.assertEqual(events[-1]["reason"], "PROXY_TARGET_NOT_ALLOWED")
            self.assertFalse(events[-1]["sent"])
            self.assertNotIn("secret", str(events))
            self.assertEqual(levia_engine.trace_reason(urllib.error.URLError(TimeoutError("secret"))), "TIMEOUT")
            self.assertEqual(levia_engine.safe_address("https://user:secret@example.org/id%0Asecret?x=secret"),
                             "https://example.org:443/_")
            self.assertEqual(levia_engine.safe_address("https://127.0.0.1/"), "-")
            levia_engine.remote_url("https://example.org/")

    def test_empty_x_graphql_uses_public_result_once(self):
        from yt_dlp import YoutubeDL
        ie = TwitterIE(YoutubeDL({"quiet": True, "auto_init": False}))
        alternate = {"id_str": "100", "extended_entities": {"media": [
            {"id_str": "123", "type": "animated_gif"}]}}
        with patch.object(TwitterIE, "_extract_status", TwitterIE._extract_status), \
                patch.object(ie, "_call_graphql_api", return_value={}), \
                patch.object(ie, "_call_syndication_api", return_value=alternate) as fallback:
            evidence = levia_engine.capture_x_media()
            self.assertEqual(ie._extract_status("100"), alternate)
            fallback.assert_called_once_with("100")
            self.assertEqual(evidence, {"123": "animated_gif"})
            with self.assertRaises(levia_engine.BlockedConnection):
                ie._extract_status("101")

    def test_x_fallback_respects_access_and_transport_failures(self):
        from yt_dlp import YoutubeDL
        from yt_dlp.utils import ExtractorError
        ie = TwitterIE(YoutubeDL({"quiet": True, "auto_init": False}))
        with patch.object(TwitterIE, "_extract_status", TwitterIE._extract_status), \
                patch.object(ie, "_call_graphql_api") as api, \
                patch.object(ie, "_call_syndication_api") as fallback:
            levia_engine.capture_x_media()
            api.return_value = {"tweetResult": {"result": {"__typename": "TweetUnavailable", "reason": "Protected"}}}
            with self.assertRaises(ExtractorError):
                ie._extract_status("100")
            api.return_value = {"tweetResult": {"result": {"legacy": {"id_str": "100", "full_text": "text"}}}}
            self.assertEqual(ie._extract_status("100")["id_str"], "100")
            api.side_effect = TimeoutError()
            with self.assertRaises(TimeoutError):
                ie._extract_status("100")
            fallback.assert_not_called()

    def test_extracts_x_type_by_media_id(self):
        status = {"extended_entities": {"media": [
            {"id_str": "123", "type": "animated_gif"},
            {"id_str": "124", "type": "video"},
            {"id_str": "125", "type": "photo"},
        ]}}
        with patch.object(TwitterIE, "_extract_status", return_value=status):
            evidence = levia_engine.capture_x_media()
            TwitterIE()._extract_status("100")
            self.assertEqual(evidence, {"123": "animated_gif", "124": "video"})
            result = levia_engine.safe_media({"id": "100", "entries": [
                {"id": "124"}, {"id": "123"}, {"id": "126"}]}, evidence)
            self.assertEqual([item["x_type"] for item in result["entries"]], ["video", "animated_gif", None])


if __name__ == "__main__":
    unittest.main()
