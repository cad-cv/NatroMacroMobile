#!/usr/bin/env python3
"""Extracts Natro's hourly report art (StatMonitor by SP) for the chart and the buff icon reader.
Usage: scripts/natro_report.py <NatroMacro checkout>      Needs Pillow.
Writes third_party/natro/images/*.png (unmodified art) and engine/src/main/resources/buffs.txt (27x27 pixel icons, as the game shows them).
The icons of field boosts are the field pictures of Natro's planter timers on gold: field-*.png and fields_boosted.txt."""
import base64, io, pathlib, re, sys
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
ICONS = "babylove balloonaura bear bombcombo boost honeymark pollenmark festivemark ReindeerFetch focus inspire jbshare melody guiding blessing bloat clock mondo tideblessing".split()
text = (pathlib.Path(sys.argv[1]) / "nm_image_assets/statmonitor/bitmaps.ahk").read_text(encoding="utf-8-sig")
art = {n: base64.b64decode(b) for n, b in re.findall(r'(?<!buff_)bitmaps\["pBM(\w+)"\]\s*:=\s*Gdip_BitmapFromBase64\("([^"]+)"', text)}
images = ROOT / "third_party/natro/images"
images.mkdir(exist_ok=True)
for name, png in art.items():
    (images / f"{name.lower()}.png").write_bytes(png)
lines = ["Buff icons from Natro's StatMonitor, scaled to the size in the game: name, then 27 rows of 27 RRGGBB (scripts/natro_report.py)"]
for name in ICONS:
    icon = Image.open(io.BytesIO(art[name])).convert("RGBA")
    flat = Image.new("RGBA", icon.size, (0, 0, 0, 255)); flat.alpha_composite(icon)
    px = flat.convert("RGB").resize((27, 27), Image.BOX).load()
    lines += [name.lower()] + ["".join("%02x%02x%02x" % px[x, y] for x in range(27)) for y in range(27)]
star = Image.open(io.BytesIO(art["popstar"])).convert("RGBA").resize((26, 26), Image.BOX).load()
(ROOT / "engine/src/main/resources/popstar.txt").write_text("Natro's Pop Star icon in the size of the game: 26 rows of 26 RRGGBB, ...... where it is see-through (scripts/natro_report.py)\n" +
    "".join("".join("%02x%02x%02x" % star[x, y][:3] if star[x, y][3] > 250 else "......" for x in range(26)) + "\n" for y in range(26)))
(ROOT / "engine/src/main/resources/buffs.txt").write_text("\n".join(lines) + "\n")
lines = ["Icons of field boosts, scaled to the size in the game: field, then 27 rows of 27 RRGGBB, ...... where the ground shows (scripts/natro_report.py)"]
for f in sorted((pathlib.Path(sys.argv[1]) / "nm_image_assets/ptimers/fields").glob("*.png")):
    name = f.stem.replace(" ", "").lower()
    (images / f"field-{name}.png").write_bytes(f.read_bytes())
    px = Image.open(f).convert("RGBA").resize((27, 27), Image.BOX).load()
    lines += [name] + ["".join("%02x%02x%02x" % px[x, y][:3] if px[x, y][3] > 200 else "......" for x in range(27)) for y in range(27)]
(ROOT / "engine/src/main/resources/fields_boosted.txt").write_text("\n".join(lines) + "\n")
