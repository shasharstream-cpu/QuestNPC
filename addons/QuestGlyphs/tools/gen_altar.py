"""Стіл Заклинача: камʼяний вівтар з аметистовими друзами по кутах, золотою окантовкою і рунічним колом на стільниці.
Текстури 32x32 (вдвічі детальніші за ванільні). Пише модель assets/questglyphs/models/block/spell_table.json
і текстури textures/block/spell_table_*.png. Запуск: python3 tools/gen_altar.py [тека_превʼю]  (з addons/QuestGlyphs)."""
import json, math, os, random, sys
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QG = os.path.join(ROOT, "resourcepack", "assets", "questglyphs")
N = 32


def hx(s):
    s = s.lstrip('#')
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def mix(a, b, t):
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3))


def clamp(c):
    return tuple(max(0, min(255, int(v))) for v in c)


def put(im, x, y, c):
    if 0 <= x < N and 0 <= y < N:
        im.putpixel((x, y), clamp(c) + (255,))


def tex_stone(seed, base="#2e2a36", brick_h=8):
    """Тесані камені: фаска світла згори-зліва, тінь знизу-справа, шум і тріщини."""
    random.seed(seed)
    im = Image.new("RGBA", (N, N))
    b, mortar = hx(base), hx("#141119")
    for y in range(N):
        row = y // brick_h
        off = (brick_h if row % 2 else 0)
        for x in range(N):
            lx = (x + off) % 16
            ly = y % brick_h
            if ly == brick_h - 1 or lx == 15:
                c = mortar
            else:
                v = random.randint(-7, 7)
                c = tuple(b[i] + v for i in range(3))
                if ly == 0 or lx == 0:
                    c = mix(c, (88, 80, 104), 0.45)
                elif ly == brick_h - 2 or lx == 14:
                    c = mix(c, (10, 8, 14), 0.4)
            put(im, x, y, c)
    for _ in range(3):
        x, y = random.randint(2, N - 3), random.randint(2, N - 3)
        for _ in range(random.randint(3, 6)):
            put(im, x, y, (16, 13, 20))
            x += random.choice((-1, 0, 1))
            y += 1
    return im


def tex_trim():
    """Темний аметистовий камінь із золотою смугою й гравіюванням."""
    random.seed("trim")
    im = Image.new("RGBA", (N, N))
    dark, gold, gold_hi, gold_lo = hx("#2a1f38"), hx("#c8962e"), hx("#ffe08a"), hx("#7a5418")
    for y in range(N):
        for x in range(N):
            v = random.randint(-5, 5)
            c = tuple(dark[i] + v for i in range(3))
            band = y % 16
            if band in (5, 6, 7, 8, 9, 10):
                c = gold if band not in (5, 10) else (gold_hi if band == 5 else gold_lo)
                if band in (7, 8) and x % 8 in (2, 3, 4, 5):
                    c = mix(gold, (60, 30, 90), 0.55)
                if band in (7, 8) and x % 8 in (3, 4):
                    c = hx("#b07aff")
            put(im, x, y, c)
    return im


