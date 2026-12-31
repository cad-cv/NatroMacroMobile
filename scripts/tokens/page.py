"""Packs pictures into one copy of label.html, to label on a phone: page.py <folder> <out.html>. It shows names and chat of other players: keep it private."""
import base64, io, json, sys
from pathlib import Path
from PIL import Image

folder, out = map(Path, sys.argv[1:3])
packed = {}
for f in sorted(folder.glob("*.jpg")):
    smaller = io.BytesIO()
    Image.open(f).convert("RGB").save(smaller, "JPEG", quality=80)  # only to look at; training uses the original
    packed[f.name] = base64.b64encode(smaller.getvalue()).decode()
page = (Path(__file__).parent / "label.html").read_text()
assert page.count("const PACKED = null;") == 1
out.write_text(page.replace("const PACKED = null;", f"const PACKED = {json.dumps(packed)};"))
print(f"{len(packed)} pictures, {out.stat().st_size / 1e6:.1f} MB")
