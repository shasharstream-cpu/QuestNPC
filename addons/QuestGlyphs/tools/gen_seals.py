"""Печаті-талісмани 16x16: вертикальна паперова смужка, кручений шнур угорі, власні знаки чорнилом,
воскова печатка гліцинії внизу. Кожна печать - свій колір чорнила, паперу й знак. python3 gen_seals.py <out>"""
import sys, random
from PIL import Image, ImageDraw, ImageFont
OUT = sys.argv[1] if len(sys.argv) > 1 else "."
def hx(s): s = s.lstrip('#'); return tuple(int(s[i:i+2], 16) for i in (0, 2, 4)) + (255,)

# знаки 4x7 (наш «шрифт», не ієрогліфи): # - чорнило, + - другорядний штрих
GLYPHS = {
    "thurisaz":  ["..#.", ".##.", "##..", ".###", "..#.", ".#..", "#..."],   # блискавка
    "raidho": [".##.", "#..#", "...#", "..#.", ".#..", "#.++", ".##."],   # петля повернення
    "perthro":  ["#..#", ".##.", "....", "+##+", "....", ".##.", "#..#"],   # склеплені повіки
    "algiz":["####", "#..#", "....", ".##.", "....", "#..#", "####"],   # закриті вуста
    "wisteria":   [".#..", ".#..", "###.", ".#..", "#.#.", "#.#+", ".#.#"],   # стовбур і корені
    "isa":    ["#..#", ".##.", "####", "....", "####", ".##.", "#..#"],   # перевернуте небо
    "ehwaz":   ["#...", "##..", "#.#.", ".##.", ".#.#", "..##", "...#"],   # перехрестя
    "ingwaz": ["..#.", ".#.#", "#.+#", ".#.#", "..#.", ".+#+", ".##."],   # насінина й паросток
    "rose":   [".##.", "#++#", ".##.", "..#.", "+##.", "..#+", "..#."],   # троянда на стеблі з тереном
    "jera":  [".#.#", "#.#.", ".#.#", "..#.", ".+#.", "..#.", ".##."],   # квітучий слід
}
SEALS = [
    # id, назва, папір, чорнило, віск
    ("thurisaz", "Печать Турисаз", "#efe4c8", "#2a3a8a", "#e8c030"),
    ("raidho", "Печать Райдо", "#eadfcf", "#3a2a5a", "#8a5ae0"),
    ("perthro", "Печать Перто", "#ece2f0", "#5a2a8a", "#b48cff"),
    ("algiz", "Печать Альгіз", "#e4e0d8", "#202020", "#6a6a7a"),
    ("wisteria", "Печать Вістерії", "#e8dcc0", "#3a5a20", "#6a8e3a"),
    ("isa", "Печать Іси", "#e0e8f0", "#1a4a7a", "#5ab0ff"),
    ("ehwaz", "Печать Ехваз", "#efe6dc", "#7a1a2a", "#e05a6a"),
    ("jera", "Печать Йери", "#f2e8e0", "#8a3a6a", "#ff9ad0"),
    ("ingwaz", "Печать Інгваз", "#eef0dc", "#2a5a1a", "#8ed04a"),
    ("rose", "Печать Виклику Дівчати Трояндового Куща", "#2a1418", "#e8203c", "#c8a040"),
]

def seal(sid, paper, ink, wax):
    r = random.Random(sid)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0)); px = im.load()
    P, I, W = hx(paper), hx(ink), hx(wax)
    shade = tuple(int(c * 0.82) for c in P[:3]) + (255,)
    edge = tuple(int(c * 0.62) for c in P[:3]) + (255,)
    # смужка паперу x5..10, y2..14, з легкою нерівністю
    for y in range(2, 15):
        for x in range(5, 11):
            c = P if x < 9 else shade
            if r.random() < 0.08:
                c = shade
            px[x, y] = c
    for y in range(2, 15):
        px[4, y] = edge; px[11, y] = edge
    for x in range(4, 12):
        px[x, 15] = edge
    # нижній край зубцями (рваний папір)
    for x in (5, 7, 9):
        px[x, 14] = (0, 0, 0, 0); px[x, 15] = edge if x != 7 else (0, 0, 0, 0)
    # кручений шнур угорі (смугастий)
    for x in range(3, 13):
        px[x, 1] = hx("#c8a060") if x % 2 else hx("#8a6030")
        px[x, 0] = hx("#5a3a18") if x % 3 == 0 else (0, 0, 0, 0)
    px[3, 2] = hx("#8a6030"); px[12, 2] = hx("#c8a060")
    # рамка-лінія чорнилом угорі
    for x in range(5, 11):
        px[x, 3] = I if x % 2 == 0 else tuple(int(c * 0.7 + 255 * 0.3) for c in I[:3]) + (255,)
    # знак
    g = GLYPHS[sid]
    soft = tuple(int(I[i] * 0.55 + P[i] * 0.45) for i in range(3)) + (255,)
    for j, row in enumerate(g):
        for i, ch in enumerate(row):
            if ch == '#':
                px[6 + i, 4 + j] = I
            elif ch == '+':
                px[6 + i, 4 + j] = soft
    # воскова печатка внизу (кружок 3x3 зі світлою точкою)
    for (dx, dy) in [(0, 0), (1, 0), (2, 0), (0, 1), (1, 1), (2, 1), (0, 2), (1, 2), (2, 2)]:
        px[6 + dx, 11 + dy] = W
    px[6, 11] = tuple(min(255, c + 60) for c in W[:3]) + (255,)
    px[8, 13] = tuple(int(c * 0.6) for c in W[:3]) + (255,)
    px[7, 12] = tuple(min(255, c + 30) for c in W[:3]) + (255,)
    return im

ims = [(sid, name, seal(sid, p, i, w)) for sid, name, p, i, w in SEALS]
for sid, name, im in ims:
    im.save(f"{OUT}/seal_{sid}.png")
S = 16
cols = 4
cell = 16 * S + 40
prev = Image.new("RGB", (cols * cell + 20, 3 * (cell + 50) + 20), (30, 26, 36))
dr = ImageDraw.Draw(prev)
try:
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 16)
except OSError:
    font = ImageFont.load_default()
for k, (sid, name, im) in enumerate(ims):
    x0 = 20 + (k % cols) * cell
    y0 = 20 + (k // cols) * (cell + 50)
    prev.paste(im.resize((16 * S, 16 * S), Image.NEAREST), (x0, y0), im.resize((16 * S, 16 * S), Image.NEAREST))
    dr.text((x0, y0 + 16 * S + 8), name, fill=(220, 210, 240), font=font)
prev.save(f"{OUT}/seals_preview.png")
print("ok")
