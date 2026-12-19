"""Генерує текстури й моделі ресурс-паку QuestMagic: 16 Гліфів Сили, 8 фокусів, пергамент, сумочку, 8 компонентів і Стіл Заклинача
(перефарбований Стіл гліфів).
Запуск: python3 tools/gen_magic.py  (з теки addons/QuestGlyphs)."""
import json, math, os, random
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NS = os.path.join(ROOT, "resourcepack", "assets", "questmagic")


def hx(s, a=255):
    s = s.lstrip('#')
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (a,)


def save(img, *p):
    path = os.path.join(NS, *p)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def dump(obj, *p):
    path = os.path.join(NS, *p)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)


def item(name, parent="minecraft:item/generated"):
    dump({"parent": parent, "textures": {"layer0": "questmagic:item/" + name}}, "models", "item", name + ".json")
    dump({"model": {"type": "minecraft:model", "model": "questmagic:item/" + name}}, "items", name + ".json")


# ---------------------------------------------------------------- Гліфи Сили: медальйон, обід = рівень
# (id, рівень, кольори: тінь, ореол, лінія, ядро, маска 9x9)
GLYPHS = {
    "spark": (1, ["#5a1a04", "#d2500e", "#ffb050", "#fff0c0"], ["....#....", "....#....", "...##....", "...###...", "..####...", "..##.##..", ".##...#..", ".##..##..", "..####..."]),
    "shadow_step": (1, ["#1a0a2a", "#6a2cc0", "#b07aff", "#f0e0ff"], [".........", "#...#....", ".#...#...", "..#...#..", "...#...#.", "..#...#..", ".#...#...", "#...#....", "........."]),
    "light": (1, ["#3a3a20", "#c8b850", "#fff4a0", "#ffffff"], ["....#....", ".#.....#.", "...###...", "..#####..", "#.#####.#", "..#####..", "...###...", ".#.....#.", "....#...."]),
    "mend": (1, ["#0e3a14", "#2a9a3a", "#7cf08a", "#e8ffe8"], ["....#....", "...#.#...", "..#...#..", ".#.###.#.", "#..#.#..#", ".#.###.#.", "..#...#..", "...#.#...", "....#...."]),
    "wind": (1, ["#203040", "#6a8aa8", "#d8f4ff", "#ffffff"], [".........", "..####...", ".#....#..", ".....#...", "#######..", ".........", "######.#.", "......#..", "....##..."]),
    "web": (1, ["#2a2a2a", "#8a8a8a", "#e8e8e8", "#ffffff"], ["#...#...#", ".#..#..#.", "..#####..", "..#.#.#..", "#########", "..#.#.#..", "..#####..", ".#..#..#.", "#...#...#"]),
    "echo": (1, ["#08204a", "#1450a0", "#3aa0ff", "#d0ecff"], ["..#####..", ".#.....#.", "#..###..#", "#.#...#.#", "#.#.#.#.#", "#.#...#.#", "#..###..#", ".#.....#.", "..#####.."]),
    "frost_grip": (2, ["#123048", "#3a86b8", "#8fe0ff", "#f0fcff"], ["..#####..", ".#.....#.", "#..#.#..#", "#...#...#", "#.#####.#", "#...#...#", "#..#.#..#", ".#.....#.", "..#####.."]),
    "barrier": (2, ["#2a0e4a", "#8a4ad8", "#d0a8ff", "#f8f0ff"], ["#########", "#.......#", "#..###..#", "#..#.#..#", "#..###..#", ".#.....#.", "..#...#..", "...#.#...", "....#...."]),
    "stone_skin": (2, ["#302a20", "#7a7060", "#c8c0a8", "#f0ece0"], ["...###...", "..#####..", ".###.###.", "####.####", "#.......#", "####.####", ".###.###.", "..#####..", "...###..."]),
    "chain_lightning": (2, ["#3a3410", "#b0a830", "#fff06a", "#ffffe0"], ["#........", ".#.......", "..#...#..", "...#.#.#.", "....#...#", "...#.#...", "..#...#..", ".#.....#.", "#.......#"]),
    "fireball": (3, ["#5a0e08", "#d22a14", "#ff8a3a", "#ffe8a8"], ["#.#......", ".#.#.....", "#.#.###..", ".#.#####.", "...######", "...######", "...######", "....####.", ".....##.."]),
    "storm_call": (3, ["#3a3410", "#b0a830", "#fff06a", "#ffffe0"], ["..##.##..", ".#######.", "#########", ".#######.", ".....#...", "....#....", "...###...", "....#....", "...#....."]),
    "time_rift": (3, ["#3a1e0a", "#9a5424", "#ff9a50", "#ffe0c0"], ["#########", ".#.....#.", "..#...#..", "...#.#...", "....#....", "...#.#...", "..#.#.#..", ".#.###.#.", "#########"]),
    "guardian": (3, ["#303840", "#8a96a2", "#d8e0e8", "#ffffff"], ["..#####..", ".#######.", "##.....##", "##.#.#.##", "##.....##", ".##...##.", ".#######.", "..#.#.#..", "..#####.."]),
    "step_gate": (3, ["#0e1a4a", "#2a4ac0", "#6a8cff", "#dce4ff"], ["..#####..", ".#.....#.", "#.......#", "#..###..#", "#..#.#..#", "#..#.#..#", "#..#.#..#", "#..###..#", "#########"]),
}
RIM = {1: ["#5a3a20", "#b87340", "#e8a060"], 2: ["#404850", "#9aa8b4", "#e0e8f0"], 3: ["#5a4010", "#d0a030", "#fff0a0"]}


