"""Анімації Претендентів Танцю Валькірій (animkit). Кістки спільні: root, leg/shin, body, head, arm/fore + зброя.
python3 contender_anims.py <тека з .bbmodel>  - дописує анімації в кожен із п'яти файлів на місці.
Знаки «людські»: +X - кінцівка вперед/вгору, мінус на гомілці - коліно гнеться назад."""
import sys, json, math, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from animkit import *
from weaponkit import aim, vkeys, const_dir, edge_lead, check, world_dir, unit, FWD, UP, BACK, DOWN
import numpy as np

Z = (0, 0, 0)
def K(*p): return keys(list(p))
X = lambda f: (lambda t: (f(t), 0.0, 0.0))


def hold(v):
    return lambda t: v


# ------------------------------------------------------------------ спільна основа
def base(guard):
    """guard: {кістка: (x, y, z)} - бойова стійка (зброя в руках), від неї відштовхуються всі рухи."""
    g = lambda b: guard.get(b, Z)
    L = 3.2
    idle = {
        "body": {"rotation": add(hold(g("body")), wave(1.6, L, axis=0))},
        "head": {"rotation": add(hold(g("head")), noise(9, L, 0.4, axis=1), noise(3, L, 1.3, axis=0))},
        "root": {"position": lambda t: (0, -0.15 + 0.15 * math.cos(2 * math.pi * t / L), 0)},
        "leg_l": {"rotation": hold(g("leg_l"))}, "leg_r": {"rotation": hold(g("leg_r"))},
        "shin_l": {"rotation": hold(g("shin_l"))}, "shin_r": {"rotation": hold(g("shin_r"))},
    }
    for b in ("arm_l", "arm_r", "fore_l", "fore_r"):
        idle[b] = {"rotation": add(hold(g(b)), wave(2.0, L, 0.5 if b.endswith("l") else 0.9))}
    W = 0.9
    P = lambda t: 2 * math.pi * t / W
    walk = {
        "leg_l": {"rotation": X(lambda t: g("leg_l")[0] + 26 * math.sin(P(t)))},
        "leg_r": {"rotation": X(lambda t: g("leg_r")[0] - 26 * math.sin(P(t)))},
        "shin_l": {"rotation": X(lambda t: -26 * max(0, -math.sin(P(t) + 0.6)) - 4)},
        "shin_r": {"rotation": X(lambda t: -26 * max(0, math.sin(P(t) + 0.6)) - 4)},
        "body": {"rotation": lambda t: (g("body")[0] + 4 + 1.2 * math.cos(2 * P(t)), g("body")[1] + 5 * math.sin(P(t)), 1.5 * math.sin(P(t)))},
        "head": {"rotation": lambda t: (g("head")[0] - 3 - 1.2 * math.cos(2 * P(t) - 0.5), g("head")[1] - 5 * math.sin(P(t)), 0)},
        "root": {"position": lambda t: (0, -0.4 * (1 - math.cos(2 * P(t))), 0)},
    }
    for b, sgn in (("arm_l", -1), ("arm_r", 1)):
        walk[b] = {"rotation": (lambda b, sgn: lambda t: (g(b)[0] + sgn * 12 * math.sin(P(t)), g(b)[1], g(b)[2]))(b, sgn)}
    for b in ("fore_l", "fore_r"):
        walk[b] = {"rotation": hold(g(b))}
    # поява: спускається з неба, приземляється в присід і випрямляється
    arrive = {
        "root": {"position": K((0, (0, 26, 0)), (0.7, (0, 0, 0), "in"), (0.85, (0, -2.2, 0), "out"), (1.5, Z))},
        "leg_l": {"rotation": K((0, (-20, 0, 0)), (0.7, (0, 0, 0)), (0.85, (38, 0, 0)), (1.5, g("leg_l")))},
        "leg_r": {"rotation": K((0, (10, 0, 0)), (0.7, (0, 0, 0)), (0.85, (38, 0, 0)), (1.5, g("leg_r")))},
        "shin_l": {"rotation": K((0, (-30, 0, 0)), (0.7, Z), (0.85, (-70, 0, 0)), (1.5, g("shin_l")))},
        "shin_r": {"rotation": K((0, (-10, 0, 0)), (0.7, Z), (0.85, (-70, 0, 0)), (1.5, g("shin_r")))},
        "body": {"rotation": K((0, (-10, 0, 0)), (0.7, Z), (0.85, (28, 0, 0)), (1.5, g("body")))},
        "arm_l": {"rotation": K((0, (-20, 0, 60)), (0.7, (-10, 0, 40)), (0.85, (20, 0, 20)), (1.5, g("arm_l")))},
        "arm_r": {"rotation": K((0, (-20, 0, -60)), (0.7, (-10, 0, -40)), (0.85, (20, 0, -20)), (1.5, g("arm_r")))},
        "head": {"rotation": K((0, (20, 0, 0)), (0.85, (-15, 0, 0)), (1.5, g("head")))},
    }
    # зникнення (кінець бою): осідає й тане вгору
    vanish = {
        "root": {"scale": K((0, (1, 1, 1)), (0.3, (1.1, 0.9, 1.1)), (1.0, (0.05, 1.6, 0.05), "in")),
                 "position": K((0, Z), (0.3, Z), (1.0, (0, 4, 0), "in"))},
        "head": {"rotation": K((0, g("head")), (0.4, (30, 0, 0)))},
    }
    return {"idle": (L, "loop", idle), "walk": (W, "loop", walk), "arrive": (1.5, "once", arrive), "vanish": (1.0, "hold", vanish)}


