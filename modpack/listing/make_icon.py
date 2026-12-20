"""Draw listing/icon.png (original art, 512x512; CurseForge wants square, at least 400x400)."""
from pathlib import Path
from PIL import Image, ImageDraw

N = 64  # pixel-art grid, scaled up 8x
im = Image.new("RGB", (N, N))
d = ImageDraw.Draw(im)
for y in range(N):
    d.line([(0, y), (N, y)], fill=(14 + y // 3, 20 + y // 2, 52 + y))
for x, y in [(6, 8), (14, 20), (54, 6), (58, 22), (8, 34), (47, 13), (24, 5), (60, 40), (3, 50)]:
    im.putpixel((x, y), (235, 240, 255))
d.ellipse([8, 30, 56, 78], fill=(38, 108, 190))
land = [[(14, 44), (24, 36), (31, 39), (27, 47), (21, 50), (19, 58), (13, 55)],
        [(36, 37), (46, 39), (52, 48), (46, 53), (41, 49), (39, 44)],
        [(30, 55), (38, 53), (42, 60), (36, 63), (30, 63)]]
for p in land:
    d.polygon(p, fill=(74, 160, 82))
d.arc([8, 30, 56, 78], 180, 360, fill=(150, 205, 245))
d.ellipse([13, 8, 51, 25], fill=(202, 138, 62))
d.ellipse([15, 9, 49, 18], fill=(230, 176, 92))
for x in (23, 32, 41):
    d.line([(x, 9), (x, 24)], fill=(150, 94, 40))
for x in (25, 39):
    d.line([(x, 24), (x, 29)], fill=(90, 62, 40))
d.rectangle([22, 28, 42, 32], fill=(122, 78, 44))
d.rectangle([22, 28, 42, 28], fill=(224, 182, 84))
for x in (26, 32, 38):
    im.putpixel((x, 30), (255, 226, 130))
d.line([(45, 27), (45, 33)], fill=(214, 220, 228))
im.resize((512, 512), Image.NEAREST).save(Path(__file__).with_name("icon.png"))