def glyph_icon(key):
    lvl, cols, mask = GLYPHS[key]
    dark, mid, line, core = [hx(c) for c in cols]
    rim = [hx(c) for c in RIM[lvl]]
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    random.seed(key)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d <= 7.6:
                if d > 6.6:
                    a = math.atan2(y - 7.5, x - 7.5)
                    im.putpixel((x, y), rim[2] if -2.9 < a < -1.6 else rim[1] if y < 8 else rim[0])
                else:
                    v = random.randint(-6, 6)
                    b = (34 + v, 26 + v, 48 + v)
                    t = max(0, 1 - d / 6.6) * 0.35
                    im.putpixel((x, y), tuple(int(b[i] * (1 - t) + dark[i] * t) for i in range(3)) + (255,))
    pts = [(3 + i, 3 + j) for j, r in enumerate(mask) for i, c in enumerate(r) if c == '#']
    sp = set(pts)
    for (x, y) in pts:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            p = (x + dx, y + dy)
            if p not in sp and math.hypot(p[0] - 7.5, p[1] - 7.5) < 6.6:
                o = im.getpixel(p)
                im.putpixel(p, mid if (dx, dy) == (0, 1) else tuple((o[i] + mid[i]) // 2 for i in range(3)) + (255,))
    for (x, y) in pts:
        im.putpixel((x, y), line)
    for (x, y) in pts:
        if sum((x + dx, y + dy) in sp for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))) >= 3:
            im.putpixel((x, y), core)
    xs = {1: [7], 2: [6, 9], 3: [5, 7, 9]}[lvl]
    for x in xs:
        im.putpixel((x, 14), core)
    return im


# ---------------------------------------------------------------- фокуси: древко по діагоналі + навершя
FOCI = {
    "wood": ("#6a4a2a", "#9a7040", "#b07aff", "#e8d0ff", "orb"),
    "copper": ("#7a4a2a", "#c87850", "#fff06a", "#ffffe0", "prong"),
    "amethyst": ("#4a3a5a", "#8a70a0", "#b07aff", "#f0e0ff", "crystal"),
    "frost": ("#305060", "#8ab0c0", "#8fe0ff", "#f0fcff", "pendant"),
    "ash": ("#2a2020", "#5a4a40", "#ff6a2a", "#ffe0a0", "flame"),
    "silence": ("#1a1020", "#3a2a48", "#7a4ac0", "#c8a8f0", "orb"),
    "wanderer": ("#4a3a20", "#8a6a3a", "#6a8cff", "#dce4ff", "crook"),
    "master": ("#3a2a10", "#c8a040", "#ff9a50", "#fff8d0", "crown"),
}


