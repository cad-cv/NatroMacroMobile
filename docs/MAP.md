# Map

| Path | What |
|---|---|
| `PLAN.md` | the full plan; section 8 = phases, 8b = test levels |
| `docs/PHASE0.md` | commands to run and what to look for |
| `test.sh` | Level 1 + Level 2 |
| `scripts/level2.py` | drives both test targets through the daemon, compares `sent.log` with `events.log` |
| `scripts/bss.sh` | push / start / stop / pull / any daemon command, from the PC |
| `ksu/bss_autostart/` | KernelSU module: at boot connects Tailscale, starts the daemon and both macros; `scripts/module.sh` packs it to `out/bss_autostart.zip` |
| `scripts/level3.py` | installs the dashboard app on the emulator and uses it |
| `viewer/` | dashboard app for the host device: `ViewerActivity` (WebView + setup), `DashboardLink.parse`; second icon "Start BSS": `StartActivity` (buttons), `Starter` (`here`, `there`, `pair`), `Adb`/`Identity` (adb client and its key), `Ports.open`, `PairReceiver` (code typed into a notification), `KeepAlive` (15-minute check and after a boot) |
| `scripts/up.sh` | on the phone: starts the daemon with `start.args` (written by `bss.sh start`) and the macros; replaces a stuck one, leaves a working one alone; modes `check`, `again`, `keep` (the watcher); last line OK or ERROR |
| `scripts/fast.sh` | on a rooted phone: keeps the processor fast while a macro is on (`off` ends it); started by `up.sh` and by the boot module; log `fast.log` |
| `third_party/natro/` | Natro's patterns, paths and license, unmodified (`COMMIT` says which version), plus the user's DullySetupv2 (nine patterns, paths `gtf-*-dullymain/-dullyalt`; Pine Tree also `gtf-/wf-pinetree-dully`, chosen in `Field.path/home`, and `wf-pinetree-glide` from NatroMacroDev; settings in `engine/.../resources/setups.txt`, read by `Field.Setup`), the user's `Skillet`, `Kettle` (and `KettleMid`, ours) and `ActualPineSkirt` (and `ActualPineSkirtTrim`, ours); packed into the daemon APK |
| `scripts/natro_planters.py` | extracts Natro's planter tables, nectars and presets into `engine/src/main/resources/planters.txt` and `nectar.txt` |
| `scripts/tokens/` | teaching AI gather: `README.md` (all steps), `label.html`, `train.py`, `export.py`, `measure.py` (camera), `test_tokens.py` |
| `scripts/natro_report.py` | extracts Natro's report art into `third_party/natro/images/`, `buffs.txt`, `fields_boosted.txt` and `popstar.txt` |
| `scripts/test_report.py` | emulator: draws the demo report and posts it to a fake Discord; 6 checks, a few seconds |
| `scripts/letters.py` | cuts letter shapes out of real item names into `engine/src/main/resources/letters.txt` |
| `scripts/natro_fields.py` | extracts Natro's field defaults and sizes into `engine/src/main/resources/fields.txt` |
| `testtarget/` | fake game, flavors `one` and `two`; `TargetActivity` logs input, `SplashActivity` launches it |