# ------------------------------------------------------------------ зброя
# Кожна зброя: кістка, ланцюг батьків, куди в моделі (у спокої) дивиться вістря/держак і лезо/лице.
SPECS = {
    "axe": (["body", "arm_r", "fore_r"], UP, FWD),          # сокира Хускарла: держак угору, лезо вперед
    "axe_r": (["body", "arm_r", "fore_r"], UP, FWD),
    "axe_l": (["body", "arm_l", "fore_l"], UP, FWD),
    "spear": (["body", "arm_r", "fore_r"], UP, FWD),        # спис: вістря вгору
    "shield": (["body", "arm_l", "fore_l"], FWD, UP),       # щит: лице вперед
    "bow": (["body", "arm_l", "fore_l"], FWD, UP),          # лук: стріла вперед, лук вертикально
    "arrow": (["body", "arm_r", "fore_r"], FWD, UP),        # стріла в правій руці
    "lyre": (["body", "arm_l", "fore_l"], FWD, UP),         # ліра: лицем уперед
}


def arm_weapons(bones, dirs):
    """dirs: {кістка зброї: (dir_fn, up_fn)} - наводить зброю в кожному кадрі."""
    for w, (dfn, ufn) in dirs.items():
        chain, rd, ru = SPECS[w]
        bones[w] = {"rotation": aim(bones, chain, rd, ru, dfn, ufn)}
    return bones


def V(*v):
    return np.array(v, float)


def up_const(u):
    u = np.array(u, float)
    return lambda d: u


def K3(*p):
    """Ключі поз кістки: (час, (x, y, z)[, крива])."""
    return {"rotation": keys(list(p))}


def grip_report(name, bones, w, t):
    """Наскільки природний хват: кут між передпліччям і держаком (кулак тримає держак упоперек)."""
    chain = SPECS[w][0]
    fa = world_dir(bones, chain, (0, -1, 0), t)
    wd = world_dir(bones, chain + [w], SPECS[w][1], t)
    ang = math.degrees(math.acos(max(-1, min(1, float(np.dot(fa, wd))))))
    print(f"     хват {name}/{w} t={t:.2f}: кут передпліччя-зброя {ang:.0f}°")
    return ang


# ------------------------------------------------------------------ удари за ключами «де кулак»
MODELS = os.environ.get("CONTENDERS_DIR", "/mnt/project-files/mobs/contenders2")
_RIGS = {}


def rig_of(name):
    if name not in _RIGS:
        from rig import Rig
        _RIGS[name] = Rig(json.load(open(os.path.join(MODELS, name + ".bbmodel"), encoding="utf-8")))
    return _RIGS[name]


def by_time(f):
    f.by_time = True
    return f


def strike(model, G, keys_, weapons=None, extra=None):
    """Анімація з ключів. keys_: [(час, крива, {кістка: кути, "pos": зсув кореня}, {"r"/"l": точка кулака або None},
    {зброя: (напрям, лезо)}), ...]. Кути, яких нема в ключі, беруться зі стійки G (або з попереднього ключа
    для кісток рук, що їх ставить IK). Повертає словник кісток для animkit."""
    R = rig_of(model)
    bones = set(G) | {b for k in keys_ for b in k[2] if b != "pos"}
    tracks = {b: [] for b in bones}
    pos, wk = [], {}
    seeds = {"r": None, "l": None}
    for t, cv, pose, grips, wpn in keys_:
        P = {b: pose.get(b, G.get(b, Z)) for b in bones}
        for side, tgt in (grips or {}).items():
            if tgt is None:
                continue
            sd = seeds[side]
            if sd is None:
                a0, f0 = P.get("arm_" + side, Z), P.get("fore_" + side, Z)
                sd = (a0[0], a0[1], a0[2], f0[0])
            # точка кулака задається від плеча (у напрямках світу): так її легко уявити і рука дістає
            sh = R.point("arm_" + side, R.org["arm_" + side], {**P, "root": Z})
            off = np.array(tgt, float)
            reach = 10.9
            if np.linalg.norm(off) > reach:
                off = off / np.linalg.norm(off) * reach
            tgt = sh + off
            best = None
            for s0 in (sd, (60, 0, 0, 30), (120, 0, 0, 20), (20, 0, 0, 90)):
                r_ = R.arm_ik(side, tgt, {**P, "root": Z}, seed=s0)
                if best is None or r_[2] < best[2] - 0.05:
                    best = r_
            a, f, err = best
            if err > 1.2:
                print(f"     ! {model} t={t}: кулак {side} не дістає до {tgt} (похибка {err:.1f})")
            P["arm_" + side], P["fore_" + side] = a, f
            seeds[side] = (a[0], a[1], a[2], f[0])
        for b in bones:
            tracks[b].append((t, P[b], cv) if tracks[b] else (t, P[b]))
        pos.append((t, pose.get("pos", Z), cv) if pos else (t, pose.get("pos", Z)))
        for w, (d, e) in (wpn or {}).items():
            wk.setdefault(w, []).append((t, d, e, cv))
    out = {b: {"rotation": keys(tr)} for b, tr in tracks.items()}
    if any(p[1] != Z for p in pos):
        out["root"] = {"position": keys(pos)}
    for w, ks in wk.items():
        dirs = vkeys([(t, d) if i == 0 else (t, d, cv) for i, (t, d, e, cv) in enumerate(ks)])
        edges = by_time(vkeys([(t, e) if i == 0 else (t, e, cv) for i, (t, d, e, cv) in enumerate(ks)]))
        chain, rd, ru = SPECS[w]
        out[w] = {"rotation": aim(out, chain, rd, ru, dirs, edges)}
    for w, (dfn, ufn) in (weapons or {}).items():
        chain, rd, ru = SPECS[w]
        out[w] = {"rotation": aim(out, chain, rd, ru, dfn, ufn)}
    out.update(extra or {})
    return out


