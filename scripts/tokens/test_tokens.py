#!/usr/bin/env python3
"""Tests the whole way on made-up pictures: labels, training, finding, measuring the camera. Takes about a minute.  Usage: test_tokens.py"""
import json
import math
import random
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

import measure
import net

VIEW = 32.0, 24.0, 2.5, 0.0  # pitch, distance, focus, side
LOOKS = {"Haste": ("orange", "bolt"), "TokenLink": ("white", "ring"), "BlueBoost": ("blue", "plus")}


def screen(right, forward):
    """View.screen in Tokens.kt."""
    pitch, distance, focus, side = VIEW
    down, along = math.sin(math.radians(pitch)), math.cos(math.radians(pitch))
    height, ahead = distance * down + focus, forward + distance * along
    depth = ahead * along + height * down
    return 480 + measure.LENS * (right - side) / depth, 270 - measure.LENS * (ahead * down - height * along) / depth, depth


def draw(tokens, rng):
    """A field with flowers and round tokens as large as in the game."""
    image = Image.new("RGB", (960, 540), tuple(rng.randint(40, 130) for _ in range(3)))
    d = ImageDraw.Draw(image)
    for _ in range(300):
        x, y, s = rng.randint(0, 960), rng.randint(60, 540), rng.randint(4, 14)
        d.ellipse([x, y, x + s, y + s], tuple(rng.randint(60, 220) for _ in range(3)))
    for kind, x, y, depth in tokens:
        color, sign = LOOKS[kind]
        s = 1.6 * measure.LENS / depth
        d.ellipse([x - s, y - s, x + s, y + s], color, "black", 2)
        if sign == "bolt":
            d.line([x + s / 3, y - s / 2, x - s / 4, y, x + s / 4, y, x - s / 3, y + s / 2], "yellow", 3)
        elif sign == "ring":
            d.ellipse([x - s / 2, y - s / 2, x + s / 2, y + s / 2], None, "purple", 3)
        else:
            d.line([x, y - s / 2, x, y + s / 2], "white", 3)
            d.line([x - s / 2, y, x + s / 2, y], "white", 3)
    return image


def make(folder, visits, rng):
    """Pairs of pictures with a walk between them, as Collector.kt saves them."""
    labels, spots = {}, []
    for visit in range(visits):
        for pair in range(8):
            ground = [(k, rng.uniform(-18, 18), rng.uniform(-8, 30)) for k in LOOKS]
            here, heading = [rng.uniform(-20, 20), rng.uniform(-20, 20)], rng.randint(0, 7)
            for i in range(2):
                name = f"1-20270101{visit:06d}-PineTree-{pair * 2 + i:04d}.jpg"
                shown = [(k, *screen(r, f)) for k, r, f in ground]
                shown = [t for t in shown if 15 < t[1] < 945 and 125 < t[2] < 525]
                draw(shown, rng).save(folder / name, quality=95)
                labels[name] = [{"kind": k, "x": round(x), "y": round(y)} for k, x, y, _ in shown]
                spots.append(f"{name},{here[0]:.2f},{here[1]:.2f},{heading},0,0,0,1")
                right, forward = rng.uniform(-9, 9), rng.uniform(-9, 9)
                ground = [(k, r - right, f - forward) for k, r, f in ground]
                turn = heading * math.pi / 4
                here = [here[0] + right * math.cos(turn) + forward * math.sin(turn), here[1] + forward * math.cos(turn) - right * math.sin(turn)]
    (folder / "labels.json").write_text(json.dumps(labels))
    (folder / "spots.csv").write_text("\n".join(spots) + "\n")


def main():
    with tempfile.TemporaryDirectory() as t:
        folder = Path(t)
        make(folder, 7, random.Random(3))
        run = lambda *a: subprocess.run([sys.executable, *a], cwd=Path(__file__).parent, text=True, capture_output=True)
        m = run("measure.py", t)
        pitch, distance, focus = map(float, m.stdout.splitlines()[-1].split()[2:5])
        print(m.stdout.splitlines()[-1], "|", m.stderr.strip())
        for spot in ((0, 0), (12, 5), (-10, 20)):
            x, y, _ = screen(*spot)
            off = math.dist(spot, measure.ground(x, y, pitch, distance, focus, 0.0))
            assert off < 1.0, f"the measured camera is {off:.1f} studs off at {spot}"
        r = run("train.py", t, "--epochs", "14", "--out", str(folder / "tokens.pt"), *sys.argv[1:])
        print(r.stdout[-900:], r.stderr[-600:])
        last = next(line for line in r.stdout.splitlines() if line.startswith("all ")).split()
        assert int(last[2][:-1]) >= 90 and int(last[3][:-1]) >= 70, "it did not learn the made-up tokens"
    print("OK")


if __name__ == "__main__":
    main()
