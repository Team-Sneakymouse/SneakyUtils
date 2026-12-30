"""Draws the Build Mode menu (`build/BuildSheet.kt`) into craftengine-resources' plugins/sneakyutils/.

    uv run --no-project --with pillow python tools/build-mode/build.py <craftengine-resources checkout> <minecraft client jar>

One picture per district covers the whole window, the player's own slots too, and stands a little above it. Everything is
drawn one texture pixel per GUI pixel, as the blocks in the slots are, so it's crisp at every GUI scale. The frame is made
of the district's own blocks and carries its crest (crests/, from lom-knowledge world/district_symbols).

Fonts: `lom:build/window` has the pictures and the characters that move the pen (E100.. right, E120.. left), and
`lom:build/text_<top>` the client's own letters with their top at GUI pixel <top>. The characters must match BuildSheet.kt.
It also writes src/main/kotlin/com/sneakyutils/build/BuildThemes.kt: the text colours and the letters' widths.
"""
import io
import json
import shutil
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
W, H = 176, 222                     # the window
UP, SIDE, DOWN = 20, 12, 12         # how far the picture reaches past it (a font picture is 256 px at most)
WALL = 12                           # the frame's blocks outside the window
TEXT_TOPS = [5, 6, 23, 129] + [23 + 18 * r for r in range(1, 6)]


def rgb(h):
    return (h >> 16 & 255, h >> 8 & 255, h & 255)


# wall: the frame's blocks, band: behind the title, trim: metal (main, light, dark), ground: behind the slots
THEMES = {
    "default": dict(wall="stone_bricks", band="spruce_planks", trim=(0xD89B36, 0xFFD978, 0x84551A), ground=0x2B2622),
    "brickton": dict(wall="bricks", band="mangrove_planks", trim=(0x52A88C, 0x9AE6C8, 0x2A6652), ground=0x301A18),
    "brightvale": dict(wall="calcite", band="light_blue_concrete", trim=(0xE8B63C, 0xFFE9A0, 0x9A7420), ground=0x2A3A4C),
    "darkvale": dict(wall="nether_bricks", band="gilded_blackstone", trim=(0xB0242C, 0xF0646A, 0x5E1014), ground=0x1C1216),
    "dwarven": dict(wall="polished_blackstone_bricks", band="cobblestone", trim=(0x20B8A8, 0x86F2E4, 0x0E6A62), ground=0x202026),
    "goattown": dict(wall="cherry_planks", band="magenta_terracotta", trim=(0xF08CC0, 0xFFD0E6, 0x9A4A78), ground=0x3A2430),
    "grove": dict(wall="mossy_stone_bricks", band="dark_oak_planks", trim=(0x8CC850, 0xCDF294, 0x4A7A28), ground=0x1C2618),
    "moonbay": dict(wall="jungle_planks", band="warped_planks", trim=(0xF08838, 0xFFC48A, 0x984E18), ground=0x1C2C38),
    "royal": dict(wall="chiseled_stone_bricks", band="purple_concrete", trim=(0xE8B63C, 0xFFE9A0, 0x8A6418), ground=0x281C38),
    "slums": dict(wall="mangrove_roots_side", band="soul_soil", trim=(0x9A7450, 0xCCA880, 0x573E28), ground=0x261D17),
    "southshire": dict(wall="spruce_planks", band="blue_wool", trim=(0x4A7EE0, 0xA8CCFF, 0x26458E), ground=0x1A2236),
    "sticky": dict(wall="honeycomb_block", band="purple_terracotta", trim=(0xF2C230, 0xFFEB9C, 0x967010), ground=0x33260E),
}
# the cards of the district screen, left column then right, top to bottom; "here" follows the player about
CARDS = ["here", "brickton", "brightvale", "darkvale", "dwarven", "goattown", "grove", "moonbay", "royal", "slums", "southshire", "sticky"]

