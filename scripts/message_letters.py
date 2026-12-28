#!/usr/bin/env python3
"""Cuts the letters of the game's messages (bottom right) out of real ones into engine/src/main/resources/message_letters.txt.
Input: engine/src/test/resources/messages/strips.png (one message per 17 rows) and strips.txt (how each one ends; '' is a double quote)."""
from PIL import Image
D = "engine/src/test/resources/messages/strips"
NEEDED = set("".join(["Activated Field Boost", "Sunflower Dandelion Mushroom Blue Flower Clover Spider Strawberry Bamboo Pineapple Stump Cactus Pumpkin Pine Tree Rose Mountain Top Coconut Pepper"])) - {" "}
im = Image.open(D + ".png").convert("RGB"); W, H = im.width, 17
WIDTH = {**{c: range(2, 5) for c in "il'.:!"}, **{c: range(3, 7) for c in "tfr()"}, **{c: range(9, 14) for c in "mw"}, 'M': range(8, 12)}
shapes = {}  # letter -> shapes, ink 0..15
for i, text in enumerate(open(D + ".txt").read().splitlines()):
    red = [[im.getpixel((x, H * i + y))[0] for x in range(W)] for y in range(H)]
    flat = sorted(v for r in red for v in r); paper, white = flat[len(flat) // 2], flat[int(len(flat) * .99)]
    ink = [[min(1, max(0, (v - paper) / (white - paper))) for v in r] for r in red]
    column = [sum(r[x] for r in ink) for x in range(W)] + [0]
    words, start = [], None  # columns with ink, joined over gaps of up to 2: the words
    for x, v in enumerate(column):
        if v > .6: start = x if start is None else start; end = x + 1
        elif start is not None and x - end >= 3: words.append((start, end)); start = None
    if start is not None: words.append((start, end))
    for word, (a, b) in zip(reversed(text.split(" ")), reversed(words)):
        best = {(0, a): (0, [])}  # letters placed, column: cost and cuts; a cut goes through as little ink as possible
        for n, ch in enumerate(word):
            for x in range(a, b + 1):
                if (n, x) not in best: continue
                for w in WIDTH.get(ch, range(6, 10)):
                    cost = best[n, x][0] + (column[x + w] if x + w < b else 0) + (column[x + w - 1] if x + w < b else 0) * .5
                    if x + w <= b and cost < best.get((n + 1, x + w), (1e9,))[0]: best[n + 1, x + w] = (cost, best[n, x][1] + [x + w])
        if (len(word), b) not in best: print("does not fit:", word, b - a, "in:", text); break
        cuts = [a] + best[len(word), b][1]
        for x, y, ch in zip(cuts, cuts[1:], word):
            if ch not in NEEDED: continue
            g = [[round(v * 15) if v > .12 else 0 for v in r[x:y]] for r in ink]
            while sum(r[0] for r in g) < 6: g = [r[1:] for r in g]
            while sum(r[-1] for r in g) < 6: g = [r[:-1] for r in g]
            known = shapes.setdefault(ch, [])
            if len(known) < 4 and not any(len(k[0]) == len(g[0]) and sum(abs(p - q) for r, s in zip(k, g) for p, q in zip(r, s)) < 90 for k in known): known.append(g)
with open("engine/src/main/resources/message_letters.txt", "w") as f:
    f.write("# Letters of the game's messages by scripts/message_letters.py: the letter, then 17 rows of ink from 0 to f.\n")
    for ch in sorted(shapes):
        for g in shapes[ch]: f.write(ch + "\n" + "\n".join("".join("%x" % p for p in r) for r in g) + "\n")
print({ch: [len(g[0]) for g in s] for ch, s in sorted(shapes.items())})
print("missing:", "".join(sorted(NEEDED - set(shapes))) or "none")
