#!/usr/bin/env python3
"""Level 2 (PLAN.md 8b), the parts that apply to Phase 0: runs both test targets through the real daemon.

Usage: scripts/level2.py [-s SERIAL]      Build first; needs adb and python3-pil. Takes about a minute.
Compares the daemon's sent.log with each copy's events.log (same monotonic clock on the device).
Exits 1 if any check fails.
"""
import argparse, io, json, os, re, shlex, socket, subprocess, sys, threading, time, urllib.error, urllib.request
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = {1: "bss.testtarget.one", 2: "bss.testtarget.two"}
COLOR = {1: (0x10, 0x40, 0xA0), 2: (0xA0, 0x40, 0x10)}
DIR = "/data/local/tmp/bss"
MAIN = f"CLASSPATH={DIR}/bssd.apk exec app_process / bss.daemon.MainKt"
LIMIT_MS = 20  # PLAN.md: key timing within 20 ms

ap = argparse.ArgumentParser()
ap.add_argument("-s", "--serial")
args = ap.parse_args()
ADB = ["adb"] + (["-s", args.serial] if args.serial else [])
results = []


def adb(*a, binary=False):
    r = subprocess.run(ADB + list(a), capture_output=True, timeout=60)
    if r.returncode:
        raise RuntimeError(f"adb {' '.join(a)[:80]}: {(r.stderr or r.stdout).decode(errors='replace').strip()}")
    return r.stdout if binary else r.stdout.decode(errors="replace")


# Some ROMs give a root adb shell. Tests must run as uid 2000, with the groups a normal adb shell has.
SHELL_GROUPS = "1004 1007 1011 1015 1028 1078 1079 3001 3002 3003 3006 3009 3011".split()
is_root = None


def sh(cmd):
    global is_root
    if is_root is None:
        is_root = adb("shell", "id", "-u").strip() == "0"
    if is_root:
        cmd = f"su -g 2000 {' '.join('-G ' + g for g in SHELL_GROUPS)} 2000 -c {shlex.quote(cmd)}"
    return subprocess.run(ADB + ["shell", cmd], capture_output=True, timeout=60).stdout.decode(errors="replace")


def check(name, ok, detail=""):
    results.append(bool(ok))
    print(f"{'PASS' if ok else 'FAIL'}  {name}" + (f"  ({detail})" if detail else ""), flush=True)


def wait(what, cond, timeout=15):
    end = time.time() + timeout
    while time.time() < end:
        v = cond()
        if v:
            return v
        time.sleep(0.2)
    raise RuntimeError(f"timed out waiting for {what}")


class Client:
    """One connection to the daemon's command socket."""
    def __init__(self):
        self.s = socket.create_connection(("127.0.0.1", PORT), timeout=30)
        self.f = self.s.makefile("r")

    def __call__(self, cmd):
        self.s.sendall((cmd + "\n").encode())
        out = []
        while True:
            line = self.f.readline()
            if not line:
                raise RuntimeError(f"daemon closed the connection during '{cmd}'")
            line = line.strip()
            if line == "OK":
                return out
            if line.startswith("ERR"):
                raise RuntimeError(f"{cmd}: {line}")
            out.append(line)


def parallel(*fns):
    """Runs functions at once and re-raises the first error."""
    errors = []
    def go(f):
        try: f()
        except Exception as e: errors.append(e)
    ts = [threading.Thread(target=go, args=(f,)) for f in fns]
    [t.start() for t in ts]; [t.join() for t in ts]
    if errors: raise errors[0]


def start(*opts):
    for p in PKG.values():
        sh(f"am force-stop {p}; rm -f /sdcard/Android/data/{p}/files/events.log")
    sh("input -d 0 keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -W --activity-clear-task -a android.settings.SETTINGS")
    sh(f"cd {DIR}; {MAIN.replace('exec', 'setsid nohup')} start {PKG[1]} {PKG[2]} --stagger 0 --no-walk {' '.join(opts)} "
       "> daemon.log 2>&1 < /dev/null &")
    wait("daemon", lambda: " ready" in sh(f"cat {DIR}/daemon.log"))
    wait("both windows to get focus", lambda: all(any(e[1] == "FOCUS" and e[2] == "1" for e in events(i)) for i in PKG))
    time.sleep(4)  # an app that is still starting handles its first keys late (20-180 ms), whatever sends them


