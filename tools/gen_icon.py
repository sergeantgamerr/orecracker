"""Generates Ore Crumbling's mod icon: a 3x3 wall of blocks, a vein of ores through stone.

All textures here are drawn from scratch (no game assets): a speckled stone, and ores made of gem clusters set
into it, each ore a different colour. The middle ore carries the final crack stage (the same pixels as
ore_crack_7.png), and cracks run out from it into the rest of the vein, getting shorter the further they go.
They stop at stone, like the vein does.

Usage: python gen_icon.py <out.png> [<preview.png>]
"""
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_textures import CRACK, LIGHT, W, stage_image, write_png  # noqa: E402

SCALE = 8                     # 48px of pixel art + 1px border -> 400x400
BORDER = (24, 24, 24)
N = 3 * W
# Vein layout: a letter is an ore (its colour below), S is stone. The middle must be an ore.
LAYOUT = ["CGS",
          "SRB",
          "YPS"]
# Gem colours per ore: (shadow, body, light, glint).
GEMS = {
    "C": ((22, 120, 128), (52, 200, 196), (150, 240, 232), (230, 255, 252)),  # cyan
    "G": ((150, 96, 14), (232, 176, 40), (252, 226, 120), (255, 250, 210)),   # gold
    "R": ((120, 14, 24), (210, 40, 44), (250, 110, 100), (255, 214, 206)),    # red
    "B": ((22, 40, 130), (54, 96, 220), (130, 170, 255), (220, 232, 255)),    # blue
    "Y": ((24, 110, 44), (56, 190, 86), (150, 240, 150), (226, 255, 222)),    # green
    "P": ((86, 26, 128), (160, 74, 212), (218, 156, 250), (246, 226, 255)),   # purple
}
STONE = [(84, 84, 88), (98, 98, 102), (110, 110, 114), (122, 122, 126), (138, 138, 142)]


