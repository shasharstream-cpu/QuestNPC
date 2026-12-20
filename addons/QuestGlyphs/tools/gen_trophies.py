"""Іконки трофеїв іллагерів 16x16 (компоненти сильних заклинань). Пише textures/item/comp_*.png, моделі й items
у resourcepack/assets/questmagic. Запуск: python3 -B tools/gen_trophies.py [превʼю.png]  (з addons/QuestGlyphs)."""
import json, math, os, random, sys
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QM = os.path.join(ROOT, "resourcepack", "assets", "questmagic")


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def shade(c, d):
    return tuple(max(0, min(255, v + d)) for v in c[:3]) + (c[3],)


def outline(im, col=(20, 14, 18, 255)):
    px = im.load()
    out = im.copy()
    po = out.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3] == 0:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < 16 and 0 <= ny < 16 and px[nx, ny][3] > 0 and px[nx, ny] != col:
                        po[x, y] = col
                        break
    return out


def banner_shred():
    random.seed(1)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); p = im.load()
    cloth, dark = hx("#d8d4cc"), hx("#1e2a2a")
    for y in range(2, 15):
        for x in range(4, 12):
            ragged = y > 10 and random.random() < (y - 10) * 0.22
            if not ragged:
                p[x, y] = shade(cloth, random.randint(-14, 8) - (x - 4) * 2)
    for x in range(3, 13):
        p[x, 1] = hx("#6a4a2a"); p[x, 2] = hx("#4a321c")
    # зловісний візерунок: чорна смуга і «обличчя» іллагера
    for y in range(4, 10):
        for x in range(5, 11):
            if y in (4, 5) or (y == 7 and x in (6, 9)) or (y == 9 and 6 <= x <= 9):
                p[x, y] = shade(dark, random.randint(-6, 6))
    for x in (6, 9):
        p[x, 6] = hx("#3a8a8a")
    return outline(im)


def vial(liquid, glow, seed, round_=False):
    random.seed(seed)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); p = im.load()
    glass = (200, 220, 230, 150)
    cx = 7.5
    for y in range(4, 15):
        w = 1.6 if y < 7 else (4.3 if round_ else 2.6)
        if round_ and y >= 7:
            w = 4.4 * math.sqrt(max(0, 1 - ((y - 10.5) / 4.6) ** 2)) + 0.6
        for x in range(16):
            if abs(x - cx) <= w:
                edge = abs(x - cx) > w - 1
                if y >= 8 and not edge:
                    p[x, y] = shade(liquid, random.randint(-12, 10) - (x - 6) * 3)
                else:
                    p[x, y] = glass
    for y in (2, 3):
        for x in (6, 7, 8, 9):
            p[x, y] = shade(hx("#7a5230"), -10 * (y - 2))
    p[6, 9] = glow; p[6, 10] = shade(glow, -30)
    if round_:
        p[9, 11] = hx("#7cf07a"); p[8, 12] = hx("#5ad05a")
    return outline(im)


def vex_wing():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); p = im.load()
    base = hx("#b8d4f0")
    for y in range(16):
        for x in range(16):
            u, v = x - 3, y - 2
            if 0 <= u and 0 <= v and u * 0.9 + v * 0.55 < 11 and v < 12 and u < 11 and v > u * 0.25 - 1:
                vein = (u + v) % 4 == 0
                p[x, y] = shade(base, (-40 if vein else 0) - v * 4 + u * 2)
    for i in range(9):
        p[3 + i, 2 + i // 3] = hx("#e8f4ff")
    return outline(im)


def fang():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); p = im.load()
    bone = hx("#e8dfc0")
    for t in range(60):
        a = t / 59
        x = 4 + a * 7 + math.sin(a * 3.1) * 1.5
        y = 2 + a * 12
        w = 2.6 * (1 - a) + 0.4
        for dx in range(-3, 4):
            xx = int(round(x + dx * 0.5))
            if abs(dx * 0.5) <= w and 0 <= xx < 16:
                p[xx, int(y)] = shade(bone, int(-dx * 8 - a * 30))
    for x in range(3, 9):
        p[x, 2] = hx("#8a2020"); p[x, 3] = shade(hx("#8a2020"), -20)
    return outline(im)


def horn():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); p = im.load()
    base, tip = hx("#6a5a46"), hx("#d8cbb0")
    for t in range(80):
        a = t / 79
        ang = math.pi * (0.95 - a * 0.85)
        x = 8 + math.cos(ang) * 6
        y = 12 - math.sin(ang) * 8 + a * 2
        w = 2.4 * (1 - a) + 0.4
        col = tuple(int(base[i] * (1 - a) + tip[i] * a) for i in range(3)) + (255,)
        for dy in range(-3, 4):
            yy = int(round(y + dy * 0.5))
            if abs(dy * 0.5) <= w and 0 <= yy < 16 and 0 <= int(x) < 16:
                ring = int(a * 10) % 2 == 0 and a < 0.7
                p[int(x), yy] = shade(col, (-25 if ring else 0) - dy * 6)
    return outline(im)


ICONS = {
    "banner_shred": banner_shred,
    "vindicator_blood": lambda: vial(hx("#7a0e14"), hx("#e04050"), 2),
    "witch_brew": lambda: vial(hx("#5a2a8a"), hx("#c08aff"), 3, round_=True),
    "vex_wing": vex_wing,
    "evoker_fang": fang,
    "ravager_horn": horn,
}

if __name__ == "__main__":
    for k, fn in ICONS.items():
        n = "comp_" + k
        os.makedirs(os.path.join(QM, "textures", "item"), exist_ok=True)
        fn().save(os.path.join(QM, "textures", "item", n + ".png"))
        with open(os.path.join(QM, "models", "item", n + ".json"), "w", encoding="utf-8") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "questmagic:item/" + n}}, f, indent=2)
        with open(os.path.join(QM, "items", n + ".json"), "w", encoding="utf-8") as f:
            json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/" + n}}, f, indent=2)
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (6 * 112, 112), (40, 34, 46, 255))
        for i, fn in enumerate(ICONS.values()):
            sheet.alpha_composite(fn().resize((96, 96), Image.NEAREST), (i * 112 + 8, 8))
        sheet.save(sys.argv[1])
    print("trophies:", len(ICONS))
