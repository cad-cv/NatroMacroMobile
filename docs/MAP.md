# Map

| Path | What |
|---|---|
| `PLAN.md` | the full plan; section 8 = phases, 8b = test levels |
| `docs/PHASE0.md` | commands to run and what to look for |
| `test.sh` | Level 1 + Level 2 |
| `scripts/level2.py` | drives both test targets through the daemon, compares `sent.log` with `events.log` |
| `scripts/bss.sh` | push / start / stop / pull / any daemon command, from the PC |
| `scripts/level3.py` | installs the dashboard app on the emulator and uses it |
| `viewer/` | dashboard app for the host device: `ViewerActivity` (WebView + setup), `DashboardLink.parse` |
| `testtarget/` | fake game, flavors `one` and `two`; `TargetActivity` logs input, `SplashActivity` launches it |

`daemon/src/main/kotlin/bss/daemon/`:

| File | Key names |
|---|---|
| `Main.kt` | `main`, `Options`, `USAGE`, client side `send` |
| `Daemon.kt` | `Daemon.run`, `command` (every command), `tick` (10 s log + PNG), socket `bssd` |
| `Instance.kt` | one clone: `launch`, `startWalk`, `reviveIfDead`, `report`, `close` |
| `Screen.kt` | virtual display `FLAGS`, `ImageReader`, `savePng` |
| `Keyboard.kt` | `Keys`, `HidReport`, `Uhid`, `UhidKeyboard` (input A), `InjectKeyboard` (input B) |
| `Web.kt` | dashboard server: `WebServer`, `readRequest`, `tailscaleAddress`, `Daemon.snapshot`; page in `src/main/resources/web/index.html` |
| `Mouse.kt` | `move`, `click`, `drag`, `wheel`; touch variants |
| `Shell.kt` | `Shell` (am, pm, pidof), `Stats` (RAM, temperature), `SentLog`, `sleepUntil` |
| `Android.kt` | `prepareProcess`, `FakeContext`, `Hidden` (all reflection) |

On the device: `/data/local/tmp/bss/` holds `bssd.apk`, `daemon.log` and `out/` (`sent.log`, `stats.log`, `shots/`).
`out/` is wiped at every start.
