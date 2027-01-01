# Gotchas

- **Keys arrive up to 5 s late with two displays.** `PhoneWindowManager` moves the display a key targets to the top and
  waits for animations (5 s limit) first. Two displays swap places on every key. Logcat: "Attempting to move non-focused
  display N to top because a key is targeting it". Fix: display flag `1 << 16`. Median went from 83-130 ms to 1 ms.
- Side effect of that flag: `mFocusedApp` is null on the display and apps' rotation requests are ignored. The display
  stays 960x540 landscape; a portrait app is drawn in a strip in the middle.
- An app that is still starting handles its first keys 20-180 ms late, with UHID and injection alike.
- A mouse followed by a touch gives the app an extra `HOVER_EXIT`. Normal.
- `adb shell "cd x && cmd &"` hangs: the backgrounded subshell keeps the pipe open. Use `cd x; cmd > log 2>&1 < /dev/null &`.
- A test app that draws on its UI thread delays its own input by a frame or two. The test target renders on its own thread.
- Plain `su 2000` lacks the `uhid` group (3011), so `/dev/uhid` is refused. Seen on the F4, whose ROM gives a **root** adb
  shell. `bss.sh` and `level2.py` detect that and use `su -g 2000 -G ... 2000`.
- After `kill -9` the port association stays in the input service until reboot. Harmless: the port name contains the pid.
- Power button while walking: the next UHID key wakes the phone (`WAKE_REASON_WAKE_KEY`) and that key press is swallowed.
  App surfaces can be torn down too. On the emulator this once crashed both test apps in its GL driver (`libEGL_emulation`).
- Never run Level 2 while a build or another test loads the same machine; it shows up as late keys on the emulator.
- **F4: keys 20-70 ms late every 4.04 s, both copies at once.** Cause: the MunchBoost module runs `dumpsys window` every
  4 s; that holds the window manager while `interceptKeyBeforeQueueing` waits for it. Found with a perfetto trace. Any tool
  that polls `dumpsys window` or `dumpsys activity` does this, so the daemon must not poll them often either.
- The F4 has other BSS scripts (`bss_boot`, `bss_heartbeat` modules, `/sdcard/bss.py`). They restart Roblox and would fight
  the daemon. Not running on 2026-12-27, but a reboot may start them: check with `ps -A -o ARGS | grep bss`.
- WebView: loading a URL that differs from the current page only after `#` does not reload it, and `about:blank` must finish
  loading first or it is skipped.
- An app opening on the phone's own screen delays keys on the other displays: up to 58 ms in 4 of 7 emulator rounds, under 7 ms
  once settled. Nothing gets lost. Level 2 failed at random because `test_walk` opened Settings right before the tap test; it
  now tests that case on purpose (`test_app_opening`). While farming, leave the F4's own screen alone.
- Roblox ignores a `roblox://` link while it shows its home screen, and Android still reports success. `join` therefore restarts
  the clone straight into the link. Rejoining right after leaving can be refused ("file is still saving"); retry after minutes.
- Limiting Roblox to 30 fps, tried on the F4 on 2026-12-27, measured with `dumpsys SurfaceFlinger --timestats`:
  `cmd game set --fps 30` is accepted but does nothing (`ro.surface_flinger.enable_frame_rate_override=false`); a 30 Hz virtual
  display only thins out our copy (Roblox still drew 42-45 fps); the Android menu has no such setting;
  `FramerateCap` 30 in GlobalBasicSettings_13.xml (user approved this one edit) is kept but ignored, still 46-47 fps. Not tried:
  `resetprop ro.surface_flinger.enable_frame_rate_override true` plus a restart of Android's UI, so the game limit is obeyed.
- Android shows a one-time "See and do more" tip over an app that starts in portrait on a landscape display.
- Roblox clicks where the mouse pointer was a frame ago: move, wait, then press (`HOVER_MS`). The macro uses touch instead.
- The camera turned while walking sideways, which bends every Natro route. Roblox has separate camera modes for touch and for
  mouse; on a touch screen the touch one counts, and its default is "Follow". The menu only shows it if no mouse event was sent
  since the app started: open the menu with `click ... touch` right after joining and set "Classic" (Default, Classic, Follow).
