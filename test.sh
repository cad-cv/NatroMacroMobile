#!/usr/bin/env bash
# Runs the test levels of PLAN.md 8b that exist so far. Exits non-zero on any failure.
#   Level 1: unit tests + lint (PC only).  Level 2: scripts/level2.py on a device or emulator.
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
./gradlew -q :daemon:assembleDebug :testtarget:assembleDebug :daemon:testDebugUnitTest :daemon:lintDebug :testtarget:lintOneDebug
echo "PASS  Level 1: build, unit tests, lint"
if adb ${SERIAL:+-s "$SERIAL"} get-state >/dev/null 2>&1; then
  python3 scripts/level2.py ${SERIAL:+-s "$SERIAL"}
else
  echo "WARNING: no phone connected (or several; set SERIAL). Level 2 was SKIPPED."
fi
