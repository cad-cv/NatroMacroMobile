#!/system/bin/sh
# Keeps the processor of a rooted phone fast while a macro is on; started by up.sh, needs root, does nothing without it. "fast.sh off" ends it.
# Roblox waits for one thread after the other, so no core looks busy and Android leaves them slow: 17 fps instead of 24 (F4, 2026-12-31).
# Android sets its own values again all the time, so this writes them every second. Its limits against heat (scaling_max_freq) stay untouched.
DIR=/data/local/tmp/bss
CPU=/sys/devices/system/cpu/cpufreq
[ "$(id -u)" = 0 ] || { echo "OK no root, the processor stays as it is"; exit 0; }
running=$(pgrep -f 'fast[.]sh ru[n]')
if [ "$1" = off ]; then [ -z "$running" ] || kill $running; exit 0; fi # it puts everything back
if [ "$1" != run ]; then
  [ -z "$running" ] || exit 0
  setsid nohup sh $DIR/fast.sh run > $DIR/fast.log 2>&1 < /dev/null &
  exit 0
fi

FAST=""; for d in $CPU/policy*; do [ "$(cat $d/cpuinfo_max_freq)" -gt 2000000 ] && FAST="$FAST $d"; done # not the small cores
was=""; for d in $FAST; do was="$was $(cat $d/scaling_min_freq)"; done
on=0
slow() { set -- $was; for d in $FAST; do echo $1 > $d/scaling_min_freq; shift; done; for p in $games; do echo $p > /dev/cpuset/foreground/cgroup.procs; done 2>/dev/null; on=0; }
trap 'slow; exit 0' HUP INT TERM
n=0; hot=0
while :; do
  if [ $((n % 10)) = 0 ]; then
    t=$(cat /sys/class/power_supply/battery/temp) # tenths of a degree
    if [ $hot = 0 ] && [ "$t" -ge 430 ]; then hot=1; echo "$(date '+%m-%d %T') battery at $t: slower until it is below 400"; fi
    if [ $hot = 1 ] && [ "$t" -lt 400 ]; then hot=0; echo "$(date '+%m-%d %T') fast again"; fi
    games=""; for id in $(cat $DIR/on 2>/dev/null); do p=$(pidof $(cut -d' ' -f$id $DIR/start.args)); games="$games $p"; done
    games=$(echo $games)
  fi
  n=$((n + 1))
  if [ -n "$games" ] && [ $hot = 0 ]; then
    [ $on = 0 ] && echo "$(date '+%m-%d %T') fast for $games"
    on=1
    for d in $FAST; do echo $(($(cat $d/cpuinfo_max_freq) * 4 / 5)) > $d/scaling_min_freq; done
    [ $((n % 10)) = 1 ] && for p in $games; do echo $p > /dev/cpuset/top-app/cgroup.procs; done 2>/dev/null # with the fastest core
  elif [ $on = 1 ]; then echo "$(date '+%m-%d %T') as Android wants it"; slow; fi
  sleep 1
done
