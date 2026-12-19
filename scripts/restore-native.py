"""Restore pinned local build inputs after verifying the entire archive."""
import hashlib
import os
from pathlib import Path
import sys
import tempfile
import urllib.request
import zipfile

root = Path(__file__).resolve().parents[1]
manifest = (root / "scripts/native-inputs.sha256").read_text().splitlines()
archive = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "build/levia/runtime-inputs.zip"
url = os.getenv("LEVIA_RUNTIME_URL")
with tempfile.TemporaryDirectory() as scratch:
    if not archive.is_file() and url and url.startswith("https://"):
        archive = Path(scratch) / "runtime-inputs.zip"
        urllib.request.urlretrieve(url, archive)
    if not archive.is_file():
        sys.exit("Missing runtime-inputs.zip. See docs/NATIVE_BUILD.md")
    with zipfile.ZipFile(archive) as bundle:
        pending = {}
        for line in manifest:
            digest, name = line.split("  ")
            target = root / name
            if not target.resolve().is_relative_to(root) or bundle.getinfo(name).file_size > 64 * 1024**2:
                sys.exit(f"Unexpected entry {name}")
            data = bundle.read(name)
            if hashlib.sha256(data).hexdigest() != digest:
                sys.exit(f"Checksum mismatch for {name}")
            if not target.exists() or target.read_bytes() != data:
                pending[target] = data
        for target, data in pending.items():
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
print(f"Verified {len(manifest)} files, restored {len(pending)}.")
