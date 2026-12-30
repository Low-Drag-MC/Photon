"""Makes the textures and models of the spells among the vfx presets. Needs what gen_vfx_textures.py needs.

    python scripts/gen_vfx_magic.py [name ...]
"""
import sys

import numpy as np
from scipy import ndimage
from scipy.interpolate import PchipInterpolator
from scipy.spatial import HalfspaceIntersection

import gen_vfx_textures as base
from gen_vfx_textures import (ROOT, TAU, around, blur, canvas, clamp, crack_lines, disc, down, draw_cracks, fbm, mix, norm, on_circle, pattern, polyline, ridged, rng, shape,
                              smooth, voronoi, wrapped)

MODELS = ROOT / "src/main/resources/assets/photon/models/vfx"
MAKES = {}


def makes(function):
    MAKES[function.__name__] = function
    return function


# ---- ground ---------------------------------------------------------------------------------------------------------

@makes
def cracks_web():
    """A plate that was hit in the middle: long cracks outwards, short ones between them. White lines, thinner the farther out."""
    n, s = 512, 2
    x, y = canvas(n, s)
    r_ = rng("cracks_web")
    turn = np.arctan2(y, x)
    radius = np.hypot(x, y)
    bend = [fbm(x.shape, 7, 3, r_) for _ in range(2)]
    px, py = x + bend[0] * 0.05, y + bend[1] * 0.05
    # one spot in each piece, the pieces larger the farther out
    spots = [(0.0, 0.0)]
    for ring, (far, count) in enumerate(((0.13, 7), (0.27, 11), (0.44, 15), (0.64, 19), (0.88, 23), (1.16, 26))):
        shift = r_.random()
        for i in range(count):
            a = (i + shift + r_.uniform(-0.32, 0.32)) / count
            spots.append(on_circle(a, far * r_.uniform(0.86, 1.14)))
    first = np.full(x.shape, np.inf)
    second = np.full(x.shape, np.inf)
    for sx, sy in spots:
        d = np.hypot(px - sx, py - sy)
        second = np.where(d < first, first, np.minimum(second, d))
        first = np.minimum(first, d)
    gap = second - first
    strength = 0.55 + 0.9 * norm(fbm(x.shape, 5, 3, r_))
    width = mix(0.034, 0.007, smooth(0.0, 0.95, radius)) * strength
    line = smooth(width, width * 0.35, gap)
    # not every one of them goes all the way out
    ends = 0.8 + 0.13 * around(turn, 9, r_)
    line = line * smooth(ends + 0.1, ends - 0.12, radius)
    for i in range(9):
        a = (i + r_.uniform(-0.3, 0.3)) / 9
        points, at = [], 0.02
        while at < r_.uniform(0.72, 0.95):
            points.append(on_circle(a + r_.normal(0, 0.0045 / max(at, 0.12)), at))
            at += r_.uniform(0.06, 0.11)
        line = np.maximum(line, polyline(x, y, points, 0.021, 0.004, 0.004))
    middle = smooth(0.12, 0.03, radius * (1 + 0.4 * around(turn, 8, r_)))
    shape("cracks_web", down(np.maximum(line, middle), s))


# ---- light ----------------------------------------------------------------------------------------------------------

@makes
def cracks_molten():
    """Plates over something molten and long cracks from them. How light it is says how hot it is there."""
    n, s = 1024, 2
    x, y = canvas(n, s)
    r_ = rng("cracks_molten")
    radius, turn = np.hypot(x, y), np.arctan2(y, x)
    bend = [fbm(x.shape, 9, 4, r_) for _ in range(2)]
    px, py = x + bend[0] * 0.025, y + bend[1] * 0.025
    ragged = radius * (1 + 0.22 * around(turn, 7, r_) + 0.1 * around(turn, 19, r_))
    f1, f2, who = voronoi(n * s, 17, r_, 0.9)
    k = n * s / 2
    at = [ndimage.map_coordinates(a, [(py + 1) * k, (px + 1) * k], order=o, mode="grid-wrap") for a, o in ((f2 - f1, 1), (who, 0))]
    gap = smooth(0.1, 0.02, at[0])
    grain = norm(fbm(x.shape, 40, 4, r_))
    plates = smooth(0.2, 0.17, ragged)
    plate = mix(0.62, 0.95, r_.random(17 * 17)[at[1].astype(int)]) * mix(0.75, 1.1, grain) * (1 - 0.62 * gap)
    lines = []
    for tag, main, reach, branches, wide in (("molten far", 13, 0.86, 0.34, 0.6), ("molten near", 17, 0.42, 0.42, 0.5)):
        lines += [(points, width * wide) for points, width in crack_lines(tag, main, reach, branches)]
    broken = smooth(0.34, 0.46, norm(fbm(x.shape, 12, 3, r_)) + smooth(0.45, 0.2, radius) * 0.4)
    crack = draw_cracks(px, py, lines, 0.0022) * smooth(0.13, 0.19, ragged) * broken
    halo = norm(blur(crack, 7 * s)) * 0.5 * smooth(1, 0.6, radius)
    hot = mix(1.0, 0.6, smooth(0.15, 0.85, radius)) * mix(0.7, 1.05, grain)
    luma = np.maximum(plate * plates, np.maximum(crack * hot, 0.2 * halo))
    alpha = clamp(np.maximum(plates, np.maximum(crack, halo)))
    shape("cracks_molten", down(alpha, s), clamp(down(luma * alpha, s) / np.maximum(down(alpha, s), 1e-4)))


@makes
def rays():
    """Four rays, each of many threads: thick where they come from, at the bottom, and torn to a point."""
    w, h, s = 128, 512, 2
    r = rng("rays")
    cells = []
    for i in range(4):
        x, y = canvas(w, s, h)
        up = (y + 1) / 2
        threads = norm(fbm(x.shape, (2, 14), 4, r, 0.65))
        coarse = norm(fbm(x.shape, (1, 5), 2, r))
        lean = x - 0.12 * np.sin(up * 2.2 + i * 1.7) * up
        half = mix(0.62, 0.05, up ** 0.8)
        inside = clamp(1 - np.abs(lean) / half)
        high = mix(0.62, 1.0, coarse) * (0.55 + 0.45 * inside ** 0.6)
        a = inside ** 0.9 * smooth(high, high * 0.35, up) * (0.25 + 1.15 * smooth(0.25, 0.8, threads))
        core = np.exp(-(lean / (half * 0.2)) ** 2) * smooth(0.95, 0.1, up)
        cells.append(base.fade_edges(down(clamp(a * 0.8 + core * 0.75) * smooth(0.0, 0.05, up), s)))
    shape("rays", np.concatenate(cells, 1))


# ---- water ----------------------------------------------------------------------------------------------------------

