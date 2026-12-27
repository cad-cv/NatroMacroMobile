#!/usr/bin/env python3
"""Extracts Natro's planter tables into engine/src/main/resources/planters.txt, and nectars and presets into nectar.txt.
Usage: scripts/natro_planters.py <NatroMacro checkout>   (the commit in third_party/natro/COMMIT)"""
import re, sys
src = open(sys.argv[1] + "/submacros/natro_macro.ahk", encoding="utf-8-sig").read()
out = ["# From Natro Macro (GPL-3.0) by scripts/natro_planters.py. field|planter=nectar bonus/speed bonus/hours... (best first)"]
for field, body in re.findall(r"^(\w+)Planters:=\[(\[.*?\])\]", src, re.S | re.M):
    rows = re.findall(r'\["(\w+)", ([\d.]+), ([\d.]+), ([\d.]+)\]', body)
    assert len(rows) == 12, (field, len(rows))
    out.append("|".join([field.lower(), *("%s=%s/%s/%s" % r for r in rows)]))
assert len(out) == 18, len(out)
open("engine/src/main/resources/planters.txt", "w").write("\n".join(out) + "\n")

out = ["# From Natro Macro (GPL-3.0) by scripts/natro_planters.py. nectar|fields; preset|priority=lowest percent...|fields; planters used by default"]
nectars = ["Comforting", "Refreshing", "Satisfying", "Motivating", "Invigorating"]
for n in nectars:
    out.append("nectar|" + n + "|" + ",".join(re.findall(r'"([^"]+)"', re.search(n + r"Fields:=\[(.*?)\]", src)[1])))
body = src[src.index("nm_NectarPreset(GuiCtrl, *){"):]; body = body[:body.index("\n}")]
for name, part in re.findall(r'case "(\w+)":(.*?)(?=case "|\Z)', body, re.S):
    if name == "Custom": continue
    order = dict(re.findall(r'n(\d)Priority := "(\w+)"', part)); least = dict(re.findall(r'"n(\d)minPercent"\]\.Text := (\d+)', part))
    checks = re.findall(r'"(\w+)FieldCheck"\]\.Value := (\d)', part)
    assert sorted(order.values()) == sorted(nectars) and len(least) == 5 and len(checks) == 17, name
    out.append("preset|%s|%s|%s" % (name, ",".join(order[i] + "=" + least[i] for i in "12345"), ",".join(f for f, on in checks if on == "1")))
assert len(out) == 9, len(out)
out.append("planters|" + ",".join(n for n, on in re.findall(r', "(\w+)PlanterCheck", (\d)', src) if on == "1"))
open("engine/src/main/resources/nectar.txt", "w").write("\n".join(out) + "\n")
