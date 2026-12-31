; Kettle by Dully176 (see Kettle.ahk) with the camera on the other side: the same way over the field, but the camera looks at the hedge instead of
; standing in it. Not part of Natro. Every walking key is the opposite one, so the camera must not be turned: spot Upper Left, distance 7,
; turn camera None, shift lock, no drift check.
l := 6.25 ; long walk
s := l/4 ; short walk
h := l/2 ; half of a long walk
corner := 0.3 ; correction towards the corner
offset := 1.5 ; how far to walk away from a wall
drift := 2 ; extra distance towards a wall
cam("up", 4, 45)
loop 2 {
	w(h, RightKey)
	w(s, BackKey)
	w(l, LeftKey)
	w(s, BackKey)
	w(l, RightKey)
	cam("left", 1)
	w(l, FwdKey, RightKey)
	w(offset + drift, FwdKey, RightKey) ; the wall with the diamond mask
	w(offset, BackKey, LeftKey)
	w(s, FwdKey, LeftKey)
	w(l, BackKey, LeftKey)
	w(s, FwdKey, LeftKey)
	w(h, FwdKey, RightKey)
	cam("right", 1)
	w(h, FwdKey)
	w(s, LeftKey)
	w(l, BackKey)
	w(s, LeftKey)
	w(offset + drift, LeftKey) ; the wall with the honey bee
	w(offset, RightKey)
	w(l, FwdKey)
	cam("left", 2)
	w(l, BackKey)
	w(s, LeftKey)
	w(l, FwdKey)
	w(s, LeftKey)
	w(h, BackKey)
	cam("right", 2)
	w(h, BackKey, RightKey)
	w(s, BackKey, LeftKey)
	w(l, FwdKey, LeftKey)
	w(s, BackKey, LeftKey)
	w(l, BackKey, RightKey)
	cam("left", 1)
	w(l, RightKey)
	w(s + corner, FwdKey)
	w(l, LeftKey)
	w(s + corner, FwdKey)
	w(h, RightKey)
	cam("right", 1)
	w(h, FwdKey, RightKey)
	w(s, FwdKey, LeftKey)
	w(l, BackKey, LeftKey)
	w(s, FwdKey, LeftKey)
	w(l, FwdKey, RightKey)
	cam("left", 2)
	w(l, BackKey, LeftKey)
	w(s, FwdKey, LeftKey)
	w(l, FwdKey, RightKey)
	w(s, FwdKey, LeftKey)
	w(h, BackKey, LeftKey)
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
