#!/usr/bin/env python3
"""Build S-Pen Zoom with Python 3, JDK 17+ and Android SDK 36.

The default build is unsigned unless PENZOOM_PROJECT selects a release key.
Keep signing files outside the repository.
"""

import argparse
import hashlib
import io
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import urllib.request
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parent
MAIN = ROOT / "app/src/main"
DEFAULT_SDK = Path.home() / ("Library/Android/sdk" if sys.platform == "darwin" else "Android/Sdk")
SDK = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or DEFAULT_SDK).expanduser().resolve()
TOOLS = SDK / "build-tools/36.1.0"
PLATFORM = SDK / "platforms/android-36"
ANDROID_JAR = PLATFORM / "android.jar"
CERT = "2bf58a978e8f41095d400d9ad7d31c2f5af5c7e36487636a0662317ee74eca17"
PROJECT = os.environ.get("PENZOOM_PROJECT")
ORIGINAL = Path(PROJECT).expanduser().resolve() if PROJECT else None
VERSION = "13.1.5"
PINS = {
    "api": "4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b",
    "aidl": "33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963",
    "shared": "4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635",
    "provider": "b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3",
}


def run(*args, env=None):
    subprocess.run([str(arg) for arg in args], check=True, cwd=ROOT, env=env)


def dependency(name, work):
    """Read only the pinned binary from Gradle, local cache or Maven Central."""
    gradle = Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
    repo = gradle / "caches/modules-2/files-2.1/dev.rikka.shizuku" / name / VERSION
    filename = f"{name}-{VERSION}.aar"
    local = ROOT / ".cache" / filename
    candidates = [*sorted(repo.glob("*/" + filename)), local]
    if ORIGINAL:
        candidates.append(ORIGINAL / ".cache" / filename)
    cached = [file for file in candidates if file.is_file()]
    for file in cached:
        data = file.read_bytes()
        if hashlib.sha256(data).hexdigest() == PINS[name]:
            break
    else:
        if cached:
            raise SystemExit(f"SHA-256 mismatch for cached {filename}. Build stopped.")
        url = f"https://repo.maven.apache.org/maven2/dev/rikka/shizuku/{name}/{VERSION}/{filename}"
        with urllib.request.urlopen(url, timeout=30) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != PINS[name]:
            raise SystemExit(f"SHA-256 mismatch for downloaded {filename}. Build stopped.")
        local.parent.mkdir(exist_ok=True)
        local.write_bytes(data)
    jar = work / f"{name}-{VERSION}.jar"
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        jar.write_bytes(archive.read("classes.jar"))
    return jar


def check_identity():
    if ORIGINAL is None:
        raise SystemExit("Set PENZOOM_PROJECT to the original local project for a signed update.")
    private = ORIGINAL / ".signing"
    key, password = private / "penzoom.p12", private / "password"
    if not key.is_file() or not password.is_file():
        raise SystemExit("Missing original S-Pen Zoom key. No new key will be created.")
    # Ask keytool for the public certificate. Neither a secret nor the
    # password is included in command arguments, logs or the build tree.
    certificate = subprocess.check_output([
        "keytool", "-exportcert", "-alias", "penzoom", "-keystore", str(key),
        "-storetype", "PKCS12", "-storepass:file", str(password)])
    if hashlib.sha256(certificate).hexdigest() != CERT:
        raise SystemExit("The signing certificate differs from the original release. Stopped before signing.")
    return key, password


def sign(source, target):
    key, password = check_identity()
    run(TOOLS / "apksigner", "sign", "--ks", key, "--ks-key-alias", "penzoom",
        "--ks-pass", "file:" + str(password), "--v4-signing-enabled", "false",
        "--out", target, source)
    report = subprocess.check_output([str(TOOLS / "apksigner"), "verify",
                                     "--print-certs", str(target)], text=True)
    fingerprints = [line.lower().split("digest:", 1)[1].strip().replace(":", "")
                    for line in report.splitlines()
                    if line.startswith("Signer #") and "certificate sha-256 digest:" in line.lower()]
    if fingerprints != [CERT]:
        raise SystemExit("The signed APK does not match the installed release certificate.")