def sweep_edge(d):
    """Лезо попереду горизонтального замаху справа наліво."""
    return np.cross([0, -1, 0], unit(d))


def chop_edge(d):
    """Лезо попереду удару зверху вниз (у площині «вперед-вниз»)."""
    return np.cross(unit(d), [1, 0, 0])


# ------------------------------------------------------------------ 1. Полеглий Хускарл: сокира в правій, щит у лівій
def huskarl():
    G = {"arm_r": (15, 0, 14), "fore_r": (70, 0, 0), "arm_l": (30, -25, -8), "fore_l": (70, 0, 0),
         "body": (4, 0, 0), "head": (-4, 0, 0), "leg_l": (10, 0, 0), "shin_l": (-12, 0, 0), "leg_r": (-6, 0, 0)}
    A = base(G)
    guard = {"axe": (const_dir(V(-0.15, 1, 0.3)), edge_lead()), "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], guard)
    R = rig_of("fallen_huscarl")
    g_axe = R.point("fore_r", R.org["axe"], G)
    AXE0 = (V(-0.15, 1, 0.3), edge_lead()(unit(V(-0.15, 1, 0.3))))
    SH = (V(0.15, 0, -1), V(0, 1, 0))
    # 1) бічний удар: замах за праве плече з розворотом корпусу, широка дуга справа наліво на рівні грудей,
    #    крок лівою вперед, сокира проходить крізь ціль і тягне корпус за собою
    L = 1.15
    atk = strike("fallen_huscarl", G, [
        (0.0, "ease", {}, None, {"axe": AXE0, "shield": SH}),
        (0.32, "out", {"body": (2, 42, -4), "head": (-6, -30, 0), "leg_r": (-18, 0, 0), "shin_r": (-20, 0, 0),
                       "leg_l": (14, 0, 0), "arm_l": (40, 10, -40), "fore_l": (50, 0, 0), "pos": (0, -0.8, 0.8)},
         {"r": (-4, 4, 7)}, {"axe": (V(-0.55, 0.45, 0.7), sweep_edge(V(-0.55, 0.45, 0.7))), "shield": (V(0.7, 0, -0.7), UP)}),
        (0.40, "lin", {"body": (4, 46, -5), "head": (-6, -34, 0), "leg_r": (-18, 0, 0), "shin_r": (-22, 0, 0),
                       "leg_l": (16, 0, 0), "arm_l": (42, 10, -44), "fore_l": (50, 0, 0), "pos": (0, -1.0, 1.0)},
         {"r": (-4.5, 4.5, 7.5)}, {"axe": (V(-0.6, 0.5, 0.65), sweep_edge(V(-0.6, 0.5, 0.65))), "shield": (V(0.7, 0, -0.7), UP)}),
        (0.52, "in", {"body": (14, -22, 3), "head": (-10, 18, 0), "leg_l": (38, 0, 0), "shin_l": (-34, 0, 0),
                      "leg_r": (-22, 0, 0), "shin_r": (-10, 0, 0), "arm_l": (20, -10, -20), "fore_l": (70, 0, 0), "pos": (0, -2.2, -2.5)},
         {"r": (3, -3, -10)}, {"axe": (V(0.15, -0.12, -1), sweep_edge(V(0.15, -0.12, -1))), "shield": (V(0.3, 0, -1), UP)}),
        (0.66, "out", {"body": (18, -48, 4), "head": (-12, 30, 0), "leg_l": (40, 0, 0), "shin_l": (-36, 0, 0),
                       "leg_r": (-24, 0, 0), "shin_r": (-10, 0, 0), "arm_l": (15, -20, -15), "fore_l": (75, 0, 0), "pos": (0, -2.4, -2.8)},
         {"r": (10, -4, -3)}, {"axe": (V(1, -0.35, 0.1), sweep_edge(V(1, -0.35, 0.1))), "shield": (V(0.3, 0, -1), UP)}),
        (0.8, "ease", {"body": (14, -40, 3), "head": (-10, 24, 0), "leg_l": (34, 0, 0), "shin_l": (-30, 0, 0),
                       "leg_r": (-20, 0, 0), "arm_l": (20, -15, -15), "fore_l": (70, 0, 0), "pos": (0, -2, -2.4)},
         {"r": (9, -5, -2)}, {"axe": (V(0.9, -0.5, 0.2), sweep_edge(V(0.9, -0.5, 0.2))), "shield": (V(0.3, 0, -1), UP)}),
        (L, "ease", {}, None, {"axe": AXE0, "shield": SH}),
    ])
    A["attack"] = (L, "once", atk)
    # 2) удар зверху: сокира високо за головою, корпус прогинається назад і підводиться на носки,
    #    потім усією вагою вниз - глибокий випад, сокира в землю перед собою, ривком висмикує
    L2 = 1.45
    atk2 = strike("fallen_huscarl", G, [
        (0.0, "ease", {}, None, {"axe": AXE0, "shield": SH}),
        (0.42, "out", {"body": (-18, 12, 0), "head": (-14, -8, 0), "leg_l": (4, 0, 0), "shin_l": (-6, 0, 0), "leg_r": (-4, 0, 0),
                       "arm_l": (55, 0, -50), "fore_l": (40, 0, 0), "pos": (0, 1.2, 0.6)},
         {"r": (2, 9, 4)}, {"axe": (V(-0.1, 0.2, 1), chop_edge(V(-0.1, 0.2, 1))), "shield": (V(0.8, 0.2, -0.5), UP)}),
        (0.52, "lin", {"body": (-20, 12, 0), "head": (-16, -8, 0), "leg_l": (4, 0, 0), "shin_l": (-6, 0, 0), "leg_r": (-4, 0, 0),
                       "arm_l": (58, 0, -54), "fore_l": (40, 0, 0), "pos": (0, 1.4, 0.7)},
         {"r": (2, 9.3, 4.4)}, {"axe": (V(-0.1, 0.1, 1), chop_edge(V(-0.1, 0.1, 1))), "shield": (V(0.8, 0.2, -0.5), UP)}),
        (0.62, "in", {"body": (36, -4, 0), "head": (-30, 0, 0), "leg_l": (52, 0, 0), "shin_l": (-62, 0, 0),
                      "leg_r": (-30, 0, 0), "shin_r": (-34, 0, 0), "arm_l": (20, -25, -30), "fore_l": (60, 0, 0), "pos": (0, -3.6, -3)},
         {"r": (2, -6, -9)}, {"axe": (V(0, -0.85, -0.5), chop_edge(V(0, -0.85, -0.5))), "shield": (V(0.4, -0.1, -1), UP)}),
        (0.9, "lin", {"body": (38, -4, 0), "head": (-30, 0, 0), "leg_l": (52, 0, 0), "shin_l": (-62, 0, 0),
                      "leg_r": (-30, 0, 0), "shin_r": (-34, 0, 0), "arm_l": (20, -25, -30), "fore_l": (60, 0, 0), "pos": (0, -3.7, -3)},
         {"r": (2, -6.4, -8.8)}, {"axe": (V(0, -0.9, -0.42), chop_edge(V(0, -0.9, -0.42))), "shield": (V(0.4, -0.1, -1), UP)}),
        (1.08, "out", {"body": (10, 8, 0), "head": (-8, 0, 0), "leg_l": (24, 0, 0), "shin_l": (-26, 0, 0),
                       "arm_l": (30, -25, -8), "fore_l": (70, 0, 0), "pos": (0, -1.2, -1.4)},
         {"r": (0, -2, -6)}, {"axe": (V(-0.2, 1, 0.1), edge_lead()(unit(V(-0.2, 1, 0.1)))), "shield": SH}),
        (L2, "ease", {}, None, {"axe": AXE0, "shield": SH}),
    ])
    A["attack2"] = (L2, "once", atk2)
    blk = {"arm_l": K3((0, G["arm_l"]), (0.12, (60, -30, -6), "out"), (0.5, (60, -30, -6)), (0.8, G["arm_l"])),
           "fore_l": K3((0, G["fore_l"]), (0.12, (45, 0, 0), "out"), (0.5, (45, 0, 0)), (0.8, G["fore_l"])),
           "body": K3((0, G["body"]), (0.12, (10, 18, 0)), (0.5, (10, 18, 0)), (0.8, G["body"])),
           "arm_r": K3((0, G["arm_r"]), (0.8, G["arm_r"])), "fore_r": K3((0, G["fore_r"]), (0.8, G["fore_r"])),
           "root": {"position": K((0, Z), (0.12, (0, -1, 0)), (0.5, (0, -1, 0)), (0.8, Z))}}
    arm_weapons(blk, guard)
    A["block"] = (0.8, "once", blk)
    ch = {k: v for k, v in blk.items()}
    ch["leg_l"] = K3((0, G["leg_l"]), (0.2, (40, 0, 0)), (0.6, (30, 0, 0)), (0.9, G["leg_l"]))
    ch["leg_r"] = K3((0, G["leg_r"]), (0.2, (-30, 0, 0)), (0.6, (-25, 0, 0)), (0.9, G["leg_r"]))
    ch["body"] = K3((0, G["body"]), (0.2, (24, 12, 0)), (0.6, (20, 12, 0)), (0.9, G["body"]))
    arm_weapons(ch, guard)
    A["charge"] = (0.9, "once", ch)
    checks = [("бічний удар: лезо в ціль", atk, "axe", 0.52, V(0.15, -0.12, -1)), ("удар зверху: сокира в землю", atk2, "axe", 0.62, V(0, -0.85, -0.5)),
              ("сокира в стійці", A["idle"][2], "axe", 0, UP), ("щит у блоці", blk, "shield", 0.3, FWD)]
    return "fallen_huscarl", A, checks


# ------------------------------------------------------------------ 2. Тінь Лучниці: лук у лівій
def archer():
    """Лук - справжній: права рука дістає стрілу з сагайдака за плечем, кладе на тятиву, тягне до щоки;
    плечі лука гнуться, тятива йде за пальцями, після пострілу тятива б'є назад, стріли в руці вже нема."""
    NAME = "shadow_archer"
    R = rig_of(NAME)
    from weaponkit import frame, euler
    G = {"arm_l": (25, -5, -6), "fore_l": (20, 0, 0), "arm_r": (10, 0, 8), "fore_r": (25, 0, 0),
         "body": (2, 0, 0), "head": (-2, 0, 0), "leg_l": (8, 0, -3), "leg_r": (-8, 0, 3), "shin_l": (-8, 0, 0)}
    A = base(G)
    LOW = (V(0.2, -0.75, -0.65), V(0.3, 0.6, -0.7))
    ARW_LOW = (V(-0.1, -1, -0.15), V(0, 0, -1))       # стріла в опущеній руці вістрям донизу
    idle_w = {"bow": (const_dir(LOW[0]), up_const(LOW[1])), "arrow": (const_dir(ARW_LOW[0]), up_const(ARW_LOW[1]))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], idle_w)
    ax = R.org["bow"][0]
    Rr = frame(FWD, UP)

    def bow_rot(P, d, u):
        return euler(R.matrix("fore_l", P).T @ frame(d, u) @ Rr.T)

    def nock(D):
        return np.array([ax, 12.8, -1.0 + D])     # стріла лежить на кулаці, трохи вище рукояті

    # тятива й плечі - функції лише від натягу D (у координатах лука)
    PT, PB = R.org["limb_t"], R.org["limb_b"]
    TT, TB = R.org["string_t"], R.org["string_b"]
    from weaponkit import rotm

    def string_rig(D):
        th = 1.3 * max(0.0, D - 1.0)            # кут згину плеча, градуси
        T = PT + rotm((th, 0, 0)) @ (TT - PT)
        B = PB + rotm((-th, 0, 0)) @ (TB - PB)
        N = nock(D)
        vt, vb = N - T, N - B
        ft = math.degrees(math.atan2(-vt[2], -vt[1]))
        fb = math.degrees(math.atan2(vb[2], vb[1]))
        return th, (ft - th, 0, 0), np.linalg.norm(vt) / 12.4, (fb + th, 0, 0), np.linalg.norm(vb) / 12.4

    def shot(L, keys_):
        """keys_: [(час, крива, поза, натяг D або None, "quiver"/"nock"/None для правої руки, стріла видна, напрям лука)]."""
        tracks, Ds, vis, bdir, adir = {}, [], [], [], []
        seeds = {"l": None, "r": None}
        bones = set(G) | {b for k in keys_ for b in k[2]} | {"arm_l", "fore_l", "arm_r", "fore_r"}
        for t, cv, pose, D, rh, shown, aimd in keys_:
            P = {b: pose.get(b, G.get(b, Z)) for b in bones}
            if aimd is not None:
                # ліва рука витягнута до цілі: кулак із луком на лінії плеча
                sh = R.point("arm_l", R.org["arm_l"], P)
                # поки стріла лягає на тятиву - лук біля грудей, з натягом рука випрямляється до цілі
                reach = 10.6 if D is None else 4.8 + 5.8 * min(1.0, max(0.0, (D - 1.0) / 12.0))
                tgt = sh + unit(aimd) * reach + np.array([0, -0.6, 0]) + (np.array([-4.5, -1.5, 0]) * (1 - (reach - 4.8) / 5.8))
                best = None
                for s0 in ([v for v in (seeds["l"],) if v is not None] + [(85, 0, 0, 5), (80, -20, 0, 10)]):
                    r_ = R.arm_ik("l", tgt, P, seed=s0, elbow=(0, 40))
                    best = r_ if best is None or r_[2] < best[2] else best
                P["arm_l"], P["fore_l"] = best[0], best[1]
                seeds["l"] = (*best[0], best[1][0])
                P["bow"] = bow_rot(P, aimd, UP)
            if rh == "nock":
                tgt = R.point("bow", nock(D), P)
            elif rh == "quiver":
                tgt = R.point("body", np.array([-1.8, 26.5, 3.4]), P)
            else:
                tgt = None
            if tgt is not None:
                best = None
                for s0 in ([v for v in (seeds["r"],) if v is not None] + [(90, -40, 0, 100), (150, 0, 0, 60), (60, -60, 0, 120)]):
                    r_ = R.arm_ik("r", tgt, P, seed=s0)
                    best = r_ if best is None or r_[2] < best[2] else best
                if best[2] > 1.0:
                    print(f"     ! лучниця t={t}: права рука не дістає ({best[2]:.1f})")
                P["arm_r"], P["fore_r"] = best[0], best[1]
                seeds["r"] = (*best[0], best[1][0])
            for b in bones:
                tracks.setdefault(b, []).append((t, P[b], cv) if b in tracks else (t, P[b]))
            Ds.append((t, (D or 1.0, 0, 0), cv) if Ds else (t, (D or 1.0, 0, 0)))
            vis.append((t, shown))
            bdir.append(aimd)
        out = {b: {"rotation": keys(tr)} for b, tr in tracks.items() if b not in ("bow",)}
        # лук: у ключах із прицілом - готовий поворот, інакше - опущений
        bk = []
        for (t, cv, pose, D, rh, shown, aimd), tr in zip(keys_, tracks["arm_l"]):
            P = {b: dict((x[0], x[1]) for x in tracks[b])[t] for b in tracks}
            P.pop("bow", None)
            rot = bow_rot(P, aimd, UP) if aimd is not None else bow_rot(P, LOW[0], LOW[1])
            bk.append((t, rot, cv) if bk else (t, rot))
        out["bow"] = {"rotation": keys(bk)}
        Df = keys(Ds)
        out["limb_t"] = {"rotation": lambda t: (string_rig(Df(t)[0])[0], 0, 0)}
        out["limb_b"] = {"rotation": lambda t: (-string_rig(Df(t)[0])[0], 0, 0)}
        out["string_t"] = {"rotation": lambda t: string_rig(Df(t)[0])[1], "scale": lambda t: (1, string_rig(Df(t)[0])[2], 1)}
        out["string_b"] = {"rotation": lambda t: string_rig(Df(t)[0])[3], "scale": lambda t: (1, string_rig(Df(t)[0])[4], 1)}

        def shown_at(t):
            v = vis[0][1]
            for tk, s in vis:
                if t + 1e-6 >= tk:
                    v = s
            return (1, 1, 1) if v else (0.001, 0.001, 0.001)
        out["arrow"] = {"scale": shown_at}
        # стріла: поки на тятиві - дивиться туди ж, куди лук; в руці - вістрям угору (з сагайдака)
        dk = []
        for (t, cv, pose, D, rh, shown, aimd) in keys_:
            d = aimd if (aimd is not None and rh == "nock") else (V(0.1, 1, 0.2) if rh == "quiver" else ARW_LOW[0])
            dk.append((t, d, cv) if dk else (t, d))
        chain, rd, ru = ["body", "arm_r", "fore_r"], FWD, UP
        out["arrow"]["rotation"] = aim(out, chain, rd, ru, vkeys(dk), lambda d: np.array([0, 1.0, 0]) if abs(d[1]) < 0.9 else np.array([0, 0, -1.0]))
        return out

    AIM = V(0, 0.02, -1)
    TURN = {"body": (0, 80, 0), "head": (0, -74, 0), "leg_l": (10, -40, -6), "leg_r": (-10, -40, 6), "shin_l": (-8, 0, 0)}
    T2 = dict(TURN, body=(-3, 84, 0), head=(-2, -78, 0))
    NOCK = {"body": (4, 10, 0), "head": (6, -8, 0), "leg_l": (10, -20, -6), "leg_r": (-10, -20, 6), "shin_l": (-8, 0, 0)}
    # одиночний постріл з повного натягу
    sh = shot(1.25, [
        (0.0, "ease", {}, None, None, False, None),
        (0.2, "out", {"head": (0, -20, 0)}, None, "quiver", True, None),
        (0.42, "ease", NOCK, 1.0, "nock", True, AIM),
        (0.78, "in", T2, 14.0, "nock", True, AIM),
        (0.86, "lin", T2, 14.2, "nock", True, AIM),
        (0.9, "out", dict(T2, body=(-6, 88, 0)), 1.0, None, False, AIM),
        (1.25, "ease", {}, None, None, False, None),
    ])
    for b, ch in sh.items():
        if b in ("arm_r", "fore_r"):
            pass
    A["attack"] = (1.25, "once", sh)
    # залп: стріла за стрілою, швидко, тричі натяг
    seq = [(0.0, "ease", {}, None, None, False, None)]
    t = 0.0
    for i in range(3):
        seq += [(t + 0.16, "out", {"head": (0, -20, 0)} if i == 0 else T2, None, "quiver", True, None if i == 0 else AIM),
                (t + 0.32, "ease", NOCK, 1.0, "nock", True, AIM),
                (t + 0.52, "in", T2, 13.5, "nock", True, AIM),
                (t + 0.56, "out", dict(T2, body=(-6, 88, 0)), 1.0, None, False, AIM)]
        t += 0.56
    seq.append((t + 0.35, "ease", {}, None, None, False, None))
    A["shoot"] = (round(t + 0.35, 2), "once", shot(t + 0.35, seq))
    dash = {"root": {"position": K((0, Z), (0.15, (0, 1.5, 3), "out"), (0.5, Z))},
            "body": K3((0, G["body"]), (0.15, (-25, 0, 0), "out"), (0.5, G["body"])),
            "leg_l": K3((0, G["leg_l"]), (0.15, (45, 0, 0)), (0.5, G["leg_l"])),
            "leg_r": K3((0, G["leg_r"]), (0.15, (-35, 0, 0)), (0.5, G["leg_r"])),
            "shin_l": K3((0, G["shin_l"]), (0.15, (-60, 0, 0)), (0.5, G["shin_l"])),
            "arm_l": K3((0, G["arm_l"]), (0.5, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (0.5, G["fore_l"]))}
    arm_weapons(dash, idle_w)
    A["dash"] = (0.5, "once", dash)
    checks = [("лук дивиться в ціль при натягу", A["attack"][2], "bow", 0.8, AIM)]
    return NAME, A, checks


# ------------------------------------------------------------------ 3. Берсерк: дві сокири
def berserk():
    G = {"arm_r": (25, 0, 16), "fore_r": (75, 0, 0), "arm_l": (25, 0, -16), "fore_l": (75, 0, 0),
         "body": (12, 0, 0), "head": (-12, 0, 0), "leg_l": (20, 0, 0), "shin_l": (-24, 0, 0), "leg_r": (-10, 0, 0), "shin_r": (-14, 0, 0)}
    A = base(G)
    up_r, up_l = V(-0.35, 1, 0.15), V(0.35, 1, 0.15)
    guard = {"axe_r": (const_dir(up_r), edge_lead()), "axe_l": (const_dir(up_l), edge_lead())}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], guard)
    L = 1.0
    atk = {
        "arm_r": K3((0, G["arm_r"]), (0.25, (165, 0, 15), "in"), (0.36, (70, 0, 6), "out"), (0.5, (40, 0, 6)), (L, G["arm_r"])),
        "fore_r": K3((0, G["fore_r"]), (0.25, (40, 0, 0)), (0.36, (10, 0, 0), "out"), (L, G["fore_r"])),
        "arm_l": K3((0, G["arm_l"]), (0.36, (40, 0, -16)), (0.55, (165, 0, -15), "in"), (0.66, (70, 0, -6), "out"), (L, G["arm_l"])),
        "fore_l": K3((0, G["fore_l"]), (0.55, (40, 0, 0)), (0.66, (10, 0, 0), "out"), (L, G["fore_l"])),
        "body": K3((0, G["body"]), (0.25, (0, 18, 0)), (0.36, (22, -14, 0), "out"), (0.55, (6, -16, 0)), (0.66, (22, 14, 0), "out"), (L, G["body"])),
        "root": {"position": K((0, Z), (0.36, (0, -1, -1), "out"), (0.66, (0, -1, -2), "out"), (L, Z))},
    }
    arm_weapons(atk, {"axe_r": (vkeys([(0, up_r), (0.25, V(0, 0.35, 1)), (0.36, V(0, -0.35, -1)), (0.5, V(0, -1, -0.3)), (L, up_r)]), edge_lead()),
                      "axe_l": (vkeys([(0, up_l), (0.36, up_l), (0.55, V(0, 0.35, 1)), (0.66, V(0, -0.35, -1)), (0.8, V(0, -1, -0.3)), (L, up_l)]), edge_lead())})
    A["attack"] = (L, "once", atk)
    leap = {"root": {"position": K((0, Z), (0.2, (0, -2, 0)), (0.55, (0, 9, 0), "out"), (0.9, (0, 0, 0), "in"), (1.1, (0, -1.5, 0)), (1.5, Z))},
            "leg_l": K3((0, G["leg_l"]), (0.2, (45, 0, 0)), (0.55, (60, 0, 0)), (0.9, (20, 0, 0)), (1.1, (45, 0, 0)), (1.5, G["leg_l"])),
            "leg_r": K3((0, G["leg_r"]), (0.2, (40, 0, 0)), (0.55, (-20, 0, 0)), (0.9, (10, 0, 0)), (1.1, (40, 0, 0)), (1.5, G["leg_r"])),
            "shin_l": K3((0, G["shin_l"]), (0.2, (-80, 0, 0)), (0.55, (-90, 0, 0)), (0.9, (-20, 0, 0)), (1.1, (-80, 0, 0)), (1.5, G["shin_l"])),
            "shin_r": K3((0, G["shin_r"]), (0.2, (-80, 0, 0)), (0.55, (-40, 0, 0)), (0.9, (-20, 0, 0)), (1.1, (-80, 0, 0)), (1.5, G["shin_r"])),
            "arm_r": K3((0, G["arm_r"]), (0.55, (170, 0, 18)), (0.95, (60, 0, 8), "out"), (1.5, G["arm_r"])),
            "arm_l": K3((0, G["arm_l"]), (0.55, (170, 0, -18)), (0.95, (60, 0, -8), "out"), (1.5, G["arm_l"])),
            "fore_r": K3((0, G["fore_r"]), (0.55, (30, 0, 0)), (0.95, (10, 0, 0)), (1.5, G["fore_r"])),
            "fore_l": K3((0, G["fore_l"]), (0.55, (30, 0, 0)), (0.95, (10, 0, 0)), (1.5, G["fore_l"])),
            "body": K3((0, G["body"]), (0.2, (30, 0, 0)), (0.55, (-15, 0, 0)), (0.95, (35, 0, 0), "out"), (1.5, G["body"]))}
    arm_weapons(leap, {"axe_r": (vkeys([(0, up_r), (0.55, V(0, 0.4, 1)), (0.95, V(0, -0.5, -1)), (1.5, up_r)]), edge_lead()),
                       "axe_l": (vkeys([(0, up_l), (0.55, V(0, 0.4, 1)), (0.95, V(0, -0.5, -1)), (1.5, up_l)]), edge_lead())})
    A["leap"] = (1.5, "once", leap)
    rage = {"arm_r": K3((0, G["arm_r"]), (0.4, (30, 0, 75)), (1.2, (30, 0, 75)), (1.6, G["arm_r"])),
            "arm_l": K3((0, G["arm_l"]), (0.4, (30, 0, -75)), (1.2, (30, 0, -75)), (1.6, G["arm_l"])),
            "fore_r": K3((0, G["fore_r"]), (0.4, (60, 0, 0)), (1.2, (60, 0, 0)), (1.6, G["fore_r"])),
            "fore_l": K3((0, G["fore_l"]), (0.4, (60, 0, 0)), (1.2, (60, 0, 0)), (1.6, G["fore_l"])),
            "body": K3((0, G["body"]), (0.4, (-18, 0, 0)), (1.2, (-18, 0, 0)), (1.6, G["body"])),
            "head": K3((0, G["head"]), (0.4, (35, 0, 0)), (0.6, (30, 6, 0)), (0.8, (35, -6, 0)), (1.2, (35, 0, 0)), (1.6, G["head"]))}
    arm_weapons(rage, {"axe_r": (const_dir(V(-0.5, 1, 0)), edge_lead()), "axe_l": (const_dir(V(0.5, 1, 0)), edge_lead())})
    A["rage"] = (1.6, "once", rage)
    checks = [("права сокира б'є", atk, "axe_r", 0.36, FWD), ("ліва сокира б'є", atk, "axe_l", 0.66, FWD),
              ("сокири в стрибку", leap, "axe_r", 0.95, V(0, -0.5, -1))]
    return "berserker", A, checks


