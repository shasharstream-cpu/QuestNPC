"""Стіл Заклинача: камʼяний вівтар з аметистовими кристалами по кутах і рунічним колом на стільниці.
Пише модель assets/questglyphs/models/block/spell_table.json і текстури textures/block/spell_table_*.png.
Запуск: python3 tools/gen_altar.py [тека_превʼю]  (з теки addons/QuestGlyphs)."""
import json, math, os, random, sys
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QG = os.path.join(ROOT, "resourcepack", "assets", "questglyphs")


def hx(s):
    s = s.lstrip('#')
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def mix(a, b, t):
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3))


def tex_stone(seed, tint="#2c2834"):
    random.seed(seed)
    im = Image.new("RGBA", (16, 16))
    base, mortar, hi = hx(tint), hx("#17141c"), hx("#453f52")
    for y in range(16):
        row = y // 4
        for x in range(16):
            off = 4 if row % 2 else 0
            if y % 4 == 3 or (x + off) % 8 == 7:
                c = mortar
            else:
                v = random.randint(-6, 6)
                c = tuple(max(0, min(255, base[i] + v)) for i in range(3))
                if y % 4 == 0:
                    c = mix(c, hi, 0.35)
            im.putpixel((x, y), c + (255,))
    return im


def tex_carve():
    im = tex_stone("carve")
    glow, core = hx("#8a4ad8"), hx("#d8b8ff")
    # вертикальна руна Альгіз + обрамлення
    pts = [(7, y) for y in range(2, 14)] + [(8, y) for y in range(2, 14)]
    pts += [(6, 5), (5, 4), (4, 3), (9, 5), (10, 4), (11, 3)]
    for (x, y) in pts:
        im.putpixel((x, y), (core if x in (7, 8) and y % 3 else glow) + (255,))
    for y in range(16):
        im.putpixel((0, y), hx("#1c1924") + (255,))
        im.putpixel((15, y), hx("#1c1924") + (255,))
    return im


def tex_top():
    random.seed("top")
    im = Image.new("RGBA", (16, 16))
    base = hx("#24202c")
    for y in range(16):
        for x in range(16):
            v = random.randint(-5, 5)
            im.putpixel((x, y), tuple(max(0, base[i] + v) for i in range(3)) + (255,))
    glow, core, dim = hx("#9a5ae8"), hx("#e4ccff"), hx("#4a2a6a")
    for a in range(96):
        ang = a / 96 * 2 * math.pi
        x, y = round(7.5 + math.cos(ang) * 6.3), round(7.5 + math.sin(ang) * 6.3)
        im.putpixel((x, y), glow + (255,))
    for a in range(64):
        ang = a / 64 * 2 * math.pi
        x, y = round(7.5 + math.cos(ang) * 4.6), round(7.5 + math.sin(ang) * 4.6)
        im.putpixel((x, y), dim + (255,))
    # три гнізда для сигілів (трикутник) і центр
    for k in range(3):
        ang = -math.pi / 2 + k * 2 * math.pi / 3
        cx, cy = round(7.5 + math.cos(ang) * 4.6), round(7.5 + math.sin(ang) * 4.6)
        for dx, dy in ((0, 0), (1, 0), (0, 1), (1, 1)):
            im.putpixel((min(15, cx + dx - 0), min(15, cy + dy - 0)), core + (255,))
    for dx, dy in ((7, 7), (8, 7), (7, 8), (8, 8)):
        im.putpixel((dx, dy), core + (255,))
    for dx, dy in ((7, 5), (8, 5), (5, 7), (5, 8), (10, 7), (10, 8), (7, 10), (8, 10)):
        im.putpixel((dx, dy), glow + (255,))
    # край
    for i in range(16):
        for p in ((i, 0), (i, 15), (0, i), (15, i)):
            im.putpixel(p, hx("#3a2f48") + (255,))
    return im