def webs(n, cells, r, warp=0.035):
    """How near one is to where bubbles of foam meet, 1 there, tileable."""
    first, second, _ = voronoi(n, cells, r)
    gap = norm(second - first)
    bend = [fbm((n, n), 4, 4, r) * warp for _ in range(2)]
    x, y = np.meshgrid((np.arange(n) + 0.5) / n, (np.arange(n) + 0.5) / n)
    return 1 - wrapped(gap, x + bend[0], y + bend[1])


@makes
def foam():
    """Foam as a height: all of it is a cover, what is above a half is torn, and what is left near white is a thin web."""
    n = 512
    r = rng("foam")
    large, small = webs(n, 6, r, 0.06), webs(n, 14, r, 0.05)
    patches = norm(fbm((n, n), 3, 4, r))
    a = large ** 2.2 * 0.62 + small ** 2.4 * 0.3 * smooth(0.2, 0.75, patches) + 0.36 * (patches - 0.42)
    order = np.argsort(np.argsort(a, axis=None)).reshape(a.shape) / a.size
    # the same share of it for each step, and a little of its own form
    pattern("foam", clamp(0.72 * order + 0.28 * norm(a)))


@makes
def water_jets():
    """Four tongues of water that are thrown up: together at the bottom, torn into threads and drops at the top."""
    w, h, s = 128, 512, 2
    r = rng("water_jets")
    cells = []
    for i in range(4):
        x, y = canvas(w, s, h)
        up = (y + 1) / 2
        sway = 0.10 * np.sin(up * (3 + i) + i * 2.1) * up + 0.10 * fbm(x.shape, (5, 1), 3, r) * up
        half = mix(0.34, 0.78, up ** 0.8) * (1 - 0.5 * smooth(0.7, 1.0, up))
        inside = clamp(1 - np.abs(x - sway) / half)
        # from one spot, threads that part
        fan = np.clip((x - sway) / mix(0.34, 1.0, up), -1, 1)
        lines = norm(fbm((h * s, w * s), (3, 7), 4, r, 0.62))
        threads = wrapped(lines, fan * 0.5 + 0.5, 0.75 * (1 - up))
        drops = norm(fbm(x.shape, (26, 9), 3, r))
        height = inside ** 0.5 * (0.35 + 1.0 * threads) - mix(0.12, 0.78, up ** 0.9) - 0.5 * smooth(0.35, 1.0, up) * (1 - drops)
        a = smooth(0.0, 0.05, height)
        rim = 1 - smooth(0.0, 0.2, height)
        luma = 0.34 + 0.66 * clamp(rim ** 1.4 + 0.55 * smooth(0.62, 0.92, threads))
        cells.append((base.fade_edges(down(clamp(a * smooth(0.0, 0.02, up)), s)), down(luma, s)))
    shape("water_jets", np.concatenate([a for a, _ in cells], 1), np.concatenate([b for _, b in cells], 1))


@makes
def wave():
    """A wave as it is drawn, along u: claws of foam that curl back from its crest at the top, lace below them, and lines of water down to an even
    edge. Light is foam. Tileable along u."""
    w, h, s = 1024, 256, 2
    r = rng("wave")
    W, H = w * s, h * s
    x, y = np.meshgrid((np.arange(W) + 0.5) / W, 1 - (np.arange(H) + 0.5) / H)
    aspect = w / h
    bend = [fbm((H, W), (3, 10), 4, r) for _ in range(2)]
    px, py = x * aspect + 0.09 * bend[0], y + 0.06 * bend[1]
    crest = 0.585 + 0.10 * fbm((H, W), (1, 11), 2, r)
    a = np.zeros((H, W))

    def across(at):
        return (px - at + aspect / 2) % aspect - aspect / 2

    count = 30
    for k in range(count):
        at = (k + r.uniform(-0.3, 0.3)) / count * aspect
        tall, back = r.uniform(0.12, 0.36), r.uniform(0.10, 0.34)
        t = np.clip((py - 0.52) / (tall + 0.08), 0, 1)
        middle = -back * t ** 1.7 + 0.03
        wide = mix(0.075, 0.006, t ** 0.7) * r.uniform(0.7, 1.3)
        a = np.maximum(a, smooth(wide, wide * 0.5, np.abs(across(at) - middle)) * (py > 0.5) * (t < 0.995))
        for _ in range(int(r.integers(1, 5))):
            up = 0.6 + tall * r.uniform(0.7, 1.25)
            if up < 0.96:
                off = across(at) + back * r.uniform(0.7, 1.7)
                a = np.maximum(a, smooth(1.0, 0.7, np.hypot(off, y - up) / r.uniform(0.008, 0.024)))
    lace = wrapped(np.concatenate([webs(H, c, r, 0.05) for c in (6, 7, 6, 7)], 1), x + 0.02 * bend[0], (1 - y) * 1.0)
    below = smooth(0.12, 0.62, y + 0.07 * bend[1])
    foam_ = np.maximum(a, smooth(crest + 0.03, crest - 0.02, y) * smooth(mix(0.98, 0.60, below ** 1.3), mix(1.02, 0.68, below ** 1.3), lace + 0.24 * below ** 5))
    foam_ = smooth(0.35, 0.65, blur(foam_, 1.6, True))
    flow = norm(fbm((H, W), (14, 4), 4, r, 0.6))
    flow = wrapped(flow, x + 0.03 * bend[0], (1 - y) + 0.10 * bend[1])
    thin = wrapped(norm(ridged((H, W), (16, 3), 3, r, 0.55)), x + 0.04 * bend[0], (1 - y) + 0.12 * bend[1])
    lines = clamp(0.55 * smooth(0.45, 0.8, flow) + 0.9 * smooth(0.70, 0.93, thin))
    water = smooth(crest + 0.02, crest - 0.05, y) * smooth(0.0, 0.42, y + 0.12 * (flow - 0.5)) * (0.45 + 0.5 * lines)
    shade = norm(fbm((H, W), (12, 24), 3, r))
    luma = mix(0.10 + 0.62 * lines ** 1.3, 0.80 + 0.20 * shade, foam_)
    alpha = np.maximum(foam_, water)
    shape("wave", down(alpha * smooth(0.0, 0.03, y) * smooth(1.0, 0.97, y), s), down(luma, s), tile=True)


# ---- painted --------------------------------------------------------------------------------------------------------

