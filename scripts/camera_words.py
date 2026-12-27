#!/usr/bin/env python3
# Cuts the words of Roblox's camera setting out of two screenshots of its menu into engine/src/main/resources/camera.txt.
# Usage: camera_words.py <picture with "Follow"> <picture with "Classic">   (960x540, the row at y 359; see docs/GOTCHAS.md)
import sys
from PIL import Image
follow, classic = (Image.open(p).convert("RGB") for p in sys.argv[1:3])
with open("engine/src/main/resources/camera.txt", "w") as out:
    out.write("words of the camera row in Roblox's menu (Spanish): name, left edge, rows of brightness 0-f; made by scripts/camera_words.py\n")
    for name, im, x0, x1 in (("LABEL", follow, 72, 176), ("FOLLOW", follow, 630, 669), ("CLASSIC", classic, 628, 672)):
        out.write(f"{name} {x0}\n")
        for y in range(357, 373):
            out.write("".join("%x" % max(0, min(15, round((sum(im.getpixel((x, y))) / 3 - 45) / 14))) for x in range(x0, x1)) + "\n")
