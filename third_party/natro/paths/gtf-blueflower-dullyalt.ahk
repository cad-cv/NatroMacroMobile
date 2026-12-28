; gtf-blueflower for the alts, from DullySetupv2 by Dully176 (2025-02-12). Not part of Natro. Without its camera tilt ("{PgUp 8}"): that only changes the view, and the hive check needs the normal one.
AltMode:=2
; 1 or 2
nm_gotoRamp()
nm_gotoCannon()
send "{e down}"
HyperSleep(100)
send "{e up}{" LeftKey " down}"
HyperSleep(675)
send "{space 2}"
HyperSleep(2000)
send "{" LeftKey " up}{" RotLeft "}"
HyperSleep(1250)
send "{space}"
HyperSleep(2000)
if AltMode=1 {
    nm_Walk(15, FwdKey)
    nm_Walk(40, LeftKey)
    nm_Walk(11, RightKey)
}else{
    nm_walk(20, FwdKey, RightKey)
    nm_Walk(20, BackKey, RightKey)
}
send "{" RotLeft "}"
sleep 100
