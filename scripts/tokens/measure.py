#!/usr/bin/env python3
"""Measures how the camera sees the ground, from labelled pictures.  Usage: measure.py folder... > tokens.view
The collector takes pictures in pairs and notes in spots.csv where the character stood. A token that is on both pictures of a pair lies still,
so its two places on screen show what a known walk looks like. One line per camera tilt and shift lock comes out.
Walks cannot tell a camera that is closer from one that looks at a lower point, so FOCUS is assumed. If it is off by 1, steps aside end
1 to 2 studs too far or too short; the count of tokens picked up in the log shows that."""
import csv
import math
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

import net

LENS = 270 / math.tan(math.radians(35))
SIDE = 1.75  # Roblox moves the camera this far to the right with shift lock
ENOUGH = 12  # tokens seen from two places
FOCUS = 2.5  # studs: Roblox looks at a point 4.5 above the ground, the middle of a token is about 2 above it


def ground(x, y, pitch, distance, focus, side):
    """View.ground in Tokens.kt."""
    down, along, up = math.sin(math.radians(pitch)), math.cos(math.radians(pitch)), (270 - y) / LENS
    t = (distance * down + focus) / np.maximum(down - along * up, 0.02)
    return t * (x - 480) / LENS + side, t * (along + down * up) - distance * along


def pairs(folders):
    """{(tilt, shift lock): [(x1, y1, x2, y2, right, forward)]}: the same token on two pictures, and how far we walked between them."""
    spots = {}
    for folder in map(Path, folders):
        for file in folder.rglob("spots.csv"):
            for name, x, y, *rest in csv.reader(file.open()):
                spots[name] = float(x), float(y), *map(int, rest)  # heading, tilt, zoom, shift lock, lap
    out = defaultdict(list)
    pictures = {path.name: tokens for path, _, tokens in net.load(folders)}
    for name, tokens in pictures.items():
        stem, number = name[:-4].rsplit("-", 1)
        other = f"{stem}-{int(number) + 1:04d}.jpg"
        if int(number) % 2 or not {name, other} <= spots.keys() or other not in pictures:
            continue
        a, b = spots[name], spots[other]
        if a[2:] != b[2:] or a[4] != 0:
            continue
        dx, dy, turn = b[0] - a[0], b[1] - a[1], -a[2] * math.pi / 4
        right, forward = dx * math.cos(turn) + dy * math.sin(turn), dy * math.cos(turn) - dx * math.sin(turn)
        if not 2 < math.hypot(right, forward) < 60:
            continue
        for kind, x, y in tokens:  # only kinds that are there once, so that nothing gets mixed up
            same = [t for t in pictures[other] if t[0] == kind]
            if len(same) == 1 and sum(t[0] == kind for t in tokens) == 1:
                out[a[3], a[5]].append((x, y, same[0][1], same[0][2], right, forward))
    return out


def fit(rows, side):
    """The pitch and distance with which the tokens stay where they are. Returns them with the middle error in studs."""
    x1, y1, x2, y2, right, forward = np.array(rows, float).T

    def errors(v):
        r1, f1 = ground(x1, y1, *v, FOCUS, side)
        r2, f2 = ground(x2, y2, *v, FOCUS, side)
        return np.hypot(r1 - r2 - right, f1 - f2 - forward)

    best = None
    for pitch in range(10, 80, 10):
        for distance in (10, 20, 35):
            v = np.array([pitch, distance], float)
            step = np.array([4.0, 4.0])
            score = lambda v: np.minimum(errors(v), 6).mean()  # a wrong pair counts, but not without end
            now = score(v)
            while step.max() > 0.01:
                for i in range(2):
                    for way in (-1, 1):
                        n = v.copy()
                        n[i] += way * step[i]
                        if 3 <= n[0] <= 85 and 3 <= n[1] <= 80 and (s := score(n)) < now:
                            v, now = n, s
                            break
                    else:
                        continue
                    break
                else:
                    step /= 2
            if best is None or now < best[1]:
                best = v, now
    return best[0], float(np.median(errors(best[0])))


def main(folders):
    found = pairs(folders)
    if not found:
        raise SystemExit("no token is on both pictures of a pair with a walk between them; collect and label more")
    print("# tilt, shift lock, pitch, distance, focus, side")
    for (tilt, shift), rows in sorted(found.items()):
        if len(rows) < ENOUGH:
            print(f"tilt {tilt}, shift lock {shift}: only {len(rows)} tokens seen twice, needs {ENOUGH}; left out", file=sys.stderr)
            continue
        side = SIDE if shift else 0.0
        (pitch, distance), error = fit(rows, side)
        print(f"tilt {tilt}, shift lock {shift}: {len(rows)} tokens, middle error {error:.1f} studs{'' if error < 2 else ' - TOO MUCH, left out'}", file=sys.stderr)
        if error < 2:
            print(f"{tilt} {shift} {pitch:.1f} {distance:.1f} {FOCUS} {side}")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    main(sys.argv[1:])
