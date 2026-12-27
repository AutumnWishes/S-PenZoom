#!/bin/sh
set -eu
cd "$(dirname "$0")"
src=../app/src/main/java/dev/penzoom
out=$(mktemp -d "${TMPDIR:-/tmp}/penzoom-tests.XXXXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 1' INT TERM HUP
javac --release 17 -proc:none -d "$out" "$src/Gestures.java" "$src/AppRules.java" "$src/PenFilter.java" "$src/Pinch.java" "$src/PenFrames.java" "$src/TipTracker.java" PenFilterTest.java GeometryTest.java TipTrackerTest.java
java -ea -cp "$out" dev.penzoom.PenFilterTest
java -ea -cp "$out" dev.penzoom.GeometryTest
java -ea -cp "$out" dev.penzoom.TipTrackerTest
sh stream/run.sh
sh gestures/run.sh
sh practice/run.sh