- Roblox saves its settings only when the game is left through its menu. A force-stop loses them.
- The phone menu ignores Natro's Esc, R, Enter. Respawn = Esc, tap Respawn (479,205), tap confirm (328,349).
- Own name tags are not drawn in Roblox: a name over "your" character belongs to another player on the same spot.
- Bag bar: the first 2-3 pixels are under the label, and its colors go through a dull olive around 70 %.
- The F4 can drop off Tailscale for a while; a script that then runs on compares old pictures. Check that a picture is new.
- `copyPixelsFromBuffer` leaves the shared screen buffer at its end. Read it through `duplicate().clear()`, or the next reader finds nothing.
- "White cell with something grey in it" is not haste: a white logo above the hive wall matched at some camera angles and made the walk speed
  flip. The runner's silhouette is matched now; the real icon scores 1.00 and the best of 212 pictures without haste 0.53.
- With a hive, a respawn ends on the hive pad, not at the spawn, and the camera faces the hive or exactly away. `Hud.facesAway` decides.
  Away has two looks: stuck behind the hive (brown back at the bottom) or out over the pads (leaderboards, text upside down). The second was missed until
  2026-12-31, and "Fwd 5, Right ..." then walked into the shop.
- Stop + start used to forget the hive and try every slot. A start in mid-game now respawns first and checks for our hive.
- Claiming can take longer than 1.5 s to show. Our own hive was then called taken; after each respawn we now check if we are home.
- Roblox messages ("You joined ...", when both accounts share a server) cover the signs and the pollen bar for some seconds. Use `clearFrame`.
- Buff icons grow, shrink and slide when a number changes. Single frames misread; `BuffTracker` wants 0.3 s of agreement.
- A failed recovery inside `catch` ended the macro thread. Recovery now runs inside the `try`.
- Roblox's menu is see-through: over a yellow hive its blue button missed the color range by one step and the macro could not respawn.
- The inventory panel is see-through too (name bands were 228 at night, 210 by day), and the mouse pointer hides a name if it rests on one.
- The harvest sign of a new planter takes about 10 s to appear. It is dimmed while the Yes/No box is open, which looks like "gone".
- Bees that convert on the spot keep the bag level, which looked like "no pollen". Any change of the bag counts now.
- The same account in the game on another device disconnects the phone (error 276); the macro then joins again and disconnects that device.
- A short freeze of the game while the inventory scrolled made the search skip a planter and call it missing. It now waits for a fresh picture
  after each scroll and goes through the list a second time.
- "Stop Making Honey" stays on the sign after the bag is empty, while the hive balloon is converted. Waiting for it to go counted as a failure after
  5 minutes; three such failures would have left the game.
- Nectar icons are 27 px high, filled from the bottom (y 106) in Natro's exact colors; the picture on them hides the middle, so only the edges are read.
- On touch screens `:hover` stays on the button that was tapped last, which looks like "selected". Hover styles sit in `@media (hover:hover)`.
- Level 2 on an emulator that has just booted: once both copies got one key 84 ms late, 4 s into the first walk. The repeat was 64/64.
- With the F4 connected, always name the device: `SERIAL=emulator-5554 ./test.sh`, or `level2.py -s ...`. Without it a test could reach the F4.
- Nectar icons come in two shades: 100 % and 92.7 % (`78B375` or `6FA66C`), the same for a whole game session, maybe day and night. Only the first was known, so
  in darker sessions all nectar read 0 and the automatic planters chose wrongly. `BuffReader` also checks for the runner at 92.7% brightness.
  The dimmer haste tests use scaled copies of the recorded rows. A live capture in that lighting is still needed.
- `adb` hangs without an error when the F4 goes offline; `adb devices` still lists it. Put `timeout` before every adb command.
- Level 2, 2026-12-27 evening: "phone in use" timing failed in every run (20 to 51 ms), old and new version alike, also after restarting the emulator, with no
  CPU taken by the host. d3f4ad8 had passed 64/64 earlier. Cause unknown. Compare with an older version in a `git worktree` before blaming a change.
- Mouse drag with W held: about 1 in 60 runs past the end (712, then back to 700), old and new version alike. Not seen in 96 drags without W. Cause unknown.
- "hive 1 is taken" to "hive 6 is taken" in a row on our own server means that the camera turns while walking (touch camera mode "Follow"), not that hives are full.
  The menu shows the touch camera mode only before the first key press: macro off, `join`, then menu and tab with `click ... touch`. The row says "Classic (Default)"
  after a key press, which is the keyboard mode and tells nothing. The saved file can say 1 (Classic) while the game uses Follow.
