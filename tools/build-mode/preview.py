"""What the Build Mode menu looks like in the game, from the fonts in the pack and the client's own block models.

    uv run --no-project --with pillow --with numpy --with pyyaml python tools/build-mode/preview.py <craftengine-resources checkout> <client jar> <SneakyPlots rules.yml> <out dir>
"""
import io
import json
import math
import sys
import zipfile
from pathlib import Path

import numpy as np
import yaml
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build

Z = 4
WHITE = (255, 255, 255)


class Blocks:
    """Block items as the inventory shows them."""

    def __init__(self, jar):
        self.zip, self.done = zipfile.ZipFile(jar), {}

    def json(self, path):
        return json.loads(self.zip.read(f"assets/minecraft/{path}.json"))

    def texture(self, ref):
        im = Image.open(io.BytesIO(self.zip.read(f"assets/minecraft/textures/{ref.split(':')[-1]}.png"))).convert("RGBA")
        return im.crop((0, 0, im.width, im.width))

    def model(self, ref):
        textures, elements, gui, flat = {}, None, None, False
        while ref:
            ref = ref.split(":")[-1]
            if ref.startswith("builtin"):
                flat = True
                break
            m = self.json(f"models/{ref}")
            textures = {**m.get("textures", {}), **textures}
            elements = elements or m.get("elements")
            gui = gui or m.get("display", {}).get("gui")
            ref = m.get("parent")
        return textures, elements, gui or {}, flat

    def picture(self, item):
        if item not in self.done:
            try:
                self.done[item] = self.draw(item)
            except (KeyError, StopIteration):
                self.done[item] = None
        return self.done[item]

    def draw(self, item):
        d = self.json(f"items/{item}")["model"]
        while "model" not in d or isinstance(d["model"], dict):
            d = d.get("fallback") or d.get("on_false") or d.get("model") or (d.get("models") or d["cases"])[0]
        tint = (118, 168, 74) if d.get("tints") else WHITE
        textures, elements, gui, flat = self.model(d["model"] if d.get("type") != "minecraft:special" else d["base"])

        def find(ref):
            while isinstance(ref, dict) or ref.startswith("#"):
                ref = ref["sprite"] if isinstance(ref, dict) else textures[ref[1:]]
            return self.texture(ref)
        n = 16 * Z
        if flat or not elements:
            out = Image.new("RGBA", (16, 16))
            for layer in sorted(k for k in textures if k.startswith("layer")):
                out.alpha_composite(find("#" + layer).resize((16, 16), Image.NEAREST))
            return out.resize((n, n), Image.NEAREST)
        rx, ry, _ = (math.radians(a) for a in gui.get("rotation", [30, 225, 0]))
        sx, sy, sz = gui.get("scale", [0.625] * 3)
        tx, ty, _ = gui.get("translation", [0, 0, 0])
        rot = np.array([[1, 0, 0], [0, math.cos(rx), -math.sin(rx)], [0, math.sin(rx), math.cos(rx)]]) @ np.array(
            [[math.cos(ry), 0, math.sin(ry)], [0, 1, 0], [-math.sin(ry), 0, math.cos(ry)]]) @ np.diag([sx, sy, sz])
        depth, color = np.full((n, n), -1e9), np.zeros((n, n, 4))
        for e in elements:
            (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
            # corner, u edge, v edge, default uv
            faces = {"up": ((x0, y1, z0), (x1 - x0, 0, 0), (0, 0, z1 - z0), (x0, z0, x1, z1), 1.0),
                     "down": ((x0, y0, z1), (x1 - x0, 0, 0), (0, 0, z0 - z1), (x0, 16 - z1, x1, 16 - z0), 0.5),
                     "north": ((x1, y1, z0), (x0 - x1, 0, 0), (0, y0 - y1, 0), (16 - x1, 16 - y1, 16 - x0, 16 - y0), 0.8),
                     "south": ((x0, y1, z1), (x1 - x0, 0, 0), (0, y0 - y1, 0), (x0, 16 - y1, x1, 16 - y0), 0.8),
                     "west": ((x0, y1, z0), (0, 0, z1 - z0), (0, y0 - y1, 0), (z0, 16 - y1, z1, 16 - y0), 0.6),
                     "east": ((x1, y1, z1), (0, 0, z0 - z1), (0, y0 - y1, 0), (16 - z1, 16 - y1, 16 - z0, 16 - y0), 0.6)}
            for side, f in e["faces"].items():
                at, u, v, uv, shade = faces[side]
                uv, tex = f.get("uv", uv), np.array(find(f["texture"]), float)
                k = tex.shape[0] / 16
                p = rot @ (np.array(at, float) - 8)
                a, b = rot @ np.array(u, float), rot @ np.array(v, float)
                m = np.array([[a[0], b[0]], [a[1], b[1]]])
                if abs(np.linalg.det(m)) < 1e-6 or np.cross(b, a)[2] <= 0:
                    continue
                inv = np.linalg.inv(m)
                for py in range(n):
                    for px in range(n):
                        q = inv @ np.array([(px + 0.5) / Z - 8 - tx - p[0], 8 - (py + 0.5) / Z - ty - p[1]])
                        if not (0 <= q[0] < 1 and 0 <= q[1] < 1):
                            continue
                        r, s = q
                        for _ in range(f.get("rotation", 0) // 90):
                            r, s = s, 1 - r
                        c = tex[min(int((uv[1] + (uv[3] - uv[1]) * s) * k), tex.shape[0] - 1), min(int((uv[0] + (uv[2] - uv[0]) * r) * k), tex.shape[1] - 1)]
                        z = p[2] + a[2] * q[0] + b[2] * q[1]
                        if c[3] < 26 or z <= depth[py, px]:
                            continue
                        t = np.array(tint) / 255 if "tintindex" in f else 1
                        rgb = c[:3] * shade * t
                        alpha = c[3] / 255
                        color[py, px, :3] = rgb * alpha + color[py, px, :3] * (1 - alpha)
                        color[py, px, 3] = max(color[py, px, 3], c[3])
                        depth[py, px] = z
        return Image.fromarray(color.clip(0, 255).astype("uint8"))


class Title:
    """A chest title put together from the pack's fonts, on the game's own pen."""

    def __init__(self, pack, jar):
        self.base, self.zip = Path(pack) / "plugins/sneakyutils/resourcepack/assets/lom", zipfile.ZipFile(jar)
        self.fonts, self.sheets = {}, {}
        self.glyphs = {c: (p["file"], p["ascent"]) for p in self.providers("window") if p["type"] == "bitmap" for c in p["chars"]}
        self.ascii = Image.open(io.BytesIO(self.zip.read("assets/minecraft/textures/font/ascii.png"))).convert("RGBA")

    def providers(self, name):
        if name not in self.fonts:
            self.fonts[name] = json.loads((self.base / f"font/build/{name}.json").read_text(encoding="utf-8"))["providers"]
        return self.fonts[name]

    def start(self, above=build.UP + 2):
        self.above = above
        self.im = Image.new("RGBA", ((build.W + 2 * build.SIDE + 8) * Z, (build.H + above + build.DOWN + 2) * Z), (92, 124, 88, 255))

    def put(self, im, x, y):
        self.im.alpha_composite(im, (round((x + build.SIDE + 4) * Z), round((y + self.above) * Z)))

    def glyph(self, code, x):
        file, ascent = self.glyphs[chr(code)]
        im = Image.open(self.base / "textures" / file.removeprefix("lom:")).convert("RGBA")
        self.put(im.resize((im.width * Z, im.height * Z), Image.NEAREST), x, 13 - ascent)

    @staticmethod
    def cell(c):
        return (ord(c) % 16 * 8, ord(c) // 16 * 8, ord(c) % 16 * 8 + 8, ord(c) // 16 * 8 + 8)

    def advance(self, c):
        if c == " ":
            return 4
        return self.ascii.crop(self.cell(c)).getchannel("A").getbbox()[2] + 1

    def wide(self, s):
        return sum(self.advance(c) for c in s)

    def text(self, x, top, s, color, shadow=None):
        assert top in build.TEXT_TOPS, top
        if shadow is not None:
            self.letters(x + 1, top + 1, s, shadow)
        self.letters(x, top, s, color)

    def letters(self, x, top, s, color):
        for c in s:
            if c != " ":
                g = self.ascii.crop(self.cell(c)).resize((8 * Z, 8 * Z), Image.NEAREST)
                full = Image.new("RGBA", g.size, tuple(color) + (255,))
                full.putalpha(g.getchannel("A"))
                self.put(full, x, top)
            x += self.advance(c)


def titles(pack, jar, folder, out):
    """Draws the titles the plugin really sends (written by BuildMenuPartsTest) as the client does: letter by letter."""
    t = Title(pack, jar)
    spaces = {c: a for p in t.providers("window") if p["type"] == "space" for c, a in p["advances"].items()}
    for file in sorted(Path(folder).glob("*.json")):
        t.start()
        pen = 8
        for part in json.loads(file.read_text(encoding="utf-8"))["extra"]:
            font, color = part["font"].split("/")[-1], part["color"] if part.get("color") else "#404040"
            color = WHITE if color == "white" else tuple(bytes.fromhex(color[1:]))
            for c in part["text"]:
                if font != "window":
                    t.letters(pen, int(font.removeprefix("text_")), c, color)
                    assert any(c in "".join(p.get("chars", [])) or c in p.get("advances", {}) for p in t.providers(font)), (font, c)
                    pen += t.advance(c)
                elif c in spaces:
                    pen += spaces[c]
                else:
                    assert color == WHITE, "a tinted picture"
                    t.glyph(ord(c), pen)
                    pen += Image.open(t.base / "textures" / t.glyphs[c][0].removeprefix("lom:")).convert("RGBA").getchannel("A").getbbox()[2] + 1
        Path(out).mkdir(parents=True, exist_ok=True)
        t.im.save(Path(out) / f"title-{file.stem}.png")


NAMES = {"default": "Every block", "brickton": "Brickton", "brightvale": "Brightvale", "darkvale": "Darkvale", "dwarven": "Dwarven District", "goattown": "Goat Town",
         "grove": "The Grove", "moonbay": "Moonbay", "royal": "Royal", "slums": "The Slums", "southshire": "Southshire", "sticky": "Sticky District"}
CARD_NAMES = {**NAMES, "here": "Where I am", "dwarven": "Dwarven", "sticky": "Sticky"}


def window(t, blocks, theme, tab, title, items, page=(1, 1), search=None, stars=(), foreign=(), own=()):
    n = list(build.THEMES).index(theme)
    base = 0xE200 + 0x20 * n
    main, light, _ = (build.rgb(c) for c in build.THEMES[theme]["trim"])
    pale = build.mix(light, WHITE, 0.55)[:3]
    dull = build.mix(build.rgb(build.THEMES[theme]["ground"]), WHITE, 0.6)[:3]
    t.start()
    t.glyph(base, -build.SIDE)
    if tab is not None:
        t.glyph(base + 1 + tab, 5 + 18 * tab)
    if page[0] > 1:
        t.glyph(base + 6, 7)
    if page[0] < page[1]:
        t.glyph(base + 7, 25)
    for i in range(len(items)):
        r, c = divmod(i, 9)
        if i in foreign:
            t.glyph(base + 8 + r, 7 + 18 * c)
        if i in stars:
            t.glyph(0xE011 + r, 7 + 18 * c + 9)
    t.text(36, 5, title, light, (10, 8, 8))
    if page[1] > 1:
        s = f"{page[0]}/{page[1]}"
        t.text(167 - t.wide(s), 5, s, dull)
    t.text(119, 23, search or "Search", WHITE if search else dull)
    t.text(64, 113, "Districts", pale)
    s = "Press F to open this menu"
    t.text(88 - t.wide(s) // 2, 129, s, dull)
    for i, b in enumerate(items):
        p = blocks.picture(b)
        if p:
            t.put(p, 8 + 18 * (i % 9), 36 + 18 * (i // 9))
    for i, b in own:
        p = blocks.picture(b)
        t.put(p, 8 + 18 * (i % 9), 198 if i < 9 else 140 + 18 * (i // 9 - 1))
    return t.im.copy()


def cards(t, current):
    t.start()
    t.glyph(0xE00F, -build.SIDE)
    t.text(36, 5, "Which district?", build.rgb(0xFFD978), (10, 8, 8))
    for n, name in enumerate(build.CARDS):
        x, _ = build.card_at(n)
        theme = "default" if name == "here" else name
        t.text(x + 22, 23 + 18 * (n % 6), CARD_NAMES[name], build.mix(build.rgb(build.THEMES[theme]["trim"][1]), WHITE, 0.3)[:3], (10, 8, 8)) if False else \
            t.letters(x + 22, 23 + 18 * (n % 6), CARD_NAMES[name], build.mix(build.rgb(build.THEMES[theme]["trim"][1]), WHITE, 0.3)[:3])
        if name == current:
            t.glyph(0xE020 + n % 6, x - 1)
    s = "Click it again to go back"
    t.text(88 - t.wide(s) // 2, 129, s, (170, 160, 150))
    return t.im.copy()


SHAPES = ["", "_block", "_log", "_wood", "_planks", "_stairs", "_slab", "_wall", "_fence", "_fence_gate", "_door", "_trapdoor", "_pane", "_sign", "_hanging_sign", "_banner"]


def palette(rules, name):
    skip = lambda b: b.startswith("#") or ":" in b or "_wall_" in b or b.endswith(("wall_fan", "redstone_wire", "wall_torch"))
    return [b for b in rules["palettes"][name]["place"] if not skip(b)]


def main(pack, jar, rules, out):
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    t, b = Title(pack, jar), Blocks(jar)
    rules = yaml.safe_load(open(rules, encoding="utf-8"))
    own = [(0, "bricks"), (1, "mangrove_stairs"), (2, "oxidized_copper"), (3, "barrel"), (9, "diamond_pickaxe"), (10, "bread"), (13, "book")]
    pages = {}
    for theme in build.THEMES:
        if f"{theme}-build" in rules["palettes"]:
            items = palette(rules, f"{theme}-build")
            pages[theme] = window(t, b, theme, 0, NAMES[theme], items[:36], (1, max(1, math.ceil(len(items) / 36))), own=own)
    pieces = sum((palette(rules, p) for p in ("plot-decor", "plot-redstone", "plot-books", "skill-demonicauction", "skill-airshipallowance")), [])
    pages["pieces"] = window(t, b, "darkvale", 1, "For every district", pieces[:36], (1, 2), stars=(1, 4), own=own)
    everything = ["grass_block", "dirt", "podzol", "stone", "granite", "diorite", "andesite", "deepslate", "tuff", "oak_planks", "spruce_planks", "birch_planks", "jungle_planks", "acacia_planks",
                  "cherry_planks", "bamboo_planks", "prismarine", "sea_lantern", "glowstone", "amethyst_block", "copper_block", "iron_block", "gold_block", "emerald_block", "lapis_block", "netherite_block",
                  "obsidian", "end_stone", "purpur_block", "white_wool", "orange_wool", "yellow_wool", "lime_wool", "cyan_wool", "blue_wool", "pink_wool"]
    pages["everything"] = window(t, b, "moonbay", 4, "Every block", everything, (3, 31), own=own)
    found = ["stone_brick_stairs", "stone_stairs", "blackstone_stairs", "cobblestone_stairs", "polished_blackstone_brick_stairs", "oak_stairs", "spruce_stairs", "birch_stairs", "jungle_stairs", "brick_stairs",
             "quartz_stairs", "purpur_stairs", "sandstone_stairs", "prismarine_stairs"]
    pages["search"] = window(t, b, "dwarven", None, "14 found", found, search="stairs", foreign=range(5, 14), own=own)
    pages["districts"] = cards(t, "darkvale")
    for name, im in pages.items():
        im.save(out / f"{name}.png")
    order = ["brickton", "darkvale", "grove", "goattown", "pieces", "search", "everything", "districts"]
    w, h = pages["brickton"].size
    sheet = Image.new("RGB", (w * 4, h * 2))
    for i, name in enumerate(order):
        sheet.paste(pages[name].convert("RGB"), (i % 4 * w, i // 4 * h))
    sheet.save(out / "all-screens.png")


if __name__ == "__main__":
    if sys.argv[1] == "--titles":
        titles(*sys.argv[2:6])
    else:
        main(*sys.argv[1:5])
