import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import struct
import subprocess
import tarfile
import zipfile

REQUIRED = {
    "libaria2c.so", "libffmpeg.so", "libffmpeg.tar.xz.so",
    "libffprobe.so", "libpython.so", "libpython.tar.xz.so", "libqjs-cli.so",
}
PROVENANCE = {
    "TERMUX_PACKAGES_COMMIT":"d08cf6a8e256be9c9fc019430f6af5833d726980",
    "FFMPEG_MAKER_COMMIT":"dd72b161ae5c759fd25a5cab971a3ff710f0bdba",
    "FFMPEG_VERSION":"9.0.2",
    "QUICKJS_NG_COMMIT":"e22ce4de4362dc5fd4794cfa3c03fc7fdba5f015",
    "ARIA2_NEXT_COMMIT":"6148910b42fd472e5155fb4539a18740df24e97d",
    "ANDROID_NDK_REVISION":"30.0.16248370",
}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def check_elf(name, data):
    if not data.startswith(b"\x7fELF"):
        return False
    if data[4:6] != b"\x02\x01":
        raise ValueError(f"{name}: expected little-endian ELF64")
    fields = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    machine, off, ent, count = fields[1], fields[4], fields[8], fields[9]
    if machine != 183:
        raise ValueError(f"{name}: expected AArch64, received {machine}")
    segments = (struct.unpack_from("<IIQQQQQQ",data,off+i*ent) for i in range(count))
    if any(segment[-1] < 16384 for segment in segments if segment[0] == 1):
        raise ValueError(f"{name}: executable load segment below 16 KiB alignment")
    return True


def main():
    p = argparse.ArgumentParser()
    p.add_argument("artifact", type=Path)
    p.add_argument("--xz", required=True)
    args = p.parse_args()
    entries = list(args.artifact.rglob("build-provenance.env"))
    if len(entries) != 1:
        raise ValueError("Expected exactly one build-provenance.env")
    info = dict(line.partition("=")[::2] for line in entries[0].read_text().splitlines() if "=" in line)
    for key, value in PROVENANCE.items():
        if info.get(key) != value:
            raise ValueError(f"Unexpected provenance for {key}")
    aars = list(args.artifact.rglob("*release*.aar"))
    if len(aars) != 1:
        raise ValueError("Expected exactly one ARM64 native AAR")
    counts = 0
    manifest = {}
    with zipfile.ZipFile(aars[0]) as z:
        if z.testzip() is not None:
            raise ValueError("Native AAR CRC check failed")
        prefix = "jni/arm64-v8a/"
        names = {name.removeprefix(prefix) for name in z.namelist()
                 if name.startswith(prefix) and not name.endswith("/")}
        if names != REQUIRED:
            raise ValueError(f"Unexpected native AAR entries {names ^ REQUIRED}")
        for name in sorted(names):
            data = z.read(prefix+name)
            manifest[name] = {"sha256":sha(data),"bytes":len(data)}
            if name.endswith(".tar.xz.so"):
                raw = subprocess.run([args.xz,"-dc"],input=data,capture_output=True,check=True).stdout
                with tarfile.open(fileobj=io.BytesIO(raw),mode="r:") as t:
                    for entry in t:
                        if entry.isfile() and re.search(r"\.so(?:\.|$)",entry.name):
                            counts += check_elf(entry.name,t.extractfile(entry).read())
            else:
                if not check_elf(name,data):
                    raise ValueError(f"{name}: missing ELF header")
                counts += 1
    print(json.dumps({"artifact":aars[0].name,"sha256":sha(aars[0].read_bytes()),
                      "provenance":{key:info[key] for key in PROVENANCE},
                      "elf_count":counts,"files":manifest},indent=2))


if __name__ == "__main__":
    main()
