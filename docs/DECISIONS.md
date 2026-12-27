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
