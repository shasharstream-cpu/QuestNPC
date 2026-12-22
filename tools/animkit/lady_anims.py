"""Анімації Дівчати Трояндового Куща через animkit. Запуск: python3 lady_anims.py <вхід.bbmodel> <вихід.bbmodel>
Знаки «людські»: +X кінцівки - вперед; коліно назад = мінус X на гомілці; корпус уперед = мінус X (він над шарніром),
голова вниз = мінус X; волосся/поли, що летять назад = мінус X. Файл сам переверне знаки під Blockbench/BetterModel."""
import sys, json, math
sys.path.insert(0, __import__("os").path.dirname(__file__))
from animkit import *

THIGH, SHIN = 5.2, 6.8
def F(fn):                    # крива з будь-якої функції f(t) -> (x, y, z)
    return fn
def X(fn):                    # лише X
    return lambda t: (fn(t), 0.0, 0.0)

# ---------------- спокій: подих, голова роздивляється, коса й лоза наздоганяють
L = 3.0
breath = wave(1.2, L, axis=0, offset=-1.5)
idle = {
    "root": {"position": lambda t: (0, -0.12 + 0.12 * math.cos(2 * math.pi * t / L), 0)},
    "body": {"rotation": breath},
    "head": {"rotation": add(noise(9, L, 0.4, axis=1), noise(3, L, 1.3, axis=0), const(-2, 0, 0))},
    "arm_r": {"rotation": wave(2, L, 0.6)},
    "fore_r": {"rotation": wave(3, L, 1.0, offset=14)},
    "sword": {"rotation": wave(2, L, 1.4)},
    "arm_l": {"rotation": add(wave(2, L, 0.2), wave(3, L, 0.9, axis=2))},
    "fore_l": {"rotation": wave(4, L, 0.8, offset=16)},
    "vine": {"rotation": lag(wave(9, L, axis=2), 0.4, L)},
    "braid": {"rotation": lag(add(wave(3, L, axis=2), const(-2, 0, 0)), 0.3, L)},
    "tails": {"rotation": lag(wave(3, L, offset=-2), 0.35, L)},
    "leg_l": {"rotation": const(2)}, "shin_l": {"rotation": const(-4)},
    "leg_r": {"rotation": const(2)}, "shin_r": {"rotation": const(-4)},
    "fall": {"rotation": keys([(0, (0, 0, 0)), (L, (0, -360, 0), "lin")])},
}

# ---------------- хода: протифаза рук і ніг, коліно згинається на перенесенні, тіло пружинить двічі за крок
W = 1.0
P = lambda t: 2 * math.pi * t / W
knee = lambda p: -(5 + 48 * ((1 + math.cos(p + 0.8)) / 2) ** 2)
walk = {
    "root": {"position": lambda t: (0, -0.35 * (1 - math.cos(2 * P(t))), 0)},
    "leg_l": {"rotation": X(lambda t: 28 * math.sin(P(t)))},
    "leg_r": {"rotation": X(lambda t: -28 * math.sin(P(t)))},
    "shin_l": {"rotation": X(lambda t: knee(P(t)))},
    "shin_r": {"rotation": X(lambda t: knee(P(t) + math.pi))},
    "body": {"rotation": lambda t: (-5 + 1.5 * math.cos(2 * P(t)), 7 * math.sin(P(t)), 0)},
    "head": {"rotation": lambda t: (1 - 1.5 * math.cos(2 * P(t) - 0.5), -5 * math.sin(P(t)), 0)},
    "arm_l": {"rotation": X(lambda t: -24 * math.sin(P(t)))},
    "fore_l": {"rotation": X(lambda t: 14 + 20 * max(0.0, -math.sin(P(t) - 0.3)))},
    "arm_r": {"rotation": X(lambda t: 7 * math.sin(P(t)))},
    "fore_r": {"rotation": X(lambda t: 20 + 4 * math.sin(P(t) - 0.4))},
    "sword": {"rotation": X(lambda t: 3 * math.sin(P(t) - 0.8))},
    "tails": {"rotation": X(lambda t: -8 - 5 * (1 + math.sin(2 * P(t) - 1.2)) / 2)},
    "braid": {"rotation": lambda t: (-4 - 3 * (1 + math.sin(2 * P(t) - 1.0)) / 2, 0, 7 * math.sin(P(t) - 1.0))},
    "vine": {"rotation": lambda t: (0, 0, 10 * math.sin(P(t) - 1.2))},
}

