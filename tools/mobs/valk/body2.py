group("root", (0, 0, 0))
def X(s, a, b): return sorted((s * a, s * b))
# ================= НОГИ: стегно (туніка+кольчуга), колінна чашка, поножі з ремінцями, чоботи з хутряним відворотом
for s in (1, -1):
    sd = "l" if s > 0 else "r"
    g = group("leg_" + sd, (s * 2, 12, 0), parent="root")
    x = X(s, 0.1, 3.9); cube(f"thigh{s}", (x[0], 6.5, -2), (x[1], 12, 2), "tunic2", g)
    x = X(s, 0.0, 4.0); cube(f"thigh_mail{s}", (x[0], 8.6, -2.1), (x[1], 10.2, 2.1), "mail", g)
    sh = group("shin_" + sd, (s * 2, 6.5, 0), parent=g)
    x = X(s, 0.1, 3.9); cube(f"shin{s}", (x[0], 0, -2), (x[1], 6.5, 2), "tunic2", sh)
    x = X(s, 0.25, 3.75); cube(f"greave{s}", (x[0], 2.0, -2.5), (x[1], 6.2, -1.8), "steel", sh)
    x = X(s, 0.25, 3.75); cube(f"greave_side{s}", (x[0], 2.0, -1.9), (x[1], 6.2, 2.15), "steel2", sh)
    x = X(s, 1.7, 2.3); cube(f"greave_ridge{s}", (x[0], 2.2, -2.7), (x[1], 6.0, -2.4), "steel3", sh)
    for k, yy in enumerate((3.2, 5.0)):
        x = X(s, 0.15, 3.85); cube(f"gstrap{s}{k}", (x[0], yy, -2.2), (x[1], yy + 0.5, 2.25), "strap", sh)
    x = X(s, 0.5, 3.5); cube(f"knee{s}", (x[0], 5.6, -2.85), (x[1], 7.6, -1.9), "steel3", sh)
    x = X(s, 1.3, 2.7); cube(f"knee_gem{s}", (x[0], 6.2, -2.95), (x[1], 7.0, -2.8), "gold", sh)
    x = X(s, -0.1, 4.1); cube(f"boot{s}", (x[0], 0, -2.7), (x[1], 2.0, 2.2), "leather", sh)
    x = X(s, 0.4, 3.6); cube(f"toe{s}", (x[0], 0, -3.2), (x[1], 1.1, -2.6), "leather", sh)
    x = X(s, -0.3, 4.3); cube(f"fur_cuff{s}", (x[0], 1.8, -2.4), (x[1], 2.6, 2.4), "fur", sh)
group("body", (0, 12, 0), parent="root")
# ================= КОРПУС
cube("torso", (-4, 12, -2), (4, 24, 2), "tunic", "body")
cube("mail_shirt", (-4.15, 12.5, -2.15), (4.15, 17.0, 2.15), "mail", "body")
# кіраса: груди, ребро, дві смуги-ламели на животі, золота окантовка, рельєф
cube("cuirass", (-4.3, 17.4, -2.5), (4.3, 23.4, 2.5), "steel", "body")
cube("cuirass_ridge", (-0.35, 17.6, -2.75), (0.35, 23.0, -2.45), "steel3", "body")
cube("cuirass_trim_top", (-4.4, 23.0, -2.62), (4.4, 23.7, 2.62), "gold", "body")
cube("cuirass_trim_bot", (-4.4, 17.2, -2.62), (4.4, 17.7, 2.62), "gold", "body")
for k, y in enumerate((15.9, 14.5)):
    w = 4.1 - k * 0.15
    cube(f"lame{k}", (-w, y, -2.45 + k * 0.05), (w, y + 1.45, 2.45 - k * 0.05), "steel" if k == 0 else "steel2", "body")
    for sx in (-1, 1):
        cube(f"lriv{k}{sx}", (sx * 3.2 - 0.3, y + 0.5, -2.6), (sx * 3.2 + 0.3, y + 1.0, -2.45), "rivet", "body")