def stone_texture(rnd):
    """Speckled grey stone: smooth blotches of mid grey with a few dark pits and light flecks."""
    coarse = [[rnd.random() for _ in range(5)] for _ in range(5)]

    def blotch(x, y):  # bilinear noise across the tile
        fx, fy = x / W * 4, y / W * 4
        ix, iy = int(fx), int(fy)
        tx, ty = fx - ix, fy - iy
        a, b = coarse[iy][ix], coarse[iy][ix + 1]
        c, d = coarse[iy + 1][ix], coarse[iy + 1][ix + 1]
        return (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty

    tex = []
    for y in range(W):
        row = []
        for x in range(W):
            v = blotch(x, y) * 0.7 + rnd.random() * 0.3
            row.append(STONE[min(len(STONE) - 1, int(v * len(STONE)))])
        tex.append(row)
    for _ in range(7):  # dark pits, lit on their lower edge
        x, y = rnd.randrange(W), rnd.randrange(W - 1)
        tex[y][x] = (70, 70, 74)
        tex[y + 1][x] = STONE[-1]
    return tex


def ore_texture(rnd, gem):
    """Stone with four chunky gem clusters, lit from the upper left: light edge, dark lower-right rim, a glint."""
    shadow, body, light, glint = gem
    tex = stone_texture(rnd)
    centres = [(4, 4), (11, 3), (3, 11), (11, 11), (7, 7)]
    rnd.shuffle(centres)
    for cx, cy in centres[:4]:
        cx += rnd.randint(-1, 1)
        cy += rnd.randint(-1, 1)
        cells = {(cx, cy), (cx + 1, cy), (cx, cy + 1), (cx + 1, cy + 1)}  # a 2x2 core
        for _ in range(rnd.randint(4, 6)):  # plus a few knobs
            x, y = rnd.choice(sorted(cells))
            dx, dy = rnd.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
            if 1 <= x + dx < W - 1 and 1 <= y + dy < W - 1:
                cells.add((x + dx, y + dy))
        for x, y in cells:
            if (x + 1, y) not in cells and (x, y + 1) not in cells:
                tex[y][x] = shadow
            elif (x - 1, y) not in cells and (x, y - 1) not in cells:
                tex[y][x] = light
            else:
                tex[y][x] = body
        for x, y in cells:  # a dark line under the cluster sets it into the stone
            if (x, y + 1) not in cells and y + 1 < W:
                tex[y + 1][x] = tuple(c * 3 // 5 for c in STONE[1])
        top = min(cells, key=lambda c: (c[1], c[0]))
        tex[top[1]][top[0]] = glint
    return tex


def walk(rnd, start, d, length, ok):
    """Crack walk across the whole 48px canvas, same step style as the crack textures. Stops at stone."""
    x, y = start
    pts = []
    for _ in range(length):
        # Mostly along d, often veering to one side, so even straight-out cracks zig-zag.
        side = (-d[1], d[0]) if d[0] == 0 or d[1] == 0 else (0, 0)
        r = rnd.random()
        if side != (0, 0):
            if r < 0.5: x, y = x + d[0], y + d[1]
            elif r < 0.75: x, y = x + d[0] + side[0], y + d[1] + side[1]
            else: x, y = x + d[0] - side[0], y + d[1] - side[1]
        elif r < 0.34: x, y = x + d[0], y + d[1]
        elif r < 0.67: x += d[0]
        else: y += d[1]
        if not ok(x, y):
            break
        pts.append((x, y))
    return pts


def render():
    """The icon as rows of RGBA pixels, one per texture pixel, border included."""
    rnd = random.Random(7)
    blocks = [[(stone_texture(rnd) if kind == "S" else ore_texture(rnd, GEMS[kind])) for kind in row]
              for row in LAYOUT]

    def is_ore(x, y):
        return 0 <= x < N and 0 <= y < N and LAYOUT[y // W][x // W] != "S"

    base = [[blocks[y // W][x // W][y % W][x % W] for x in range(N)] for y in range(N)]

    # Cracks: the middle block gets the full final stage.
    tex = [[None] * N for _ in range(N)]
    full = stage_image(7)
    for y in range(W):
        for x in range(W):
            if full[y][x][3]:
                tex[W + y][W + x] = full[y][x]

    # Then thinner cracks running out into the other ores, shorter the further from the middle.
    rnd = random.Random(5)
    lines = [
        ((W + 7, W), (0, -1), 11),           # up into the top-middle ore
        ((W, W), (-1, -1), 12),              # top-left corner: carries on into the top-left ore
        ((2 * W - 1, W + 8), (1, 0), 11),    # right into the middle-right ore
        ((W + 8, 2 * W - 1), (0, 1), 11),    # down into the bottom-middle ore
        ((W, 2 * W - 1), (-1, 1), 12),       # bottom-left corner: into the bottom-left ore
        ((W + 7, 2), (-1, 1), 5),            # a second, smaller split in the top-middle ore
        ((2 * W + 5, W + 9), (1, 1), 4),     # and in the middle-right ore
    ]
    cracked = set()
    for start, d, length in lines:
        cracked.update(walk(rnd, start, d, length, is_ore))
    for x, y in cracked:
        tex[y][x] = CRACK
    for x, y in cracked:
        if y + 1 < N and (x, y + 1) not in cracked and tex[y + 1][x] is None and is_ore(x, y + 1):
            tex[y + 1][x] = LIGHT

    # Blend like the game's crack overlay: block colour * 2 * crack texel.
    img = []
    for y in range(N):
        row = []
        for x in range(N):
            b, t = base[y][x], tex[y][x]
            c = tuple(min(255, 2 * t[i] * b[i] // 255) for i in range(3)) if t else b
            row.append(c + (255,))
        img.append(row)

    # Dark border around the whole grid (one texture pixel wide) so it stands out on any background.
    edge = BORDER + (255,)
    return [[edge] * (N + 2)] + [[edge] + row + [edge] for row in img] + [[edge] * (N + 2)]


def scaled(img, scale):
    rows = []
    for row in img:
        big = [px for px in row for _ in range(scale)]
        rows.extend([big] * scale)
    return rows


def main(out, preview=None):
    img = render()
    size = len(img)
    write_png(out, size * SCALE, size * SCALE, scaled(img, SCALE))
    if preview:  # the icon at full size, plus at 2x and 1x pixel scale as mod lists show it, on light and dark
        gap = 16
        sizes = [SCALE, 2, 1]
        widths = [size * s for s in sizes]
        w = sum(widths) + gap * (len(sizes) + 1)
        half = size * SCALE + gap * 2
        canvas = []
        for bg in ((236, 236, 236, 255), (34, 36, 40, 255)):
            band = [[bg] * w for _ in range(half)]
            x0 = gap
            for s, iw in zip(sizes, widths):
                for y, row in enumerate(scaled(img, s)):
                    band[gap + y][x0:x0 + iw] = row
                x0 += iw + gap
            canvas += band
        write_png(preview, w, len(canvas), canvas)


if __name__ == "__main__":
    main(*sys.argv[1:3])