def events(i, since=0):
    out = []
    for l in sh(f"cat /sdcard/Android/data/{PKG[i]}/files/events.log 2>/dev/null").splitlines():
        p = l.split()
        if len(p) > 1 and int(p[0]) >= since:
            out.append((int(p[0]), *p[1:]))
    return out


def sent(i, since=0):
    rows = (l.split() for l in sh(f"cat {DIR}/out/sent.log").splitlines())
    return [(int(p[0]), *p[2:]) for p in rows if p[1] == str(i) and int(p[0]) >= since]


def now():
    return int(float(sh("cat /proc/uptime").split()[0]) * 1e9)  # equals nanoTime unless the device slept


def keys(evs):
    """Key presses and releases, without auto-repeat."""
    return [e for e in evs if e[1] == "KEY" and not (len(e) > 4 and e[3] == "down" and e[4] != "repeat=0")]


def compare_keys(label, since, allowed):
    """Each copy must get exactly the keys sent to it, in order and on time."""
    for i in PKG:
        s, r = sent(i, since), keys(events(i, since))
        s = [e for e in s if e[1] == "KEY"]
        same = [e[2:4] for e in s] == [e[2:4] for e in r]
        only = {e[2] for e in r} <= allowed[i]
        check(f"{label}: copy {i} got exactly its own keys, in order", s and same and only,
              f"{len(s)} sent, {len(r)} received, keys {sorted({e[2] for e in r})}")
        if not same or not s:
            continue
        late, worst = max((b[0] - a[0], n) for n, (a, b) in enumerate(zip(s, r)))
        lat = sorted((b[0] - a[0]) / 1e6 for a, b in zip(s, r))
        hold = [abs((r[n + 1][0] - r[n][0]) - (s[n + 1][0] - s[n][0])) / 1e6 for n in range(len(s) - 1) if s[n][3] == "down"]
        check(f"{label}: copy {i} key timing within {LIMIT_MS} ms", lat[-1] <= LIMIT_MS and max(hold) <= LIMIT_MS,
              f"delay median {lat[len(lat) // 2]:.1f} max {lat[-1]:.1f} at event {worst + 1} ({' '.join(s[worst][2:4])}, {(s[worst][0] - since) / 1e9:.1f} s in), hold error max {max(hold):.1f}")


def motions(i, since):
    out = []
    for e in events(i, since):
        if e[1] == "MOTION":
            kv = dict(p.split("=") for p in e[4:])
            out.append({"t": e[0], "a": e[2].removeprefix("ACTION_").split("(")[0], "src": e[3], **{k: float(v) for k, v in kv.items()}})
    return out


def shot(c, i):
    path = c(f"shot {i}")[-1]
    return Image.open(io.BytesIO(adb("exec-out", "cat", path, binary=True))).convert("RGB")


def main_focus():
    """Window that has focus on the phone's own screen."""
    d0 = sh("dumpsys window displays").split("Display: mDisplayId=0", 1)[-1].split("Display: mDisplayId=")[0]
    m = re.search(r"mCurrentFocus=(.*)", d0)
    return m[1].strip() if m else "?"


def settings_on_phone(name):
    f = main_focus()
    check(name, "com.android.settings" in f, f)


def first_key(c):
    """The first key an app ever gets is slow once (25-70 ms on the F4), so use it up here and show it."""
    t = now()
    for i in PKG:
        c(f"tap {i} E 40")
    time.sleep(0.4)
    late = {i: round((keys(events(i, t))[0][0] - sent(i, t)[0][0]) / 1e6, 1) for i in PKG}
    print(f"INFO  first key after launch took {late} ms (once per launch, not counted below)", flush=True)