cube("gorget", (-3.0, 23.4, -2.3), (3.0, 24.4, 2.3), "steel3", "body")
cube("gorget_trim", (-3.1, 23.9, -2.4), (3.1, 24.2, 2.4), "gold2", "body")
# сонце на грудях: диск + 8 променів + кільце
cube("sun_disc", (-1.1, 19.5, -2.85), (1.1, 21.7, -2.6), "sun", "body")
for k in range(8):
    ln = 1.8 if k % 2 == 0 else 1.2
    cube(f"ray{k}", (-0.22, 20.6, -2.78), (0.22, 20.6 + 1.1 + ln, -2.62), "gold", "body", (0, 0, k * 45), (0, 20.6, -2.7))
# пояс з пряжкою, сумкою і ременем через плече
cube("belt", (-4.5, 12.6, -2.6), (4.5, 14.0, 2.6), "strap", "body")
cube("buckle", (-1.0, 12.4, -2.85), (1.0, 14.2, -2.55), "gold", "body")
cube("buckle_in", (-0.5, 12.9, -2.95), (0.5, 13.7, -2.8), "gold2", "body")
cube("pouch", (2.4, 11.0, -2.9), (4.0, 13.2, -2.4), "leather", "body")
cube("pouch_flap", (2.3, 12.6, -3.0), (4.1, 13.4, -2.5), "strap", "body")
cube("baldric", (-0.6, 13.0, 2.55), (0.6, 24.0, 2.85), "strap", "body", (0, 0, 32), (0, 18.5, 2.7))
# передня запона з вишитим сонцем, птеруги з золотими кінчиками
cube("tabard", (-1.6, 6.0, -2.75), (1.6, 12.6, -2.35), "tunic", "body")
cube("tabard_trim", (-1.7, 5.6, -2.8), (1.7, 6.2, -2.3), "gold", "body")
cube("tabard_sun", (-0.7, 8.4, -2.85), (0.7, 9.8, -2.7), "sun", "body")
for k in range(6):
    x = -4.6 + k * 1.6
    if -1.8 < x + 0.7 < 1.8: continue
    d = abs(x + 0.7) * 0.15
    cube(f"pter_f{k}", (x, 7.4 + d, -2.65), (x + 1.4, 12.7, -2.2), "leather", "body")
    cube(f"pter_ft{k}", (x, 6.8 + d, -2.7), (x + 1.4, 7.6 + d, -2.15), "gold", "body")
for k in range(6):
    x = -4.6 + k * 1.6
    cube(f"pter_b{k}", (x, 7.0 + (k % 2) * 0.5, 2.2), (x + 1.4, 12.7, 2.65), "leather", "body")
    cube(f"pter_bt{k}", (x, 6.4 + (k % 2) * 0.5, 2.15), (x + 1.4, 7.2 + (k % 2) * 0.5, 2.7), "gold", "body")
for s in (1, -1):
    for k in range(2):
        z = -1.9 + k * 2.0
        x = X(s, 4.1, 4.65); cube(f"pter_s{s}{k}", (x[0], 7.5, z), (x[1], 12.7, z + 1.8), "leather", "body")
        cube(f"pter_st{s}{k}", (x[0] - 0.05, 6.9, z), (x[1] + 0.05, 7.7, z + 1.8), "gold", "body")
    x = X(s, 0.0, 4.2); cube(f"skirt{s}", (x[0], 8.0, -2.15), (x[1], 12.6, 2.15), "tunic", "body")
    x = X(s, 0.0, 4.25); cube(f"skirt_mail{s}", (x[0], 7.6, -2.2), (x[1], 8.6, 2.2), "mail", "body")
