# SPDX-License-Identifier: GPL-3.0-only
"""Offline Bilibili playback exercise. Quality metadata is synthetic, clip is a local test file."""
import io
import json
import os
import sys
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

sys.path[:0] = [os.environ["LEVIA_TEST_ENGINE"], sys.argv[1]]
import levia_engine as engine
from yt_dlp import YoutubeDL
from yt_dlp.networking import Response

bvid = "BV1234567890"
page = "https://www.bilibili.com/video/" + bvid
authenticated = "--bili-cookie" in sys.argv
assert not any("synthetic" in arg for arg in sys.argv)


def transport(self, request):
    url = request.url
    endpoint = url.partition("?")[0]
    cookie = request.headers.get("Cookie")
    if authenticated and endpoint in (engine.BILI_NAV, engine.BILI_PLAY):
        assert cookie == "SESSDATA=synthetic"
    else:
        assert not cookie
    if endpoint == page:
        state = {"videoData": {"bvid": bvid, "title": "fixture", "cid": 7, "aid": 42,
                               "pages": [{"cid": 7, "page": 1}]}}
        body = ("window.__INITIAL_STATE__=" + json.dumps(state) + ";").encode()
    elif endpoint == engine.BILI_NAV:
        data = {"isLogin": authenticated, "wbi_img": {
            name: "https://i.hdslb.com/" + "a" * 32 + ".png" for name in ("img_url", "sub_url")}}
        body = json.dumps({"code": 0 if authenticated else -101, "data": data}).encode()
    elif endpoint == engine.BILI_PLAY:
        query = parse_qs(urlsplit(url).query)
        assert query["qn"] == ["127"] and ("try_look" in query) != authenticated
        def video(qn, width, height):
            return {"baseUrl": f"https://a.bilivideo.com/fixture-{qn}.mp4", "codecs": "avc1",
                    "id": qn, "mimeType": "video/mp4", "height": height, "width": width}
        streams = [video(80, 1920, 1080)]
        if authenticated:
            streams.append(video(120, 3840, 2160))
        body = json.dumps({"code": 0, "data": {"dash": {"video": streams}}}).encode()
    elif endpoint == "https://api.bilibili.com/x/player/pagelist":
        body = b'{"code":0,"data":[{"cid":7,"page":1}]}'
    elif endpoint.startswith("https://api.bilibili.com/"):
        body = b'{"code":0,"data":{}}'
    else:
        assert endpoint == "https://a.bilivideo.com/fixture-120.mp4" and authenticated
        body = Path(os.environ["TEST_CLIP"]).read_bytes()
    return Response(io.BytesIO(body), url, {"Content-Length": str(len(body))}, status=200)


YoutubeDL.urlopen = transport
sys.exit(engine.main())
