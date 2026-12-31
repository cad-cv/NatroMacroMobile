#!/system/bin/sh
# KernelSU runs this as root at every boot: connects Tailscale, starts the daemon, switches both macros on.
# Build with scripts/module.sh. The daemon itself (bssd.apk) comes from "scripts/bss.sh push". Log: $DIR/boot.log
DIR=/data/local/tmp/bss
START="com.roblox.client0 com.roblox.client1 --no-walk --stagger 0"
MACROS="1 2"
VPN_TRIES=40 # one every 15 s; after that the macro starts without the dashboard

B=/system/bin # full paths: KernelSU's shell would use its own busybox versions
# uid 2000 with the groups of a normal adb shell, as in scripts/bss.sh; plain "su 2000" has no uhid group (3011)
as_shell() { $B/su -g 2000 -G 1004 -G 1007 -G 1011 -G 1015 -G 1028 -G 1078 -G 1079 -G 3001 -G 3002 -G 3003 -G 3006 -G 3009 -G 3011 2000 -c "$1"; }
bss() { as_shell "CLASSPATH=$DIR/bssd.apk $B/timeout 20 app_process / bss.daemon.MainKt $1"; }
say() { echo "$($B/date '+%m-%d %H:%M:%S') $1"; }
running() { $B/pgrep -f 'bss.daemon.Main[K]t start' >/dev/null; }
vpn_up() { $B/ip -4 -o addr | $B/grep -qE ' (tun|tailscale)[0-9]* .*inet 100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.'; }

connect_vpn() {
  n=0
  until vpn_up; do
    [ $n -ge $VPN_TRIES ] && return 1
    # 32 = also when the app was force-stopped
    $B/am broadcast -f 32 -a com.tailscale.ipn.CONNECT_VPN -n com.tailscale.ipn/.IPNReceiver >/dev/null 2>&1
    n=$((n+1)); $B/sleep 15
  done
}

start_daemon() {
  as_shell "cd $DIR || exit 1
    CLASSPATH=$DIR/bssd.apk setsid nohup app_process / bss.daemon.MainKt start $START $1 > daemon.log 2>&1 < /dev/null &"
  n=0
  until bss status >/dev/null 2>&1; do
    n=$((n+1)); [ $n -ge 20 ] && return 1
    $B/sleep 3
  done
}

main() {
  say "booted"
  [ -f $DIR/bssd.apk ] || { say "ERROR no $DIR/bssd.apk; run scripts/bss.sh push"; return 1; }
  if running; then say "the daemon is already running; nothing to do"; return 0; fi
  $B/pgrep -f 'bss[.]py' >/dev/null && say "WARNING bss.py is running too; turn off the bss_boot module"
  $B/input keyevent KEYCODE_WAKEUP; $B/wm dismiss-keyguard

  if connect_vpn; then say "Tailscale is connected"; web="--web tailscale"
  else say "ERROR Tailscale did not connect; starting without the dashboard"; web=""; fi

  [ ! -f $DIR/daemon.log ] || $B/cp -f $DIR/daemon.log $DIR/daemon.prev.log # what happened before the reboot
  for try in 1 2 3; do
    start_daemon "$web" && break
    say "ERROR the daemon did not start (try $try), see daemon.log"
    $B/pkill -9 -f 'bss.daemon.Main[K]t start'
    [ $try = 3 ] && return 1
    $B/sleep 20
  done
  say "daemon started"
  [ ! -f $DIR/fast.sh ] || $B/sh $DIR/fast.sh # needs root, so not through as_shell
  as_shell "cd $DIR; setsid nohup sh up.sh keep > keep.log 2>&1 < /dev/null &" # starts it again if it ends by itself
  for id in $MACROS; do
    for try in 1 2 3 4 5; do
      if bss "macro $id on" >/dev/null 2>&1; then say "macro $id is on"; continue 2; fi
      $B/sleep 5
    done
    say "ERROR macro $id did not start"
  done
}

until [ "$($B/getprop sys.boot_completed)" = 1 ] && [ "$($B/getprop sys.user.0.ce_available)" = true ]; do $B/sleep 3; done
$B/sleep 20 # let the launcher and Wi-Fi settle
main > $DIR/boot.log 2>&1
