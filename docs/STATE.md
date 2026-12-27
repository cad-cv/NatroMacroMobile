# State (rewrite at the end of every session)

**Milestone:** unattended loop with both accounts on the F4: join, claim hive, travel, gather, make honey, dispensers, boosters, planters
(`bss.sh macro <id> on`, or "Start macro" on the dashboard). All big features planned for version 1 exist; the long tests are still running.

**Seen working on the F4 (2026-12-27):** the loop on both clones; planters placed by the macro (manual and automatic); Glue Dispenser; Honey Dispenser;
blue booster; settings on the dashboard. The early-harvest question and its answer "No" were only tried by hand.

**Set on the phone now:** both clones gather in Pine Tree, `PlanterMode` 2 (automatic nectar), preset Blue, harvest every 2 hours (the user wants
this; they tune the rest themselves). Glue Dispenser is on for clone 1 only. Five planters from the manual mode wait until they are fully grown.

**New dashboard, not on the F4 yet:** overview, settings tabs, full-screen control (branch `dashboard-ui`). Tested in a browser with made-up values and on
the emulator with the test apps. Not seen yet with the real game: bag and nectar levels, planter times and trips on the overview.
To install: `scripts/bss.sh stop`, `push`, `start ...` (both clones join again), and the new `viewer-debug.apk` on the host phone (only for its light look).

**Not proven yet:** the first harvest by the macro (clone 2, Plastic Planter in Pine Tree, due 02:24 phone time on 2026-12-27; then clone 1 at 02:51).
PLAN.md asks for 10 full place, wait, harvest cycles, and a run of several hours. A balloon that needs over 10 minutes was only simulated.

**Not done yet:** field drift compensation; glitter on planters; haste+, bear, smoothie and oil icons; sprinkler types other than Supreme/Basic.

**Watch out:** Roblox sometimes ignores the join link and stays on its home screen; the macro tries again after 45 s. Ticket and Paper planters are
used up when placed. An account that logs in on another device is thrown out here. Installing a new version makes both clones join again.

**Last tests:** Level 1 green, Level 2 64/64 and Level 3 16/16 on the emulator (new dashboard). The F4 runs commit f78ba59. The backup input mode
(`inject`) once missed its 20 ms limit (22.9 ms) while the PC was busy; the mode in use (UHID) stayed under 4 ms.

**Next step:** install the new dashboard when the user says so and compare its levels with the picture. Then check the first harvests in `/data/local/tmp/bss/daemon.log` (`grep macro`). Then field drift: Natro looks for the neon blue tube of the
Supreme sprinkler, on the F4 exactly (0,215,255). It was visible in 5 of 9 pictures only, because the camera is close; try zooming out in the field and
back in before going home (`Hud.facesAway` and the hive search were tuned at the present zoom).
