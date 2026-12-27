#!/bin/sh
set -eu
cd "$(dirname "$0")"
suite=$(pwd)
src="$suite/../../app/src/main/java/dev/penzoom"
out=$(mktemp -d "${TMPDIR:-/tmp}/penzoom-gestures.XXXXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 1' INT TERM HUP
cd "$out"
python3 "$suite/stubs.py"
mkdir classes
find stub -name '*.java' -print > stubs
javac -d classes -proc:none --release 17 @stubs "$src/ZoomService.java" "$src/Pinch.java" "$src/PinchGuide.java" \
    "$src/PenFrames.java" "$src/TipTracker.java" "$src/Gestures.java" "$src/AppRules.java" "$src/PenFilter.java" "$src/Options.java" "$suite/ServiceTest.java"
java -ea -cp classes dev.penzoom.ServiceTest
mkdir bridge
javac -d bridge -cp classes -proc:none --release 17 "$src/ForegroundApp.java" "$src/PenBridge.java" "$suite/BridgeTest.java"
java -ea -cp bridge:classes dev.penzoom.BridgeTest
