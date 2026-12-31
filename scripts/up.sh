#!/system/bin/sh
# Starts the daemon on this phone and switches macros on. A daemon that works is left alone, one that is stuck is replaced.
#   up.sh          the "Start BSS" button: all macros on
#   up.sh check    the app, every 15 minutes and after a reboot: only if macros should be on (file "on") and the daemon is gone or stuck
#   up.sh again    the watcher: like check, but waits for Android
#   up.sh keep     the watcher itself: runs beside the daemon and starts it again when it is gone
# start.args holds the daemon's arguments and is written by "scripts/bss.sh start". The last line it prints begins with OK or ERROR.
DIR=/data/local/tmp/bss
if [ "$(id -u)" = 0 ]; then # some ROMs give a root adb shell; same groups as in scripts/bss.sh
  [ -f $DIR/fast.sh ] && sh $DIR/fast.sh
  exec su -g 2000 -G 1004 -G 1007 -G 1011 -G 1015 -G 1028 -G 1078 -G 1079 -G 3001 -G 3002 -G 3003 -G 3006 -G 3009 -G 3011 2000 -c "sh $DIR/up.sh $1"
fi
MODE=${1:-button}
running() { pgrep -f 'bss.daemon.Main[K]t start' >/dev/null; }
bss() { CLASSPATH=$DIR/bssd.apk timeout 20 app_process / bss.daemon.MainKt "$@"; }
born() { s=$(cat /proc/$1/stat 2>/dev/null) || return 1; set -- ${s##*) }; shift 19; echo "$1"; } # when a process began, in ticks since the boot
works() { # running, not older than Android itself (which can restart without the phone), and it answers
  d=$(born "$(pgrep -f 'bss.daemon.Main[K]t start' | head -n 1)") && a=$(born "$(pidof system_server)") || return 1
  [ "$d" -gt "$a" ] && bss status 2>/dev/null | tail -n 1 | grep -q '^OK'
}
android_up() { [ "$(getprop sys.boot_completed)" = 1 ] && service check activity 2>/dev/null | grep -q ': found' && dumpsys user 2>/dev/null | grep -q RUNNING_UNLOCKED; }
cd $DIR 2>/dev/null || { echo "ERROR the macro is not installed on this phone"; exit 1; }
[ -s bssd.apk ] && [ -s start.args ] || { echo "ERROR bssd.apk or start.args is missing in $DIR"; exit 1; }
if [ "$MODE" = keep ]; then
  for p in $(pgrep -f 'up[.]sh keep'); do [ "$p" = $$ ] || kill -9 "$p" 2>/dev/null; done # -9: else it lives on until its sleep is over
  while sleep 15; do
    if [ -s on ] && ! running; then echo "$(date '+%m-%d %T') the daemon is gone"; sh up.sh again; fi
  done
fi
[ -n "$(find starting -maxdepth 0 -mmin +40 2>/dev/null)" ] && rmdir starting
mkdir starting 2>/dev/null || { echo "OK it is being started already"; exit 0; }
trap 'rmdir $DIR/starting' EXIT
trap 'exit 1' HUP INT TERM
on=$(cat on 2>/dev/null)
if [ "$MODE" != button ] && [ -z "$on" ]; then echo "OK no macro should be on"; exit 0; fi
if [ "$MODE" = again ]; then
  sleep 5; n=0
  until android_up; do n=$((n+1)); [ $n -ge 360 ] && { echo "ERROR Android did not come back"; exit 1; }; sleep 5; done
  sleep 15 # until Wi-Fi and Tailscale are back
fi
switch_on() { # $1: the numbers of the macros
  for id in $1; do
    r=$(bss macro $id on 2>&1); case "$r" in *busy*) echo "macro $id was on already" ;; *OK*) echo "macro $id is on" ;; *) echo "ERROR macro $id did not start"; exit 1 ;; esac
  done
}
all() { id=0; for word in $(cat start.args); do case "$word" in --*) break ;; esac; id=$((id+1)); echo $id; done; }
[ "$MODE" = button ] && on=$(all)
if running; then
  if works; then
    [ "$MODE" = button ] && switch_on "$on"
    if [ "$MODE" = button ]; then case "$(cat start.args)" in *"--web tailscale"*) # the daemon opens its port again by itself within seconds
      n=0
      until ip=$(ip -4 -o addr | grep -E ' (tun|tailscale)[0-9]* ' | grep -oE 'inet 100[.][0-9.]*' | cut -c6- | head -n 1); [ -n "$ip" ] && nc -z -w 2 "$ip" 8720 2>/dev/null; do
        n=$((n+1)); [ $n -ge 12 ] && { echo "ERROR the macro works, but the dashboard cannot reach it: connect Tailscale on this phone"; exit 1; }; sleep 1
      done ;;
    esac; fi
    echo "OK it is running and works"; exit 0
  fi
  echo "it was stuck; replacing it"
  pkill -9 -f 'bss.daemon.Main[K]t start'; sleep 2
fi
args=$(cat start.args)
case "$args" in *"--web tailscale"*) # without it the daemon would run, but without its dashboard
  n=0
  until ip -4 -o addr | grep -qE ' (tun|tailscale)[0-9]* .*inet 100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.'; do
    [ $n = 0 ] && echo "waiting for Tailscale; connect it on this phone"
    n=$((n+1)); [ $n -ge $([ "$MODE" = button ] && echo 30 || echo 300) ] && { echo "ERROR Tailscale is not connected on this phone; connect it and tap Start again"; exit 1; }
    sleep 1
  done ;;
esac
echo "starting the daemon"
[ -f daemon.log ] && mv -f daemon.log daemon.old.log
CLASSPATH=$DIR/bssd.apk setsid nohup app_process / bss.daemon.MainKt start $args > daemon.log 2>&1 < /dev/null &
if [ "$MODE" != again ]; then # not "|| ... &": that puts a second shell in the background, which holds the connection open
  setsid nohup sh up.sh keep > keep.log 2>&1 < /dev/null &
fi
n=0
until bss status >/dev/null 2>&1; do
  n=$((n+1))
  if [ $n -ge 10 ] || { [ $n -ge 3 ] && ! running; }; then echo "ERROR the daemon did not start: $(grep -m1 -iE "error|exception|not |cannot" daemon.log || tail -n 1 daemon.log)"; exit 1; fi
  sleep 1
done
switch_on "$on"
echo "OK started; the accounts join in about a minute"
