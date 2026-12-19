# SPDX-License-Identifier: GPL-3.0-only
"""Replace only the media runtime of the verified Next AAR."""
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import runpy
import subprocess
import tarfile
import zipfile

check_elf = runpy.run_path(str(Path(__file__).with_name("verify-android-runtime.py")))["check_elf"]
PREFIX = "jni/arm64-v8a/"
BASE = "9b5858dbb062813401cf142665cc1c9d7b7b5398f5d117958057241d0f346c09"
LIBS = ("libavutil", "libavcodec", "libavformat", "libavfilter", "libswresample", "libswscale")


def package(original, build, output, nm):
    if hashlib.sha256(original.read_bytes()).hexdigest() != BASE:
        raise ValueError("Unexpected Next runtime. Require artifact 17120093229")
    libraries = {name + ".so": (build / "lib" / (name + ".so")).read_bytes() for name in LIBS}
    with zipfile.ZipFile(original) as z:
        data = {name: z.read(name) for name in z.namelist()}
    with tarfile.open(fileobj=io.BytesIO(subprocess.check_output(["xz", "-dc"], input=data[PREFIX + "libffmpeg.tar.xz.so"]))) as archive:
        # aria2 also links against this shared library.
        libraries["libc++_shared.so"] = archive.extractfile("usr/lib/libc++_shared.so").read()
    output.parent.mkdir(parents=True, exist_ok=True)
    import tempfile
    with tempfile.TemporaryDirectory() as temp:
        aria = Path(temp) / "libaria2c.so"
        aria.write_bytes(data[PREFIX + aria.name])
        required = subprocess.check_output([nm, "-D", "--undefined-only", aria], text=True)
        provided = subprocess.check_output([nm, "-D", "--defined-only", *sorted((build / "lib").glob("*.so"))], text=True)
        imports = set(re.findall(r"\b\w+@LIBAV\w+", required))
        if not imports or imports - set(provided.replace("@@", "@").split()):
            raise ValueError("Unresolved versioned aria2 FFmpeg imports")
    archive = io.BytesIO()
    with tarfile.open(fileobj=archive, mode="w:xz", preset=6, format=tarfile.USTAR_FORMAT) as tar:
        for name, blob in sorted(libraries.items()):
            if not check_elf(name, blob):
                raise ValueError(name)
            info = tarfile.TarInfo("usr/lib/" + name)
            info.size = len(blob)
            tar.addfile(info, io.BytesIO(blob))
    data[PREFIX + "libffmpeg.tar.xz.so"] = archive.getvalue()
    for tool in ("ffmpeg", "ffprobe"):
        blob = (build / "bin" / tool).read_bytes()
        if not check_elf(tool, blob):
            raise ValueError(tool)
        data[PREFIX + "lib" + tool + ".so"] = blob
    with zipfile.ZipFile(output, "w") as z:
        for name, blob in data.items():
            z.writestr(zipfile.ZipInfo(name), blob, compress_type=zipfile.ZIP_DEFLATED)
    print(json.dumps(dict(imports=len(imports), shared=sum(map(len, libraries.values())),
                          archive=len(archive.getvalue()), aar_sha256=hashlib.sha256(output.read_bytes()).hexdigest())))


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    for key in ("original", "build", "output", "nm"):
        p.add_argument(key, type=Path)
    package(**vars(p.parse_args()))