# ================= РУКИ: кольчужний рукав, наплічник у три пластини, наруч із ремінцями, рукавиця
for s in (1, -1):
    sd = "l" if s > 0 else "r"
    rx = {1: 28, -1: 6}[s]
    g = group("arm_" + sd, (s * 5.5, 22.5, 0), (rx, 0, s * {1: 5, -1: 11}[s]), parent="body")
    x = X(s, 4, 7); cube(f"upper{s}", (x[0], 17, -1.5), (x[1], 24, 1.5), "mail", g)
    x = X(s, 3.9, 7.1); cube(f"sleeve{s}", (x[0], 17, -1.6), (x[1], 18.2, 1.6), "tunic", g)
    for k in range(3):
        y0 = 22.0 - k * 1.35
        x = X(s, 3.4 + k * 0.15, 7.9 - k * 0.1)
        cube(f"paul{s}{k}", (x[0], y0, -2.35 + k * 0.1), (x[1], y0 + 2.4, 2.35 - k * 0.1), "steel" if k != 1 else "steel3", g,
             (0, 0, s * (14 + k * 3)), (s * 5.5, 23, 0))
        cube(f"paul_t{s}{k}", (x[0] - 0.05, y0 - 0.05, -2.4 + k * 0.1), (x[1] + 0.05, y0 + 0.45, 2.4 - k * 0.1), "gold", g,
             (0, 0, s * (14 + k * 3)), (s * 5.5, 23, 0))
    x = X(s, 5.0, 6.0); cube(f"paul_riv{s}", (x[0], 23.6, -2.5), (x[1], 24.3, -2.3), "rivet", g, (0, 0, s * 14), (s * 5.5, 23, 0))
    fr = {1: 62, -1: 38}[s]
    f = group("fore_" + sd, (s * 5.5, 17, 0), (fr, 0, 0), parent=g)
    x = X(s, 4, 7); cube(f"fore{s}", (x[0], 11, -1.5), (x[1], 17, 1.5), "mail", f)
    x = X(s, 3.75, 7.25); cube(f"bracer{s}", (x[0], 11.8, -1.75), (x[1], 16.4, 1.75), "steel", f)
    x = X(s, 3.7, 7.3); cube(f"bracer_t{s}", (x[0], 15.9, -1.8), (x[1], 16.6, 1.8), "gold", f)
    x = X(s, 3.7, 7.3); cube(f"bracer_b{s}", (x[0], 11.6, -1.8), (x[1], 12.2, 1.8), "gold", f)
    for k, yy in enumerate((13.0, 14.6)):
        x = X(s, 3.65, 7.35); cube(f"bstrap{s}{k}", (x[0], yy, -1.85), (x[1], yy + 0.5, 1.85), "strap", f)
    x = X(s, 4.1, 6.9); cube(f"glove{s}", (x[0], 9.4, -1.45), (x[1], 11.4, 1.45), "leather", f)
    x = X(s, 4.2, 6.8); cube(f"knuck{s}", (x[0], 9.2, -1.6), (x[1], 10.0, -0.9), "steel2", f)
# ================= СПИС: древко з обмоткою, кільця, вушка, листоподібне вістря з ребром і гравіруванням, червона стрічка
group("spear", (-5.5, 10.4, 0), (-44, 0, 16), parent="fore_r")
cube("shaft", (-6.0, -4, -0.5), (-5.0, 30, 0.5), "wood", "spear")
cube("grip", (-6.15, 7.6, -0.65), (-4.85, 13.4, 0.65), "grip", "spear")
for k, yy in enumerate((7.2, 13.4, 22.0)):
    cube(f"ring{k}", (-6.25, yy, -0.75), (-4.75, yy + 0.6, 0.75), "gold", "spear")
cube("butt", (-6.25, -5.6, -0.75), (-4.75, -3.6, 0.75), "steel2", "spear")
cube("butt_tip", (-5.9, -6.4, -0.4), (-5.1, -5.6, 0.4), "steel", "spear")
cube("socket", (-6.35, 29.4, -0.85), (-4.65, 31.6, 0.85), "gold", "spear")
cube("socket_band", (-6.45, 30.2, -0.95), (-4.55, 30.8, 0.95), "gold2", "spear")
for s in (1, -1):
    x = (-5.5 + s * 1.0, -5.5 + s * 2.6); x = sorted(x)
    cube(f"lug{s}", (x[0], 30.6, -0.3), (x[1], 31.4, 0.3), "steel2", "spear", (0, 0, s * -18), (-5.5, 31, 0))
