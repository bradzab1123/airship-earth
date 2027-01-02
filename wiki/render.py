"""Draws the inventory icon of every item from its model and textures, as the game does. build.py calls this.

Needs Pillow and numpy. The pictures are the work of Mojang and the mods' authors, so the wiki credits them.
"""
import json, math, os
from concurrent.futures import ProcessPoolExecutor
from functools import lru_cache
from io import BytesIO

import numpy as np
from PIL import Image

SIZE, FINE = 96, 4  # pixels across an icon, and how many times finer it's drawn before it's shrunk
FILES = {}
BLOCK_GUI = {"rotation": [30, 225, 0], "scale": [.625, .625, .625]}
DYES = dict(white=0xF9FFFE, orange=0xF9801D, magenta=0xC74EBD, light_blue=0x3AB3DA, yellow=0xFED83D, lime=0x80C71F, pink=0xF38BAA, gray=0x474F52,
            light_gray=0x9D9D97, cyan=0x169C9C, purple=0x8932B8, blue=0x3C44AA, brown=0x835432, green=0x5E7C16, red=0xB02E26, black=0x1D1D21)
# Colours the game's code puts on grey textures: {item: {tint index: colour}}
TINTS = {
    **dict.fromkeys(["grass_block", "short_grass", "fern", "tall_grass", "large_fern"], {0: 0x7CBD6B}),
    **dict.fromkeys(["oak_leaves", "jungle_leaves", "acacia_leaves", "dark_oak_leaves", "vine"], {0: 0x48B518}),
    "spruce_leaves": {0: 0x619961}, "birch_leaves": {0: 0x80A755}, "mangrove_leaves": {0: 0x92C648}, "lily_pad": {0: 0x71C35C},
    **dict.fromkeys(["leather_helmet", "leather_chestplate", "leather_leggings", "leather_boots", "leather_horse_armor"], {0: 0xA06540}),
    **dict.fromkeys(["potion", "splash_potion", "lingering_potion", "tipped_arrow"], {0: 0x385DC6}),
    "firework_star": {1: 0x8A8A8A}, "filled_map": {1: 0x46402E},
}


# Parts that the mod's code adds to an item's model.
EXTRA = {"create:wrench": ["gear"], "create:potato_cannon": ["cog"], "create:extendo_grip": ["cog"]}


def full(i):
    return i if ":" in i else "minecraft:" + i


def rgb(n):
    return np.array([n >> 16 & 255, n >> 8 & 255, n & 255]) / 255


@lru_cache(None)
def texture(name):
    """A texture's pixels, or the first frame if it moves."""
    ns, path = full(name).split(":", 1)
    f = f"assets/{ns}/textures/{path}.png"
    if f not in FILES:
        return None
    t = np.asarray(Image.open(BytesIO(FILES[f])).convert("RGBA")).astype(np.float32) / 255
    moves = json.loads(FILES.get(f + ".mcmeta", b"{}")).get("animation")
    if moves is not None:
        h, w = t.shape[:2]
        fw, fh = moves.get("width", min(w, h)), moves.get("height", min(w, h))
        first = (moves.get("frames") or [0])[0]
        first = first["index"] if isinstance(first, dict) else first
        y, x = first // (w // fw) * fh, first % (w // fw) * fw
        t = t[y:y + fh, x:x + fw]
    return t


# ---- matrices, 4x4, in sixteenths of a block ----

def move(x, y, z):
    m = np.eye(4)
    m[:3, 3] = x, y, z
    return m


def grow(x, y, z):
    return np.diag([x, y, z, 1.0])


def turn(axis, degrees):
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    a, b = {"x": (1, 2), "y": (2, 0), "z": (0, 1)}[axis]
    m = np.eye(4)
    m[a, a] = m[b, b] = c
    m[a, b], m[b, a] = -s, s
    return m


# ---- models. A face is (corners, uv from 0 to 1, texture, colour) ----

CORNERS = {  # which of (from, to) each corner takes on x, y, z
    "down": [(0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1)], "up": [(0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)],
    "north": [(1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)], "south": [(0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)],
    "west": [(0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)], "east": [(1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)],
}