# ------------------------------------------------------------------ 4. Відступниця: спис у правій, щит у лівій
def renegade():
    G = {"arm_r": (10, 0, 12), "fore_r": (70, 0, 0), "arm_l": (30, -25, -8), "fore_l": (70, 0, 0),
         "body": (3, 0, 0), "head": (-3, 0, 0), "leg_l": (10, 0, 0), "shin_l": (-10, 0, 0), "leg_r": (-6, 0, 0)}
    A = base(G)
    sp_guard = V(0, 0.45, -1)
    guard = {"spear": (const_dir(sp_guard), up_const(UP)), "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], guard)
    L = 0.8
    th = {"arm_r": K3((0, G["arm_r"]), (0.25, (-20, 0, 16), "in"), (0.35, (82, 0, 2), "out"), (0.5, (82, 0, 2)), (L, G["arm_r"])),
          "fore_r": K3((0, G["fore_r"]), (0.25, (95, 0, 0)), (0.35, (6, 0, 0), "out"), (0.5, (6, 0, 0)), (L, G["fore_r"])),
          "body": K3((0, G["body"]), (0.25, (-4, 22, 0)), (0.35, (14, -18, 0), "out"), (L, G["body"])),
          "leg_l": K3((0, G["leg_l"]), (0.35, (32, 0, 0), "out"), (L, G["leg_l"])),
          "shin_l": K3((0, G["shin_l"]), (0.35, (-32, 0, 0), "out"), (L, G["shin_l"])),
          "arm_l": K3((0, G["arm_l"]), (L, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (L, G["fore_l"])),
          "root": {"position": K((0, Z), (0.35, (0, -1, -2), "out"), (L, Z))}}
    arm_weapons(th, {"spear": (vkeys([(0, sp_guard), (0.25, V(0, 0.08, -1)), (0.35, V(0, -0.06, -1)), (0.5, V(0, -0.06, -1)), (L, sp_guard)]), up_const(UP)),
                     "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))})
    A["attack"] = (L, "once", th)
    blk = {"arm_l": K3((0, G["arm_l"]), (0.12, (60, -30, -6), "out"), (0.5, (60, -30, -6)), (0.8, G["arm_l"])),
           "fore_l": K3((0, G["fore_l"]), (0.12, (45, 0, 0), "out"), (0.5, (45, 0, 0)), (0.8, G["fore_l"])),
           "body": K3((0, G["body"]), (0.12, (8, 15, 0)), (0.5, (8, 15, 0)), (0.8, G["body"])),
           "arm_r": K3((0, G["arm_r"]), (0.8, G["arm_r"])), "fore_r": K3((0, G["fore_r"]), (0.8, G["fore_r"]))}
    arm_weapons(blk, guard)
    A["block"] = (0.8, "once", blk)
    bash = {"arm_l": K3((0, G["arm_l"]), (0.2, (25, 30, -25), "in"), (0.3, (80, -30, -6), "out"), (0.8, G["arm_l"])),
            "fore_l": K3((0, G["fore_l"]), (0.2, (70, 0, 0)), (0.3, (20, 0, 0), "out"), (0.8, G["fore_l"])),
            "body": K3((0, G["body"]), (0.2, (0, -25, 0)), (0.3, (15, 25, 0), "out"), (0.8, G["body"])),
            "arm_r": K3((0, G["arm_r"]), (0.8, G["arm_r"])), "fore_r": K3((0, G["fore_r"]), (0.8, G["fore_r"])),
            "root": {"position": K((0, Z), (0.3, (0, -0.8, -2), "out"), (0.8, Z))}}
    arm_weapons(bash, {"spear": (const_dir(sp_guard), up_const(UP)),
                       "shield": (vkeys([(0, V(0.15, 0, -1)), (0.2, V(0.7, 0, -0.7)), (0.3, FWD), (0.8, V(0.15, 0, -1))]), up_const(UP))})
    A["bash"] = (0.8, "once", bash)
    checks = [("вістря списа в ударі", th, "spear", 0.35, FWD), ("спис у стійці", A["idle"][2], "spear", 0, sp_guard),
              ("щит у блоці", blk, "shield", 0.3, FWD)]
    return "renegade_maiden", A, checks


# ------------------------------------------------------------------ 5. Скальд-мрець: ліра в лівій
def skald():
    G = {"arm_l": (40, 30, 0), "fore_l": (55, 0, 0), "arm_r": (35, -30, 8), "fore_r": (45, 0, 0),
         "head": (-10, 0, 0), "body": (6, 0, 0)}
    A = base(G)
    ly = {"lyre": (const_dir(V(-0.2, 0.25, -1)), up_const(V(0, 1, 0.25)))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], ly)
    song = {"fore_r": {"rotation": add(hold(G["fore_r"]), wave(12, 0.25, axis=0))},
            "arm_r": {"rotation": add(hold(G["arm_r"]), wave(6, 0.5, axis=1))},
            "head": K3((0, G["head"]), (0.4, (20, 0, 8)), (1.0, (22, 0, -8)), (1.6, (20, 0, 8)), (2.0, G["head"])),
            "body": K3((0, G["body"]), (0.4, (-8, 0, 0)), (1.6, (-8, 0, 0)), (2.0, G["body"])),
            "arm_l": K3((0, G["arm_l"]), (2.0, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (2.0, G["fore_l"]))}
    arm_weapons(song, ly)
    A["song"] = (2.0, "once", song)
    hitL = {"arm_r": K3((0, G["arm_r"]), (0.25, (120, 0, -20), "in"), (0.38, (30, 0, 0), "out"), (0.8, G["arm_r"])),
            "fore_r": K3((0, G["fore_r"]), (0.25, (20, 0, 0)), (0.38, (10, 0, 0)), (0.8, G["fore_r"])),
            "body": K3((0, G["body"]), (0.25, (0, 15, 0)), (0.38, (14, -12, 0), "out"), (0.8, G["body"])),
            "arm_l": K3((0, G["arm_l"]), (0.8, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (0.8, G["fore_l"]))}
    arm_weapons(hitL, ly)
    A["attack"] = (0.8, "once", hitL)
    checks = [("ліра лицем уперед", A["idle"][2], "lyre", 0, V(-0.2, 0.25, -1))]
    return "dead_skald", A, checks


ALL = (huskarl, archer, berserk, renegade, skald)


def verify():
    bad = 0
    for fn in ALL:
        name, A, checks = fn()
        print(name)
        for title, bones, w, t, want in checks:
            chain = SPECS[w][0] + [w]
            ok, _ = check("  " + title, bones, chain, SPECS[w][1], t, want, 0.9)
            bad += 0 if ok else 1
            grip_report(name, bones, w, t)
    return bad


if __name__ == "__main__":
    if sys.argv[1] == "--check":
        sys.exit(1 if verify() else 0)
    d = sys.argv[1]
    if verify():
        sys.exit("є помилки в напрямку зброї - нічого не записано")
    for fn in ALL:
        name, A, _ = fn()
        p = os.path.join(d, name + ".bbmodel")
        bb = json.load(open(p, encoding="utf-8"))
        write_animations(bb, A)
        json.dump(bb, open(p, "w", encoding="utf-8"), ensure_ascii=False)
        print(name, [a["name"] for a in bb["animations"]])
