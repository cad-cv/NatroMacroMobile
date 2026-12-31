#!/usr/bin/env python3
"""Teaches the token detector from labelled pictures.  Usage: train.py [--epochs 60] [--out tokens.pt] folder...
Every folder holds pictures and the labels.json from label.html. Then: export.py tokens.pt
Needs: pip install torch torchvision pillow; a graphics card helps a lot."""
import argparse
import random
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from functools import lru_cache

import numpy as np
import torch
from PIL import Image, ImageEnhance

import net

FEW = 15  # a kind with fewer examples than this is taught as "other"
NEAR = 24  # pixels between a find and the label it belongs to


def split(pictures):
    """Whole sessions go to one side: two pictures from the same minute look alike, and testing on one of them would prove nothing."""
    sessions = sorted({s for _, s, _ in pictures})
    if len(sessions) < 2:
        raise SystemExit("need pictures from at least two field visits, one of them only for testing")
    random.Random(7).shuffle(sessions)
    test = set(sessions[: max(1, round(len(sessions) / 5))])
    return [p for p in pictures if p[1] not in test], [p for p in pictures if p[1] in test]


def choose(pictures):
    """The kinds with enough examples, and where the others go: {kind: name}."""
    groups = dict(line.split("|")[0:3:2] for line in net.KINDS.read_text().splitlines() if line.strip() and not line.startswith("#"))
    count = Counter(kind for _, _, tokens in pictures for kind, _, _ in tokens)
    if unknown := set(count) - set(groups):
        raise SystemExit(f"labels that are not in {net.KINDS.name}: {', '.join(sorted(unknown))}")
    to = {k: k if count[k] >= FEW else "Other" if groups[k] == "Loot" else "OtherAbility" for k in groups}
    return [k for k in groups if k in {to[c] for c in count}], to


decoded = lru_cache(1500)(net.picture)  # 1.5 MB each


def sample(entry, names, to, rng=None):
    """Input and wanted output for one picture; with [rng] it is changed a little every time."""
    path, _, tokens = entry
    image = decoded(path)
    points = [(names.index(to[k]), x, y) for k, x, y in tokens]
    if rng:
        zoom, dx, dy = rng.uniform(0.8, 1.25), rng.uniform(-80, 80), rng.uniform(-40, 40)
        image = image.transform(image.size, Image.Transform.AFFINE, (1 / zoom, 0, dx, 0, 1 / zoom, dy), Image.Resampling.BILINEAR)
        points = [(k, (x - dx) * zoom, (y - dy) * zoom) for k, x, y in points]
        for change in (ImageEnhance.Brightness, ImageEnhance.Contrast, ImageEnhance.Color):  # day and night, both phones
            image = change(image).enhance(rng.uniform(0.6, 1.4))
    heat, where = np.zeros((len(names), net.ROWS, net.COLS), np.float32), []
    rows, cols = np.mgrid[: net.ROWS, : net.COLS]
    for k, x, y in points:
        cx, cy = x / net.CELL, (y - net.TOP) / net.CELL
        if 0 <= cx < net.COLS and 0 <= cy < net.ROWS:
            c, r = int(cx), int(cy)
            heat[k] = np.maximum(heat[k], np.exp(-((cols - c) ** 2 + (rows - r) ** 2) / (2 * 0.8**2)))
            where.append((r, c, cx - c, cy - r))
    return net.shrink(image), heat, where


def loss(out, heat, where, count):
    """Focal loss as in CenterNet: cells next to a token count less as mistakes. Then the place within the cell."""
    p = out[..., :count].permute(0, 3, 1, 2).clamp(1e-4, 1 - 1e-4)
    hit = heat.eq(1)
    kinds = -(torch.where(hit, (1 - p) ** 2 * p.log(), (1 - heat) ** 4 * p**2 * (1 - p).log())).sum()
    place = sum(((out[i, r, c, count:] - out.new_tensor([ox, oy])).abs().sum() for i, w in enumerate(where) for r, c, ox, oy in w), out.new_zeros(()))
    return (kinds + place) / max(1, int(hit.sum()))


