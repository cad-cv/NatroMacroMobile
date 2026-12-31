# BSS Android macro: Natro patterns + multi-instance

Implementation plan for Claude Code.

**Goal:** an Android macro for Bee Swarm Simulator that runs NatroMacro's `.ahk` patterns and paths unmodified through a small AHK v2 interpreter, driving 2+ Roblox instances at once. AI gathering came after version 1, as an option on top of the patterns (`docs/DECISIONS.md`, 2026-12-31).

**Targets**

| | Phone | Server |
|---|---|---|
| Device | POCO F4, Snapdragon 870, 6 GB RAM, rooted, Android 17 ROM (API 37) | redroid containers on AWS Graviton |
| Instances | 2 (hard target), 3 (stretch) | 6+ |
| Isolation | cloned APK (own package name) + virtual display per instance | one container per instance |

**Verdict:** feasible. The parser is the easy part. The two real risks are keyboard input reaching two Roblox windows at once (Phase 0) and route drift, because Natro's walking depends on reading haste from the screen (Phase 3).

Labels used below: **[src]** = read in source code or official docs. **[infer]** = reasoned, not tested. Test every [infer] item before building on it.

### Decisions (locked)

| Topic | Decision |
|---|---|
| First target | POCO F4 with 2 clones. redroid comes last. |
| Display | Off-screen, tap to view. Split screen is only a fallback. |
| Travel | `MoveMethod = "cannon"` with glider. Walking is only a fallback. |
| Version 1 | gather, convert, rejoin, **dispensers, boosters, planters** |
| Not in version 1 | quests, bug runs, bosses, memory match, stickers, AI gather (added later) |

---

## 1. Rules for Claude Code

1. Do Phase 0 first. Do not write the app until it passes.
2. Load Natro's `.ahk` files from disk unmodified. Never hand-convert them.
3. Natro is GPL-3. This project ships its files, so license the project GPL-3 and keep the credits.
4. Screen reading and input only. No Roblox memory access, code injection or detection evasion. The clones are supplied by the user and already installed; this project does not build or patch them.
5. One Roblox account per instance. Automation can get accounts actioned; this is the user's risk.
6. Always release every held key on stop, crash, pause and disconnect.
7. If the phone is connected over ADB, run device tests yourself. Otherwise ask the user, with the exact command and expected output.
8. Pass the tests in section 8b before delivering an APK. Never skip, weaken or delete a test to make it pass.

Reference clones:

```bash
git clone https://github.com/NatroTeam/NatroMacro    # line numbers below are for commit 094f9c7
git clone https://github.com/Genymobile/scrcpy       # reference for display + input
```

---

## 2. Multi-instance: what to use

### Phone: cloned APKs + virtual displays

**Decision:** each instance is a separately installed Roblox clone with its own package name, all in user 0. Each one renders to its own off-screen display.

Why this is simple: every clone has its own uid, data folder and login, so there are no profiles to create and no cross-user launching.

Costs to accept:

- Every Roblox update needs new clones. An outdated clone usually cannot join.
- A clone is re-signed, so it is a modified client in Roblox's eyes. That is a higher ban risk than the official app.
- Only use clones you made or trust. A bad one can steal the account logged into it.

**Fallbacks, in order:** the official app in Android profiles (`pm create-user --profileOf 0 --managed bss2`, then `pm install-existing --user <ID> com.roblox.client`), then split screen with touch input.

### Clone registry

Never hardcode a package name. The commands below find and check clones; the user makes the choice in the APK. Save one config per instance:

```bash
pm list packages -U | grep -i roblox           # package + uid; clones may use other names
cmd package resolve-activity --brief -c android.intent.category.LAUNCHER <pkg>
dumpsys package <pkg> | grep versionName       # all clones should match
```

```json
{ "id": 1, "package": "<pkg>", "uid": 10321, "server": "<private server link>",
  "field": "Pine Tree", "pattern": "Snake", "size": "M", "reps": 3,
  "hiveSlot": 3, "hiveBees": 35, "moveSpeed": 28 }
```

