"""Червона Троянда Дівчати: об'ємна модель для Java (тримається в руці). Стебло з тереном, два листки
навхрест, чашолистки, зовнішні пелюстки віялом і закручене серце. Ікона в інвентарі - та сама модель."""
import json, math, random
from pathlib import Path
from PIL import Image

random.seed(5)
RP = Path(__file__).resolve().parent.parent / "resourcepack/assets/questmagic"
im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
px = im.load()
def tile(tx, ty, fn):
    for y in range(8):
        for x in range(8):
            c = fn(x, y)
            if c: px[tx * 8 + x, ty * 8 + y] = tuple(max(0, min(255, int(v))) for v in c) + (255,)
j = lambda: random.uniform(-10, 10)
tile(0, 0, lambda x, y: (214 + j() + (24 if y < 2 else 0) - (40 if x in (0, 7) else 0), 40 + j() / 2, 58 + j() / 2))
def spiral(x, y):
    r = math.hypot(x - 3.5, y - 3.5); a = math.atan2(y - 3.5, x - 3.5)
    k = math.sin(a * 2 + r * 1.6)
    return (170 + 50 * k + j(), 22 + 10 * k, 40 + 10 * k)
tile(1, 0, spiral)
tile(2, 0, lambda x, y: (100 + j(), 8, 24))
tile(3, 0, lambda x, y: (46 + j(), 82 + j() + (0 if (x + y * 3) % 5 else -30), 34) if (x + y * 3) % 7 else (120, 70, 40))
def leaf(x, y):
    u = (x - 3.5) / 3.6; v = (y - 3.5) / 2.0
    if u * u + v * v > 1: return None
    vein = abs(y - 3.5) < 0.6
    return (60 + j() + (25 if vein else 0) - (20 if u * u + v * v > .6 else 0), 120 + j() + (25 if vein else 0), 48)
tile(0, 1, leaf)
tile(1, 1, lambda x, y: (44 + j(), 96 + j(), 40))
im.save(RP / "textures/item/comp_lady_rose_3d.png")

T = "#r"
def face(u, v, w=4, h=4): return {"uv": [u, v, u + w, v + h], "texture": T}
def el(fr, to, tile_uv, rot=None, faces=None):
    u, v = tile_uv
    f = faces or {d: face(u, v) for d in ("north", "south", "east", "west", "up", "down")}
    e = {"from": fr, "to": to, "faces": f}
    if rot: e["rotation"] = {"angle": rot[0], "axis": rot[1], "origin": rot[2]}
    return e
P, IN, CORE, STEM, LEAF, SEP = (0, 0), (4, 0), (8, 0), (12, 0), (0, 4), (4, 4)
E = [el([7.5, 0, 7.5], [8.5, 9, 8.5], STEM)]
# терен на стеблі
E += [el([8.5, 3, 7.8], [9.5, 3.4, 8.2], STEM, (45, "z", [8.5, 3, 8])), el([6.5, 5.5, 7.8], [7.5, 5.9, 8.2], STEM, (-45, "z", [7.5, 5.5, 8]))]
# листки - пласкі площини навхрест
lf = {"up": face(*LEAF), "down": face(*LEAF)}
E += [el([8, 4, 6], [13, 4, 10], LEAF, (22.5, "z", [8, 4, 8]), lf), el([3, 6, 6], [8, 6, 10], LEAF, (-22.5, "z", [8, 6, 8]), lf)]
# чашолистки
E += [el([5.5, 8.5, 5.5], [10.5, 9, 10.5], SEP, (45, "y", [8, 8.75, 8]))]
# зовнішні пелюстки - чотири пластини, відкинуті назовні
E += [el([5, 9, 4.5], [11, 13.5, 5.3], P, (22.5, "x", [8, 9, 5.3])),
      el([5, 9, 10.7], [11, 13.5, 11.5], P, (-22.5, "x", [8, 9, 10.7])),
      el([4.5, 9, 5], [5.3, 13.5, 11], P, (-22.5, "z", [5.3, 9, 8])),
      el([10.7, 9, 5], [11.5, 13.5, 11], P, (22.5, "z", [10.7, 9, 8]))]
# серце: два куби навскіс зі спіраллю, темна серединка
E += [el([5.5, 9, 5.5], [10.5, 13, 10.5], IN), el([6.2, 9.5, 6.2], [9.8, 14, 9.8], IN, (45, "y", [8, 11, 8])),
      el([7, 13.6, 7], [9, 14.4, 9], CORE)]
model = {"textures": {"r": "questmagic:item/comp_lady_rose_3d", "particle": "questmagic:item/comp_lady_rose_3d"},
         "texture_size": [32, 32], "elements": E,
         "display": {"gui": {"rotation": [25, -45, 0], "translation": [0, -1, 0], "scale": [0.85, 0.85, 0.85]},
                     "ground": {"translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
                     "fixed": {"rotation": [0, 90, 0], "scale": [0.9, 0.9, 0.9]},
                     "thirdperson_righthand": {"rotation": [0, 90, -10], "translation": [0, 1, 1], "scale": [0.55, 0.55, 0.55]},
                     "thirdperson_lefthand": {"rotation": [0, 90, -10], "translation": [0, 1, 1], "scale": [0.55, 0.55, 0.55]},
                     "firstperson_righthand": {"rotation": [0, -70, 15], "translation": [1, 2, 1], "scale": [0.6, 0.6, 0.6]},
                     "firstperson_lefthand": {"rotation": [0, -70, 15], "translation": [1, 2, 1], "scale": [0.6, 0.6, 0.6]},
                     "head": {"translation": [0, 10, 0]}}}
(RP / "models/item/comp_lady_rose.json").write_text(json.dumps(model, indent=1), encoding="utf-8")
print(len(E), "elements")
