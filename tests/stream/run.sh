#!/bin/sh
# JVM-only test doubles. No Android SDK, connected device or input access.
set -eu
cd "$(dirname "$0")"
src=../../app/src/main/java/dev/penzoom
out=$(mktemp -d "${TMPDIR:-/tmp}/pen-zoom-stream.XXXXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 1' INT TERM HUP
javac --release 17 -proc:none -d "$out" "$src/Pinch.java" "$src/LiveOutput.java" "$src/PenFilter.java" "$src/TipTracker.java" "$src/PracticeInput.java" \
    android/os/*.java android/view/*.java android/hardware/input/*.java StreamTest.java
java -ea -cp "$out" dev.penzoom.StreamTest
