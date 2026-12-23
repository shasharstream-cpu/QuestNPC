"""weaponkit - зброя в анімаціях animkit тримається правильно.

Проблема, яку це закриває: зброя - дочірня кістка передпліччя. Якщо крутити руку, а кут зброї підбирати
на око, вістря легко дивиться назад, а лезо б'є обухом. Тут навпаки: задаєш, КУДИ в світі має дивитись
зброя (напрям вістря/держака і напрям леза), а поворот кістки зброї рахується сам у кожному кадрі з
урахуванням корпусу, плеча й ліктя. Плюс check(): числова перевірка готових анімацій.

Осі моделі: +Y вгору, -Z - вперед (куди дивиться обличчя), +X - ліва сторона моделі.
Знаки поворотів «людські» (= звичайна математика, R = Rz @ Ry @ Rx), як в animkit і modelkit.
"""
import math
import numpy as np

FWD = (0, 0, -1)
UP = (0, 1, 0)
BACK = (0, 0, 1)
DOWN = (0, -1, 0)


def rotm(r):
    x, y, z = [math.radians(v) for v in r]
    Rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    Ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    Rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


def euler(R):
    """Обернене до rotm: R = Rz @ Ry @ Rx -> (x, y, z) у градусах."""
    sy = -R[2, 0]
    sy = max(-1.0, min(1.0, sy))
    y = math.asin(sy)
    if abs(sy) < 0.9999:
        x = math.atan2(R[2, 1], R[2, 2])
        z = math.atan2(R[1, 0], R[0, 0])
    else:
        x = math.atan2(-R[1, 2], R[1, 1])
        z = 0.0
    return (math.degrees(x), math.degrees(y), math.degrees(z))


def unit(v):
    v = np.array(v, float)
    n = np.linalg.norm(v)
    return v / n if n > 1e-9 else v


def frame(f, u):
    """Ортонормований базис із «вперед» f і «вгору» u (u підправляється, щоб бути перпендикулярним)."""
    f = unit(f)
    u = np.array(u, float) - f * float(np.dot(u, f))
    if np.linalg.norm(u) < 1e-6:
        u = np.array([0, 1.0, 0]) if abs(f[1]) < 0.9 else np.array([0, 0, -1.0])
        u = u - f * float(np.dot(u, f))
    u = unit(u)
    s = np.cross(f, u)
    return np.stack([f, u, s], axis=1)


def vkeys(points):
    """[(час, вектор[, крива]), ...] -> f(t): напрям, що плавно повертається між ключами, по сфері.
    Крива - як у animkit.keys ("ease", "in", "out", "linear"...); без неї - косинусна."""
    pts = [(p[0], unit(p[1]), p[2] if len(p) > 2 else None) for p in points]

    def f(t):
        if t <= pts[0][0]:
            return pts[0][1]
        for (t0, a, _), (t1, b, e) in zip(pts, pts[1:]):
            if t0 <= t <= t1:
                k = (t - t0) / (t1 - t0) if t1 > t0 else 1.0
                if e:
                    from animkit import EASES
                    k = EASES[e](k)
                else:
                    k = 0.5 - 0.5 * math.cos(math.pi * k)
                d = float(np.clip(np.dot(a, b), -1, 1))
                om = math.acos(d)
                if om < 1e-4:
                    return unit(a + (b - a) * k)
                if abs(om - math.pi) < 1e-3:
                    # протилежні напрями: повертаємо через «вгору»
                    mid = unit(np.cross(a, [1, 0, 0])) if abs(a[0]) < 0.9 else unit(np.cross(a, [0, 1, 0]))
                    return unit(a * math.cos(math.pi * k) + mid * math.sin(math.pi * k))
                return unit((math.sin((1 - k) * om) * a + math.sin(k * om) * b) / math.sin(om))
        return pts[-1][1]
    return f


def const_dir(v):
    v = unit(v)
    return lambda t: v


def edge_lead(side=(1, 0, 0)):
    """Лезо попереду руху для удару в площині «вперед-вниз»: edge = d x side."""
    side = np.array(side, float)

    def g(d):
        e = np.cross(d, side)
        return e if np.linalg.norm(e) > 1e-6 else np.array([0, 0, -1.0])
    return g


def aim(bones, chain, rest_dir, rest_up, dir_fn, up_fn, rest_rot=None):
    """Функція t -> (x, y, z) для кістки зброї.
    bones: словник анімації {кістка: {"rotation": f}}; chain: батьки від кореня до передпліччя, напр.
    ["body", "arm_r", "fore_r"]; rest_dir / rest_up - куди дивляться вістря і лезо у моделі в спокої;
    dir_fn(t) - потрібний напрям вістря у світі; up_fn(d) або up_fn(t) - напрям леза (функція від d чи t).
    rest_rot: {кістка: (x, y, z)} - повороти кісток у самій моделі (якщо не нулі)."""
    rest_rot = rest_rot or {}
    Rr = frame(rest_dir, rest_up)

    def f(t):
        P = np.eye(3)
        for b in chain:
            a = bones.get(b, {}).get("rotation")
            v = a(t) if a else (0, 0, 0)
            r0 = rest_rot.get(b, (0, 0, 0))
            P = P @ rotm((r0[0] + v[0], r0[1] + v[1], r0[2] + v[2]))
        d = unit(dir_fn(t))
        if getattr(up_fn, "by_time", False):
            u = up_fn(t)
        else:
            try:
                u = up_fn(d)
            except TypeError:
                u = up_fn(t)
        W = frame(d, u) @ Rr.T
        L = P.T @ W
        return euler(L)
    return f


def world_dir(bones, chain, rest_vec, t, rest_rot=None):
    """Куди в момент t дивиться вектор rest_vec кістки (останньої в chain) у світі."""
    rest_rot = rest_rot or {}
    P = np.eye(3)
    for b in chain:
        a = bones.get(b, {}).get("rotation")
        v = a(t) if a else (0, 0, 0)
        r0 = rest_rot.get(b, (0, 0, 0))
        P = P @ rotm((r0[0] + v[0], r0[1] + v[1], r0[2] + v[2]))
    return P @ unit(rest_vec)


def check(name, bones, chain, rest_vec, t, want, min_dot=0.8):
    """Перевірка: у момент t вектор зброї дивиться приблизно туди, куди треба. Повертає (ok, dot)."""
    d = world_dir(bones, chain, rest_vec, t)
    dot = float(np.dot(d, unit(want)))
    ok = dot >= min_dot
    print(("OK  " if ok else "FAIL") + f" {name}: t={t:.2f} напрям={np.round(d, 2)} хочу={np.round(unit(want), 2)} cos={dot:.2f}")
    return ok, dot
