#!/system/bin/sh
# Starts the daemon on this phone and switches its macros on; does nothing if the daemon already runs. Used by the "Start BSS" app.
# start.args holds the daemon's arguments and is written by "scripts/bss.sh start". The last line it prints begins with OK or ERROR.
DIR=/data/local/tmp/bss
if [ "$(id -u)" = 0 ]; then # some ROMs give a root adb shell; same groups as in scripts/bss.sh
  exec su -g 2000 -G 1004 -G 1007 -G 1011 -G 1015 -G 1028 -G 1078 -G 1079 -G 3001 -G 3002 -G 3003 -G 3006 -G 3009 -G 3011 2000 -c "sh $DIR/up.sh"
fi
running() { pgrep -f 'bss.daemon.Main[K]t start' >/dev/null; }
bss() { CLASSPATH=$DIR/bssd.apk timeout 20 app_process / bss.daemon.MainKt "$@"; }
cd $DIR 2>/dev/null || { echo "ERROR the macro is not installed on this phone"; exit 1; }
[ -s bssd.apk ] && [ -s start.args ] || { echo "ERROR bssd.apk or start.args is missing in $DIR"; exit 1; }
if running; then echo "OK it was already running; nothing changed"; exit 0; fi
args=$(cat start.args)
case "$args" in *"--web tailscale"*) # without it the daemon would run, but without its dashboard
  n=0
  until ip -4 -o addr | grep -qE ' (tun|tailscale)[0-9]* .*inet 100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.'; do
    [ $n = 0 ] && echo "waiting for Tailscale; connect it on this phone"
    n=$((n+1)); [ $n -ge 30 ] && { echo "ERROR Tailscale is not connected on this phone; connect it and tap Start again"; exit 1; }
    sleep 1
  done ;;
esac
echo "starting the daemon"
[ -f daemon.log ] && mv -f daemon.log daemon.old.log
CLASSPATH=$DIR/bssd.apk setsid nohup app_process / bss.daemon.MainKt start $args > daemon.log 2>&1 < /dev/null &
n=0
until bss status >/dev/null 2>&1; do
  n=$((n+1))
  if [ $n -ge 10 ] || { [ $n -ge 3 ] && ! running; }; then echo "ERROR the daemon did not start: $(grep -m1 -iE "error|exception|not |cannot" daemon.log || tail -n 1 daemon.log)"; exit 1; fi
  sleep 1
done
id=0
for word in $args; do
  case "$word" in --*) break ;; esac
  id=$((id+1))
  if bss macro $id on >/dev/null 2>&1; then echo "macro $id is on"; else echo "ERROR macro $id did not start"; exit 1; fi
done
echo "OK started; the accounts join in about a minute"
