# SPDX-License-Identifier: GPL-3.0-only
"""Offline transport for the real Douyin parser, selector and download pipeline."""
import io
import json
import os
import sys
from pathlib import Path

sys.path.insert(0, os.environ["LEVIA_TEST_ENGINE"])
sys.path.insert(0, sys.argv[1])
import levia_engine
from yt_dlp import YoutubeDL

album = "https://www.douyin.com/note/123"
cdn = "https://a.douyinpic.com/"
rows = [{"uri": "first", "url_list": [cdn + "image?private=sentinel"]}, None,
        {"video": {"vid": "clip", "play_addr": {"url_list": [cdn + "movie"], "height": 108}}},
        {"uri": "bad", "url_list": [cdn + "error"]}]


def transport(self, request):
    url = request.url
    assert self.params["retries"] == self.params["fragment_retries"] == self.params["extractor_retries"] == 0
    assert not any("sentinel" in arg for arg in sys.argv)
    if url == "https://www.iesdouyin.com/share/video/321/":
        assert self.params["http_headers"]["User-Agent"] == "Levia/0.2.0 (Mobile)"
        import urllib.request
        levia_engine.start_trace(urllib.request.Request(url + "?token=sentinel"))
        levia_engine.finish_trace(status=200)
        return io.BytesIO(b"<html></html>")
    if url == "https://a.douyinvod.com/clip?token=sentinel":
        data = Path(os.environ["TEST_CLIP"]).read_bytes()
    elif url == "https://www.iesdouyin.com/share/note/456/":
        assert not request.headers.get("Cookie")
        photos = [None, {"originImage": {"urlList": [cdn + "image?private=sentinel"]},
                         "displayImage": {"urlList": [cdn + "error"]}}]
        detail = {"awemeId": "456", "imagePostInfo": {"images": photos}}
        data = ("<script>window._ROUTER_DATA = " + json.dumps(detail) + ";</script>").encode()
    elif url == album:
        assert request.headers.get("Cookie") == "sample=sentinel"
        data = ("<script>window._ROUTER_DATA = " + json.dumps({"aweme_id": "123", "images": rows}) + ";</script>").encode()
    else:
        assert not request.headers.get("Cookie")
        import urllib.request
        levia_engine.start_trace(urllib.request.Request(url))
        # Model a subprocess clock just ahead of the host on the first still image.
        if url == cdn + "image?private=sentinel" and levia_engine.request_context.trace is not None:
            levia_engine.request_context.trace["started"] += 250
        levia_engine.finish_trace(status=200)
        data = {cdn + "movie": Path(os.environ["TEST_CLIP"]).read_bytes(),
                cdn + "image?private=sentinel": Path(os.environ["TEST_IMAGE"]).read_bytes(),
                cdn + "error": b"<html>login page</html>"}[url]
    result = io.BytesIO(data)
    result.headers = {"Content-Length": str(len(data))}
    result.status = 200
    return result


YoutubeDL.urlopen = transport
try:
    sys.exit(levia_engine.main())
except levia_engine.BlockedConnection as blocked:
    if blocked.detail:
        levia_engine.emit("detail", blocked.detail)
    levia_engine.emit("error", blocked.code)
    sys.exit(1)