cube("blade_a", (-6.6, 31.6, -0.22), (-4.4, 33.4, 0.22), "blade", "spear")
cube("blade_b", (-7.0, 33.4, -0.22), (-4.0, 36.6, 0.22), "blade", "spear")
cube("blade_c", (-6.6, 36.6, -0.2), (-4.4, 38.4, 0.2), "blade", "spear")
cube("blade_d", (-6.1, 38.4, -0.18), (-4.9, 39.6, 0.18), "blade", "spear")
cube("blade_tip", (-5.85, 39.0, -0.14), (-5.15, 40.8, 0.14), "blade", "spear", (0, 0, 45), (-5.5, 39.9, 0))
cube("blade_rib", (-5.75, 31.6, -0.38), (-5.25, 38.6, 0.38), "steel", "spear")
cube("blade_rune", (-5.68, 33.6, -0.42), (-5.32, 36.0, 0.42), "gold", "spear")
cube("ribbon_knot", (-6.4, 28.4, -0.7), (-4.6, 29.4, 0.7), "ribbon", "spear")
cube("ribbon1", (-5.0, 24.6, -0.15), (-4.2, 28.6, 0.15), "ribbon", "spear", (0, 0, -14), (-4.6, 28.6, 0))
cube("ribbon2", (-4.6, 25.6, 0.05), (-3.9, 28.6, 0.3), "ribbon", "spear", (0, 0, -30), (-4.6, 28.6, 0))
# ================= ЩИТ: дошки двох кольорів, металевий обід із заклепками, умбон із сонцем
group("shield", (5.5, 10.2, 0), parent="fore_l")
t0, t1 = 9.0, 9.8
for w, h in ((12, 6), (10.4, 9.4), (6, 12)):
    cube(f"back{w}", (5.5 - w / 2, t0 + 0.05, -h / 2), (5.5 + w / 2, t1, h / 2), "wood", "shield")
for k in range(6):
    xa = 5.5 - 6 + k * 2
    hh = [6, 9.4, 12, 12, 9.4, 6][k] / 2 - 0.2
    cube(f"plank{k}", (xa, t0 - 0.05, -hh), (xa + 2, t0 + 0.05, hh), "plank" if k % 2 == 0 else "plank2", "shield")
for w, h in ((12.6, 6.6), (11.0, 10.0), (6.6, 12.6)):
    cube(f"rim{w}", (5.5 - w / 2, t0 + 0.2, -h / 2), (5.5 + w / 2, t1 - 0.2, h / 2), "steel2", "shield")
for k in range(8):
    a = math.radians(k * 45 + 22.5)
    px, pz = 5.5 + math.cos(a) * 5.3, math.sin(a) * 5.3
    cube(f"srivet{k}", (px - 0.35, t0 - 0.2, pz - 0.35), (px + 0.35, t0, pz + 0.35), "rivet", "shield")
cube("boss_ring", (3.7, t0 - 0.35, -1.8), (7.3, t0, 1.8), "gold2", "shield")
cube("boss", (4.2, t0 - 1.0, -1.3), (6.8, t0 - 0.3, 1.3), "sun", "shield")
cube("boss_top", (4.8, t0 - 1.4, -0.7), (6.2, t0 - 0.9, 0.7), "glow", "shield")
for k in range(8):
    ln = 4.6 if k % 2 == 0 else 3.6
    cube(f"sray{k}", (5.25, t0 - 0.28, 1.6), (5.75, t0 - 0.08, ln), "sun", "shield", (0, k * 45, 0), (5.5, t0, 0))
