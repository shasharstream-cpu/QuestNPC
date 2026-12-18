"""Tiny software renderer for Minecraft block models (cuboids, y-rotation, MC uv rules, face shading)."""
import json, math, sys
import numpy as np
from PIL import Image

def load_tex(texdir, ref):
    name = ref.split(":")[-1].split("/")[-1]
    return np.asarray(Image.open(f"{texdir}/{name}.png").convert("RGBA")).astype(np.float32)

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}

def face_quad(f, t, face):
    x0, y0, z0 = f; x1, y1, z1 = t
    # vertices ordered: top-left, top-right, bottom-right, bottom-left as seen from outside
    return {
        "north": [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
        "south": [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
        "east":  [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        "west":  [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        "up":    [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down":  [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }[face]

def render(model_path, texdir, size=512, yaw=35, pitch=30, scale=None, bg=(34, 36, 44), center_y=10, texs=None):
    m = json.load(open(model_path)) if isinstance(model_path, str) else model_path
    if texs is None:
        texs = {k: load_tex(texdir, v) for k, v in m["textures"].items() if not v.startswith("#")}
    img = np.zeros((size, size, 3), np.float32); img[:] = bg
    # subtle vertical gradient background
    for yy in range(size):
        img[yy] = np.array(bg) * (1.15 - 0.35 * yy / size)
    zbuf = np.full((size, size), -1e9, np.float32)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    scale = scale or size / 34.0
    def proj(p):
        x, y, z = p[0] - 8, p[1] - center_y, p[2] - 8
        x, z = x * cy - z * sy, x * sy + z * cy
        y, z = y * cp - z * sp, y * sp + z * cp
        return np.array([size / 2 + x * scale, size / 2 - y * scale, z])  # z toward viewer = bigger
    for el in m["elements"]:
        rot = el.get("rotation")
        def tr(v):
            v = np.array(v, np.float64)
            if rot:
                o = np.array(rot["origin"]); a = math.radians(rot["angle"])
                d = v - o; c, s = math.cos(a), math.sin(a)
                if rot["axis"] == "y":
                    d = np.array([d[0] * c + d[2] * s, d[1], -d[0] * s + d[2] * c])
                elif rot["axis"] == "x":
                    d = np.array([d[0], d[1] * c - d[2] * s, d[1] * s + d[2] * c])
                else:
                    d = np.array([d[0] * c - d[1] * s, d[0] * s + d[1] * c, d[2]])
                v = o + d
            if "_post" in el:
                v = el["_post"](v)
            return v
        for fname, fc in el["faces"].items():
            tex = texs[fc["texture"].lstrip("#")]
            th, tw = tex.shape[:2]
            u0, v0, u1, v1 = fc["uv"]
            quad = [proj(tr(v)) for v in face_quad(el["from"], el["to"], fname)]
            uvs = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            shade = 1.0 if el.get("shade") is False else SHADE[fname]
            shade *= el.get("_tint", 1.0)
            for tri in ((0, 1, 2), (0, 2, 3)):
                P = np.array([quad[i] for i in tri]); UV = np.array([uvs[i] for i in tri])
                (ax, ay, az), (bx, by, bz), (qx, qy, qz) = P
                den = (by - qy) * (ax - qx) + (qx - bx) * (ay - qy)
                if abs(den) < 1e-9: continue
                xmin, xmax = int(max(0, min(ax, bx, qx))), int(min(size - 1, max(ax, bx, qx)) + 1)
                ymin, ymax = int(max(0, min(ay, by, qy))), int(min(size - 1, max(ay, by, qy)) + 1)
                if xmin >= xmax or ymin >= ymax: continue
                X, Y = np.meshgrid(np.arange(xmin, xmax) + 0.5, np.arange(ymin, ymax) + 0.5)
                l1 = ((by - qy) * (X - qx) + (qx - bx) * (Y - qy)) / den
                l2 = ((qy - ay) * (X - qx) + (ax - qx) * (Y - qy)) / den
                l3 = 1 - l1 - l2
                inside = (l1 >= -1e-6) & (l2 >= -1e-6) & (l3 >= -1e-6)
                Z = l1 * az + l2 * bz + l3 * qz
                U = l1 * UV[0, 0] + l2 * UV[1, 0] + l3 * UV[2, 0]
                V = l1 * UV[0, 1] + l2 * UV[1, 1] + l3 * UV[2, 1]
                tx = np.clip((U / 16 * tw).astype(int), 0, tw - 1)
                ty = np.clip((V / 16 * th).astype(int), 0, th - 1)
                col = tex[ty, tx]
                sub = zbuf[ymin:ymax, xmin:xmax]
                ok = inside & (Z > sub) & (col[..., 3] > 0)
                sub[ok] = Z[ok]
                img[ymin:ymax, xmin:xmax][ok] = col[..., :3][ok] * shade
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))

if __name__ == "__main__":
    model, texdir, out, yaw = sys.argv[1], sys.argv[2], sys.argv[3], float(sys.argv[4])
    render(model, texdir, yaw=yaw).save(out)