def test_displays(c):
    before = {i: shot(c, i) for i in PKG}
    st = c("status")
    disp = {i: int(re.search(r"display=(\d+)", st[i - 1])[1]) for i in PKG}
    where = {i: {int(e[-1].split("=")[1]) for e in events(i) if e[-1].startswith("disp=")} for i in PKG}
    check("copies are on two separate off-screen displays", len({0, *disp.values()}) == 3 and all(where[i] == {disp[i]} for i in PKG), str(disp))
    settings_on_phone("phone screen shows another app")
    time.sleep(2)
    fps = {i: float(re.search(r"fps=([\d.]+)", c("status")[i - 1])[1]) for i in PKG}
    after = {i: shot(c, i) for i in PKG}
    check("both copies keep drawing", all(f >= 25 for f in fps.values()) and all(before[i].tobytes() != after[i].tobytes() for i in PKG), f"fps {fps}")
    check("each PNG is 960x540 and shows only its own copy",
          all(after[i].size == (960, 540) and after[i].getpixel((900, 500)) == COLOR[i] for i in PKG))
    dump = sh("dumpsys input")
    bound = {i: re.search(rf"Device \d+: bss-kbd-{i}\b.*?AssociatedDisplayUniqueIdByPort: (\S+)", dump, re.S) for i in PKG}
    check("each keyboard is bound to its own display", all(m and f",bss-{i}," in m[1] for i, m in bound.items()))


def test_walk(c, label, seconds):
    t = now()
    c("walk on")
    time.sleep(seconds / 2)
    # A swipe, not a tap: this may be someone's real phone and a tap could change a setting.
    # Using the phone must not disturb the instances, and must not leak into them.
    sh("input -d 0 swipe 500 1500 500 1100 150; input -d 0 keyevent KEYCODE_DPAD_DOWN; input -d 0 keyevent KEYCODE_HOME")
    time.sleep(seconds / 2)
    c("walk off")
    time.sleep(0.3)
    compare_keys(f"{label} walk + phone in use", t, {1: {"W", "S"}, 2: {"A", "D"}})
    a, b = ([e[0] for e in keys(events(i, t)) if e[3] == "down"] for i in PKG)
    gap = max(abs(x - y) / 1e6 for x, y in zip(a, b)) if a and b else 1e9
    check(f"{label} walk: both copies move at the same time", gap <= 2 * LIMIT_MS, f"start times differ by at most {gap:.1f} ms")
    check(f"{label} walk: neither copy lost focus", not any(e[1] == "FOCUS" for i in PKG for e in events(i, t)))
    test_app_opening(label)


def test_app_opening(label):
    """An app opening on the phone's own screen delays a key by up to 60 ms (window manager busy). None may get lost."""
    t = now()
    def tap(i, k):
        d = Client()
        for _ in range(20):
            d(f"tap {i} {k} 40"); time.sleep(0.04)
    parallel(lambda: sh("am start -W --activity-clear-task -a android.settings.SETTINGS"), lambda: tap(1, "E"), lambda: tap(2, "R"))
    time.sleep(0.3)
    s, r = ({i: [e for e in keys(f(i, t))] for i in PKG} for f in (sent, events))
    same = all(len(s[i]) == 40 and [e[2:4] for e in s[i]] == [e[2:4] for e in r[i]] for i in PKG)
    check(f"{label}: no key lost or swapped while an app opens on the phone", same, f"{[len(r[i]) for i in PKG]} of 40 each")
    if same:
        print(f"INFO  worst key delay while an app opens: {max((b[0] - a[0]) / 1e6 for i in PKG for a, b in zip(s[i], r[i])):.1f} ms (not limited to {LIMIT_MS})", flush=True)
    time.sleep(2.5)  # the timing checks that follow are for a phone at rest


