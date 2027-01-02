# Decisions (append only)

- 2026-12-27 Display flags = scrcpy's set **plus `STEAL_TOP_FOCUS_DISABLED` (1 << 16)**. Needed for two displays, see GOTCHAS.
- 2026-12-27 `DESTROY_CONTENT_ON_REMOVAL` is set (scrcpy's default), so a dying daemon cannot drop a game onto the phone screen.
- 2026-12-27 dpi fixed at 220: gives 960x540 the same dp width as a phone (about 393 dp), so Roblox shows its phone UI.
- 2026-12-27 The keyboard is associated before the UHID device is created; the daemon refuses to run if it ends up unbound.
  Otherwise it could type into the phone's own screen.
- 2026-12-27 W and S alternate (2 s each) instead of being held together, because together they cancel out.
- 2026-12-27 The daemon refuses any uid but 2000. The command socket accepts only uid 0 and 2000.
- 2026-12-27 A dim wake lock keeps the screen on, instead of changing the user's screen timeout setting.
- 2026-12-27 Links passed to `join` are never logged.
- 2026-12-27 A dead app is restarted and counted (`restarts=`); any restart fails the 30-minute Phase 0 run.
- 2026-12-27 Project is GPL-3; parts derived from scrcpy (Apache-2.0) are listed in NOTICE.
- 2026-12-27 Dashboard = a web page served by the daemon (user asked for it during Phase 0). Any host device can open it and
  nothing needs installing. Off by default, only on the Tailscale address (the interface must be the VPN, because mobile
  carriers use the same 100.64/10 range), and every request needs a 128-bit key.
- 2026-12-27 Dashboard keys are leases (`hold`): the phone releases a key 1 s after the browser stops repeating it.
- 2026-12-27 The dashboard shows cached RAM/health from the 10 s log line. Polling `am stack list` for it would delay keys.
- 2026-12-27 The dashboard app is only a WebView around the daemon's page, so page changes never need a new APK. It accepts
  links to private addresses only, because the page is plain http (Tailscale encrypts it).
- 2026-12-27 `Interpreter` runs Natro's AHK files as they are; the engine only provides keys, sleeps, walking and the cannon step.
- 2026-12-27 Signs are matched against text templates made from screenshots, at a fixed place on the 960x540 screen (real signs score
  1.00, the closest wrong one 0.39, limit 0.85).
- 2026-12-27 Any macro failure ends in a respawn at the own hive; three in a row, or a missing HUD, in a fresh join.
- 2026-12-27 Settings keep Natro's names; private server links are never printed.
- Settings live in one list (`Options.kt`), checked on the phone; the page only draws it. A new field forgets the old field's values, as in Natro.
- The "Tap" box in front of an action replaces Natro's `e_button.png`; it has the same place and pixels for every action.
- Trips start and end at the hive (respawn after each), like `nm_Reset` before each trip in Natro.
- Planters are found by reading their names in the inventory (`Titles`): each of the 12 names is laid out from letter shapes and compared as a
  whole. Own name scores 0.04-0.06, the closest wrong planter 0.19, other items 0.48 and up; limit 0.2 and it must be the best of the 12.
- A planter slot harvests when "Full" by default (Natro: "Timed"), so nothing is harvested early unless the user asks for it.
- The planter is saved before "Yes" is tapped and cleared again if the game refuses, so a stop in between cannot lose it.
- A planter that is missing waits an hour, a refused one 30 minutes, any other trouble 10. The macro farms meanwhile.
- Order between gather trips: planters, boosters, dispensers (PLAN.md; Natro does dispensers before boosters).
- The Glue Dispenser is a normal trip whose `Job.key` (a Gumdrop, dragged from the inventory) opens the door at the end of the path.
- The hive balloon follows Natro's `ConvertBalloon` ("Gather": after every field, or if the last time was over 45 minutes ago), at most 10 minutes.
  Running out of time there is not a failure; a bag that does not empty in 5 minutes is.
- Automatic planters (`PlanterMode` 2) are Natro's Planters+ with its Blue, Red and White presets. A preset sets the defaults, so changed values show yellow.
  Levels are read at the hive before a planter is chosen. Left out: placing in the gather field ("sipping") and gathering in planter fields.
- 2026-12-30 Automatic planting follows Natro's rewrite-planters snapshot 6b9f7838. The scheduler compares all free slots together,
  then recalculates after each trip. It projects nectar decay and harvests in time order. A fixed interval aligns with the earliest
  upcoming harvest, so the first cycle after a refill can be shorter. Automatic timing compares 6, 4, 3, 2 and 1.5 hours.
  New slots store PlanterDuration in seconds so the dashboard can show progress independently of speed bonuses and the nectar cap.
- 2026-12-27 New dashboard (design approved by the user): overview, settings in five tabs, full-screen control. It follows the device's light or dark setting.
  `Overview.step` reads the step from the macro's status text; a new status text in `Macro` or `Gardener` needs a look there (`OverviewTest`).
- Taps from the dashboard are sent as touches, like the macro's: a mouse click can switch Roblox to its other camera mode, and the macro may start again
  right after. Right click and wheel are still the mouse.
- `copy <from> <to>` takes over all choices except what belongs to the account (`Options.PERSONAL`: move speed, hive slot, bees, server link).
- 2026-12-27 Autostart is a KernelSU module, not an app: the daemon needs uid 2000 with the uhid group. It sends Tailscale's own `CONNECT_VPN` broadcast, and after
  10 minutes without Tailscale it starts the macro without the dashboard. It does not restart a crashed daemon; it only acts at boot.
- 2026-12-27 Time out of the game is measured by the daemon (`LastInGame`, once a minute while the pollen bar is visible), so it also covers a dead phone and works with
  the macro off. A covered screen without an app restart does not count as leaving.
- 2026-12-27 The macro sets the camera mode through Roblox's menu at every join instead of editing its settings file: the file already said Classic and was ignored.
- 2026-12-27 Drift is undone by walking into the field's solid corner and back by a fixed distance (every 90 s), not by Natro's search for the sprinkler: the user has
  Diamond sprinklers, whose teal posts are mostly hidden, and many tokens have the same colour. Only Pine Tree, Spider and Pineapple have such a corner.
- 2026-12-27 With `PublicFallback` the private server gets two tries (45 and 75 s) at every join before a public one. The macro never leaves a public server just to go back.
- 2026-12-27 Kettle is written out by hand: the original uses arrow functions, try/catch and rewrites its own file, which our AHK subset does not need otherwise.
- 2026-12-27 An account on another phone has its own daemon there; one dashboard passes requests on, so the browser needs one key and a phone that is off affects only its own card.
- 2026-12-27 `TouchWalk` walks fields with the on-screen stick, only after a join by the macro itself that found the touch camera on Classic, and not with shift lock (needs the keyboard). Keys stay the default: exact, and fine when nobody uses the phone.

- **Tad sync** (2026-12-28): no server in the middle. The leader's phone holds the boost (`Sync`) and posts it to the phones in its `peers` file until they answer. Seconds left travel, not a time of day, because clocks differ.
  So the leader must run on a phone that has the others in its peers file (the F4). Both ways round is safe: a boost that is known already is not passed on.
- The boosted field is read from the game's message (`Activated "Bamboo Field Boost"`), not from the buff icon: letters cover all 17 fields, icons would need a picture of each.
- The hourly report does read the icon: it needs the whole hour, also boosts from before the macro started. Natro has a picture of all 17 fields (planter timers) that fits the game's icon. The gold behind it is see-through, empties from the top and is covered by the "x2" on the right, so only the solid picture and the lowest rows on the left count.
- A follower that is called away respawns and keeps its pollen if the bag is under half full; dispensers, planters and the hive balloon wait until the boost is over.
- After a death the macro goes straight back to the field (`Macro.hop`), and it does not count as a problem: three deaths in a row must not cause a new join.
- DullySetupv2: a pattern may bring its own way to the field and its settings (`setups.txt`). Tad sync applies all of it; in a normal field slot the way is only used with the sprinkler spot Center, where it ends. The alts' camera tilt is left out, because the hive check needs the normal view. Its `wf-` files are not used: they type "e down" as letters, and Natro's own ways home do the same job.
- Glitter (user's wish): used in the last 60 s of a boost, while the pattern goes on; the leader stops making honey for it. The timer only starts again if the game confirms it: the "Activated ... Field Boost" message, or a slot that stays dark for over 2.5 s (a refusal darkens it for about one). Once per boost: it cools down for 15 minutes (user).
- 2026-12-27: settings are written twice, the file itself as before and a backup forced onto the storage by its own thread. Forcing the main file would hold up the macro thread, which saves while it walks.
- 2026-12-27: the start app is part of the dashboard app and brings its own adb client (libadb-android), so it needs neither root nor Shizuku. It never copies the PC's adb key; each phone's owner lets it in. One app starts all phones,
  since the F4 already starts itself at boot and keeps adb open on port 5555. A phone's list of accounts lives on that phone (`start.args`), not in the app.
- 2026-12-28: hourly report after Natro's StatMonitor, drawn on the phone at a third of the size (2000x1933; the full size needs 140 MB). Every phone sends its own clones' reports; the webhook link stays in that phone's settings, is never
  shown, copied or logged. Not ported: Pop Star (needs Natro's other script; bloat has its row), the numbers of blessing, bloat, tide and mondo (shown as ON), kills and quests (counts of this macro instead), bot token mode.
- The honey counter is read through Roblox's button instead of hiding the button: Roblox offers no way to hide it. Fixed digit places in several sizes, not a search for gaps, because digits touch each other.
- 2026-12-28 (user: "it should look like this"): the report follows Natro's own picture. Pop Star has its row (Natro's rule: seen once, gathering, and its icon is not solid);
  blessing's number is read, bloat's and tide's follow from how full the icon is, as in Natro. Natro's six stats; kills and quests stay 0 until the macro does them. Bot token mode is still not ported.
- 2026-12-28 Every hourly report is kept 7 days on the phone of its clone (picture and a few numbers), also without a webhook; the last part of an hour too, if the macro ran 10 minutes of it.
  The dashboard shows them on the Reports page; "Now" is drawn only when opened. Glass look (user's wish): only the bar on top blurs; the background is smooth and stands still, so the panes need no blur and phones stay smooth.
- 2026-12-28 Live pictures: the clone being looked at (under the mouse, tapped, or most in sight) comes at 960x540, quality 80, up to 15 a second (20 under control); others in sight 480 wide every 0.4 s; out of sight none.
  Two requests per clone overlap, so a long way to the phone does not halve the rate. Measured over Tailscale: 2.4 to 12-14 a second; the F4's games lose about 3 fps while someone watches.
- 2026-12-28 The user wants the balloon every 8 minutes, in a boost too. `ConvertBalloon=Every` now does that by the clock: home from any field when `ConvertMins` have passed since the last one was finished.
  Exceptions: the glitter goes first, and in the last 150 s of a boost the clone stays. "Gather" still leaves the balloon until the boost is over.
- 2026-12-28 Pine Tree uses two paths by Dully176 that the user sent: `wf-pinetree-dully` (blue cannon, first person, no shift lock; not used, see below), `gtf-pinetree-dully` only with sprinkler Center, distance 1 (it ends in the corner).
  Left out: his camera tilt (hive check). First person is 5 zoom steps in, then 4 out, so the zoom ends the same every time. Natro itself went back to a way home without a cannon (NatroMacroDev 599c2fc): the next thing to try if this misses.
- 2026-12-28 Claiming a hive walks along the row (9.2 tiles per hive, as in Natro's nm_claimHiveSlot) instead of a respawn per hive (user). Order: preferred, the nearer end, then the other side. One respawn and a second round only if none was free or a claim got no answer.
- 2026-12-28 `wf-pinetree-dully` missed 5 of 5 times on clone 3 (X7, 50-80 fps): 3 times beside the cannon, because it walks only 16 tiles into the corner (30 and 25 now), once a flight left of the hives; its zoom never reached first person, and a stop halfway left the camera turned, so the next trip went wrong too.
  `Field.home` is now `wf-pinetree-glide`, Natro's newest way home: along the wall, jump and glide, no cannon.
- 2026-12-28 The macro looks after itself (user: "make it always work automatically"): file `on` = macros the user wants on (`Wanted`; Stop clears it), `up.sh keep` beside the daemon, and the app's 15-minute job plus boot receiver for this phone. Macros that were stopped stay off.
- 2026-12-28 An hourly report covers 60 minutes in the game without a break, not a clock hour (user: "they need to be full", "started from 0 when restart/disconnected"). A disconnect cuts the hour; the part stays on the dashboard if it is 10 minutes or longer, Discord gets whole hours only. The session totals go on after a disconnect.
- 2026-12-28 Gathering resets the count of failures: joining again costs the hour of the report. Three ways home in a row that miss the hive still join again, because the honey of each is lost.
- 2026-12-29 Flat look instead of the glass (user: "deslop", rules of github.com/LeoStehlik/no-slop-ui): solid surfaces, 1px borders, corners 6 to 8 px, no gradients, blur, shadows or pills. The colors are the ones the user approved on 2026-12-27.
  Honey means "on" or "happening now" and nothing else. Nothing lies on the live picture except a warning, because labels there hid the hotbar. Nectar is bars with full names, not rings with "Com", "Mot". A stopped clone shows no steps of the round.
- 2026-12-28 Sprinklers are placed once per field and spot, not on every arrival as in Natro (the user: they stay until you die, rejoin or place others). `Macro.placeSprinklers` remembers field, type, spot and `Travel.lives`; a refused or unseen one is placed again next time.
- 2026-12-31 AI gather keeps the Natro pattern, steps aside for a token near it and walks the exact way back to the same spot (user: "pattern plus detours"); all kinds of tokens count, each with a priority (user). Off by default, and only offered when a model is on the phone.
  It never steps aside in a camera view that was not measured, with touch walking, or on a picture older than 0.6 s: then the plain pattern runs.
- 2026-12-31 The token model is our own small network on MobileNetV3-Small (BSD-3), not YOLO: Ultralytics is AGPL-3, and a middle point is all a walk needs. It is trained on the user's own pictures, on a PC.
- 2026-12-31 LiteRT 1.4.2, not a 2.x version: those need a newer Kotlin (metadata 2.3 or 2.4, we have 2.2). ONNX Runtime's library is six times as large. The daemon is not installed, so `LiteRt.open` loads the class through a loader that knows the APK's library folder.
- 2026-12-31 Collected pictures go to `tokens/`, not `out/`, which every start wipes, and are JPEG (quality 95), because PNG would need several times the space.
- 2026-12-31 Steps aside and tokens picked up are in the log, a line for each field visit. The hourly picture has no room for them: Natro's six statistics fill the box.
- 2026-12-31 Turning Kettle's camera around (`KettleOpen`, 13de3f5, removed again) did not help: filmed on clone 2, still dark most of the time. The trees along the walls hide the view, not the side the camera is on.
- 2026-12-31 `KettleMid`: Kettle without leaning on the walls, around a spot near the middle; `Field.recenter` undoes its drift every 90 s (user: go to the middle, the corner only for drift). Clone 1's pictures away from the wall were clear in 10 of 10. First visit on clone 2 around Upper Left 1: clear for two minutes, then dark again from drift towards the tree until each trip to the corner. So its spot is Lower Right 2, and `Field.recenter` works from every spot.
- 2026-12-31 A gather interrupt keeps the rest of the visit instead of starting it anew: with a trip every 15 minutes and a field of 20, the second field would never get its turn. Boosted fields are not interrupted: a boost is worth more than a trip that can wait.
- 2026-12-31 Farming with a dark screen switches off the panel only; Android is never allowed to sleep. The power button works as the user knows it (press: dark and locked, press: lit), the dashboard's button does not lock. Android is woken half a second after the press, so that it has locked first. Rejected: turning off the power button's sleep in Android's settings, because the button would be dead if the daemon ends.
- 2026-12-31 `ConvertBalloon=Every`: at the hive anyway and no boost waiting, a third of `ConvertMins` is enough (user: "make it not forget balloons"; after a missed booster it left with a balloon 4 of 8 minutes old).
- 2026-12-31 `fast.sh` needs root and runs on the F4 only: big cores at 80% or more while a macro is on, back to normal at a battery of 43.0 degrees until it is below 40.0. Android's own limits against heat stay.
- 2027-01-02 Cool Breeze has one timer on one phone that asks the clones, instead of a clock per phone: two clocks would drift or use two at once. Turns that are over are skipped, never made up for.
  If a request gets no answer, nobody else takes that turn, because the snowflake may have been used. The tap runs beside the macro loop, which looks at the hotbar only in the field and at the hive.