BLACK = (12, 9, 10, 255)
ICONS = {
    "pieces": """
................
.##############.
#aaaaaaaaaaaaab#
.#aabbbbbbbbbbc#
..##bbbbbbbbcc#.
....#bbbbbcc#...
.....##bbc##....
......#bbc#.....
......#bbc#.....
.....#abbbc#....
...##abbbbbc##..
..#aaabbbbbbcc#.
..#bbbbbbbbccc#.
..#############.""",
    "favourites": """
.......##.......
......#aa#......
......#aa#......
.....#aabb#.....
.######aabb#####
.#aaaaaaabbbbbb#
..#aaaaaabbbbb#.
...#aaaaabbbb#..
....#aaaabbb#...
....#aaabbbb#...
...#aaab#bbbb#..
...#aab#.#bbc#..
...#a##...##c#..
...##.......##..""",
    "recent": """
.....######.....
...##aaaaaa##...
..#aawwwwwwaa#..
.#aawww##wwwab#.
.#awwww##wwwwb#.
#awwwww##wwwwwb#
#awwwww##wwwwwb#
#awwwww#####wwb#
#awwwww#####wwb#
.#awwwwwwwwwwb#.
.#abwwwwwwwwbb#.
..#abbwwwwbbb#..
...##bbbbbb##...
.....######.....""",
    "everything": """
.......##.......
.....##aa##.....
...##aaaaaa##...
.##aaaaaaaaaa##.
#ccaaaaaaaaaabb#
#ccccaaaaaabbbb#
#ccccccaabbbbbb#
#cccccccbbbbbbb#
#cccccccbbbbbbb#
#cccccccbbbbbbb#
.##cccccbbbbb##.
...##cccbbb##...
.....##cb##.....
.......##.......""",
    "search": """
.....#####......
...##aaaaa##....
..#aa.....aa#...
..#a.ww....b#...
.#a.w.......b#..
.#a.w.......b#..
.#a.........b#..
.#a.........b#..
..#b.......b#...
..#bb.....bb#...
...##bbbbbccc#..
.....#####bccc#.
...........#ccc#
............###.""",
    "left": """
................
.........###....
.......##aa#....
.....##aaab#....
...##aaabbb#....
..#aaabbbbb#....
..#abbbbbbb#....
..#bbbbbbbc#....
..#bbbbbbcc#....
...##bbbccc#....
.....##bccc#....
.......##cc#....
.........###....
................""",
    "map": """
.####......####.
#wwww######wwww#
#wwwwcaaaacwwww#
#wrwwcaabacwbbw#
#wwwwcabbacwbww#
#wwcwcaaaacwwww#
#wccwcaaaacwwrw#
#wcwwcabaacwrrr#
#wwwwcbbaacwwrw#
#wwwwcabaacwwww#
#wbbwcaaaacwcww#
#wwwwcaaaacwccw#
#wwww######wwww#
.####......####.""",
    "help": """
....#######.....
...#aaaaaaa#....
..#aaaaaaaab#...
..#aab###aab#...
..#aab#.#aab#...
...###..#aab#...
.......#aab#....
......#aab#.....
.....#aab#......
.....#aab#......
.....#####......
.....#aab#......
.....#abb#......
.....#####......""",
    "bin": """
......####......
......#ab#......
..############..
..#aaaaaaabbb#..
..############..
...#abababcb#...
...#abababcb#...
...#abababcb#...
...#abababcb#...
...#abababcb#...
...#abababcb#...
...#abbbbbcb#...
...##########...
................""",
    "leave": """
.########.......
.#cccccc#.......
.#c####c#..##...
.#c#...##..#a#..
.#c#...#####aa#.
.#c#...#aaaaaaa#
.#c#...#aabbbbb#
.#c#...#bbbbbbb#
.#c#...#####bb#.
.#c#...##..#b#..
.#c####c#..##...
.#cccccc#.......
.########.......
................""",
}


