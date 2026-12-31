#!/usr/bin/env python3
"""tokens.pt from train.py -> tokens.tflite and tokens.names for the phone.  Usage: export.py tokens.pt [out-folder]
With "random" instead of a file: an untrained model of the same size, to measure the phone's speed before there are any labels.
Needs: pip install litert-torch"""
import sys
from pathlib import Path

import litert_torch
import numpy as np
import torch

import net


def main(source, out="."):
    if source == "random":
        names, model = net.kinds(), None
    else:
        saved = torch.load(source, map_location="cpu", weights_only=True)
        names, model = saved["names"], saved["model"]
    detector = net.Net(len(names)).eval()
    if model:
        detector.load_state_dict(model)
    example = torch.rand(1, net.HEIGHT, net.WIDTH, 3) * 255
    edge = litert_torch.convert(detector, (example,))
    with torch.no_grad():
        off = float(np.abs(edge(example) - detector(example).numpy()).max())
    if off > 0.01:
        raise SystemExit(f"the converted model answers differently (by {off:.3f})")
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    edge.export(str(out / "tokens.tflite"))
    (out / "tokens.names").write_text("\n".join(names) + "\n")
    print(f"{out / 'tokens.tflite'}: {(out / 'tokens.tflite').stat().st_size / 1e6:.1f} MB, {len(names)} kinds, differs by {off:.5f}")


if __name__ == "__main__":
    if len(sys.argv) not in (2, 3):
        raise SystemExit(__doc__)
    main(*sys.argv[1:])