- **The user sets package names in the APK**: a picker of installed apps plus a text box for typing one. Never ask for them at build time. A Check button confirms the clone is installed and can launch. Refuse the same package on two instances.
- Check versions at start. If one clone is behind the others, warn and skip it.
- Every clone claims the same `roblox://` links. Always pass the package explicitly, or Android may open the wrong one.

### Virtual displays

Copy scrcpy's approach (`NewDisplayCapture.java`, `Device.java`, `UhidManager.java`):

- Call `createVirtualDisplay()` with an `ImageReader` surface, so frames arrive directly with no video encoding.
- Flags scrcpy sets on Android 14+ [src]: `PUBLIC | PRESENTATION | SUPPORTS_TOUCH | ROTATES_WITH_CONTENT | OWN_CONTENT_ONLY | TRUSTED | OWN_DISPLAY_GROUP | ALWAYS_UNLOCKED | TOUCH_FEEDBACK_DISABLED | OWN_FOCUS | DEVICE_DISPLAY_GROUP`.
- **`OWN_FOCUS` (1 << 14) is the key flag.** It should give each display its own focused window, so both games accept keys at once.
- Launch with `am start --display <DISPLAY> -n <pkg>/<activity>`, using the activity resolved above.
- Join a server with `am start --display <DISPLAY> -p <pkg> -a android.intent.action.VIEW -d "<server link>"`. Test that the clone stays on its own display afterwards [infer].
- Stop one instance with `am force-stop <pkg>`. The others are untouched.
- Use a fixed 960x540 landscape for every instance, phone and redroid, so one set of templates works everywhere.

### Input, in order of preference

- **A. One UHID keyboard per instance.** Create it through `/dev/uhid` with a unique `phys` string, then bind it with `InputManager.addUniqueIdAssociationByPort(phys, displayUniqueId)`. scrcpy does this on Android 15+ [src]. Roblox sees a real keyboard, which should also hide the touch thumbstick [infer].
- **B. Injected key events.** `InputEvent.setDisplayId(id)`, then `injectInputEvent()`. scrcpy supports non-main displays on Android 10+ [src].
- **C. Touch thumbstick per display.** Last resort; angles are less exact.

**Mouse:** emulate one per instance too, so Natro's clicks, drags and scroll wheel port directly. Inject `MotionEvent`s with `SOURCE_MOUSE` and the instance's display id; positions are absolute, so no cursor tracking is needed. scrcpy injects mouse events this way [src]. If mobile Roblox ignores the mouse, send the same actions as touch. Provide `move`, `click`, `down`, `up`, `drag(from, to, ms)` and `scroll(n)`. Take x/y positions from mobile screenshots; Natro's PC positions will not match.

**Why not one keyboard and mouse for the whole phone:** Android sends their input to a single focused window, so both clones could never move at once. Each device must belong to one display.

### Which uid to run as

Run the daemon as **shell (uid 2000), not root**: `su 2000 -c 'CLASSPATH=... app_process / Main'`. scrcpy presents itself as `com.android.shell`, and Android checks that the package matches the calling uid [infer]. Use root only for memory limits, process priority and swap.

### Memory on Android 17

Android 17 adds per-app memory limits. Google started with Pixels and lets manufacturers opt in, so this ROM may or may not enforce them [src]. Check, then exempt Roblox:

```bash
am memory-limiter status
am memory-limiter ignore <uid>    # repeat for each clone's uid
```

Also: lowest Roblox graphics, 30 fps if available, 4+ GB zram. Off-screen instances still use full GPU time.

### redroid

- One container = one display 0, so there are no clones, focus flags or key routing to deal with. Use the official app here. **Same daemon, simpler mode.**
- Run the daemon **inside** each container, not over ADB from the host. This avoids video streaming and ADB lag.
- Without a GPU, redroid defaults to 15 fps. Set `androidboot.redroid_fps=30` or higher, plus `redroid_width=960` and `redroid_height=540` [src].
- `/dev/uhid` may be missing in a container. Use input B there [infer].

