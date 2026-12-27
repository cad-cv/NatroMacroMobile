; Kettle 0.1.0 (9/6/2025), a pattern for the Pine Tree field by Dully176. Not part of Natro.
; The original's compact lines are written out here, with its default settings and without the part that rewrites its own file.
; Made for: spot Upper Left, distance 7, camera Right 4, shift lock, no drift check. It leans on two walls by itself; size and width change nothing.
l := 6.25 ; long walk
s := l/4 ; short walk
h := l/2 ; half of a long walk
corner := 0.3 ; correction towards the corner
offset := 1.5 ; how far to walk away from a wall
drift := 2 ; extra distance towards a wall
cam("up", 4, 45)
loop 2 {
	w(h, LeftKey)
	w(s, FwdKey)
	w(l, RightKey)
	w(s, FwdKey)
	w(l, LeftKey)
	cam("left", 1)
	w(l, BackKey, LeftKey)
	w(offset + drift, BackKey, LeftKey) ; the wall with the diamond mask
	w(offset, FwdKey, RightKey)
	w(s, BackKey, RightKey)
	w(l, FwdKey, RightKey)
	w(s, BackKey, RightKey)
	w(h, BackKey, LeftKey)
	cam("right", 1)
	w(h, BackKey)
	w(s, RightKey)
	w(l, FwdKey)
	w(s, RightKey)
	w(offset + drift, RightKey) ; the wall with the honey bee
	w(offset, LeftKey)
	w(l, BackKey)
	cam("left", 2)
	w(l, FwdKey)
	w(s, RightKey)
	w(l, BackKey)
	w(s, RightKey)
	w(h, FwdKey)
	cam("right", 2)
	w(h, FwdKey, LeftKey)
	w(s, FwdKey, RightKey)
	w(l, BackKey, RightKey)
	w(s, FwdKey, RightKey)
	w(l, FwdKey, LeftKey)
	cam("left", 1)
	w(l, LeftKey)
	w(s + corner, BackKey)
	w(l, RightKey)
	w(s + corner, BackKey)
	w(h, LeftKey)
	cam("right", 1)
	w(h, BackKey, LeftKey)
	w(s, BackKey, RightKey)
	w(l, FwdKey, RightKey)
	w(s, BackKey, RightKey)
	w(l, BackKey, LeftKey)
	cam("left", 2)
	w(l, FwdKey, RightKey)
	w(s, BackKey, RightKey)
	w(l, BackKey, LeftKey)
	w(s, BackKey, RightKey)
	w(h, FwdKey, RightKey)
	cam("right", 2)
}
cam("down", 4, 45)
cam(dir, t, ms := 35) {
	nm_CameraRotation(dir, t)
	Sleep(ms)
}
w(tiles, a, b := 0) {
	nm_Walk(tiles, a, b)
	Sleep(20)
}
