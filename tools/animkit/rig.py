"""rig - кістки моделі в просторі: де опиниться точка кістки за пози (FK) і як поставити руку так,
щоб кулак був у потрібному місці (IK). Пози - у «людських» знаках, як в animkit / weaponkit / modelkit.

Навіщо: удар виглядає правильно, тільки коли кулак іде по дузі, а не крутиться на місці. Тепер у ключах
задається, ДЕ кулак (і куди дивиться зброя), а кути плеча й ліктя рахуються самі.
"""
import math
import numpy as np
from weaponkit import rotm


class Rig:
    def __init__(self, bb):
        self.par, self.org, self.rest = {}, {}, {}

        def walk(n, p):
            if isinstance(n, dict):
                self.par[n["name"]] = p
                self.org[n["name"]] = np.array(n["origin"], float)
                self.rest[n["name"]] = tuple(n.get("rotation", (0, 0, 0)))
                for c in n.get("children", []):
                    walk(c, n["name"])
        for n in bb["outliner"]:
            walk(n, None)

    def chain(self, bone):
        out = []
        while bone:
            out.insert(0, bone)
            bone = self.par[bone]
        return out

    def point(self, bone, p, pose, offs=None, scl=None):
        """Світова позиція точки p (координати моделі в спокої), що належить кістці bone."""
        offs, scl = offs or {}, scl or {}
        p = np.array(p, float)
        for g in reversed(self.chain(bone)):
            r0, r = self.rest[g], pose.get(g, (0, 0, 0))
            M = rotm((r0[0] + r[0], r0[1] + r[1], r0[2] + r[2]))
            o = self.org[g]
            p = M @ ((p - o) * np.array(scl.get(g, (1, 1, 1)), float)) + o + np.array(offs.get(g, (0, 0, 0)), float)
        return p

    def local(self, bone, w, pose, offs=None):
        """Обернене до point (без масштабу): світова точка -> координати кістки bone у спокої."""
        offs = offs or {}
        p = np.array(w, float)
        for g in self.chain(bone):
            r0, r = self.rest[g], pose.get(g, (0, 0, 0))
            M = rotm((r0[0] + r[0], r0[1] + r[1], r0[2] + r[2]))
            o = self.org[g]
            p = M.T @ (p - o - np.array(offs.get(g, (0, 0, 0)), float)) + o
        return p

    def matrix(self, bone, pose):
        P = np.eye(3)
        for g in self.chain(bone):
            r0, r = self.rest[g], pose.get(g, (0, 0, 0))
            P = P @ rotm((r0[0] + r[0], r0[1] + r[1], r0[2] + r[2]))
        return P

    def arm_ik(self, side, target, pose, hand=None, seed=None, offs=None, elbow=(0, 150), w_seed=0.002):
        """Кути плеча (x, y, z) і ліктя (x) так, щоб точка hand передпліччя (кулак) стала в target.
        side: "l" / "r". seed - стартові кути (і м'яка «пам'ять», щоб рука не викручувалась)."""
        arm, fore = "arm_" + side, "fore_" + side
        if hand is None:
            hand = self.org[fore] + np.array([0, -5.4, 0])
        seed = np.array(seed if seed is not None else (30, 0, 0, 40), float)
        target = np.array(target, float)

        def cost(v):
            ps = dict(pose)
            ps[arm] = (v[0], v[1], v[2])
            ps[fore] = (v[3], 0, 0)
            e = self.point(fore, hand, ps, offs) - target
            pen = 0.0
            if v[3] < elbow[0]:
                pen += (elbow[0] - v[3]) ** 2
            if v[3] > elbow[1]:
                pen += (v[3] - elbow[1]) ** 2
            return float(e @ e) + w_seed * float(((v - seed) ** 2).sum()) + pen
        v = nelder_mead(cost, seed, step=25)
        v = nelder_mead(cost, v, step=6)
        return (v[0], v[1], v[2]), (v[3], 0, 0), math.sqrt(max(0.0, cost(v) - w_seed * float(((v - seed) ** 2).sum())))


def nelder_mead(f, x0, step=10.0, iters=600, tol=1e-7):
    n = len(x0)
    pts = [np.array(x0, float)]
    for i in range(n):
        p = np.array(x0, float)
        p[i] += step
        pts.append(p)
    vals = [f(p) for p in pts]
    for _ in range(iters):
        order = np.argsort(vals)
        pts = [pts[i] for i in order]
        vals = [vals[i] for i in order]
        if abs(vals[-1] - vals[0]) < tol:
            break
        c = sum(pts[:-1]) / n
        xr = c + (c - pts[-1])
        fr = f(xr)
        if fr < vals[0]:
            xe = c + 2 * (c - pts[-1])
            fe = f(xe)
            pts[-1], vals[-1] = (xe, fe) if fe < fr else (xr, fr)
        elif fr < vals[-2]:
            pts[-1], vals[-1] = xr, fr
        else:
            xc = c + 0.5 * (pts[-1] - c)
            fc = f(xc)
            if fc < vals[-1]:
                pts[-1], vals[-1] = xc, fc
            else:
                pts = [pts[0] + 0.5 * (p - pts[0]) for p in pts]
                vals = [f(p) for p in pts]
    return pts[int(np.argmin(vals))]