def K(*pts):
    return keys(list(pts))
Z = (0, 0, 0)

# ---------------- випад: замах (повільно) -> укол (0.12 с, різко) -> перелёт -> вихід
c = crouch(22, THIGH, SHIN)
thrust = {
    "body": {"rotation": K((0, Z), (0.28, (4, 35, 0)), (0.40, (-14, -25, 0), "out"), (0.52, (-16, -28, 0)), (0.85, Z))},
    "root": {"position": K((0, Z), (0.28, (0, -0.3, 0)), (0.40, (0, -2.2, -2.5), "out"), (0.55, (0, -2.2, -2.7)), (0.85, Z))},
    "arm_r": {"rotation": K((0, Z), (0.28, (-40, 0, -10), "ease"), (0.40, (82, 6, 6), "out"), (0.52, (88, 6, 6)), (0.85, Z))},
    "fore_r": {"rotation": K((0, Z), (0.28, (85, 0, 0)), (0.40, (0, 0, 0), "out"), (0.60, (2, 0, 0)), (0.85, (14, 0, 0)))},
    "sword": {"rotation": lag(K((0, Z), (0.28, (-20, 0, 0)), (0.40, (-55, 0, 0), "out"), (0.60, (-55, 0, 0)), (0.85, Z)), 0.03)},
    "arm_l": {"rotation": K((0, Z), (0.28, (30, 0, 15)), (0.40, (-50, 0, 25), "out"), (0.60, (-50, 0, 25)), (0.85, Z))},
    "fore_l": {"rotation": K((0, Z), (0.28, (40, 0, 0)), (0.40, (10, 0, 0), "out"), (0.85, (16, 0, 0)))},
    "leg_l": {"rotation": K((0, Z), (0.28, (5, 0, 0)), (0.40, (48, 0, 0), "out"), (0.60, (48, 0, 0)), (0.85, Z))},
    "shin_l": {"rotation": K((0, Z), (0.28, (-20, 0, 0)), (0.40, (-50, 0, 0), "out"), (0.60, (-50, 0, 0)), (0.85, Z))},
    "leg_r": {"rotation": K((0, Z), (0.28, (-10, 0, 0)), (0.40, (-30, 0, 0), "out"), (0.60, (-30, 0, 0)), (0.85, Z))},
    "shin_r": {"rotation": K((0, Z), (0.40, (-8, 0, 0), "out"), (0.85, Z))},
    "head": {"rotation": K((0, Z), (0.28, (-4, -25, 0)), (0.40, (6, 20, 0), "out"), (0.60, (6, 22, 0)), (0.85, Z))},
    "tails": {"rotation": lag(K((0, Z), (0.40, (-35, 0, 0), "out"), (0.85, Z)), 0.08)},
    "braid": {"rotation": lag(K((0, Z), (0.28, (0, 0, -15)), (0.40, (-30, 0, 10), "out"), (0.85, Z)), 0.08)},
}