- Close Roblox's menu before `macro <id> on`: with the menu open the macro does not see the game and joins again.
- `config/*.ini` escapes `:` and `=` with a backslash; remove them before using the server link in `join`.
- "Kicked by the owner of this private server" shows a box that hides the game: "could not respawn" three times, then "the game did not open" (error 524, no permission).
- Only one of the four Diamond sprinklers was placed: `SprinklerType` was greyed out and the macro pressed 1 once. Silver, Golden and Diamond need 2, 3 and 4 jumps.
- `:engine` has no `lint` task (plain Kotlin); a wrong task name fails the whole Gradle call, and level2/3 then test the old APK. Stop when Gradle fails.
- A full private server shows "Tu posición en la fila: 1" (a queue) instead of an error; the macro only sees that the game did not open.
- Haste read 0 in every other picture: a nearly used up icon scored 0.70 at a limit of 0.70. `bss.sh strips <id>` saves the last 40 icon rows; look at them first.
- Action signs cover the buff icons from x=324. `BuffTracker` uses a visible runner when possible and otherwise keeps the last known haste until its timer expires.
- Action signs slide in from above for a moment. A template cut from such a picture sits too high; align it with a resting sign that shares words.
- A game joined by hand (or with Roblox's "Reconnect" button) comes up with the camera on Follow; the macro must check it at its start, not only after its own join.
- Bee Swarm can start without hotbar keys (no "[One]" on the slots) although walking and jumping keys work. A tap on the slot always works; after use it is dark with "0s" for a second.
- `HttpURLConnection` connects in `getOutputStream()` for a POST, so that call throws too when the other phone is off, not only `responseCode`.
- Kettle needs Roblox's own "Shift Lock Switch" (menu, View & Controls) on; it is off on a fresh account and the key then does nothing.
- Roblox loses changes in its settings menu when it is force-stopped soon after (volume, shift lock, graphics on the X7).
- Opening Roblox from the launcher on a phone in use moves the clone from its virtual display to the main screen; the last picture stays (WARN:app-is-on-display-0).
- Roblox's menu follows the account's language: the F4's clones are in Spanish, the X7's in English. Anything read from that menu needs words per language (`camera.txt`).
- The display flag `1 << 16` does not remove the wait for animations: `interceptKeyBeforeQueueing` still calls `syncInputTransactions`, which waits (5 s limit) while the main screen animates. Every key, UHID or injected,
  waits; repeats of the old key go on, so the character walks on. Touches do not wait. Proof: `dumpsys dropbox --print system_server_pre_watchdog`, and `MiuiInputKeyEventLog` lines 5.0 s apart. No trouble on the F4, whose screen nobody uses.
- `/proc/uptime` counts sleep, `sent.log` does not; use `mLastWakeTime` in `dumpsys power` to line up a film with the keys.
- The haste icon loses its last white about 2 s before it ends; reading 0 there made the walk far too long. Its grey figure alone looks like rock, so it only counts right after a clear icon.
- The bag can look full at a third: a capacity boost (x8 on the X7's account) ends the moment the character is off the field, and the one look per lap sent it home after 6 minutes. `Macro.BagWatch` checks for ten seconds of sustained readings across laps and resets the check after gaps longer than 2.5 seconds.
- ActualPineSkirt lines itself up on the wall in front and the tree on the left. A few tiles too far back it misses the tree and walks out over the snow. Pictures off the field show a red bag (capacity 42M instead of 340M), which counts them.
- A new haste is reported 0.3 s late (`BuffTracker`); at 10 stacks that was 2.6 tiles. `ScriptHost.walk` corrects it within the same leg.
- A haste icon in its last two seconds is see-through: over blue bubbles it is not dark, so haste seemed to end 1 s early and one leg went 10 tiles too far. The counter stays readable; `BuffReader.fading` uses it. The old dark rule is only for one stack (it saw x1 on night ground).
- Frames from the dashboard are JPEG: the clear haste reader needs exact greys and finds nothing in them.
- Message boxes at the bottom right are 17 rows high and see-through; the text sits one row higher or lower, and the hotbar covers their left end on accounts with full slots. Match the name anywhere in the box.
- `PlantersTest.stopAndStartAtAnyMoment` plays 31 games; side by side they no longer hold up the whole run for a minute.
- Nectar icons: the shine on the moon reaches both edges of the icon in a few rows, so "stop at the first row that does not match" read a full icon as 15-30%. Allow a gap of 6 rows; the fill is one plain color (tolerance 4).
- A character that dies in a field comes back at the spawn while the pattern runs on; the bag is too small a part to notice. The health bar only shows while hurt: gone after being low means dead.
- On the X7 late keys come one per 5 s while someone holds the recent-apps gesture (logcat: "Excessive delay in interceptKeyBeforeQueueing"). A key that arrives during a walk by touch makes the game ignore the fingers until they are pressed again.
- Only `wf-pinetree` uses the blue cannon and turns shift lock on. Bamboo and Blue Flower go home through the blue portal: the cannon check stopped them every time and then pressed shift, which left shift lock ON. After that the macro walks away from the hive the wrong way ("the cannon sign did not show up") until it joins again.
- The F4's `grep` does not know `\|`: it finds nothing and says nothing. Use `grep -E "a|b"` in adb shell. A cut-off Level 2 run can leave a `peers` file on the emulator (a fake "Clone 4"); Level 3 removes it now.
- Boost messages use the game's full field names: "Pine Tree Forest Boost", and "Patch" for some fields, not always "Field". Two Pine Tree boosts were missed on 2026-12-27 (19:29, 20:16).
- Joining again within about 2 minutes gives "This file is still saving on the previous server" (kicked while loading); two of those in a row and `PublicFallback` puts the account on a public server, away from the others. After stopping the F4, wait 4 minutes before the macros start (2026-12-27, 20:48).
- A reboot of the X7 (2026-12-27, 22:02) left clone 3's settings file full of zero bytes: no server link (so it joined a random public server), no field, no tad sync. It was renamed into place without being
  forced onto the storage. `SavedValues` keeps a synced `.bak` now. Sign of it: `bss.sh set <id>` shows almost nothing. A clone without `ServerLink` joins public without any message.
- X7, 2026-12-27 22:34: Roblox ignored every key (touches worked), so the character never left the spawn and all empty hives looked "taken". Keys did reach its window, but the display's configuration said
  "no keyboard" (`-keyb/v/h`; good is `qwerty/v/v`). Android works that out only when the display changes, probably before our keyboard was ready on the busy phone. `Shell.noticeKeyboard` changes the density for a
  moment before each start. Check: `dumpsys activity top | grep -A60 "ACTIVITY com.roblox" | grep mCurrentConfig`. Doing it while Roblox runs throws it back to its home screen.
- After a reboot the X7's wireless debugging has a new port; it can drop off Tailscale for some minutes too.
- Clone 1 got stuck in the blue house on every booster trip (2026-12-27, 22:36-23:04): the user had changed gear, movespeed 28 instead of 32.2. Real value: the game's gear icon, Character Stats, Player, Movespeed. After two
  failed tries a booster waits 20 minutes (`Job.retry`), and `LastBlueBoost` cannot be set with `set`; by hand: `respawn`, turn to the hive, `play <id> gtb-blue`, `tap <id> e 100`, then `sync <Field> 890`.
- Android's pairing box closes when another app comes to the front, so the code has to be typed into a notification. Wireless debugging also asks once per Wi-Fi network, and opens no port until answered.
- Apps built for Android 17 need `ACCESS_LOCAL_NETWORK` to reach private addresses; without it a connection just fails. libadb-android ends some streams with "Stream closed" instead of an end of file.
- `wm density reset -d <id>` can give a virtual display the density of the phone's own screen (520 instead of 220 on the X7, 2026-12-28, 00:44; at other starts it was right). The game is then drawn far too big, the macro does not see it and joins
  again and again. `Shell.noticeKeyboard` sets the number itself now. Seen in `mCurrentConfig` (`520dpi`) and at once in any picture.
- The daemon runs without its dashboard if Tailscale is off at the start, and the F4 then shows the clone as offline. `up.sh` waits 30 s for Tailscale and otherwise says so.
- Roblox's button with the headphones covers the first digit of the honey counter, but lets about a tenth of it through (R-B is 11 more on a digit than beside it; beside it -3, but up to 16 with warm light behind the button, so compare with the button in the same row). Exact in raw pixels, gone in any JPEG, so never judge it by the dashboard's picture.
- `app_process` has no fonts: `Typeface.create` fails ("not fully initialized") and `loadPreinstalledSystemFontMap` too. `Typeface.createFromFamilies(String, FontFamily[])` with a font built from its file works (Android 15 and 17).
- Natro has two sets of pictures whose names differ only in case (`pBMblessing`, `buff_bitmaps pBMBlessing`); in files with lower-case names one replaced the other.
- Buff icons bounce for a moment when their number changes and match nothing then; look twice. The game's green of Focus is 22ff06, not Natro's.
- Gradle without `ANDROID_HOME` fails at once, and a filtered output hides it: the old APK is then tested again.
- `bss.sh start` wrote the word "start" into `start.args` too, so `up.sh` ("Start BSS") would have run "start start ..." after any start from the PC. Fixed 2026-12-28; `start.args` begins with the first package.
- Every start of the daemon empties `out/` on the phone. Anything to keep (the hourly reports) needs its own folder next to it.
- `backdrop-filter` on every pane made the page so slow on the emulator (no graphics chip) that Level 3 missed its taps. Blur only what something scrolls under.
- Never start Level 3 twice at once: both runs use the same app and daemon, and the failures look like bugs in the page.
- Clone 3's honey was "not read" for a whole hour (89 B): with 11 digits the first one is bigger and reaches the soft edge of Roblox's button (columns 284 and 285), which reads as empty. An 8 or 6 then scored 0.062 to 0.072, limit 0.06.
  Those columns are left out of the first digit now (`Honey.EDGE`): 0.01, and tinted screens are still refused.
- After joining, the tap on "Settings" in Roblox's menu got lost while the game loaded; the macro then scrolled the People page down and up for 50 s looking for the camera row. It now taps until the white line is under "Settings" (`Camera.settingsTab`).
- **A respawn from Roblox's menu loses the pollen in the bag** ("You died! Your bees must recover at the hive"). Clone 2, 2026-12-28 01:21: full bag of 93.7 M, two minutes later 2.8 M and only 41 M more honey; 14:15: 4.8 M to 0, no honey. Older notes that say a respawn keeps the pollen are wrong.
  So `FieldReturnType` Reset throws every bag away, and so do a missed way home and `Macro.hop` (called to a boost).
- X7, 2026-12-28 14:10: Android restarted itself (`dumpsys dropbox`: system_server_watchdog, InputManagerService blocked for 73 s; InputReader waited in `syncInputTransactions` for the macro's keys while the phone was in use, load 22). The daemon survived with dead connections:
  no game, no dashboard, 7,000 failed joins, but "running", so "Start BSS" said it was fine and did nothing. Now `Android.lost` ends it, `up.sh keep` starts it again (32 s on the emulator), and up.sh tests a daemon instead of only finding it.
- `adb root`, or switching USB debugging off, restarts adbd and kills everything that was started over adb, setsid or not. Only the app's own check (`KeepAlive`) helps then.
- After joining, Roblox ignores the first key while it changes from touch to keyboard. The first walk to a hive got lost, so the first hive was nearly always "taken" (`Travel.claimInRow` taps W first).
- HyperOS: without "Autostart" (`appops set <package> 10008 allow`) an app gets no boot or update broadcast ("process is not permitted to auto start"). `Starter.keepRight` sets it over adb.
- up.sh: `a || b &` puts a second shell in the background that holds adb's connection open, so the app would wait for ever; use `if`.
- When Tailscale reconnects, Android kills the dashboard's listening port for good. `accept()` then failed at once for ever (one core at 100%) and clone 3 looked offline while it farmed. `Port.kt` tests its port every 5 s and opens it again (10 s on the X7).
- The last slot of a full hotbar hides "Act" of `Activated "... Field Boost"` while that message is the newest one (rows 500 to 516); newer messages push it up and free. Clone 1's Blue Flower boost x 3 was missed at 15:34 on 2026-12-28. `Messages` looks for "vated" now.
- Walks failed mostly with much haste (cannon: 28% of 25 trips with 8 or more, else 4%; way home about 35% from haste 5 on, else 5%). Two causes. The sign at the hive covers the icons, so haste 10 from the field still counted when setting off a minute later; and a nearly used up icon is see-through and read as 0 over the colorful hives. `BuffTracker` now knows from the white level when haste ends (20 s, drains evenly), and the first picture after a pause counts at once.
- Natro's ways home stop right at hive 3 if that is ours. Its sign takes a moment, and `findHive` had already walked off to the left. Now `Travel.arrived` waits, and if the landing was off `walkHome` goes on to the ramp.
- Failed cannon trips stood on the wooden ramp pushing against the edge of the roof for 10 s; `gotoCannon` jumps again after 2.5 s.
- Melody over grey ground can look like haste 1. Keep the dim runner’s color tolerance tight and test the `0-melody` rows in both shades. The Tap panel slides from rows 82–84 to 86–88. The blue Collect Pollen sign covers buffs without a Tap panel.
- `gather` looked at the bag only once per lap and needed it full for the whole lap: with DullyBFF (46 s) clone 1 ran on for over a minute with a full bag. Ten seconds full in a row end the lap now (`Full`).
- Going home by Reset deletes the bag: 902M pollen at 17:30 on 2026-12-28, 779M at 19:14. All DullySetup patterns (`setups.txt`) say convert=Reset. Stopping and starting the macro respawns too.
- Clone 1 went home with a full bag 70 s before the end of a boost, was called away for the glitter after 4 s of making honey, and stood in the field with the same full bag (20:03, 2026-12-28). The glitter now comes before the way home. A test that only looked at what follows the glitter passed with the fault too.
- Satisfying read 22% at any level from about 25% to full (the user saw it on 2026-12-28, 20:33; icons at 93% and 74%): the white mark covers both sides for 13 rows, more than the gap of 6. The outermost column is always plain, so it is read too. Reports before that show Satisfying too low, and the planters may have favoured it.

- During a cannon or hive search, holding a movement key while a popup hides the sign can carry the character past it. `Travel.approach` releases the key, waits for a clear picture, then checks again before moving.
- Both successful and rejected sprinkler taps darken the hotbar slot. The last slot can cover the left edge of red messages. A new rejection prevents caching that placement. Only the specific missed-field warning triggers immediate recovery. `MessagesTest` uses the recorded letter shapes to simulate this warning.
- The Stationary pattern is a ten-second sleep. `ScriptHost` checks the screen during long waits so a one-second item confirmation is visible. Keep the script’s original deadline when adding work to these checks.
- The dashboard and the macro both need all of `Hud.BAR_ROWS`. The third row only gets read when the first two disagree, so a cropped capture can appear to work on clean bars and fail on a noisy one.
- Power button (Android 15 source): it puts only the display group of the phone's own screen to sleep. `PowerManager.isInteractive()` stays true while any hidden display is awake; ask `isInteractive(displayId)`. On the X7 the macro got stuck all the same (user, 2026-12-31).
- `DisplayManager.requestDisplayPower` (new in Android 15) switches the panel off without sleep, but every change of brightness switches it on again: on the X7's lock screen it flickered for 2 s every 7 s, because the screen dims there. `SurfaceControl.setDisplayPowerMode` (as in scrcpy) stays off. Android then does not know that the panel is off; ask `dumpsys SurfaceFlinger | grep powerMode`.
- Android forgets a press of the power button if any other key goes down before the release or up to 300 ms after it (`SingleKeyGestureDetector`), also a key of the macro on its hidden display (X7, 2026-12-30, 21:06). `PowerKey` listens to the button itself and finds these presses. `input keyevent` does not go through it, and `sendevent` is refused on the X7, so only a finger can test this.
- Roblox changes the size and place of its on-screen stick and jump button (seen 2026-12-30: 46 to 78 px radius). Never touch them at a fixed place; find the ring first (`Ring.find`).
- The game reads the keys once per picture. At 12 to 16 fps (seen on the F4) a 40 ms tap can fall between two pictures, and a leg ends up to a picture too early or late. Use `Input.tap`, and let `ScriptHost` time the walking keys; it keeps them right after a picture.
- F4: Roblox works in one thread after the other, so no core looks busy and `schedutil` keeps the clocks at half; the graphics chip is 5% busy. A game on a hidden display is also in the
  cpuset `foreground`, without the fastest core. Measured on clone 1 (2026-12-31): 13 to 17 fps as it is, about 24 with `scaling_min_freq` at 80% and the cpuset `top-app`; 100% gave no more, the
  cpuset alone hardly anything, and tying the busiest thread to the fastest core was worse. Android sets `scaling_min_freq` back all the time, so `fast.sh` writes it every second.
- How full the server is matters as much: the same clone ran at about 44 fps all night and at 17 after it joined a server with five other players at 02:08 (2026-12-31).
- A sign that cannot be read for a moment does not mean that nothing is left to do: a balloon that was due counted as done that way (20:58, 2026-12-30). Wait for the sign that says so ("Collect Pollen").
