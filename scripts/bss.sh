#!/usr/bin/env bash
# Phase 0 control from the PC: scripts/bss.sh <command>. Set SERIAL=<device> if several are connected.
#   push                          build output -> phone
#   start <pkg1> <pkg2> [options] start the daemon in the background; it survives an ADB disconnect
#   log                           follow the daemon log (Ctrl-C only stops following)
#   pull [dir]                    copy PNGs and logs to the PC (default out/)
#   stop                          release all keys, close both apps, remove the displays
#   kill                          emergency stop if "stop" does not answer
#   anything else                 sent to the daemon: status, walk on|off, tap, click, drag, wheel, join, shot ...
set -euo pipefail
cd "$(dirname "$0")/.."
DIR=/data/local/tmp/bss
ADB=(adb ${SERIAL:+-s "$SERIAL"})
RUN="CLASSPATH=$DIR/bssd.apk app_process / bss.daemon.MainKt"
quote() { printf "%q " "$@"; } # keeps links with & and ? intact in the phone's shell

case "${1:-help}" in
  help|-h|--help) sed -n '2,9s/^# \{0,1\}//p' "$0" ;;
  push)
    "${ADB[@]}" shell mkdir -p $DIR
    "${ADB[@]}" push daemon/build/outputs/apk/debug/daemon-debug.apk $DIR/bssd.apk ;;
  start)
    if "${ADB[@]}" shell "pgrep -f 'bss.daemon.Main[K]t start'" >/dev/null; then
      echo "already running; use: $0 stop" >&2; exit 1
    fi
    "${ADB[@]}" shell "cd $DIR; $(quote env CLASSPATH=$DIR/bssd.apk setsid nohup app_process / bss.daemon.MainKt "$@") > daemon.log 2>&1 < /dev/null &"
    sleep 3
    "${ADB[@]}" shell "cat $DIR/daemon.log" ;;
  log) "${ADB[@]}" shell "tail -n 40 -f $DIR/daemon.log" ;;
  pull)
    out=${2:-out}; mkdir -p "$out"
    "${ADB[@]}" pull $DIR/out/. "$out/"; "${ADB[@]}" pull $DIR/daemon.log "$out/" ;;
  stop)
    "${ADB[@]}" shell "$RUN stop"
    "${ADB[@]}" shell "for i in \$(seq 50); do pgrep -f 'bss.daemon.Main[K]t start' >/dev/null || exit 0; sleep 0.2; done
      echo 'still running; use: scripts/bss.sh kill'; exit 1" ;;
  kill) "${ADB[@]}" shell "pkill -9 -f 'bss.daemon.Main[K]t start'" ;;
  *) "${ADB[@]}" shell "$RUN $(quote "$@")" ;;
esac
