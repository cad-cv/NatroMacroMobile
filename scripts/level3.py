#!/usr/bin/env python3
"""Level 3 (PLAN.md 8b): installs the dashboard app, connects it to a daemon on the same device, and uses it.

Usage: scripts/level3.py -s SERIAL        Meant for the emulator; run after a build. Screenshots go to out/viewer/.
Exits 1 if any check fails. Not with a daemon already running, and not while level2.py runs.
"""
import argparse, os, re, subprocess, sys, time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ap = argparse.ArgumentParser()
ap.add_argument("-s", "--serial", required=True)
ADB = ["adb", "-s", ap.parse_args().serial]
OUT = os.path.join(ROOT, "out", "viewer")
results = []


def sh(cmd):
    return subprocess.run(ADB + ["shell", cmd], capture_output=True, timeout=60).stdout.decode(errors="replace")


def bss(*a):
    return subprocess.run([ROOT + "/scripts/bss.sh", *a], capture_output=True, timeout=40, text=True, env={**os.environ, "SERIAL": ADB[2]}).stdout


def check(name, ok, detail=""):
    results.append(bool(ok))
    print(f"{'PASS' if ok else 'FAIL'}  {name}" + (f"  ({detail})" if detail else ""), flush=True)


def ui():
    """Everything readable on the phone screen: [(text, x, y)], web page included."""
    sh("uiautomator dump /data/local/tmp/ui.xml")
    out = []
    for n in re.findall(r"<node [^>]*>", sh("cat /data/local/tmp/ui.xml")):
        t = re.search(r' text="([^"]*)"', n)[1] or re.search(r' content-desc="([^"]*)"', n)[1]
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', n).groups())
        if t or "EditText" in n:
            out.append((t or "<field>", (x1 + x2) // 2, (y1 + y2) // 2, "EditText" in n))
    return out


def wait_text(text, timeout=12):
    end = time.time() + timeout
    while True:
        hit = [n for n in ui() if text.lower() in n[0].lower()]
        if hit or time.time() > end:
            return hit[0] if hit else None


def tap(node):
    sh(f"input tap {node[1]} {node[2]}")


def shot(name):
    os.makedirs(OUT, exist_ok=True)
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(subprocess.run(ADB + ["exec-out", "screencap", "-p"], capture_output=True, timeout=30).stdout)


def fill(link):
    node = next(n for n in ui() if n[3])
    tap(node)
    sh("input keycombination 113 29; input keyevent KEYCODE_DEL")  # select all, delete
    sh(f"input text '{link}'")
    tap(next(n for n in ui() if n[0].lower() == "connect"))


def use():
    """Settings and control, the way a finger would."""
    tap(wait_text("Settings"))
    check("settings open", wait_text("Copy to clone 2") and wait_text("Automatic (nectar)"))
    tap(wait_text("Automatic (nectar)"))
    check("a setting reaches the phone", wait_text("Which nectar comes first") and bss("set", "1", "PlanterMode").startswith("2"))
    shot("5-settings")
    bss("unset", "1", "PlanterMode")
    tap(wait_text("Overview"))
    tap(wait_text("Take control"))
    check("control opens", wait_text("No key held") and wait_text("Jump"))
    time.sleep(1)
    shot("6-control")
    x, y = wait_text("Jump")[1:3]
    sh(f"input swipe {x} {y} {x} {y} 1500 & sleep 0.8; CLASSPATH=/data/local/tmp/bss/bssd.apk app_process / bss.daemon.MainKt status > /data/local/tmp/bss/held.txt; wait")
    check("a button holds its key while it is pressed", "keys=SPACE" in sh("cat /data/local/tmp/bss/held.txt") and "SPACE" not in bss("status"))
    tap(wait_text("Done"))
    check("Done leads back to the overview", wait_text("Clone 2"))


def reports():
    """Two hours kept by the daemon's own code (demo-report keep:), and one from long ago that must go."""
    folder = "/data/local/tmp/bss/reports/bss.testtarget.one"
    sh(f"mkdir -p {folder}; echo old > {folder}/1000.json; CLASSPATH=/data/local/tmp/bss/bssd.apk app_process / bss.daemon.MainKt demo-report /data/local/tmp/bss-demo.png keep:bss.testtarget.one; rm /data/local/tmp/bss-demo.png")
    kept = sh(f"ls {folder}").split()
    check("two hours kept, the old one gone", len(kept) == 4 and "1000.json" not in kept, " ".join(kept))
    tap(wait_text("Reports"))
    check("the newest report opens", wait_text("34.5") and wait_text("Show the report in full size"))
    time.sleep(1)
    shot("8-reports")
    tap(wait_text("Earlier hour"))
    check("one hour back", wait_text("1.111 B honey"))
    tap(wait_text("Show the report in full size"))
    check("full size", wait_text("Report in full size, click"))
    shot("9-zoom")
    sh("input tap 500 1200")  # the app's Back key opens its own menu
    check("a tap closes the full size only", wait_text("1.111 B honey"))
    tap(wait_text("Clone 2"))
    check("a clone without reports says so", wait_text("No reports yet"))
    tap(wait_text("Overview"))
    check("back on the overview", wait_text("Take control"))
    sh(f"rm -r {folder}")


def seconds():
    """What the uptime counter on the page says, or None if there is none."""
    t = wait_text("Macro uptime", 6)
    m = t and re.search(r"(\d+):(\d\d):(\d\d)", t[0])
    return m and int(m[1]) * 3600 + int(m[2]) * 60 + int(m[3])


def uptime():
    check("no uptime while the macro is off", not [n for n in ui() if "Macro uptime" in n[0]])
    bss("macro", "1", "on")
    a, t = seconds(), time.time()
    shot("7-uptime")
    check("it does not say Stopped meanwhile", len([n for n in ui() if n[0] == "Stopped"]) <= 1)  # clone 2 is stopped
    time.sleep(4)
    b, passed = seconds(), time.time() - t
    check("the uptime counts", a is not None and b is not None and abs(b - a - passed) <= 3, f"{a} to {b} in {passed:.0f} s")
    bss("macro", "1", "off")
    time.sleep(2)
    check("the uptime goes away when the macro stops", not [n for n in ui() if "Macro uptime" in n[0]])


def main():
    apk = ROOT + "/viewer/build/outputs/apk/debug/viewer-debug.apk"
    subprocess.run(ADB + ["uninstall", "bss.viewer"], capture_output=True)  # start without a saved link
    r = subprocess.run(ADB + ["install", apk], capture_output=True, text=True)
    check("app installs", "Success" in r.stdout, r.stderr.strip())
    subprocess.run(ADB + ["push", ROOT + "/daemon/build/outputs/apk/debug/daemon-debug.apk", "/data/local/tmp/bss/bssd.apk"], capture_output=True)
    sh("logcat -c; rm -f /data/local/tmp/bss/peers /sdcard/Android/data/bss.testtarget.*/files/events.log; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    bss("start", "bss.testtarget.one", "bss.testtarget.two", "--stagger", "0", "--web", "127.0.0.1")
    try:
        link = bss("web").strip()
        sh("am start -W -n bss.viewer/.ViewerActivity")
        check("first start asks for the link", wait_text("Connect to the worker"))
        shot("1-setup")
        fill("http://8.8.8.8:8720/#" + "a" * 32)
        check("a wrong link is refused", wait_text("not a dashboard link"))
        fill(link)
        check("dashboard opens with both instances", wait_text("Clone 1") and wait_text("Clone 2") and wait_text("Stop both"))
        time.sleep(3)
        shot("2-dashboard")
        check("keyboard closes after connecting", "mInputShown=true" not in sh("dumpsys input_method"))
        tap(wait_text("Stop both"))
        time.sleep(1)
        check("a button in the app reaches the daemon", bss("status").count("keys=-") == 2)
        sh("am force-stop bss.viewer; am start -W -n bss.viewer/.ViewerActivity")
        check("the link is remembered", wait_text("Clone 1"))
        use()
        reports()
        uptime()
        bss("stop")
        check("a lost connection is shown on every picture", wait_text("No connection") and wait_text("Last picture"))
        shot("3-lost")
        sh("input keyevent KEYCODE_BACK")
        check("Back opens the menu", wait_text("Change link"))
        tap(wait_text("Reload"))
        check("clear message when the worker is not reachable", wait_text("Cannot reach the worker phone"))
        shot("4-unreachable")
        crash = [l for l in sh("logcat -d -b crash").splitlines() if "bss.viewer" in l]
        check("no crashes", not crash, " ".join(crash[:1]))
    finally:
        bss("kill")
        sh("am force-stop bss.viewer; am force-stop bss.testtarget.one; am force-stop bss.testtarget.two")
    bad = results.count(False)
    print(f"{len(results) - bad} passed, {bad} failed")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
