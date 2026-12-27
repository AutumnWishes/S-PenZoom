#!/usr/bin/env python3
"""Verify a signed S-Pen Zoom update against a separate unsigned build."""

import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from zipfile import BadZipFile, ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build import CERT, MAIN, TOOLS


PACKAGE = "dev.penzoom"
ANDROID = "{http://schemas.android.com/apk/res/android}"
JAR_SIGNATURE = {"META-INF/MANIFEST.MF", "META-INF/PENZOOM.SF", "META-INF/PENZOOM.RSA"}


def digest(stream):
    result = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        result.update(chunk)
    return result.hexdigest()


def sdk(tool, *args):
    return subprocess.check_output([TOOLS / tool, *args], encoding="utf-8")


def check_signer(path):
    report = sdk("apksigner", "verify", "--print-certs", path)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: (.+)$",
                         report, re.MULTILINE | re.IGNORECASE)
    if [value.strip().lower().replace(":", "") for value in signers] != [CERT]:
        raise SystemExit("The APK must have exactly the original S-Pen Zoom signer.")


def check_manifest(version):
    if not re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", version):
        raise SystemExit("Use a canonical X.Y.Z version.")
    manifest = ET.parse(MAIN / "AndroidManifest.xml").getroot()
    code = manifest.get(ANDROID + "versionCode", "")
    if (manifest.get("package") != PACKAGE or manifest.get(ANDROID + "versionName") != version
            or not re.fullmatch(r"[1-9][0-9]*", code)):
        raise SystemExit("Package or version mismatch in the source manifest.")
    return code


def payload(path, version, code, *, signed):
    sdk("zipalign", "-c", "4", path)
    badging = sdk("aapt2", "dump", "badging", path)
    package = re.search(r"^package: name='([^']*)' versionCode='([^']*)' versionName='([^']*)'",
                        badging, re.MULTILINE)
    if not package or package.groups() != (PACKAGE, code, version):
        raise SystemExit("APK package, versionCode or versionName differs from the manifest.")

    # Compare decompressed bytes so timestamps, alignment and ZIP compression
    # may differ across build hosts. Keep every resource, asset and DEX file.
    entries = {}
    with ZipFile(path) as apk:
        for entry in apk.infolist():
            name = entry.filename
            if name in entries or name != entry.orig_filename:
                raise SystemExit("Duplicate or ambiguous APK entry.")
            with apk.open(entry) as stream:
                entries[name] = digest(stream)
    if not {"AndroidManifest.xml", "resources.arsc", "classes.dex"} <= entries.keys():
        raise SystemExit("Missing required APK payload.")
    if signed:
        for name in JAR_SIGNATURE:
            entries.pop(name, None)
    elif JAR_SIGNATURE.intersection(entries):
        raise SystemExit("The reference build must be unsigned.")
    return entries


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--signed", type=Path, required=True)
    parser.add_argument("--unsigned", type=Path, required=True)
    args = parser.parse_args()
    code = check_manifest(args.version)
    signed = args.signed.resolve(strict=True)
    unsigned = args.unsigned.resolve(strict=True)
    if signed.samefile(unsigned):
        raise SystemExit("Provide a separate unsigned build.")
    check_signer(signed)
    expected = payload(unsigned, args.version, code, signed=False)
    actual = payload(signed, args.version, code, signed=True)
    if expected.keys() != actual.keys():
        raise SystemExit("APK contents differ from the reference build's file list.")
    for name, value in expected.items():
        if actual[name] != value:
            raise SystemExit(f"APK differs from the independent build in {name!r}.")
    with signed.open("rb") as stream:
        print(digest(stream))


if __name__ == "__main__":
    try:
        main()
    except (BadZipFile, ET.ParseError, OSError, subprocess.CalledProcessError) as exc:
        raise SystemExit(f"Release verification failed. {exc}") from exc
