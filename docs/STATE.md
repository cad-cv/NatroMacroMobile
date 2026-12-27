# State (rewrite at the end of every session)

**Milestone:** unattended loop with both accounts on the F4: join, claim hive, travel, gather, make honey, dispensers, boosters, planters
(`bss.sh macro <id> on`, or "Start macro" on the dashboard). All big features planned for version 1 exist; the long tests are still running.

**Seen working on the F4 (2026-12-27):** the loop on both clones; planters placed by the macro (manual and automatic); Glue Dispenser; Honey Dispenser;
blue booster; settings on the dashboard. The early-harvest question and its answer "No" were only tried by hand.

**Set on the phone now:** both clones gather in Pine Tree, `PlanterMode` 2 (automatic nectar), preset Blue, harvest every 2 hours (the user wants
this; they tune the rest themselves). Glue Dispenser is on for clone 1 only. Five planters from the manual mode wait until they are fully grown.

**New dashboard (branch `dashboard-ui`, not pushed):** overview, settings tabs, full-screen control; works with the real game.

**On the F4 since 03:33 on 2026-12-27:** this branch with the nectar fix, the log of dashboard commands, the timer fix and the camera fix below.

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

**Open: clone 1's Plastic Planter in Pine Tree.** The macro stands next to clone 2's planter there, sees no sign, and the planter is not in the inventory. It costs about
90 seconds every 10 minutes. Ask the user, or look for it by hand; if it is gone, clear slot 1 of clone 1.

**Not proven yet:** 10 full place, wait, harvest cycles and a run of several hours (PLAN.md). A balloon that needs over 10 minutes was only simulated.

**Not done yet:** field drift compensation; glitter on planters; haste+, bear, smoothie and oil icons; sprinkler types other than Supreme/Basic.

**Watch out:** Roblox sometimes ignores the join link and stays on its home screen; the macro tries again after 45 s. Ticket and Paper planters are
used up when placed. An account that logs in on another device is thrown out here. Installing a new version makes both clones join again.

**Last tests** (final code): engine and daemon tests and lint green, Level 3 16/16, **Level 2 62/64**: key timing "phone in use" in the backup input mode, 30 ms, limit 20.
This check failed all day on the emulator, for the older d3f4ad8 too (GOTCHAS).

**Next step:** in a darker game session compare nectar with the picture (fix proven on screenshots only) and look for haste (GOTCHAS). Then field drift: Natro looks for the neon blue tube of the
Supreme sprinkler, on the F4 exactly (0,215,255). It was visible in 5 of 9 pictures only, because the camera is close; try zooming out in the field and
back in before going home (`Hud.facesAway` and the hive search were tuned at the present zoom).
