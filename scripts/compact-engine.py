# SPDX-License-Identifier: GPL-3.0-only
"""Solid-compress the bundled Python zipapp without changing its modules."""
import io
import lzma
from pathlib import Path
import sys
import zipfile


def compact(data):
    # ZipInputStream starts at the first local header, so omit the shebang.
    buf = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as src, zipfile.ZipFile(buf, "w") as dst:
        for entry in src.infolist():
            dst.writestr(entry.filename, src.read(entry))
    return lzma.compress(buf.getvalue(), preset=5)


def package(source, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(source) as src, zipfile.ZipFile(output, "w") as dst:
        for entry in src.infolist():
            data = src.read(entry)
            if entry.filename == "res/raw/ytdlp":
                data = compact(data)
            elif entry.filename == "proguard.txt":
                # Levia calls the initializer directly. Keeping every API also
                # retains the unused Jackson-based metadata and update clients.
                data = data.replace(b"-keep class org.foss.youtube.** { *; }", b"")
            dst.writestr(entry, data)


if __name__ == "__main__":
    package(Path(sys.argv[1]), Path(sys.argv[2]))
