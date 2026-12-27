# State (rewrite at the end of every session)

**Milestone:** Phase 0. Tested on an emulator and on the F4 with the test apps. Not yet run with Roblox.

**Works (emulator, API 37, shell uid, no root):** two displays, one UHID keyboard bound to each, W/S and A/D at the
same time, mouse/touch, restart of a dead app, PNG + stats every 10 s, clean stop and clean kill.

**Last test:** `./test.sh`: Level 1 green (3 unit tests, lint). Level 2: 46 of 46 on the emulator.
Input A (UHID) is well inside the 20 ms limit (median 1 ms). Input B (inject) missed it by a few ms on some earlier runs.
10-minute soak: 592 key events per copy, all in order, 60 fps, 0 restarts, 1 event over 20 ms (26.5 ms).

**F4 (22021211RG, API 37, `com.roblox.client0` / `client1`, both 2.750.2046):** Level 2 = 46 of 46 once MunchBoost's 4 s
`dumpsys` loop is stopped (it returns on reboot). Both clones run off-screen, join Bee Swarm and accept their own keys only.
The 30-minute run (2026-12-27) had 0 restarts, warnings or throttling: 39 / 36 fps median, CPU up to 83 C, battery 42 C, 38 % to
18 % (not charging). Sampled pictures show both clones in the game up to 21:59; the later ones were lost (copy timed out, then the restart wiped them).
Mouse click and wheel work in Roblox off-screen (menu tab, camera zoom). Not tested there: drag, `,` `.`.

**Dashboard + app (`viewer/`):** Level 2 and Level 3 pass on the emulator. The dashboard runs on the F4 and the user uses the app.

**Next step:** the user wants 30 fps per clone; see GOTCHAS for what failed. The F4 still has `FramerateCap` 30 in both
clones; originals are in `/data/local/tmp/roblox-settings-backup` (restore with the clones closed: -1 was the only difference). Then drag and camera keys in Roblox. Phase 1 must
not start before Phase 0 passes.

**Not known yet:** pictures of the last 12 minutes of the 30-minute run; longer runs.