@makes
def strokes():
    """Dabs of a flat brush over each other, long along u, each as light as it likes: cut anywhere it gives patches with drawn edges. Tileable."""
    n = 512
    r = rng("strokes")
    x, y = np.meshgrid((np.arange(n) + 0.5) / n, (np.arange(n) + 0.5) / n)
    a = np.full((n, n), 0.5)
    ragged = fbm((n, n), 9, 4, r)
    hairs = norm(fbm((n, n), (48, 3), 3, r))
    for i in range(230):
        t = i / 230
        long, high = mix(0.40, 0.13, t) * r.uniform(0.7, 1.3), mix(0.14, 0.034, t) * r.uniform(0.6, 1.4)
        dx, dy = (x - r.random() + 0.5) % 1 - 0.5, (y - r.random() + 0.5) % 1 - 0.5
        bend = r.uniform(-1.2, 1.2)
        along, across = dx / long, (dy + bend * dx * dx + 0.012 * ragged) / high
        # blunt where it was put down, thin where it left
        form = np.sqrt(np.clip(1 - np.clip(along, -1, 1) ** 2, 0, 1)) * mix(1.0, 0.25, smooth(-0.6, 1.0, along * r.choice((-1, 1))))
        cover = smooth(1.0, 0.82, np.abs(across) / np.maximum(form, 1e-3)) * (np.abs(along) < 1)
        a = mix(a, r.random() + 0.14 * (hairs - 0.5) - 0.12 * np.clip(np.abs(across) / np.maximum(form, 1e-3), 0, 1) ** 2, cover)
    order = np.argsort(np.argsort(blur(a, 0.7, True) + 0.05 * ragged, axis=None)).reshape(a.shape) / a.size
    pattern("strokes", order)


@makes
def ink_splash():
    """Four splashes of thick ink from the bottom up: fingers that fan out to points, skin between them, drops ahead of them. Light at the edge."""
    n, s = 256, 2
    r = rng("ink_splash")
    cells = []
    for i in range(4):
        x, y = canvas(n, s)
        up = y + 1
        bend = [fbm(x.shape, 4, 3, r) for _ in range(2)]
        px, py = x + 0.07 * bend[0], up + 0.07 * bend[1]
        away, turn = np.hypot(px, py), np.arctan2(px, np.maximum(py, 1e-4))
        a = smooth(0.42, 0.30, np.hypot(px * 1.25, py))
        count = int(r.integers(6, 9))
        for k in range(count):
            lean = mix(-1.05, 1.05, (k + r.uniform(0.15, 0.85)) / count)
            far = r.uniform(0.75, 1.88) * (1 - 0.28 * abs(lean))
            curl = r.uniform(-0.5, 0.5)
            t = np.clip(away / far, 0, 1)
            off = (turn - lean - curl * (t - 0.4) ** 2) * away
            wide = mix(0.16, 0.0, t ** 0.8) * r.uniform(0.7, 1.3) + 0.03 * np.exp(-((t - 0.88) / 0.05) ** 2) * r.choice((0, 1))
            a = np.maximum(a, smooth(wide, wide * 0.5, np.abs(off)) * (t < 0.999))
            for _ in range(int(r.integers(0, 4))):
                at, side = far + r.uniform(0.02, 0.22), lean + curl * 0.36 + r.normal(0, 0.07)
                if at < 1.9:
                    a = np.maximum(a, disc(x, up, r.uniform(0.012, 0.045), (np.sin(side) * at, np.cos(side) * at), 0.01))
        solid = smooth(0.40, 0.56, blur(a, 2.5))
        rim = clamp(solid - smooth(0.35, 0.95, blur(solid, 6)))
        luma = clamp(0.2 + 1.7 * rim * smooth(-0.9, 0.5, x + 0.6 * bend[0]))
        cells.append((base.fade_edges(down(solid * smooth(0.0, 0.03, up), s)), down(luma, s)))
    shape("ink_splash", np.concatenate([a for a, _ in cells], 1), np.concatenate([b for _, b in cells], 1))


@makes
def ink_spill():
    """Four spills of ink seen from above, all of them thrown along +u: a torn puddle, fingers and drops that ran ahead. Light where it is wet."""
    n, s = 256, 3
    r = rng("ink_spill")
    cells = []
    for i in range(4):
        x, y = canvas(n, s)
        bend = [fbm(x.shape, 5, 4, r) for _ in range(2)]
        fine = [fbm(x.shape, 17, 3, r) for _ in range(2)]
        px, py = x + 0.09 * bend[0] + 0.02 * fine[0], y + 0.09 * bend[1] + 0.02 * fine[1]
        a = np.zeros_like(x)
        # the puddle: blots in a row, the largest near where it began
        for k in range(9):
            t = k / 8
            at = (mix(-0.66, 0.40, t), r.normal(0, 0.05 + 0.05 * t))
            wide = mix(0.13, 0.04, t ** 0.7) * r.uniform(0.6, 1.4)
            a += np.exp(-(((px - at[0]) / (wide * 1.7)) ** 2 + ((py - at[1]) / wide) ** 2) * 1.4)
        for _ in range(int(r.integers(11, 16))):
            begin = (r.uniform(-0.62, 0.30), r.normal(0, 0.05))
            lean, far = r.normal(0, 0.75), r.uniform(0.25, 0.75)
            if r.random() < 0.18:
                lean += np.pi
            end = (begin[0] + np.cos(lean) * far, begin[1] + np.sin(lean) * far * 0.8)
            away, along = base.to_segment(px, py, begin, end)
            wide = mix(0.050, 0.004, along ** 0.7) * r.uniform(0.6, 1.3)
            a = np.maximum(a, 1.1 * np.exp(-(away / np.maximum(wide, 1e-3)) ** 2 * 0.7))
            for _ in range(int(r.integers(3, 9))):
                t = r.uniform(0.75, 1.5)
                at = (mix(begin[0], end[0], t) + r.normal(0, 0.04), mix(begin[1], end[1], t) + r.normal(0, 0.05))
                large = r.uniform(0.006, 0.030)
                turn = lean + r.normal(0, 0.2)
                dx, dy = x - at[0], y - at[1]
                u, v = dx * np.cos(turn) + dy * np.sin(turn), dy * np.cos(turn) - dx * np.sin(turn)
                a = np.maximum(a, 1.2 * smooth(1.0, 0.6, np.hypot(u / (large * r.uniform(1.0, 2.6)), v / large)))
        solid = smooth(0.42, 0.56, a + 0.16 * fine[0] - 0.55 * smooth(0.05, 0.5, bend[0] - bend[1]))
        # it is a skin of some height: bright where it slopes towards the light
        high = blur(solid, 3 * s) + 0.35 * blur(solid * norm(bend[0]), 5 * s)
        gy, gx = np.gradient(high)
        shine = clamp(-(gx * 0.6 - gy) * 26 * s / 3) * solid
        luma = clamp(0.12 + 0.18 * norm(fine[1] + bend[1]) + 0.75 * smooth(0.25, 0.8, shine))
        cells.append((base.fade_edges(down(solid, s)), down(luma, s)))
    two = [np.concatenate([np.concatenate([cells[j * 2 + k][c] for k in range(2)], 1) for j in range(2)], 0) for c in range(2)]
    shape("ink_spill", *two)