def test_taps(c, label, n=25):
    t = now()
    def taps(i, ks):
        d = Client()
        for k in range(n):
            d(f"tap {i} {ks[k % len(ks)]} 40")
            time.sleep(0.04)
    parallel(lambda: taps(1, ["E", "SPACE", "COMMA"]), lambda: taps(2, ["R", "1", "PERIOD"]))
    time.sleep(0.3)
    compare_keys(f"{label} 40 ms taps", t, {1: {"E", "SPACE", "COMMA"}, 2: {"R", "1", "PERIOD"}})


def test_mouse(c):
    for i, other in ((1, 2), (2, 1)):
        t = now()
        c(f"key {other} W down"); c(f"key {i} W down")
        c(f"click {i} 300 200"); c(f"click {i} 310 210 right")
        c(f"drag {i} 100 400 700 300 400"); c(f"wheel {i} 480 270 3"); c(f"wheel {i} 480 270 -2")
        c("release")
        time.sleep(0.3)
        m = [e for e in motions(i, t) if not e["a"].startswith("HOVER")]
        clicks, rest = m[:8], m[8:]
        order = ["DOWN", "BUTTON_PRESS", "BUTTON_RELEASE", "UP"]
        check(f"mouse {i}: left and right click", [e["a"] for e in clicks] == order * 2
              and {(e["x"], e["y"]) for e in clicks[:4]} == {(300, 200)} and {(e["x"], e["y"]) for e in clicks[4:]} == {(310, 210)}
              and clicks[1]["ab"] == 1 and clicks[5]["ab"] == 2)
        d = [e for e in rest if e["a"] != "SCROLL"]
        xs = [e["x"] for e in d]
        ms = (d[-1]["t"] - d[0]["t"]) / 1e6 if d else 0
        check(f"mouse {i}: drag", [e["a"] for e in d if e["a"] != "MOVE"] == order and xs == sorted(xs) and xs[0] == 100
              and xs[-1] == 700 and d[-1]["y"] == 300 and sum(e["a"] == "MOVE" for e in d) >= 10 and abs(ms - 400) <= 40,
              f"{sum(e['a'] == 'MOVE' for e in d)} moves over {ms:.0f} ms, "
              f"x {xs[:1]}..{xs[-1:]}, backwards {[(a, b) for a, b in zip(xs, xs[1:]) if b < a]}, "
              f"events {' '.join(e['a'] for e in d if e['a'] != 'MOVE')}")
        w = [e["v"] for e in rest if e["a"] == "SCROLL"]
        check(f"mouse {i}: wheel", w == [1, 1, 1, -1, -1], str(w))
        check(f"mouse {i}: is a real mouse and copy {other} saw nothing", {e["src"] for e in m} == {"mouse"} and not motions(other, t))
        held = {k: [e[2:4] for e in keys(events(k, t))] for k in PKG}
        check(f"mouse {i}: W stayed held in both copies", all(v == [("W", "down"), ("W", "up")] for v in held.values()))
    t = now()
    c("click 1 50 60 touch"); c("drag 1 100 100 300 100 200 touch")
    time.sleep(0.3)
    m = [e for e in motions(1, t) if e["a"] != "HOVER_EXIT"]  # the mouse pointer leaves when a finger lands
    check("touch fallback: tap and drag", [e["a"] for e in m if e["a"] != "MOVE"] == ["DOWN", "UP"] * 2 and {e["src"] for e in m} == {"touch"},
          " ".join(e["a"] + "/" + e["src"] for e in m if e["a"] != "MOVE"))


def test_link(c):
    t = now()
    c("join 1 bsstest://portrait")  # also makes copy 1 ask for a portrait screen
    wait("the link to arrive", lambda: any(e[1] == "LINK" for e in events(1, t)))
    time.sleep(6)  # longer than the watchdog's grace period
    starts = [e for e in events(1, t) if e[1] == "START"]
    check("join restarts copy 1 into the link, once", len(starts) == 1 and " restarts=0 " in c("status")[0], f"{len(starts)} starts")
    check("link opens in copy 1 only", not any(e[1] in ("LINK", "START") for e in events(2, t)))
    im = shot(c, 1)
    if im.getpixel((480, 500)) != COLOR[1]:  # Android's one-time tip for portrait apps ("Got it") covers the app
        c("click 1 480 432"); time.sleep(1.5)
        im = shot(c, 1)
    check("display stays 960x540 landscape when the app asks for portrait",
          im.size == (960, 540) and " rot=0 " in c("status")[0] and im.getpixel((480, 500)) == COLOR[1], f"{im.size}, middle pixel {im.getpixel((480, 500))}")


