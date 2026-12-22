"""Анімації Заблудлого (animkit). python3 lost_anims.py <вхід.bbmodel> <вихід.bbmodel>"""
import sys, json, math
sys.path.insert(0, __import__("os").path.dirname(__file__))
from animkit import *
Z = (0, 0, 0)
def K(*p): return keys(list(p))
X = lambda f: (lambda t: (f(t), 0.0, 0.0))

# спокій: згорблений, дихає, роздивляється, ліхтар ледь гойдається
L = 4.0
idle = {
    "body": {"rotation": wave(1.5, L, axis=0, offset=-6)},
    "head": {"rotation": add(noise(14, L, 0.3, axis=1), noise(4, L, 1.1, axis=0), const(-4, 0, 0))},
    "lantern": {"rotation": lag(add(wave(5, L, axis=2), wave(3, L * 0.5, axis=0)), 0.4, L)},
    "arms": {"rotation": wave(1.5, L, 0.8)},
    "root": {"position": lambda t: (0, -0.1 + 0.1 * math.cos(2 * math.pi * t / L), 0)},
}
# хода: повільне шаркання без колін (ноги віладжера), тіло перевалюється, ліхтар розгойдується із запізненням
W = 1.4
P = lambda t: 2 * math.pi * t / W
walk = {
    "leg_l": {"rotation": X(lambda t: 18 * math.sin(P(t)))},
    "leg_r": {"rotation": X(lambda t: -18 * math.sin(P(t)))},
    "body": {"rotation": lambda t: (-9 + 1.5 * math.cos(2 * P(t)), 3 * math.sin(P(t)), 3.5 * math.sin(P(t)))},
    "head": {"rotation": lambda t: (-3 - 2 * math.cos(2 * P(t) - 0.6), -3 * math.sin(P(t)), -2 * math.sin(P(t) - 0.5))},
    "root": {"position": lambda t: (0, -0.25 * (1 - math.cos(2 * P(t))), 0)},
    "lantern": {"rotation": lambda t: (12 * math.sin(P(t) - 1.3), 0, 9 * math.sin(P(t) - 1.0))},
    "arms": {"rotation": X(lambda t: 2 * math.sin(2 * P(t) - 0.8))},
}
# морозний подих: руки розгортаються в боки, голова вгору - вдих, потім уперед - видих
breath = {
    "arm_l": {"rotation": K((0, Z), (0.35, (-25, 0, 55)), (0.9, (-25, 0, 55)), (1.3, Z))},
    "arm_r": {"rotation": K((0, Z), (0.35, (-25, 0, -55)), (0.9, (-25, 0, -55)), (1.3, Z))},
    "head": {"rotation": K((0, Z), (0.35, (18, 0, 0)), (0.5, (-14, 0, 0), "out"), (0.9, (-12, 0, 0)), (1.3, Z))},
    "body": {"rotation": K((0, Z), (0.35, (6, 0, 0)), (0.5, (-14, 0, 0), "out"), (0.9, (-12, 0, 0)), (1.3, Z))},
    "root": {"position": K((0, Z), (0.35, (0, 0.4, 0)), (0.5, (0, -0.3, 0), "out"), (1.3, Z))},
    "lantern": {"rotation": lag(K((0, Z), (0.5, (-30, 0, 0), "out"), (1.3, Z)), 0.1)},
}
# приманка: піднімає ліхтар перед собою, той розгорається
lure = {
    "arm_r": {"rotation": K((0, Z), (0.4, (55, 0, -10)), (1.0, (55, 0, -10)), (1.4, Z))},
    "lantern": {"rotation": K((0, Z), (0.4, (-20, 0, 0)), (1.0, (-20, 0, 0)), (1.4, Z)),
                "position": K((0, Z), (0.4, (-1.5, 6, -4)), (1.0, (-1.5, 6.4, -4)), (1.4, Z))},
    "head": {"rotation": K((0, Z), (0.4, (-8, -10, 0)), (1.0, (-8, -10, 0)), (1.4, Z))},
    "body": {"rotation": K((0, Z), (0.4, (-4, -12, 0)), (1.0, (-4, -12, 0)), (1.4, Z))},
}
# удар: руки розгортаються і б'ють навхрест
attack = {
    "arm_l": {"rotation": K((0, Z), (0.25, (-10, 0, 50)), (0.4, (30, 0, -10), "out"), (0.8, Z))},
    "arm_r": {"rotation": K((0, Z), (0.25, (-10, 0, -50)), (0.4, (30, 0, 10), "out"), (0.8, Z))},
    "body": {"rotation": K((0, Z), (0.25, (6, 0, 0)), (0.4, (-12, 0, 0), "out"), (0.8, Z))},
    "lantern": {"rotation": lag(K((0, Z), (0.4, (-35, 0, 0), "out"), (0.8, Z)), 0.08)},
}
# розсипання на сніг (втеча за спину або смерть)
scatter = {
    "root": {"scale": K((0, (1, 1, 1)), (0.15, (1.1, 0.9, 1.1)), (0.6, (1.6, 0.02, 1.6), "in"))},
    "head": {"rotation": K((0, Z), (0.3, (-25, 0, 0)))},
}
# відтавання: дивиться в небо, руки розгортаються, тане вгору
thaw = {
    "head": {"rotation": K((0, Z), (0.6, (30, 0, 0)), (2.4, (32, 0, 0)))},
    "arm_l": {"rotation": K((0, Z), (0.8, (-35, 0, 35)), (2.4, (-35, 0, 40)))},
    "arm_r": {"rotation": K((0, Z), (0.8, (-35, 0, -35)), (2.4, (-35, 0, -40)))},
    "body": {"rotation": K((0, Z), (0.6, (8, 0, 0)), (2.4, (8, 0, 0)))},
    "root": {"scale": K((0, (1, 1, 1)), (1.2, (1, 1, 1)), (2.4, (0.05, 1.3, 0.05), "in")),
             "position": K((0, Z), (1.2, Z), (2.4, (0, 3, 0), "in"))},
}
ANIMS = {"idle": (L, "loop", idle), "walk": (W, "loop", walk), "attack": (0.8, "once", attack),
         "breath": (1.3, "once", breath), "lure": (1.4, "once", lure), "scatter": (0.6, "hold", scatter),
         "vanish": (0.6, "hold", scatter), "thaw": (2.4, "hold", thaw)}
if __name__ == "__main__":
    bb = json.load(open(sys.argv[1], encoding="utf-8"))
    write_animations(bb, ANIMS)
    json.dump(bb, open(sys.argv[2], "w", encoding="utf-8"))
    print("ok", [a["name"] for a in bb["animations"]])