---

## 3. Architecture

```
APK (UI, presets, start/stop)
      | local socket
Daemon (app_process, shell uid)
  Supervisor: clones, displays, launch, crash/ANR, RAM, heat
  Instance 1..N, each fully isolated:
      Capture --> Vision --> GameState
                                |
      Brain (state machine) <---+
          |                     |
      AHK interpreter --> Walk engine --> Input
```

One Kotlin Gradle project:

| Module | Contents | Android APIs? |
|---|---|---|
| `:ahk` | lexer, parser, interpreter, `Send` parser | No, pure JVM, tested on PC |
| `:engine` | walk engine, state machine, vision matching | No, runs on saved screenshots |
| `:daemon` | displays, capture, input, supervisor | Yes |
| `:app` | UI, presets, foreground service | Yes |

Key interfaces:

```kotlin
interface InputSink { fun key(code: Int, down: Boolean); fun mouse(x: Float, y: Float, action: Int, button: Int); fun scroll(x: Float, y: Float, amount: Float); fun touch(id: Int, x: Float, y: Float, action: Int); fun releaseAll() }
interface Clock     { fun nanos(): Long; fun sleepUntil(t: Long) }   // fake clock in tests
interface Vision    { val state: StateFlow<GameState> }
data class GameState(val haste: Int, val coconutHaste: Boolean, val hastePlus: Boolean, val bear: Boolean,
    val oil: Boolean, val smoothie: Boolean, val bagPct: Int, val eButton: Boolean, val redCannon: Boolean,
    val atHive: Boolean, val disconnected: Boolean, val dead: Boolean, val frameAgeMs: Long)
```

### The app

**One APK does everything.** It contains the UI and the daemon, so Termux is not needed for normal use.

Start sequence when the user taps Start:

1. The APK asks for root once, then starts its own daemon as uid 2000:
   `su 2000 -c "CLASSPATH=$(pm path <app> | sed 's/package://') app_process / <Main> start"` (use the base APK path only if there are splits).
2. The daemon hands a Binder back to the app through an exported `ContentProvider.call()`. Accept callers with uid 0 or 2000 only.
3. The daemon creates one virtual display, one keyboard and one mouse per instance, then launches each clone on its display, 30 s apart.
4. Each instance runs its own loop. Closing the UI does not stop it; a foreground service keeps a notification with Start, Pause and Stop.

**Termux (optional, for debugging):** the same daemon has a command line. Ship a small `bss.sh` wrapper with `start`, `stop`, `status`, `log`, `shot <id>` and `run <id> <file.ahk>`. Phase 0 uses this before any UI exists.

#### Screens

| Screen | Contents |
|---|---|
| Home | one card per instance: live thumbnail, state, field, bag %, honey/hour, Start/Pause/Stop, **Settings button**; Start all, Stop all; RAM and temperature |
| Add instance | name, clone package name, Check button |
| Instance settings | opened from the Settings button on that instance's card; every Natro option, see below |
| Viewer | full-screen live view of one instance, with the in-game panel on top |
| Patterns | import `.ahk`, parse check with line-numbered errors, path preview, test run |

Build with Jetpack Compose, dark theme by default.

#### Per-instance settings

Every instance has its own full copy of Natro's settings. The user can copy them from one instance to another.

| Tab | Main options |
|---|---|
| Server | private server to rejoin, 3 fallback servers, public server fallback, rejoin interval or fixed time |
| Character | move speed, movement correction, walk/cannon, hive slot, bee count, sprinkler type, balloon conversion, key delay |
| Gather | 3 fields, each with pattern, size, reps, shift, invert FB/LR, minutes, bag %, return type, sprinkler position and distance, camera turns, drift check |
| Collect/Kill | clock, passes, dispensers, Beesmas machines, bug runs, bosses |
| Boost | field boosters, hotbar slots, auto field boost, sticker stack |
| Quests, Planters, Status, Misc | same groups as Natro |

