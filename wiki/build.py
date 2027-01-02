"""Build the wiki into site/wiki/.

    python wiki/build.py          read the recipes from the installed pack, then write every page
    python wiki/build.py --pages  only rewrite the guides. Doesn't need the pack

The recipes come from the mods in the CurseForge profile, with Earth Warp Bridge's own taken from this repository.
Set INSTANCE to use another profile. render.py draws the icons from the mods' own models and textures, which needs
Pillow and numpy. That art belongs to its authors: see DRAWN below if one of them wants it gone. Descriptions aren't copied.

Guides are in wiki/guides. In them:
    [[create:shaft]] or [[create:shaft|shafts]]   link to an item
    {{make create:shaft}}                         show how an item is made
    {{recipe create:mixing/brass_ingot}}          show one exact recipe
The build stops if any of these doesn't exist.
"""
import html, io, json, os, re, struct, sys, zipfile, zlib
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
OUT = ROOT / "site/wiki"
HOMES = [Path.home() / "curseforge/minecraft", Path.home() / "Documents/curseforge/minecraft"]  # Windows, Mac
CF = Path(os.environ.get("CURSEFORGE_MC") or next((p for p in HOMES if p.exists()), HOMES[0]))
INSTANCE = Path(os.environ.get("INSTANCE") or CF / "Instances/Airship Earth")
PACK = json.loads((ROOT / "modpack/pack.json").read_text(encoding="utf-8"))

WANTED = re.compile(r"data/[^/]+/(recipe|tags/item|tags/block|loot_table)/.+\.json$|assets/[^/]+/(lang/en_us|models/.+)\.json$|assets/[^/]+/(models/.+\.(obj|mtl)|geo/.+\.json|textures/.+\.png(\.mcmeta)?)$")
# Mods whose art must not be shown, such as {"create"}. Their items get our own simple drawings from icons.js instead.
DRAWN = set()
WEIGHTS = {"weightless": 0, "super_light": .25, "light": .5, "normal": 1, "heavy": 2, "super_heavy": 4}
# Operator tools, and Create's metals for other mods. Nobody can get these in this pack.
HIDDEN = re.compile(r".*(_spawn_egg|_placeable|command_block|command_block_minecart)|minecraft:(air|barrier|debug_stick|jigsaw|knowledge_book|light|structure_block|structure_void)"
                    r"|create:(crushed_raw_(aluminum|lead|nickel|osmium|platinum|quicksilver|silver|tin|uranium)|handheld_worldshaper|shopping_list|crafter_slot_cover)"
                    r"|create:(creative_.+|chromatic_compound|refined_radiance|shadow_steel)|simulated:creative_physics_staff|aerowarptics:(rift_drive_creative|rift_fissure)")
# Made inside the game's code, so their files hold no ingredients.
SPECIAL = {
    "crafting_special_armordye": ("leather_chestplate", "Leather armour + any dyes. Mixes the colours."),
    "crafting_special_bannerduplicate": ("white_banner", "A patterned banner + a blank banner of the same colour. Copies the pattern."),
    "crafting_special_bookcloning": ("written_book", "A written book + 1 to 8 books and quills. Copies it."),
    "crafting_special_firework_rocket": ("firework_rocket", "1 paper + 1 to 3 gunpowder + any firework stars. Makes 3. More gunpowder flies longer."),
    "crafting_special_firework_star": ("firework_star", "1 gunpowder + 1 to 8 dyes. Optional: a shape item (fire charge, feather, gold nugget or a mob head), a diamond for a trail, glowstone dust to twinkle."),
    "crafting_special_firework_star_fade": ("firework_star", "A firework star + dyes. Sets the colour it fades to."),
    "crafting_special_mapcloning": ("filled_map", "A filled map + 1 to 8 empty maps. Copies it."),
    "crafting_special_mapextending": ("filled_map", "A filled map surrounded by 8 paper. Zooms it out one step."),
    "crafting_special_repairitem": (None, ""),
    "crafting_special_shielddecoration": ("shield", "A shield + a banner. Puts the pattern on the shield."),
    "crafting_special_shulkerboxcoloring": ("shulker_box", "A shulker box + a dye. Keeps what is inside."),
    "crafting_special_suspiciousstew": ("suspicious_stew", "A red mushroom + a brown mushroom + a bowl + any small flower. The flower decides the effect."),
    "crafting_special_tippedarrow": ("tipped_arrow", "8 arrows around a lingering potion. Makes 8."),
    "crafting_decorated_pot": ("decorated_pot", "4 bricks or pottery sherds in a diamond shape. Each one becomes a side."),
    "item_copying": ("create:schedule", "A written clipboard, schedule or similar Create item + blank ones of the same kind. Copies it."),
    "toolbox_dyeing": ("create:brown_toolbox", "A toolbox + a dye. Keeps what is inside."),
    "portable_engine_dyeing": ("simulated:red_portable_engine", "A portable engine + a dye. Recolours it."),
}


