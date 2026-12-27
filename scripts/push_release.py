#!/usr/bin/env python3
"""Stage a signed update from a clean maintainer checkout. Default to a rehearsal."""

import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from xml.etree import ElementTree as ET

from verify_release import ANDROID, MAIN, check_manifest

ROOT = Path(__file__).resolve().parents[1]
REPO = "AutumnWishes/S-PenZoom"


def git(*args, **kwargs):
    return subprocess.check_output(["git", *args], cwd=ROOT, **kwargs).decode().strip()


def stage(source, version, notes, apk, mode):
    # Use a temporary index so neither the working tree nor main receives the APK.
    with tempfile.TemporaryDirectory() as temp:
        env = dict(os.environ, GIT_INDEX_FILE=str(Path(temp) / "index"))
        git("read-tree", source, env=env)
        for name, data in ((apk.name, apk.read_bytes()), ("notes.md", notes)):
            blob = git("hash-object", "-w", "--stdin", input=data)
            git("update-index", "--add", "--cacheinfo", f"100644,{blob},.publish/{name}", env=env)
        tree = git("write-tree", env=env)
    return git("commit-tree", tree, "-p", source, "-m", f"Stage S-Pen Zoom {version} for {mode}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--notes", type=Path, required=True, help="UTF-8 Markdown release notes")
    parser.add_argument("--publish", action="store_true", help="Publish the verified release on GitHub")
    args = parser.parse_args()
    notes = args.notes.read_bytes()
    if not notes.decode("utf-8").strip() or len(notes) > 16384:
        parser.error("Supply a nonempty Markdown file up to 16 KiB.")
    if not os.getenv("PENZOOM_PROJECT"):
        parser.error("Set PENZOOM_PROJECT to the original external signing directory's parent.")
    if git("remote", "get-url", "--push", "origin").removesuffix(".git") not in (
            "https://github.com/" + REPO, "git@github.com:" + REPO, "ssh://git@github.com/" + REPO):
        parser.error(f"Point origin at {REPO}.")
    source = git("rev-parse", "HEAD")
    if git("status", "--porcelain") or git("ls-remote", "--exit-code", "origin", "refs/heads/main").split()[0] != source:
        parser.error("Use a clean checkout of the current main commit. Keep notes outside the checkout.")
    version = ET.parse(MAIN / "AndroidManifest.xml").getroot().get(ANDROID + "versionName", "")
    check_manifest(version)
    mode = "publish" if args.publish else "verify"
    ref = f"refs/heads/{mode}/v{version}"
    if git("ls-remote", "origin", ref, *(["refs/tags/v" + version] if args.publish else [])):
        parser.error("This staging branch or release tag already exists. Inspect the previous run.")
    subprocess.run(["sh", "tests/run.sh"], cwd=ROOT, check=True)
    subprocess.run([sys.executable, "build.py", "--update"], cwd=ROOT, check=True)
    apk = ROOT / "build" / f"PenZoom-{version}.apk"
    if git("status", "--porcelain") or git("rev-parse", "HEAD") != source:
        parser.error("The source changed while building.")
    commit = stage(source, version, notes, apk, mode)
    # An empty expected value requires a brand-new temporary ref.
    git("push", "--force-with-lease=" + ref + ":", "origin", f"{commit}:{ref}")
    print(f"Staged {mode} for v{version} at {commit}. Check the S-Pen Zoom workflow for the result.")


if __name__ == "__main__":
    main()