- **Generate the settings from Natro, do not type them by hand.** `nm_importConfig()` (line 357) defines roughly 530 keys with default values. Write a one-time script that turns them into a schema: key, section, default, type, allowed values, implemented or not.
- Take ranges and choices from the GUI code (from line 2589). Keep Natro's key names.
- Keys starting with `Last`, counters and window positions are saved state, not options. Store them but do not show them. Skip Windows-only options such as themes and hotkeys.
- **Show every option from day one.** Grey out the ones the macro does not support yet and label them "not working yet", so a switch never silently does nothing.
- Import and export `nm_config.ini` and `field_config.ini`, so PC Natro settings carry over.
- Move speed is the most important value: it must be the exact in-game speed with no buffs, or every route misses. Offer a test walk next to it.
- Private server links let anyone join. Never write them to logs or exported debug files.

#### In-game panel (the overlay)

The clones run on off-screen displays, so there is nothing on the phone screen to float over. Instead:

- The Viewer shows the live game, and the app draws a small floating pill plus a slide-out panel **on top of that view**, in the app's own window.
- Touches on the panel go to the app. Touches anywhere else are forwarded to that instance's display, so the user can play by hand. Taking control pauses that instance's macro; a Resume button returns it.
- **Never draw the panel on the virtual display itself.** Capture would see it and it would break image matching.
- Panel contents: Start/Pause/Stop, field, pattern, size, reps, time limit, bag %, sprinkler position, and arrows to switch instance.
- Bag % and time limit apply at once. Pattern, size and reps apply on the next cycle. Field applies after the next convert.

Video path: the virtual display renders into a `SurfaceTexture`. A small GL step copies each frame to the `ImageReader` for vision, and to the Viewer or thumbnail surface only while one is visible.

#### Roblox's process

Do not inject into it. A Roblox pid is used only to watch the process:

- `pidof <pkg>` to see if it is alive; `/proc/<pid>/status` for RAM; ANR and crash lines from `logcat`
- Input is bound to the **display**, not the pid, which is what keeps the two instances separate

Attaching to the process, loading a library or reading its memory is out of scope. That is what an executor does, and nothing in this design needs it.

#### Natro's images

`nm_image_assets` holds PC detection images and Windows themes, not a UI kit. Use the detection images only as a guide to what to capture on mobile. Draw the app's UI fresh.

---

## 4. AHK interpreter spec

Scope: 12 files in `patterns/` and 91 in `paths/`, about 3,500 lines. They use a small subset of AHK v2, so write an interpreter. Do not port AutoHotkey.

### Must support

- Files with a UTF-8 BOM, `;` comments, CRLF and LF
- Case-insensitive identifiers, function names and `=` string comparison
- `:=`, `+ - * / // **`, `= == != < > <= >=`, `&& || !`, ternary, parentheses
- **Implicit concatenation:** `"{" RotRight " 4}"`
- **Command-style calls:** `send "..."`, `Sleep 500`, `Sleep Max(...)`, `SetKeyDelay 150+A_KeyDelay`
- **Comma-chained statements:** `send("..."), HyperSleep(200), send("...")`
- `if / else if / else` with or without braces, and `if(x)` with no space
- `loop N { }`, `loop N` with one statement, `A_Index`, nested loops
- `switch / case N: / default:`
- `for x in array`, array literals, spread calls `nm_Walk(params*)`
- Functions defined **after** use, and variadics: `Jump(movements*) { }` in `gtc-nightmm.ahk`
- `break`, `continue`, `return`

### Built-ins

