; gtf-bamboo for the main account, from DullySetupv2 by Dully176 (2025-02-12). Not part of Natro. 
nm_gotoramp()
nm_gotocannon()
send "{e down}"
HyperSleep(100)
send "{e up}{" LeftKey " down}"
HyperSleep(1250)
send "{space 2}"
HyperSleep(1500)
send "{" LeftKey " up}"
HyperSleep(1200)
send "{space}{" RotLeft " 2}"
Sleep 1000
loop 3
    nm_Walk(4, FwdKey, LeftKey), nm_Walk(3, LeftKey)
nm_Walk(5, FwdKey)
nm_Walk(6, RightKey)
nm_Walk(6, BackKey)
