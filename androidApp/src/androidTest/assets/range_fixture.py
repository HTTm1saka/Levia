# SPDX-License-Identifier: GPL-3.0-only
"""Only packaged in the instrumentation APK. No Internet traffic."""
import hashlib
import http.server
import importlib.util
import os
from pathlib import Path
import re
import subprocess
import sys
import threading
import time
import urllib.request

spec = importlib.util.spec_from_file_location("levia_engine", sys.argv[1])
engine = importlib.util.module_from_spec(spec)
spec.loader.exec_module(engine)
sys.path.insert(0, sys.argv[2])
executable = sys.argv[3]
env = {"LD_LIBRARY_PATH": os.environ["LEVIA_ARIA_LIB"], "PATH": "/system/bin"}
version = subprocess.check_output([executable, "--version"], env=env).decode().splitlines()[0]
print("RANGE_TEST", version, flush=True)
data = Path("owned.mp4").read_bytes()
total = len(data)
assert total > 4 * 1024 * 1024, total
expected = hashlib.sha256(data).digest()
lock = threading.Lock()
active = peak = 0
ranges = []


class Source(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        global active, peak
        if self.path != "/owned.mp4":
            self.send_error(404)
            return
        match = re.fullmatch(r"bytes=(\d+)-(\d+)", self.headers.get("Range", ""))
        first, last = map(int, match.groups()) if match else (0, total - 1)
        if match:
            ranges.append((first, last))
        self.send_response(206 if match else 200)
        self.send_header("ETag", '"owned"')
        self.send_header("Content-Type", "video/mp4")
        if match:
            self.send_header("Content-Range", f"bytes {first}-{last}/{total}")
        self.send_header("Content-Length", str(last - first + 1))
        self.end_headers()
        with lock:
            active += 1
            peak = max(peak, active)
        try:
            # Reproducible test origin with a 1 MiB/s budget *per connection*.
            began = time.monotonic()
            for offset in range(first, last + 1, 65536):
                end = min(offset + 65536, last + 1)
                time.sleep(max(0, (end - first) / 1048576 - (time.monotonic() - began)))
                self.wfile.write(data[offset:end])
        except (ConnectionResetError, BrokenPipeError):
            pass
        finally:
            with lock:
                active -= 1


class OnlyFixture:
    def urlopen(self, request):
        assert request.url == info["url"]
        from yt_dlp.networking import Request
        return downloader.urlopen(Request(origin, headers=dict(request.headers)))


info = dict(url="https://video.twimg.com/owned.mp4", protocol="https", ext="mp4")
with http.server.ThreadingHTTPServer(("127.0.0.1", 0), Source) as server:
    origin = "http://127.0.0.1:%d/owned.mp4" % server.server_port
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        def only_local(url):
            if url != origin:
                raise engine.BlockedConnection()
            return url

        engine.remote_url = only_local
        cls = engine.configure_engine()
        downloader = cls({"quiet": True, "noprogress": True, "outtmpl": "single.%(ext)s",
                          "cachedir": False, "format": lambda ctx: [{}], "fixup": "never"})
        extracted = downloader.extract_info(origin, download=False)
        stream = dict(extracted, **(extracted.get("formats") or [extracted])[0])
        assert stream["url"] == origin
        start = time.monotonic()
        downloader.process_info(stream)
        single = time.monotonic() - start
        assert hashlib.sha256(Path("single.mp4").read_bytes()).digest() == expected
        start = time.monotonic()
        complete = engine.parallel_file(OnlyFixture(), info, executable, 4, 10)
        elapsed = time.monotonic() - start
        print("RANGE_TEST", "bytes", total, "single_ms", int(single*1000), "parallel_ms",
              int(elapsed*1000), "ranges", len(ranges), "peak", peak, "complete", complete, flush=True)
        assert complete and len(ranges) > 2 and peak >= 2
        assert hashlib.sha256(Path("raw.mp4").read_bytes()).digest() == expected
        downloader.close()
        print("RANGE_TEST verified", flush=True)
    finally:
        server.shutdown()
