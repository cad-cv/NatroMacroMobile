#!/usr/bin/env python3
# Cuts the words of Roblox's camera setting out of screenshots of its menu into engine/src/main/resources/camera.txt.
# Usage: camera_words.py ES|EN <picture with "Follow"> <picture with "Classic"> <y of the row>   (960x540; see docs/GOTCHAS.md)
# Replaces the words of that language and keeps the others.
import re, sys
from PIL import Image
OUT = "engine/src/main/resources/camera.txt"
EDGES = {"ES": ((72, 176), (630, 669), (628, 672)), "EN": ((72, 160), (629, 669), (627, 671))}
lang, y0 = sys.argv[1], int(sys.argv[4])
follow, classic = (Image.open(p).convert("RGB") for p in sys.argv[2:4])
head, *lines = open(OUT).read().splitlines()
kept = [lines[i:i + 17] for i in range(0, len(lines), 17) if not lines[i].split()[0].endswith("_" + lang)]
for name, im, (x0, x1) in zip(("LABEL", "FOLLOW", "CLASSIC"), (follow, follow, classic), EDGES[lang]):
    kept.append([f"{name}_{lang} {x0}"] + ["".join("%x" % max(0, min(15, round((sum(im.getpixel((x, y))) / 3 - 45) / 14))) for x in range(x0, x1)) for y in range(y0 - 7, y0 + 9)])
with open(OUT, "w") as out:
    out.write("words of the camera row in Roblox's menu: name_language, left edge, rows of brightness 0-f; made by scripts/camera_words.py\n")
    out.write("\n".join(l for block in kept for l in block) + "\n")
