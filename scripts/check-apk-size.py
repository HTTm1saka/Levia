# SPDX-License-Identifier: GPL-3.0-only
"""Check ARM64 distribution size and estimate a fresh install after engine setup."""
import argparse
import io
import lzma
import os
import shutil
import stat
import subprocess
import tarfile
import tempfile
import zipfile
from pathlib import Path


def allocated(size):
    return (size + 4095) // 4096 * 4096


def archive_usage(data):
    try:
        with tarfile.open(fileobj=io.BytesIO(data), mode="r:xz") as archive:
            members = archive.getmembers()
        return sum(allocated(member.size) if member.isfile() else 4096 for member in members)
    except (lzma.LZMAError, tarfile.ReadError):
        # CPython's bundled liblzma can decode LZMA2 but not the ARM64 BCJ
        # filter. Let the system tar handle only those archives if needed.
        tar = shutil.which("tar")
        if not tar:
            raise SystemExit("This Python cannot decode the ARM64-filtered archive and tar was not found")
        with tempfile.TemporaryDirectory(prefix="levia-size-") as tmp:
            archive = Path(tmp) / "engine.tar.xz"
            archive.write_bytes(data)
            root = Path(tmp) / "root"
            root.mkdir()
            subprocess.run([tar, "-xf", str(archive), "-C", str(root)], check=True)
            used = 0
            for current, directories, files in os.walk(root):
                for name in directories + files:
                    info = (Path(current) / name).lstat()
                    used += allocated(info.st_size) if stat.S_ISREG(info.st_mode) else 4096
            return used


def engine_zip_size(apk):
    # Match prepareZipApp: deflate every member separately at level 9.
    # R8 renames the raw resource. Find it by its XZ header instead.
    archives = []
    for name in apk.namelist():
        if name.startswith("res/"):
            with apk.open(name) as resource:
                if resource.read(6) == b"\xfd7zXZ\x00":
                    archives.append(name)
    if len(archives) != 1:
        raise ValueError(f"Expected one XZ resource, found {archives}")
    original = lzma.decompress(apk.read(archives[0]))
    buf = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(original)) as src, zipfile.ZipFile(
        buf, "w", zipfile.ZIP_DEFLATED, compresslevel=9
    ) as dst:
        src.getinfo("__main__.py")
        entries = src.infolist()
        for entry in entries:
            dst.writestr(entry.filename, src.read(entry))
    # ZipOutputStream writes a 16-byte descriptor for each streamed entry.
    return allocated(buf.tell() + 16 * len(entries))


def estimate(path):
    sizes = {"APK": allocated(path.stat().st_size)}
    with zipfile.ZipFile(path) as apk:
        libs = [entry for entry in apk.infolist() if entry.filename.startswith("lib/")]
        if not libs or any(not entry.filename.startswith("lib/arm64-v8a/") for entry in libs):
            raise ValueError("Expected an ARM64-only APK")
        sizes["extracted libraries"] = sum(allocated(entry.file_size) for entry in libs)
        for name in ("python", "ffmpeg"):
            data = apk.read(f"lib/arm64-v8a/lib{name}.tar.xz.so")
            sizes[name] = archive_usage(data)
        sizes["bridge"] = allocated(apk.getinfo("assets/levia_engine.py").file_size)
        sizes["yt-dlp"] = engine_zip_size(apk)
    return sizes


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    sizes = estimate(args.apk)
    print("APK bytes:", args.apk.stat().st_size)
    for label, size in sizes.items():
        print(f"{label} (4 KiB blocks): {size:,} bytes")
    print(f"Estimated installed files before system caches: {sum(sizes.values()):,} bytes")
    if args.apk.stat().st_size > 21_000_000 or sum(sizes.values()) > 100_000_000:
        raise SystemExit("Android size budget exceeded")
