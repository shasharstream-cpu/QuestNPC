"""Менгір відродження: текстури, Java-модель (questnpc:block/menhir) і прев'ю.
Запуск: python3 tools/menhir/gen_menhir.py resourcepack  (з кореня репозиторію), потім перенести menhir_bedrock_model.json у tools/menhir/"""
import json, os, random, sys
from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else "/tmp/menhir"
NS = os.path.join(OUT, "assets", "questnpc")
TEX = os.path.join(NS, "textures", "block")


def hx(s, a=255):
    s = s.lstrip('#')
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (a,)


STONE = ["#1c1a20", "#2b2830", "#3a3640", "#4a4552", "#5e5868", "#726b7c"]
MOSS = ["#1f2a16", "#2f4020", "#3f5a2a", "#577a36"]
GLOW = ["#3a1468", "#7a34d0", "#b886ff", "#e8d4ff", "#ffffff"]


def save(im, name):
    os.makedirs(TEX, exist_ok=True)
    im.save(os.path.join(TEX, name + ".png"))


def stone(seed, moss_rows=0):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = r.choice([1, 2, 2, 2, 3, 3, 4])
            # тріщини
            if (x + 2 * y + seed) % 13 == 0 and r.random() < 0.6:
                v = 0
            c = STONE[v]
            if y >= 16 - moss_rows and r.random() < 0.55 + 0.1 * (y - (16 - moss_rows)):
                c = MOSS[r.choice([0, 1, 2, 2, 3])]
            im.putpixel((x, y), hx(c))
    return im


# руни Основ: вертикальний ряд знаків
RUNE_ROWS = [
    "..#..", ".#.#.", "#...#", ".#.#.", "..#..", ".....",
    "#####", "..#..", ".#.#.", "#...#", ".....",
    ".###.", "#...#", "#.#.#", "#...#", ".###.",
]


def rune_overlay():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    ox, oy = 5, 0
    for y, row in enumerate(RUNE_ROWS):
        for x, ch in enumerate(row):
            if ch == "#":
                im.putpixel((ox + x, oy + y), hx(GLOW[3]))
                # ореол
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    px, py = ox + x + dx, oy + y + dy
                    if 0 <= px < 16 and 0 <= py < 16 and im.getpixel((px, py))[3] == 0:
                        im.putpixel((px, py), hx(GLOW[1], 200))
    return im


def rune_on_stone(seed):
    base = stone(seed)
    base.alpha_composite(rune_overlay())
    return base


def crystal():
    r = random.Random(9)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = [0, 1, 1, 2, 3, 2, 1, 0, 1, 2, 2, 3, 3, 2, 1, 0][x] + (1 if y < 3 else 0)
            if r.random() < 0.08:
                v += 1
            im.putpixel((x, y), hx(GLOW[max(0, min(4, v))]))
    return im


def gen_textures():
    save(stone(1), "menhir_stone")
    save(stone(2, moss_rows=5), "menhir_stone_moss")
    save(stone(3), "menhir_top")
    save(rune_overlay(), "menhir_rune")
    save(rune_on_stone(4), "menhir_rune_stone")
    save(crystal(), "menhir_crystal")