def focus_icon(key):
    shaft_d, shaft_l, gem, glow, head = FOCI[key]
    sd, sl, g, gl = hx(shaft_d), hx(shaft_l), hx(gem), hx(glow)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for i in range(2, 12):  # древко з лівого низу до центру
        x, y = i - 1, 16 - i
        im.putpixel((x, y), sl)
        im.putpixel((x + 1, y), sd)
    cx, cy = 11, 4
    if head == "pendant":
        for y in range(2, 8):
            for x in range(9, 15):
                if abs(x - 11.5) + abs(y - 4.5) <= 3:
                    im.putpixel((x, y), g if abs(x - 11.5) + abs(y - 4.5) > 1.5 else gl)
    elif head == "crystal":
        for (x, y) in [(11, 1), (11, 2), (12, 2), (10, 3), (11, 3), (12, 3), (10, 4), (11, 4), (12, 4), (13, 4), (11, 5), (12, 5), (10, 6), (11, 6)]:
            im.putpixel((x, y), g)
        for (x, y) in [(11, 2), (11, 3), (12, 4)]:
            im.putpixel((x, y), gl)
    elif head == "prong":
        for (x, y) in [(10, 2), (10, 3), (13, 5), (12, 5), (11, 4)]:
            im.putpixel((x, y), sl)
        im.putpixel((12, 2), g); im.putpixel((12, 3), gl); im.putpixel((13, 3), g); im.putpixel((11, 3), g)
    elif head == "flame":
        for (x, y) in [(11, 1), (12, 2), (11, 2), (10, 3), (11, 3), (12, 3), (13, 3), (10, 4), (11, 4), (12, 4), (11, 5), (12, 5)]:
            im.putpixel((x, y), g)
        for (x, y) in [(11, 3), (12, 4), (11, 4)]:
            im.putpixel((x, y), gl)
    elif head == "crook":
        for (x, y) in [(11, 5), (11, 4), (11, 3), (12, 2), (13, 2), (14, 3), (14, 4), (13, 5)]:
            im.putpixel((x, y), sl)
        im.putpixel((13, 4), g); im.putpixel((13, 3), gl)
    elif head == "crown":
        for (x, y) in [(9, 6), (10, 6), (11, 6), (12, 6), (13, 6), (9, 5), (11, 4), (13, 5), (9, 4), (13, 4), (11, 3)]:
            im.putpixel((x, y), sl)
        for (x, y) in [(10, 5), (11, 5), (12, 5), (10, 4), (12, 4), (11, 2)]:
            im.putpixel((x, y), g)
        im.putpixel((11, 5), gl); im.putpixel((11, 1), gl)
    else:  # orb
        for y in range(1, 8):
            for x in range(8, 15):
                d = math.hypot(x - cx, y - cy)
                if d <= 2.6:
                    im.putpixel((x, y), gl if d < 1.2 else g)
    return im


def parchment_icon():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    paper, shade, edge, roll = hx("#f0e0b0"), hx("#d8c08a"), hx("#a8885a"), hx("#c8a070")
    for y in range(3, 13):
        for x in range(3, 13):
            im.putpixel((x, y), paper if (x + y) % 5 else shade)
    for x in range(2, 14):
        im.putpixel((x, 2), roll); im.putpixel((x, 13), roll); im.putpixel((x, 14), edge); im.putpixel((x, 1), edge)
    for (x, y) in [(5, 5), (6, 6), (7, 5), (8, 6), (9, 5), (10, 6), (5, 9), (7, 9), (8, 10), (10, 9)]:
        im.putpixel((x, y), hx("#7a4ac0"))
    im.putpixel((7, 7), hx("#b07aff")); im.putpixel((8, 8), hx("#b07aff"))
    return im


def pouch_icon():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    leather, dark, light, string = hx("#8a5a30"), hx("#5a3a1a"), hx("#b07a44"), hx("#e8d8b0")
    for y in range(6, 15):
        for x in range(3, 13):
            d = math.hypot((x - 7.5) / 5.0, (y - 10.5) / 4.5)
            if d <= 1.0:
                im.putpixel((x, y), dark if d > 0.85 else (light if x < 7 and y < 10 else leather))
    for x in range(5, 11):
        im.putpixel((x, 5), dark)
    for (x, y) in [(6, 4), (7, 3), (8, 3), (9, 4)]:
        im.putpixel((x, y), string)
    im.putpixel((7, 10), hx("#b07aff")); im.putpixel((8, 10), hx("#d0a8ff")); im.putpixel((7, 11), hx("#7a4ac0")); im.putpixel((8, 11), hx("#b07aff"))
    return im


COMPS = {
    "amethyst_dust": ("#7a4ac0", "#d0a8ff", "dust"),
    "frost_heart": ("#3a86b8", "#dff8ff", "heart"),
    "stone_core": ("#6a6050", "#c8c0a8", "core"),
    "rift_dust": ("#b0a830", "#fff8b0", "dust"),
    "phoenix_ash": ("#c22a14", "#ffd08a", "dust"),
    "time_sand": ("#9a5424", "#ffd8a0", "sand"),
    "guardian_heart": ("#8a96a2", "#ffffff", "heart"),
    "void_feather": ("#3a1e60", "#c8a8f0", "feather"),
}


