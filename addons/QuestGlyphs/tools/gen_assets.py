"""Генерує процедурні ресурси QuestGlyphs: аметисти, моделі станцій, руни на іконках зброї,
обробки броні (ресурс-пак) і шаблони/матеріали обробок (датапак).
Запуск: python3 tools/gen_assets.py  (з теки addons/QuestGlyphs)."""
import json, os, random
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RP = os.path.join(ROOT, "resourcepack", "assets")
NS = os.path.join(RP, "questglyphs")
DP = os.path.join(ROOT, "src", "main", "resources", "datapack")


def hx(s, a=255):
    s = s.lstrip('#')
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (a,)


def save(img, *path):
    p = os.path.join(*path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def dump(obj, *path):
    p = os.path.join(*path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)


def item_def(name, model):
    dump({"model": {"type": "minecraft:model", "model": model}}, NS, "items", name + ".json")


# (id, назва, кольори: тінь, ореол, лінія, ядро) - як у текстурах гліфів
FLOWS = [
    ("entropy", "Ентропія", ["#5a0e08", "#c22a14", "#ff6a3a", "#ffd0a8"]),
    ("progression", "Прогресія", ["#4a0418", "#a8123a", "#ff3d6e", "#ffc0d4"]),
    ("gravity", "Гравітація", ["#2a0e4a", "#6a2cc0", "#b07aff", "#eadcff"]),
    ("regression", "Регресія", ["#1e2a18", "#4e6a3a", "#9ccf6a", "#e4ffc8"]),
    ("storm", "Буря", ["#4a4410", "#b0a830", "#fff06a", "#ffffe0"]),
    ("frost", "Іній", ["#123048", "#3a86b8", "#8fe0ff", "#f0fcff"]),
    ("glide", "Ковзання", ["#0a3a36", "#1c9a8a", "#5cf0d8", "#dcfff8"]),
    ("journey", "Подорож", ["#0e1a4a", "#2a4ac0", "#6a8cff", "#dce4ff"]),
    ("adhesion", "Зчеплення", ["#1e3040", "#4a7a96", "#9cd6f0", "#eafaff"]),
    ("detonation", "Детонація", ["#5a2a00", "#d06a00", "#ffb23a", "#fff2b0"]),
    ("impulse", "Імпульс", ["#4a2a08", "#b8701c", "#ffc04a", "#fff0c8"]),
    ("echo", "Луна", ["#08204a", "#1450a0", "#3aa0ff", "#d0ecff"]),
    ("lightness", "Легкість", ["#203040", "#6a8aa8", "#c4e4ff", "#ffffff"]),
    ("current", "Течія", ["#06303a", "#147a96", "#3ad0f0", "#d0faff"]),
    ("light", "Світло", ["#3a3a30", "#a8a890", "#f4f4e0", "#ffffff"]),
    ("shadow", "Тінь", ["#1a0a2a", "#4a1e70", "#a060e0", "#e8d0ff"]),
    ("time", "Час", ["#3a1e0a", "#9a5424", "#ff9a50", "#ffe0c0"]),
]

# Мініруни 4x4 для кутка іконки (спрощені знаки Потоків)
RUNES = {
    "entropy": [".##.", "#..#", ".##.", "#..#"],
    "progression": [".##.", "#...", "#..#", ".##."],
    "gravity": [".##.", "#..#", "#..#", ".##."],
    "regression": ["#..#", ".#.#", "..#.", ".#.."],
    "storm": ["..##", ".##.", "##..", "#..."],
    "frost": ["#..#", ".##.", ".##.", "#..#"],
    "glide": ["....", "##.#", "#.##", "...."],
    "journey": [".##.", "#..#", "#..#", "#..#"],
    "adhesion": ["####", "#..#", "#..#", "####"],
    "detonation": [".#..", ".##.", "####", ".##."],
    "impulse": ["....", ".##.", "#..#", "####"],
    "echo": [".#.#", "#.#.", "#.#.", ".#.#"],
    "lightness": ["...#", "..#.", ".##.", "#..."],
    "current": ["..#.", ".##.", "####", ".##."],
    "light": [".#..", "###.", ".#..", "...."],
    "shadow": [".##.", "##..", "##..", ".##."],
    "time": ["####", ".##.", ".##.", "####"],
}


# ============================================================ аметисти

SHARD = [
    "................",
    "...........11...",
    "..........1451..",
    ".........14551..",
    "........143561..",
    ".......1435541..",
    "......14366431..",
    ".....143654321..",
    "....1436543221..",
    "...14365432211..",
    "..1436543221....",
    "..1365432211....",
    ".133543221......",
    ".12333221.......",
    "..122211........",
    "...111..........",
]


def amethyst(pal, sparkle=None):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(SHARD):
        for x, ch in enumerate(row):
            if ch != ".":
                im.putpixel((x, y), hx(pal[int(ch) - 1]))
    if sparkle:
        for (x, y) in [(3, 3), (13, 12), (12, 14), (2, 5)]:
            im.putpixel((x, y), hx(sparkle))
        for (x, y) in [(3, 2), (3, 4), (2, 3), (4, 3)]:
            im.putpixel((x, y), hx(sparkle, 150))
    return im


# Аметисти в стилі ванільного осколка (гроно з трьох кристалів), а цятки показують, чим заряджено:
# фіолетові - Концентраційна, червоно-сині - Наповнювальна, золоті іскри і світліший кристал - блискавка (Сяючий).
AM_BASE = [
"................",
".......OO.......",
"......OhlO......",
"......OhlO......",
".....OhllmO.....",
"..O..OhlmmO..O..",
".OhO.OhlmmO.OlO.",
".OhlOOhlmmOOlmO.",
".OhlmOhlmmOlmdO.",
"..OlmOhlmdOmmdO.",
"..OlmmOlmdOmdO..",
"...OlmOlmdOddO..",
"...OOmmOmmmdOO..",
"....OOmmmddOO...",
"......OOOOO.....",
"................"]
AM_PURPLE = dict(O="#3e1f6e", h="#fbe0ff", l="#d4a6f5", m="#a874e0", d="#7a4ac0")
AM_RADIANT = dict(O="#5a2a5e", h="#fffbe0", l="#ffd0f0", m="#e09ae8", d="#b06ad0")
AM_OVER = {
 "charged": [],
 "conc": [((8,5),"#4a128a"),((8,6),"#2a0a50"),((8,8),"#4a128a"),((7,9),"#2a0a50"),((3,9),"#4a128a"),((12,8),"#4a128a"),((10,1),"#e080ff"),((2,3),"#c060ff"),((14,3),"#e080ff")],
 "inf": [((8,4),"#ff3a3a"),((8,5),"#d02020"),((8,7),"#ff3a3a"),((8,9),"#3a6aff"),((7,10),"#2a4ad0"),((3,8),"#ff3a3a"),((4,10),"#3a6aff"),((12,8),"#3a6aff"),((13,9),"#ff3a3a"),((10,1),"#ff6060"),((3,3),"#6080ff")],
 "radiant": [((10,0),"#fff27a"),((11,1),"#ffe040"),((4,1),"#fff27a"),((15,4),"#ffe040"),((0,4),"#fff27a"),((1,12),"#ffe040"),((14,12),"#fff27a"),((8,5),"#fffbe0"),((12,7),"#fffbe0"),((2,7),"#fffbe0")],
}


def am_icon(kind):
    pal = AM_RADIANT if kind == "radiant" else AM_PURPLE
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, r in enumerate(AM_BASE):
        for x, ch in enumerate(r):
            if ch != ".":
                im.putpixel((x, y), hx(pal[ch]))
    for (x, y), c in AM_OVER[kind]:
        im.putpixel((x, y), hx(c))
    return im


def gen_amethysts():
    names = {"charged": "charged_amethyst", "conc": "charged_amethyst_conc", "inf": "charged_amethyst_inf", "radiant": "radiant_amethyst"}
    for kind, n in names.items():
        save(am_icon(kind), NS, "textures", "item", n + ".png")
        dump({"parent": "minecraft:item/generated", "textures": {"layer0": "questglyphs:item/" + n}}, NS, "models", "item", n + ".json")
        item_def(n, "questglyphs:item/" + n)


# ============================================================ текстури станцій

def noise_tex(pal, seed, pattern=None):
    rnd = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            i = rnd.choice([1, 1, 2, 2, 2, 3, 3, 4]) if pattern is None else pattern(x, y, rnd)
            im.putpixel((x, y), hx(pal[max(0, min(len(pal) - 1, i))]))
    return im


DEEP = ["#121016", "#1e1b24", "#2a2632", "#363040", "#4a4458"]
COPPER = ["#5a2a18", "#8c4a2c", "#b8683c", "#d88a58", "#f0b080", "#4a8a78"]
IRON = ["#3a3a40", "#6a6a72", "#9a9aa4", "#c4c4cc", "#eeeef4"]
AME = ["#2a1046", "#5a2a9a", "#8a4ad8", "#b886ff", "#e2c8ff", "#fbf2ff"]
RED = ["#3a0606", "#8a1010", "#d02020", "#ff5a4a", "#ffb0a0"]
BLUE = ["#061a4a", "#103a9a", "#2060d8", "#5a9aff", "#c0d8ff"]


def gen_station_textures():
    T = os.path.join(NS, "textures", "block")
    save(noise_tex(DEEP, 1, lambda x, y, r: 0 if (y % 8 == 0 or (x + (4 if y // 8 else 0)) % 8 == 0) else r.choice([1, 2, 2, 3])), T, "station_deepslate.png")
    save(noise_tex(COPPER, 2, lambda x, y, r: 0 if x in (0, 15) or y in (0, 15) else (5 if r.random() < 0.05 else r.choice([1, 2, 2, 3, 3, 4]))), T, "station_copper.png")
    save(noise_tex(COPPER, 3, lambda x, y, r: 0 if y % 4 == 0 else (1 if y % 4 == 3 else r.choice([2, 3, 3, 4]))), T, "station_coil.png")
    save(noise_tex(IRON, 4, lambda x, y, r: 0 if x in (0, 15) or y in (0, 15) else r.choice([1, 2, 2, 3])), T, "station_iron.png")

    cols = [1, 2, 2, 3, 4, 3, 2, 1, 2, 3, 3, 4, 5, 3, 2, 1]

    def crystal(x, y, r):
        v = cols[x] + (1 if y < 3 else 0) - (1 if y > 12 else 0)
        if r.random() < 0.08:
            v += 1
        return max(0, min(4, v))
    save(noise_tex(AME, 5, crystal), T, "station_crystal.png")

    def glass(x, y, r):
        if x in (0, 15) or y in (0, 15):
            return 0
        if x == 2 and 2 <= y <= 9:
            return 4
        return r.choice([1, 2, 2, 3])
    save(noise_tex(RED, 6, glass), T, "station_redstone.png")
    save(noise_tex(BLUE, 7, glass), T, "station_lapis.png")
    # руна на верхній плиті: темний камінь зі світним колом і знаком
    im = noise_tex(DEEP, 8, lambda x, y, r: r.choice([1, 2, 2, 3]))
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if 5.6 < d < 6.6:
                im.putpixel((x, y), hx("#b886ff"))
            elif 6.6 <= d < 7.3:
                im.putpixel((x, y), hx("#4c2482"))
    for (x, y) in [(7, 3), (8, 3), (7, 4), (8, 4), (4, 7), (11, 8), (7, 11), (8, 12), (6, 7), (9, 8), (7, 7), (8, 8)]:
        im.putpixel((x, y), hx("#e2c8ff"))
    save(im, T, "station_rune.png")
    # верх Ловця: мідь з аметистовим гніздом під громовідвід
    im = Image.open(os.path.join(T, "station_copper.png")).copy()
    for y in range(5, 11):
        for x in range(5, 11):
            edge = x in (5, 10) or y in (5, 10)
            im.putpixel((x, y), hx("#24103e" if edge else ("#e2c8ff" if (x + y) % 3 == 0 else "#8a4ad8")))
    save(im, T, "station_catcher_top.png")


# ============================================================ моделі станцій

DISPLAY = {"gui": {"rotation": [30, 225, 0], "translation": [0, -1, 0], "scale": [0.55, 0.55, 0.55]},
           "ground": {"translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
           "fixed": {"scale": [0.5, 0.5, 0.5]},
           "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
           "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}


def box(f, t, tex, up=None, rot=None, faces=("north", "south", "east", "west", "up", "down")):
    x0, y0, z0 = f
    x1, y1, z1 = t
    uv = {"north": [16 - x1, 16 - y1, 16 - x0, 16 - y0], "south": [x0, 16 - y1, x1, 16 - y0],
          "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0], "west": [z0, 16 - y1, z1, 16 - y0],
          "up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0]}
    el = {"from": list(f), "to": list(t), "faces": {}}
    for fc in faces:
        u = [max(0, min(16, v)) for v in uv[fc]]
        el["faces"][fc] = {"uv": u, "texture": "#" + (up if fc == "up" and up else tex)}
    if rot:
        el["rotation"] = {"angle": rot, "axis": "y", "origin": [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2]}
    return el


def model(name, textures, elements):
    t = {k: "questglyphs:block/" + v for k, v in textures.items()}
    t["particle"] = t[next(iter(textures))]
    m = {"textures": t, "elements": elements, "display": DISPLAY}
    dump(m, NS, "models", "block", name + ".json")
    item_def(name, "questglyphs:block/" + name)
    return m


def gen_stations():
    tx = {"deep": "station_deepslate", "copper": "station_copper", "crystal": "station_crystal", "rune": "station_rune",
          "iron": "station_iron", "red": "station_redstone", "blue": "station_lapis", "coil": "station_coil",
          "ctop": "station_catcher_top"}
    # Концентраційна: кам'яна основа, 4 мідні стовпи з кільцем, великий кристал у центрі
    el = [box((1, 0, 1), (15, 3, 15), "deep"), box((3, 3, 3), (13, 5, 13), "deep", up="rune")]
    for (x, z) in [(1.5, 1.5), (12.5, 1.5), (1.5, 12.5), (12.5, 12.5)]:
        el.append(box((x, 3, z), (x + 2, 12, z + 2), "copper"))
    el += [box((1.5, 11, 1.5), (14.5, 12.5, 3.5), "copper"), box((1.5, 11, 12.5), (14.5, 12.5, 14.5), "copper"),
           box((1.5, 11, 3.5), (3.5, 12.5, 12.5), "copper"), box((12.5, 11, 3.5), (14.5, 12.5, 12.5), "copper")]
    el += [box((6, 5, 6), (10, 14, 10), "crystal", rot=45), box((4, 5, 9), (6, 9, 11), "crystal", rot=22.5),
           box((10, 5, 5), (12, 8, 7), "crystal", rot=-22.5)]
    conc = model("concentrator", {k: tx[k] for k in ("deep", "rune", "copper", "crystal")}, el)
    # Наповнювальна: основа, дві колби (редстоун і лазурит), п'єдестал з кристалом, трубки
    el = [box((0, 0, 0), (16, 2, 16), "deep"), box((1, 2, 1), (15, 6, 15), "deep", up="rune"),
          box((1.5, 6, 5), (4.5, 12, 11), "red"), box((1, 12, 4.5), (5, 13, 11.5), "iron"),
          box((11.5, 6, 5), (14.5, 12, 11), "blue"), box((11, 12, 4.5), (15, 13, 11.5), "iron"),
          box((6.5, 6, 6.5), (9.5, 8, 9.5), "iron"), box((6.5, 8, 6.5), (9.5, 14, 9.5), "crystal", rot=45),
          box((4.5, 9, 7.5), (6.5, 10, 8.5), "copper"), box((9.5, 9, 7.5), (11.5, 10, 8.5), "copper")]
    inf = model("infuser", {k: tx[k] for k in ("deep", "rune", "red", "blue", "iron", "crystal", "copper")}, el)
    # Ловець Блискавок: мідна основа, котушка, верхня плита з гніздом, кристали з боків
    el = [box((0, 0, 0), (16, 3, 16), "copper"), box((2, 3, 2), (14, 13, 14), "coil"),
          box((1, 13, 1), (15, 16, 15), "copper", up="ctop"),
          box((6, 6, 1), (10, 10, 2), "crystal"), box((6, 6, 14), (10, 10, 15), "crystal"),
          box((1, 6, 6), (2, 10, 10), "crystal"), box((14, 6, 6), (15, 10, 10), "crystal")]
    cat = model("lightning_catcher", {k: tx[k] for k in ("copper", "coil", "ctop", "crystal")}, el)
    return {"concentrator": conc, "infuser": inf, "lightning_catcher": cat}


# ============================================================ руни на іконках зброї

WEAPONS = [f"{m}_{t}" for m in ("iron", "golden", "diamond", "netherite") for t in ("sword", "axe")] + ["mace"]


def rune_tex(flow, cols, corner):
    bm = RUNES[flow]
    c = hx(cols[2])
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    ox, oy = (1, 1) if corner == "tl" else (11, 11)
    for y in range(-1, 5):
        for x in range(-1, 5):
            if 0 <= ox + x < 16 and 0 <= oy + y < 16:
                near = any(0 <= y + dy < 4 and 0 <= x + dx < 4 and bm[y + dy][x + dx] == "#" for dy in (-1, 0, 1) for dx in (-1, 0, 1))
                if near and not (0 <= y < 4 and 0 <= x < 4 and bm[y][x] == "#"):
                    im.putpixel((ox + x, oy + y), (20, 14, 28, 255))
    for y in range(4):
        for x in range(4):
            if bm[y][x] == "#":
                im.putpixel((ox + x, oy + y), c)
    return im


def gen_icon_runes():
    for fid, _, cols in FLOWS:
        for corner in ("tl", "br"):
            name = f"{corner}_{fid}"
            save(rune_tex(fid, cols, corner), NS, "textures", "item", "rune", name + ".png")
            dump({"textures": {"rune": "questglyphs:item/rune/" + name},
                  "gui_light": "front",
                  "elements": [{"from": [0, 0, 8.6], "to": [16, 16, 8.6],
                                "faces": {"south": {"uv": [0, 0, 16, 16], "texture": "#rune"}}}]},
                 NS, "models", "item", "rune", name + ".json")

    def sel(index, corner):
        return {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": index,
                "cases": [{"when": fid, "model": {"type": "minecraft:model", "model": f"questglyphs:item/rune/{corner}_{fid}"}} for fid, _, _ in FLOWS],
                "fallback": {"type": "minecraft:empty"}}
    for w in WEAPONS:
        dump({"model": {"type": "minecraft:composite", "models": [
            {"type": "minecraft:model", "model": "minecraft:item/" + w},
            {"type": "minecraft:select", "property": "minecraft:display_context",
             "cases": [{"when": "gui", "model": {"type": "minecraft:composite", "models": [sel(0, "tl"), sel(1, "br")]}}],
             "fallback": {"type": "minecraft:empty"}}]}},
            RP, "minecraft", "items", w + ".json")


# ============================================================ обробки броні

# ключ палітри (свій): 8 відтінків сірого від темного до світлого
KEY = [(32, 32, 32), (64, 64, 64), (96, 96, 96), (128, 128, 128), (160, 160, 160), (192, 192, 192), (224, 224, 224), (255, 255, 255)]


def palette(cols):
    stops = [hx(c)[:3] for c in cols]  # тінь, ореол, лінія, ядро
    out = []
    for i in range(8):
        t = i / 7 * 3
        a = int(min(2, t))
        f = t - a
        out.append(tuple(int(stops[a][j] + (stops[a + 1][j] - stops[a][j]) * f) for j in range(3)) + (255,))
    return out


def emblem(im, ox, oy, bm, scale=1):
    """Знак: лінія (ключ 6), ореол навколо (ключ 3), тінь під ним (ключ 1)."""
    h = len(bm)
    w = len(bm[0])
    on = {(x, y) for y in range(h) for x in range(w) if bm[y][x] == "#"}
    for (x, y) in on:
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                p = (ox + x + dx, oy + y + dy)
                if (x + dx, y + dy) not in on and 0 <= p[0] < 64 and 0 <= p[1] < 32 and im.getpixel(p)[3] == 0:
                    im.putpixel(p, KEY[2] + (255,))
    for (x, y) in on:
        im.putpixel((ox + x, oy + y), KEY[6] + (255,))
    # ядро: перший піксель знака найсвітліший
    if on:
        x, y = min(on)
        im.putpixel((ox + x, oy + y), KEY[7] + (255,))


def gen_trims():
    base = os.path.join(NS, "textures", "trims")
    key = Image.new("RGBA", (8, 1))
    for i, c in enumerate(KEY):
        key.putpixel((i, 0), c + (255,))
    save(key, base, "color_palettes", "key.png")
    sources = []
    for fid, title, cols in FLOWS:
        bm = RUNES[fid]
        # humanoid: шолом (лоб u8-16 v8-16), груди (u20-28 v20-32), черевики (носки u4-8 v20-32 низ)
        hum = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
        emblem(hum, 10, 9, bm)                   # лоб шолома
        emblem(hum, 22, 22, bm)                  # груди
        for x in range(20, 28):                  # пояс-смуга під грудьми
            hum.putpixel((x, 30), KEY[4] + (255,))
        for (ox, oy) in ((4, 28), (44, 20)):     # носок правого черевика і правий наплічник
            hum.putpixel((ox + 1, oy), KEY[6] + (255,))
            hum.putpixel((ox + 2, oy + 1), KEY[6] + (255,))
            hum.putpixel((ox + 1, oy + 2), KEY[5] + (255,))
        save(hum, base, "entity", "humanoid", fid + ".png")
        # humanoid_leggings: коліна (u4-8 v20-32) і пояс (u20-28 v20-32)
        leg = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
        for x in range(20, 28):
            leg.putpixel((x, 22), KEY[5] + (255,))
        emblem(leg, 22, 24, bm)
        for y in (25, 26):
            leg.putpixel((5, y), KEY[6] + (255,))
            leg.putpixel((6, y), KEY[6] + (255,))
        save(leg, base, "entity", "humanoid_leggings", fid + ".png")
        pal = Image.new("RGBA", (8, 1))
        for i, c in enumerate(palette(cols)):
            pal.putpixel((i, 0), c)
        save(pal, base, "color_palettes", fid + ".png")
        sources.append({"type": "minecraft:paletted_permutations",
                        "textures": [f"questglyphs:trims/entity/humanoid/{fid}", f"questglyphs:trims/entity/humanoid_leggings/{fid}"],
                        "palette_key": "questglyphs:trims/color_palettes/key",
                        "permutations": {f"qg_{fid}": f"questglyphs:trims/color_palettes/{fid}"}})
        # v1.0.2: датапак обробок не генеруємо (руна - шар броні, див. gen_layers)
        if False:
            dump({"asset_id": f"questglyphs:{fid}", "description": {"text": f"Руна: {title}", "color": cols[2]}, "decal": False},
             DP, "data", "questglyphs", "trim_pattern", fid + ".json")
            dump({"asset_name": f"qg_{fid}", "description": {"text": title, "color": cols[2]}},
             DP, "data", "questglyphs", "trim_material", fid + ".json")
    dump({"sources": sources}, RP, "minecraft", "atlases", "armor_trims.json")



# ============================================================ v1.0.2: руна як шар броні (поверх неї - обробка гравця)

LAYER_MATERIALS = ["iron", "gold", "diamond", "netherite", "chainmail", "copper"]


# Розкладка UV шару броні 64x32 (грані: зовн., перед, внутр., зад), кожна - (u0, ширина)
HEAD_RING = [(0, 8), (8, 8), (16, 8), (24, 8)]       # v 8..16
BODY_RING = [(16, 4), (20, 8), (28, 4), (32, 8)]     # v 20..32
ARM_RING = [(40, 4), (44, 4), (48, 4), (52, 4)]      # v 20..32
LEG_RING = [(0, 4), (4, 4), (8, 4), (12, 4)]         # v 20..32


class Etch:
    """Гравірування: лінія кольору Потоку, під нею тінь-заглиблення, у вузлах - яскраве ядро."""

    def __init__(self, cols):
        self.dark, self.mid, self.line, self.core = (hx(c) for c in cols)
        self.img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
        self.rank = {}

    def put(self, x, y, c, r):
        if 0 <= x < 64 and 0 <= y < 32 and self.rank.get((x, y), -1) < r:
            self.img.putpixel((x, y), c)
            self.rank[(x, y)] = r

    def px(self, x, y, shadow=True):
        self.put(x, y, self.line, 2)
        if shadow:
            self.put(x, y + 1, self.dark, 0)

    def node(self, x, y):
        self.put(x, y, self.core, 3)
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            self.put(x + dx, y + dy, self.mid, 1)

    def hline(self, x0, x1, y, style=0):
        for x in range(x0, x1 + 1):
            if style == 2 and (x - x0) % 3 == 2:
                continue
            yy = y + (1 if style == 1 and (x - x0) % 4 in (2, 3) else 0)
            self.px(x, yy)

    def vline(self, x, y0, y1):
        for y in range(y0, y1 + 1):
            self.put(x, y, self.line, 2)
            self.put(x + 1, y, self.dark, 0)

    def glyph(self, x, y, bm):
        """Руна 4x4 у рамці 6x6: рамка ореолом, кути тінню, знак ядром."""
        for i in range(6):
            for (gx, gy) in ((x + i, y), (x + i, y + 5), (x, y + i), (x + 5, y + i)):
                corner = gx in (x, x + 5) and gy in (y, y + 5)
                self.put(gx, gy, self.dark if corner else self.mid, 1)
        for j, row in enumerate(bm):
            for i, ch in enumerate(row):
                if ch == '#':
                    self.put(x + 1 + i, y + 1 + j, self.core, 3)

    def ring(self, faces, y, style, nodes=True):
        for (u, w) in faces:
            self.hline(u, u + w - 1, y, style)
            if nodes and w >= 8:
                self.node(u + w // 2, y)


def rune_humanoid(cols, bm, style):
    e = Etch(cols)
    # Шолом: обруч з руною над чолом, гребінь на маківці
    e.ring(HEAD_RING, 9, style)
    for x in range(10, 14):
        e.put(x, 9, e.mid, 1)
    e.node(11, 10); e.node(12, 10)                       # камінь-руна над чолом
    e.put(11, 11, e.line, 2); e.put(12, 11, e.line, 2)
    e.put(11, 12, e.dark, 0); e.put(12, 12, e.dark, 0)
    for v in range(0, 8):                                # гребінь на маківці (верх голови v0..8)
        e.put(11 if v % 2 == 0 else 12, v, e.line, 2)
    e.node(12, 3)
    # Нагрудник: руна в рамці, канали до плечей і до пояса
    e.glyph(21, 21, bm)
    e.px(20, 20); e.px(27, 20)                           # канали до плечей
    e.vline(23, 27, 30)
    e.hline(20, 27, 30, style)                           # пояс
    e.node(23, 30)
    for (x0, x1) in ((20, 21), (26, 27)):                # відгалуження від руни до ребер
        e.hline(x0, x1, 28)
    e.node(20, 28); e.node(27, 28)
    for (u, w) in ((16, 4), (28, 4)):                    # боки корпусу
        e.vline(u + 1, 21, 29)
        e.node(u + 1, 25)
    # Спина: руна між лопатками, хребет і пояс
    e.glyph(33, 21, bm)
    e.vline(35, 27, 31)
    e.node(35, 30)
    e.hline(32, 39, 30, style)
    e.px(32, 20); e.px(39, 20)
    # Наплічники: пояс навколо руки і знак зверху
    e.ring(ARM_RING, 21, style, nodes=False)
    for (u, w) in ARM_RING:
        e.node(u + 1, 21)
    e.node(45, 18); e.put(46, 18, e.line, 2)
    e.vline(41, 22, 26); e.node(41, 26)                 # канал по зовнішньому боці руки до ліктя
    e.vline(45, 22, 24)
    # Черевики: окова над носком
    e.ring(LEG_RING, 29, style, nodes=False)
    e.node(5, 29); e.node(13, 29)
    return e.img


def rune_leggings(cols, bm, style):
    e = Etch(cols)
    # Пояс із пряжкою-руною
    e.ring(BODY_RING, 20, style, nodes=False)
    e.glyph(21, 21, bm)
    e.node(35, 20); e.node(35, 23)
    e.vline(35, 21, 26)
    # Ноги: канал по зовнішньому боці, наколінник, обруч під коліном
    e.vline(1, 20, 30)
    e.node(1, 24)
    for (u, w) in LEG_RING:
        e.hline(u, u + w - 1, 27, style)
    e.node(5, 24); e.node(6, 24)
    e.put(5, 25, e.line, 2); e.put(6, 25, e.line, 2)
    e.put(5, 23, e.mid, 1); e.put(6, 23, e.mid, 1)
    e.vline(13, 20, 26)
    return e.img


def gen_layers():
    """Шари рун на броні: гравірування кольорами Потоку по шолому, нагруднику, рукам, поножах і черевиках."""
    for n, (fid, _, cols) in enumerate(FLOWS):
        bm = RUNES[fid]
        style = n % 3                                    # 0 рівна лінія, 1 хвиля, 2 пунктир
        save(rune_humanoid(cols, bm, style), NS, "textures", "entity", "equipment", "humanoid", "rune_" + fid + ".png")
        save(rune_leggings(cols, bm, style), NS, "textures", "entity", "equipment", "humanoid_leggings", "rune_" + fid + ".png")
        for mat in LAYER_MATERIALS:
            dump({"layers": {
                "humanoid": [{"texture": "minecraft:" + mat}, {"texture": "questglyphs:rune_" + fid}],
                "humanoid_leggings": [{"texture": "minecraft:" + mat}, {"texture": "questglyphs:rune_" + fid}]}},
                NS, "equipment", mat + "_" + fid + ".json")


def gen_furniture_items():
    item_def("glyph_table", "questglyphs:block/glyph_table")
    item_def("casket", "questglyphs:item/amethyst_casket_empty")
    item_def("casket_charged", "questglyphs:item/amethyst_casket_charged")
    item_def("casket_radiant", "questglyphs:item/amethyst_casket_radiant")


if __name__ == "__main__":
    gen_amethysts()
    gen_station_textures()
    gen_stations()
    gen_icon_runes()
    gen_trims()
    gen_furniture_items()
    # gen_layers()  # візерунки на броні вимкнено (рішення після тесту 1.0.2)
    print("done")
