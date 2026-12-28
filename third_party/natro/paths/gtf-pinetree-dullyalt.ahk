; gtf-pinetree for the alts, from DullySetupv2 by Dully176 (2025-02-12). Not part of Natro. 
if (MoveMethod = "Cannon") {
    nm_gotoramp()
    nm_gotocannon()
    send "{e down}"
    HyperSleep(100)
    send "{e up}{" RightKey " down}{" BackKey " down}"
    HyperSleep(925)
    send "{space 2}"
    HyperSleep(4500)
    send "{" BackKey " up}"
    HyperSleep(500)
    send "{" RightKey " up}{space}{" RotLeft " 4}"
    Sleep 2000
    nm_Walk(28, LeftKey, FwdKey)
    nm_Walk(7, FwdKey)
    nm_Walk(3, BackKey)
    nm_Walk(11, RightKey)
} else {
    nm_gotoramp()
    nm_Walk(67.5, BackKey, LeftKey)
    send "{" RotRight " 4}"
    nm_Walk(31, FwdKey)
    nm_Walk(7.8, LeftKey)
    nm_Walk(10, BackKey)
    nm_Walk(5, RightKey)
    nm_Walk(1.5, FwdKey)
    nm_Walk(60, LeftKey)
    nm_Walk(3.75, RightKey)
    nm_Walk(38, FwdKey)
    nm_Walk(33, LeftKey, FwdKey)
    nm_Walk(28, LeftKey, FwdKey)
    nm_Walk(7, FwdKey)
    nm_Walk(3, BackKey)
    nm_Walk(11, RightKey)
    ;path 230630 noobyguy
}
