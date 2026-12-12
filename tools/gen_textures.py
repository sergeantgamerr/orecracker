"""Generates Ore Crumbling's crack stage textures (and a preview sheet).

Usage: python gen_textures.py <out_dir> [<minecraft-client.jar> <preview.png>]

The textures are drawn with RenderType.crumbling, which multiplies the block below by 2 * texel:
mid-grey (128) leaves it unchanged, darker texels darken it, lighter ones brighten it.
Transparent texels are discarded.
"""
import io
import os
import random
import struct
import sys
import zipfile
import zlib

W = 16
STAGES = 8
CRACK = (58, 58, 58, 255)      # ~0.45x: the crack itself
DEEP = (26, 26, 26, 255)       # ~0.2x: chipped-out pockets
LIGHT = (156, 156, 156, 255)   # ~1.2x: lit lower lip of the crack
SEED = 20261212                # crack layout; the icon reuses it so its cracks match the game's


def write_png(path, w, h, rows):
    """RGBA rows -> PNG."""
    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in rows)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n")
        f.write(chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)))
        f.write(chunk(b"IDAT", zlib.compress(raw, 9)))
        f.write(chunk(b"IEND", b""))


def read_png(data):
    """Minimal decoder: 8-bit RGB/RGBA/palette, non-interlaced."""
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    pos, idat, plte = 8, b"", None
    while pos < len(data):
        n = struct.unpack(">I", data[pos:pos + 4])[0]
        kind, body = data[pos + 4:pos + 8], data[pos + 8:pos + 8 + n]
        pos += 12 + n
        if kind == b"IHDR":
            w, h, _, ctype = struct.unpack(">IIBB", body[:10])
        elif kind == b"PLTE":
            plte = [tuple(body[i:i + 3]) for i in range(0, len(body), 3)]
        elif kind == b"IDAT":
            idat += body
    bpp = {2: 3, 6: 4, 3: 1}[ctype]
    raw, stride, prev, rows, i = zlib.decompress(idat), w * bpp, bytearray(w * bpp), [], 0
    for _ in range(h):
        f, line = raw[i], bytearray(raw[i + 1:i + 1 + stride])
        i += 1 + stride
        for x in range(stride):
            a = line[x - bpp] if x >= bpp else 0
            b = prev[x]
            c = prev[x - bpp] if x >= bpp else 0
            if f == 1: line[x] = (line[x] + a) & 255
            elif f == 2: line[x] = (line[x] + b) & 255
            elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        prev = line
        if ctype == 3:
            rows.append([plte[v] for v in line])
        else:
            rows.append([tuple(line[x * bpp:x * bpp + 3]) for x in range(w)])
    return rows


def build_segments(rng):
    """Crack branches: (pixels, stage it appears at, is main crack)."""
    def walk(start, d, length):
        x, y = start
        pts = []
        for _ in range(length):
            r = rng.random()
            if r < 0.34: x, y = x + d[0], y + d[1]
            elif r < 0.67: x += d[0]
            else: y += d[1]
            if not (0 <= x < W and 0 <= y < W): break
            pts.append((x, y))
        return pts

    segs = []
    a = [(7, 7)] + walk((7, 7), (-1, -1), 7)
    b = [(8, 8)] + walk((8, 8), (1, 1), 7)
    segs += [(a, 0, True), (b, 0, True)]
    c = walk((8, 7), (1, -1), 6)
    d = walk((7, 8), (-1, 1), 6)
    segs += [(c, 1, True), (d, 2, True)]
    for parent, direction, appear in ((a, (-1, 1), 3), (b, (1, -1), 3), (c, (1, 1), 4), (d, (-1, -1), 4)):
        if len(parent) > 3:
            segs.append((walk(parent[3], direction, 4), appear, False))
    every = [p for s, _, _ in segs for p in s]
    for appear in (5, 5, 6, 6, 7):
        start = rng.choice(every)
        direction = rng.choice([(1, 1), (-1, 1), (1, -1), (-1, -1), (1, 0), (0, 1)])
        segs.append((walk(start, direction, 3), appear, False))
    return segs


def stage_pixels(segs, stage, rng_seed):
    crack, deep = set(), set()
    for pts, appear, main in segs:
        if stage < appear:
            continue
        shown = pts[:min(len(pts), (stage - appear + 1) * 3)]
        crack.update(shown)
        if main and stage >= 5:  # cracks widen
            crack.update((x + 1, y) for x, y in shown if x + 1 < W)
    if stage >= 6:  # chips break out of the crack
        rng = random.Random(rng_seed)
        for x, y in rng.sample(sorted(crack), min(4 if stage == 6 else 7, len(crack))):
            for dx, dy in ((0, 0), (1, 0), (0, 1)):
                if 0 <= x + dx < W and 0 <= y + dy < W:
                    deep.add((x + dx, y + dy))
    if stage >= 7:  # the middle starts to cave in
        deep.update((x, y) for x in range(6, 10) for y in range(6, 10) if abs(x - 7.5) + abs(y - 7.5) <= 2.5)
    crack |= deep
    img = [[(0, 0, 0, 0)] * W for _ in range(W)]
    for x, y in crack:
        img[y][x] = DEEP if (x, y) in deep else CRACK
    for x, y in crack:
        if y + 1 < W and (x, y + 1) not in crack:
            img[y + 1][x] = LIGHT
    return img


def stage_image(stage):
    """One crack stage, exactly as shipped."""
    return stage_pixels(build_segments(random.Random(SEED)), stage, 99 + stage)


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    stages = [stage_image(s) for s in range(STAGES)]
    for s, img in enumerate(stages):
        write_png(os.path.join(out, f"ore_crack_{s}.png"), W, W, img)

    if len(sys.argv) >= 4:  # preview: every stage over iron ore, 8x, with the game's blend
        with zipfile.ZipFile(sys.argv[2]) as z:
            ore = read_png(z.read("assets/minecraft/textures/block/iron_ore.png"))
        S, gap = 8, 8
        pw = STAGES * (W * S + gap)
        rows = []
        for py in range(W * S):
            row = []
            for s in range(STAGES):
                for px in range(W * S):
                    x, y = px // S, py // S
                    base = ore[y][x]
                    t = stages[s][y][x]
                    row.append(tuple(min(255, 2 * t[i] * base[i] // 255) for i in range(3)) + (255,) if t[3] > 25 else base + (255,))
                row.extend([(40, 40, 40, 255)] * gap)
            rows.append(row)
        write_png(sys.argv[3], pw, W * S, rows)


if __name__ == "__main__":
    main()