def tex_top():
    """Полірована стільниця: подвійне коло, руни по колу, три гнізда для сигілів, центр для пергаменту."""
    random.seed("top")
    im = Image.new("RGBA", (N, N))
    base = hx("#1f1a27")
    for y in range(N):
        for x in range(N):
            v = random.randint(-4, 4)
            d = math.hypot(x - 15.5, y - 15.5)
            c = tuple(base[i] + v - d * 0.6 for i in range(3))
            put(im, x, y, c)
    glow, core, dim, gold = hx("#9a5ae8"), hx("#f0e0ff"), hx("#4c2c70"), hx("#c8962e")
    for r, col in ((13.2, glow), (12.2, dim), (8.6, glow)):
        for a in range(360):
            ang = math.radians(a)
            put(im, round(15.5 + math.cos(ang) * r), round(15.5 + math.sin(ang) * r), col)
    # руни між колами
    marks = ["#.#", ".#.", "#.#"], ["##.", "#.#", "##."], [".#.", "###", ".#."], ["#..", "##.", "#.#"]
    for k in range(12):
        ang = k / 12 * 2 * math.pi + 0.26
        cx, cy = round(15.5 + math.cos(ang) * 10.7) - 1, round(15.5 + math.sin(ang) * 10.7) - 1
        mk = marks[k % 4]
        for j, row in enumerate(mk):
            for i, ch in enumerate(row):
                if ch == '#':
                    put(im, cx + i, cy + j, mix(glow, core, 0.3))
    # трикутник між гніздами
    pts = []
    for k in range(3):
        ang = -math.pi / 2 + k * 2 * math.pi / 3
        pts.append((15.5 + math.cos(ang) * 8.6, 15.5 + math.sin(ang) * 8.6))
    for k in range(3):
        (x0, y0), (x1, y1) = pts[k], pts[(k + 1) % 3]
        for t in range(40):
            put(im, round(x0 + (x1 - x0) * t / 40), round(y0 + (y1 - y0) * t / 40), dim)
    for (x, y) in pts:
        for dx in range(-2, 3):
            for dy in range(-2, 3):
                if abs(dx) + abs(dy) <= 2:
                    put(im, round(x) + dx, round(y) + dy, core if abs(dx) + abs(dy) <= 1 else glow)
    # центр
    for dx in range(-3, 4):
        for dy in range(-3, 4):
            if abs(dx) + abs(dy) == 3:
                put(im, 15 + dx, 15 + dy, gold)
    put(im, 15, 15, core)
    # золота рамка
    for i in range(N):
        for p in ((i, 0), (i, N - 1), (0, i), (N - 1, i)):
            put(im, p[0], p[1], gold)
        for p in ((i, 1), (i, N - 2), (1, i), (N - 2, i)):
            put(im, p[0], p[1], hx("#5a3c14"))
    return im


def tex_carve():
    """Панель колони: рамка, руна Альгіз, що світиться, і тріщинки світла."""
    im = tex_stone("carve", base="#2a2632", brick_h=16)
    frame, glow, core = hx("#5a3c14"), hx("#8a4ad8"), hx("#e8d4ff")
    for y in range(3, N - 3):
        put(im, 4, y, frame)
        put(im, N - 5, y, frame)
    for x in range(4, N - 4):
        put(im, x, 3, frame)
        put(im, x, N - 4, frame)
    for y in range(7, 26):
        put(im, 15, y, core if y % 4 else glow)
        put(im, 16, y, glow)
    for i in range(5):
        put(im, 14 - i, 11 - i, glow)
        put(im, 17 + i, 11 - i, glow)
        put(im, 14 - i, 10 - i, mix(glow, (20, 10, 30), 0.5))
        put(im, 17 + i, 10 - i, mix(glow, (20, 10, 30), 0.5))
    return im


def tex_crystal():
    """Аметист: темний знизу, сяйливий згори, грані й відблиски."""
    im = Image.new("RGBA", (N, N))
    low, mid, hi, white = hx("#3e1a72"), hx("#8a4ad8"), hx("#c49aff"), hx("#f6ecff")
    for y in range(N):
        t = 1 - y / (N - 1)
        for x in range(N):
            face = 0.15 if x < 10 else 0.0 if x < 22 else -0.2
            c = mix(low, mid, min(1, t * 1.3)) if t < 0.6 else mix(mid, hi, (t - 0.6) / 0.4)
            c = tuple(c[i] * (1 + face) for i in range(3))
            if x in (10, 21):
                c = mix(c, (30, 10, 50), 0.35)
            if (x + 2 * y) % 13 == 0 and t > 0.3:
                c = mix(c, white, 0.6)
            put(im, x, y, c)
    return im


TEX = {"stone": tex_stone("stone"), "trim": tex_trim(), "top": tex_top(), "carve": tex_carve(), "crystal": tex_crystal()}


def uv(fr, to, face):
    x0, y0, z0 = fr
    x1, y1, z1 = to
    if face in ("north", "south"):
        return [x0, 16 - y1, x1, 16 - y0]
    if face in ("east", "west"):
        return [z0, 16 - y1, z1, 16 - y0]
    return [x0, z0, x1, z1]


def el(fr, to, tex, up=None, down=None, rot=None, shade=True, full_uv=False):
    faces = {}
    for f in ("north", "south", "east", "west", "up", "down"):
        t = up if f == "up" and up else down if f == "down" and down else tex
        faces[f] = {"uv": [0, 0, 16, 16] if full_uv else uv(fr, to, f), "texture": "#" + t}
    e = {"from": fr, "to": to, "faces": faces}
    if rot:
        e["rotation"] = rot
    if not shade:
        e["shade"] = False
    return e