def box(f, t, tex, faces=None, rot=None, emit=0, shade=True):
    x0, y0, z0 = f
    x1, y1, z1 = t
    uvy = lambda a, b: [16 - min(16, b - 16 * int(b > 16)) if b <= 16 else 0, 0]
    uv = {"north": [16 - x1, 16 - (y1 % 16 or 16), 16 - x0, 16 - (y0 % 16)],
          "south": [x0, 16 - (y1 % 16 or 16), x1, 16 - (y0 % 16)],
          "east": [16 - z1, 16 - (y1 % 16 or 16), 16 - z0, 16 - (y0 % 16)],
          "west": [z0, 16 - (y1 % 16 or 16), z1, 16 - (y0 % 16)],
          "up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0]}
    el = {"from": list(f), "to": list(t), "faces": {}}
    for fc in (faces or uv.keys()):
        tx = tex[fc] if isinstance(tex, dict) else tex
        u = [max(0, min(16, v)) for v in uv[fc]]
        if (tx in ("rune", "rune_stone") and fc in ("north", "south")) or tx == "crystal":
            u = [0, 0, 16, 16]
        if u[1] > u[3]:
            u[1], u[3] = u[3], u[1]
        el["faces"][fc] = {"uv": u, "texture": "#" + tx}
    if rot:
        el["rotation"] = {"angle": rot, "axis": "y", "origin": [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2]}
    if emit:
        el["light_emission"] = emit
    if not shade:
        el["shade"] = False
    return el


def body_tex(front="stone"):
    return {"north": front, "south": front, "east": "stone", "west": "stone", "up": "top", "down": "stone"}


def elements(bedrock=False):
    """Висота 30 пікселів (Bedrock не дає блок вищий за 30)."""
    lo = "moss"
    runes = "rune_stone" if bedrock else "stone"
    el = [
        # кам'яний поріг і уламки
        box((0.5, 0, 1), (15.5, 1.5, 15), {"north": lo, "south": lo, "east": lo, "west": lo, "up": "moss", "down": "stone"}),
        box((1.5, 1.5, 11.5), (4.5, 3, 14.5), "stone", rot=22.5),
        box((11.5, 1.5, 1.5), (14, 2.5, 4), "stone", rot=-22.5),
        # тіло менгіра: звужується догори, трохи «криве»
        box((3.5, 1.5, 4), (12.5, 10, 12), {"north": lo, "south": lo, "east": lo, "west": lo, "up": "top", "down": "stone"}),
        box((4, 10, 4.5), (12, 18, 11.5), body_tex(runes)),
        box((4.5, 18, 5), (11.5, 24, 11), body_tex(runes)),
        box((5.5, 24, 5.5), (10.5, 27.5, 10.5), body_tex()),
        box((6.5, 27.5, 6.5), (9.5, 29, 9.5), "top"),
        # аметистові кристали біля підніжжя
        box((2.5, 1.5, 2.5), (4.5, 6, 4.5), "crystal", rot=22.5, emit=10),
        box((12, 1.5, 10.5), (13.5, 4.5, 12), "crystal", rot=-22.5, emit=10),
        box((10.5, 1.5, 12.5), (12, 3.5, 14), "crystal", rot=22.5, emit=10),
        # сяйний кристал-вістря на вершині
        box((7, 29, 7), (9, 30, 9), "crystal", emit=15, shade=False),
    ]
    if not bedrock:
        # світні руни - тонкі накладки над північною й південною гранями (Java: light_emission)
        for (y0, y1, x0, x1, zn, zs) in ((10, 18, 4, 12, 4.5, 11.5), (18, 24, 4.5, 11.5, 5, 11)):
            el.append(box((x0, y0, zn - 0.05), (x1, y1, zn - 0.05), "rune", faces=["north"], emit=15, shade=False))
            el.append(box((x0, y0, zs + 0.05), (x1, y1, zs + 0.05), "rune", faces=["south"], emit=15, shade=False))
    return el


TEXTURES = {"stone": "menhir_stone", "moss": "menhir_stone_moss", "top": "menhir_top", "rune": "menhir_rune",
            "rune_stone": "menhir_rune_stone", "crystal": "menhir_crystal"}

DISPLAY = {"gui": {"rotation": [30, 225, 0], "translation": [0, -3, 0], "scale": [0.4, 0.4, 0.4]},
           "ground": {"translation": [0, 3, 0], "scale": [0.2, 0.2, 0.2]},
           "fixed": {"scale": [0.5, 0.5, 0.5]},
           "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.25, 0.25, 0.25]},
           "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.3, 0.3, 0.3]}}


def model(bedrock=False):
    used = set()
    els = elements(bedrock)
    for e in els:
        for fc in e["faces"].values():
            used.add(fc["texture"].lstrip("#"))
    t = {k: "questnpc:block/" + TEXTURES[k] for k in TEXTURES if k in used}
    t["particle"] = "questnpc:block/menhir_stone"
    return {"textures": t, "elements": els, "display": DISPLAY}


def write_java():
    m = model(False)
    d = os.path.join(NS, "models", "block")
    os.makedirs(d, exist_ok=True)
    json.dump(m, open(os.path.join(d, "menhir.json"), "w"), indent=1)
    di = os.path.join(NS, "items")
    os.makedirs(di, exist_ok=True)
    json.dump({"model": {"type": "minecraft:model", "model": "questnpc:block/menhir"}}, open(os.path.join(di, "menhir.json"), "w"), indent=1)
    return m


if __name__ == "__main__":
    gen_textures()
    write_java()
    json.dump(model(True), open(os.path.join(OUT, "menhir_bedrock_model.json"), "w"), indent=1)
    print("ok", OUT)
