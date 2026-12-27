#!/usr/bin/env bash
# Runs the test levels of PLAN.md 8b that exist so far. Exits non-zero on any failure.
#   Level 1: unit tests + lint (PC only).  Level 2: scripts/level2.py on a device or emulator.
#   Level 3: scripts/level3.py, the dashboard app, on an emulator.
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
./gradlew -q :ahk:test :engine:test :daemon:assembleDebug :testtarget:assembleDebug :daemon:testDebugUnitTest :daemon:lintDebug :testtarget:lintOneDebug \
  :viewer:assembleDebug :viewer:testDebugUnitTest :viewer:lintDebug
echo "PASS  Level 1: build, unit tests, lint"
if adb ${SERIAL:+-s "$SERIAL"} get-state >/dev/null 2>&1; then
  python3 scripts/level2.py ${SERIAL:+-s "$SERIAL"}
  device=$(adb ${SERIAL:+-s "$SERIAL"} get-serialno)
  case "$device" in
    emulator-*) python3 scripts/level3.py -s "$device" ;;
    *) echo "WARNING: Level 3 (dashboard app) runs on an emulator only. SKIPPED." ;;
  esac
else
  echo "WARNING: no phone connected (or several; set SERIAL). Level 2 was SKIPPED."
fi