def test_kill(c):
    c("walk on"); time.sleep(1)
    t, disp = now(), re.search(r"display=(\d+)", c("status")[1])[1]
    sh(f"am force-stop {PKG[2]}")
    wait("copy 2 to restart", lambda: any(e[1] == "START" for e in events(2, t)))
    time.sleep(5)
    c("walk off"); time.sleep(0.3)
    s, r = ([e[2:4] for e in keys(x)] for x in (sent(1, t), events(1, t)))
    check("killing copy 2 leaves copy 1 alone", s and s == r and not any(e[1] == "FOCUS" for e in events(1, t)), f"{len(r)} of {len(s)} key events arrived")
    back = [e for e in events(2, t) if e[1] == "START"]
    check("copy 2 restarts on its own display and gets its keys again", back[0][3] == f"disp={disp}"
          and {e[2] for e in keys(events(2, back[0][0]))} == {"A", "D"})


def http(path, body=None, key=None):
    """One dashboard request: (status, headers, bytes)."""
    r = urllib.request.Request(f"http://127.0.0.1:{WEB}{path}", data=body and body.encode(), headers={"X-Token": key or ""})
    try:
        with urllib.request.urlopen(r, timeout=20) as a:
            return a.status, a.headers, a.read()
    except urllib.error.HTTPError as e:
        return e.code, e.headers, e.read()


def test_peer():
    """An account on another phone. Here the "other phone" is this same daemon: clone 3 is really copy 1, reached over HTTP."""
    key = sh(f"cat {DIR}/web.key").strip()
    status = lambda: json.loads(http("/status", key=key)[2])["instances"]
    http("/status", key=key); wait("clone 3 to be seen", lambda: not status()[2]["offline"])
    st, t = status(), now()
    check("other phone: listed as clone 3, a phone that is off as clone 4", [(i["id"], i["package"], i["offline"]) for i in st[2:]] == [(3, PKG[1], False), (4, "", True)], str([(i["id"], i["offline"]) for i in st[2:]]))
    f = http("/frame?id=3&w=480", key=key)
    px = Image.open(io.BytesIO(f[2])).convert("RGB").getpixel((450, 250))
    check("other phone: live picture", f[0] == 200 and int(f[1]["X-Frame"]) > 0 and all(abs(a - b) < 12 for a, b in zip(px, COLOR[1])))
    names = lambda i: {o["name"]: o["value"] for o in json.loads(http(f"/settings?id={i}", None, key)[2])["options"]}
    speed = names(3)["MoveSpeedNum"]
    ok = [http("/cmd", b, key)[0] for b in ("set 2 FieldName1 Pine Tree", "set 2 FieldUntilMins1 9", "set 2 MoveSpeedNum 33", "copy 2 3", "click 3 210 100", "set 3 FieldName1 Moon", "click 4 1 1")]
    check("other phone: commands and copied settings arrive, bad ones are refused", ok == [200] * 5 + [400] * 2
          and (names(1)["FieldName1"], names(1)["FieldUntilMins1"], names(3)["MoveSpeedNum"]) == ("Pine Tree", "9", speed), str(ok))
    http("/cmd", "set 1 FieldUntilMins1 8", key)
    check("other phone: settings copied back", http("/cmd", "copy 3 2", key)[0] == 200 and names(2)["FieldUntilMins1"] == "8")
    http("/cmd", "set 1 TadSync Follow", key); http("/cmd", "unset 2 TadSync", key)
    said = http("/cmd", "sync BlueFlower 600", key)[0]; time.sleep(1.5)
    boost = [i.get("sync") for i in status()]; log = sh(f"grep 'tad sync' {DIR}/daemon.log")
    check("tad sync: a boosted field reaches the other phone once, shows only on accounts that take part, and a phone that is off is tried again",
          said == 200 and boost[0] and boost[0]["field"] == "Blue Flower" and 590 <= boost[0]["left"] <= 600 and boost[1] is None
          and log.count("Blue Flower for") == 1 and "clone 3's phone knows" in log and "clone 4 does not answer" in log, str(boost) + log[-200:])
    http("/cmd", "unset 1 TadSync", key)
    for b in ("unset 1 FieldName1", "unset 2 FieldName1", "unset 2 MoveSpeedNum"): http("/cmd", b, key)
    http("/cmd", "hold 3 D", key); http("/cmd", "hold 2 A", key)
    code, _, why = http("/cmd", "release", key)
    time.sleep(.5)
    check("other phone: click arrives", any(m["a"] == "DOWN" and m["x"] == 210 for m in motions(1, t)) and not motions(2, t))
    check("other phone: Stop all reaches everyone although one phone is off, and says so", code == 400 and b"clone 4" in why
          and [e[2:4] for i in PKG for e in keys(events(i, t))] == [("D", "down"), ("D", "up"), ("A", "down"), ("A", "up")], why.decode()[:80])


