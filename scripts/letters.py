#!/usr/bin/env python3
"""Cuts the letters of the inventory's item names out of real ones into engine/src/main/resources/letters.txt.
Input: engine/src/test/resources/planters/titles.png (one name per 27 rows, white = ink) and titles.txt (what they say)."""
from PIL import Image
D = "engine/src/test/resources/planters/titles"
im = Image.open(D + ".png"); W = im.width
shapes = {}  # letter -> list of 24-row shapes, ink 0..15
for i, name in enumerate(open(D + ".txt").read().splitlines()):
    rows = [[im.getpixel((x, 27 * i + y)) for x in range(W)] for y in range(2, 26)]
    ink = [max(c) for c in zip(*rows)] + [0]
    parts, start = [], None
    for x, v in enumerate(ink):
        if v > 64 and start is None: start = x
        if v <= 64 and start is not None: parts.append((start, x)); start = None
    letters = name.replace(" ", "")
    if len(parts) != len(letters):  # letters that touch: only those before the first and after the last such pair are certain
        pairs = {"Hard Wax": 4, "Soft Wax": 4, "Micro-Converter": 6}.get(name, 0)
        parts, letters = parts[:pairs], letters[:pairs]
    for (a, b), ch in zip(parts, letters):
        g = [[(p + 8) // 17 for p in r[a:b]] for r in rows]
        known = shapes.setdefault(ch, [])
        if len(known) < 4 and not any(len(k[0]) == len(g[0]) and sum(abs(p - q) for r, s in zip(k, g) for p, q in zip(r, s)) < 60 for k in known): known.append(g)
with open("engine/src/main/resources/letters.txt", "w") as f:
    f.write("# Letters of the item names by scripts/letters.py: the letter, then 24 rows of ink from 0 to f.\n")
    for ch in sorted(shapes):
        for g in shapes[ch]: f.write(ch + "\n" + "\n".join("".join("%x" % p for p in r) for r in g) + "\n")
print("".join(sorted(shapes)), sum(map(len, shapes.values())))
missing = set("PlasticCandyBlueClayRedTackyPesticideHeat-TreatedHydroponicPetalPlanterOfPlentyPaperTicketPlanter") - set(shapes)
assert not missing, missing