def trim_el(fr, to):
    """Золота смуга: на боках - смуга з текстури trim (рядки 5-10 з 16), згори й знизу - камінь."""
    e = el(fr, to, "trim", up="stone", down="stone")
    for f in ("north", "south", "east", "west"):
        u = e["faces"][f]["uv"]
        e["faces"][f]["uv"] = [u[0], 2.25, u[2], 5.25]
    return e


def model():
    els = [
        el([0.5, 0, 0.5], [15.5, 1.5, 15.5], "stone"),
        trim_el([1.5, 1.5, 1.5], [14.5, 3, 14.5]),
        el([4, 3, 4], [12, 10, 12], "carve", up="stone", down="stone", full_uv=True),
        trim_el([3.5, 10, 3.5], [12.5, 11, 12.5]),
        trim_el([0, 11, 0], [16, 12.5, 16]),
    ]
    els[-1]["faces"]["up"] = {"uv": [0, 0, 16, 16], "texture": "#top"}
    # рамка-бортик по краю стільниці
    for fr, to in (([0, 12.5, 0], [16, 13, 1]), ([0, 12.5, 15], [16, 13, 16]), ([0, 12.5, 1], [1, 13, 15]), ([15, 12.5, 1], [16, 13, 15])):
        els.append(trim_el(fr, to))
    for cx, cz in ((2.25, 2.25), (13.75, 2.25), (2.25, 13.75), (13.75, 13.75)):
        # колона з базою й капітеллю
        els.append(el([cx - 1.25, 1.5, cz - 1.25], [cx + 1.25, 2.5, cz + 1.25], "stone"))
        els.append(el([cx - 1, 2.5, cz - 1], [cx + 1, 10, cz + 1], "stone"))
        els.append(trim_el([cx - 1.4, 10, cz - 1.4], [cx + 1.4, 11, cz + 1.4]))
        # друза: великий кристал + тонкий вершок + два бічні уламки
        out_x = -1 if cx < 8 else 1
        out_z = -1 if cz < 8 else 1
        r = {"angle": 45, "axis": "y", "origin": [cx, 13, cz]}
        els.append(el([cx - 0.9, 12.5, cz - 0.9], [cx + 0.9, 17.5, cz + 0.9], "crystal", rot=r, shade=False, full_uv=True))
        els.append(el([cx - 0.45, 17.5, cz - 0.45], [cx + 0.45, 19, cz + 0.45], "crystal", rot=r, shade=False, full_uv=True))
        rx = {"angle": 22.5 * out_z, "axis": "x", "origin": [cx, 12.5, cz + out_z * 0.6]}
        els.append(el([cx - 0.5, 12.5, cz + out_z * 0.6 - 0.5], [cx + 0.5, 15.5, cz + out_z * 0.6 + 0.5], "crystal", rot=rx, shade=False, full_uv=True))
        rz = {"angle": -22.5 * out_x, "axis": "z", "origin": [cx + out_x * 0.6, 12.5, cz]}
        els.append(el([cx + out_x * 0.6 - 0.4, 12.5, cz - 0.4], [cx + out_x * 0.6 + 0.4, 14.8, cz + 0.4], "crystal", rot=rz, shade=False, full_uv=True))
    return {
        "credit": "QuestGlyphs - Стіл Заклинача (вівтар)",
        "texture_size": [32, 32],
        "textures": {**{k: "questglyphs:block/spell_table_" + k for k in TEX}, "particle": "questglyphs:block/spell_table_stone"},
        "elements": els,
        "display": {
            "gui": {"rotation": [30, 225, 0], "translation": [0, -1.5, 0], "scale": [0.55, 0.55, 0.55]},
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
        a = render.render(m, None, size=560, yaw=35, pitch=22, texs=texs, center_y=9.5)
        b = render.render(m, None, size=560, yaw=-50, pitch=55, texs=texs, center_y=9.5)
        out = Image.new("RGB", (1120, 560))
        out.paste(a, (0, 0))
        out.paste(b, (560, 0))
        out.save(os.path.join(sys.argv[1], "spell_table_altar.png"))
    print("done")
