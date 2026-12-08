"""
Draws the game art in the flat "toy dino" style of art/dino-logo.png and writes PNGs to
android/app/src/main/res/drawable-nodpi/.

Every image keeps the size of the old pixel sprite it replaces (in art pixels), so hit boxes
do not change. One art pixel = S image pixels.
  - dinos: (sprite size + 2) art pixels, because the old sprites had a 1-pixel outline
  - cactus, bird, cloud: exactly the sprite size (they are tinted per biome with MULTIPLY,
    so they are drawn in white and greys)
  - rock: (8 + 2) x (7 + 2), drawn in its own colors

Run:  python art/make_sprites.py      (from the DinoEvo folder)
"""
import math
import os
from PIL import Image, ImageDraw

S = 12          # image pixels per art pixel
SS = 4          # supersampling
U = S * SS      # drawing pixels per art pixel

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "android", "app", "src", "main", "res", "drawable-nodpi")


def rgb(r, g, b):
    return (round(r * 255), round(g * 255), round(b * 255), 255)


def shade(c, f):
    return (min(255, round(c[0] * f)), min(255, round(c[1] * f)), min(255, round(c[2] * f)), c[3])


def mix(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


INK = (58, 58, 50, 255)
WHITE = (255, 255, 255, 255)
HIGHLIGHT = (255, 255, 255, 120)
KEY = (121, 167, 200, 255)
CLEAR = (0, 0, 0, 0)

# Same order and keys as the Species enum. Colors are copied into Model.kt.
SPECIES = {
    "rex":    dict(body=rgb(0.49, 0.57, 0.42), belly=rgb(0.90, 0.70, 0.60), spike=rgb(0.91, 0.62, 0.58)),
    "raptor": dict(body=rgb(0.42, 0.60, 0.78), belly=rgb(0.96, 0.87, 0.72), spike=rgb(0.98, 0.78, 0.45)),
    "trike":  dict(body=rgb(0.86, 0.56, 0.40), belly=rgb(0.98, 0.86, 0.68), spike=rgb(0.96, 0.76, 0.55)),
    "ankylo": dict(body=rgb(0.42, 0.62, 0.60), belly=rgb(0.92, 0.86, 0.72), spike=rgb(0.62, 0.48, 0.36)),
    "ptero":  dict(body=rgb(0.64, 0.50, 0.77), belly=rgb(0.99, 0.80, 0.82), spike=rgb(0.98, 0.62, 0.40)),
}
HORN = rgb(0.96, 0.91, 0.78)


class Pen:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.img = Image.new("RGBA", (round(w * U), round(h * U)), CLEAR)
        self.d = ImageDraw.Draw(self.img)

    @staticmethod
    def p(x, y):
        return (x * U, y * U)

    def ellipse(self, cx, cy, rx, ry, c):
        self.d.ellipse([(cx - rx) * U, (cy - ry) * U, (cx + rx) * U, (cy + ry) * U], fill=c)

    def circle(self, cx, cy, r, c):
        self.ellipse(cx, cy, r, r, c)

    def poly(self, pts, c):
        self.d.polygon([self.p(x, y) for x, y in pts], fill=c)

    def rrect(self, x0, y0, x1, y1, r, c):
        self.d.rounded_rectangle([x0 * U, y0 * U, x1 * U, y1 * U], radius=r * U, fill=c)

    def line(self, pts, width, c, round_caps=True):
        self.d.line([self.p(x, y) for x, y in pts], fill=c, width=max(1, round(width * U)), joint="curve")
        if round_caps:
            for x, y in (pts[0], pts[-1]):
                self.circle(x, y, width / 2, c)

    def capsule(self, pts, width, c):
        self.line(pts, width, c)

    def save(self, name):
        out = self.img.resize((round(self.w * S), round(self.h * S)), Image.LANCZOS)
        out.save(os.path.join(OUT, name + ".png"), optimize=True)
        return out


def bez(p0, p1, p2, n=16):
    pts = []
    for i in range(n + 1):
        t = i / n
        a, b, c = (1 - t) ** 2, 2 * (1 - t) * t, t * t
        pts.append((a * p0[0] + b * p1[0] + c * p2[0], a * p0[1] + b * p1[1] + c * p2[1]))
    return pts


def overlay(pen, layer):
    pen.img.alpha_composite(layer.img)


# ---------------------------------------------------------------- dino parts

def draw_key(pen, base, angle_deg, length=2.0):
    """The wind-up key from the logo, stuck in the dino's back. base = where it enters the body."""
    layer = Pen(pen.w, pen.h)
    a = math.radians(angle_deg)
    dx, dy = math.cos(a), math.sin(a)
    tip = (base[0] + dx * length, base[1] + dy * length)
    layer.line([base, tip], 0.5, KEY)
    # Two lobes either side of the stem, like a bow.
    nx, ny = -dy, dx
    head = (tip[0] + dx * 0.55, tip[1] + dy * 0.55)
    for side in (-1, 1):
        cx, cy = head[0] + nx * 0.85 * side, head[1] + ny * 0.85 * side
        layer.circle(cx, cy, 0.85, KEY)
    for side in (-1, 1):
        cx, cy = head[0] + nx * 0.95 * side, head[1] + ny * 0.95 * side
        layer.circle(cx, cy, 0.33, CLEAR)
    overlay(pen, layer)


def spike(pen, x, y, nx, ny, size, c):
    """A soft triangle standing on (x, y), pointing along the normal (nx, ny)."""
    tx, ty = -ny, nx
    half = size * 0.55
    pen.poly([(x + tx * half, y + ty * half), (x + nx * size, y + ny * size), (x - tx * half, y - ty * half)], c)


def spikes_along(pen, pts, size, c, every=1):
    for i in range(1, len(pts) - 1, every):
        (x0, y0), (x1, y1) = pts[i - 1], pts[i + 1]
        # (direction of travel is from head to tail, so the left normal points outward)
        tx, ty = x1 - x0, y1 - y0
        ln = math.hypot(tx, ty) or 1
        nx, ny = ty / ln, -tx / ln  # left normal of the direction of travel
        spike(pen, pts[i][0], pts[i][1], nx, ny, size, c)


def draw_head(pen, sp, kind, ox, oy, dead):
    """Head with its top-left corner at (ox, oy). 8.4 x 5.4 art pixels, facing right."""
    body, belly = sp["body"], sp["belly"]
    if kind == "trike":
        # Frill behind the head.
        pen.ellipse(ox + 1.3, oy + 2.4, 2.3, 2.6, shade(body, 0.85))
        pen.ellipse(ox + 1.3, oy + 2.4, 1.6, 1.9, belly)
    if kind == "ptero":
        # Long crest pointing back.
        pen.poly([(ox + 0.8, oy + 0.8), (ox - 2.4, oy - 0.6), (ox - 1.6, oy + 0.4), (ox + 0.6, oy + 2.8)], sp["spike"])
    pen.rrect(ox, oy, ox + 8.4, oy + 5.4, 2.6, body)
    # Lower jaw, a little lighter.
    pen.rrect(ox + 3.2, oy + 3.6, ox + 8.2, oy + 5.4, 0.9, shade(body, 1.06))
    if kind == "trike":
        pen.poly([(ox + 3.6, oy + 0.6), (ox + 5.0, oy - 1.1), (ox + 4.9, oy + 0.7)], HORN)
        pen.poly([(ox + 7.2, oy + 0.9), (ox + 8.6, oy - 0.2), (ox + 8.2, oy + 1.5)], HORN)
    # Highlight on the top of the head.
    pen.line(bez((ox + 1.4, oy + 1.4), (ox + 2.8, oy + 0.5), (ox + 4.4, oy + 0.6)), 0.2, HIGHLIGHT)
    # Eye
    ex, ey = ox + 5.2, oy + 2.0
    if dead:
        for s in (-1, 1):
            pen.line([(ex - 0.55, ey - 0.55 * s), (ex + 0.55, ey + 0.55 * s)], 0.3, INK)
        pen.ellipse(ox + 6.6, oy + 4.3, 0.7, 0.5, INK)
    else:
        pen.circle(ex, ey, 0.62, INK)
        pen.circle(ex + 0.22, ey - 0.22, 0.2, WHITE)
        # Brow
        pen.line([(ex - 0.7, ey - 1.05), (ex + 0.5, ey - 1.15)], 0.2, shade(body, 0.7))
        # Zigzag mouth from the logo
        mx, my = ox + 4.0, oy + 3.95
        pen.line([(mx, my), (mx + 0.55, my + 0.45), (mx + 1.1, my), (mx + 1.65, my + 0.45),
                  (mx + 2.2, my), (mx + 2.75, my + 0.4), (mx + 3.3, my + 0.05)], 0.22, INK)
    # Nostril
    pen.circle(ox + 7.7, oy + 1.5, 0.18, shade(body, 0.6))


def leg(pen, hip, foot, c, thigh=1.7):
    pen.ellipse(hip[0], hip[1], thigh, thigh * 0.95, c)
    knee = ((hip[0] + foot[0]) / 2 + 0.2, (hip[1] + foot[1]) / 2)
    pen.capsule([hip, knee, (foot[0], foot[1] - 0.4)], 1.25, c)
    pen.ellipse(foot[0] + 0.35, foot[1], 0.95, 0.55, c)


def standing_dino(kind, frame):
    """frame: run_a, run_b, jump, dead. Canvas 18 x 18, feet at y = 17."""
    sp = SPECIES[kind]
    body, belly, sc = sp["body"], sp["belly"], sp["spike"]
    far = shade(body, 0.8)
    pen = Pen(18, 18)

    feet = {
        "run_a": ((5.0, 16.1), (9.4, 16.45)),
        "run_b": ((8.8, 16.45), (5.6, 16.1)),
        "jump": ((6.6, 15.9), (9.0, 16.2)),
        "dead": ((6.6, 15.9), (9.0, 16.2)),
    }[frame]
    far_foot, near_foot = feet

    # Far leg
    leg(pen, (6.3, 13.2), far_foot, far, 1.4)

    # Spikes along the back and tail (behind the body)
    # Points on the outline of the neck, body and tail, from the head down to the tail tip.
    neck = [(8.6 - 0.4 * i, 4.6 + 1.0 * i) for i in range(4)]
    hump = [(8.0 + 4.2 * math.cos(math.radians(t)), 11.2 + 3.8 * math.sin(math.radians(t))) for t in (238, 222)]
    tail = bez((6.0, 8.6), (3.2, 10.0), (0.9, 9.2), 6)[2:5]
    back = neck + hump + tail
    if kind == "ankylo":
        spikes_along(pen, back, 1.3, sc)
    elif kind != "ptero":
        spikes_along(pen, back, 1.0, sc)

    # Tail
    upper = bez((6.0, 8.6), (3.2, 10.0), (0.9, 9.2))
    lower = bez((0.9, 9.2), (2.6, 12.6), (6.4, 13.6))
    pen.poly(upper + lower, body)
    if kind == "ankylo":
        pen.ellipse(1.5, 9.6, 1.25, 1.0, sc)

    # Body and neck
    pen.ellipse(8.0, 11.2, 4.2, 3.8, body)
    pen.poly([(6.6, 9.0), (8.6, 4.2), (13.2, 4.8), (12.0, 10.6)], body)

    if kind == "raptor":
        for x, y in ((6.0, 8.4), (7.3, 7.6), (4.6, 9.6)):
            pen.line([(x, y), (x + 0.9, y + 1.4)], 0.45, shade(body, 0.78))
    if kind == "ankylo":
        for x, y in ((6.0, 8.6), (7.8, 8.0), (5.0, 10.4), (7.0, 10.0)):
            pen.circle(x, y, 0.42, shade(body, 0.8))

    # Belly
    pen.ellipse(10.7, 10.9, 1.85, 3.7, belly)
    for y in (9.4, 10.9, 12.4):
        pen.line(bez((9.4, y), (10.6, y + 0.35), (11.9, y)), 0.14, shade(belly, 0.9))

    # Highlight on the body
    pen.line(bez((5.0, 12.6), (5.6, 14.0), (7.0, 14.5)), 0.2, HIGHLIGHT)

    # Near leg
    leg(pen, (7.8, 13.6), near_foot, body)

    # Head
    draw_head(pen, sp, kind, 8.4, 1.0, frame == "dead")

    # Arm (a small wing on the ptero)
    if kind == "ptero":
        pen.poly([(9.0, 8.6), (4.6, 7.2), (5.6, 9.0), (4.8, 10.6), (9.4, 10.4)], shade(body, 0.85))
        pen.line([(9.0, 8.6), (4.6, 7.2)], 0.3, sc)
    else:
        pen.capsule([(11.4, 9.4), (12.4, 10.0), (12.9, 10.6)], 0.8, shade(body, 0.95))

    # Wind-up key
    angle = {"run_a": 210, "run_b": 250, "jump": 225, "dead": 225}[frame]
    draw_key(pen, (5.6, 9.0), angle, 1.7)
    return pen


def ducking_dino(kind, frame):
    """frame: a, b. Canvas 24 x 12, feet at y = 11."""
    sp = SPECIES[kind]
    body, belly, sc = sp["body"], sp["belly"], sp["spike"]
    far = shade(body, 0.8)
    pen = Pen(24, 12)
    far_foot, near_foot = {"a": ((6.0, 10.5), (10.6, 10.45)), "b": ((9.8, 10.45), (6.6, 10.5))}[frame]

    leg(pen, (7.0, 8.6), far_foot, far, 1.2)

    top = bez((3.0, 4.8), (9.0, 2.4), (14.6, 3.6), 7)
    if kind == "ankylo":
        spikes_along(pen, top, 1.15, sc)
    elif kind != "ptero":
        spikes_along(pen, top, 0.85, sc)

    upper = bez((5.0, 5.0), (2.6, 4.8), (0.9, 4.3))
    lower = bez((0.9, 4.3), (2.4, 7.8), (5.4, 8.2))
    pen.poly(upper + lower, body)
    if kind == "ankylo":
        pen.ellipse(1.4, 4.6, 1.1, 0.9, sc)

    pen.ellipse(9.8, 6.6, 6.0, 3.1, body)
    if kind == "raptor":
        for x in (6.4, 8.2, 10.0):
            pen.line([(x, 3.9), (x + 0.6, 5.2)], 0.45, shade(body, 0.78))
    if kind == "ankylo":
        for x, y in ((6.0, 5.0), (8.4, 4.4), (10.8, 4.6), (7.2, 6.4), (9.6, 6.0)):
            pen.circle(x, y, 0.4, shade(body, 0.8))
    pen.ellipse(12.0, 8.4, 3.8, 1.35, belly)
    pen.line(bez((4.6, 7.8), (6.0, 9.0), (8.0, 9.2)), 0.2, HIGHLIGHT)

    leg(pen, (8.6, 8.8), near_foot, body, 1.3)

    draw_head(pen, sp, kind, 14.6, 1.7, False)

    if kind == "ptero":
        pen.poly([(12.6, 5.6), (6.4, 4.4), (7.6, 6.0), (7.0, 7.4), (12.6, 7.4)], shade(body, 0.85))
        pen.line([(12.6, 5.6), (6.4, 4.4)], 0.3, sc)
    else:
        pen.capsule([(15.2, 7.6), (16.2, 8.2), (16.8, 8.7)], 0.75, shade(body, 0.95))

    draw_key(pen, (8.4, 4.0), {"a": 260, "b": 290}[frame], 1.3)
    return pen


# ---------------------------------------------------------------- obstacles (white, tinted in game)

G1 = (232, 232, 232, 255)   # shaded side
G2 = (205, 205, 205, 255)   # spines / ridges


def cactus(w, h, trunk, arms):
    pen = Pen(w, h)
    x0, x1 = trunk
    r = (x1 - x0) / 2
    for pts, width in arms:
        pen.capsule(pts, width, WHITE)
        # shaded underside of each arm
        pen.capsule([(x, y + width * 0.18) for x, y in pts[1:]], width * 0.5, G1)
        pen.capsule(pts[-1:] + pts[-1:], width, WHITE)
    pen.rrect(x0, 0.3, x1, h + r, r, WHITE)
    pen.rrect(x0 + (x1 - x0) * 0.6, 0.9, x1 - 0.15, h + r, r * 0.6, G1)
    # Ridges
    mid = (x0 + x1) / 2
    pen.line([(mid, 1.6), (mid, h - 0.6)], 0.2, G2)
    # Spines
    for y in range(2, int(h) - 1, 2):
        pen.circle(x0 + 0.45, y + 0.3, 0.14, G2)
        pen.circle(x1 - 0.45, y + 1.3, 0.14, G2)
    # Highlight
    pen.line([(x0 + 0.55, 1.4), (x0 + 0.55, h * 0.55)], 0.2, (255, 255, 255, 255))
    # Flat bottom: clear anything below the image is automatic; keep the base square.
    return pen


def bird(frame):
    pen = Pen(12, 9)
    # Tail
    pen.poly([(9.0, 4.6), (11.9, 3.3), (11.6, 4.9), (11.9, 6.4), (9.0, 5.8)], G1)
    if frame == "down":
        pen.poly([(5.2, 5.0), (9.0, 4.8), (8.2, 8.9), (6.8, 8.4)], G1)
    pen.ellipse(6.6, 5.2, 3.4, 2.2, WHITE)
    pen.circle(3.4, 4.0, 1.9, WHITE)
    pen.ellipse(6.4, 6.0, 2.4, 1.0, G1)
    # Beak
    pen.poly([(1.8, 3.5), (0.1, 4.3), (1.8, 5.0)], G2)
    # Eye
    pen.circle(2.9, 3.6, 0.42, INK)
    pen.circle(3.05, 3.45, 0.14, WHITE)
    if frame == "up":
        pen.poly([(5.0, 4.6), (8.8, 4.4), (9.4, 0.1), (7.6, 0.8)], WHITE)
        pen.line([(5.4, 4.4), (8.4, 1.0)], 0.2, G1)
    return pen


def cloud():
    pen = Pen(14, 4)
    pen.rrect(0.6, 2.0, 13.4, 4.0, 1.0, WHITE)
    pen.circle(4.2, 2.5, 1.5, WHITE)
    pen.circle(7.4, 2.0, 2.0, WHITE)
    pen.circle(10.4, 2.6, 1.3, WHITE)
    return pen


def rock():
    pen = Pen(10, 9)
    dark, mid_, light = (92, 78, 76, 255), (118, 101, 96, 255), (150, 132, 124, 255)
    glow, core = (255, 150, 60, 255), (255, 214, 120, 255)
    pen.poly([(1.4, 7.6), (1.0, 4.6), (2.6, 2.0), (5.0, 1.0), (7.6, 1.8), (9.0, 4.2), (8.8, 7.6)], dark)
    pen.poly([(1.6, 5.0), (2.9, 2.4), (5.0, 1.5), (7.4, 2.2), (8.4, 4.2), (6.0, 3.6), (3.4, 4.6)], mid_)
    pen.line([(3.0, 2.6), (4.8, 1.9)], 0.3, light)
    # Glowing cracks
    pen.line([(4.4, 2.6), (4.9, 4.2), (4.2, 5.6), (5.0, 7.4)], 0.5, glow)
    pen.line([(4.9, 4.2), (6.6, 5.2), (7.6, 6.8)], 0.42, glow)
    pen.line([(2.2, 5.4), (3.4, 6.6)], 0.42, glow)
    pen.circle(4.9, 4.2, 0.45, core)
    return pen


def orb(color):
    pen = Pen(5, 5)
    pen.circle(2.5, 2.5, 2.3, shade(color, 0.85))
    pen.circle(2.4, 2.35, 1.9, color)
    pen.circle(1.7, 1.6, 0.6, (255, 255, 255, 230))
    pen.circle(3.1, 3.3, 0.25, (255, 255, 255, 160))
    return pen


def main():
    os.makedirs(OUT, exist_ok=True)
    sheet = []
    for kind in SPECIES:
        row = []
        for frame in ("run_a", "run_b", "jump", "dead"):
            row.append(standing_dino(kind, frame).save(f"dino_{kind}_{frame}"))
        for frame in ("a", "b"):
            row.append(ducking_dino(kind, frame).save(f"dino_{kind}_duck_{frame}"))
        sheet.append(row)
    extras = [
        cactus(8, 12, (2.6, 5.4), [([(3.0, 7.2), (1.2, 7.2), (1.2, 4.4)], 1.5),
                                   ([(5.0, 5.6), (6.8, 5.6), (6.8, 2.8)], 1.5)]).save("cactus_small"),
        cactus(10, 16, (3.3, 6.7), [([(3.6, 9.6), (1.2, 9.6), (1.2, 5.4)], 1.8),
                                    ([(6.4, 7.4), (8.8, 7.4), (8.8, 3.6)], 1.8)]).save("cactus_big"),
        bird("up").save("bird_up"),
        bird("down").save("bird_down"),
        cloud().save("cloud"),
        rock().save("rock"),
        orb((33, 179, 209, 255)).save("orb_dna"),
        orb((255, 199, 38, 255)).save("orb_gold"),
    ]
    sheet.append(extras)

    # Preview sheet (not shipped)
    cell = 24 * S + 20
    prev = Image.new("RGBA", (cell * 8, cell * len(sheet)), (247, 245, 235, 255))
    for r, row in enumerate(sheet):
        for c, im in enumerate(row):
            if r == len(sheet) - 1 and c < 4:
                im = Image.composite(Image.new("RGBA", im.size, (90, 140, 80, 255)), Image.new("RGBA", im.size, (0, 0, 0, 0)), im.split()[3])
            prev.alpha_composite(im, (c * cell + 10, r * cell + 10))
    prev.save(os.path.join(HERE, "_sprites_preview.png"))


if __name__ == "__main__":
    main()
