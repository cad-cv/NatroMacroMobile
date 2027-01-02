# State (rewrite at the end of every session)

## Field dice and hotbar items · 2027-01-02

**On both phones since 11:34 on 2027-01-02** (phone time; backups `*-before-hotbar`), with the camera check that makes sure Roblox's menu is open. Tad sync on clone 1 was set to Off, and was back on Lead at 13:00 (not by us); left so.
Dashboard: Settings, Hotbar. Both off by default, per account, not copied between clones. Tried only in the fake game and on real buff pictures, Clone 1: `DiceSlot` 5, Blue, at most 20; `GlitterSlot` Off because it was the same slot. Seen live: slot 5 was empty (glitter x0), three taps without an answer, then a rest of 15 minutes. **No real die rolled yet.** Clone 3 has field dice in its slot 5, switched off.
- **Field dice** (`FieldDice.kt`): while gathering, one roll about every 3 s until the icon of the own field's boost is there; again when it ends. One die hits one of 17 random fields, so 20 dice (default of `DiceLimit`) succeed in about 70%. The limit counts per 15 minutes and survives a restart. Other fields' boosts are not announced in tad sync.
- **Dice for everybody** (`DiceFor`=Blue, **on the F4 since 13:08 on 2027-01-02**, backups `*-before-dice`; the X7 has the build before, which is enough to follow): rolls until Blue Flower, Bamboo or Pine Tree is boosted (about 6 dice on average), goes there and tells the clones that follow, even with its own tad sync Off. A blue booster is announced too in this mode, or the dice would rest beside a boost that nobody farms.
- **Hotbar** (`Hotbar.kt`): slots 2-7, "minutes until the next use". A slot that dice, glitter, enzymes, snowflakes or Cool Breeze use is left to them. Nothing is used while traveling.
- To check on the phones: what slots look like without items, whether the boost icon is always seen within 3 s after a roll, and what the game's message after a die looks like (`Messages.boosted` expects the booster's wording).

## Auto maintain Cool Breeze · 2027-01-02

**On both phones since 03:41 on 2027-01-02** (phone time; backups `*-before-breeze`), switched on at 03:43 at the user's wish. Clones 2 and 3 use one snowflake in turn, every 9 s (dashboard: Settings, Cool Breeze). Off by default.
- First three minutes, all while gathering: each clone tapped every 18.0 s; clone 2 went from 2878 to 2867 with 11 taps, clone 3 from 1611 to 1602 with 10.
- The timer runs on the phone whose dashboard has the switch. Use the F4: clone 3 on the X7 is asked over `Peers`. **Both phones need this build**; an older one answers "not available" and the other clone takes all turns.
- Hotbar slot 3 on clones 2 and 3 (`CoolBreezeSlot`). The macros must be on.
- Clone 1 is refused by number, and by its role Lead in tad sync, because on the X7's dashboard it has another number.
- While a clone takes turns, `SnowflakeSlot` (every 3 s while the leader makes honey) rests on it.
- Empty = three turns in a row without the slot going dark, or with a red message, or with a slot that stays dark. **Not seen on a phone: what a slot without snowflakes looks like.**
- To check on the phones: taps during travel, at the hive and while placing sprinklers, the empty slot.

## Honey counter: every length, light behind the button, gaps · 2026-12-31

**Not on any phone yet.** The user saw a flat honey/sec on clone 1 (3.511 T, "OCR 2/8 min"): only two readings, and a straight line between them.
- Two real pictures that could not be read before are read now; warm light behind Roblox's button was the reason in one of them. Probably that was clone 1's trouble too, not proven: no raw picture of it.
- 4 to 15 digits: the size follows from where the number ends. 13 digits and fewer than 11 were only tried on drawn pictures.
- `HoneyCheck`: a change of more than 2% has to be seen in three looks in a row (about 12 s), so spent honey is believed and a wrong digit is not.
- Minutes that were not read are gaps in both graphs of the hour. The log says why ("honey not read for a minute"); the counter's picture is kept in `/data/local/tmp/bss/honey` (`scripts/bss.sh counters`), 60 per clone.
- To check on the phone: "OCR" near 60/60 for clone 1, a purchase, how the gaps look (the chart was not drawn here, no emulator).
- Spending still counts against "Honey Earned" of the hour and the session, as in Natro.

## Faster F4, backwards camera, forgotten balloon · 2026-12-31