def main_awake():
    """Is the phone's own display group awake? "mWakefulness=" alone counts hidden displays too."""
    return "mWakefulness=Awake" in sh("dumpsys power")


def panel_on():
    """Asks SurfaceFlinger: Android itself goes on thinking that the panel is on. The built-in screen comes first."""
    m = re.search(r"powerMode=(\w+)", sh("dumpsys SurfaceFlinger"))
    return bool(m) and m[1] != "Off"


def test_power(c):
    """The power button during a walk: dark, but both copies go on; again: the screen is back."""
    c("walk on"); time.sleep(1)
    for press, lit in (("first", False), ("second", True)):
        t = now()
        for _ in range(5):  # a key of the walk within 300 ms makes Android forget the press; PowerKey hears only the real button
            sh("input -d 0 keyevent KEYCODE_POWER")
            time.sleep(3.5)
            if panel_on() == lit: break
        check(f"power button, {press} press: Android is awake, the panel is {'on' if lit else 'off'}", main_awake() and panel_on() == lit)
        late = t + int(2.5e9)
        check(f"power button, {press} press: both copies get keys and draw", all(keys(events(i, late)) for i in PKG)
              and all(float(re.search(r"frameAgeMs=(\d+)", l)[1]) < 1000 for l in c("status")[:2]))
    c("panel 1 off"); time.sleep(0.7)
    dark = not panel_on()
    c("panel 1 on"); time.sleep(0.7)
    check("panel command: off and on again", dark and panel_on())
    c("panel 1 off"); c("walk off"); time.sleep(1.5)
    check("the panel comes back when nothing runs", panel_on())
    sh("input -d 0 keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -W --activity-clear-task -a android.settings.SETTINGS")
    time.sleep(2.5)