class Art:
    def __init__(self, jar):
        self.zip = zipfile.ZipFile(jar)
        self.tiles = {}

    def tile(self, name):
        if name not in self.tiles:
            im = Image.open(io.BytesIO(self.zip.read(f"assets/minecraft/textures/block/{name}.png"))).convert("RGBA").crop((0, 0, 16, 16))
            back = Image.new("RGBA", (16, 16), (40, 30, 24, 255))
            back.alpha_composite(im)
            self.tiles[name] = back
        return self.tiles[name]


def lit(c, k):
    return tuple(max(0, min(255, round(v * k))) for v in c[:3]) + (255,)


def mix(a, b, k):
    return tuple(round(x + (y - x) * k) for x, y in zip(a[:3], b[:3])) + (255,)


def tiled(im, box, tile, k, tint=None, amount=0.0):
    """Fills [box] (x0, y0, x1, y1 exclusive) with [tile], [k] as bright, [amount] of [tint] in it."""
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        for x in range(x0, x1):
            c = lit(tile.getpixel((x % 16, y % 16)), k)
            im.putpixel((x, y), mix(c, tint, amount) if tint else c)


def icon(name, trim, dim=False, red=False):
    """An icon in the trim's metal; [dim] for a button that's off or a tab not chosen."""
    main, light, dark = (rgb(c) for c in trim)
    colors = {"#": BLACK, "a": light + (255,), "b": main + (255,), "c": dark + (255,), "w": (244, 236, 220, 255), "r": (214, 60, 48, 255)}
    rows = ICONS[name].strip("\n").split("\n")
    im = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                p = colors[c]
                if dim and c != "#":
                    grey = sum(p[:3]) / 3
                    p = mix(lit(p, 0.42 if c == "w" else 0.6), (grey * 0.55,) * 3, 0.45)
                im.putpixel((x, y + 1), p)
    return im


