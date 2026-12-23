"""Валькірія: крилата воїтелька Совіло. Срібний обладунок із золотим оздобленням, синя туніка, крилатий шолом,
світла коса, білі крила за спиною. Спис у правій руці, круглий щит із сонцем - у лівій (хват за руків'я в центрі)."""
import json, math, random, uuid, base64, io, sys
import numpy as np
from PIL import Image
random.seed(21)
U = lambda: str(uuid.uuid4())
def hx(s): s = s.lstrip('#'); return np.array([int(s[i:i+2], 16) for i in (0, 2, 4)], float)
MATS = ["steel", "steel2", "gold", "gold2", "tunic", "tunic2", "leather", "skin", "skin2", "eye", "hair", "hair2",
        "feather", "feather2", "feather3", "tip", "wood", "blade", "shield", "shield2", "sun", "boot", "lip", "glow",
        "mail", "white", "lash", "fur", "strap", "rivet", "plank", "plank2", "nose", "blush", "grip", "ribbon", "steel3", "feather4", "aura", "aura2", "halo", "halo2", "shaft"]
T = np.zeros((128, 128, 4), np.uint8)
def tile(i): return (i % 8) * 16, (i // 8) * 16
def paint(name, fn):
    sx, sy = tile(MATS.index(name))
    for y in range(16):
        for x in range(16):
            c = fn(x, y)
            T[sy + y, sx + x] = list(np.clip(c[:3], 0, 255).astype(int)) + [c[3] if len(c) > 3 else 255]
n = lambda: random.uniform(-1, 1)
paint("steel", lambda x, y: hx("#c4cad4") + 8 * n() + (30 if y in (0, 1) else 0) - (25 if y == 15 else 0))
paint("steel2", lambda x, y: hx("#8a92a0") + 8 * n() - (15 if (x + y) % 4 == 0 else 0))
paint("gold", lambda x, y: hx("#e0b040") + 10 * n() + (35 if y < 2 else 0))
paint("gold2", lambda x, y: hx("#a87820") + 8 * n())
paint("tunic", lambda x, y: hx("#2e4a92") + 6 * n() - (14 if x % 4 == 0 else 0))
paint("tunic2", lambda x, y: hx("#1e2f62") + 6 * n())
paint("leather", lambda x, y: hx("#7a5232") + 8 * n() - (18 if y % 4 == 0 else 0))
paint("skin", lambda x, y: hx("#eccab0") + 4 * n())
paint("skin2", lambda x, y: hx("#d0a488") + 4 * n())
paint("eye", lambda x, y: hx("#5ab8ff") + 6 * n())
paint("lip", lambda x, y: hx("#c07070"))
paint("hair", lambda x, y: hx("#f2d68a") + 10 * n() - (25 if x % 3 == 0 else 0))
paint("hair2", lambda x, y: hx("#c8a050") + 8 * n())
paint("feather", lambda x, y: hx("#f6f6f2") + 6 * n() - (18 if x == 7 else 0) - (10 if (x + y) % 5 == 0 else 0))
paint("feather2", lambda x, y: hx("#dfe2e8") + 6 * n() - (18 if x == 7 else 0))
paint("feather3", lambda x, y: hx("#f4e6bc") + 6 * n())
paint("tip", lambda x, y: hx("#c8ccd8") + 8 * n())
paint("wood", lambda x, y: hx("#8c6a44") + 8 * n() - (16 if y % 5 == 0 else 0))
paint("blade", lambda x, y: hx("#e6eef6") + 6 * n() + (20 if x in (7, 8) else 0))
paint("shield", lambda x, y: hx("#f0ece0") + 6 * n() - (12 if x % 4 == 0 else 0))
paint("shield2", lambda x, y: hx("#2e4a92") + 6 * n())
paint("sun", lambda x, y: hx("#ffc83a") + 10 * n() + (40 if 5 < x < 10 and 5 < y < 10 else 0))
paint("boot", lambda x, y: hx("#4a3220") + 8 * n())
paint("glow", lambda x, y: hx("#fff2b0") + 8 * n())
paint("mail", lambda x, y: hx("#9aa2b0") - (45 if (x + (y % 2)) % 2 == 0 else 0) + 6 * n())
paint("white", lambda x, y: hx("#f4f4f6"))
paint("lash", lambda x, y: hx("#5a4028"))
paint("fur", lambda x, y: hx("#d8cbb4") + 18 * n() - (30 if (x * 5 + y * 3) % 4 == 0 else 0))
paint("strap", lambda x, y: hx("#4e3420") + 6 * n() + (30 if y % 4 == 1 and x % 2 == 0 else 0))
paint("rivet", lambda x, y: hx("#f0e0a0") + 8 * n())
paint("plank", lambda x, y: hx("#2e4a92") + 8 * n() - (30 if x % 4 == 0 else 0))
paint("plank2", lambda x, y: hx("#ece6d4") + 8 * n() - (30 if x % 4 == 0 else 0))
paint("nose", lambda x, y: hx("#dfb89c") + 3 * n())
paint("blush", lambda x, y: hx("#e8a898"))
paint("grip", lambda x, y: hx("#5e3e26") + (28 if (x + y) % 3 == 0 else 0))
paint("ribbon", lambda x, y: hx("#c8303a") + 8 * n())
paint("steel3", lambda x, y: hx("#dfe4ec") + 6 * n() + (20 if x in (0, 15) else 0))
paint("feather4", lambda x, y: hx("#b8bccc") + 6 * n() - (14 if x == 7 else 0))
# чарівні кінчики крил: від перлинного до сяйва, із зоряним пилом
paint("aura", lambda x, y: hx("#e8fbff") * (1 - y / 22) + hx("#7fe0ff") * (y / 22) + 6 * n() + (60 if (x * 7 + y * 3) % 23 == 0 else 0))
paint("aura2", lambda x, y: hx("#f6ecff") * (1 - y / 22) + hx("#c49cff") * (y / 22) + 6 * n() + (60 if (x * 5 + y * 7) % 19 == 0 else 0))
# напівпрозоре сяйво за маховими пір'ями
paint("halo", lambda x, y: list(hx("#bff2ff") + 10 * n()) + [int(70 + 50 * (y / 15)) if (x + y) % 7 else 40])
paint("halo2", lambda x, y: list(hx("#e6d2ff") + 10 * n()) + [int(60 + 50 * (y / 15)) if (x * 3 + y) % 7 else 35])
# стрижень пера: золото з перлинним відблиском
paint("shaft", lambda x, y: hx("#ffe9a8") + 8 * n() + (30 if x % 3 == 0 else 0))
_here = __import__("os").path.dirname(__import__("os").path.abspath(__file__))
exec(open(_here + "/helpers.py").read())
exec(open(sys.argv[2] if len(sys.argv) > 2 else _here + "/body2.py").read())
exec(open(_here + "/tail.py").read())