def test_web(c):
    key = sh(f"cat {DIR}/web.key").strip()
    check("dashboard: page loads, everything else needs the key", http("/")[0] == 200 and b"BSS dashboard" in http("/")[2]
          and all(http(f)[0] == 200 for f in ("/style.css", "/app.js", "/overview.js", "/settings.js", "/control.js", "/rubik.woff2"))
          and [http(p, b, k)[0] for p, b, k in (("/status", None, None), ("/frame?id=1", None, "x" * 32), ("/cmd", "release", ""))] == [401] * 3)
    check("dashboard: key file is private and not in the log", " -rw------- " in " " + sh(f"ls -l {DIR}/web.key") and key not in sh(f"cat {DIR}/daemon.log"))
    st = json.loads(http("/status", key=key)[2])["instances"][:2]
    check("dashboard: status lists both copies", [i["package"] for i in st] == [PKG[1], PKG[2]] and all(i["frames"] > 0 for i in st)
          and all(i["bag"] is None and i["step"] == -1 and i["nectar"] == [] for i in st))
    pics = {i: http(f"/frame?id={i}&w=480", key=key) for i in PKG}
    ims = {i: Image.open(io.BytesIO(p[2])).convert("RGB") for i, p in pics.items()}
    near = lambda a, b: all(abs(x - y) < 12 for x, y in zip(a, b))
    check("dashboard: each live picture shows its own copy", all(im.size == (480, 270) and near(im.getpixel((450, 250)), COLOR[i]) for i, im in ims.items()),
          f"{len(pics[1][2]) // 1024} KB each")
    t = now()
    names = lambda i: {o["name"]: o for o in json.loads(http(f"/settings?id={i}", None, key)[2])["options"]}
    link = "roblox://placeId=1&linkCode=hush"
    ok = [http("/cmd", b, key)[0] for b in ("set 1 FieldName1 rose", "set 1 FieldUntilMins1 7", f"set 1 ServerLink {link}")]
    o, other = names(1), names(2)
    check("dashboard settings: saved for one instance", ok == [200] * 3 and (o["FieldName1"]["value"], o["FieldUntilMins1"]["value"]) == ("Rose", "7") and other["FieldName1"]["value"] != "Rose", str(ok))
    check("dashboard settings: the server link never comes back", o["ServerLink"]["saved"] and "hush" not in f'{o} {c("set 1")} {c("set 1 ServerLink")}')
    bad = [http("/cmd", b, key)[0] for b in ("set 1 FieldName1 Moon", "set 1 FieldUntilMins1 0", "set 1 Nope 1", "set 1 ServerLink https://evil.example/")]
    check("dashboard settings: bad values refused", bad == [400] * 4, str(bad))
    was = {n: other[n]["value"] for n in ("FieldName1", "MoveSpeedNum")}
    ok = [http("/cmd", b, key)[0] for b in ("set 1 MoveSpeedNum 31", "copy 1 2", "copy 1 1", "copy 1 9")]
    o2 = names(2)
    check("dashboard settings: copied to the other instance, but not speed and link", ok == [200, 200, 400, 400] and (o2["FieldName1"]["value"], o2["FieldUntilMins1"]["value"]) == ("Rose", "7")
          and o2["MoveSpeedNum"]["value"] == was["MoveSpeedNum"] and o2["ServerLink"]["saved"] == other["ServerLink"]["saved"], str(ok))
    for b in ("unset 1 MoveSpeedNum", "unset 2 FieldName1"): http("/cmd", b, key)
    for n in ("FieldName1", "ServerLink"): http("/cmd", f"unset 1 {n}", key)
    check("dashboard settings: back to defaults", names(1)["FieldUntilMins1"]["value"] == "10" and not names(1)["ServerLink"]["saved"])
    codes = [http("/cmd", b, key)[0] for b in ("click 1 200 100", "stop", "key 1 W down", "click 9 1 1", "shot 1")]
    http("/cmd", "hold 2 D", key)
    time.sleep(2)
    check("dashboard: click arrives; unsafe commands are refused", codes == [200, 400, 400, 400, 400]
          and any(m["a"] == "DOWN" and m["x"] == 200 for m in motions(1, t)) and not motions(2, t))
    d = keys(events(2, t))
    check("dashboard: a held key lets go by itself when the browser vanishes", [e[2:4] for e in d] == [("D", "down"), ("D", "up")]
          and 900 <= (d[1][0] - d[0][0]) / 1e6 <= 1200)
    # Watching must not slow the keys down.
    done, got = time.time() + 7, {1: 0, 2: 0}
    def watch(i):
        seq = -1
        while time.time() < done:
            r = http(f"/frame?id={i}&w=960&after={seq}", key=key)
            seq, got[i] = r[1].get("X-Frame", seq), got[i] + 1
            time.sleep(0.1)
    def tap(i, k):
        d = Client()
        for _ in range(25):
            d(f"tap {i} {k} 40"); time.sleep(0.04)
    t = now()
    parallel(lambda: watch(1), lambda: watch(2), lambda: tap(1, "E"), lambda: tap(2, "R"))
    compare_keys("while being watched", t, {1: {"E"}, 2: {"R"}})
    print(f"INFO  dashboard got {got[1] / 7:.0f} and {got[2] / 7:.0f} pictures per second meanwhile", flush=True)


