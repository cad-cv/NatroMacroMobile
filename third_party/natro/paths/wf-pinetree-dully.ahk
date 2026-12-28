; Home from Pine Tree with the blue cannon, by Dully176 (from the user, 2026-12-28). Not part of Natro. Needs a glider and 30 fps.
; Flies in first person, so it needs no shift lock. His own HSleep is replaced by HyperSleep, and his camera tilt is left out (docs/DECISIONS.md).
loop 5
    send("{" ZoomIn "}"), sleep(50)
; Into the corner with Natro's distances. Dully's (15 to both sides, 6 and 6) only reach it from the corner where his own patterns stand.
nm_Walk(30, FwdKey)
nm_Walk(25, LeftKey)
nm_Walk(2, FwdKey)
nm_Walk(23, BackKey, RightKey)
nm_Walk(36, BackKey)
nm_Walk(7, BackKey, RightKey)
nm_Walk(8, BackKey)
send("{" SC_Space " down}"), HyperSleep(100)
send "{" SC_Space " up}"
nm_Walk(5, BackKey), Sleep(500)
nm_Walk(3, RightKey)
nm_Walk(7, FwdKey)
nm_Walk(8, BackKey), Sleep(300)
send("{" RotLeft " 3}"), Sleep(100)
send("{" SC_E " down}"), HyperSleep(10)
send("{" SC_E " up}{" FwdKey " down}"), HyperSleep(10)
loop 2 ; enable glider
    send("{" SC_Space " down}"), HyperSleep(200), send("{" SC_Space " up}"), HyperSleep(200)
HyperSleep(150)
send "{" RotLeft "}"
HyperSleep(3250)
send "{" FwdKey " up}{" SC_Space "}"
sleep 500
nm_Walk(3.5, BackKey)
nm_Walk(2, RightKey)
nm_Walk(2.5, FwdKey)
nm_Walk(10, RightKey)
nm_Walk(4, FwdKey)
nm_Walk(5, BackKey, LeftKey)
loop 4 ; zooming out
    send("{" ZoomOut "}"), sleep(50)
sleep(100)
; made by dully176 with care
