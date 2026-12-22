"""Заблудлий: житель замеленого села. Основа - силует віладжера, але обмерзла роба, хутряна накидка,
капюшон з бурульками, сіро-блакитна шкіра, світлі очі, ліхтар з крижинкою на ланцюжку з складених рук."""
import json, math, random, uuid, base64, io, sys
import numpy as np
from PIL import Image
random.seed(9)
U = lambda: str(uuid.uuid4())
def hx(s): s = s.lstrip('#'); return np.array([int(s[i:i+2], 16) for i in (0, 2, 4)], float)
MATS = ["robe", "robe2", "hem", "fur", "fur2", "hood", "hood2", "skin", "skin2", "eye", "brow", "ice", "ice2",
        "metal", "glow", "chain", "belt", "boot", "frost", "void", "patch", "rope", "snow", "pupil"]
T = np.zeros((128, 128, 4), np.uint8)
def tile(i): return (i % 8) * 16, (i // 8) * 16
def paint(name, fn):
    sx, sy = tile(MATS.index(name))
    for y in range(16):
        for x in range(16):
            c = fn(x, y)
            T[sy + y, sx + x] = list(np.clip(c[:3], 0, 255).astype(int)) + [c[3] if len(c) > 3 else 255]
n = lambda: random.uniform(-1, 1)
def frosty(base, x, y, amt):
    c = hx(base) + 8 * n()
    if random.random() < amt: c = c * 0.4 + hx("#d8eef8") * 0.6
    return c
paint("robe", lambda x, y: frosty("#5e5048", x, y, 0.02 + (0.3 if y > 12 else 0)) - (12 if x % 4 == 0 else 0))
paint("robe2", lambda x, y: frosty("#463a34", x, y, 0.05) - (10 if y % 5 == 0 else 0))
paint("hem", lambda x, y: frosty("#3e332e", x, y, 0.35) + (25 if y < 2 else 0))
paint("fur", lambda x, y: hx("#c9ccc8") + 18 * n() - (30 if (x * 7 + y * 3) % 5 == 0 else 0))
paint("fur2", lambda x, y: hx("#8e8c84") + 16 * n())
paint("hood", lambda x, y: frosty("#34404e", x, y, 0.03 + (0.25 if y < 2 else 0)) - (10 if x % 5 == 0 else 0))
paint("hood2", lambda x, y: hx("#1c2430") + 6 * n())
paint("skin", lambda x, y: hx("#8fa2ae") + 6 * n() + (30 if random.random() < 0.06 else 0))
paint("skin2", lambda x, y: hx("#5e7080") + 6 * n())
paint("eye", lambda x, y: hx("#d8fbff") + 6 * n())
paint("pupil", lambda x, y: hx("#5ad8ff"))
paint("brow", lambda x, y: hx("#e8f6ff") + 10 * n())
paint("ice", lambda x, y: hx("#a8dcf0") + 12 * n() + (40 if x in (3, 4) else 0))
paint("ice2", lambda x, y: hx("#6eb4d8") + 10 * n())
paint("metal", lambda x, y: hx("#33373e") + 10 * n() + (25 if x in (0, 15) or y in (0, 15) else 0))
paint("glow", lambda x, y: hx("#9ff4ff") + 20 * n() + (40 if 5 < x < 10 and 5 < y < 10 else 0))
paint("chain", lambda x, y: hx("#5a6068") + (40 if y % 3 == 0 else 0))
paint("belt", lambda x, y: hx("#3a2a1e") + 8 * n())
paint("rope", lambda x, y: hx("#8a7450") + 10 * n() + (25 if (x + y) % 3 == 0 else 0))
paint("boot", lambda x, y: frosty("#2a201a", x, y, 0.15))
paint("frost", lambda x, y: hx("#e4f4fb") + 10 * n())
paint("snow", lambda x, y: hx("#f2f8fb") + 6 * n())
paint("void", lambda x, y: hx("#0e1218"))
paint("patch", lambda x, y: frosty("#6a5a40", x, y, 0.1) + (30 if x in (0, 15) or y in (0, 15) else 0))
tex = Image.fromarray(T, "RGBA")