def side(a, b, name, uv, spin, tex, colour, m=None):
    pts = np.array([[(a, b)[p[i]][i] for i in range(3)] + [1] for p in CORNERS[name]], float)
    if m is not None:
        pts = pts @ m.T
    u0, v0, u1, v1 = uv
    at = [(i + spin // 90) % 4 for i in range(4)]
    return pts[:, :3], np.array([[u0 if k < 2 else u1, v0 if k in (0, 3) else v1] for k in at], float), tex, colour


def read_model(ref):
    """The model with everything it inherits, or None."""
    out = {"textures": {}, "display": {}}
    while True:
        ns, path = full(ref).split(":", 1)
        if path in ("builtin/generated", "builtin/entity"):
            out.setdefault("kind", path[8:])
            return out
        body = FILES.get(f"assets/{ns}/models/{path}.json")
        if body is None:
            return None
        ref = inherit(out, json.loads(body))
        if not ref:
            return out


def inherit(out, m):
    for k, v in m.get("textures", {}).items():
        out["textures"].setdefault(k, v if isinstance(v, str) else v.get("sprite", ""))
    for k, v in m.get("display", {}).items():
        out["display"].setdefault(k, v)
    if "elements" in m or "loader" in m:
        if "kind" not in out:
            out["kind"], out["body"] = m.get("loader", "elements"), m
    if "gui_light" in m:
        out.setdefault("light", m["gui_light"])
    return m.get("parent")


def find(textures, name):
    for _ in range(20):
        if not name or not name.startswith("#"):
            return texture(name) if name else None
        name = textures.get(name[1:])


def faces_of(model, tints):
    kind, tex, out = model.get("kind"), model["textures"], []
    if kind == "generated":
        for i in range(8):
            t = find(tex, f"#layer{i}") if f"layer{i}" in tex else None
            if t is not None:
                out.append(side((0, 0, 7.5), (16, 16, 8.5 + i * .01), "south", (0, 0, 1, 1), 0, t, tints.get(i)))
    elif kind == "elements":
        for e in model["body"]["elements"]:
            a, b, m, r = e["from"], e["to"], None, e.get("rotation")
            if r:
                k = 1 / math.cos(math.radians(r["angle"])) if r.get("rescale") else 1
                m = move(*r["origin"]) @ turn(r["axis"], r["angle"]) @ grow(*[1 if x == r["axis"] else k for x in "xyz"]) @ move(*[-n for n in r["origin"]])
            (x0, y0, z0), (x1, y1, z1) = a, b
            auto = {"down": (x0, 16 - z1, x1, 16 - z0), "up": (x0, z0, x1, z1), "north": (16 - x1, 16 - y1, 16 - x0, 16 - y0), "south": (x0, 16 - y1, x1, 16 - y0),
                    "west": (z0, 16 - y1, z1, 16 - y0), "east": (16 - z1, 16 - y1, 16 - z0, 16 - y0)}
            for name, f in e.get("faces", {}).items():
                t = find(tex, f["texture"] if f["texture"].startswith("#") or ":" in f["texture"] or "/" in f["texture"] else "#" + f["texture"])
                if t is not None:
                    out.append(side(a, b, name, [n / 16 for n in f.get("uv", auto[name])], f.get("rotation", 0), t, tints.get(f.get("tintindex", -1)), m))
    elif kind == "neoforge:obj":
        out = obj_faces(model)
    elif kind == "neoforge:composite":
        for child in model["body"]["children"].values():
            part = {"textures": dict(tex), "display": {}}
            part["textures"] = {**tex, **{k: v for k, v in child.get("textures", {}).items()}}
            up = inherit(part, {**child, "textures": {}})
            if up and "kind" not in part:
                base = read_model(up)
                if base:
                    part = {**base, "textures": {**base["textures"], **part["textures"]}}
            faces = faces_of(part, tints)
            if child.get("render_type") == "minecraft:solid":  # draws see-through pixels as solid ones
                faces = [(p, uv, np.dstack([t[..., :3], np.ones(t.shape[:2], np.float32)]), c) for p, uv, t, c in faces]
            out += faces
    elif kind == "aerowarptics:connected":  # one on its own, joined to nothing
        t = find(tex, "#particle")
        out = [side((0, 0, 0), (16, 16, 16), n, (0, 0, 1, 1), 0, t, None) for n in CORNERS]
    return out


def asset(ref):
    ns, path = full(ref).split(":", 1)
    return FILES[f"assets/{ns}/{path}"].decode("utf-8")


def obj_faces(model):
    ref, flip = model["body"]["model"], model["body"].get("flip_v")
    points, uvs, out, paints, now = [], [], [], {}, None
    for line in asset(ref).splitlines():
        k, *v = line.split() or [""]
        if k == "mtllib":
            lib = v[0] if ":" in v[0] else ref.rsplit("/", 1)[0] + "/" + v[0]
            for l in asset(lib).splitlines():
                n, *w = l.split() or [""]
                if n == "newmtl":
                    now = paints[w[0]] = {}
                elif n == "map_Kd":
                    now["t"] = find(model["textures"], w[-1])
        elif k == "usemtl":
            now = paints.get(v[0], {})
        elif k == "v":
            points.append([float(n) * 16 for n in v[:3]])
        elif k == "vt":
            uvs.append([float(v[0]), 1 - float(v[1]) if flip else float(v[1])])
        elif k == "f" and now and now.get("t") is not None:
            c = [[int(n) if n else 0 for n in p.split("/")] for p in v]
            pick = lambda l, n: l[n - 1 if n > 0 else n]
            pts, uv = np.array([pick(points, p[0]) for p in c]), np.array([pick(uvs, p[1]) for p in c])
            for i in range(1, len(c) - 1):
                out.append((pts[[0, i, i + 1]], uv[[0, i, i + 1]], now["t"], None))
    return out


def geo_faces(ns, name):
    """A GeckoLib model, which AeroWarptics uses for its bigger machines."""
    shape = "rift_drive" if name.startswith("rift_drive") else name
    g = json.loads(asset(f"{ns}:geo/{shape}.geo.json"))["minecraft:geometry"][0]
    t = texture(f"{ns}:block/{name}")
    if t is None:
        t = texture(f"{ns}:block/{shape}")
    w, h = g["description"]["texture_width"], g["description"]["texture_height"]
    bones, out = {b["name"]: b for b in g["bones"]}, []

    def spin(pivot, r):
        x, y, z = pivot
        return move(-x, y, z) @ turn("z", r[2]) @ turn("y", -r[1]) @ turn("x", -r[0]) @ move(x, -y, -z)

    def place(b):
        m = spin(b.get("pivot", [0, 0, 0]), b.get("rotation", [0, 0, 0]))
        return place(bones[b["parent"]]) @ m if b.get("parent") in bones else m

    for b in g["bones"]:
        for c in b.get("cubes", []):
            (x, y, z), (sx, sy, sz), k, uv = c["origin"], c["size"], c.get("inflate", 0), c["uv"]
            m = move(8, 0, 8) @ place(b) @ spin(c.get("pivot", [0, 0, 0]), c.get("rotation", [0, 0, 0]))
            lo, hi = (-x - sx - k, y - k, z - k), (-x + k, y + sy + k, z + sz + k)
            if isinstance(uv, list):
                u, v = uv
                uv = {"east": (u, v + sz, sz, sy), "north": (u + sz, v + sz, sx, sy), "west": (u + sz + sx, v + sz, sz, sy), "south": (u + 2 * sz + sx, v + sz, sx, sy),
                      "up": (u + sz, v, sx, sz), "down": (u + sz + sx, v, sx, sz)}
            else:
                uv = {n: (*f["uv"], *f["uv_size"]) for n, f in uv.items()}
            for n, (u, v, du, dv) in uv.items():
                if du and dv:
                    out.append(side(lo, hi, n, (u / w, v / h, (u + du) / w, (v + dv) / h), 180 if n in ("up", "down") else 0, t, None, m))
    return out


def cuboid(t, size, u, v, x, y, z, w, h, d, m, colour=None, fat=0, mirror=False, only=None):
    """A box from the game's code, with its texture folded around it."""
    x0, y0, z0, x1, y1, z1 = x - fat, y - fat, z - fat, x + w + fat, y + h + fat, z + d + fat
    if mirror:
        x0, x1 = x1, x0
    p = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    a, b, c, e, f, g, r0, r1, r2 = u, u + d, u + d + w, u + d + 2 * w, u + 2 * d + w, u + 2 * d + 2 * w, v, v + d, v + d + h
    out = []
    for name, ids, (ua, va, ub, vb) in [("down", (5, 4, 0, 1), (b, r0, c, r1)), ("up", (2, 3, 7, 6), (c, r1, e, r0)), ("west", (0, 4, 7, 3), (a, r1, b, r2)),
                                        ("north", (1, 0, 3, 2), (b, r1, c, r2)), ("east", (5, 1, 2, 6), (c, r1, f, r2)), ("south", (4, 5, 6, 7), (f, r1, g, r2))]:
        if only and name != only:
            continue
        pts = (np.array([(*p[i], 1) for i in ids], float) @ m.T)[:, :3]
        uv = np.array([(ub, va), (ua, va), (ua, vb), (ub, vb)], float) / size
        out.append((pts[::-1], uv[::-1], t, colour) if mirror else (pts, uv, t, colour))
    return out


def coded_faces(name):
    """Items whose shape is in the game's code and not in a model file."""
    e = lambda n: texture("entity/" + n)
    colour = next((c for c in sorted(DYES, key=len, reverse=True) if name.startswith(c + "_")), None)
    if name in ("chest", "trapped_chest", "ender_chest"):
        t, s, m = e("chest/" + {"chest": "normal"}.get(name, name.split("_")[0])), (64, 64), np.eye(4)
        return cuboid(t, s, 0, 19, 1, 0, 1, 14, 10, 14, m) + cuboid(t, s, 0, 0, 1, 9, 1, 14, 5, 14, m) + cuboid(t, s, 0, 0, 7, 7, 15, 2, 4, 1, m)
    if name.endswith("shulker_box"):
        t, s, m = e("shulker/shulker" + (f"_{colour}" if colour else "")), (64, 64), move(8, 0, 8) @ grow(1, -1, -1)
        return cuboid(t, s, 0, 28, -8, -8, -8, 16, 8, 16, m) + cuboid(t, s, 0, 0, -8, -16, -8, 16, 12, 16, m)
    if name.endswith("_bed"):
        t, s, out = e("bed/" + colour), (64, 64), []
        for z, v, legs in [(0, 0, [(6, (0, 6, 0), 90), (18, (-16, 6, 0), 180)]), (-16, 22, [(0, (0, 6, -16), 0), (12, (-16, 6, -16), 270)])]:
            m = move(0, 9, z) @ turn("x", 90) @ move(8, 8, 8) @ turn("z", 180) @ move(-8, -8, -8)
            out += cuboid(t, s, 0, v, 0, 0, 0, 16, 16, 6, m)
            for lv, at, r in legs:
                out += cuboid(t, s, 50, lv, *at, 3, 3, 3, m @ turn("z", r) @ turn("x", 90))
        return out
    if name.endswith("_banner"):
        t, s, m = e("banner_base"), (64, 64), move(8, 8, 8) @ grow(2 / 3, -2 / 3, -2 / 3)
        flag = m @ move(0, -32, 0)
        return (cuboid(t, s, 44, 0, -1, -30, -1, 2, 42, 2, m) + cuboid(t, s, 0, 42, -10, -32, -1, 20, 2, 2, m)
                + cuboid(t, s, 0, 0, -10, 0, -2, 20, 40, 1, flag) + cuboid(e("banner/base"), s, 0, 0, -10, 0, -2, 20, 40, 1, flag, rgb(DYES[colour]), .01))
    if name == "shield":
        t, s, m = e("shield_base_nopattern"), (64, 64), grow(1, -1, -1)
        return cuboid(t, s, 0, 0, -6, -11, -2, 12, 22, 1, m) + cuboid(t, s, 26, 0, -1, -3, -1, 2, 6, 6, m)
    if name == "conduit":
        return cuboid(e("conduit/base"), (32, 16), 0, 0, -3, -3, -3, 6, 6, 6, move(8, 8, 8))
    if name == "decorated_pot":
        t, s, p, q = e("decorated_pot/decorated_pot_base"), (32, 32), e("decorated_pot/decorated_pot_side"), (16, 16)
        neck = move(0, 37, 16) @ turn("x", 180)
        out = cuboid(t, s, 0, 0, 4, 17, 4, 8, 3, 8, neck, fat=-.1) + cuboid(t, s, 0, 5, 5, 20, 5, 6, 1, 6, neck, fat=.2)
        out += cuboid(t, s, -14, 13, 0, 0, 0, 14, 0, 14, move(1, 16, 1), only="up")
        for m in [move(15, 16, 1) @ turn("z", 180), move(1, 16, 1) @ turn("z", 180) @ turn("y", -90), move(15, 16, 15) @ turn("z", 180) @ turn("y", 90), move(1, 16, 15) @ turn("x", 180)]:
            out += cuboid(p, q, 1, 0, 0, 0, 0, 14, 16, 0, m, only="north")
        return out
    if name.endswith(("_head", "_skull")):
        m = move(8, 0, 8) @ grow(-1, -1, 1) @ turn("y", 180)
        if name == "dragon_head":
            t, s, m = e("enderdragon/dragon"), (256, 256), m @ move(0, -7.99, 0) @ grow(.75, .75, .75)
            out = cuboid(t, s, 176, 44, -6, -1, -24, 12, 5, 16, m) + cuboid(t, s, 112, 30, -8, -8, -10, 16, 16, 16, m) + cuboid(t, s, 176, 65, -6, 4, -24, 12, 4, 16, m)
            for x in (-5, 3):
                out += cuboid(t, s, 0, 0, x, -12, -4, 2, 4, 6, m, mirror=x < 0) + cuboid(t, s, 112, 0, x, -3, -22, 2, 2, 4, m, mirror=x < 0)
            return out
        if name == "piglin_head":
            t, s = e("piglin/piglin"), (64, 64)
            out = cuboid(t, s, 0, 0, -5, -8, -4, 10, 8, 8, m) + cuboid(t, s, 31, 1, -2, -4, -5, 4, 4, 1, m) + cuboid(t, s, 2, 4, 2, -2, -5, 1, 2, 1, m) + cuboid(t, s, 2, 0, -3, -2, -5, 1, 2, 1, m)
            return (out + cuboid(t, s, 51, 6, 0, 0, -2, 1, 5, 4, m @ move(4.5, -6, 0) @ turn("z", -30)) + cuboid(t, s, 39, 6, -1, 0, -2, 1, 5, 4, m @ move(-4.5, -6, 0) @ turn("z", 30)))
        t = e({"player_head": "player/wide/steve", "creeper_head": "creeper/creeper", "zombie_head": "zombie/zombie", "skeleton_skull": "skeleton/skeleton", "wither_skeleton_skull": "skeleton/wither_skeleton"}[name])
        s = t.shape[1::-1]
        out = cuboid(t, s, 0, 0, -4, -8, -4, 8, 8, 8, m)
        return out + cuboid(t, s, 32, 0, -4, -8, -4, 8, 8, 8, m, fat=.25) if name in ("player_head", "zombie_head") else out
    return []


# ---- drawing ----

def draw(faces, gui, flat):
    """Faces to a picture, seen from the front with no perspective."""
    r, s, t = gui.get("rotation", [0, 0, 0]), gui.get("scale", [1, 1, 1]), gui.get("translation", [0, 0, 0])
    spin = turn("x", r[0]) @ turn("y", r[1]) @ turn("z", r[2])
    view = move(*t) @ spin @ grow(*s) @ move(-8, -8, -8)
    usual = (turn("x", 30) @ turn("y", 225))[:3, :3]  # a plain block: its top is brightest, then its left side
    light = usual @ np.array([0, 1, 0]) + .8 * usual @ np.array([1, 0, 0]) * np.sign(-(usual @ np.array([1, 0, 0]))[0]) + .6 * usual @ np.array([0, 0, 1]) * np.sign((usual @ np.array([0, 0, 1]))[0])
    seen = []
    for pts, uv, tex, colour in faces:
        p = np.c_[pts, np.ones(len(pts))] @ view.T
        n = np.cross(p[1, :3] - p[0, :3], p[2, :3] - p[1, :3])
        size = np.linalg.norm(n)
        if size < 1e-9 or n[2] <= 1e-6 * size:
            continue
        bright = 1 if flat else min(1, max(.45, float(n / size @ light)))
        for ids in ((0, 1, 2), (0, 2, 3))[:len(p) - 2]:
            seen.append((p[list(ids), :3], uv[list(ids)], tex, bright * (np.ones(3) if colour is None else colour)))
    if not seen:
        return None
    reach = max(8, max(np.abs(p[:, :2]).max() for p, *_ in seen))  # shrink what would stick out of its slot
    n = SIZE * FINE
    out, depth, glassy = np.zeros((n, n, 4), np.float32), np.full((n, n), -1e9, np.float32), []
    for p, uv, tex, tint in seen:
        x, y = (p[:, 0] / reach + 1) * n / 2, (1 - p[:, 1] / reach) * n / 2
        x0, x1, y0, y1 = max(0, int(x.min())), min(n, int(x.max()) + 2), max(0, int(y.min())), min(n, int(y.max()) + 2)
        area = (x[1] - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (y[1] - y[0])
        if abs(area) < 1e-9 or x0 >= x1 or y0 >= y1:
            continue
        X, Y = np.meshgrid(np.arange(x0, x1) + .5, np.arange(y0, y1) + .5)
        b = ((X - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (Y - y[0])) / area
        c = ((x[1] - x[0]) * (Y - y[0]) - (X - x[0]) * (y[1] - y[0])) / area
        a = 1 - b - c
        inside = (a >= -1e-6) & (b >= -1e-6) & (c >= -1e-6)
        h, w = tex.shape[:2]
        u = np.clip(((a * uv[0, 0] + b * uv[1, 0] + c * uv[2, 0]) % 1.0000001 * w).astype(int), 0, w - 1)
        v = np.clip(((a * uv[0, 1] + b * uv[1, 1] + c * uv[2, 1]) % 1.0000001 * h).astype(int), 0, h - 1)
        z = (a * p[0, 2] + b * p[1, 2] + c * p[2, 2]).astype(np.float32)
        px = tex[v, u]
        spot = np.s_[y0:y1, x0:x1]
        solid = inside & (px[..., 3] > .98) & (z > depth[spot] + 1e-4)
        out[spot][solid] = np.c_[px[solid][:, :3] * tint, np.ones(solid.sum())]
        depth[spot][solid] = z[solid]
        thin = inside & (px[..., 3] > .1) & (px[..., 3] <= .98)
        if thin.any():
            glassy.append((z[thin].mean(), spot, thin, z, px, tint))
    for _, spot, thin, z, px, tint in sorted(glassy, key=lambda g: g[0]):
        k = thin & (z > depth[spot] + 1e-4)
        al, under = px[k][:, 3:], out[spot][k]
        out[spot][k] = np.c_[px[k][:, :3] * tint * al + under[:, :3] * (1 - al), al + under[:, 3:] * (1 - al)]
    out = out.reshape(SIZE, FINE, SIZE, FINE, 4).mean((1, 3))  # colours are already multiplied by their alpha
    al = out[..., 3:]
    out[..., :3] = np.divide(out[..., :3], al, out=np.zeros_like(out[..., :3]), where=al > 0)
    return Image.fromarray((out.clip(0, 1) * 255 + .5).astype(np.uint8), "RGBA")


def icon(item):
    """The picture of an item as a webp file, or None if it has none."""
    ns, name = full(item).split(":")
    model = read_model(f"{ns}:item/{name}")
    if not model:
        return None
    kind = model.get("kind")
    if kind == "entity":
        faces = coded_faces(name) if ns == "minecraft" else geo_faces(ns, name)
    else:
        faces = faces_of(model, {k: rgb(v) for k, v in TINTS.get(name, {}).items()} if ns == "minecraft" else {})
    for part in EXTRA.get(item, []):
        faces += faces_of(read_model(f"{ns}:item/{name}/{part}"), {})
    picture = draw(faces, model["display"].get("gui", {}), kind == "generated" or model.get("light") == "front")
    if picture is None:
        return None
    body = BytesIO()
    picture.save(body, "WEBP", **({"lossless": True} if kind == "generated" else {"quality": 90}), method=4)
    return body.getvalue()


def start(files):
    FILES.update(files)


def one(item):
    try:
        return item, icon(item), None
    except Exception as e:
        return item, None, f"{type(e).__name__}: {e}"


def render(files, items):
    """{item: webp bytes} for every item that could be drawn, and {item: why not} for the rest."""
    with ProcessPoolExecutor(max(1, min(8, (os.cpu_count() or 2) // 2)), initializer=start, initargs=(files,)) as pool:
        done = list(pool.map(one, items, chunksize=16))
    return {i: b for i, b, _ in done if b}, {i: why or "no picture" for i, b, why in done if not b}