def test(model, pictures, names, to, device, sure=0.5):
    """For each kind on pictures it never saw: how many finds are right, and how many tokens are found."""
    right, wrong, missed = Counter(), Counter(), Counter()
    model.eval()
    for entry in pictures:
        with torch.no_grad():
            heat = model(torch.from_numpy(net.shrink(net.picture(entry[0])))[None].to(device))[0].cpu().numpy()
        left = [(to[k], x, y) for k, x, y in entry[2] if y >= net.TOP]
        for kind, _, x, y in sorted(net.find(heat, names, sure), key=lambda t: -t[1]):
            near = [t for t in left if t[0] == kind and abs(t[1] - x) < NEAR and abs(t[2] - y) < NEAR]
            (right if near else wrong)[kind] += 1
            if near:
                left.remove(min(near, key=lambda t: (t[1] - x) ** 2 + (t[2] - y) ** 2))
        missed.update(k for k, _, _ in left)
    return right, wrong, missed


def report(right, wrong, missed, names):
    percent = lambda a, b: f"{100 * a / (a + b):.0f}%" if a + b else "-"
    print(f"\n{'on pictures it never saw':26}{'tokens':>8}{'finds are right':>17}{'tokens found':>14}")
    for k in names:
        print(f"{k:26}{right[k] + missed[k]:8}{percent(right[k], wrong[k]):>17}{percent(right[k], missed[k]):>14}")
    r, w, m = (sum(c.values()) for c in (right, wrong, missed))
    print(f"{'all':26}{r + m:8}{percent(r, w):>17}{percent(r, m):>14}")


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("folders", nargs="+")
    a.add_argument("--epochs", type=int, default=60)
    a.add_argument("--batch", type=int, default=16)
    a.add_argument("--out", default="tokens.pt")
    a.add_argument("--fresh", action="store_true", help="do not start from the ImageNet weights, which are downloaded once")
    a = a.parse_args()
    pictures = net.load(a.folders)
    train, held = split(pictures)
    names, to = choose(train)
    held = [(p, s, [t for t in tokens if to[t[0]] in names]) for p, s, tokens in held]
    device = "cuda" if torch.cuda.is_available() else "mps" if torch.backends.mps.is_available() else "cpu"
    print(f"{len(train)} pictures to learn from, {len(held)} to test on, {len(names)} kinds, on {device}")
    if small := sorted({k for _, _, tokens in train for k, _, _ in tokens if to[k] != k}):
        print(f"fewer than {FEW} examples, so taught as other tokens: {', '.join(small)}")
    torch.manual_seed(1)
    model = net.Net(len(names), pretrained=not a.fresh).to(device)
    steps = max(1, len(train) // a.batch) * a.epochs
    best = torch.optim.AdamW(model.parameters(), lr=2e-3, weight_decay=1e-2)
    rate = torch.optim.lr_scheduler.OneCycleLR(best, 2e-3, total_steps=steps)
    rng = random.Random(1)
    many = ThreadPoolExecutor()
    for epoch in range(a.epochs):
        model.train()
        rng.shuffle(train)
        total, batches = 0.0, max(1, len(train) // a.batch)
        for i in range(batches):
            x, heat, where = zip(*many.map(lambda e, seed: sample(e, names, to, random.Random(seed)), train[i * a.batch : (i + 1) * a.batch], [rng.random() for _ in range(a.batch)]))
            l = loss(model(torch.from_numpy(np.stack(x)).to(device)), torch.from_numpy(np.stack(heat)).to(device), where, len(names))
            best.zero_grad()
            l.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 5)
            best.step()
            rate.step()
            total += l.item()
        if epoch % 5 == 4 or epoch == a.epochs - 1:
            print(f"round {epoch + 1}: {total / batches:.2f}", flush=True)
    report(*test(model, held, names, to, device), names)
    torch.save({"names": names, "model": {k: v.cpu() for k, v in model.state_dict().items()}}, a.out)
    print(f"\nsaved {a.out}")


if __name__ == "__main__":
    main()