| Name | Behavior |
|---|---|
| `Walk(tiles, hasteCap := 0)` | walk engine, section 5 |
| `nm_Walk(tiles, key1, key2?)` | keys down, `Walk(tiles)`, keys up |
| `HyperSleep(ms)`, `Sleep ms` | precise sleep; a negative value returns at once |
| `Send`, `SendInput` | section below |
| `SetKeyDelay`, `A_KeyDelay` | store the value and apply it between key presses |
| `Sqrt`, `Max`, `Min`, `Abs`, `Mod`, `Round`, `Floor` | normal math |
| `DllCall("GetSystemTimeAsFileTime", "int64p", &v)` | set `v` to the clock in 100 ns units; reject every other DllCall |
| `nm_gotoRamp()` | `nm_Walk(5, Fwd)`, then `nm_Walk(9.2*HiveSlot-4, Right)` |
| `nm_gotoCannon()` | native code, needs vision; port from `nm_PathVars`, line 20354 |
| `nm_CameraRotation(dir, n)` | line 16847 block; undo the rotation when the pattern ends |

### Variables to define

- Keys: `FwdKey LeftKey BackKey RightKey RotLeft RotRight RotUp RotDown ZoomIn ZoomOut SC_E SC_R SC_L SC_Esc SC_Enter SC_LShift SC_Space SC_1`. Values such as `sc011` are at line 151.
- Pattern keys: `TCFBKey AFCFBKey TCLRKey AFCLRKey` = forward, back, left, right. Swap the first pair for "invert FB" and the second for "invert LR".
- Pattern: `size` (XS .25, S .5, M 1, L 1.5, XL 2), `reps`, `facingcorner`, and the `Field*` values from line 16847.
- Paths: `HiveSlot`, `HiveBees`, `MoveMethod` (`"walk"` or `"cannon"`), `KeyDelay`.

### Send parser

- Accept `{sc011 down}`, `{sc011 up}`, `{sc034 4}`, `{space}`, `{e down}`, `{shift down}`, and several in one string.
- Natro sends taps instantly. A 30 fps game can miss that, so hold about 40 ms with a 40 ms gap and make both configurable. **Subtract the added time from the next sleep**, or cannon flights will land off target.
- Known typos in Natro; warn and carry on, do not crash:
  - `gtc-blueberrydis.ahk:33` sends `{FwdKey down}` as literal text instead of the variable. That is not a valid key name, so ignore it.
  - `CornerXSnake.ahk:45` has an extra `}`.

### Tests (PC only, fake clock)

1. All 103 files parse.
2. All files dry-run with both `MoveMethod` values, `HiveSlot` 1-6 and `HiveBees` 10/24/25/50.
3. Report any file that ends with a key still held, then release it.
4. At fixed speed 28, size 1, reps 1: `Squares` = **3428.6 ms** of walking, `Snake` = **6857.1 ms**, `Stationary` = 10000 ms (excluding tap time).
5. Draw each pattern's path as an SVG for the user to compare with Natro.

---

## 5. Walk engine

This is what makes routes land. Natro does not simply sleep: `lib/Walk.ahk` repeatedly reads the buff bar and adds up distance until the target is reached.

```
target = tiles * 4 studs
v = (base + 10*coconutHaste + 4*bear)
    * (hastyGuard ? 1.1 : 1) * (giftedHasty ? 1.15 : 1)
    * (1 + max(0, haste - hasteCap) * 0.1)
    * (hastePlus ? 2 : 1) * (oil ? 1.2 : 1) * (smoothie ? 1.25 : 1)
distance += (v_prev + v_now) / 2 * dt     until distance >= target
```

- `base`, `hastyGuard` and `giftedHasty` come from the user's move speed (`nm_createWalk`, line 16941).
- Fallback with no buff reading: sleep `4000 / moveSpeed * tiles` ms. This is Natro's own legacy mode. Haste will cause drift.
- Read vision state from the latest frame; never block the walk loop on image matching.
- Use one high-priority thread per instance with monotonic time.
- **Stall guard:** if the newest frame is older than about 300 ms, release keys, stop counting, and resume when frames return. For a stall over 3 s, abandon the route and reset to hive.

---

## 6. Vision (no AI, except the token model of AI gather)

Natro's PC images will not match the mobile UI. Capture new templates at 960x540 and use the Natro code only to learn *what* to check.

