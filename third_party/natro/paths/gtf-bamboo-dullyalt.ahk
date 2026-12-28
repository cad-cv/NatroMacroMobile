; gtf-bamboo for the alts, from DullySetupv2 by Dully176 (2025-02-12). Not part of Natro. Without its camera tilt ("{PgUp 8}"): that only changes the view, and the hive check needs the normal one.
Alt:=2
; Alt1=1, Alt2=2
nm_gotoramp()
nm_gotocannon()
send "{" RotLeft " 2}{e down}"
HyperSleep(100)
send "{e up}{" FwdKey " down}"
HyperSleep(800)
send "{" SC_space " 2}"
HyperSleep(3000)
send "{" FwdKey " up}{" LeftKey " down}"
HyperSleep(1000)
send "{" SC_space "}"
send "{" LeftKey " up}"
HyperSleep(1000)
nm_Walk(20, LeftKey)
nm_Walk(30, FwdKey)
nm_Walk(6, RightKey)
if Alt=1
    nm_Walk(7, BackKey)
else
    nm_Walk(10, BackKey), nm_Walk(25, BackKey, LeftKey), nm_walk(10, BackKey)
sleep 100
