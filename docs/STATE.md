# State (rewrite at the end of every session)

**Milestone:** Phase 0. Tested on an emulator and on the F4 with the test apps. Not yet run with Roblox.

**Works (emulator, API 37, shell uid, no root):** two displays, one UHID keyboard bound to each, W/S and A/D at the
same time, mouse/touch, restart of a dead app, PNG + stats every 10 s, clean stop and clean kill.

**Last test:** `./test.sh`: Level 1 green (3 unit tests, lint). Level 2: 46 of 46 on the emulator.
Input A (UHID) is well inside the 20 ms limit (median 1 ms). Input B (inject) missed it by a few ms on some earlier runs.
10-minute soak: 592 key events per copy, all in order, 60 fps, 0 restarts, 1 event over 20 ms (26.5 ms).

**F4 (22021211RG, API 37, `com.roblox.client0` / `client1`, both 2.750.2046):** Level 2 = 46 of 46 once MunchBoost's 4 s
`dumpsys` loop is stopped (it returns on reboot). Both clones run off-screen, join Bee Swarm and accept their own keys only.
The 30-minute run started 2026-12-27 04:41 UTC; result not recorded yet.

**Dashboard + app (`viewer/`):** tested on the emulator only (Level 2 58 of 58, Level 3 11 of 11, plus a desktop browser). Not yet installed on the F4.

**Next step:** judge the 30-minute run, then restart the daemon on the F4 with `--web tailscale`, then test mouse, wheel
and `,` `.` in Roblox. Phase 1 must not start before Phase 0 passes.

**Not known yet:** whether Roblox accepts the mouse and wheel off-screen; heat and RAM over 30 minutes on the F4.
