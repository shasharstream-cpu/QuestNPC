"""Ритуальний Вівтар: низький кам'яний жертовник, обплетений корінням гліцинії, з квітучими гронами по кутах,
килимом пелюсток і сімома гніздами для компонентів на стільниці. Текстури 32x32.
Пише assets/questglyphs/models/block/ritual_altar.json і textures/block/ritual_altar_*.png.
Запуск (з addons/QuestGlyphs): python3 tools/gen_ritual_altar.py [тека_превʼю]"""
import json, math, os, random, sys
from PIL import Image
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_altar as ga
from gen_altar import hx, mix, put, N, el, ROOT

QG = os.path.join(ROOT, "resourcepack", "assets", "questglyphs")
CLUSTER = os.path.join(ROOT, "resourcepack", "assets", "questmagic", "textures", "item", "wisteria_cluster.png")


def tex_stone():
    """Старий тесаний камінь з мохом і фіолетовими прожилками."""
    im = ga.tex_stone("ritual", base="#3a3542", brick_h=8)
    random.seed("moss")
    moss, moss2, vein = hx("#4a6a2a"), hx("#6a8e3a"), hx("#9a6ae0")
    for y in range(N):
        for x in range(N):
            if random.random() < 0.10 + 0.25 * (1 - y / N) ** 2:
                put(im, x, y, moss if random.random() < 0.6 else moss2)
    for k in range(3):
        x, y = random.randint(4, 27), random.randint(4, 27)
        for s in range(9):
            put(im, x, y, vein)
            x += random.choice((-1, 0, 1)); y += 1
    return im


def tex_top():
    """Стільниця: килим пелюсток, коло з семи гнізд для компонентів і квітка в центрі."""
    random.seed("rtop")
    im = Image.new("RGBA", (N, N))
    base = hx("#2c2634")
    petals = [hx("#6c44c0"), hx("#9070e0"), hx("#b8a0f4"), hx("#e6d8ff")]
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - 15.5, y - 15.5)
            c = tuple(base[i] + random.randint(-4, 4) - d * 0.4 for i in range(3))
            put(im, x, y, c)
            if d > 12.5 and random.random() < 0.45:
                put(im, x, y, random.choice(petals))
    ring, glow, core, gold = hx("#5a3c8a"), hx("#9a5ae8"), hx("#f0e0ff"), hx("#c8962e")
    for a in range(360):
        ang = math.radians(a)
        put(im, round(15.5 + math.cos(ang) * 11.2), round(15.5 + math.sin(ang) * 11.2), ring)
        put(im, round(15.5 + math.cos(ang) * 5.2), round(15.5 + math.sin(ang) * 5.2), ring)
    # сім гнізд по колу
    for k in range(7):
        ang = -math.pi / 2 + k * 2 * math.pi / 7
        cx, cy = 15.5 + math.cos(ang) * 8.2, 15.5 + math.sin(ang) * 8.2
        for dx in range(-2, 3):
            for dy in range(-2, 3):
                dd = abs(dx) + abs(dy)
                if dd <= 2:
                    put(im, round(cx) + dx, round(cy) + dy, core if dd == 0 else glow if dd == 1 else gold)
    # квітка в центрі
    for k in range(5):
        ang = k * 2 * math.pi / 5
        for r in (1, 2, 3):
            put(im, round(15.5 + math.cos(ang) * r), round(15.5 + math.sin(ang) * r), petals[3 - r] if r < 3 else petals[0])
    put(im, 15, 15, hx("#f6e27a")); put(im, 16, 16, hx("#f6e27a"))
    for i in range(N):
        for p in ((i, 0), (i, N - 1), (0, i), (N - 1, i)):
            put(im, p[0], p[1], hx("#1a1520"))
    return im


def tex_bark():
    """Кора гліцинії: кручені волокна темного дерева."""
    random.seed("bark")
    im = Image.new("RGBA", (N, N))
    cols = [hx("#2a1e14"), hx("#3e2c1e"), hx("#56402c"), hx("#6e5438")]
    for y in range(N):
        for x in range(N):
            v = math.sin((x + y * 0.6) * 0.9) + random.random() * 0.8
            put(im, x, y, cols[max(0, min(3, int((v + 1) * 1.6)))])
    return im


