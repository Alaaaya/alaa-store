#!/usr/bin/env bash
# CI: fonts + icon PNGs are binary and not in git. Fetch Tajawal from the
# official Google Fonts repo and generate simple placeholder icons if absent.
# (Local release builds use the real generated icons in work/.)
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/assets/fonts work
for f in Tajawal-Regular Tajawal-Medium Tajawal-Bold; do
  [ -f "app/assets/fonts/$f.ttf" ] || curl -fsSL -o "app/assets/fonts/$f.ttf" \
    "https://raw.githubusercontent.com/google/fonts/main/ofl/tajawal/$f.ttf"
done
[ -f app/assets/fonts/OFL.txt ] || curl -fsSL -o app/assets/fonts/OFL.txt \
  "https://raw.githubusercontent.com/google/fonts/main/ofl/tajawal/OFL.txt"
python3 - <<'EOF'
import os, struct, zlib
def png(path, w, h):
    # charcoal bg with gold border + gold square center (placeholder)
    rows = []
    for y in range(h):
        row = bytearray([0])
        for x in range(w):
            border = x < w//16 or y < h//16 or x >= w-w//16 or y >= h-h//16
            center = w//3 < x < 2*w//3 and h//3 < y < 2*h//3
            r, g, b = (212, 175, 55) if (border or center) else (18, 18, 22)
            row += bytes([r, g, b])
        rows.append(bytes(row))
    raw = b"".join(rows)
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    data = (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw))
            + chunk(b"IEND", b""))
    open(path, "wb").write(data)
for name, s in [("icon-48",48),("icon-72",72),("icon-96",96),("icon-144",144),("icon-192",192),("store-icon-512",512)]:
    p = f"work/{name}.png"
    if not os.path.exists(p): png(p, s, s)
if not os.path.exists("work/store-banner-320x180.png"):
    png("work/store-banner-320x180.png", 320, 180)
print("assets ready")
EOF
ls -la app/assets/fonts work/*.png | head -20
