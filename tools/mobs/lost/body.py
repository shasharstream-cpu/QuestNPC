group("root", (0, 0, 0))
# ноги в обмерзлих чоботях (під робою видно тільки низ)
for s in (1, -1):
    g = group("leg_" + ("l" if s > 0 else "r"), (s * 2, 12, 0), parent="root")
    lo = sorted((s * 0.2, s * 3.8)); cube(f"leg{s}", (lo[0], 0, -1.9), (lo[1], 12, 1.9), "robe2", g)
    lo = sorted((s * 0.0, s * 4.0)); cube(f"boot{s}", (lo[0], 0, -2.2), (lo[1], 3.5, 2.2), "boot", g)
    lo = sorted((s * 0.3, s * 3.7)); cube(f"boot_snow{s}", (lo[0], 3.2, -2.3), (lo[1], 4.0, 2.3), "snow", g)
group("body", (0, 12, 0), parent="root")
# роба віладжера: довга, до щиколоток; подертий обмерзлий поділ
cube("torso", (-4, 12, -3), (4, 24, 3), "robe", "body")
cube("robe", (-4.5, 5.5, -3.5), (4.5, 24.5, 3.5), "robe", "body")
for k in range(9):
    x = -4.5 + k
    d = [0.0, 1.6, 0.6, 2.2, 0.9, 1.8, 0.3, 2.4, 1.1][k]
    cube(f"hem_f{k}", (x, 5.5 - d, -3.6), (x + 1, 5.6, -3.0), "hem", "body")
    cube(f"hem_b{k}", (x, 5.5 - [1.4, 0.5, 2.0, 0.8, 2.5, 0.4, 1.7, 0.9, 2.1][k], 3.0), (x + 1, 5.6, 3.6), "hem", "body")
cube("patch", (1.2, 8, -3.62), (3.6, 10.6, -3.5), "patch", "body")
cube("belt", (-4.6, 13.2, -3.6), (4.6, 14.4, 3.6), "rope", "body")
cube("belt_knot", (-1.4, 11.2, -3.9), (-0.4, 13.4, -3.5), "rope", "body")
# іній на подолі
for k in range(6):
    a = random.uniform(-4, 4)
    cube(f"frost{k}", (a, 5.6, -3.7), (a + random.uniform(0.8, 1.6), 5.6 + random.uniform(0.6, 2.0), -3.55), "frost", "body")
# хутряна накидка на плечах
cube("mantle", (-5.4, 20.5, -3.9), (5.4, 24.6, 3.9), "fur", "body")
cube("mantle_back", (-5.0, 15.5, 3.0), (5.0, 21.0, 4.0), "fur2", "body")
for k in range(7):
    x = -5.2 + k * 1.6
    cube(f"tuft{k}", (x, 19.6 - (k % 2) * 0.7, -4.0), (x + 1.4, 20.6, -3.4), "fur", "body")
# складені руки віладжера: група нахилена на 43°, як у ванілі; кожна рука окремо, щоб розгортати перед ударом
group("arms", (0, 21, -1), (43, 0, 0), parent="body")
group("arm_l", (4, 21, -1), parent="arms")
group("arm_r", (-4, 21, -1), parent="arms")
cube("sleeve_l", (4, 15, -3), (8, 23, 1), "robe", "arm_l")
cube("sleeve_r", (-8, 15, -3), (-4, 23, 1), "robe", "arm_r")
cube("hand_l", (0, 15, -3), (4, 19, 1), "robe", "arm_l")
cube("hand_r", (-4, 15, -3), (0, 19, 1), "robe", "arm_r")
cube("cuffs_l", (3.8, 14.8, -3.2), (8.2, 15.8, 1.2), "fur", "arm_l")
cube("cuffs_r", (-8.2, 14.8, -3.2), (-3.8, 15.8, 1.2), "fur", "arm_r")
cube("palm_l", (0.4, 14.7, -2.6), (3.4, 15.1, 0.6), "skin", "arm_l")
cube("palm_r", (-3.4, 14.7, -2.6), (-0.4, 15.1, 0.6), "skin", "arm_r")
cube("cross_frost", (-3.5, 18.9, -2.6), (1.5, 19.15, 0.6), "frost", "arm_r")
# ліхтар на ланцюжку з рук (окрема кістка, щоб гойдався)
group("lantern", (0, 15.5, -4.7), parent="body")
for k in range(3):
    cube(f"chain{k}", (-0.25, 14.4 - k * 1.2, -4.95), (0.25, 15.4 - k * 1.2, -4.45), "chain", "lantern")
