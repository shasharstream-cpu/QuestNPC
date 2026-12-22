tex = Image.fromarray(T, "RGBA")
elements, groups = [], {}
def group(name, origin, rot=(0, 0, 0), parent=None):
    g = {"name": name, "origin": list(origin), "rotation": list(rot), "color": 0, "uuid": U(), "export": True,
         "mirror_uv": False, "isOpen": True, "locked": False, "visibility": True, "autouv": 0, "children": []}
    groups[name] = (g, parent)
    if parent: groups[parent][0]["children"].append(g)
    return name
def cube(name, frm, to, mat, grp, rot=(0, 0, 0), origin=None):
    frm, to = list(frm), list(to)
    dx, dy, dz = to[0] - frm[0], to[1] - frm[1], to[2] - frm[2]
    sx, sy = tile(MATS.index(mat))
    def uv(a, b):
        a, b = max(1, min(16, round(a))), max(1, min(16, round(b)))
        return [sx, sy, sx + a, sy + b]
    faces = {"north": uv(dx, dy), "south": uv(dx, dy), "east": uv(dz, dy), "west": uv(dz, dy), "up": uv(dx, dz), "down": uv(dx, dz)}
    e = {"name": name, "box_uv": False, "rescale": False, "locked": False, "render_order": "default", "allow_mirror_modeling": True,
         "from": frm, "to": to, "autouv": 0, "color": MATS.index(mat) % 8,
         "origin": list(origin or [(frm[0] + to[0]) / 2, (frm[1] + to[1]) / 2, (frm[2] + to[2]) / 2]),
         "rotation": list(rot), "faces": {k: {"uv": v, "texture": 0} for k, v in faces.items()}, "type": "cube", "uuid": U(), "_mat": mat}
    elements.append(e)
    groups[grp][0]["children"].append(e["uuid"])
def mirror(name, frm, to, mat, grp, rot=(0, 0, 0), origin=None):
    cube(name + "_l", frm, to, mat, grp, rot, origin)
    f2, t2 = [-to[0], frm[1], frm[2]], [-frm[0], to[1], to[2]]
    o2 = None if origin is None else [-origin[0], origin[1], origin[2]]
    cube(name + "_r", f2, t2, mat, grp, (rot[0], -rot[1], -rot[2]), o2)
def flower(name, x, y, z, s, grp):
    cube(name, (x - s, y - s, z - s), (x + s, y + s, z + s), "rose", grp, (random.uniform(-20, 20), random.uniform(0, 45), random.uniform(-20, 20)), (x, y, z))