cube("shield_strap", (5.0, t1, -3.0), (6.0, t1 + 0.4, 3.0), "strap", "shield")
# ================= ГОЛОВА: обличчя з віями, носом, рум'янцем; волосся з чубчиком і косою; шолом
group("head", (0, 24, 0), parent="body")
cube("head", (-4, 24, -4), (4, 32, 4), "skin", "head")
for s in (1, -1):
    x = s * 1.9
    cube(f"eyew{s}", (x - 1.0, 27.4, -4.06), (x + 1.0, 28.6, -4.0), "white", "head")
    cube(f"iris{s}", (x - 0.2 * s - 0.45, 27.4, -4.1), (x - 0.2 * s + 0.45, 28.5, -4.05), "eye", "head")
    cube(f"lash{s}", (x - 1.1, 28.5, -4.1), (x + 1.1, 28.9, -4.02), "lash", "head")
    cube(f"lash_end{s}", (min(x + s * 1.0, x + s * 1.5), 28.5, -4.1), (max(x + s * 1.0, x + s * 1.5), 28.75, -4.02), "lash", "head")
    cube(f"brow{s}", (x - 1.0, 29.2, -4.08), (x + 1.0, 29.55, -4.0), "hair2", "head", (0, 0, s * -6), (x, 29.4, -4))
    cube(f"blush{s}", (x - 0.7, 26.2, -4.04), (x + 0.7, 26.7, -4.0), "blush", "head")
cube("nose", (-0.4, 26.4, -4.35), (0.4, 27.9, -4.0), "nose", "head")
cube("mouth", (-0.8, 25.2, -4.06), (0.8, 25.65, -4.0), "lip", "head")
cube("hair_back", (-4.3, 24.0, 2.7), (4.3, 31.4, 4.4), "hair", "head")
for s in (1, -1):
    x = X(s, 3.6, 4.4); cube(f"hair_side{s}", (x[0], 24.2, -3.4), (x[1], 30.2, 3.0), "hair", "head")
    x = X(s, 2.7, 4.2); cube(f"lock{s}", (x[0], 21.6, -4.15), (x[1], 28.0, -3.3), "hair", "head")
    x = X(s, 3.0, 3.9); cube(f"lock_tip{s}", (x[0], 20.6, -4.1), (x[1], 21.8, -3.4), "hair2", "head")
    x = X(s, 2.2, 3.8); cube(f"fringe{s}", (x[0], 28.8, -4.2), (x[1], 29.6, -3.9), "hair", "head", (0, 0, s * 20), (s * 3, 29.2, -4))
for k in range(7):
    y = 24.4 - k * 1.55
    w = 1.25 - k * 0.07
    cube(f"braid{k}", (-w, y - 1.7, 4.1 + k * 0.28), (w, y, 5.6 + k * 0.28), "hair" if k % 2 == 0 else "hair2", "head",
         (0, 0, (8 if k % 2 else -8)), (0, y - 0.85, 4.8 + k * 0.28))
cube("braid_ring", (-0.95, 12.6, 5.4), (0.95, 13.5, 7.2), "gold", "head")
cube("braid_end", (-0.6, 11.0, 5.8), (0.6, 12.7, 6.8), "hair", "head")
# шолом: купол, золотий обруч із гравіюванням, гребінь, наносник, нащічники, заклепки, крила по 5 пер
cube("helm", (-4.5, 29.6, -4.5), (4.5, 32.8, 4.5), "steel", "head")
cube("helm_top", (-3.4, 32.8, -3.4), (3.4, 33.7, 3.4), "steel", "head")
cube("helm_cap", (-2.0, 33.7, -2.0), (2.0, 34.2, 2.0), "steel3", "head")
cube("helm_band", (-4.65, 29.3, -4.65), (4.65, 30.3, 4.65), "gold", "head")
for k in range(4):
    for s in (1, -1):
        cube(f"hriv{k}{s}", (s * (1.5 + k * 0.9) - 0.25, 29.6, -4.8), (s * (1.5 + k * 0.9) + 0.25, 30.0, -4.6), "rivet", "head")