**On the F4 since 04:18** (phone time; build 894dc2b, backups `*-before-0431`; boot module: `bss-speed/service.before-0431`), not on the X7; all tests and lint green. Macro 1 on, macro 2 off (the user's choice). Clone 1 uses Bowl again since 04:01:48.
- `scripts/fast.sh`: clone 1 21 fps on average over the first 36 minutes (11 to 17 before), battery 33.7 degrees, charged from 71 to 86%. The other part of the low fps is the full server it joined at 02:08 (44 fps before that); not changed.
- The camera check knows the view over the pads. Seen in the fake game and on six real pictures; not seen live yet with this build.
- Balloon: due at 04:27:46, converted from 04:28:34 to 04:30:20. Taken along early at 04:47:58 and 04:55:42 (7 and 6.5 of 8 minutes). Not seen live yet: after a missed booster.
- Ways home from Pine Tree: 17 of 40 missed the hive the night before, also at 44 fps. With the faster clocks 6 of 6 arrived (until 04:55), without them 2 of 2 missed (03:55, 04:06; both end in the Strawberry Field, so probably the glide fails).
  Five of the good trips were filmed, no miss, so the cause is not proven. Next step if it misses again: film one (4 pictures a second from the dashboard's `/frame`).
- The Blue Field Booster was used at 04:49:40, the first time since the walking change; at 04:02 it had pressed E without a waiting time showing up.

## Sprinklers refused in Pine Tree · 2026-12-31

**On the F4 since 03:45** (phone time; backups `*-before-41a8b54`), not on the X7; all 256 tests and lint green. First visit of clone 1 (Bowl, 19 fps): no sprinkler refused, on the visits before it 3, 2, 2 and 4 of 4. Not seen live yet: a landing beside the field that makes it respawn.
The swap script puts the file `on` back and calls `up.sh again`, so only the macros that were on come back.
- Dully's ways end 3 to 6 tiles from a corner and the walk between the sprinklers went into it: 2 of 4 refused per visit. `Field.ENDS` turns it away.
- "You must be standing in a field" was never recognized: the game writes it smaller than the blue messages. Now compared with the real one (`outside_field.txt`). The red box is darker in front of black (`Hud.redMessage`).
- Only the first sprinkler makes it respawn. At 03:19 clone 1 had landed at the Pumpkin Patch and stayed.

## Skillet · 2026-12-31

Pattern for Pine Tree by Dully176, the user's file, unmodified; in the pattern list, on the F4 since 03:45; set on clone 1 at 03:48 at the user's wish (before: Bowl, spot Center), from its next trip on. Not seen running yet. His settings: spot Upper Left, distance 7 (so Natro's own way `gtf-pinetree`), camera Right 4, shift lock on, drift check off, size M (size and width change nothing), width 1, 10 minutes, 95%, walk home.
Simulated at speed 28 with walls, tiles within reach of the way (one tile beside it) of 352: Skillet 85, a lap 25 s; Kettle 97, 50 s; Bowl M 109, 32 s. It finds its place at the corner again every lap. Pollen not compared.

## Planters keep trying · 2026-12-31

**On the F4 since 03:16 on 2026-12-31** (phone time; backups `*-before-9536ad1`), not on the X7. The user saw clone 1 with no planters at 03:07: the game had refused the Tacky Planter in Dandelion at 02:42 and 03:06, and each time all places were blocked for 30 minutes. With the new build all three stood by 03:19:13 (Dandelion, Rose, Pineapple), each at the first trip. Not seen live yet: a retry.

- A failed trip is tried twice more at once, then after 2 minutes, then every 5 for as long as it takes (was 10 minutes, after the visit). Such a retry ends a visit to a field whatever the interrupt switch says, but not a boost.
- "Did not accept": 10 minutes and another field instead of 30 minutes for all places; if the sign of the new planter shows up it counts as placed. A planter we have had (`PlanterOwned<Name>`) and did not find is looked for again after 10 minutes instead of 6 hours. With nothing in the ground all earlier exclusions are forgotten every 10 minutes.
- A planter in the field that no slot knows is harvested if it is fully grown; one that still grows is left alone.

## Walking at low fps · 2026-12-31

**On the F4 since 03:16 on 2026-12-31** (with the planter change above); not judged there yet. The user reported getting stuck and drifting at low fps. Before it (clone 1, last two hours: 13 to 51 fps, middle 29): two extra jumps at the ramp on nearly every trip, "our hive did not show up" on about half of the ways home, "no sign of the Blue Field Booster" 6 of 6.

`up.sh` without arguments (used by the swap script) switches every macro on, also one that the user had stopped: use `up.sh again` or switch it off afterwards.

- Below 50 fps the walking keys change right after a picture, and what a leg is short of is made up for by later ones (`ScriptHost`, `Eyes.beat`). Fake game at 9 to 20 uneven fps, haste 5, five laps, all patterns: about a fifth of the drift (Kettle 11.3 to 1.8 tiles, KettleMid 8.0 to 1.4).
- Camera turns and other taps last until the game has drawn two pictures (they were 40 ms, lost below 25 fps).
- Two keys of one walk go down together. Before, a key that had just been up made the other one walk alone for 40 ms, at any fps: about 0.4 tiles with haste 5, in Kettle, Bowl, Diamonds and others.
- The walk to the sprinkler spot goes by distance, so haste no longer makes it too far. Without pollen for 3 minutes (was 5) it respawns.

**Not proven:** that Roblox reads keys and shows pictures the way the fake game does. After an install compare problems per hour and pictures at the field's edge with the build before, at similar fps (`fps=` in `daemon.log`). Freezes of 0.1 to 0.3 s still count as walked; whether the character moves on in them is unknown.

## Screen off while farming · 2026-12-31

For the X7: the power button makes the screen dark and the macro goes on; pressing it again brings the screen back. Also `panel <id> on|off` and "Turn its phone's screen off" under More on the dashboard (does not lock). Without a macro the button works as always.

**On the X7 since 21:10 on 2026-12-30** (phone time; `bssd-before-2d476db.apk` and `config-before-2d476db` are from before all of this). Seen there with simulated presses: the phone locks, one flash of 0.16 s, then dark for 28 s although the lock screen dimmed three times, 60-90 fps meanwhile, the character goes on gathering; the next press brings the lock screen back. The first build flickered (GOTCHAS, `requestDisplayPower`).

**The real button** (user, 21:15 to 21:16 while gathering in Bamboo): Android slept 22 times and the screen changed 22 times, no error, 73-90 fps. Six times a second press came before the macro had woken the phone and woke it itself; the screen then ended the wrong way round (lit, off, on: dark). Fixed after that (`byHand` in `Panel.wake`: such a press always shows the screen), installed on the X7 at 21:39 (2026-12-30), not pressed there since.

Not tried yet: a press that comes together with a key of the macro (`PowerKey`; none did in those 22), a long time in the dark (fps, trips, battery temperature), a call or an alarm while dark, the F4 (nobody looks at its screen), and `test_power` in `level2.py`, which needs an emulator or a phone with the test apps.

**Before an install, stop if a boost is running**: clone 3 was restarted at 21:10 on its way to a Bamboo boost and lost about 2.5 minutes of it. A restart forgets the boost; `sync <Field> <seconds left>` on that phone gives it back.

## AI gather · 2026-12-31 (branch `claude/youthful-mendel-bxr51g`)

The code for all of it is there: steps aside in the engine, settings, collecting pictures, the token model on the phone, and `scripts/tokens` for labelling, training and measuring the camera. **There is no trained model yet**, so nothing changes on a phone until someone makes one: `scripts/tokens/README.md` has the steps.

Tested on a PC only: the engine with a painted game (back on the same spot after a step aside, keys released on death, full bag and tad sync; with AI gather off the key presses are the same as before), the training on made-up pictures, the settings page in a browser. The model format runs on the same LiteRT line as in the APK.

**On the F4 since 2026-12-30 17:31:** LiteRT loads under `app_process`; a look takes about 40 ms (at most 138), no change in temperature. Clone 2 kept its fps; clone 1's figure rested on three samples, so measure longer. Both clones run Roblox 2.751.1608 as new clones with a new key. About 600 pictures per clone are collected (the limit). 100 clear ones are picked for a first labelling trial, packed for a phone with `scripts/tokens/page.py`. In a sample of 40, tokens could be told apart in about 15: near ones clearly, far ones hidden by bubbles, bees, darkness and, along the walls of Pine Tree, trees.

**Not proven:** that a trained model finds near tokens reliably (start with about 100 clear pictures); that it makes more honey. Compare one clone with it and one without, then swap them.

**Limits:** Kettle and Bowl tilt the camera, so they need a measured view for tilt 4 (Kettle with shift lock) before there are steps aside. Not with touch walking. Fields without drift compensation: 4 tiles at most.

## KettleMid · 2026-12-31

Kettle's view in Pine Tree is hidden by the trees along the walls. `KettleMid` walks the same shape around a spot near the middle and relies on drift compensation, which now works from every sprinkler spot. Settings: spot Lower Right, distance 3, camera Right 4, shift lock, drift compensation on. Clone 2 has it for comparison; clone 1 keeps Kettle (spot Lower Left).

- Around Upper Left 1 (18:21): stayed in the field for ten minutes, but drifted towards the tree on the upper left and was dark for part of every two minutes.
- Around Lower Right 2 (18:34): stayed in the field; a tree mostly blocked 3 of 36 pictures.
- Around Lower Right 3 (since 19:11): stayed in the field until the bag was full; 2 of 38 blocked.

Honey per gathering minute differs from 121 to 491 million between hours on Kettle, so compare many hours. Backups on the phone: `bssd-before-<commit>.apk`, `config-before-<commit>`.

## Field boosts in the hourly report · 2026-12-31

One green row under "Buff uptime" for each field that was boosted in the hour, with the field's picture; the bars are as high as the boost was extended (x2, x3), and the picture grows by a row per field. Checked on saved rows of both clones: Pine Tree in 38 of 38 screenshots, Bamboo and Blue Flower wherever nothing covered the icon, nothing found where no field was boosted. The other 14 fields are only checked with Natro's pictures. A game message in front of the icons and the last half minute of a boost leave gaps.

## Gather interrupt · 2026-12-31

Three switches (Fields tab, all off by default) let a due trip end a visit to a field: planters to harvest, dispensers with the Wealth Clock, field boosters. The rest of the visit follows in the same field if at least a minute is left. A boosted field (tad sync) is never interrupted. Tested in the fake game only; not on the phone yet.

## Detection and recovery · 2026-12-30

The macro now checks the bag during long sleeps and across lap boundaries. It pauses a cannon or hive search when a popup covers the sign, waits for a delayed hive sign after respawning, and verifies a planter dialog before tapping. The inventory search retries a dropped scroll. A rejected sprinkler placement stays eligible for the next visit. An explicit warning that the character is outside the field starts recovery immediately.

The build passed 201 tests and Android lint with warnings. The Android 17 emulator passed all 71 daemon checks, 27 dashboard checks and five report checks with a local mock server. The phones are still on their previous builds. Live verification is still needed for the missed-field warning and dimmer haste icons. Their tests use recorded letter shapes and brightness-scaled buff rows.

## Earlier field notes

**Milestone:** unattended loop with both accounts on the F4: join, claim hive, travel, gather, make honey, dispensers, boosters, planters
(`bss.sh macro <id> on`, or "Start macro" on the dashboard). All big features planned for version 1 exist; the long tests are still running.

**Seen working on the F4 (2026-12-27):** the loop on both clones; planters placed by the macro (manual and automatic); Glue Dispenser; Honey Dispenser;
blue booster; settings on the dashboard. The early-harvest question and its answer "No" were only tried by hand.

**Set on the phone now:** both clones gather in Pine Tree, `PlanterMode` 2 (automatic nectar), preset Blue, harvest every 2 hours (the user wants
this; they tune the rest themselves). Glue Dispenser is on for clone 1 only. Five planters from the manual mode wait until they are fully grown.

**New dashboard (branch `dashboard-ui`, not pushed):** overview, settings tabs, full-screen control; works with the real game.

**On the F4 since 07:46 on 2026-12-27:** this branch with everything below. The user has the **Diamond** sprinkler on both accounts, no Supreme Saturator.

**New that morning:** four Diamond sprinklers (seen in the game: posts on both sides of the character); "Use a public server if the private one fails"
(`PublicFallback`, on for both; used by clone 2 at 05:17); drift compensation at the field's solid corner (`Field.recenter`, on for both); a due planter
is harvested when its sign comes by while gathering (`Gardener.passing`). All seen working on the F4: clone 1 got its lost Plastic Planter at 05:19,
clone 2 came back from the corner to its sprinklers. Clone 2 is on a public server since 05:17, because the private one was full ("Tu posición en la fila: 1").

**Clone 1 was kicked from the private server at 04:41** ("kicked by the owner", then error 524) and got in again at 04:47. Cause unknown; ask the user.

**The F4 ran out of battery** about 02:18 that day. Logs, settings and the d3f4ad8 build from before are in `out/f4-battery-empty/`.

**Autostart module** (`ksu/bss_autostart`): installed on the F4; one real reboot worked without help: Tailscale, daemon and both macros were on 20 s after "booted" in
`boot.log`, about 90 s after the reboot command. The user's old `bss_boot` module is turned off (it started `bss.py`, which watches an app that is not installed).

**Unexplained:** at 02:14:40 (clone 2) and 02:14:50 (clone 1) Roblox was restarted by a command, not counted as a crash. Someone does use the dashboard ("release"
and "macro on" at 02:49:55), so probably from there; look for `dashboard:` in `daemon.log` next time.

**First harvest by the macro worked:** clone 2, Plastic Planter in Pine Tree, 02:59 on 2026-12-27; it then placed a Blue Clay Planter there.

**Timer fix** (`Absence.kt`): while an account is out of the game its planters pause and the Wealth Clock's hour starts again (user). Seen working on the F4 after a
restart ("in the game again; was away for 1 minutes"). The planters from before the battery ran empty were corrected by hand (+31 minutes).

**Camera fix** (`Camera.kt`): right after joining the macro opens Roblox's menu, reads the touch camera mode and sets Classic. Clone 2 came up on "Follow" again at the
03:33 start and was corrected. It reads Spanish words only (both clones are in Spanish); otherwise it says so in the log and goes on.

**Not proven yet:** 10 full place, wait, harvest cycles and a run of several hours (PLAN.md). A balloon that needs over 10 minutes was only simulated.

**Not done yet:** glitter on planters; haste+, bear, smoothie and oil icons; drift compensation in fields without a solid corner.

**Watch out:** Roblox sometimes ignores the join link and stays on its home screen; the macro tries again after 45 s. Ticket and Paper planters are
used up when placed. An account that logs in on another device is thrown out here. Installing a new version makes both clones join again.

**Last tests** (the build on the F4): engine and daemon tests and lint green, Level 3 16/16, **Level 2 62/64**: key timing "phone in use" in the backup input mode, 34 ms, limit 20.
This check failed all day on the emulator, for the older d3f4ad8 too (GOTCHAS). After that only the text of one log line changed.

**Haste reading fixed** (`BuffReader`): a nearly used up icon flipped between seen and missed, sliding icons and icons under a sign were not read. Walks came out
too long or short; clone 1 missed the blue cannon on 2 of 13 ways home (05:20 and 06:03) and once stood in the Royal Jelly shop with the buy window open (nothing bought).

**Haste was not the whole cause:** with that fix clone 1 missed its hive 1 time in 10 (06:55): the cannon worked, but the glider landed below the hives (16 fps then).
It respawns with its pollen and loses about 45 s. The other kind of miss, E at the shop, is blocked now: `Macro.walkHome` looks for the blue cannon's sign
before E, searches a few steps, else respawns.

**Blue cannon check works on the F4** (07:46 to 08:26): 12 ways home, never "could not find the blue cannon". 2 of 12 still missed the hive after the flight
("our hive did not show up" 07:59 clone 2, "the hive sign went away" 07:59 clone 1); each respawned with its pollen.

**Camera at every start (13:10):** clone 1's account was opened on another device at 12:21 (error 276), someone tapped "Reconnect" at 12:59 and started the macro. Only the macro's
own join set the camera, so it stayed on Follow and all hives looked "taken" for three rounds. Now `Macro.run` sets it at its start too, and `NoHive` joins again after one round.
Clone 1 had no permission for the private server (error 524) at 13:04 again and plays on a public one: ask the user about the server's permissions.

**Sprinklers by touch (13:30):** since a reconnect at 12:59 clone 1's hotbar showed no "[One]" labels and ignored the key "1": four jumps, no sprinkler, no message. The macro
now taps the first slot (`Macro.jumpAndPlace`) and checks that it goes dark (`Hud.slotUsed`), else tries again and says so in the log.

**Kettle** (Pine Tree pattern by Dully176, the user's file) is in `third_party/natro/patterns`, written out; its 52 steps were compared with the original. Shift lock works as an option now.
The user's settings for it: spot Upper Left, distance 7, camera Right 4, shift lock on, drift check off, size M, width 1, 10 minutes, 95%, walk home.

**On the F4 since 13:32 (c97e1c0, backup `out/f4-before-kettle`):** clone 1's slot reacted to all four taps (filmed 13:36). First Kettle round on both: 10 minutes, shift lock off
again, both walked home and made honey. Honey during the round: clone 1 about 3.4 B, clone 2 about 0.73 B; no fair figure for Diamonds to compare with. The camera is inside the
hedge much of the time (Kettle works along the walls), so pictures from the field are often dark.

**Third account, on the user's own phone** (POCO X7 Pro, Android 15, HyperOS 2, not rooted, plain adb over wireless debugging; the user keeps using the phone): `start` accepts one package.
Display, UHID keyboard and touch work; 80-100 fps, 1.2 GB RAM; warm (battery 38 C after 10 minutes), graphics set to manual level 1. Nothing caps Roblox's fps there either (`cmd game` is ignored).
The F4's dashboard shows it as clone 3: `Peers.kt` reads `/data/local/tmp/bss/peers` (address, key, number; private, never in the repo) and passes requests on. After a reboot of the
X7 its daemon must be started again over adb: `SERIAL=<address:port> scripts/bss.sh start com.roblox.client --no-walk --web tailscale`.

**`TouchWalk` broke on 2026-12-30: Roblox now shows a bigger stick in another place** (centre 165,333, radius 78; before 82,464 and 46), and the macro touched the old place blindly.
`Ring.find` now looks for either ring in every lap; without one the lap is walked with keys and the log says "the on-screen stick did not show up". On the X7 since 00:15 on 2026-12-31
(backup `*-before-d8bc6b4`), `TouchWalk`=1 again: every lap found the big stick and the knob goes to its edge in all four directions. Not tried since: switching apps while it gathers.
The bigger jump button does not reach the tool finger at 700,400. The X7 had been off and was switched on at 21:44 (battery at 12% before), so its daemon log starts there.

**X7 Pro, 15:33 build: walks fields by touch (`TouchWalk`=1).** Someone uses that phone, and Android holds keys for a hidden display until the animations on the main screen end
(2.7 to 5 s measured), so it ran out of Pine Tree. Filmed since: 22 app switches in 35 s without leaving the field. Trips (hive, cannon, planters) still use keys, so they can fail while someone switches apps.
The same build follows haste to the end of its icon, opens the respawn menu through the logo, and taps the settings tab again if the first tap was lost (happened on two joins).
Runs ActualPineSkirt with the user's settings (120 minutes, Reset). Battery 42 C. All three accounts share the user's new private server. The F4 still has the build before English and ActualPineSkirt.
The phone's screen timeout was set to never on the user's request (was 60000 ms: `settings put system screen_off_timeout 60000`).
The bag only counts as full if it looked full for a whole lap (Clone 3 is an alt that should fill as slowly as possible; its capacity drops from 302M to 37M for a moment when it steps off the field or into the corner).
Clone 3 still left Pine Tree through the back left corner (16 of 222 pictures, 15:51-16:30). New: pattern `ActualPineSkirtTrim` (2 tiles less back, 1 less right), late haste and freezes are taken out of the walked distance. Installed 16:37, and since 17:13 with `BuffReader.fading` (haste icon followed to its end): 2 of 57 pictures at the field's edge, none on the snow (17:20-17:30, 33 fps).
**Tad sync** is installed on both phones (2026-12-28, 17:36 F4, 17:41 X7): clone 1 `TadSync` Lead, clones 2 and 3 Follow. First real boost 17:38 (Bamboo): read correctly, all three farmed it.
Only Blue Flower and Bamboo messages were seen for real. That first boost showed three bugs, fixed the same evening: nectar levels far too low (a full Comforting icon read 15-30%; `Nectar.read`),
a character killed by Rhino Beetles went on "gathering" at the spawn (`Health.kt`, read from the health bar), and keys delayed by the X7 made the game drop the touch stick for good (pressed again every lap now).
Clone 3's bag does not matter (user): restart it at any time. Clones 1 and 2: not during a boost.
Last tests: PC tests and lint green, Level 3 16/16, Level 2 69/71 (only "phone in use" key timing, as always on the emulator).

**DullySetupv2** (the user's zip, 2026-12-28) is in as patterns for boosted fields: clone 1 `DullyBambv2`/`DullyBFF`, clone 2 `bambalt1-v2`/`bffalt1-ver2`, clone 3 `bambalt2`/`bffalt2`. Pine Tree keeps the user's own choices (Kettle, ActualPineSkirtTrim).

All of this is on all three accounts since 18:19 (backup `out/f4-before-glitter`). Tests: PC green, Level 3 16/16, Level 2 only key timing. Tried on clone 3 with `sync Bamboo 420` (18:09): lands in the corner, walks `bambalt2`, stays in the field. **Glitter** (`Glitter.kt`): clone 1, slot 5; first real one 18:46:34: 23 to 22, 15:00 cooldown on the slot, all three accounts stayed until 19:01:37.

Clones 1 and 2 reset instead of walking home (`FieldReturnType1` Reset, user, 18:30: the way from Pine Tree misses the blue cannon). `setups.txt` says Reset for the main patterns too; on the F4 since 19:13 (backup `out/f4-before-reset`), not needed on the X7.

Pine Tree boosts were not read until 20:50 ("Pine Tree Forest Boost", and a box of 18 rows): fixed in `Messages.kt`, build on the F4 (backup `out/f4-before-pine`); the X7 does not need it.

**Evening of 2026-12-27:** Pine Tree boost at 21:10 read, shared, extended by a glitter at 21:24:46 on all three accounts. The X7 was rebooted at 22:02: its settings file was wiped (rebuilt from old session records;
planter times are estimates) and Roblox ignored keys. Both fixed (`SavedValues`, `Shell.noticeKeyboard`), on the X7 since 22:52 (clone 3 claimed a hive at 22:55) and on the F4 since 22:57 (backup `out/f4-before-keyboard`).
Tests: PC and lint green, Level 2 69/71 (only "phone in use" key timing, as always on the emulator); Level 3 not run, the dashboard did not change.

**"Start BSS"** (second icon of the dashboard app, on the X7 since 23:36): Start all, this phone, worker phone. This phone over its own wireless debugging (paired once by code), the worker phone over adb port 5555.
Tried on the emulator: pairing, start, start with wireless debugging off, both phones; Level 3 16/16. On the real phones only `up.sh` with the daemon already running. The user still has to pair the X7 and allow the app on the F4's screen.

**Macro uptime** on the dashboard (`MacroRunner.uptimeS`) and the density fix (GOTCHAS, `wm density reset`): on the X7 since 01:14 on 2026-12-28, on the F4 since 02:38. The user allows installs there, but never while clone 1 has a field boost. "Start BSS" had its first real start on the X7 at 00:44.

**Discord and hourly report** (2026-12-28): settings tab "Discord" (webhook link, hourly report, messages None/Problems/All, name), command `report <id> [send]`. Honey, bag, buffs, nectar, planters and
time shares as in Natro's StatMonitor. Layout follows the user's Natro pictures since the second build, on the X7 since 02:12 on 2026-12-28 (backup from before the feature: `out/x7-before-report`). On the F4 since 02:38 (backup `out/f4-before-report`), together with the density fix and macro uptime.
No webhook link was set yet, so no report has reached a real channel; sending was tried with a fake Discord (`scripts/test_report.py`, 6/6). Never seen in a real picture: honey of 13 digits, white boost,
bear, jelly bean share, guiding, festive mark, tide, mondo and reindeer icons (matched with Natro's art only).
Tests: PC, lint and `test_report.py` green on the second build; Levels 2 and 3 only on the first one: Level 3 20/20, Level 2 67/71 and 68/71 (only "phone in use" key timing, 21 to 40 ms, as always on the emulator).

**Open:** a full bag is noticed only after a whole full lap; clone 2 (Kettle) lost 41, 57 and 80 s in three rounds. Idea: go home after about 10 s full in a row, but keep ignoring short capacity drops (clone 3). Offered to the user, not answered.

**Next step:** the glider's landing in `wf-pinetree.ahk`: film a miss from the cannon to the hive (`/frame`), compare with a good flight; low fps is suspected, not proven.
`FieldReturnType` = Reset avoids the walk altogether. Then compare nectar with the picture in a darker session (GOTCHAS).

**X7's battery ran empty at 02:28 on 2026-12-28** with the macro on; at the next start it said "the system has been destroyed" once. Afterwards verified boot was green and locked, clone 3's settings were complete.
Macro on again at 02:34 (battery 6%, rising while plugged in). Its debugging port changes at every reboot. Offered, no answer yet: stop the macro below 20% on the X7 (not on the F4, whose reading is wrong).

**Flat look** (2026-12-29, `style.css`, `overview.js`; why: DECISIONS): replaces the glass look. PC tests and lint green, Level 3 27/27, also looked at in a browser at 360, 390 and 1440 px, light and dark. On both phones since 19:27 on 2026-12-28 (phone time; build 47baf42, backups `out/x7-before-flat`, `out/f4-before-flat`): the F4 now has the haste, cannon and full-bag fixes too. All three macros on.
Clone 3's first two cannon trips after that failed ("the cannon sign did not show up" after three more jumps each); after it joined again the third worked at once (19:29). Same cannon code and settings as the build before, which had no such failure in 21 trips but also joined again after three problems right after its start (17:38). Clone 1 on the F4 failed once the same way (19:30:05, 1 of its first 4 trips; none in 25 with the build before), then got there. Cause unknown: count cannon failures per trip on both phones before changing anything; low fps after a start is only a guess.
**Reports page** (2026-12-28): the dashboard keeps and shows every hourly report of the last 7 days per clone (`Reports.kt`, `reports.js`), more compact panes. Tests: PC and lint green, Level 3 27/27.
On both phones since 12:41 on 2026-12-28 (backups `out/f4-before-glass`, `out/x7-before-glass`). Nothing is pushed: the GitHub repo is public and empty, and the user said not to push. A report of a real full hour has not been kept yet; the saving code ran on the emulator.

**2026-12-28, after 13:25:** built and tested: sharper live picture for the clone looked at, honey fix for 11 digits, balloon every 8 minutes in a boost too (`ConvertBalloon=Every`, `ConvertMins=8` on all three clones).
PC tests and lint pass; Level 3 27/27 (before the balloon change). To check on the phones: a balloon during a real boost, clone 3's honey in a report. Backups: `out/f4-before-balloon`, `out/x7-before-balloon`.

**2026-12-28, 14:15:** built and tested on the PC, on the F4 since 14:18 (backup `out/f4-before-glide`), not on the X7: claiming walks from hive to hive, the Settings tab is checked before scrolling, `wf-pinetree-glide`. The F4 runs the 13:25 build (balloon every 8 minutes, sharper picture).
The X7 stopped answering at 14:10 (debugging and daemon both off, phone online). **When it is back:** clone 3 still has the test values `ConvertMins=1` and `FieldReturnType1=Walk`; set 8, install, film some ways home, and only then the F4 (clone 1 walks home, no boost). Set `Reset` on clone 3 if the glide misses.
**Next:** count clone 1's ways home on `wf-pinetree-glide`; if it works, clones 2 and 3 should walk too, because Reset loses the bag (GOTCHAS). Then `Macro.hop`: empty the bag before leaving for a boost.

**2026-12-28, 14:45, the macro repairs itself** (`Alive.kt`, `up.sh check/again/keep`, `KeepAlive.kt`; why: GOTCHAS, X7 14:10). On the X7 since 14:43 (backup `out/x7-before-keepalive`), clone 3 has `ConvertMins=8` and walks home.
Tried on the emulator: Android restarted (back in 32 s), daemon frozen, killed, stopped on purpose (stays off). On the X7: daemon and watcher killed, the app's job (started by hand) had it back in 8 s.
Not seen yet: the app's job after a real reboot of the X7. The first hive was claimed at once at 14:43 (key "W" after joining).
On the F4 too since about 14:55 (backup `out/f4-before-keepalive`), with the new boot module script. Clone 1 on `wf-pinetree-glide`: 3 of 3 trips home. Asked the user: clone 2 from Reset to Walk?
Clone 1 was stopped from the dashboard at 14:55 and 14:58 (its account is in use on another device, error 276): leave it off until the user starts it.
Clone 1: the user harvested the Festive Planter on 2026-12-28 about 17:09; Blue Flower is open to its planters again. The macro still does not know that planter.

**2026-12-28, 15:39:** the dashboard's port opens itself again (`Port.kt`), "Start BSS" also tests it. On the X7 since 15:39 (backup `out/x7-before-port`), tried there with a real Tailscale reconnect. Not on the F4 yet: it can lose its dashboard the same way.
Clone 3 missed its hive once on the glide way home (15:37:47, 1 miss).
PC tests and lint green, Level 3 27/27 on this build.

**2026-12-28, 16:09: hourly reports are whole hours** (`Hourly.kt`): 60 minutes in the game without a break, from 0 after a restart or a disconnect; Discord gets nothing for a cut hour. On the X7 since 16:09 (backup `out/x7-before-fullhour`);
seen there: the hour began at 16:09:44 with the first honey after joining. No whole report in the real channel yet, first whole hours came at 17:32 (clone 2) and 17:36 (clone 3) (it rejoined at 16:35 after three small problems, which no longer happens).

**Boost message under a full hotbar** (`Messages.kt`, GOTCHAS): fixed after clone 1 missed a Blue Flower boost x 3 at 15:34. Not on the X7 (clone 3 only follows, it reads messages just for glitter).
Ways home on `wf-pinetree-glide` until 17:03: clone 3 9 of 15, almost all misses with much haste. Fixed in 66664c2, on the X7 since 17:36 (backup `out/x7-before-haste`), not on the F4 yet; next: count clone 3's ways home and cannon trips: hive 3 waits for its sign and else
goes on to the ramp, a second jump at the cannon, haste ends by the clock, and only three problems without a field between them (or three missed ways home in a row) rejoin.
Tests on this build: PC and lint green, Level 3 27/27, `test_report.py` 6/6.
On the F4 since 16:28 (67701a7, backup `out/f4-before-fullhour`), with the dashboard port fix. The user stopped clone 1 on the dashboard at 16:27:48: leave it off until they start it. Clone 2 plays, its report hour began at 16:32:36.
The user said yes: clone 1 walks home in boosted fields and DullyBFF lines up every 2 rounds (fca04bc), on the F4 since 19:44 (backup `out/f4-before-walkhome`). Not judged yet: count the ways home from Blue Flower.
A second jump does not cure every missed cannon: clone 3 failed twice and clone 1 once right after the 19:27 start, each with three more jumps; clone 3 had 15 of 15 before that. Cause open.
**Enzymes** (`Enzymes.kt`, 2026-12-28 20:00): `EnzymesSlot`, every `EnzymesMins` (10) while a boost is on. For clone 1, slot 4. PC tests, lint and Level 3 (27/27) green. Seen live: 20:39:23 and 20:49:23, count 62 to 61.
**Snowflakes** (`Snowflakes.kt`, 2026-12-28 20:15): clone 3 uses one every 3 s from slot 3 while clone 1's macro makes honey (`Sync.honey`, command `honey`). On both phones (4ad1526): F4 since 20:37 (backup `out/f4-before-nectar`), X7 since 20:46 (`out/x7-before-snowflakes`). First snowflakes not seen yet.
**Full bag before the glitter** (20:15): leaving a boosted field with 3 minutes or less left uses the glitter first (`Glitter.leaving`).
**Asked the user, no answer yet:** go back to the hive at once when the trip misses the field ("You must be standing in a field"); clone 1 lost 6 minutes to it at 20:26 on 2026-12-28.