def leftovers():
    d = {"display": '"bss-' in sh("dumpsys display"), "keyboard": "bss-kbd" in sh("dumpsys input"),
         "process": bool(sh("pgrep -f bss.daemon.Main[K]t").strip())}
    return [k for k, v in d.items() if v]


def finish(how):
    end = time.time() + 6
    while (left := leftovers()) and time.time() < end:
        time.sleep(0.3)
    check(f"{how}: no display, keyboard or process left behind", not left, " ".join(left))
    settings_on_phone(f"{how}: nothing jumped onto the phone screen")


def test_stop(c):
    t = now()
    c("walk on"); c("key 1 SHIFT down"); time.sleep(0.6)
    c("stop")
    wait("daemon exit", lambda: "stopped" in sh(f"tail -n 1 {DIR}/daemon.log"))
    for i in PKG:
        state = {e[2]: e[3] for e in events(i, t) if e[1] == "KEY"}
        check(f"stop: copy {i} saw every key released", state and set(state.values()) == {"up"}, str(state))
    finish("stop")


def main():
    global PORT, WEB
    t0 = time.time()
    if sh("pgrep -f bss.daemon.Main[K]t").strip():
        sys.exit("A daemon is already running on this device. Stop it first: scripts/bss.sh stop")
    print("device:", sh("getprop ro.product.model").strip(), "Android", sh("getprop ro.build.version.release").strip(),
          "API", sh("getprop ro.build.version.sdk").strip(), flush=True)
    sh(f"mkdir -p {DIR}")
    out = lambda *p: os.path.join(ROOT, *p)
    parallel(lambda: adb("push", out("daemon/build/outputs/apk/debug/daemon-debug.apk"), f"{DIR}/bssd.apk"),
             *[lambda n=n: adb("install", "-r", out(f"testtarget/build/outputs/apk/{n}/debug/testtarget-{n}-debug.apk")) for n in ("one", "two")])
    PORT = int(adb("forward", "tcp:0", "localabstract:bssd"))
    WEB = int(adb("forward", "tcp:0", "tcp:8720"))
    try:
        # Two accounts on "other phones": this same daemon, and an address where nobody answers.
        sh(f"cd {DIR} && {{ [ -f peers ] && mv peers peers.mine; [ -s web.key ] || (umask 077; printf %s {'0123456789abcdef' * 2} > web.key); "
           f"K=$(cat web.key); printf '127.0.0.1:8720 %s 1\\n127.0.0.1:9 %s 1\\n' $K $K > peers; }}")
        start("--web", "127.0.0.1")
        c = Client()
        first_key(c)
        test_displays(c); test_walk(c, "UHID", 8); test_taps(c, "UHID"); test_mouse(c); test_kill(c); test_power(c); test_web(c); test_peer(); test_link(c); test_stop(c)
        start("--inject")
        c = Client()
        first_key(c)
        test_walk(c, "inject", 4); test_taps(c, "inject")
        c("walk on"); time.sleep(0.5)
        sh("pkill -9 -f bss.daemon.Main[K]t")
        finish("daemon killed")
    finally:
        sh("pkill -9 -f bss.daemon.Main[K]t")
        sh(f"cd {DIR} && rm -f peers; [ -f peers.mine ] && mv peers.mine peers")
        for p in (PORT, WEB):
            subprocess.run(ADB + ["forward", "--remove", f"tcp:{p}"], capture_output=True)
    bad = results.count(False)
    print(f"{len(results) - bad} passed, {bad} failed in {time.time() - t0:.0f} s")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