cube("lan_top", (-1.6, 10.4, -6.3), (1.6, 11.2, -3.1), "metal", "lantern")
cube("lan_glass", (-1.3, 7.2, -6.0), (1.3, 10.4, -3.4), "glow", "lantern")
cube("lan_core", (-0.6, 7.8, -5.3), (0.6, 9.6, -4.1), "ice", "lantern", (0, 45, 0), (0, 8.7, -4.7))
cube("lan_bottom", (-1.6, 6.6, -6.3), (1.6, 7.3, -3.1), "metal", "lantern")
for sx in (-1, 1):
    for sz in (-1, 1):
        cube(f"lan_bar{sx}{sz}", (sx * 1.45 - 0.2, 7.2, -4.7 + sz * 1.45 - 0.2), (sx * 1.45 + 0.2, 10.4, -4.7 + sz * 1.45 + 0.2), "metal", "lantern")
cube("lan_ring", (-0.5, 11.2, -4.85), (0.5, 12.2, -4.55), "chain", "lantern")
# голова віладжера: висока, ніс, брови в інеї, світлі очі
group("head", (0, 24, 0), parent="body")
cube("head", (-4, 24, -4), (4, 34, 4), "skin", "head")
cube("nose", (-1, 23, -6), (1, 27, -4), "skin2", "head")
cube("brow", (-3.4, 30.2, -4.12), (3.4, 30.9, -4.0), "brow", "head")
for s in (1, -1):
    x = s * 2.2
    cube(f"eye{s}", (x - 1, 28.6, -4.08), (x + 1, 29.8, -4.0), "eye", "head")
    cube(f"pupil{s}", (x - 0.3 * s - 0.3, 28.7, -4.12), (x - 0.3 * s + 0.3, 29.7, -4.06), "pupil", "head")
cube("frost_cheek", (-3.6, 25.4, -4.06), (-2.2, 26.2, -4.0), "frost", "head")

# капюшон: відкритий спереду, звисає на плечі
cube("hood_top", (-4.8, 33.6, -4.9), (4.8, 35.2, 4.8), "hood", "head")
cube("hood_l", (3.9, 23.6, -4.9), (5.0, 34.0, 4.8), "hood", "head")
cube("hood_r", (-5.0, 23.6, -4.9), (-3.9, 34.0, 4.8), "hood", "head")
cube("hood_back", (-4.8, 22.0, 4.0), (4.8, 34.0, 5.0), "hood", "head")
cube("hood_tip", (-1.5, 30.0, 4.8), (1.5, 34.5, 6.8), "hood", "head", (-25, 0, 0), (0, 32, 5))
cube("hood_brim", (-5.1, 33.0, -5.3), (5.1, 34.0, -4.6), "hood2", "head")
cube("hood_snow", (-4.6, 35.2, -4.4), (4.4, 35.9, 3.2), "snow", "head")
# бурульки з краю капюшона
for k, (x, ln) in enumerate([(-4.4, 2.6), (-3.1, 1.4), (-1.6, 2.0), (2.1, 1.1), (3.4, 2.4), (4.5, 1.6)]):
    cube(f"icicle{k}", (x - 0.35, 33.0 - ln, -5.2), (x + 0.35, 33.0, -4.7), "ice", "head")
    cube(f"icicle_tip{k}", (x - 0.15, 33.0 - ln - 0.8, -5.05), (x + 0.15, 33.0 - ln, -4.85), "ice2", "head")
for k, (y, ln) in enumerate([(26, 1.6), (29, 2.2)]):
    for s in (1, -1):
        cube(f"side_ice{k}{s}", (s * 4.9 - 0.3, y - ln, -4.6), (s * 4.9 + 0.3, y, -4.0), "ice", "head")