@makes
def trail_blade():
    """What a blade leaves in the air: a hard bright edge on top, thinner and thinner lines below it. Tileable along u."""
    h, w = 128, 512
    r = rng("trail_blade")
    v = np.broadcast_to(((np.arange(h * 4) + 0.5) / (h * 4))[:, None], (h * 4, w))
    waver = np.broadcast_to(fbm((4, w), (1, 3), 2, r)[:1], v.shape) * 0.004
    v = v + waver
    a = np.zeros_like(v)
    for k in range(46):
        at = 0.045 if k == 0 else 0.05 + 0.90 * r.random() ** 1.5
        thin = 0.010 if k == 0 else mix(0.010, 0.0025, r.random()) * (1 + 1.2 * at)
        strong = 1.0 if k == 0 else r.uniform(0.25, 0.8) * (1 - at) ** 1.1
        there = 1.0 if k == 0 else smooth(-0.35, 0.35, np.broadcast_to(fbm((4, w), (1, 3), 3, r)[:1], v.shape) + r.uniform(-0.1, 0.3))
        a = np.maximum(a, strong * there * np.exp(-((v - at) / thin) ** 2))
    veil = smooth(0.03, 0.07, v) * (1 - smooth(0.05, 0.95, v)) ** 2.2 * mix(0.6, 1.0, norm(np.broadcast_to(fbm((4, w), (1, 6), 3, r)[:1], v.shape)))
    a = clamp(np.maximum(a, 0.42 * veil) + 0.10 * veil) * smooth(0.0, 0.03, v)
    a = a.reshape(h, 4, w).mean(1)
    a[[0, -1]] = 0
    shape("trail_blade", a, clamp(a * 1.15), tile=True)


# ---- models ---------------------------------------------------------------------------------------------------------

