#!/bin/sh
set -eu
cd "$(dirname "$0")"
out=$(mktemp -d "${TMPDIR:-/tmp}/penzoom-practice.XXXXXXXX")
trap 'rm -rf "$out"' EXIT
trap 'exit 1' INT TERM HUP
javac --release 17 -proc:none -d "$out" ../../app/src/main/java/dev/penzoom/PracticeInput.java MotionEvent.java PracticeInputTest.java
java -ea -cp "$out" dev.penzoom.PracticeInputTest