class Sheet:
    """A picture in window coordinates: y 0 is the window's top, and there's room for UP px above."""

    def __init__(self, art, theme):
        self.art, self.t = art, THEMES[theme]
        self.im = Image.new("RGBA", (W + 2 * SIDE, UP + H + DOWN))
        self.d = ImageDraw.Draw(self.im)
        self.ground = rgb(self.t["ground"])
        self.main, self.light, self.dark = (rgb(c) for c in self.t["trim"])
        # what the items lie on: light enough for black blocks, dark enough for white ones
        self.hollow = mix(mix(self.ground, (128, 124, 124), 0.52), self.main, 0.1)

    def rect(self, x0, y0, x1, y1, c):
        self.d.rectangle([x0 + SIDE, y0 + UP, x1 + SIDE - 1, y1 + UP - 1], fill=c)

    def paste(self, im, x, y):
        self.im.alpha_composite(im, (x + SIDE, y + UP))

    def bevel(self, x0, y0, x1, y1, top, bottom):
        """One px of light on the upper left edges and of shade on the lower right ones."""
        self.rect(x0, y0, x1, y0 + 1, top)
        self.rect(x0, y0, x0 + 1, y1, top)
        self.rect(x0, y1 - 1, x1, y1, bottom)
        self.rect(x1 - 1, y0, x1, y1, bottom)

    def trim_box(self, x0, y0, x1, y1):
        """A metal line around a box, lit from above, with studs at its corners."""
        for i, c in ((-1, BLACK), (0, None), (1, BLACK)):
            if c:
                self.d.rectangle([x0 + i + SIDE, y0 + i + UP, x1 - 1 - i + SIDE, y1 - 1 - i + UP], outline=c)
        self.bevel(x0, y0, x1, y1, self.light + (255,), self.dark + (255,))
        self.rect(x0 + 1, y0, x1 - 1, y0 + 1, self.main + (255,))
        self.rect(x0, y0 + 1, x0 + 1, y1 - 1, self.main + (255,))
        for x in (x0 - 1, x1 - 2):
            for y in (y0 - 1, y1 - 2):
                self.rect(x - 1, y - 1, x + 4, y + 4, BLACK)
                self.rect(x, y, x + 3, y + 3, self.main + (255,))
                self.rect(x, y, x + 2, y + 1, self.light + (255,))
                self.rect(x, y, x + 1, y + 2, self.light + (255,))
                self.rect(x + 2, y + 1, x + 3, y + 3, self.dark + (255,))
                self.rect(x + 1, y + 2, x + 3, y + 3, self.dark + (255,))

    def cell(self, x, y, k=1.0):
        """The hollow an item lies in: 18 px, the item 1 px in."""
        c = lit(self.hollow, k)
        self.rect(x, y, x + 18, y + 18, c)
        self.bevel(x, y, x + 18, y + 18, lit(c, 0.5), lit(c, 1.45))
        self.rect(x + 17, y, x + 18, y + 1, c)
        self.rect(x, y + 17, x + 1, y + 18, c)

    def button(self, x0, y0, x1, y1, on=False):
        c = mix(self.ground, self.main, 0.42 if on else 0.16)
        self.rect(x0, y0, x1, y1, BLACK)
        self.rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, c)
        self.bevel(x0 + 1, y0 + 1, x1 - 1, y1 - 1, lit(mix(c, self.light, 0.35), 1.1), lit(c, 0.62))

    def frame(self):
        """The walls all around, one block of the district thick, and the crest's place above them."""
        wall, band = self.art.tile(self.t["wall"]), self.art.tile(self.t["band"])
        o = WALL
        self.rect(-o, 2 - o, W + o, H - 2 + o, BLACK)
        blocks = Image.new("RGBA", (W + 2 * o, H + 2 * o))
        tiled(blocks, (0, 0, W + 2 * o, H + 2 * o), wall, 1.0)
        inside = blocks.crop((1, 3, W + 2 * o - 1, H + 2 * o - 3))
        self.im.paste(inside, (1 - o + SIDE, 3 - o + UP))
        mean = wall.resize((1, 1), Image.BOX).getpixel((0, 0))
        self.bevel(1 - o, 3 - o, W + o - 1, H - 3 + o, mix(mean, (255, 255, 255), 0.4), lit(mean, 0.5))
        self.bevel(2 - o, 4 - o, W + o - 2, H - 4 + o, mix(mean, (255, 255, 255), 0.16), lit(mean, 0.72))
        # the wall throws a shade on the window
        for i, k in ((3, 0.55), (2, 0.75)):
            self.d.rectangle([4 - i + SIDE, 2 - i + UP, W - 5 + i + SIDE, H - 5 + i + UP], outline=lit(mean, k))
        self.rect(5, 16, W - 5, H - 5, self.ground + (255,))
        # the title: the district's second block, darker under the letters
        strip = Image.new("RGBA", (W, 20))
        tiled(strip, (0, 0, W, 20), band, 0.5)
        self.im.paste(strip.crop((5, 3, W - 5, 16)), (5 + SIDE, 3 + UP))
        self.trim_box(4, 2, W - 4, H - 4)
        self.rect(5, 15, W - 5, 16, BLACK)
        self.rect(5, 16, W - 5, 17, self.main + (255,))
        self.rect(5, 17, W - 5, 18, lit(self.ground, 0.6))

    def crest(self, picture):
        """The crest on a shield of the trim's metal, over the frame's upper left corner."""
        cx, cy = 18, 1
        for r, c in ((14, BLACK), (13, self.dark + (255,)), (12, self.main + (255,)), (11, BLACK), (10, lit(self.ground, 1.25))):
            self.d.ellipse([cx - r + SIDE, cy - r + UP, cx + r - 1 + SIDE, cy + r - 1 + UP], fill=c)
        self.d.arc([cx - 13 + SIDE, cy - 13 + UP, cx + 12 + SIDE, cy + 12 + UP], 170, 300, fill=self.light + (255,))
        self.paste(picture, cx - 8, cy - 8)

    def own_slots(self):
        """The player's inventory, in the same style."""
        self.rect(5, 126, W - 5, 138, lit(self.ground, 0.62))
        self.rect(5, 126, W - 5, 127, BLACK)
        self.rect(5, 137, W - 5, 138, self.dark + (255,))
        for y in (139, 157, 175, 197):
            for c in range(9):
                self.cell(7 + 18 * c, y)
        self.rect(7, 194, W - 7, 195, self.dark + (255,))


