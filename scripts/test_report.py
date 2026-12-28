#!/usr/bin/env python3
"""The hourly report on an emulator: draws the demo, posts it to a fake Discord on this PC (which first says "too many requests"),
and checks what arrives. Then asks the real Discord with a made-up link, which proves that the secure connection works.
Usage: scripts/test_report.py -s emulator-5554 [--keep picture.png]      Run after a build."""
import argparse, http.server, json, re, subprocess, threading, time
p = argparse.ArgumentParser(); p.add_argument("-s", required=True); p.add_argument("--keep"); a = p.parse_args()
assert a.s.startswith("emulator-"), "only for an emulator"
got = []
class Fake(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        got.append((time.time(), self.path, self.headers, self.rfile.read(int(self.headers["Content-Length"]))))
        self.send_response(429 if len(got) == 1 else 204)
        if len(got) == 1: self.send_header("Retry-After", "1.5")
        self.send_header("Content-Length", "0"); self.end_headers()
    def log_message(self, *_): pass
server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Fake)
threading.Thread(target=server.serve_forever, daemon=True).start()
def adb(*c): return subprocess.run(["adb", "-s", a.s, *c], capture_output=True, text=True, timeout=60)
adb("push", "daemon/build/outputs/apk/debug/daemon-debug.apk", "/data/local/tmp/demo.apk")
def demo(link): r = adb("shell", f"CLASSPATH=/data/local/tmp/demo.apk app_process / bss.daemon.MainKt demo-report /data/local/tmp/demo.png {link}"); return r.stdout + r.stderr
def check(name, ok, more=""):
    print("PASS " if ok else "FAIL ", name, "" if ok else more); failed.append(name) if not ok else None
failed = []
out = demo(f"http://10.0.2.2:{server.server_port}/api/webhooks/1/abc")
check("sent", "sent" in out and len(got) == 2, out)
if len(got) == 2:
    check("waits as long as Discord says", 1.4 < got[1][0] - got[0][0] < 6)
    _, path, headers, body = got[1]
    edge = re.search("boundary=(.+)", headers["Content-Type"])[1].encode()
    parts = body.split(b"--" + edge)
    check("two parts and an end", len(parts) == 4 and parts[3] == b"--\r\n")
    data = json.loads(parts[1].split(b"\r\n\r\n", 1)[1])
    check("embed with the picture", data["embeds"][0]["image"]["url"] == "attachment://file.png" and data["username"] == "Demo" and data["allowed_mentions"] == {"parse": []})
    png = parts[2].split(b"\r\n\r\n", 1)[1][:-2]
    check("the picture is whole", png[:4] == b"\x89PNG" and png[-8:-4] == b"IEND" and b'name="files[0]"' in parts[2])
    if a.keep: open(a.keep, "wb").write(png)
out = demo("https://discord.com/api/webhooks/1/not-a-real-link")
check("the real Discord answers, and the link stays out of the message", "does not work any more" in out and "not-a-real-link" not in out, out)
adb("shell", "rm -f /data/local/tmp/demo.apk /data/local/tmp/demo.png /data/local/tmp/bss-demo.png")
raise SystemExit(bool(failed))