# ---------------- вихор: присід і закрут (підготовка) -> оберт на 360 з мечем у витягнутій руці -> гальмування
c = crouch(20, THIGH, SHIN)
spin = {
    "body": {"rotation": K((0, Z), (0.22, (0, 45, 0)), (0.70, (0, -360, 0), "out"), (1.0, (0, -360, 0)))},
    "root": {"position": K((0, Z), (0.22, (0, c[2], 0)), (0.70, (0, c[2] + 0.3, 0)), (1.0, Z))},
    "arm_r": {"rotation": K((0, Z), (0.22, (10, 0, -20)), (0.32, (10, 0, -75), "out"), (0.78, (10, 0, -75)), (1.0, Z))},
    "fore_r": {"rotation": K((0, Z), (0.22, (40, 0, 0)), (0.32, (0, 0, 0), "out"), (0.78, (0, 0, 0)), (1.0, (14, 0, 0)))},
    "sword": {"rotation": K((0, Z), (0.22, (-20, 0, 0)), (0.32, (-62, 0, 0), "out"), (0.78, (-62, 0, 0)), (1.0, Z))},
    "arm_l": {"rotation": K((0, Z), (0.22, (20, 0, 20)), (0.32, (0, 0, 70), "out"), (0.78, (0, 0, 70)), (1.0, Z))},
    "fore_l": {"rotation": K((0, Z), (0.32, (35, 0, 0)), (1.0, (16, 0, 0)))},
    "leg_l": {"rotation": K((0, Z), (0.22, (c[0], 0, -6)), (0.78, (c[0], 0, -6)), (1.0, Z))},
    "shin_l": {"rotation": K((0, Z), (0.22, (c[1], 0, 0)), (0.78, (c[1], 0, 0)), (1.0, Z))},
    "leg_r": {"rotation": K((0, Z), (0.22, (c[0], 0, 6)), (0.78, (c[0], 0, 6)), (1.0, Z))},
    "shin_r": {"rotation": K((0, Z), (0.22, (c[1], 0, 0)), (0.78, (c[1], 0, 0)), (1.0, Z))},
    "head": {"rotation": K((0, Z), (0.22, (0, -30, 0)), (0.45, (0, 20, 0), "out"), (1.0, Z))},
    "tails": {"rotation": lag(K((0, Z), (0.45, (-50, 0, 0), "out"), (0.80, (-30, 0, 0)), (1.0, Z)), 0.1)},
    "braid": {"rotation": lag(K((0, Z), (0.45, (-20, 0, 55), "out"), (0.80, (-10, 0, 35)), (1.0, Z)), 0.1)},
}

# ---------------- удар об землю: обидві руки вгору, навшпиньки -> вниз (0.12 с) у глибокий присід -> підйом
c = crouch(32, THIGH, SHIN)
slam = {
    "root": {"position": K((0, Z), (0.40, (0, 0.6, 0)), (0.52, (0, c[2], 0), "out"), (0.82, (0, c[2], 0)), (1.1, Z))},
    "body": {"rotation": K((0, Z), (0.40, (14, 0, 0)), (0.52, (-32, 0, 0), "out"), (0.82, (-28, 0, 0)), (1.1, Z))},
    "head": {"rotation": K((0, Z), (0.40, (18, 0, 0)), (0.52, (-8, 0, 0), "out"), (1.1, Z))},
    "arm_r": {"rotation": K((0, Z), (0.40, (165, 0, 12)), (0.52, (25, 0, 12), "out"), (0.82, (22, 0, 12)), (1.1, Z))},
    "fore_r": {"rotation": K((0, Z), (0.40, (55, 0, 0)), (0.52, (0, 0, 0), "out"), (0.82, (0, 0, 0)), (1.1, (14, 0, 0)))},
    "sword": {"rotation": lag(K((0, Z), (0.40, (-30, 0, 0)), (0.52, (15, 0, 0), "out"), (0.82, (15, 0, 0)), (1.1, Z)), 0.03)},
    "arm_l": {"rotation": K((0, Z), (0.40, (170, 0, -25)), (0.52, (40, 0, -30), "out"), (0.82, (45, 0, -30)), (1.1, Z))},
    "fore_l": {"rotation": K((0, Z), (0.40, (50, 0, 0)), (0.52, (10, 0, 0), "out"), (1.1, (16, 0, 0)))},
    "leg_l": {"rotation": K((0, Z), (0.40, (-4, 0, 0)), (0.52, (c[0] + 6, 0, -5), "out"), (0.82, (c[0] + 6, 0, -5)), (1.1, Z))},
    "shin_l": {"rotation": K((0, Z), (0.40, (2, 0, 0)), (0.52, (c[1], 0, 0), "out"), (0.82, (c[1], 0, 0)), (1.1, Z))},
    "leg_r": {"rotation": K((0, Z), (0.40, (-4, 0, 0)), (0.52, (c[0] - 6, 0, 5), "out"), (0.82, (c[0] - 6, 0, 5)), (1.1, Z))},
    "shin_r": {"rotation": K((0, Z), (0.40, (2, 0, 0)), (0.52, (c[1], 0, 0), "out"), (0.82, (c[1], 0, 0)), (1.1, Z))},
    "tails": {"rotation": lag(K((0, Z), (0.40, (8, 0, 0)), (0.55, (-40, 0, 0), "out"), (1.1, Z)), 0.08)},
    "braid": {"rotation": lag(K((0, Z), (0.40, (10, 0, 0)), (0.55, (-35, 0, 0), "out"), (1.1, Z)), 0.08)},
}