def crest_of(theme):
    if theme == "default":
        return trowel()
    im = Image.open(HERE / f"crests/{theme}.png").convert("RGBA")
    return im if im.size == (16, 16) else im.resize((16, 16), Image.NEAREST)


def trowel():
    """Outside every district: a builder's trowel over a brick."""
    rows = """
................
............##..
...........#yo#.
..........#yo#..
.........#oo#...
........#gg#....
.......#g#......
..####.#g#......
.#wwww##g#......
.#wwwwwgg#......
.#wwwwwg#.......
.#wwwwsg#.......
.#wwwssg#.......
.#wwsssg#.......
.########.......
................""".strip("\n").split("\n")
    colors = {"#": BLACK, "y": (236, 176, 92, 255), "o": (160, 98, 44, 255), "g": (120, 124, 134, 255), "w": (226, 230, 238, 255), "s": (164, 170, 184, 255)}
    im = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                im.putpixel((x, y), colors[c])
    return im


TABS = ["district", "pieces", "favourites", "recent", "everything"]


def tab_icon(theme, name, dim):
    if name != "district":
        return icon(name, THEMES[theme]["trim"], dim)
    im = crest_of(theme)
    if dim:
        for y in range(16):
            for x in range(16):
                p = im.getpixel((x, y))
                if p[3]:
                    im.putpixel((x, y), mix(lit(p, 0.55), (sum(p[:3]) / 6,) * 3, 0.35))
    return im


def main_sheet(art, theme):
    s = Sheet(art, theme)
    s.frame()
    for n, name in enumerate(TABS):
        x = 7 + 18 * n
        s.button(x, 18, x + 18, 35)
        s.paste(tab_icon(theme, name, True), x + 1, 18)
    # the search field: hollow, unlike the buttons
    s.rect(98, 18, 169, 35, BLACK)
    s.rect(99, 19, 168, 34, lit(s.ground, 0.5))
    s.rect(99, 33, 168, 34, lit(mix(s.ground, s.main, 0.25), 1.4))
    s.rect(167, 19, 168, 34, lit(mix(s.ground, s.main, 0.25), 1.4))
    s.paste(icon("search", s.t["trim"]), 100, 18)
    for r in range(1, 5):
        for c in range(9):
            s.cell(7 + 18 * c, 17 + 18 * r)
    s.rect(5, 34, W - 5, 35, s.main + (255,))
    s.rect(5, 107, W - 5, 108, s.dark + (255,))
    for x0, x1, name in ((7, 25, "left"), (25, 43, "right"), (43, 115, "map"), (115, 133, "help"), (133, 151, "bin"), (151, 169, "leave")):
        s.button(x0, 108, x1, 125)
        arrow = name in ("left", "right")
        im = icon("left" if arrow else name, s.t["trim"], dim=arrow)
        if name == "right":
            im = im.transpose(Image.FLIP_LEFT_RIGHT)
        s.paste(im, x0 + 1, 108)
    s.own_slots()
    s.crest(crest_of(theme))
    return s.im


def tab_on(art, theme, name):
    """A chosen tab: lit, a little higher, and open to the slots under it. 22 x 21 px at x - 2, y 15."""
    s = Sheet(art, theme)
    s.button(2, 0, 20, 21, on=True)
    s.rect(3, 19, 19, 21, mix(s.ground, s.main, 0.42))
    s.rect(3, 1, 19, 2, s.light + (255,))
    s.paste(tab_icon(theme, name, False), 3, 3)
    return s.im.crop((SIDE, UP, SIDE + 22, UP + 21))


