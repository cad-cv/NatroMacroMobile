"""The token detector and its pictures: shared by train.py, export.py and the tests. The phone does the same in TokenPicture.kt.

It marks the middle of every token on a coarse grid (one cell is 12 x 12 screen pixels) and says which kind it is.
"""
import json
from pathlib import Path

import numpy as np
import torch
from PIL import Image
from torch import nn
from torch.nn import functional as F
from torchvision.models import MobileNet_V3_Small_Weights, mobilenet_v3_small

TOP = 108  # rows above are the game's own bars and icons
WIDTH, HEIGHT = 640, 288  # the other 432 rows of 960, two pixels out of three
CELL = 12  # screen pixels per cell
COLS, ROWS = 80, 36
KINDS = Path(__file__).parents[2] / "engine/src/main/resources/tokens.txt"


def kinds():
    return [line.split("|")[0] for line in KINDS.read_text().splitlines() if line.strip() and not line.startswith("#")]


def shrink(image):
    """540 x 960 x 3 bytes -> 288 x 640 x 3 floats, 0 to 255. Each new pixel is 3/4 of its nearest old one and 1/4 of the next, both ways."""
    a = np.asarray(image, np.float32)[TOP:]
    a = np.stack([0.75 * a[0::3] + 0.25 * a[1::3], 0.75 * a[2::3] + 0.25 * a[1::3]], 1).reshape(HEIGHT, 960, 3)
    return np.stack([0.75 * a[:, 0::3] + 0.25 * a[:, 1::3], 0.75 * a[:, 2::3] + 0.25 * a[:, 1::3]], 2).reshape(HEIGHT, WIDTH, 3)


class Net(nn.Module):
    """Picture (1 x 288 x 640 x 3, 0 to 255) -> 1 x 36 x 80 x (kinds + 2): how sure it is of each kind, then where in the cell the middle is."""

    def __init__(self, count, pretrained=False):
        super().__init__()
        f = mobilenet_v3_small(weights=MobileNet_V3_Small_Weights.DEFAULT if pretrained else None).features
        self.a, self.b, self.c = f[:4], f[4:9], f[9:12]  # 1/8, 1/16, 1/32 of the size
        self.la, self.lb, self.lc = nn.Conv2d(24, 64, 1), nn.Conv2d(48, 64, 1), nn.Conv2d(96, 64, 1)
        self.mix = nn.Sequential(nn.Conv2d(64, 64, 3, padding=1, groups=64, bias=False), nn.BatchNorm2d(64), nn.ReLU(), nn.Conv2d(64, 96, 1, bias=False), nn.BatchNorm2d(96), nn.ReLU())
        self.out = nn.Conv2d(96, count + 2, 1)
        nn.init.constant_(self.out.bias, -4.6)  # nearly every cell is empty
        self.register_buffer("mean", torch.tensor([123.675, 116.28, 103.53]).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor([58.395, 57.12, 57.375]).view(1, 3, 1, 1))

    def forward(self, x):
        a = self.a((x.permute(0, 3, 1, 2) - self.mean) / self.std)
        b = self.b(a)
        c = self.c(b)
        up = lambda t: F.interpolate(t, scale_factor=2, mode="nearest")
        return torch.sigmoid(self.out(self.mix(self.la(a) + up(self.lb(b) + up(self.lc(c)))))).permute(0, 2, 3, 1)


def find(heat, names, sure=0.3):
    """One picture's output (36 x 80 x n) -> [(kind, score, x, y)] in screen pixels: cells that beat their neighbours."""
    score = heat[..., : len(names)]
    best = score.max(-1)
    pad = np.pad(best, 1)
    around = np.max([pad[1 + dy : 1 + dy + ROWS, 1 + dx : 1 + dx + COLS] for dy in (-1, 0, 1) for dx in (-1, 0, 1)], 0)
    out = []
    for r, c in np.argwhere((best >= sure) & (best >= around)):
        ox, oy = heat[r, c, len(names) :]
        out.append((names[int(score[r, c].argmax())], float(best[r, c]), (c + float(ox)) * CELL, (r + float(oy)) * CELL + TOP))
    return out


def load(folders):
    """All labelled pictures: [(path, session, [(kind, x, y)])]. labels.json comes from label.html; a picture that is not in it was never looked at."""
    out = []
    for folder in map(Path, folders):
        for file in sorted(folder.rglob("labels.json")):
            for name, tokens in json.loads(file.read_text()).items():
                path = file.parent / name
                if path.exists():
                    out.append((path, session(name), [(t["kind"], float(t["x"]), float(t["y"])) for t in tokens]))
    return out


def session(name):
    """Collector.kt names pictures <clone>-<start of the session>-<field>-<number>.jpg."""
    return "-".join(name.split("-")[:3])


def picture(path):
    image = Image.open(path).convert("RGB")
    if image.size != (960, 540):
        raise SystemExit(f"{path} is {image.size[0]} x {image.size[1]}; pictures must be 960 x 540")
    return image
