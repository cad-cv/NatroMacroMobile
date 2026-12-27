#!/usr/bin/env python3
"""Extracts Natro's grow times per field and planter into engine/src/main/resources/planters.txt.
Usage: scripts/natro_planters.py <NatroMacro checkout>   (the commit in third_party/natro/COMMIT)"""
import re, sys
src = open(sys.argv[1] + "/submacros/natro_macro.ahk", encoding="utf-8-sig").read()
out = ["# From Natro Macro (GPL-3.0) by scripts/natro_planters.py. field|planter=hours..."]
for field, body in re.findall(r"^(\w+)Planters:=\[(\[.*?\])\]", src, re.S | re.M):
    rows = re.findall(r'\["(\w+)", [\d.]+, [\d.]+, ([\d.]+)\]', body)
    assert len(rows) == 12, (field, len(rows))
    out.append("|".join([field.lower(), *(f"{n}={h}" for n, h in rows)]))
assert len(out) == 18, len(out)
open("engine/src/main/resources/planters.txt", "w").write("\n".join(out) + "\n")