# ---------------- ривок: низький біг, меч волочиться позаду, ноги - 2 кроки
R = 0.32
run = lambda t, ph: 50 * math.sin(2 * math.pi * t / R + ph)
rknee = lambda t, ph: -(10 + 70 * ((1 + math.cos(2 * math.pi * t / R + ph + 0.8)) / 2) ** 2)
env = K((0, (0, 0, 0)), (0.12, (1, 0, 0), "out"), (0.52, (1, 0, 0)), (0.70, (0, 0, 0)))
e = lambda t: env(t)[0]
dash = {
    "root": {"position": lambda t: (0, e(t) * (-1.2 - 0.5 * (1 - math.cos(4 * math.pi * t / R)) / 2), 0)},
    "body": {"rotation": lambda t: (e(t) * -32, e(t) * 6 * math.sin(2 * math.pi * t / R), 0)},
    "head": {"rotation": lambda t: (e(t) * 22, 0, 0)},
    "leg_l": {"rotation": X(lambda t: e(t) * run(t, 0))},
    "leg_r": {"rotation": X(lambda t: e(t) * run(t, math.pi))},
    "shin_l": {"rotation": X(lambda t: e(t) * rknee(t, 0))},
    "shin_r": {"rotation": X(lambda t: e(t) * rknee(t, math.pi))},
    "arm_r": {"rotation": lambda t: (e(t) * -65, 0, e(t) * -20)},
    "fore_r": {"rotation": X(lambda t: 14 * (1 - e(t)))},
    "sword": {"rotation": X(lambda t: e(t) * -15)},
    "arm_l": {"rotation": X(lambda t: e(t) * (25 - 45 * math.sin(2 * math.pi * t / R)))},
    "fore_l": {"rotation": X(lambda t: 16 + e(t) * 60)},
    "tails": {"rotation": X(lambda t: e(t) * (-65 + 6 * math.sin(4 * math.pi * t / R)))},
    "braid": {"rotation": X(lambda t: e(t) * (-55 + 6 * math.sin(4 * math.pi * t / R - 1)))},
}