def tex_petal():
    im = Image.open(CLUSTER).convert("RGBA")
    return im


TEX = {"stone": tex_stone(), "top": tex_top(), "bark": tex_bark(), "crystal": ga.tex_crystal(), "petal": tex_petal()}


def plane(fr, to, rot):
    """Схрещена площина з гроном (текстура грона: ліва половина 32x32)."""
    faces = {f: {"uv": [0, 0, 8, 16], "texture": "#petal"} for f in ("north", "south")}
    return {"from": fr, "to": to, "rotation": rot, "shade": False, "faces": faces}


def model():
    els = [
        el([0, 0, 0], [16, 2, 16], "stone"),
        el([2, 2, 2], [14, 7, 14], "stone"),
        el([3, 2, 3], [13, 7, 13], "stone", rot={"angle": 45, "axis": "y", "origin": [8, 4, 8]}),
        el([1, 7, 1], [15, 9, 15], "stone", up="top"),
    ]
    els[-1]["faces"]["up"] = {"uv": [0, 0, 16, 16], "texture": "#top"}
    # корені: обвивають тумбу знизу вгору по кутах
    for cx, cz in ((1.5, 1.5), (14.5, 1.5), (1.5, 14.5), (14.5, 14.5)):
        els.append(el([cx - 1, 0, cz - 1], [cx + 1, 3, cz + 1], "bark"))
        mx = 2.4 if cx < 8 else 13.6
        mz = 2.4 if cz < 8 else 13.6
        els.append(el([mx - 0.8, 3, mz - 0.8], [mx + 0.8, 7.5, mz + 0.8], "bark",
                      rot={"angle": 22.5 if (cx < 8) == (cz < 8) else -22.5, "axis": "y", "origin": [mx, 5, mz]}))
        # грона звисають з країв стільниці
        ox = 0.8 if cx < 8 else 15.2
        oz = 0.8 if cz < 8 else 15.2
        els.append(plane([ox - 2, 1.5, oz], [ox + 2, 9.5, oz], {"angle": 45, "axis": "y", "origin": [ox, 5, oz]}))
        els.append(plane([ox - 2, 1.5, oz], [ox + 2, 9.5, oz], {"angle": -45, "axis": "y", "origin": [ox, 5, oz]}))
    # аметистова корона в центрі
    r = {"angle": 45, "axis": "y", "origin": [8, 9, 8]}
    els.append(el([7.2, 9, 7.2], [8.8, 12.5, 8.8], "crystal", rot=r, shade=False, full_uv=True))
    els.append(el([7.6, 12.5, 7.6], [8.4, 13.8, 8.4], "crystal", rot=r, shade=False, full_uv=True))
    return {
        "credit": "QuestGlyphs - Ритуальний Вівтар",
        "texture_size": [32, 32],
        "textures": {**{k: "questglyphs:block/ritual_altar_" + k for k in TEX}, "particle": "questglyphs:block/ritual_altar_stone"},
        "elements": els,
        "display": {
            "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
            "ground": {"translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


if __name__ == "__main__":
    tdir = os.path.join(QG, "textures", "block")
    for k, im in TEX.items():
        im.save(os.path.join(tdir, "ritual_altar_" + k + ".png"))
    m = model()
    with open(os.path.join(QG, "models", "block", "ritual_altar.json"), "w", encoding="utf-8") as f:
        json.dump(m, f, ensure_ascii=False, indent=2)
    with open(os.path.join(QG, "items", "ritual_altar.json"), "w", encoding="utf-8") as f:
        json.dump({"model": {"type": "minecraft:model", "model": "questglyphs:block/ritual_altar"}}, f, indent=2)
    if len(sys.argv) > 1:
        import numpy as np
        import render
        texs = {k: np.asarray(v.convert("RGBA")).astype(np.float32) for k, v in TEX.items()}
        a = render.render(m, None, size=560, yaw=35, pitch=22, texs=texs, center_y=6)
        b = render.render(m, None, size=560, yaw=-50, pitch=55, texs=texs, center_y=6)
        out = Image.new("RGB", (1120, 560))
        out.paste(a, (0, 0))
        out.paste(b, (560, 0))
        out.save(os.path.join(sys.argv[1], "ritual_altar.png"))
    print("done")