def tex_trim():
    random.seed("trim")
    im = Image.new("RGBA", (16, 16))
    a, b, g = hx("#3a2c4c"), hx("#251c32"), hx("#b07aff")
    for y in range(16):
        for x in range(16):
            c = a if y % 4 < 2 else b
            v = random.randint(-4, 4)
            c = tuple(max(0, c[i] + v) for i in range(3))
            if y % 4 == 1 and x % 4 == 1:
                c = g
            im.putpixel((x, y), c + (255,))
    return im


def tex_crystal():
    im = Image.new("RGBA", (16, 16))
    cols = [hx("#5a2a9a"), hx("#8a4ad8"), hx("#b07aff"), hx("#e8d4ff")]
    for y in range(16):
        for x in range(16):
            k = 1 if x < 5 else 2 if x < 11 else 0
            if (x + y) % 7 == 0:
                k = 3
            im.putpixel((x, y), cols[k] + (255,))
    return im


TEX = {"stone": tex_stone("stone"), "carve": tex_carve(), "top": tex_top(), "trim": tex_trim(), "crystal": tex_crystal()}


def uv(fr, to, face):
    x0, y0, z0 = fr
    x1, y1, z1 = to
    if face in ("north", "south"):
        return [x0, 16 - y1, x1, 16 - y0]
    if face in ("east", "west"):
        return [z0, 16 - y1, z1, 16 - y0]
    return [x0, z0, x1, z1]


def el(fr, to, tex, up=None, down=None, rot=None, shade=True):
    faces = {}
    for f in ("north", "south", "east", "west", "up", "down"):
        t = up if f == "up" and up else down if f == "down" and down else tex
        faces[f] = {"uv": uv(fr, to, f), "texture": "#" + t}
    e = {"from": fr, "to": to, "faces": faces}
    if rot:
        e["rotation"] = rot
    if not shade:
        e["shade"] = False
    return e


def model():
    els = [
        el([1, 0, 1], [15, 2, 15], "stone"),
        el([2, 2, 2], [14, 3, 14], "trim"),
        el([4, 3, 4], [12, 11, 12], "carve", up="stone", down="stone"),
        el([0, 11, 0], [16, 13, 16], "trim", up="top", down="stone"),
    ]
    for cx, cz in ((2, 2), (14, 2), (2, 14), (14, 14)):
        els.append(el([cx - 1, 2, cz - 1], [cx + 1, 11, cz + 1], "stone"))
        r = {"angle": 45, "axis": "y", "origin": [cx, 13, cz]}
        els.append(el([cx - 1, 13, cz - 1], [cx + 1, 17, cz + 1], "crystal", rot=r, shade=False))
        els.append(el([cx - 0.5, 17, cz - 0.5], [cx + 0.5, 18.5, cz + 0.5], "crystal", rot=r, shade=False))
    return {
        "credit": "QuestGlyphs - Стіл Заклинача (вівтар)",
        "textures": {**{k: "questglyphs:block/spell_table_" + k for k in TEX}, "particle": "questglyphs:block/spell_table_stone"},
        "elements": els,
        "display": {
            "gui": {"rotation": [30, 225, 0], "translation": [0, -1, 0], "scale": [0.55, 0.55, 0.55]},
            "ground": {"translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


if __name__ == "__main__":
    tdir = os.path.join(QG, "textures", "block")
    for k, im in TEX.items():
        im.save(os.path.join(tdir, "spell_table_" + k + ".png"))
    m = model()
    with open(os.path.join(QG, "models", "block", "spell_table.json"), "w", encoding="utf-8") as f:
        json.dump(m, f, ensure_ascii=False, indent=2)
    if len(sys.argv) > 1:
        sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
        import numpy as np
        import render
        texs = {k: np.asarray(v.convert("RGBA")).astype(np.float32) for k, v in TEX.items()}
        a = render.render(m, None, size=480, yaw=35, pitch=25, texs=texs, center_y=9)
        b = render.render(m, None, size=480, yaw=-50, pitch=55, texs=texs, center_y=9)
        out = Image.new("RGB", (960, 480))
        out.paste(a, (0, 0))
        out.paste(b, (480, 0))
        out.save(os.path.join(sys.argv[1], "spell_table_altar.png"))
    print("done")