def arrow_on(art, theme, right):
    s = Sheet(art, theme)
    s.button(0, 0, 18, 17, on=True)
    im = icon("left", s.t["trim"])
    s.paste(im.transpose(Image.FLIP_LEFT_RIGHT) if right else im, 1, 0)
    return s.im.crop((SIDE, UP, SIDE + 18, UP + 17))


def foreign(art, theme):
    """Behind a block the district doesn't build with: hatched."""
    s = Sheet(art, theme)
    s.cell(0, 0, 0.8)
    for y in range(1, 17):
        for x in range(1, 17):
            if (x + y) % 5 == 0:
                s.im.putpixel((x + SIDE, y + UP), lit(s.hollow, 0.62))
    return s.im.crop((SIDE, UP, SIDE + 18, UP + 18))


def star():
    im = Image.new("RGBA", (9, 9))
    rows = ["....#....", "...#y#...", "####y####", "#yyyyyyo#", ".#yyyyo#.", ".#yyyoo#.", "#yyo#ooo#", "#o##.##o#", "##.....##"]
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                im.putpixel((x, y), {"#": BLACK, "y": (255, 214, 74, 255), "o": (222, 140, 28, 255)}[c])
    return im


CARD_W = 82


def card_at(n):
    return (6 + (n // 6) * CARD_W, 17 + 18 * (n % 6))


def district_sheet(art):
    """All the districts to choose from, each card made of its own blocks."""
    s = Sheet(art, "default")
    s.frame()
    for n, name in enumerate(CARDS):
        x, y = card_at(n)
        theme = "default" if name == "here" else name
        t = THEMES[theme]
        main, light, dark = (rgb(c) for c in t["trim"])
        s.rect(x, y, x + CARD_W, y + 18, BLACK)
        body = Image.new("RGBA", (W, 160))
        tiled(body, (x + 1, y + 1, x + CARD_W - 1, y + 17), art.tile(t["wall"]), 0.55)
        tiled(body, (x + 21, y + 3, x + CARD_W - 3, y + 15), art.tile(t["wall"]), 0.26, rgb(t["ground"]), 0.45)
        s.im.paste(body.crop((x + 1, y + 1, x + CARD_W - 1, y + 17)), (x + 1 + SIDE, y + 1 + UP))
        s.bevel(x + 1, y + 1, x + CARD_W - 1, y + 17, main + (255,), dark + (255,))
        s.rect(x + 1, y + 1, x + 6, y + 2, light + (255,))
        s.rect(x + 1, y + 1, x + 2, y + 5, light + (255,))
        s.paste(crest_of(theme), x + 3, y + 1)
    s.rect(5, 125, W - 5, 126, BLACK)
    s.own_slots()
    s.crest(crest_of("default"))
    return s.im


def card_on():
    """Around the card in use."""
    im = Image.new("RGBA", (CARD_W + 2, 20))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, CARD_W + 1, 19], outline=BLACK)
    d.rectangle([1, 1, CARD_W, 18], outline=(255, 246, 214, 255))
    d.rectangle([2, 2, CARD_W - 1, 17], outline=(255, 214, 74, 255))
    return im


def glyphs(art):
    """name, character, picture, left, top (window px)"""
    out = [("districts", 0xE00F, district_sheet(art), -UP)]
    for n, theme in enumerate(THEMES):
        base = 0xE200 + 0x20 * n
        out.append((f"{theme}_window", base, main_sheet(art, theme), -UP))
        for i, name in enumerate(TABS):
            out.append((f"{theme}_tab_{name}", base + 1 + i, tab_on(art, theme, name), 15))
        out.append((f"{theme}_left", base + 6, arrow_on(art, theme, False), 108))
        out.append((f"{theme}_right", base + 7, arrow_on(art, theme, True), 108))
        for r in range(1, 5):
            out.append((f"{theme}_foreign", base + 7 + r, foreign(art, theme), 17 + 18 * r))
    for r in range(1, 5):
        out.append(("star", 0xE010 + r, star(), 16 + 18 * r))
    for r in range(6):
        out.append(("card", 0xE020 + r, card_on(), 16 + 18 * r))
    return out