class Model:
    """Triangles with edges as hard as they are, but for what is made smooth."""

    def __init__(self):
        self.points, self.uvs, self.normals = [], [], []

    def triangle(self, *corners, normals=None):
        p = np.array([c[0] for c in corners], float)
        n = np.cross(p[1] - p[0], p[2] - p[0])
        length = np.linalg.norm(n)
        if length < 1e-12:
            return
        for i, (point, uv) in enumerate(corners):
            self.points.append(point)
            self.uvs.append(uv)
            self.normals.append(n / length if normals is None else normals[i])

    def quad(self, a, b, c, d, normals=None):
        self.triangle(a, b, c, normals=normals and (normals[0], normals[1], normals[2]))
        self.triangle(a, c, d, normals=normals and (normals[0], normals[2], normals[3]))

    def loft(self, rings, caps=True):
        """Rings of the same number of points, counter-clockwise when looked at from +z, one behind the other along z. uv: around and along."""
        n = len(rings[0][0])
        for (a, va), (b, vb) in zip(rings, rings[1:]):
            for i in range(n):
                j = (i + 1) % n
                self.quad((a[i], (i / n, va)), (a[j], ((i + 1) / n, va)), (b[j], ((i + 1) / n, vb)), (b[i], (i / n, vb)))
        if caps:
            for (ring, v), order in ((rings[0], -1), (rings[-1], 1)):
                middle = tuple(np.mean(ring, axis=0))
                for i in range(n):
                    a, b = ring[i], ring[(i + 1) % n]
                    self.triangle((middle, (0.5, v)), *(((a, (0, v)), (b, (1, v))) if order > 0 else ((b, (1, v)), (a, (0, v)))))

    def write(self, name, note):
        lines, at = [f"# {note}"], []
        for each in (["v %.4f %.4f %.4f" % tuple(p) for p in self.points], ["vt %.4f %.4f" % tuple(uv) for uv in self.uvs], ["vn %.3f %.3f %.3f" % tuple(n) for n in self.normals]):
            once = {line: i for i, line in enumerate(dict.fromkeys(each), 1)}
            lines += once
            at.append([once[line] for line in each])
        corners = ["/".join(map(str, three)) for three in zip(*at)]
        lines += ["f " + " ".join(corners[i:i + 3]) for i in range(0, len(corners), 3)]
        (MODELS / f"{name}.obj").write_text("\n".join(lines) + "\n", newline="\n")
        print(name, len(self.points) // 3, "triangles")


def rhombus(wide, thick, z, fuller=0.0):
    """The section of a blade: edges left and right, with a groove along its middle."""
    if fuller:
        return [(wide, 0, z), (wide * 0.4, thick, z), (0, thick * (1 - fuller), z), (-wide * 0.4, thick, z), (-wide, 0, z), (-wide * 0.4, -thick, z), (0, -thick * (1 - fuller), z),
                (wide * 0.4, -thick, z)]
    return [(wide, 0, z), (wide * 0.4, thick, z), (0, thick, z), (-wide * 0.4, thick, z), (-wide, 0, z), (-wide * 0.4, -thick, z), (0, -thick, z), (wide * 0.4, -thick, z)]


def round_(radius, z, sides=8, flat=1.0):
    return [(np.cos(TAU * i / sides) * radius, np.sin(TAU * i / sides) * radius * flat, z) for i in range(sides)]


@makes
def sword():
    """Its tip at the origin and its handle up along z, one long. v goes along with it."""
    m = Model()
    blade = [(0.0, 0.0008), (0.06, 0.017), (0.12, 0.024), (0.45, 0.028), (0.70, 0.033), (0.735, 0.026)]
    m.loft([(rhombus(w, max(w * 0.3, 0.0005), z, 0.45 if 0.1 < z else 0), z) for z, w in blade])
    # the guard bends towards the tip
    for side in (-1, 1):
        rings = []
        for t in np.linspace(0, 1, 6):
            across, z, high = side * mix(0.0, 0.15, t), 0.755 - 0.045 * t ** 2, mix(0.021, 0.008, t) * (1.7 if t == 1 else 1)
            rings.append(([(across, np.cos(a) * high * 0.8, z + np.sin(a) * high) for a in TAU * np.arange(6) / 6 * side], z))
        m.loft(rings)
    m.loft([(round_(r, z), z) for z, r in ((0.735, 0.030), (0.755, 0.036), (0.78, 0.022))])
    m.loft([(round_(r, z), z) for z, r in ((0.775, 0.014), (0.80, 0.0165), (0.82, 0.014), (0.85, 0.0165), (0.87, 0.014), (0.90, 0.0165), (0.925, 0.014), (0.94, 0.016))])
    m.loft([(round_(r, z), z) for z, r in ((0.935, 0.012), (0.95, 0.028), (0.97, 0.030), (0.988, 0.018), (1.0, 0.003))])
    m.write("sword", "a sword, tip first along z")


@makes
def great_sword():
    """A broad black blade with a stepped back, held at the origin, its tip at z = 1. u is across it, 0 at its edge, and v along it from the guard to the tip."""
    m = Model()

    def along(z):
        return clamp((z - 0.05) / 0.95)

    def side(points, thick, sign):
        """One face of the blade: rows across it as (edge, bevel, ridge, bevel, back) for each z."""
        rows = []
        for z, edge, back in points:
            middle = (edge + back) / 2
            wide = back - edge
            rows.append([((edge + wide * u, sign * thick * h * min(1, wide / 0.10), z), (u, along(z))) for u, h in ((0, 0), (0.22, 0.8), (0.42, 1.0), (0.5, 0.62), (0.58, 1.0), (0.82, 0.8), (1, 0))])
        for low, high in zip(rows, rows[1:]):
            for i in range(len(low) - 1):
                q = (low[i], low[i + 1], high[i + 1], high[i])
                m.quad(*(q if sign < 0 else q[::-1]))

    # z, where its edge is and where its back is
    blade = [(0.050, -0.050, 0.050), (0.075, -0.082, 0.078), (0.110, -0.088, 0.082), (0.112, -0.074, 0.070), (0.185, -0.072, 0.068), (0.200, -0.090, 0.084), (0.62, -0.078, 0.072),
             (0.635, -0.078, 0.060), (0.83, -0.066, 0.050), (0.94, -0.042, 0.022), (1.0, -0.006, -0.002)]
    for sign in (-1, 1):
        side(blade, 0.017, sign)
    # the guard, a block with two horns
    m.loft([(rhombus(w, d, z), 0.0) for z, w, d in ((0.030, 0.060, 0.022), (0.042, 0.100, 0.030), (0.062, 0.094, 0.030), (0.074, 0.050, 0.024))])
    m.loft([(round_(q, z, 6), 0.0) for z, q in ((0.035, 0.013), (0.0, 0.0145), (-0.04, 0.012), (-0.08, 0.0145), (-0.12, 0.012), (-0.155, 0.0145), (-0.17, 0.011))][::-1])
    m.loft([(round_(q, z, 6), 0.0) for z, q in ((-0.165, 0.014), (-0.180, 0.025), (-0.200, 0.022), (-0.215, 0.006))][::-1])
    m.write("great_sword", "a broad sword, tip along z")


@makes
def shell():
    """A ball whose texture lies around one spot: its middle is at +z, its edge on the far side. For what spreads from where something was hit."""
    m, around_, rows = Model(), 48, 28

    def corner(i, j):
        away, turn = np.pi * j / rows, TAU * i / around_
        n = (np.sin(away) * np.cos(turn), np.sin(away) * np.sin(turn), np.cos(away))
        reach = 0.5 * j / rows
        return tuple(0.5 * c for c in n), (0.5 + reach * np.cos(turn), 0.5 + reach * np.sin(turn)), n

    for i in range(around_):
        for j in range(rows):
            corners = [corner(i, j), corner(i, j + 1), corner(i + 1, j + 1), corner(i + 1, j)]
            m.quad(*[(p, uv) for p, uv, _ in corners], normals=[n for *_, n in corners])
    m.write("shell", "a ball, its texture spread around its spot at +z")


@makes
def ball():
    """A ball that is round from close by, too: u around it, v up from its lower end."""
    m, around_, rows = Model(), 72, 36

    def corner(i, j):
        up, turn = np.pi * (j / rows - 0.5), TAU * i / around_
        n = (np.cos(up) * np.cos(turn), np.sin(up), -np.cos(up) * np.sin(turn))
        return tuple(0.5 * c for c in n), (i / around_, j / rows), n

    for i in range(around_):
        for j in range(rows):
            corners = [corner(i, j), corner(i + 1, j), corner(i + 1, j + 1), corner(i, j + 1)]
            m.quad(*[(p, uv) for p, uv, _ in corners], normals=[n for *_, n in corners])
    m.write("ball", "a ball, v up")


@makes
def whirl():
    """A massive wind that turns, standing at the origin and one high along z: from a very wide foot to a column. u around, v up."""
    m, around_, rows = Model(), 72, 28
    heights, radii = (0, 0.06, 0.14, 0.23, 0.31, 0.42, 0.66, 0.82, 1.0), (0.5, 0.5, 0.48, 0.405, 0.305, 0.236, 0.21, 0.202, 0.22)

    spline = PchipInterpolator(heights, radii)

    def corner(i, j):
        z, turn = (j / rows) ** 1.4, TAU * i / around_
        slope = float(spline.derivative()(z))
        n = np.array((np.cos(turn), np.sin(turn), -slope))
        r_ = float(spline(z))
        return (r_ * np.cos(turn), r_ * np.sin(turn), z), (i / around_, z), tuple(n / np.linalg.norm(n))

    for i in range(around_):
        for j in range(rows):
            corners = [corner(i, j), corner(i + 1, j), corner(i + 1, j + 1), corner(i, j + 1)]
            m.quad(*[(p, uv) for p, uv, _ in corners], normals=[n for *_, n in corners])
    m.write("whirl", "a whirlwind along z, one high and wide at its foot")


@makes
def crown():
    """What is thrown up around a foot: a wall one high along z, opening outwards. u around, v up."""
    m, around_, rows = Model(), 96, 6

    def corner(i, j):
        z, turn = j / rows, TAU * i / around_
        r_, slope = 0.5 + 0.2 * z ** 1.7, 0.34 * z ** 0.7
        n = np.array((np.cos(turn), np.sin(turn), -slope))
        return (r_ * np.cos(turn), r_ * np.sin(turn), z), (i / around_, z), tuple(n / np.linalg.norm(n))

    for i in range(around_):
        for j in range(rows):
            corners = [corner(i, j), corner(i + 1, j), corner(i + 1, j + 1), corner(i, j + 1)]
            m.quad(*[(p, uv) for p, uv, _ in corners], normals=[n for *_, n in corners])
    m.write("crown", "a wall around the origin, one high along z and opening outwards")


@makes
def fire_column():
    """A column that turns, standing at the origin and one high along z, its foot swept out over the ground the way it turns.

    u around, v along the skin and not up, so that nothing on it is drawn long at the foot."""
    m, around_, rows = Model(), 72, 48
    heights, radii = (0, 0.012, 0.045, 0.11, 0.22, 0.4, 0.62, 0.82, 1.0), (0.29, 0.25, 0.19, 0.145, 0.118, 0.108, 0.115, 0.13, 0.15)
    spline = PchipInterpolator(heights, radii)
    z = np.linspace(0, 1, 2001) ** 2
    skin = np.concatenate(([0], np.cumsum(np.hypot(np.diff(z), np.diff(spline(z))))))
    skin /= skin[-1]

    def corner(i, j):
        v, turn = j / rows, TAU * i / around_
        up = float(np.interp(v, skin, z))
        r_, slope = float(spline(up)), float(spline.derivative()(up))
        n = np.array((np.cos(turn), np.sin(turn), -slope))
        return (r_ * np.cos(turn), r_ * np.sin(turn), up), (i / around_ + 0.2 * np.exp(-v / 0.12), v), tuple(n / np.linalg.norm(n))

    for i in range(around_):
        for j in range(rows):
            corners = [corner(i, j), corner(i + 1, j), corner(i + 1, j + 1), corner(i, j + 1)]
            m.quad(*[(p, uv) for p, uv, _ in corners], normals=[n for *_, n in corners])
    m.write("fire_column", "a column of fire along z, one high, its foot swept out")


@makes
def ring():
    """A flat ring at the origin that rises along z towards its rim, one wide and one high. u from the inside out, v around."""
    m, around_, rows, inside = Model(), 96, 12, 0.13

    def corner(i, j):
        out, turn = j / rows, TAU * i / around_
        r_, slope = inside + (0.5 - inside) * out, 2.5 * out ** 1.5 / (0.5 - inside)
        n = np.array((-slope * np.cos(turn), -slope * np.sin(turn), 1))
        return (r_ * np.cos(turn), r_ * np.sin(turn), out ** 2.5), (out, i / around_), tuple(n / np.linalg.norm(n))

    for i in range(around_):
        for j in range(rows):
            corners = [corner(i, j), corner(i, j + 1), corner(i + 1, j + 1), corner(i + 1, j)]
            m.quad(*[(p, uv) for p, uv, _ in corners], normals=[n for *_, n in corners])
    m.write("ring", "a ring around z that rises towards its rim, one wide and one high; u goes out and v around")


@makes
def circle_brushed():
    """A circle of power as if it were drawn with a wet brush: rings of hairs that begin and end, and a band of notches."""
    n, s = 512, 2
    x, y = canvas(n, s)
    r_ = rng("circle_brushed")
    radius, turn = np.hypot(x, y), np.arctan2(y, x)
    paint = np.zeros(x.shape)
    # where the middle of each ring is, how wide it is, how many hairs it has, and how strong they are
    for middle, wide, hairs, strong in ((0.90, 0.045, 26, 1.0), (0.80, 0.02, 8, 0.45), (0.66, 0.035, 18, 0.7), (0.45, 0.05, 22, 0.85), (0.33, 0.015, 6, 0.5), (0.17, 0.03, 12, 0.7)):
        wobble = around(turn, 3, r_) * 0.008
        for _ in range(hairs):
            at = middle + r_.normal(0, 0.5) * wide
            thin = r_.uniform(0.0016, 0.0055)
            there = smooth(-0.15, 0.45, around(turn, int(r_.integers(2, 6)), r_))
            paint += strong * r_.uniform(0.35, 1) * there * np.exp(-((radius - at - wobble) / thin) ** 2)
        paint += strong * 0.16 * np.exp(-((radius - middle - wobble) / wide) ** 2)
    # notches between two of the rings
    share = turn / TAU * 48
    notch = np.abs(share - np.round(share)) / 48 * TAU * radius
    long = 0.026 + 0.022 * (np.mod(np.round(share), 4) == 0)
    paint += 0.75 * smooth(0.0065, 0.003, notch) * smooth(long, long - 0.008, np.abs(radius - 0.555)) * smooth(-0.6, 0.1, around(turn, 5, r_))
    paint += 0.12 * smooth(0.95, 0.2, radius) * (0.6 + 0.4 * around(turn, 7, r_))
    shape("circle_brushed", down(clamp(1 - np.exp(-1.5 * paint)) * smooth(1.0, 0.95, radius), s))


# ---- the serpent ----------------------------------------------------------------------------------------------------

@makes
def scales():
    """Scales in rows, each over the two behind it, pointing along +u. How high they are."""
    n, s, count = 512, 2, 6
    x, y = canvas(n, s)
    u, v = (x + 1) / 2 * count, (y + 1) / 2 * count
    high = np.zeros(x.shape)
    r_ = rng("scales")
    tilt = r_.uniform(-0.05, 0.05, (2 * count, count))
    # from the frontmost to those it covers: a point belongs to the first whose shape it is in
    free = np.ones(x.shape, bool)
    first = np.floor(u * 2).astype(int)
    for back in range(2, -3, -1):
        row = first - back
        middle = row / 2 + 0.25
        shift = np.where(row % 2 == 0, 0.0, 0.5)
        column = np.floor(v - shift)
        across = (v - shift - column - 0.5) * 2
        along = (u - middle) / 0.86 + 0.32
        inside = np.abs(across) ** 1.7 + np.abs(np.maximum(along - 0.28, 0) / 0.72) ** 1.45
        mine = free & (inside < 1) & (along < 1.0)
        lift = tilt[row % (2 * count), column.astype(int) % count]
        rim = smooth(0.0, 0.22, 1 - inside)
        body = 0.30 + 0.52 * clamp(along * 0.5 + 0.4) + 0.14 * np.exp(-(across / 0.13) ** 2) * smooth(1.0, 0.4, along) - 0.16 * across ** 2 + lift
        high = np.where(mine, body * mix(0.25, 1.0, rim), high)
        free &= ~mine
    pattern("scales", down(clamp(high), s))


def meets(field, low, high, size):
    """The surface where {@code field} is 0, as squares with a corner in each cell it passes: points, and four of them for each square, outside in front."""
    axes = [np.arange(a, b + size, size) for a, b in zip(low, high)]
    grid = np.stack(np.meshgrid(*axes, indexing="ij"), -1)
    d = field(grid)
    inside = d < 0
    shape_ = np.array(d.shape) - 1
    total, hits = np.zeros((*shape_, 3)), np.zeros(shape_)
    corner = lambda o: tuple(slice(o[k], o[k] + shape_[k]) for k in range(3))
    offsets = [np.array(o) for o in np.ndindex(2, 2, 2)]
    for a in offsets:
        for k in range(3):
            if a[k]:
                continue
            b = a.copy()
            b[k] = 1
            da, db = d[corner(a)], d[corner(b)]
            cut = (da < 0) != (db < 0)
            t = np.where(cut, da / np.where(cut, da - db, 1), 0)
            total += np.where(cut[..., None], a + t[..., None] * (b - a), 0)
            hits += cut
    index = -np.ones(shape_, int)
    index[hits > 0] = np.arange((hits > 0).sum())
    cells = np.argwhere(hits > 0)
    points = np.array(low) + (cells + total[hits > 0] / hits[hits > 0][:, None]) * size
    squares = []
    for k in range(3):
        i, j = (k + 1) % 3, (k + 2) % 3
        step = np.eye(3, dtype=int)
        changes = np.argwhere(np.take(inside, range(0, d.shape[k] - 1), k) != np.take(inside, range(1, d.shape[k]), k))
        for c in changes:
            if min(c[i], c[j]) < 1 or c[i] >= shape_[i] or c[j] >= shape_[j]:
                continue
            four = [index[tuple(c - step[i] - step[j])], index[tuple(c - step[j])], index[tuple(c)], index[tuple(c - step[i])]]
            squares.append(four if inside[tuple(c)] else four[::-1])
    return points, squares


def ball(p, middle, radii):
    q = (p - middle) / radii
    k = np.linalg.norm(q, axis=-1)
    return k * (k - 1) / np.maximum(np.linalg.norm(q / radii, axis=-1), 1e-6)


def cone(p, a, b, ra, rb, flat=1.0):
    """A rod with round ends, of another thickness at each."""
    stretch = np.array((1, 1 / flat, 1))
    a, b, p = np.array(a) * stretch, np.array(b) * stretch, p * stretch
    way = b - a
    t = clamp(((p - a) @ way) / (way @ way))
    return (np.linalg.norm(p - a - t[..., None] * way, axis=-1) - mix(ra, rb, t)) * min(1, flat)


def joined(a, b, k):
    h = np.maximum(k - np.abs(a - b), 0) / k
    return np.minimum(a, b) - h * h * k / 4


def serpent(p):
    """How far it is to the head of the serpent: the neck comes from -z, the snout points along +z."""
    side = np.stack((np.abs(p[..., 0]), p[..., 1], p[..., 2]), -1)
    d = cone(p, (0, 0, -1.2), (0, 0.04, 0.2), 0.5, 0.52)
    d = joined(d, ball(p, (0, 0.13, 0.62), (0.56, 0.44, 0.72)), 0.2)
    d = joined(d, ball(side, (0.40, -0.10, 0.42), (0.27, 0.30, 0.46)), 0.16)
    d = joined(d, cone(p, (0, 0.14, 1.05), (0, 0.02, 1.98), 0.36, 0.205, 0.78), 0.2)
    d = joined(d, ball(side, (0.12, 0.13, 2.02), (0.085, 0.07, 0.12)), 0.08)
    # brows, and a ridge from the crown to the nose
    d = joined(d, cone(side, (0.20, 0.36, 1.32), (0.45, 0.50, 0.55), 0.055, 0.10), 0.09)
    d = joined(d, cone(p, (0, 0.52, 0.35), (0, 0.26, 1.75), 0.07, 0.04), 0.08)
    d = -joined(-d, ball(side, (0.40, 0.25, 1.02), (0.12, 0.10, 0.20)), 0.07)
    jaw = cone(p, (0, -0.24, 0.35), (0, -0.70, 1.70), 0.33, 0.12, 0.62)
    jaw = joined(jaw, cone(p, (0, -0.78, 1.55), (0, -1.02, 1.62), 0.07, 0.02), 0.08)
    return joined(d, jaw, 0.10)


@makes
def serpent_head():
    """The head of a serpent with horns, its mouth open. It begins half thick at the origin and looks along z."""
    m = Model()
    points, squares = meets(serpent, (-0.9, -1.2, -0.25), (0.9, 0.9, 2.4), 0.09)
    near = 0.004
    normals = np.stack([serpent(points + e) - serpent(points - e) for e in np.eye(3) * near], -1)
    normals /= np.linalg.norm(normals, axis=1)[:, None]
    points = points - normals * serpent(points)[:, None]

    def corner(i, turn):
        x, y, z = points[i]
        around_ = np.arctan2(x, y) / TAU
        around_ += np.round(turn - around_)
        return tuple(points[i]), (z * 0.35, around_), tuple(normals[i])

    for four in squares:
        middle = points[four].mean(0)
        turn = np.arctan2(middle[0], middle[1]) / TAU
        c = [corner(i, turn) for i in four]
        # along the shorter diagonal
        if np.linalg.norm(points[four[0]] - points[four[2]]) > np.linalg.norm(points[four[1]] - points[four[3]]):
            c = c[1:] + c[:1]
        m.quad(*[(p, uv) for p, uv, _ in c], normals=[n for *_, n in c])

    def horn(places, thick, flat=1.0, sides=7, steps=7):
        """Along a bow through these places, ever thinner."""
        t = np.linspace(0, 1, steps)
        way = PchipInterpolator(np.linspace(0, 1, len(places)), np.array(places, float))
        for mirror in ((1, -1) if any(abs(p[0]) > 1e-6 for p in places) else (1,)):
            rings = []
            for each in t:
                at, along = way(each), way.derivative()(each)
                along = along / np.linalg.norm(along)
                a = np.cross(along, (0, 1, 0) if abs(along[1]) < 0.9 else (1, 0, 0))
                a /= np.linalg.norm(a)
                b = np.cross(along, a)
                r_ = thick * (1 - each) ** 0.8 + 0.004
                ring = [at + (np.cos(q) * a * flat + np.sin(q) * b) * r_ for q in TAU * np.arange(sides) / sides]
                rings.append(([tuple(q * (mirror, 1, 1)) for q in ring][::mirror], each))
            m.loft(rings)

    horn([(0.30, 0.42, 0.50), (0.50, 0.78, 0.05), (0.62, 0.86, -0.55), (0.60, 1.10, -1.10)], 0.13)
    horn([(0.46, 0.25, 0.30), (0.80, 0.42, -0.10), (1.02, 0.44, -0.62)], 0.095)
    horn([(0.52, -0.08, 0.28), (0.82, -0.06, -0.10), (0.96, -0.12, -0.50)], 0.08)
    horn([(0.40, -0.32, 0.42), (0.58, -0.55, 0.10), (0.62, -0.66, -0.25)], 0.07)
    horn([(0.20, -0.42, 0.95), (0.27, -0.72, 0.72), (0.27, -0.90, 0.45)], 0.05)
    for z, high in ((0.95, 0.20), (0.55, 0.34), (0.12, 0.40), (-0.30, 0.34)):
        horn([(0, 0.36 + 0.10 * (z < 0.9), z), (0, 0.50 + high * 0.5, z - 0.16), (0, 0.46 + high, z - 0.44)], 0.085, flat=0.45)
    # teeth
    horn([(0.155, -0.02, 1.98), (0.17, -0.20, 2.00), (0.165, -0.36, 1.93)], 0.045)
    horn([(0.095, -0.66, 1.68), (0.10, -0.52, 1.72), (0.095, -0.40, 1.69)], 0.035)
    for i in range(5):
        z = 1.76 - i * 0.16
        horn([(0.20 + i * 0.022, -0.04 - i * 0.012, z), (0.205 + i * 0.022, -0.20 - i * 0.012, z - 0.02)], 0.032, sides=5, steps=3)
        horn([(0.125 + i * 0.032, -0.60 + i * 0.055, z - 0.20), (0.125 + i * 0.032, -0.47 + i * 0.055, z - 0.19)], 0.026, sides=5, steps=3)
    m.write("serpent_head", "the head of a serpent, its snout along z")


@makes
def serpent_eyes():
    """What glows in the head of the serpent."""
    m = Model()
    for mirror in (1, -1):
        middle, long, high = np.array((0.375 * mirror, 0.275, 1.03)), 0.17, 0.062
        out = np.array((0.86 * mirror, 0.28, 0.42))
        out /= np.linalg.norm(out)
        ahead = np.array((-0.33 * mirror, -0.18, 0.92))
        ahead -= out * (ahead @ out)
        ahead /= np.linalg.norm(ahead)
        up = np.cross(out, ahead) * mirror * -1
        up *= np.sign(up[1])
        rim = [middle + ahead * long * np.cos(q) + up * high * np.sin(q) * (1 if np.sin(q) < 0 else 0.55) for q in TAU * np.arange(16) / 16]
        top = middle + out * 0.075
        for a, b in zip(rim, rim[1:] + rim[:1]):
            three = [(tuple(top), (0.5, 0.5)), (tuple(a), (0, 0)), (tuple(b), (1, 0))]
            n = np.cross(a - top, b - top)
            m.triangle(*(three if n @ out > 0 else (three[0], three[2], three[1])), normals=[tuple(out)] * 3)
    m.write("serpent_eyes", "the eyes of the head of the serpent")


# ---- what a strike breaks -------------------------------------------------------------------------------------------

def broken(tag, planes, slim):
    """A stone cut from space by planes: each face with its corners in order, and its normal."""
    r_ = rng(tag)
    at = np.arange(planes) + 0.5
    up, turn = 1 - 2 * at / planes, at * 2.39996
    flat = np.sqrt(1 - up * up)
    ways = (np.stack([flat * np.cos(turn), up, flat * np.sin(turn)], -1) + r_.normal(size=(planes, 3)) * 0.28) * (1, 1, 1 / slim)
    ways /= np.linalg.norm(ways, axis=1)[:, None]
    far = r_.uniform(0.3, 0.5, planes) * np.linalg.norm(ways * (1, 1, slim), axis=1)
    points = HalfspaceIntersection(np.column_stack([ways, -far]), np.zeros(3)).intersections
    faces = []
    for way, d in zip(ways, far):
        on = np.unique(np.round(points[np.abs(points @ way - d) < 1e-6], 6), axis=0)
        if len(on) < 3:
            continue
        a = np.cross(way, (0, 1, 0) if abs(way[1]) < 0.9 else (1, 0, 0))
        a /= np.linalg.norm(a)
        b, middle = np.cross(way, a), on.mean(0)
        order = np.argsort(np.arctan2((on - middle) @ b, (on - middle) @ a))
        shift = r_.random(2)
        faces.append((way, [(tuple(c), tuple(np.array((c @ a, c @ b)) + shift)) for c in on[order]]))
    return faces


def stone(name, tag, planes, slim):
    """The stone, and by itself the side it broke off with, a hair over the rest."""
    faces = broken(tag, planes, slim)
    whole, hot = Model(), Model()
    inner = np.array((0.25, -0.75, 0.6))
    for way, corners in faces:
        for i in range(1, len(corners) - 1):
            whole.triangle(corners[0], corners[i], corners[i + 1])
            if way @ inner > 0.35:
                hot.triangle(*[(tuple(np.array(c) + way * 0.004), uv) for c, uv in (corners[0], corners[i], corners[i + 1])])
    whole.write(name, "a piece of stone")
    hot.write(name + "_hot", "the side the piece of stone broke off with")


@makes
def chunk():
    stone("chunk", "chunk", 16, 0.75)


@makes
def slab():
    stone("slab", "slab 2", 13, 0.4)


def fist_field(p):
    """How far it is to a fist that strikes along +z, the arm behind it."""
    box = np.abs(p - (0, 0.02, -0.3)) - (0.62, 0.32, 0.4)
    d = np.linalg.norm(np.maximum(box, 0), axis=-1) + np.minimum(box.max(-1), 0) - 0.24
    d = joined(d, cone(p, (0, 0, -0.8), (0, 0, -2.9), 0.6, 0.72, 0.82), 0.25)
    for i in range(4):
        x, back = -0.66 + 0.44 * i, (0.06, 0, 0.03, 0.12)[i]
        finger = cone(p, (x, 0.42, -0.25), (x, 0.4, 0.66 - back), 0.235, 0.25)
        finger = np.minimum(finger, cone(p, (x, 0.38, 0.68 - back), (x, -0.26, 0.74 - back), 0.235, 0.21))
        finger = np.minimum(finger, cone(p, (x, -0.28, 0.72 - back), (x, -0.4, 0.2), 0.205, 0.18))
        d = joined(d, finger, 0.035)
    thumb = np.minimum(cone(p, (-0.86, -0.05, -0.45), (-0.78, -0.5, 0.35), 0.27, 0.245), cone(p, (-0.76, -0.52, 0.38), (0.02, -0.5, 0.86), 0.235, 0.2))
    return joined(d, thumb, 0.035)


@makes
def fist():
    """v is how deep in a crease it is."""
    m = Model()
    points, squares = meets(fist_field, (-1.35, -1.1, -2.6), (1.35, 1.0, 1.35), 0.09)
    normals = np.stack([fist_field(points + e) - fist_field(points - e) for e in np.eye(3) * 0.02], -1)
    normals /= np.linalg.norm(normals, axis=1)[:, None]
    points = points - normals * fist_field(points)[:, None]
    crease = clamp(1 - fist_field(points + normals * 0.13) / 0.13) ** 0.7
    for four in squares:
        c = [(tuple(points[i]), (points[i][2] * 0.4 + points[i][0] * 0.15, crease[i])) for i in four]
        m.quad(*c, normals=[tuple(normals[i]) for i in four])
    m.write("fist", "a fist that strikes along z")


def main():
    wanted = sys.argv[1:]
    for name, make in MAKES.items():
        if wanted and name not in wanted:
            continue
        make()
        print(name)


if __name__ == "__main__":
    main()