def short(i):
    return i.removeprefix("minecraft:")


def full(i):
    return i if ":" in i else "minecraft:" + i


# ---- reading the game ----

def read_game():
    """Every file the wiki needs, as {path: [contents, oldest first]}. A later mod's copy wins."""
    files, mods = defaultdict(list), ["minecraft", "neoforge"]

    def walk(body):
        z = zipfile.ZipFile(io.BytesIO(body))
        for n in z.namelist():
            if WANTED.match(n):
                files[n].append(z.read(n))
            elif n == "META-INF/neoforge.mods.toml":
                mods.extend(re.findall(r'^\s*modId\s*=\s*"(\w+)"', z.read(n).decode("utf-8"), re.M))
            elif n.endswith(".jar"):
                walk(z.read(n))

    v = PACK["minecraft"]
    walk((CF / f"Install/versions/{v}/{v}.jar").read_bytes())
    for p in (CF / f"Install/libraries/net/neoforged/neoforge/{PACK['neoforge']}").glob("*universal.jar"):
        walk(p.read_bytes())
    for p in sorted((INSTANCE / "mods").glob("*.jar")):
        if not p.name.startswith("earth-warp-bridge"):
            walk(p.read_bytes())
    bridge = ROOT / "earth-warp-bridge/resources"
    ours = set()
    for p in sorted(bridge.rglob("*.json")):
        n = p.relative_to(bridge).as_posix()
        if WANTED.match(n):
            files[n].append(p.read_bytes())
            if "/recipe/" in n:
                ours.add(n)
    return files, set(mods), ours