`ahk/src/main/kotlin/bss/ahk/` (plain Kotlin): `Lexer`, `Parser`, `Ast`, `Interpreter`, `Send` (key strings), `Timing` (exact sleeps),
`Host` (what a script can do), `NatroVars` (Natro's global variables).

`engine/src/main/kotlin/bss/engine/` (plain Kotlin, tested on the PC):

| File | Key names |
|---|---|
| `Ports.kt` | `Clock`, `Input`, `Eyes`, `Frame`: what the phone provides |
| `Speed.kt` | `Speed`, `Buffs`: Natro's movement speed formula |
| `ScriptHost.kt` | walking by distance, waits out game freezes (`GameStalled`); `watch` looks around during a walk, `letGo` |
| `Signs.kt` | `Signs.read`: blue/red action signs; templates in `resources/signs/` |
| `Health.kt` | `Health.read` (health bar at the top right, only there while hurt), `Health.died` (a low bar vanished); `Died` ends a pattern |
| `Glitter.kt` | `Glitter.due/look/use`: the leader extends a boost with a glitter from the hotbar in its last minute (`GlitterSlot`) |
| `Snowflakes.kt` | `Snowflakes.look`: a snowflake every `SnowflakeSecs` while the leader makes honey (`SnowflakeSlot`); the news travels by `Sync.honey` and the command `honey` |
| `CoolBreeze.kt` | `CoolBreeze.run`: the one timer that lets the chosen clones use a snowflake in turn, `state` for the dashboard; `BreezeTap.use`: one clone's tap on its slot (`CoolBreezeSlot`), beside the macro |
| `Enzymes.kt` | `Enzymes.look/use`: enzymes from the hotbar every `EnzymesMins` while a boost is on, in the field and at the hive (`EnzymesSlot`) |
| `Hotbar.kt` | `Hotbar.look/use`: an item from hotbar slot 2-7 every `HotbarMins<n>` minutes, in the field, at the hive or both (`HotbarWhile<n>`) |
| `FieldDice.kt` | `FieldDice.look`: rolls field dice (`DiceSlot`) until the field we gather in, or any blue field for everybody (`DiceFor`), is boosted, at most `DiceLimit` in 15 minutes |
| `SlotTap.kt` | `SlotTap.tap/answer`: one tap on a hotbar slot and the look if it worked, for the two above |
| `Hud.kt` | `Hud.visible` (is the game on screen), `Hud.bag` (fill of the pollen bar), menus, `question` (Yes/No box), `refused` (red message) |
| `Options.kt` | `Options`: every setting with Natro's name, range and default; the dashboard draws itself from it |
| `Jobs.kt` | `Jobs.due`: which dispenser or booster trip is next; `Macro.visit` makes it; `upcoming`: the list for the dashboard |
| `TadSync.kt` | tad sync: `Boost`, `TadSync.field` (settings for a boosted field); `Macro.called`, `hop`, `announce` act on it |
| `Messages.kt` | `Messages.boosted` identifies the boosted field and `Messages.outsideField` reads the sprinkler warning. Letter shapes live in `resources/message_letters.txt` (`scripts/message_letters.py`) |
| `Letters.kt` | `Letters.score`: compares text on screen with a name by letter shapes; for `Titles` and `Messages` |
| `Camera.kt` | `Camera.setClassic` after joining, `Camera.read`: the camera row of Roblox's menu; words in `resources/camera.txt` (`scripts/camera_words.py`) |
| `Absence.kt` | `Absence.seen`, `restarted`: moves planter times and restarts the Wealth Clock's hour after time out of the game |
| `Overview.kt` | `Overview`: step of the round from the status text, planters in the ground, when the bag is full enough (all for the dashboard) |
| `Titles.kt` | `Titles.read`, `match`: item names in the inventory; shapes in `resources/letters.txt` |
| `Inventory.kt` | `Inventory.find`, `take`: open, scroll, drag an item into the game |
| `Planters.kt` | `Planters`: names, bonuses and grow times per field |
| `Gardener.kt` | `Gardener.work`: one planter trip (place, harvest, or answer "No"), manual cycles or automatic; `passing`: harvest while gathering |
| `Honey.kt` | `Honey.look/read`: the honey counter, 4 to 15 digits, also the digit under Roblox's headphones button; shapes in `resources/honey.txt`. `HoneyCheck.believe`: big changes only after three looks |
| `BuffIcons.kt` | `BuffIcons.read`, `popStarCharging`: buffs for the hourly report, matched with Natro's icons in `resources/buffs.txt` and, for boosted fields, `fields_boosted.txt` (`scripts/natro_report.py`) |
| `Hourly.kt` | `Hourly.sample/honey/status/finish`: the sums of one hour (60 minutes in the game without a break, not a clock hour) and the session; `Report`; `Hourly.short` = Natro's FormatNumber |
| `Nectar.kt` | `Nectar.read`: levels from the icons; `NectarPlan.next`: what to plant next (Natro's Planters+); presets in `resources/nectar.txt` |
| `BuffReader.kt` | `BuffReader.read`: haste stacks and coconut haste; shapes in `resources/haste.txt`, `digits.txt` |
| `Fields.kt` | `Field`: defaults, walk to the sprinkler spot, `sprinklerSteps` by type, `recenter` (drift), camera turns, pattern variables |
| `Travel.kt` | `gotoCannon`, `arrived`, `findHive`, `respawn`, `claimHive` |
| `Macro.kt` | `Macro.run`: the whole loop and its recovery; `Session` |
| `Tokens.kt` | AI gather: `Tokens.aside` chooses the token to step aside for; `View`: screen to ground and back; kinds and priorities in `resources/tokens.txt` |
| `Trail.kt` | `Trail`: where the character stands since the start of the lap, reckoned from the keys; camera tilt and heading |
| `TokenPicture.kt` | `TokenPicture.shrink/find`: input and output of the token model, the same as in `scripts/tokens/net.py` |

`FakeBeeSwarm` and `FakeGarden` (tests) are a painted fake game for whole-loop tests in `MacroTest` and `PlantersTest`.
Tests use strips of real screenshots in `engine/src/test/resources/` (cut so that no player names are in them).

`daemon/src/main/kotlin/bss/daemon/`:

| File | Key names |
|---|---|
| `Main.kt` | `main`, `Options`, `USAGE`, client side `send` |
| `Daemon.kt` | `Daemon.run`, `command` (every command), `tick` (10 s log + PNG), socket `bssd` |
| `Panel.kt` | `Panel.look/set`: the power button while a macro runs, the phone's screen dark but Android awake; `AndroidPower`; command `panel <id> on|off` |
| `PowerKey.kt` | `PowerKey`: hears the real power button and finds presses that Android forgot because of a key of the macro |
| `Port.kt` | `Port`: the dashboard's listening port, opens itself again |
| `Alive.kt` | `Android.lost`, `giveUp`: Android restarted under the daemon; `Wanted`: file `on`, the macros that should be on |
| `Instance.kt` | one clone: `launch`, `startWalk`, `reviveIfDead`, `report`, `close` |
| `Screen.kt` | virtual display `FLAGS`, `ImageReader`, `savePng` |
| `Keyboard.kt` | `Keys`, `HidReport`, `Uhid`, `UhidKeyboard` (input A), `InjectKeyboard` (input B) |
| `MacroRunner.kt` | runs scripts and the macro per instance, `Settings` (`/data/local/tmp/bss/config/<package>.ini`, Natro's names), `NatroFiles` |
| `SavedValues.kt` | `SavedValues.load/save`: the settings file and its synced backup `.bak`, used if a reboot wiped the file |
| `Web.kt` | dashboard server: `WebServer`, `FILES` (what it serves), `readRequest`, `tailscaleAddress` |
| `Peers.kt` | `Peers`, `Peer`: accounts on other phones, shown and controlled on this dashboard; tested by `test_peer` in `level2.py` |
| `Sync.kt` | tad sync: the current boost for all clones; `Peers.tell` passes it on (command `sync <Field> <seconds>`) |
| `Breeze.kt` | `Breeze`: thread and saved settings of the Cool Breeze timer (`config/cool-breeze.ini`), commands `breeze` (switch, seconds, clones) and `flake <id> ready|use` (one turn, also on other phones through `Peers`) |
| `Snapshot.kt` | `/status`: `Daemon.snapshot`, `Gauges` (bag and nectar from a few screen rows, at most once a second) |
| `Reporter.kt` | `Reporter`: looks every 6 s while the macro is on, sends the hourly report and messages; command `report <id> [send]` |
| `Reports.kt` | `Reports.save/list/picture`: the hourly reports of the last 7 days per clone in `/data/local/tmp/bss/reports/<package>/`; web: `/reports`, `/report` |
| `Chart.kt`, `ChartSide.kt` | `Chart.png`: draws the report with Natro's layout; right column in `ChartSide`; `demoReport` (`MainKt demo-report <file> [link]`) |
| `Discord.kt` | `Discord.message/picture/pictureNow`: webhook posts in the background; never logs the link |
| `Mouse.kt` | `move`, `click`, `drag`, `wheel`; touch variants |
| `daemon/.../Touch.kt` | `Touch` (several fingers), `Stick` (W A S D on the game's on-screen stick; `Input.stick`, setting `TouchWalk`); where the stick is: `engine/.../Ring.kt`, `Ring.find` |
| `TokenModel.kt`, `LiteRt.kt` | `TokenModel.eyes`: the token model, one thread for all clones; `LiteRt.open` loads the native library; `tryModel` (`MainKt tokens`): speed test beside the daemon |
| `Collector.kt` | `collect <id> on|off`: saves pictures while gathering, to teach the model |
| `Shell.kt` | `Shell` (am, pm, pidof, `noticeKeyboard`), `Stats` (RAM, temperature), `SentLog`, `sleepUntil` |
| `Android.kt` | `prepareProcess`, `FakeContext`, `Hidden` (all reflection) |

The dashboard page, `daemon/src/main/resources/web/`: `index.html`, `style.css` (flat look, colors as variables, light and dark), `app.js` (key, requests,
`show` for the views, status loop, live pictures), `overview.js` (`drawClone`, `drawBand`), `settings.js` (tabs and forms over the `/settings` list), `reports.js` (`openReports`, `choose`, `zoom`: the kept hourly reports),
`control.js` (full-screen control: touches, wheel, keys). Font: `third_party/rubik/`.

On the device: `/data/local/tmp/bss/` holds `bssd.apk`, `daemon.log` and `out/` (`sent.log`, `stats.log`, `shots/`).
`out/` is wiped at every start. AI gather: `model/` (`tokens.tflite`, `tokens.names`, `tokens.view`) and `tokens/` (collected pictures and `spots.csv`; private, they show names and chat).
