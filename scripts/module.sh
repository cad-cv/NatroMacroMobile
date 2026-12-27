#!/usr/bin/env bash
# Packs the KernelSU module that starts Tailscale and the macro at boot: out/bss_autostart.zip
# Install: KernelSU app -> Modules -> Install, or "ksud module install <zip>" as root; then reboot.
set -euo pipefail
cd "$(dirname "$0")/.."
sh -n ksu/bss_autostart/service.sh
mkdir -p out
python3 - <<'P'
import zipfile
with zipfile.ZipFile("out/bss_autostart.zip", "w", zipfile.ZIP_DEFLATED) as z:
    for name in ("module.prop", "service.sh"):
        i = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)); i.external_attr = 0o100755 << 16; i.compress_type = zipfile.ZIP_DEFLATED
        z.writestr(i, open(f"ksu/bss_autostart/{name}", "rb").read())
P
echo out/bss_autostart.zip
