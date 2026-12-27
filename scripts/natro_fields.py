#!/usr/bin/env python3
"""Extracts Natro's field defaults and field sizes into engine/src/main/resources/fields.txt.
Usage: scripts/natro_fields.py <NatroMacro checkout>   (the commit in third_party/natro/COMMIT)"""
import re, sys
src = open(sys.argv[1] + "/submacros/natro_macro.ahk", encoding="utf-8-sig").read()
sizes = {}
body = src[src.index(";field dimensions"):src.index("MoveSpeedFactor:=round(18/MoveSpeedNum, 2)", src.index(";field dimensions"))]
for names, l, w in re.findall(r'case ([^:]+):\s*flen:=(\d+)\*dist/10\s*fwid:=(\d+)\*dist/10', body):
    for n in re.findall(r'"([^"]+)"', names): sizes[n] = (l, w)
out = ["# From Natro Macro (GPL-3.0) by scripts/natro_fields.py. field|length|width|name=value..."]
for name, body in re.findall(r'FieldDefault\["([^"]+)"\] := Map\((.*?)\)\n', src, re.S):
    kv = re.findall(r'"(\w+)", ("[^"]*"|[\d.]+)', body)
    out.append("|".join([name, *sizes[name.lower()], *(f"{k}={v.strip(chr(34))}" for k, v in kv)]))
assert len(out) == 18, len(out)
open("engine/src/main/resources/fields.txt", "w").write("\n".join(out) + "\n")