def comp_icon(key):
    base, light, kind = COMPS[key]
    b, l = hx(base), hx(light)
    dk = tuple(max(0, c - 50) for c in b[:3]) + (255,)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    random.seed(key)
    if kind == "dust":
        for y in range(8, 14):
            for x in range(3, 13):
                if abs(x - 7.5) <= (y - 7) * 0.9 + 0.5:
                    im.putpixel((x, y), random.choice([b, b, l, dk]))
        for _ in range(4):
            im.putpixel((random.randint(4, 11), random.randint(4, 7)), l)
    elif kind == "heart":
        for y in range(3, 14):
            for x in range(2, 14):
                X, Y = (x - 7.5) / 5.0, (7.5 - y) / 5.0
                if (X * X + Y * Y - 0.5) ** 3 - X * X * Y ** 3 <= 0.0:
                    im.putpixel((x, y), l if x < 7 and y < 7 else b)
        im.putpixel((5, 5), (255, 255, 255, 255))
    elif kind == "core":
        for y in range(3, 13):
            for x in range(3, 13):
                d = max(abs(x - 7.5), abs(y - 7.5))
                if d <= 4.5:
                    im.putpixel((x, y), dk if d > 3.6 else (l if (x + y) % 4 == 0 else b))
        for (x, y) in [(7, 7), (8, 8), (7, 8), (8, 7)]:
            im.putpixel((x, y), hx("#ff9a50"))
    elif kind == "sand":
        for y in range(2, 14):
            w = abs(y - 7.5) * 0.7 + 0.5
            for x in range(3, 13):
                if abs(x - 7.5) <= w:
                    im.putpixel((x, y), dk if abs(x - 7.5) > w - 1 else (l if y > 9 or y < 4 else b))
    else:  # feather
        for i in range(11):
            x, y = 3 + i, 13 - i
            im.putpixel((x, y), l)
            if 2 < i < 10:
                for k in (1, 2):
                    if 0 <= x - k < 16 and 0 <= y - k < 16:
                        im.putpixel((x - k, y - k + 1), b)
                    if 0 <= x + k < 16 and 0 <= y + k < 16:
                        im.putpixel((x + k - 1, y + k), dk)
    return im


def spell_table():
    """Стіл Заклинача: модель Столу гліфів з темно-синім деревом, бірюзовими рунами й світлим кристалом."""
    import colorsys
    qg = os.path.join(ROOT, "resourcepack", "assets", "questglyphs")
    src = os.path.join(qg, "textures", "block")
    shift = {"wood": (0.68, 0.9), "top": (0.70, 0.9), "stone": (0.72, 0.6), "rune": (0.52, 1.2), "crystal": (0.13, 1.0), "gold": (None, 1.0)}
    for part, (hue, sat) in shift.items():
        im = Image.open(os.path.join(src, "glyph_table_" + part + ".png")).convert("RGBA")
        out = Image.new("RGBA", im.size)
        for y in range(im.size[1]):
            for x in range(im.size[0]):
                r, g, b, a = im.getpixel((x, y))
                h, l, s_ = colorsys.rgb_to_hls(r / 255, g / 255, b / 255)
                if hue is not None:
                    h = hue
                s_ = min(1.0, s_ * sat if part != "wood" and part != "top" else max(s_, 0.35))
                rr, gg, bb = colorsys.hls_to_rgb(h, l, s_)
                out.putpixel((x, y), (int(rr * 255), int(gg * 255), int(bb * 255), a))
        p = os.path.join(src, "spell_table_" + part + ".png")
        out.save(p)
    with open(os.path.join(qg, "models", "block", "glyph_table.json"), encoding="utf-8") as f:
        model = json.load(f)
    model["textures"] = {k: v.replace("glyph_table_", "spell_table_") for k, v in model["textures"].items()}
    with open(os.path.join(qg, "models", "block", "spell_table.json"), "w", encoding="utf-8") as f:
        json.dump(model, f, ensure_ascii=False, indent=2)
    with open(os.path.join(qg, "items", "spell_table.json"), "w", encoding="utf-8") as f:
        json.dump({"model": {"type": "minecraft:model", "model": "questglyphs:block/spell_table"}}, f, ensure_ascii=False, indent=2)


if __name__ == "__main__":
    spell_table()
    for k in GLYPHS:
        save(glyph_icon(k), "textures", "item", "glyph_" + k + ".png")
        item("glyph_" + k)
    for k in FOCI:
        save(focus_icon(k), "textures", "item", "focus_" + k + ".png")
        item("focus_" + k, "minecraft:item/handheld")
    save(parchment_icon(), "textures", "item", "parchment.png")
    item("parchment")
    save(pouch_icon(), "textures", "item", "pouch.png")
    item("pouch")
    for k in COMPS:
        save(comp_icon(k), "textures", "item", "comp_" + k + ".png")
        item("comp_" + k)
    print("done")