# ---------------- закляття: меч устромлений перед собою, вільна рука вгору, пальці тремтять
cast = {
    "body": {"rotation": K((0, Z), (0.30, (6, 0, 0)), (0.90, (6, 0, 0)), (1.2, Z))},
    "head": {"rotation": K((0, Z), (0.30, (16, 0, 0)), (0.90, (16, 0, 0)), (1.2, Z))},
    "root": {"position": K((0, Z), (0.30, (0, -0.6, 0)), (0.90, (0, -0.6, 0)), (1.2, Z))},
    "arm_r": {"rotation": K((0, Z), (0.30, (32, 0, 10)), (0.90, (32, 0, 10)), (1.2, Z))},
    "fore_r": {"rotation": K((0, Z), (0.30, (14, 0, 0)), (0.90, (14, 0, 0)), (1.2, (14, 0, 0)))},
    "sword": {"rotation": K((0, Z), (0.30, (-50, 0, 0)), (0.90, (-50, 0, 0)), (1.2, Z))},
    "arm_l": {"rotation": add(K((0, Z), (0.30, (150, 0, -28)), (0.90, (155, 0, -22)), (1.2, Z)),
                              lambda t: (2.5 * math.sin(t * 40) * (1 if 0.3 < t < 0.9 else 0), 0, 0))},
    "fore_l": {"rotation": K((0, Z), (0.30, (30, 0, 0)), (0.60, (10, 0, 0)), (0.90, (25, 0, 0)), (1.2, (16, 0, 0)))},
    "vine": {"rotation": lag(K((0, Z), (0.6, (0, 0, 45)), (1.2, Z)), 0.1)},
    "leg_l": {"rotation": K((0, Z), (0.30, (8, 0, -4)), (0.90, (8, 0, -4)), (1.2, Z))},
    "shin_l": {"rotation": K((0, Z), (0.30, (-14, 0, 0)), (0.90, (-14, 0, 0)), (1.2, Z))},
    "leg_r": {"rotation": K((0, Z), (0.30, (-6, 0, 4)), (0.90, (-6, 0, 4)), (1.2, Z))},
    "shin_r": {"rotation": K((0, Z), (0.30, (-8, 0, 0)), (0.90, (-8, 0, 0)), (1.2, Z))},
    "braid": {"rotation": lag(K((0, Z), (0.30, (-10, 0, 0)), (1.2, Z)), 0.1)},
}

# ---------------- звичайний удар: косий розріз з-над плеча
c = crouch(14, THIGH, SHIN)
attack = {
    "body": {"rotation": K((0, Z), (0.30, (6, 40, 0)), (0.42, (-12, -40, 0), "out"), (0.58, (-12, -45, 0)), (0.9, Z))},
    "root": {"position": K((0, Z), (0.30, (0, 0.2, 0)), (0.42, (0, c[2], 0), "out"), (0.58, (0, c[2], 0)), (0.9, Z))},
    "arm_r": {"rotation": K((0, Z), (0.30, (150, 20, -35), "ease"), (0.42, (60, -40, 45), "out"), (0.58, (20, -40, 55)), (0.9, Z))},
    "fore_r": {"rotation": K((0, Z), (0.30, (60, 0, 0)), (0.42, (0, 0, 0), "out"), (0.9, (14, 0, 0)))},
    "sword": {"rotation": lag(K((0, Z), (0.30, (-40, 0, 0)), (0.42, (-45, 0, 0), "out"), (0.6, (-20, 0, 0)), (0.9, Z)), 0.03)},
    "arm_l": {"rotation": K((0, Z), (0.30, (35, 0, -25)), (0.42, (-30, 0, -15), "out"), (0.9, Z))},
    "leg_l": {"rotation": K((0, Z), (0.42, (30, 0, 0), "out"), (0.6, (30, 0, 0)), (0.9, Z))},
    "shin_l": {"rotation": K((0, Z), (0.42, (-35, 0, 0), "out"), (0.6, (-35, 0, 0)), (0.9, Z))},
    "leg_r": {"rotation": K((0, Z), (0.42, (-22, 0, 0), "out"), (0.6, (-22, 0, 0)), (0.9, Z))},
    "tails": {"rotation": lag(K((0, Z), (0.45, (-25, 0, 0), "out"), (0.9, Z)), 0.08)},
    "braid": {"rotation": lag(K((0, Z), (0.30, (0, 0, -25)), (0.5, (0, 0, 30), "out"), (0.9, Z)), 0.08)},
}

ANIMS = {
    "idle": (3.0, "loop", idle), "walk": (1.0, "loop", walk), "attack": (0.9, "once", attack),
    "spin": (1.0, "once", spin), "thrust": (0.85, "once", thrust), "slam": (1.1, "once", slam),
    "dash": (0.7, "once", dash), "cast": (1.2, "once", cast),
}

if __name__ == "__main__":
    src, dst = sys.argv[1], sys.argv[2]
    bb = json.load(open(src, encoding="utf-8"))
    write_animations(bb, ANIMS)
    json.dump(bb, open(dst, "w", encoding="utf-8"))
    print("ok", [a["name"] for a in bb["animations"]])
