# SPDX-License-Identifier: GPL-3.0-only
"""Inspect the local Beta build. Output contains relative artifact names, never host paths."""
import csv, hashlib, io, os, re, sys, zipfile
from pathlib import Path
from xml.etree import ElementTree

root = Path(sys.argv[1])
out = Path("compliance/beta")
out.mkdir(parents=True, exist_ok=True)
cache = Path(os.getenv("GRADLE_USER_HOME", Path.home()/".gradle"))/"caches/modules-2/files-2.1"
def digest(data):
    return hashlib.sha256(data).hexdigest()

def report(name, header, rows):
    with (out/name).open("w", encoding="utf8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(header)
        w.writerows(sorted(rows))

rows = []
for module, config in (("androidApp","debugRuntimeClasspath"),("windowsApp","runtimeClasspath")):
    for line in (root/module/"gradle.lockfile").read_text().splitlines():
        gav, _, configs = line.partition("=")
        if config not in configs.split(",") or gav.count(":") != 2:
            continue
        group, artifact, version = gav.split(":")
        folder = cache/group/artifact/version
        licenses = set()
        for pom in folder.glob("*/*.pom"):
            for element in ElementTree.parse(pom).findall("./{*}licenses/{*}license/{*}name"):
                licenses.add(element.text.strip())
        rows.append((module,gav," | ".join(sorted(licenses)) or "REVIEW"))
report("runtime.csv",["module","locked coordinate","POM declaration (not a clearance)"],rows)

rows = []
for aar in (cache/"io.github.junkfood02.youtubedl-android").glob("*/0.18.1/*/*.aar"):
    rows.append((aar.name,digest(aar.read_bytes())))
with zipfile.ZipFile(root/"androidApp/build/outputs/apk/debug/androidApp-debug.apk") as apk:
    for path in apk.namelist():
        if not path.startswith("lib/arm64-v8a/"):
            continue
        data = apk.read(path)
        rows.append((path,digest(data)))
        if path.endswith(".zip.so"):
            with zipfile.ZipFile(io.BytesIO(data)) as nested:
                for n in nested.namelist():
                    if re.search(r"\.so(?:\.|$)", n) or re.search("LICENSE|COPYING|NOTICE",n):
                        rows.append((path+"!"+n,digest(nested.read(n))))
report("android-native.csv",["file","sha256"],rows)

base = root/".raven-dev/ffmpeg/ffmpeg-9.1-essentials_build"
readme = (base/"README.txt").read_text()
versions = readme.split("release-essentials external libraries' versions:")[-1]
report("ffmpeg-windows.csv",["component","Gyan build version"],[line.split() for line in versions.splitlines() if line.strip()])
for wheel in (root/".raven-dev/python").glob("*.whl"):
    with zipfile.ZipFile(wheel) as z:
        for name in z.namelist():
            if not name.endswith("/") and ".dist-info/licenses/" in name:
                (out/(wheel.name+"-"+name.split("licenses/")[-1].replace("/","-")+".txt")).write_bytes(z.read(name))

rows = []
mapping = (root/"windowsApp/build/compose/tmp/packageMsi/libs-mapping.txt").read_text()
for path in re.findall(r"[A-Za-z]:[^;:]*?\.jar(?=;)", mapping):
    jar = Path(path)
    if "packageMsi" in jar.parts:
        continue
    rows.append((jar.name,digest(jar.read_bytes())))
report("windows-jars.csv",["jpackage input","sha256"],rows)


