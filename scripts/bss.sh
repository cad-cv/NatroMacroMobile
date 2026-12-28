#!/usr/bin/env bash
# Phase 0 control from the PC: scripts/bss.sh <command>. Set SERIAL=<device> if several are connected.
#   push                          build output -> phone
#   start <pkg1> <pkg2> [options] start the daemon in the background; it survives an ADB disconnect
#   log                           follow the daemon log (Ctrl-C only stops following)
#   pull [dir]                    copy PNGs and logs to the PC (default out/)
#   web                           print the dashboard link (needs start ... --web tailscale); keep it private
#   stop                          release all keys, close both apps, remove the displays
#   kill                          emergency stop if "stop" does not answer
#   anything else                 sent to the daemon: status, walk on|off, tap, click, drag, wheel, join, shot ...
set -euo pipefail
cd "$(dirname "$0")/.."
DIR=/data/local/tmp/bss
ADB=(adb ${SERIAL:+-s "$SERIAL"})
RUN="CLASSPATH=$DIR/bssd.apk app_process / bss.daemon.MainKt"
quote() { printf "%q " "$@"; } # keeps links with & and ? intact in the phone's shell

# Runs a command on the phone as uid 2000. Some ROMs give a root adb shell; plain "su 2000" would then lack
# the uhid group, so pass the groups a normal adb shell has.
GROUPS_ARG="-g 2000 $(printf -- '-G %s ' 1004 1007 1011 1015 1028 1078 1079 3001 3002 3003 3006 3009 3011)"
as_shell() {
  if [ "$("${ADB[@]}" shell id -u)" = 0 ]; then "${ADB[@]}" shell "su $GROUPS_ARG 2000 -c $(quote "$1")"
  else "${ADB[@]}" shell "$1"; fi
}

case "${1:-help}" in
  help|-h|--help) sed -n '2,10s/^# \{0,1\}//p' "$0" ;;
  push)
    as_shell "mkdir -p $DIR"
    "${ADB[@]}" push daemon/build/outputs/apk/debug/daemon-debug.apk $DIR/bssd.apk
    "${ADB[@]}" push scripts/up.sh $DIR/up.sh ;;
  start)
    if as_shell "pgrep -f 'bss.daemon.Main[K]t start'" >/dev/null; then
      echo "already running; use: $0 stop" >&2; exit 1
    fi
    as_shell "cd $DIR; $(quote env CLASSPATH=$DIR/bssd.apk setsid nohup app_process / bss.daemon.MainKt "$@") > daemon.log 2>&1 < /dev/null &"
    as_shell "echo $(quote "${*:2}") > $DIR/start.args" # for up.sh and the "Start BSS" app
    as_shell "cd $DIR; setsid nohup sh up.sh keep > keep.log 2>&1 < /dev/null &"
    sleep 3
    as_shell "cat $DIR/daemon.log" ;;
  log) as_shell "tail -n 40 -f $DIR/daemon.log" ;;
  web)
    line=$(as_shell "grep -o 'dashboard on [0-9.:]*' $DIR/daemon.log" || true)
    [ -n "$line" ] || { echo "no dashboard; start with: --web tailscale" >&2; exit 1; }
    echo "http://${line#dashboard on }/#$(as_shell "cat $DIR/web.key")" ;;
  pull)
    out=${2:-out}; mkdir -p "$out"
    "${ADB[@]}" pull $DIR/out/. "$out/"; "${ADB[@]}" pull $DIR/daemon.log "$out/" ;;
  stop)
    as_shell "$RUN stop"
    as_shell "for i in \$(seq 50); do pgrep -f 'bss.daemon.Main[K]t start' >/dev/null || exit 0; sleep 0.2; done
      echo 'still running; use: scripts/bss.sh kill'; exit 1" ;;
  kill) as_shell "rm -f $DIR/on; pkill -9 -f 'bss.daemon.Main[K]t start'" ;;
  *) as_shell "$RUN $(quote "$@")" ;;
esac