| Signal | Needed for | Natro reference |
|---|---|---|
| Disconnect dialog | recovery | `DisconnectCheck`, 17614 |
| "E" prompt / make honey | hive, convert | `nm_convert`, 17111 |
| Red cannon prompt | cannon paths | `nm_gotoCannon`, 11534 |
| At hive / at spawn | reset, camera direction | `nm_Reset` 11043, `nm_DetectSpawn` 11261 |
| Bag % | leave the field | `background.ahk`, 229 |
| Honey changing | frozen-game check | `nm_activeHoney`, 18112 |
| Haste and speed buffs | walk engine | `lib/Walk.ahk` |
| Sprinkler position | drift correction | `nm_fieldDriftCompensation`, 17434 |
| Empty health bar | death | `nm_Reset`, 11043 |

Rates: buffs 10 Hz, disconnect 4 Hz, bag 1 Hz. Match small fixed regions only, never the full frame.

Build a `capture` command first that saves labelled screenshots. Test all vision against those files on PC.

---

### Cannon and glider timing

Cannon routes are timed in milliseconds, not tiles, so haste does not change them but input delay does. Example from `gtf-pinetree.ahk`: press E, hold two directions, wait 925 ms, press Space twice to open the glider, glide about 4.5 s, press Space to drop.

- Schedule a flight as absolute times from the E press. Do not chain sleeps, or small errors add up.
- Log requested against actual time for every key. **Budget: 20 ms per event**, excluding tap hold time.
- If frames stall in flight, finish the flight normally, then check the landing. Do not pause in the air.
- After landing, check the position (field visible, sprinkler can be placed). If wrong, reset and retry; after 3 failures use the walk route.
- Five fields have no cannon route in Natro: Coconut, Dandelion, Mushroom, Pepper, Sunflower. Their files ignore `MoveMethod` and always go on foot. The red booster (`gtb-red.ahk`) never fires the cannon either: its non-walk branch is a jump route over the cannon area, so it depends on haste-aware walking.
- `gtp-pineapple` and `gtp-stump` use the cannon only when `HiveBees >= 25`, so ask for the real bee count.

### Dispensers and boosters

Entry point `nm_Collect`, line 11673. Each job is: check its timer, reset to hive, run `gtc-<name>.ahk` or `gtb-<color>.ahk`, confirm the "E" prompt, press E, save the time, return.

| Job | Natro reference |
|---|---|
| Wealth Clock | `nm_Clock`, 11718 |
| Honey, Treat, Blueberry, Strawberry, Coconut, Glue | lines 12150-12290 |
| Field boosters | `nm_toAnyBooster` 13533, `nm_toBooster` 13599 |

- Read each cooldown from the Natro code. Do not guess them.
- If the prompt is missing, retry once, then skip until the next cooldown.
- Save timers per instance so a restart does not lose them.
- Do Glue Dispenser with planters, not before: `nm_GlueDis` (12290) has to find gumdrops in the inventory and drag them out first.

### Planters

The hardest feature in version 1, because it needs the inventory UI. Port manual planters first (`mp_Planter`, 21774); automatic nectar planning comes later.

1. Travel with `gtp-<field>.ahk`.
2. Open the inventory and scroll until the planter's name or icon matches (`lib/nm_InventorySearch.ahk`).
3. Drag it onto the game, then confirm Yes. Port from `mp_PlantPlanter`, 21860.
4. Save field, planter, slot and harvest time.
5. When due, return, press E, confirm the harvest, collect the loot (`mp_HarvestPlanter`, 22127).

- Natro uses a mouse drag and scroll wheel. Try the emulated mouse first; if mobile Roblox ignores it, use touch drag and swipe [infer]. Test by hand in the Viewer before writing code.
- Maximum 3 planters placed at once.
- If the planter is not found, mark it missing and carry on gathering. Never loop on it.
- If the harvest prompt says it is not fully grown, answer No and update the timer.

---

## 7. Game loop