def verify_apk(target):
    run(TOOLS / "zipalign", "-c", "4", target)
    with zipfile.ZipFile(target) as apk:
        if apk.testzip() or not {"AndroidManifest.xml", "classes.dex"} <= set(apk.namelist()):
            raise SystemExit("The APK failed its integrity check.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--unsigned", action="store_true",
                      help="Produce an aligned, unsigned APK. Never read a signing key.")
    mode.add_argument("--update", action="store_true",
                      help="Require the original signing key in PENZOOM_PROJECT/.signing.")
    args = parser.parse_args()
    preflight = os.environ.get("PENZOOM_PREFLIGHT") == "1"
    if preflight and args.unsigned:
        parser.error("PENZOOM_PREFLIGHT checks signing credentials and cannot be combined with --unsigned.")
    update = (args.update or preflight or bool(ORIGINAL)) and not args.unsigned
    manifest = MAIN / "AndroidManifest.xml"
    version = ET.parse(manifest).getroot().get("{http://schemas.android.com/apk/res/android}versionName", "")
    if not re.fullmatch(r"[0-9]+(?:\.[0-9]+){2}", version):
        raise SystemExit("Expected a numeric major.minor.patch versionName in AndroidManifest.xml.")
    os.umask(0o077)
    if os.environ.get("JAVA_HOME"):
        home = Path(os.environ["JAVA_HOME"]).expanduser().resolve()
        os.environ["JAVA_HOME"] = str(home)
        os.environ["PATH"] = str(home / "bin") + os.pathsep + os.environ.get("PATH", "")
    if not ANDROID_JAR.is_file() or not TOOLS.is_dir():
        raise SystemExit("Install Android platform 36 and build-tools 36.1.0, then set ANDROID_HOME.")
    if update:
        check_identity()
    if preflight:
        print("Original S-Pen Zoom signing certificate confirmed.")
        return
    build = ROOT / "build"
    build.mkdir(exist_ok=True)
    output = build / f"PenZoom-{version}{'' if update else '-unsigned'}.apk"
    with tempfile.TemporaryDirectory(dir=build) as temp:
        work = Path(temp)
        generated, classes, dex = (work / name for name in ("gen", "classes", "dex"))
        for directory in (generated, classes, dex):
            directory.mkdir()
        deps = [dependency(name, work) for name in PINS]
        aidl = MAIN / "aidl"
        run(TOOLS / "aidl", "--lang=java", "-I", aidl, "-p", PLATFORM / "framework.aidl",
            "-o", generated, *sorted(aidl.rglob("*.aidl")))
        resources = work / "resources.zip"
        base = work / "unsigned.apk"
        run(TOOLS / "aapt2", "compile", "--dir", MAIN / "res", "-o", resources)
        assets = ["-A", MAIN / "assets"] if (MAIN / "assets").is_dir() else []
        run(TOOLS / "aapt2", "link", "-I", ANDROID_JAR, "--manifest", manifest,
            "--java", generated, *assets, "-o", base, resources)
        sources = sorted((MAIN / "java").rglob("*.java")) + sorted(generated.rglob("*.java"))
        # Optional compile-only annotations from the local toolchain. Never shipped in the APK.
        gradle = Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
        cache = gradle / "caches/modules-2/files-2.1"
        compile_only = []
        for pattern, digest in (
            ("androidx.annotation/annotation-jvm/1.9.1/*/annotation-jvm-1.9.1.jar",
             "1e343917ebf27ba96fe4dc52b1cad7fd32b738fbc6355bb6cd5b3b305d7212d0"),
            ("org.jetbrains.kotlin/kotlin-stdlib/1.9.24/*/kotlin-stdlib-1.9.24.jar",
             "858b902696da9cf585ab9d98ffc1c2712269828354dfe9107e3711b084a36468"),
        ):
            compile_only.extend(f for f in cache.glob(pattern) if hashlib.sha256(f.read_bytes()).hexdigest()==digest)
        classpath = os.pathsep.join(map(str, [ANDROID_JAR, *deps, *compile_only]))
        run("javac", "--release", "17", "-proc:none", "-encoding", "UTF-8",
            "-classpath", classpath, "-d", classes, *sources)
        app = work / "app.jar"
        run("jar", "--create", "--file", app, "-C", classes, ".")
        run(TOOLS / "d8", "--min-api", "34", "--lib", ANDROID_JAR, "--output", dex, app, *deps)
        if not (dex / "classes.dex").is_file():
            raise SystemExit("Missing classes.dex")
        with zipfile.ZipFile(base, "a") as archive:
            for file in sorted(dex.glob("classes*.dex")):
                archive.writestr(zipfile.ZipInfo(file.name), file.read_bytes())
        aligned = work / "aligned.apk"
        run(TOOLS / "zipalign", "-f", "4", base, aligned)
        artifact = aligned
        if update:
            artifact = work / "signed.apk"
            sign(aligned, artifact)
        verify_apk(artifact)
        artifact.replace(output)
    if update:
        print(f"Verified signed update {output}")
    else:
        print(f"Built unsigned APK {output}")
        print("Sign this APK with your own key before installing it on a fresh device.")


if __name__ == "__main__":
    main()