def average(png):
    """The average colour of a texture's solid pixels, such as "888888". Animations count their first frame only."""
    at, parts = 8, defaultdict(bytes)
    while at < len(png):
        size, kind = struct.unpack(">I4s", png[at:at + 8])
        parts[kind] += png[at + 8:at + 8 + size]
        at += size + 12
    w, h, depth, kind, _, _, interlaced = struct.unpack(">IIBBBBB", parts[b"IHDR"])
    if interlaced:
        return None
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[kind]
    raw, step, stride = zlib.decompress(parts[b"IDAT"]), max(1, channels * depth // 8), (w * channels * depth + 7) // 8
    last, total, count = bytearray(stride), [0, 0, 0], 0
    for y in range(min(h, w)):
        how, row = raw[y * (stride + 1)], bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            a, b, c = row[i - step] if i >= step else 0, last[i], last[i - step] if i >= step else 0
            if how == 4:
                p = a + b - c
                a = min((abs(p - a), 0, a), (abs(p - b), 1, b), (abs(p - c), 2, c))[2]
            row[i] = (row[i] + (0, a, b, (a + b) // 2, a)[how]) & 255
        last = row
        for x in range(w):
            if depth < 8:
                v = row[x * depth // 8] >> (8 - depth - x * depth % 8) & ((1 << depth) - 1)
                v = [v if kind == 3 else v * 255 // ((1 << depth) - 1)]
            else:
                b = depth // 8
                v = row[x * channels * b:(x + 1) * channels * b:b]  # the high byte is enough
            if kind == 3:
                alpha = parts[b"tRNS"][v[0]] if v[0] < len(parts[b"tRNS"]) else 255
                v = parts[b"PLTE"][v[0] * 3:v[0] * 3 + 3]
            else:
                alpha = v[-1] if kind in (4, 6) else 255
                v = [v[0]] * 3 if kind in (0, 4) else v[:3]
            if alpha > 100:
                total, count = [t + n for t, n in zip(total, v)], count + 1
    return "".join(f"{t // count:02x}" for t in total) if count else None


class Game:
    def __init__(self):
        self.files, self.mods, self.ours = read_game()
        self.lang = {}
        for n, v in self.files.items():
            if "/lang/" in n:
                for body in v:
                    self.lang.update({k: s for k, s in json.loads(body).items() if isinstance(s, str)})
        self.items = {}
        for n in self.files:
            m = re.match(r"assets/([^/]+)/models/item/([^/]+)\.json$", n)
            if m:
                name = self.lang.get(f"item.{m[1]}.{m[2]}") or self.lang.get(f"block.{m[1]}.{m[2]}")
                if name and not HIDDEN.fullmatch(f"{m[1]}:{m[2]}"):
                    self.items[f"{m[1]}:{m[2]}"] = name
        self.tags = {}

    def colours(self):
        """{item: "side top"}, the average colours of its texture. Just "side" if they match."""
        seen, out = {}, {}

        def colour(textures, names):
            for n in names:
                t = textures.get(n)
                while t and t.startswith("#"):
                    t = textures.get(t[1:])
                if t:
                    ns, p = full(t).split(":", 1)
                    f = f"assets/{ns}/textures/{p}.png"
                    if f not in seen:
                        seen[f] = average(self.files[f][-1]) if f in self.files else None
                    if seen[f]:
                        return seen[f]

        for i in self.items:
            ns, path, textures = *i.split(":"), {}
            path = "item/" + path
            while f := self.files.get(f"assets/{ns}/models/{path}.json"):
                m = json.loads(f[-1])
                for k, v in m.get("textures", {}).items():
                    textures.setdefault(k, v if isinstance(v, str) else v.get("sprite", ""))
                if "parent" not in m:
                    break
                ns, path = full(m["parent"]).split(":", 1)
            side = colour(textures, ("all", "side", "front", "texture", "wall", "0", "1", "2", "layer0", "particle"))
            top = colour(textures, ("top", "end", "up")) or side
            if side or top:
                out[short(i)] = top if side in (None, top) else f"{side} {top}"
        return out

    def tag(self, kind, t, seen=()):
        """The members of a tag, in order."""
        key = (kind, t)
        if key in self.tags:
            return self.tags[key]
        ns, path = t.split(":")
        out = {}
        for body in self.files.get(f"data/{ns}/tags/{kind}/{path}.json", []):
            d = json.loads(body)
            if d.get("replace"):
                out = {}
            for v in d.get("values", []):
                v = v if isinstance(v, str) else v["id"]
                if v.startswith("#"):
                    if v not in seen:
                        out.update(dict.fromkeys(self.tag(kind, v[1:], (*seen, "#" + t))))
                else:
                    out[full(v)] = None
            for v in d.get("remove", []):
                v = v if isinstance(v, str) else v["id"]
                for x in self.tag(kind, v[1:]) if v.startswith("#") else [full(v)]:
                    out.pop(x, None)
        out = [x for x in out if x in self.items]
        if not seen:
            self.tags[key] = out
        return out

    def allowed(self, c):
        t = c["type"].split(":")[1]
        if t == "mod_loaded":
            return c["modid"] in self.mods
        if t == "not":
            return not self.allowed(c["value"])
        if t == "tag_empty":
            return not self.tag("item", c["tag"])
        raise SystemExit(f"Unknown recipe condition: {c}")

    def name(self, i):
        i = full(i)
        ns, p = i.split(":")
        return self.items.get(i) or self.lang.get(f"fluid.{ns}.{p}") or self.lang.get(f"fluid_type.{ns}.{p}") \
            or self.lang.get(f"block.{ns}.{p}") or p.replace("_", " ").title()


# ---- recipes ----

class Recipes:
    """A slot is "item", "a|b|c" for a choice, "#tag", or "~250 fluid" for a fluid in mB."""

    def __init__(self, game):
        self.g, self.used_tags, self.fluids, self.all = game, {}, {}, []
        skipped = 0
        for n in sorted(game.files):
            m = re.match(r"data/([^/]+)/recipe/(.+)\.json$", n)
            if not m:
                continue
            r = json.loads(game.files[n][-1])
            if not all(game.allowed(c) for c in r.get("neoforge:conditions", [])):
                skipped += 1
                continue
            out = self.convert(f"{m[1]}:{m[2]}", r)
            if out is None:
                skipped += 1
                continue
            out = {k: v for k, v in out.items() if v not in (None, [], "")}
            if n in game.ours:
                out["ours"] = 1
            self.all.append(out)
        print(f"{len(self.all)} recipes, {skipped} left out (for mods that aren't in the pack)")

    def members(self, x):
        if isinstance(x, list):
            return [i for y in x for i in self.members(y)]
        if "item" in x:
            return [x["item"]] if x["item"] in self.g.items else []
        if "tag" in x:
            kind = "block" if x.get("type") == "neoforge:block_tag" else "item"
            return self.g.tag(kind, x["tag"])
        if x["type"] == "neoforge:compound":
            return self.members(x["ingredients"])
        if x["type"] == "neoforge:difference":
            less = set(self.members(x["subtracted"]))
            return [i for i in self.members(x["base"]) if i not in less]
        raise SystemExit(f"Unknown ingredient: {x}")

    def slot(self, x):
        if isinstance(x, dict) and "amount" in x:
            f = x.get("fluid") or x.get("fluids") or x.get("tag")
            f = f[0] if isinstance(f, list) else f
            potion = x.get("components", {}).get("minecraft:potion_contents", {})
            potion = potion if isinstance(potion, str) else potion.get("potion", "")
            key = short(f) + ("/" + short(potion) if potion else "")
            plain = f.split(":")[1].split("/")[-1]
            self.fluids[key] = self.g.lang.get("item.minecraft.potion.effect." + short(potion)) if potion else \
                plain.replace("_", " ").capitalize() if x.get("tag") else self.g.name(f)
            return f"~{x['amount']} {key}"
        if isinstance(x, dict) and "tag" in x and x.get("type") != "neoforge:block_tag":
            m = self.g.tag("item", x["tag"])
            if len(m) > 1:
                self.used_tags[x["tag"]] = m
                return "#" + x["tag"]
        m = list(dict.fromkeys(short(i) for i in self.members(x)))
        return "|".join(m) or None

    def result(self, x):
        if isinstance(x, str):
            x = {"id": x}
        if "amount" in x:
            self.fluids[short(x["id"])] = self.g.name(x["id"])
            return [f"~{x['amount']} {short(x['id'])}"]
        if x["id"] not in self.g.items:
            return None
        out = [short(x["id"]), x.get("count", 1)]
        return out + [x["chance"]] if x.get("chance", 1) != 1 else out

    def convert(self, rid, r):
        t = short(r["type"])
        out = {"i": short(rid), "t": t}
        bare = t.split(":")[-1]
        if bare in SPECIAL:
            item, text = SPECIAL[bare]
            return item and {**out, "t": "special", "note": text, "out": [[item, 1]]}
        if t == "smithing_trim":
            return {**out, "in": [self.slot(r[k]) for k in ("template", "base", "addition")], "note": "Adds the trim. The armour keeps its enchantments."}
        results = r.get("results") or [r["result"]]
        done = [self.result(x) for x in results]
        if not any(done):
            return None
        out["out"] = [d for d in done if d]
        if "pattern" in r:
            key = {k: self.slot(v) for k, v in r["key"].items()}
            if None in key.values():
                return None
            wide = max(map(len, r["pattern"]))
            out["w"] = wide
            out["in"] = [key[c] if c != " " else "" for row in r["pattern"] for c in row.ljust(wide)]
            return out
        if t == "smithing_transform":
            out["in"] = [self.slot(r[k]) for k in ("template", "base", "addition")]
            return out
        if bare == "sequenced_assembly":
            total = sum(x.get("chance", 1) for x in results)
            out["out"] = [[d[0], d[1], round(x.get("chance", 1) / total, 4)] if total > 1 else d[:2] for d, x in zip(done, results) if d]
            out["in"] = [self.slot(r["ingredient"])]
            out["loops"] = r.get("loops", 5)
            out["steps"] = [[short(s["type"]), *[self.slot(x) for x in s["ingredients"][1:]]] for s in r["sequence"]]
            return out
        ing = r.get("ingredients", r.get("ingredient"))
        ing = ing if isinstance(ing, list) else [ing]
        out["in"] = [self.slot(x) for x in ing]
        if None in out["in"]:
            return None
        out["heat"] = r.get("heat_requirement")
        if r.get("keep_held_item"):
            out["keep"] = 1
        ticks = r.get("cookingtime")
        out["s"] = ticks / 20 if ticks else None
        out["xp"] = r.get("experience")
        return out


# ---- where else things come from ----

def loot(g):
    """{item: [[how, where], ...]}. Skips blocks that just drop themselves."""
    found, itself = defaultdict(list), set()
    kinds = {"entities": "mob", "chests": "chest", "archaeology": "brush", "gameplay": "play", "shearing": "shear"}

    def walk(x, silk, hit):
        if isinstance(x, list):
            for y in x:
                walk(y, silk, hit)
        elif isinstance(x, dict):
            silk = silk or "silk_touch" in json.dumps(x.get("conditions", "")) and "inverted" not in json.dumps(x.get("conditions", ""))
            t = x.get("type", "")
            if t == "minecraft:item" and "name" in x:
                hit(x["name"], silk)
            elif t == "minecraft:tag" and "name" in x:
                for i in g.tag("item", x["name"]):
                    hit(i, silk)
            for k in ("pools", "entries", "children"):
                walk(x.get(k, []), silk, hit)

    for n in sorted(g.files):
        m = re.match(r"data/([^/]+)/loot_table/([^/]+)/(.+)\.json$", n)
        if not m:
            continue
        ns, kind, path = m.groups()
        if kind == "blocks":
            src = f"{ns}:{path}"
            label = short(src) if src in g.items else "=" + g.lang.get(f"block.{ns}.{path}", "")  # crops have no item of their own
            if label == "=":
                continue

            def hit(i, silk):
                if i == src:
                    itself.add(i)
                elif i in g.items and ["mine", label] not in found[i]:
                    found[i].append(["mine", label])
        elif kind in kinds:
            first, _, last = path.partition("/")
            if kind == "entities":
                label = g.lang.get(f"entity.{ns}.{first}")
            else:  # "village/village_tannery" says village twice, "trial_chambers/corridor" needs both halves
                label = (last if first in last else f"{first}: {last.replace('/', ', ')}" if last else first).replace("_", " ").capitalize()
            if not label:
                continue

            def hit(i, silk):
                if i in g.items and [kinds[kind], label] not in found[i]:
                    found[i].append([kinds[kind], label])
        else:
            continue
        for body in g.files[n][-1:]:
            walk(json.loads(body), False, hit)
    return found, itself


def draw_icons(g):
    """Write icons/<mod>/<item>.webp for every item, and return the items that are left to icons.js."""
    import render
    icons, failed = render.render({n: v[-1] for n, v in g.files.items() if n.startswith("assets/")}, [i for i in g.items if i.split(":")[0] not in DRAWN])
    for i, why in failed.items():
        print(f"no icon for {i}: {why}")
    keep = set()
    for i, body in icons.items():
        p = OUT / "icons" / (i.replace(":", "/") + ".webp")
        p.parent.mkdir(parents=True, exist_ok=True)
        if not p.exists() or p.read_bytes() != body:
            p.write_bytes(body)
        keep.add(p)
    for p in (OUT / "icons").rglob("*.webp"):
        if p not in keep:
            p.unlink()
    print(f"{len(icons)} icons, {sum(map(len, icons.values())) // 1024} KB")
    return sorted(short(i) for i in g.items if i not in icons)


def build_data():
    g = Game()
    rec = Recipes(g)
    found, itself = loot(g)
    weight = {}
    for t, w in WEIGHTS.items():  # lightest first, so the heaviest would win; the envelope's tag outranks the rest
        for i in g.tag("block", "sable:" + t):
            if t == "super_light" or weight.get(i) != .25:
                weight[i] = w
    fragile = set(g.tag("block", "sable:fragile"))
    notes = json.loads((HERE / "notes.json").read_text(encoding="utf-8"))
    for i in notes:
        if full(i) not in g.items:
            raise SystemExit(f"notes.json: no item {i}")

    def tag_name(t):
        ns, p = t.split(":")
        name = g.lang.get(f"tag.item.{ns}.{p.replace('/', '.')}") or " ".join(reversed(p.replace("_", " ").split("/")))
        return "Any " + name.lower()

    data = {
        "pack": PACK["version"],
        "items": {short(i): [n] + ([weight[i], 1] if i in fragile and i in weight else [None, 1] if i in fragile else [weight[i]] if i in weight else [])
                  for i, n in sorted(g.items.items())},
        "tags": {t: [tag_name(t), [short(i) for i in m]] for t, m in sorted(rec.used_tags.items())},
        "fluids": rec.fluids,
        "found": {short(i): v for i, v in sorted(found.items()) if v},
        "colours": g.colours(),
        "self": sorted(short(i) for i in itself),
        "notes": notes,
        "recipes": rec.all,
    }
    OUT.mkdir(parents=True, exist_ok=True)
    data["drawn"] = draw_icons(g)
    (OUT / "data.json").write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8", newline="\n")
    print(f"{len(data['items'])} items, {len(data['tags'])} tags, {(OUT / 'data.json').stat().st_size // 1024} KB")
    return data


# ---- pages ----

def slot_name(d, s):
    if s.startswith("~"):
        n, f = s[1:].split(" ")
        return f"{n} mB {d['fluids'][f]}"
    if s.startswith("#"):
        return d["tags"][s[1:]][0]
    return " or ".join(d["items"][x][0] for x in s.split("|")[:3])


def words(d, r):
    """A recipe as a sentence, for readers and search engines without scripts."""
    count = defaultdict(int)
    for s in r.get("in", []):
        if s:
            count[slot_name(d, s)] += 1
    made = d["items"][r["out"][0][0]][0] if not r["out"][0][0].startswith("~") else slot_name(d, r["out"][0][0])
    return f"{made}: " + (", ".join(f"{n} {s}" for s, n in count.items()) or r.get("note", ""))


RANK = ["crafting_shaped", "crafting_shapeless", "create:mechanical_crafting", "create:sequenced_assembly", "create:mixing", "create:compacting", "create:pressing"]


def first_recipe(d, item):
    made = [r for r in d["recipes"] if r.get("out") and r["out"][0][0] == item]
    made.sort(key=lambda r: (RANK.index(r["t"]) if r["t"] in RANK else 99, len(r["i"])))
    return made[0] if made else None


def fill(d, text, where):
    ids = {r["i"]: r for r in d["recipes"]}

    def item(m):
        i, _, label = m[1].partition("|")
        if i not in d["items"]:
            raise SystemExit(f"{where}: no item {i}")
        return f'<a href="item.html#{i}">{label or html.escape(d["items"][i][0])}</a>'

    def recipe(m):
        r = ids.get(m[2]) if m[1] == "recipe" else first_recipe(d, m[2])
        if not r:
            raise SystemExit(f"{where}: no recipe for {m[2]}")
        return f'<div class="embed" data-recipe="{r["i"]}"><p>{html.escape(words(d, r))}</p></div>'

    text = re.sub(r"\{\{(recipe|make) ([^}]+)\}\}", recipe, text)
    return re.sub(r"\[\[([^\]]+)\]\]", item, text)


def build_pages(d):
    layout = (HERE / "layout.html").read_text(encoding="utf-8")
    nav = json.loads((HERE / "nav.json").read_text(encoding="utf-8"))
    pages = {p for s in nav for p, _ in s["pages"]}
    numbers = {"{RECIPES}": f"{len(d['recipes']):,}", "{ITEMS}": f"{len(d['items']):,}", "{VERSION}": d["pack"]}
    for src in sorted((HERE / "guides").glob("*.html")):
        text = src.read_text(encoding="utf-8")
        head = dict(re.findall(r"^<!-- (\w+): (.+?) -->$", text, re.M))
        body = re.sub(r"^<!-- \w+: .+? -->\n", "", text, flags=re.M)
        for k, v in numbers.items():
            body = body.replace(k, v)
            head["description"] = head["description"].replace(k, v)
        body = fill(d, body, src.name)
        for link in re.findall(r'href="([\w-]+\.html)', body):
            if not (HERE / "guides" / link).exists():
                raise SystemExit(f"{src.name}: no page {link}")
        menu = "".join(f"<h2>{s['title']}</h2><ul>" + "".join(
            f'<li><a href="{p}.html"{" aria-current=page" if p == src.stem else ""}>{t}</a></li>' for p, t in s["pages"]) + "</ul>" for s in nav)
        heads = re.findall(r'<h2 id="([\w-]+)">(.+?)</h2>', body)
        toc = '<nav class="toc" aria-label="On this page"><b>On this page</b><ol>' + "".join(f'<li><a href="#{i}">{t}</a></li>' for i, t in heads) + "</ol></nav>" if len(heads) > 2 else ""
        page = layout
        for k, v in {"TITLE": head["title"], "DESCRIPTION": html.escape(head["description"]), "PAGE": "" if src.stem == "index" else src.stem,
                     "MENU": menu, "BODY": body.replace("<!-- toc -->", toc)}.items():
            page = page.replace("{{" + k + "}}", v)
        (OUT / src.name).write_text(page, encoding="utf-8", newline="\n")
        if src.stem not in pages and src.stem != "index" and src.stem != "item":
            print(f"note: {src.name} isn't in nav.json")
    for f in ("wiki.css", "wiki.js", "icons.js"):
        (OUT / f).write_text((HERE / f).read_text(encoding="utf-8"), encoding="utf-8", newline="\n")
    print(f"{len(list((HERE / 'guides').glob('*.html')))} pages")


if __name__ == "__main__":
    build_pages(json.loads((OUT / "data.json").read_text(encoding="utf-8")) if "--pages" in sys.argv else build_data())
