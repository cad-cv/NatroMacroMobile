# State (rewrite at the end of every session)

**Milestone:** Phase 0. Code done and tested on an Android 17 emulator. Not yet run on the F4 or with Roblox.

**Works (emulator, API 37, shell uid, no root):** two displays, one UHID keyboard bound to each, W/S and A/D at the
same time, mouse/touch, restart of a dead app, PNG + stats every 10 s, clean stop and clean kill.

**Last test:** `./test.sh`: Level 1 green (3 unit tests, lint). Level 2: 46 of 46 on the emulator.
Input A (UHID) is well inside the 20 ms limit (median 1 ms). Input B (inject) missed it by a few ms on some earlier runs.
10-minute soak: 592 key events per copy, all in order, 60 fps, 0 restarts, 1 event over 20 ms (26.5 ms).

**Next step:** connect the F4 over Tailscale and follow docs/PHASE0.md from step 1. Phase 1 must not start before
the 30-minute run with the clones passes.

**Not known yet:** whether Roblox accepts these keys and mouse events off-screen; whether the clones stay on their
display when joining a server; whether `roblox://placeId=` opens the game; heat and RAM on the F4.