cube("helm_crest", (-0.45, 30.2, -4.95), (0.45, 34.6, 3.6), "gold", "head")
cube("crest_tail", (-0.35, 31.0, 3.4), (0.35, 34.0, 5.2), "gold2", "head", (-20, 0, 0), (0, 33, 4))
cube("nasal", (-0.45, 26.8, -4.8), (0.45, 30.2, -4.45), "steel3", "head")
for s in (1, -1):
    x = X(s, 3.6, 4.7); cube(f"cheek{s}", (x[0], 25.2, -4.4), (x[1], 29.6, -1.2), "steel", "head")
    x = X(s, 3.55, 4.75); cube(f"cheek_t{s}", (x[0], 25.0, -4.45), (x[1], 25.6, -1.15), "gold", "head")
for s in (1, -1):
    for k in range(5):
        ln, rz = 6.4 - k * 0.9, 18 + k * 14
        x0 = s * 4.6
        cube(f"hwing{s}{k}", (min(x0, x0 + s * ln), 30.8, -0.9 + k * 0.75), (max(x0, x0 + s * ln), 32.0, -0.4 + k * 0.75),
             ["feather", "feather2", "feather", "feather4", "feather2"][k], "head", (0, s * -24, s * rz), (x0, 31.4, 0))
    x = X(s, 4.4, 5.4); cube(f"hwing_base{s}", (x[0], 30.4, -1.3), (x[1], 32.4, 0.9), "gold", "head")
# ================= КРИЛА: чарівні. Широкий розмах, чотири шари: покривні (золотаві), другорядні (білі),
# махові (білі з перлинним переходом у сяйво), за ними напівпрозоре сяйво. Кінчики світяться блакитним і бузковим.
for s in (1, -1):
    sd = "l" if s > 0 else "r"
    g = group("wing_" + sd, (s * 1.6, 21.5, 2.6), (0, s * -32, s * 16), parent="body")
    N = 12
    for i in range(N):
        k = i / (N - 1)
        x0 = 1.2 + i * 1.75
        top = 23.4 + i * 0.95 - 3.2 * k * k
        ln = 6 + i * 1.7 + 3 * math.sin(math.pi * k)
        z = 3.1 + i * 0.03
        w = 2.3 if i < N - 3 else 2.0
        xs = X(s, x0, x0 + w)
        R, O = (0, 0, s * (4 + i * 3.4)), (s * (x0 + w / 2), top, z)
        # сяйво: ширше за перо, позаду
        cube(f"halo{sd}{i}", (xs[0] - 0.5, top - ln - 2.2, z + 0.45), (xs[1] + 0.5, top - ln * 0.35, z + 0.55),
             ["halo", "halo2"][i % 2], g, R, O)
        cube(f"prim{sd}{i}", (xs[0], top - ln, z), (xs[1], top, z + 0.4), ["feather", "feather2"][i % 2], g, R, O)
        cube(f"shaft{sd}{i}", (s * (x0 + w / 2) - 0.12, top - ln + 1.2, z - 0.06), (s * (x0 + w / 2) + 0.12, top - 0.5, z + 0.02),
             "shaft", g, R, O)
        cube(f"ptip{sd}{i}", (xs[0] + 0.1, top - ln - 1.8, z + 0.02), (xs[1] - 0.1, top - ln + 1.4, z + 0.38),
             ["aura", "aura2"][i % 2], g, R, O)
        cube(f"sec{sd}{i}", (xs[0] - 0.1, top - ln * 0.6, z - 0.35), (xs[1] + 0.1, top, z - 0.02), ["feather2", "feather"][i % 2], g, R, O)
        cube(f"cov{sd}{i}", (xs[0] - 0.2, top - 3.6, z - 0.7), (xs[1] + 0.2, top + 0.7, z - 0.32), "feather3", g, R, O)
    xs = X(s, 0.6, 21.5)
    cube(f"wbone{sd}", (xs[0], 23.1, 2.3), (xs[1], 24.5, 2.9), "shaft", g, (0, 0, s * 25), (s * 1.6, 23.5, 2.6))
    xs = X(s, 0.6, 3.6)
    cube(f"wroot{sd}", (xs[0], 20.4, 2.3), (xs[1], 23.8, 3.1), "feather3", g)