def main(pack, jar):
    art = Art(jar)
    base = Path(pack) / "plugins/sneakyutils/resourcepack/assets/lom"
    pictures, fonts = base / "textures/font/build", base / "font/build"
    for old in (pictures, fonts):
        shutil.rmtree(old, ignore_errors=True)
        old.mkdir(parents=True)
    providers = [{"type": "space", "advances": {chr(b + i): s * (1 << i) for b, s in ((0xE100, 1), (0xE120, -1)) for i in range(9)}}]
    for name, code, im, top in glyphs(art):
        im.quantize(255, method=Image.Quantize.FASTOCTREE).save(pictures / f"{name}.png", optimize=True) if im.height > 200 else im.save(pictures / f"{name}.png", optimize=True)
        providers.append({"type": "bitmap", "file": f"lom:font/build/{name}.png", "ascent": 13 - top, "height": im.height, "chars": [chr(code)]})
    write(fonts / "window.json", providers)
    kotlin(art)
    letters = json.loads(art.zip.read("assets/minecraft/font/include/default.json"))["providers"]
    for top in TEXT_TOPS:
        # the client's letters: a glyph's top is 13 - ascent, and accents reach 3 px higher
        write(fonts / f"text_{top}.json", [{"type": "space", "advances": {" ": 4, "\u200c": 0}}] + [
            {**p, "ascent": p["ascent"] + 6 - top} for p in letters if p["type"] == "bitmap" and p["ascent"] + 6 - top <= p.get("height", 8)])


def kotlin(art):
    ascii = Image.open(io.BytesIO(art.zip.read("assets/minecraft/textures/font/ascii.png"))).convert("RGBA").getchannel("A")
    widths = "".join(str(ascii.crop((c % 16 * 8, c // 16 * 8, c % 16 * 8 + 8, c // 16 * 8 + 8)).getbbox()[2]) for c in range(33, 127))
    white = (255, 255, 255)
    color = lambda c: "0x%02X%02X%02X" % tuple(c[:3])
    lines = []
    for n, (name, t) in enumerate(THEMES.items()):
        light, ground = rgb(t["trim"][1]), rgb(t["ground"])
        lines.append(f'        BuildTheme("{name}", {n}, {color(light)}, {color(mix(light, white, 0.55))}, {color(mix(ground, white, 0.6))}),')
    (HERE.parent.parent / "src/main/kotlin/com/sneakyutils/build/BuildThemes.kt").write_text(f"""package com.sneakyutils.build

/** How the menu looks in one district: its pictures ([index]) and the colours of the text on them. */
internal data class BuildTheme(val id: String, val index: Int, val heading: Int, val label: Int, val dull: Int)

/** Written by tools/build-mode/build.py. Don't edit. */
internal object BuildThemes {{
    private val ALL = listOf(
{chr(10).join(lines)}
    )

    /** Outside the districts. */
    val DEFAULT = ALL[0]

    fun of(district: String?): BuildTheme = ALL.find {{ it.id == district }} ?: DEFAULT

    /** The cards of the district screen: the left column from the top, then the right one. The first is "where I am". */
    val CARDS = listOf({", ".join(f'"{c}"' for c in CARDS)})

    /** How many pixels wide the client's letters `!` to `~` are. */
    const val WIDTHS = "{widths}"
}}
""", encoding="utf-8", newline="\n")


def write(to, providers):
    to.write_text(json.dumps({"providers": providers}, indent=1) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
