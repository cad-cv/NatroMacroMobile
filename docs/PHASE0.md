# Phase 0: commands and checklist

Run everything from the repo root on the VPS (or any PC with adb). The phone needs no root for this:
`adb shell` already is uid 2000.

## 1. Connect the phone (once)

```bash
export ANDROID_HOME=~/android-sdk PATH=~/android-sdk/platform-tools:$PATH
curl -fsSL https://tailscale.com/install.sh | sh && sudo tailscale up   # on the VPS
```

Phone: install Tailscale, sign in to the same account, turn on USB debugging. Then open ADB over the network,
from a rooted terminal on the phone:
`su -c 'setprop service.adb.tcp.port 5555; stop adbd; start adbd'` (a reboot turns it off again).

```bash
adb connect <phone tailscale ip>:5555      # accept the prompt on the phone
export SERIAL=<phone tailscale ip>:5555    # needed if the emulator is also running
```

## 2. Build, then Level 2 on the F4 (about 1 minute)

```bash
./test.sh        # builds, unit tests, lint, installs both test targets, runs scripts/level2.py
```

Keep the phone unlocked and do not touch it. Go on only when it ends with `0 failed`.

## 3. Prepare the clones

1. Open each clone normally on the phone, log in (a different alt in each), set graphics to lowest, close it.
2. Find the package names and check that the versions match:
   ```bash
   adb -s $SERIAL shell pm list packages -U | grep -i -e roblox -e blox
   adb -s $SERIAL shell dumpsys package <pkg> | grep versionName
   ```
3. `adb -s $SERIAL shell am memory-limiter status`. If it is not "disabled", exempt each clone:
   `adb -s $SERIAL shell am memory-limiter ignore <uid>` (`ignore none` undoes it).

## 4. Run the clones

```bash
scripts/bss.sh push
scripts/bss.sh start <pkg1> <pkg2> --no-walk      # second clone starts 30 s after the first
scripts/bss.sh log                                # wait for "ready" (about 35 s), then Ctrl-C
scripts/bss.sh join 1 'roblox://placeId=1537690962'   # or a private server link, in quotes
scripts/bss.sh join 2 'roblox://placeId=1537690962'
scripts/bss.sh pull                               # look at out/shots/: is each one standing in the game?
scripts/bss.sh walk on                            # 1: W/S, 2: A/D, 2 s each way, at the same time
scripts/bss.sh log                                # Ctrl-C stops following, not the daemon
```

A dialog in the way: read x/y off the PNG (its pixels are click coordinates), then `scripts/bss.sh click 1 480 300`.
Now open another app on the phone and leave it for 30 minutes. The screen stays on by
itself; **do not press the power button**, because the next macro key wakes the phone and that key press is lost.

## Dashboard

Add `--web tailscale` to `start`, then `scripts/bss.sh web` prints the link. Open it on any device in the same Tailscale
network. The part after `#` is the key: whoever has the link controls both accounts, so do not share it. For a new key,
delete `/data/local/tmp/bss/web.key` and restart. "Take control" stops that clone's macro and walking and sends your taps and keys;
when you leave, choose whether the macro starts again.

As an app: install `viewer/build/outputs/apk/debug/viewer-debug.apk` on the host device (not the F4) and paste the same
link once. Back opens a menu to reload or change the link.

## 5. Mouse and camera

```bash
scripts/bss.sh walk off
scripts/bss.sh tap 1 ,          # camera left?      scripts/bss.sh tap 1 .
scripts/bss.sh click 1 480 270  # add "right" for the right button, "touch" to send a finger instead
scripts/bss.sh drag 1 300 270 660 270 600           # from, to, milliseconds; "touch" works here too
scripts/bss.sh wheel 1 480 270 3                    # -3 is the other way
scripts/bss.sh shot 1                               # before and after each, then: scripts/bss.sh pull
```

## 6. Finish

```bash
scripts/bss.sh stop && scripts/bss.sh pull          # logs and PNGs land in out/
```

If UHID keys do nothing in Roblox, repeat steps 4-5 with `start ... --inject` (input B).

## Checklist

| Look for | Where | Good |
|---|---|---|
| Two separate displays | `log` | `display=` differs and is not 0; never `WARN:app-is-on-display` |
| Both games render | `log` | `fps` steady at 25 or more; never `WARN:frozen` |
| Both move at once | `out/shots/` | 1 moves forward/back, 2 left/right, in the same minutes |
| No crossed keys | `out/shots/` | 1 never strafes, 2 never walks forward; the app you use gets no typing |
| No crash | `log` | `restarts=0` after 30 minutes |
| No disconnect | last PNGs | still in the game, no dialog |
| Touch thumbstick | PNGs | hidden while keys are used (note either way) |
| `,` and `.` | before/after PNGs | camera turns (note either way) |
| Click, drag, wheel | before/after PNGs | button reacts, camera or item drags, zoom changes; if not, try `touch` |
| RAM | `log` | `ramFreeMb` stays above ~500; `swapMb` not climbing all the time |
| Heat | `log` | `throttle=` 0 to 2; fps not falling as temperature rises |
| Clean stop | phone | no game jumps onto the screen, no stuck keys |

Phase 0 passes when the first six rows hold for 30 minutes.