```
LAUNCH -> JOIN -> CLAIM_HIVE -> TRAVEL -> SPRINKLER -> GATHER -> RETURN -> CONVERT -> TRAVEL
any state -> RECOVER (disconnect, death, freeze, ANR) -> LAUNCH or RESET
```

- **Travel:** `gtf-<field>.ahk`. **Return:** `wf-<field>.ahk`, or a character reset.
- **Gather** (line 16280 onward): hold the tool, run the pattern, check for interrupts, drift-correct between cycles, repeat.
- **Between gather trips,** in this order: disconnect recovery, due planters, due boosters, due dispensers, then gather.
- **Stop when** the time limit or bag % is reached, or on disconnect, death, or 30 s of no honey change.
- **Shift lock:** `wf-pinetree.ahk` and `gtc-WindShrine.ahk` press Shift, which assumes the PC client. Test on mobile; if unsupported, use the walk branch of `wf-pinetree` (`MoveMethod` = walk) and skip Wind Shrine.
- **Reset on mobile** may not accept Esc, R, Enter. If not, tap the menu buttons.
- **Supervisor:** poll process (by package), ANR and frame age for each instance. Restart one instance without touching the others, and stagger launches by 30 s.
- **Heat:** over the limit, convert, close one instance, cool down, relaunch.

---

## 8. Phases

### Phase 0: prove two instances take input (do this first)
A throwaway daemon, no UI: two installed clones, two virtual displays, a different account in each.
**Pass:** for 30 minutes, instance 1 walks forward/back while instance 2 walks left/right, simultaneously, with the phone screen on another app. Neither one freezes, disconnects or receives the other's keys.
Record: input A vs B, fps, RAM, temperature, whether `,` and `.` rotate the camera, and whether an emulated mouse click, drag and wheel work.
**If it fails:** try input B, then C, then split screen with touch. If all fail, go redroid only.

### Phase 1: interpreter
Build `:ahk`. **Pass:** all tests in section 4.

### Phase 1b: app shell
Home screen, instance settings, daemon start/stop, Viewer with touch forwarding, and the panel.
**Pass:** both clones start from one tap, each can be viewed and played by hand, and saved vision frames never contain the panel.

### Phase 2: one instance, fixed speed
Walk engine in legacy mode. Run `Squares` and `Snake` by hand in a field with no haste.
**Pass:** after 10 cycles the character is within about 2 tiles of where it started.

### Phase 3: vision and haste
**Pass:** at least 98% correct on saved screenshots; hive to Pine Tree **by cannon and glider** and back succeeds 9 times out of 10 with haste active, and logged key timing stays within 20 ms.

### Phase 4: full loop
Join, claim, gather, convert, recover. **Pass:** 8 hours on one instance with no manual help, including a forced disconnect.

### Phase 5: multi-instance
Run Phase 4 on two instances with different fields. **Pass:** 8 hours; killing one never disturbs the other.

### Phase 6: dispensers and boosters
**Pass:** every enabled job is collected on time for 12 hours on two instances, and timers survive a restart.

### Phase 7: planters and Glue Dispenser
**Pass:** 10 full place, wait, harvest cycles with no planter lost and no early harvest.

**Version 1 is done here.**

### Phase 8: redroid
Same daemon in every container. **Pass:** 6 containers for 24 hours.

### Later
Community pattern import, automatic nectar planning, quests (`gtq-*`), bug runs.

---

## 8b. Automated testing

Build machine: x64 Linux VPS. The F4 connects over ADB through Tailscale when a test needs it. **Never hand the user an APK until every level that applies has passed**, and show the output.

### Level 1: PC tests, no Android (every change)

`./gradlew test`

- **Parser:** all 103 Natro files parse and dry-run (section 4 tests).
- **Fake clock:** hours of macro time run in seconds; check the exact key, order and time of every event.
- **Fake game:** a small top-down simulator. It takes the macro's key events and moves a dot using the speed formula in section 5. Add haste changing mid-walk, 15-60 fps, frame stalls and late keys. Check that the dot ends within 2 tiles of the target. This tests the engine's logic only; it does not prove real routes land.
- **State machine:** feed scripted states (bag full, disconnect, death, freeze) and check the right action follows and every key is released.
- **Vision:** run the detectors on labelled screenshots from the user's phone. Include negatives, meaning screenshots where the thing is absent.
- **Settings:** defaults match Natro, and `nm_config.ini` imports and exports without losing values.

### Level 2: test target app (before any Roblox run)

Build `:testtarget`, a tiny app that stands in for Roblox. Build it twice with different package names, like two clones. It shows a frame counter and its own name, and logs every key and mouse event it receives with a timestamp.

Run on the F4 over ADB. An emulator or redroid can cover basic install and UI tests, but not the F4's own ROM. The script starts both copies through the real daemon and checks:

- both are drawing frames on separate displays while the phone shows something else
- copy 1 gets only its own keys, and copy 2 only its own, when both are sent at once
- hold, tap, click, drag and scroll all arrive in order, with key timing within 20 ms
- killing one copy restarts it and leaves the other alone
- stopping the daemon releases every key and leaves no virtual display behind
- captured frames never contain the settings panel

### Level 3: APK check

`./gradlew assembleDebug lint`, install with `adb install -r`, launch, open every screen, take a screenshot of each, and search `logcat` for crashes.

### Level 4: real Roblox (the user watches)

Only this level proves the game accepts the input and routes land. Claude Code can start the run, save screenshots and logs, and read them afterwards. The user confirms what happened in the game.

### Command and report

`./test.sh` runs levels 1-3, skips level 2 and the install step with a clear warning if no phone is connected, and exits non-zero on any failure. Each APK is delivered with: version, tests passed and skipped, screenshots, and a short list of what the user must check by hand.

---

## 9. Risks

| Risk | Impact | Answer |
|---|---|---|
| Roblox pauses off-screen or ignores keys on a virtual display | kills the phone design | Phase 0 |
| Roblox updates and the clones stop joining | all phone instances down | version check at start; reinstall clones; fall back to profiles |
| Clone is treated as a modified client | account banned | use alts, never the main account |
| A clone refuses to launch on a virtual display | kills method 1 | split screen, or redroid |
| Late key presses during a cannon flight | lands in the wrong field | absolute-time schedule, landing check, walk fallback |
| Mobile Roblox ignores mouse drag or wheel | planters cannot be placed | mouse test in Phase 0; touch fallback |
| 6 GB RAM is not enough | one instance gets killed | lower resolution, zram, cap at 2 |
| Heat throttling lowers fps | missed taps, drift | stall guard, heat breaks |
| Mobile camera differs from PC | routes curve | set Camera Mode to Classic, fix zoom and pitch after each reset |
| Game update moves things | routes break | pull new Natro files; no code change needed |

---

## 10. First prompt for Claude Code

> Read PLAN.md. Do Phase 0 only. Build a minimal Kotlin `app_process` daemon that runs as uid 2000. It creates two virtual displays using scrcpy's flags, takes two package names as arguments (my installed Roblox clones), launches one on each display, creates one UHID keyboard per display bound with `addUniqueIdAssociationByPort`, and holds W/S on the first and A/D on the second. Add commands to send a mouse click, drag and wheel to one display. First build the `:testtarget` app from section 8b in two package names and pass the Level 2 input checks that apply to Phase 0 with it, then switch to my clones. Save a PNG from each display every 10 seconds and log fps, RAM and temperature. Give me the exact commands to build, push and run it, and a checklist of what to look for.

---

## Sources

- NatroMacro: https://github.com/NatroTeam/NatroMacro
- scrcpy: https://github.com/Genymobile/scrcpy
- Android multi-user: https://source.android.com/docs/devices/admin/multi-user
- Android 17 memory limits: https://developer.android.com/about/versions/17/behavior-changes-all
- redroid: https://github.com/remote-android/redroid-doc

