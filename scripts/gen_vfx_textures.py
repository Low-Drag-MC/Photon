"""Makes the textures in assets/photon/textures/particle/vfx. Needs numpy, scipy and Pillow.

    python scripts/gen_vfx_textures.py [--films folder] [name ...]

Everything is drawn here, but for flame, fire, smoke and explosion: those are our own smoke simulation, filmed by the
scenario "vfx_looks_bake" (-PldTest=vfx_looks_bake). Without its films the sheets that are there stay as they are.

Pictures are square, white where a colour is up to the material, and what flies ahead of it points up.
"""
import json
import sys
import zlib
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

SEED = 20261229
ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/photon/textures/particle/vfx"
FILMS = ROOT / "build/ldlib2-uitest/vfx-looks"
TAU = 2 * np.pi

TEXTURES = {}


def texture(function):
    TEXTURES[function.__name__] = function
    return function


# ---- numbers ----------------------------------------------------------------------------------------------------------

def rng(tag):
    return np.random.default_rng([SEED, zlib.crc32(tag.encode())])


def clamp(x):
    return np.clip(x, 0.0, 1.0)


def smooth(e0, e1, x):
    t = clamp((x - e0) / (e1 - e0))
    return t * t * (3 - 2 * t)


def norm(a):
    return (a - a.min()) / (a.max() - a.min())


def mix(a, b, t):
    return a + (b - a) * t


def over(top, top_alpha, below, below_alpha):
    """Brightness and alpha of one picture on another."""
    alpha = top_alpha + below_alpha * (1 - top_alpha)
    luma = (top * top_alpha + below * below_alpha * (1 - top_alpha)) / np.maximum(alpha, 1e-6)
    return luma, alpha


def canvas(n, s=4, h=None):
    """x and y from -1 to 1, y up, s samples for a pixel each way."""
    h = h or n
    x = (np.arange(n * s) + 0.5) / (n * s) * 2 - 1
    y = 1 - (np.arange(h * s) + 0.5) / (h * s) * 2
    return np.meshgrid(x, y)


def down(a, s=4):
    h, w = a.shape[0] // s, a.shape[1] // s
    return a.reshape(h, s, w, s, *a.shape[2:]).mean((1, 3))


def blur(a, sigma, wrap=False):
    return ndimage.gaussian_filter(a, sigma, mode="wrap" if wrap else "constant")


def glowing(a, *halos):
    """Line art with light around it; halos are (sigma, strength)."""
    out = a.copy()
    for sigma, strength in halos:
        soft = blur(a, sigma)
        out = out + soft / max(soft.max(), 1e-6) * strength * (1 - out)
    return clamp(out)


def fade_edges(a, pixels=4):
    """To nothing at the border of the picture."""
    h, w = a.shape
    dx = np.minimum(np.arange(w), np.arange(w)[::-1])
    dy = np.minimum(np.arange(h), np.arange(h)[::-1])
    return a * smooth(0, pixels, np.minimum(dx[None, :], dy[:, None]).astype(float))


# ---- noise -----------------------------------------------------------------------------------------------------------

def perlin(shape, period, r):
    """Tileable, one square of the lattice for each step of the period (py, px)."""
    h, w = shape
    py, px = period
    a = r.uniform(0, TAU, (py, px))
    g = np.stack([np.cos(a), np.sin(a)], -1)

    def axis(size, count):
        p = (np.arange(size) + 0.5) / size * count
        i = np.floor(p).astype(int)
        return i % count, (i + 1) % count, p - i

    x0, x1, fx = axis(w, px)
    y0, y1, fy = axis(h, py)
    fx, fy = fx[None, :], fy[:, None]

    def dot(yi, xi, dx, dy):
        c = g[yi[:, None], xi[None, :]]
        return c[..., 0] * dx + c[..., 1] * dy

    sx, sy = (t * t * t * (t * (t * 6 - 15) + 10) for t in (fx, fy))
    top = mix(dot(y0, x0, fx, fy), dot(y0, x1, fx - 1, fy), sx)
    bottom = mix(dot(y1, x0, fx, fy - 1), dot(y1, x1, fx - 1, fy - 1), sx)
    return mix(top, bottom, sy)


def fbm(shape, period, octaves, r, gain=0.5):
    if isinstance(period, int):
        period = (period, period)
    return sum(gain ** o * perlin(shape, (period[0] * 2 ** o, period[1] * 2 ** o), r) for o in range(octaves))


def ridged(shape, period, octaves, r, gain=0.5):
    if isinstance(period, int):
        period = (period, period)
    return sum(gain ** o * (1 - 2 * np.abs(perlin(shape, (period[0] * 2 ** o, period[1] * 2 ** o), r))) for o in range(octaves))


def wrapped(image, u, v):
    """image at u, v in turns of it, v down."""
    h, w = image.shape
    return ndimage.map_coordinates(image, [np.asarray(v) * h - 0.5, np.asarray(u) * w - 0.5], order=1, mode="grid-wrap")


def around(angle, count, r, octaves=3, gain=0.5):
    """Noise that closes around a circle, about -1 to 1."""
    line = fbm((64, 1024), (1, count), octaves, r, gain)[17]
    line = line / np.abs(line).max()
    return np.interp((angle / TAU) % 1, (np.arange(1024) + 0.5) / 1024, line, period=1)


def noise3(shape, cells, r):
    """0 to 1, smooth, not tileable."""
    coarse = r.random(tuple(c + 3 for c in cells))
    grid = np.meshgrid(*[np.linspace(1, c + 1, n) for c, n in zip(cells, shape)], indexing="ij")
    return ndimage.map_coordinates(coarse, grid, order=3, mode="nearest")


def fbm3(shape, cells, octaves, r, gain=0.5):
    total = sum(gain ** o * (noise3(shape, tuple(c * 2 ** o for c in cells), r) - 0.5) for o in range(octaves))
    return total / np.abs(total).max()


def voronoi(n, cells, r, jitter=1.0):
    """Tileable: how far the nearest and the next nearest point are, and the number of the nearest."""
    points = 0.5 + (r.random((cells, cells, 2)) - 0.5) * jitter
    p = (np.arange(n) + 0.5) / n * cells
    px, py = np.meshgrid(p, p)
    cx, cy = np.floor(px).astype(int), np.floor(py).astype(int)
    f1 = np.full((n, n), np.inf)
    f2 = np.full((n, n), np.inf)
    who = np.zeros((n, n), int)
    for dy in range(-2, 3):
        for dx in range(-2, 3):
            nx, ny = cx + dx, cy + dy
            at = points[ny % cells, nx % cells]
            d = np.hypot(nx + at[..., 0] - px, ny + at[..., 1] - py)
            nearer = d < f1
            f2 = np.where(nearer, f1, np.minimum(f2, d))
            who = np.where(nearer, (ny % cells) * cells + nx % cells, who)
            f1 = np.minimum(f1, d)
    return f1, f2, who


# ---- lines ----------------------------------------------------------------------------------------------------------

def to_segment(x, y, a, b):
    """How far it is, and where along it."""
    dx, dy = b[0] - a[0], b[1] - a[1]
    t = clamp(((x - a[0]) * dx + (y - a[1]) * dy) / max(dx * dx + dy * dy, 1e-12))
    return np.hypot(x - a[0] - t * dx, y - a[1] - t * dy), t


def stroke(x, y, a, b, wide, narrow=None, soft=0.004):
    """A line that may get thinner, 0 to 1."""
    narrow = wide if narrow is None else narrow
    d, t = to_segment(x, y, a, b)
    width = mix(wide, narrow, t)
    return smooth(width + soft, width - soft, d)


def polyline(x, y, points, wide, narrow=None, soft=0.004):
    narrow = wide if narrow is None else narrow
    out = np.zeros_like(x)
    n = len(points) - 1
    for i in range(n):
        out = np.maximum(out, stroke(x, y, points[i], points[i + 1], mix(wide, narrow, i / n), mix(wide, narrow, (i + 1) / n), soft))
    return out


def circle(x, y, radius, width, at=(0, 0), soft=0.004):
    return smooth(width + soft, width - soft, np.abs(np.hypot(x - at[0], y - at[1]) - radius))


def disc(x, y, radius, at=(0, 0), soft=0.004):
    return smooth(radius + soft, radius - soft, np.hypot(x - at[0], y - at[1]))


def on_circle(turn, radius=1.0):
    """From the top, clockwise."""
    return radius * np.sin(turn * TAU), radius * np.cos(turn * TAU)


# ---- files ----------------------------------------------------------------------------------------------------------

def to_bytes(a, tag, dither=True):
    """A little noise instead of steps; nothing stays nothing."""
    a = clamp(a) * 255
    if not dither:
        return np.round(a).astype(np.uint8)
    noise = rng("dither " + tag).random(a.shape) - 0.5
    return np.where((a <= 0.3) | (a >= 254.7), np.round(a), np.clip(np.round(a + noise * 0.9), 0, 255)).astype(np.uint8)


def write(name, image, tile):
    OUT.mkdir(parents=True, exist_ok=True)
    image.save(OUT / f"{name}.png", optimize=True)
    meta = {"texture": {"blur": True, "clamp": not tile}}
    (OUT / f"{name}.png.mcmeta").write_text(json.dumps(meta) + "\n", newline="\n")


def shape(name, alpha, luma=None, tile=False, edge=3, dither=True, filled=False):
    """A shape: brightness and how much it covers. A filled one goes on to its edges, though it is no tile."""
    if not tile and not filled:
        alpha = fade_edges(alpha, edge)
        alpha[[0, -1]] = 0
        alpha[:, [0, -1]] = 0
    a = to_bytes(alpha, name, dither)
    l = np.full_like(a, 255) if luma is None else to_bytes(np.broadcast_to(luma, alpha.shape), name + " luma", dither)
    if not dither:
        l = np.where(a > 0, l, 0)
    write(name, Image.fromarray(np.stack([l, a], -1), "LA"), tile)


def pattern(name, luma, tile=True):
    write(name, Image.fromarray(to_bytes(luma, name), "L"), tile)


def colour(name, rgb, alpha, edge=3, cells=(1, 1)):
    """rgb goes on beside what can be seen, or its edge would be dark."""
    alpha = np.where(cell_border(alpha.shape, cells), 0, alpha)
    a = to_bytes(alpha, name, cells == (1, 1))
    known = alpha > 0.02
    nearest = ndimage.distance_transform_edt(~known, return_distances=False, return_indices=True)
    rgb = rgb[nearest[0], nearest[1]]
    rgb = np.where(a[..., None] > 0, rgb, np.round(rgb * 31) / 31)
    write(name, Image.fromarray(np.concatenate([np.round(clamp(rgb) * 255).astype(np.uint8), a[..., None]], -1), "RGBA"), False)


def cell_border(shape_, cells):
    h, w = shape_
    ch, cw = h // cells[1], w // cells[0]
    y, x = np.arange(h) % ch, np.arange(w) % cw
    return ((y == 0) | (y == ch - 1))[:, None] | ((x == 0) | (x == cw - 1))[None, :]


def sheet(name, cells, columns, edge=3, dither=True):
    """Cells of (alpha, luma), left to right and then down."""
    rows = -(-len(cells) // columns)
    n = cells[0][0].shape[0]
    alpha, luma = np.zeros((rows * n, columns * n)), np.ones((rows * n, columns * n))
    for i, (a, l) in enumerate(cells):
        a = fade_edges(a, edge)
        a[[0, -1]] = 0
        a[:, [0, -1]] = 0
        at = np.s_[i // columns * n:(i // columns + 1) * n, i % columns * n:(i % columns + 1) * n]
        alpha[at], luma[at] = a, l
    shape(name, alpha, luma, dither=dither)


# ---- light ----------------------------------------------------------------------------------------------------------

@texture
def glow_soft():
    x, y = canvas(128)
    r = np.hypot(x, y)
    a = (0.55 * np.exp(-(r * 3.0) ** 2) + 0.45 / (1 + (r * 4.2) ** 2)) * smooth(1, 0.35, r)
    shape("glow_soft", down(a))


@texture
def glow_core():
    x, y = canvas(128)
    r = np.hypot(x, y)
    halo = (0.55 / (1 + (r * 5.5) ** 2) + 0.12 * np.exp(-r * 3)) * smooth(1, 0.3, r)
    shape("glow_core", down(clamp(smooth(0.2, 0.1, r) + halo)))


@texture
def spark_hard():
    x, y = canvas(64)
    r = np.hypot(x, y)
    halo = 0.4 * np.exp(-((r - 0.3) / 0.22)) * smooth(1, 0.45, r)
    shape("spark_hard", down(clamp(np.maximum(smooth(0.36, 0.28, r), np.where(r > 0.3, halo, 1)))))


@texture
def spark_streak():
    x, y = canvas(128)
    t = (y + 0.98) / 1.62
    along = np.where(t < 1, clamp(t) ** 1.7, np.exp(-((t - 1) / 0.055) ** 2))
    width = 0.018 + 0.075 * clamp(t) ** 1.2
    core = np.exp(-(x / width) ** 2)
    halo = 0.28 * np.exp(-np.abs(x) / (width * 2.4)) * smooth(0.6, 0.1, np.abs(x))
    shape("spark_streak", down(clamp((core * 1.15 + halo) * along)))


def spike(across, along, length, thin, thick):
    """A ray of a lens, thinner the farther out."""
    t = clamp(1 - np.abs(along) / length)
    return np.exp(-np.abs(across) / (thin + thick * t ** 3)) * t ** 1.8


@texture
def flare_star():
    x, y = canvas(256)
    r = np.hypot(x, y)
    p, q = (x + y) / np.sqrt(2), (x - y) / np.sqrt(2)
    a = spike(y, x, 0.97, 0.004, 0.022) + spike(x, y, 0.97, 0.004, 0.022)
    a += 0.55 * (spike(p, q, 0.5, 0.004, 0.012) + spike(q, p, 0.5, 0.004, 0.012))
    a += 0.9 * np.exp(-(r / 0.075) ** 2) + 0.3 / (1 + (r * 8) ** 2) * smooth(1, 0.2, r)
    shape("flare_star", down(clamp(a)))


@texture
def flare_anamorphic():
    x, y = canvas(256)
    r = np.hypot(x, y)
    a = spike(y, x, 0.98, 0.005, 0.014) * 1.1 + 0.35 * np.exp(-np.abs(y) / 0.05) * clamp(1 - np.abs(x)) ** 3
    for at, long, strength in ((0.055, 0.6, 0.18), (-0.04, 0.75, 0.14), (0.1, 0.35, 0.08)):
        a += strength * np.exp(-np.abs(y - at) / 0.006) * clamp(1 - np.abs(x) / long) ** 1.6
    a += np.exp(-(r / 0.06) ** 2) + 0.35 / (1 + (np.hypot(x, y * 1.6) * 7) ** 2) * smooth(1, 0.2, r)
    shape("flare_anamorphic", down(clamp(a)))


@texture
def flare_burst():
    """Many thin rays, no two alike."""
    r_ = rng("flare_burst")
    x, y = canvas(256)
    r, angle = np.hypot(x, y), np.arctan2(y, x)
    a = np.zeros_like(x)
    count = 74
    for i in range(count):
        at = (i + r_.uniform(-0.42, 0.42)) / count * TAU
        long = 0.3 + 0.67 * r_.random() ** 2.2
        wide = r_.uniform(0.006, 0.02)
        off = np.abs((angle - at + np.pi) % TAU - np.pi)
        t = clamp(1 - r / long)
        a += r_.uniform(0.25, 1) * np.exp(-(off * np.maximum(r, 0.02) / (wide * (0.25 + t))) ** 2) * t ** 1.3 * (off < 1)
    a = 1 - np.exp(-a * 1.1)
    a += 0.8 * np.exp(-(r / 0.14) ** 2) + 0.25 * np.exp(-r * 6) * smooth(1, 0.4, r)
    shape("flare_burst", down(clamp(a)))


@texture
def bokeh():
    """What a lens makes of a light it is not sharp on: even, a little brighter at its rim."""
    x, y = canvas(128)
    eight = np.max([np.abs(x * np.cos((k + 0.5) * np.pi / 4) + y * np.sin((k + 0.5) * np.pi / 4)) for k in range(4)], 0)
    d = mix(np.hypot(x, y), eight * 1.03, 0.5)
    inside = smooth(0.89, 0.82, d)
    grain = blur(rng("bokeh").standard_normal(x.shape), 9)
    a = inside * (0.5 + 0.1 * smooth(0.0, 0.8, d) + 0.3 * smooth(0.7, 0.82, d) + 0.014 * grain / grain.std())
    shape("bokeh", down(clamp(a)))


@texture
def light_shaft():
    """Falls from the top; the picture is as wide as it gets."""
    x, y = canvas(128)
    t = (1 - y) / 2
    half = mix(0.34, 0.9, t)
    across = x / half
    beams = fbm((4, 512), (1, 5), 4, rng("light_shaft"), 0.6)[1]
    streaks = np.interp(across, np.linspace(-1.4, 1.4, 512), beams / np.abs(beams).max())
    a = np.exp(-(across * 1.45) ** 2) * smooth(1.05, 0.55, np.abs(across)) * (0.72 + 0.5 * streaks)
    a *= smooth(0, 0.1, t) * (1 - t) ** 1.25
    shape("light_shaft", down(clamp(a * 1.25)))


# ---- sparks and ash -------------------------------------------------------------------------------------------------

@texture
def ember():
    """Bits of something burning: hot in the middle, gone out in places."""
    cells = []
    for i in range(4):
        r_ = rng(f"ember {i}")
        x, y = canvas(64)
        lean, long = r_.uniform(0, TAU), r_.uniform(1.1, 1.75)
        u, v = (x * np.cos(lean) - y * np.sin(lean)) * long, x * np.sin(lean) + y * np.cos(lean)
        r, angle = np.hypot(u, v), np.arctan2(v, u)
        edge = 0.44 * (1 + 0.2 * around(angle, 4, r_, 3, 0.55))
        body = smooth(edge + 0.07, edge - 0.07, r)
        crust = norm(fbm(x.shape, 5, 3, r_, 0.5))
        heat = clamp(1.25 - 0.75 * (r / edge) ** 1.6) * mix(1.0, 0.34, smooth(0.42, 0.8, crust))
        halo = 0.34 * np.exp(-np.maximum(r - edge * 0.9, 0) / 0.15) * smooth(1, 0.5, np.hypot(x, y))
        luma, alpha = over(heat, body, 0.8, halo)
        cells.append((down(alpha), down(luma * alpha) / np.maximum(down(alpha), 1e-4)))
    sheet("ember", cells, 2)


# ---- volumes --------------------------------------------------------------------------------------------------------

LIGHT = np.array([-0.45, 0.72, 0.53])


def render(density, thick, shadow, ambient=0.42):
    """A picture of a cloud (y down, x, z away from the eye), lit from the upper left and a little from the front."""
    h, w, d = density.shape
    grid = np.meshgrid(np.arange(h), np.arange(w), np.arange(d), indexing="ij")
    depth = np.zeros_like(density)
    steps, reach = 14, 0.62 * w
    for i in range(steps):
        far = (i + 0.5) / steps * reach
        at = [grid[0] - LIGHT[1] * far, grid[1] + LIGHT[0] * far, grid[2] - LIGHT[2] * far]
        depth += ndimage.map_coordinates(density, at, order=1, mode="constant") * reach / steps
    # light that went around in the cloud reaches deeper
    lit = 0.7 * np.exp(-depth * shadow) + 0.3 * np.exp(-depth * shadow * 0.25)
    # the sky is above
    above = np.cumsum(density, 0)
    sky = np.exp(-above * shadow * 0.35)
    seen = np.exp(-(np.cumsum(density, 2) - density * 0.5) * thick)
    part = seen * density * thick
    total = part.sum(2)
    alpha = 1 - np.exp(-density.sum(2) * thick)
    luma = (part * (lit * (1 - ambient) + sky * ambient)).sum(2) / np.maximum(total, 1e-6)
    return alpha, luma


def cauliflower(shape_, r, balls, spread, size, flat=1.0):
    """How deep one is in a heap of balls, in half pictures, before noise."""
    h, w, d = shape_
    y = 1 - (np.arange(h) + 0.5) / h * 2
    x = (np.arange(w) + 0.5) / w * 2 - 1
    z = ((np.arange(d) + 0.5) / d * 2 - 1) * d / w
    y, x, z = np.meshgrid(y, x, z, indexing="ij")
    inside = np.full(shape_, -9.0)
    for i in range(balls):
        turn, out = r.uniform(0, TAU), spread * np.sqrt(r.random())
        at = np.cos(turn) * out, np.sin(turn) * out * flat, r.uniform(-0.6, 0.6) * spread
        radius = min(size * r.uniform(0.65, 1.1), 0.9 - np.hypot(*at[:2]))
        d_ = radius - np.sqrt((x - at[0]) ** 2 + (y - at[1]) ** 2 + (z - at[2]) ** 2)
        # smooth union
        k = 0.12
        mixed = clamp(0.5 + 0.5 * (d_ - inside) / k)
        inside = mix(inside, d_, mixed) + k * mixed * (1 - mixed)
    return inside


def puff(tag, n, balls, spread, size, rough, soft, thick, flat=1.0):
    r = rng(tag)
    shape_ = (n, n, n * 3 // 4)
    inside = cauliflower(shape_, r, balls, spread, size, flat)
    billow = 1 - np.abs(fbm3(shape_, (5, 5, 4), 4, r, 0.55)) * 2
    detail = fbm3(shape_, (3, 3, 2), 5, r, 0.6)
    inside = inside + rough * (0.6 * billow + 0.7 * detail - 0.35)
    density = smooth(0, soft, inside)
    return render(density * 60 / n, thick, 0.13 * thick / 0.12)


def levels(luma, alpha, low, high):
    """The dark and the bright parts of what can be seen to these."""
    seen = luma[alpha > 0.3]
    a, b = np.percentile(seen, [3, 97])
    return clamp(low + (luma - a) / (b - a) * (high - low))


@texture
def dust_puff():
    """Loose dust, four of them."""
    cells = []
    for i in range(4):
        alpha, luma = puff(f"dust {i + 4}", 128, 12, 0.4, 0.5, 0.42, 0.5, 0.085, 0.85)
        cells.append((clamp(alpha * 1.05), levels(luma, alpha, 0.66, 1.0)))
    sheet("dust_puff", cells, 2, 6)


@texture
def smoke_puff():
    """Thick smoke, four of them, for many that turn."""
    cells = []
    for i in range(4):
        alpha, luma = puff(f"smoke {i}", 128, 16, 0.5, 0.36, 0.26, 0.24, 0.16)
        cells.append((alpha, levels(luma, alpha, 0.42, 1.0)))
    sheet("smoke_puff", cells, 2, 6)


@texture
def dust_ring():
    """Kicked up all around, from above."""
    r = rng("dust_ring")
    n, d = 256, 44
    x, y = canvas(n, 1)
    z = np.linspace(-1, 1, d) * d / n
    out = np.hypot(x, y)
    ring = np.full((n, n, d), -9.0)
    for i in range(110):
        cx, cy = on_circle(r.random(), 0.68 + 0.13 * r.normal())
        ball = r.uniform(0.05, 0.15) - np.sqrt((x[..., None] - cx) ** 2 + (y[..., None] - cy) ** 2 + (z * 1.2) ** 2)
        ring = np.maximum(ring, ball)
    shape_ = (n, n, d)
    billow = 1 - np.abs(fbm3(shape_, (11, 11, 2), 3, r, 0.55)) * 2
    noise = fbm3(shape_, (6, 6, 2), 5, r, 0.65)
    haze = 0.055 * np.exp(-((out - 0.66) / 0.2) ** 2)
    density = smooth(-0.04, 0.2, ring + 0.09 * billow + 0.22 * noise - 0.05) + haze[..., None]
    alpha, luma = render(density * smooth(0.98, 0.8, out)[..., None] * 0.5, 0.15, 0.13)
    shape("dust_ring", alpha * smooth(0.98, 0.86, out), levels(luma, alpha, 0.55, 1.0))


# ---- on the ground --------------------------------------------------------------------------------------------------

@texture
def shock_ring():
    x, y = canvas(256)
    r, angle = np.hypot(x, y), np.arctan2(y, x)
    r_ = rng("shock_ring")
    front = 0.9 + 0.006 * around(angle, 9, r_)
    d = r - front
    a = np.where(d > 0, np.exp(-(d / 0.016) ** 2), 0.72 * np.exp(d / 0.022) + 0.28 * np.exp(d / 0.13))
    a *= 0.88 + 0.12 * around(angle, 7, r_)
    shape("shock_ring", down(clamp(a * smooth(0.1, 0.55, r))))


@texture
def scorch():
    """Soot: thick in the middle, thrown outwards in streaks, with a little ash."""
    r_ = rng("scorch")
    x, y = canvas(256, 2)
    r, angle = np.hypot(x, y), np.arctan2(y, x)
    turn = angle / TAU + 0.5
    # fine around, long outwards
    streaks = wrapped(norm(fbm((512, 1024), (2, 42), 4, r_, 0.6)), turn, clamp(r) * 0.4)
    lumps = norm(fbm(x.shape, 5, 5, r_, 0.6))
    far = 0.78 + 0.14 * around(angle, 5, r_) + 0.75 * (streaks - 0.5) + 0.3 * (lumps - 0.5)
    a = clamp(1.25 * (1 - r / np.maximum(far, 0.05)) + 0.05) ** 0.72
    a = a * (0.68 + 0.5 * lumps) * smooth(1, 0.82, r)
    specks = smooth(0.68, 0.76, norm(fbm(x.shape, 44, 2, r_))) * smooth(0.97, 0.45, r) * 0.7
    a = clamp(np.maximum(a, specks * smooth(0.0, 0.3, streaks)))
    ash = smooth(0.52, 0.8, norm(fbm(x.shape, 26, 4, r_, 0.6))) * smooth(0.55, 0.1, r)
    shape("scorch", down(a, 2), down(0.05 + 0.07 * lumps + 0.26 * ash, 2))


def crack_lines(tag, main, reach, branches):
    """Broken lines from the middle, forking, thinner the farther out."""
    r = rng(tag)
    lines = []

    def grow(at, heading, length, width, depth):
        points = [at]
        steps = max(int(length / 0.055), 2)
        turn = heading
        for i in range(steps):
            turn = heading + r.normal(0, 0.42)
            step = length / steps * r.uniform(0.7, 1.3)
            at = at[0] + np.cos(turn) * step, at[1] + np.sin(turn) * step
            points.append(at)
            if depth < 2 and i > 0 and r.random() < branches:
                side = r.choice([-1, 1]) * r.uniform(0.5, 1.1)
                grow(at, turn + side, length * (1 - i / steps) * r.uniform(0.35, 0.75), width * (1 - i / steps) * 0.7, depth + 1)
        lines.append((points, width))

    for i in range(main):
        heading = (i + r.uniform(-0.3, 0.3)) / main * TAU
        start = 0.05
        grow((np.cos(heading) * start, np.sin(heading) * start), heading, reach * r.uniform(0.6, 1), r.uniform(0.014, 0.026), 0)
    return lines


def draw_cracks(x, y, lines, soft=0.005):
    out = np.zeros_like(x)
    for points, width in lines:
        out = np.maximum(out, polyline(x, y, points, width, 0.0025, soft))
    return out


@texture
def cracks():
    """Broken ground: dark gaps, their edges caught by the light."""
    s = 3
    x, y = canvas(256, s)
    lines = crack_lines("cracks", 9, 0.88, 0.3)
    r_ = rng("cracks ring")
    # the pieces that broke off around the middle
    for radius, parts in ((0.2, 7), (0.42, 9)):
        for i in range(parts):
            if r_.random() < 0.35:
                continue
            a, b = (i + r_.uniform(0, 0.3)) / parts, (i + r_.uniform(0.7, 1.05)) / parts
            points = [on_circle(mix(a, b, t), radius * r_.uniform(0.88, 1.12)) for t in np.linspace(0, 1, 5)]
            lines.append((points, r_.uniform(0.006, 0.012)))
    gap = draw_cracks(x, y, lines)
    gap = np.maximum(gap, smooth(0.075, 0.05, np.hypot(x, y) * (1 + 0.35 * around(np.arctan2(y, x), 7, r_))))
    k = 2 * s
    edge = clamp(np.roll(gap, (k, k), (0, 1)) - gap) * 0.55
    shade = clamp(blur(gap, 4 * s) * 1.3) * 0.5
    luma, alpha = over(0.0, gap * 0.95, *over(1.0, edge, 0.08, shade))
    shape("cracks", down(alpha, s), down(luma * alpha, s) / np.maximum(down(alpha, s), 1e-4))


@texture
def crater():
    """A hollow with a rim of broken ground, lit from the upper left."""
    s = 2
    n = 256
    x, y = canvas(n, s)
    r_ = rng("crater")
    r, angle = np.hypot(x, y), np.arctan2(y, x)
    radius = r / (1 + 0.13 * around(angle, 6, r_) + 0.05 * around(angle, 23, r_))
    bowl = -0.16 * smooth(0.62, 0.05, radius)
    rim = 0.075 * np.exp(-((radius - 0.62) / 0.09) ** 2)
    f1, f2, who = voronoi(n * s, 17, r_)
    lumps = r_.random(17 * 17)[who]
    rubble = (1 - f1) * lumps * 0.05 * np.exp(-((radius - 0.6) / 0.2) ** 2)
    rough = fbm(x.shape, 8, 5, r_, 0.55) * 0.045 * smooth(1, 0.5, radius)
    gap = draw_cracks(x, y, crack_lines("crater lines", 11, 0.9, 0.22)) * smooth(0.25, 0.5, radius)
    height = bowl + rim + rubble + rough - 0.03 * gap
    gy, gx = np.gradient(blur(height, 1.2 * s), 2 / (n * s))
    normal = np.stack([-gx, gy, np.ones_like(gx)], -1)
    normal /= np.linalg.norm(normal, axis=-1, keepdims=True)
    light = np.array([-0.5, 0.55, 0.67])
    luma = clamp(normal @ (light / np.linalg.norm(light)))
    luma = clamp(0.2 + 0.8 * luma ** 1.3 - 0.3 * smooth(0.6, 0.1, radius) - 0.9 * gap)
    alpha = np.maximum(smooth(0.98, 0.62, radius + 0.12 * fbm(x.shape, 12, 3, r_)) * 0.95, gap * 0.9 * smooth(1, 0.8, r))
    shape("crater", down(alpha, s), down(luma * alpha, s) / np.maximum(down(alpha, s), 1e-4))


# ---- water ----------------------------------------------------------------------------------------------------------

def water(field, level, scale, soft=0.06):
    """A sheet of water where the field is above the level: clear in the middle, bright at its rim, with a highlight."""
    inside = smooth(level - soft, level + soft, field)
    thick = clamp((field - level) / (1 - level))
    height = np.sqrt(clamp(thick * 1.6))
    gy, gx = np.gradient(height * scale)
    normal = np.stack([-gx, gy, np.ones_like(gx)], -1)
    normal /= np.linalg.norm(normal, axis=-1, keepdims=True)
    half = np.array([-0.42, 0.52, 0.74])
    shine = clamp(normal @ (half / np.linalg.norm(half))) ** 26
    rim = (1 - normal[..., 2]) ** 1.2
    luma = clamp(0.62 + 0.38 * rim * clamp(0.6 + normal[..., 1]) + shine)
    alpha = inside * clamp(0.34 + 0.6 * rim + shine)
    return alpha, luma


@texture
def drop():
    s = 4
    x, y = canvas(64, s)
    # round ahead, drawn out behind
    t = clamp((0.66 - y) / 1.56)
    width = np.where(t < 0.27, 0.44 * np.sqrt(clamp(1 - ((t - 0.27) / 0.27) ** 2)), 0.44 * clamp(1 - (t - 0.27) / 0.73) ** 1.35)
    q = np.abs(x) / np.maximum(width, 1e-3)
    inside = blur((q < 1).astype(float) * (t > 0) * (t < 1), s * 0.6)
    round_ = np.sqrt(clamp(1 - q ** 2))
    rim = (1 - round_) ** 1.3
    d = np.hypot(x + 0.15, (y - 0.34) * 0.8)
    shine = np.exp(-(d / 0.075) ** 2)
    # light comes in on one side and lands on the other
    lens = np.exp(-(np.hypot(x - 0.09, (y - 0.02) * 0.7) / 0.2) ** 2)
    luma = clamp(0.6 + 0.3 * rim + 0.4 * lens + shine)
    alpha = inside * clamp(0.3 + 0.62 * rim + 0.38 * lens + shine)
    shape("drop", down(alpha), down(luma * alpha) / np.maximum(down(alpha), 1e-4))


@texture
def splash():
    """A crown of water: a thin wall with a thick rim, fingers that grow out of it and fall apart into drops. Sixteen pictures, once."""
    r = rng("splash")
    s, n, frames = 3, 128, 16
    grid, gravity, base, tilt = n * s, 6.6, -0.7, 0.24
    fingers = 15
    turns = (np.arange(fingers) + r.uniform(-0.34, 0.34, fingers)) / fingers * TAU
    speed = r.uniform(3.6, 5.0, fingers)
    breaks = r.uniform(0.3, 0.55, fingers)
    beads = [np.sort(np.append(r.uniform(0.15, 0.85, r.integers(1, 3)), 1.0)) for _ in range(fingers)]
    ring = np.linspace(0, TAU, 2400, endpoint=False)
    rim = 2.75 + 0.35 * around(ring, 5, r, 2) + 0.25 * sum(np.exp(-((ring - t + np.pi) % TAU - np.pi) ** 2 / 0.012) for t in turns)
    clots = clamp(0.5 + 1.1 * around(ring, 30, r, 2))
    loose = 130
    at, start = r.uniform(0, TAU, loose), r.uniform(0.0, 0.16, loose)
    flung, wide, big = r.uniform(1.6, 5.0, loose), r.uniform(0.35, 1.25, loose), r.uniform(0.3, 1.0, loose) ** 2
    y = canvas(n, s)[1]
    x = canvas(n, s)[0]

    def place(turn, up, out, age):
        reach = 0.12 + out * age * (1 - 0.28 * age)
        side, away = np.cos(turn) * reach, np.sin(turn) * reach
        return side, base + up * age - gravity / 2 * age * age + away * tilt, away

    def lay(parts, back):
        """How much water is seen through each spot."""
        mass = np.zeros((grid, grid))
        for (px, py, away), weight in parts:
            keep = (py > base + away * tilt - 0.01) & ((away > 0) == back)
            row, column = ((1 - py) / 2 * grid)[keep], ((px + 1) / 2 * grid)[keep]
            mass += np.histogram2d(row, column, bins=grid, range=((0, grid), (0, grid)), weights=np.broadcast_to(weight, px.shape)[keep])[0]
        return mass

    streaks = fbm((64, 512), (3, 48), 3, r, 0.6)
    streaks = streaks / streaks.std()
    ragged = around(np.arctan2(y - base, x), 11, r, 3)
    bubbles = fbm((grid, grid), (40, 20), 3, r, 0.7) * 2
    cells = []
    for f in range(frames):
        time = 0.07 + 0.95 * (f / (frames - 1)) ** 1.05
        apart = smooth(0.42, 0.72, time)
        parts = [(place(ring, rim, 0.62, time), mix(1, clots * 1.6, apart) * 0.95)]
        for i in range(fingers):
            q = np.linspace(0, 1, 260)
            up, out = mix(np.interp(turns[i], ring, rim), speed[i], q), mix(0.62, 0.62 + 0.22 * (speed[i] - 3.4), q)
            thin = mix(1.0, 0.42, q) + 0.9 * np.exp(-((q - 1) / 0.07) ** 2)
            drops = sum(np.exp(-((q - b) / 0.035) ** 2) for b in beads[i]) * 2.4
            split = smooth(breaks[i] - 0.12, breaks[i] + 0.1, time)
            length = np.hypot(np.gradient(up) * time, np.gradient(out) * time) * grid / 2
            parts.append((place(np.full(260, turns[i]), up, out, time), mix(thin, drops, split) * 0.95 * np.maximum(length, 0.18)))
        age = np.maximum(time - start, 0)
        parts.append((place(at, flung, wide, age), np.where(age > 0, 26 * big, 0)))
        high = np.linspace(0, 1, 90)[:, None]
        wall = place(np.broadcast_to(ring, (90, 2400)), rim * high ** 0.8, 0.62 * high ** 0.6, time)
        holes = streaks[(high * 63).astype(int), (ring / TAU * 511).astype(int)[None]]
        film_ = clamp(1.1 + 0.5 * holes - 2.6 * smooth(0.25, 0.85, time) * (0.35 + high))
        luma, alpha = np.ones((grid, grid)), np.zeros((grid, grid))
        for back in (True, False):
            sheet_ = blur(lay([(wall, film_ * 0.03 * time ** 0.4)], back), 1.1 * s)
            seen = 1 - np.exp(-sheet_ * 2.6)
            luma, alpha = over(0.84 + 0.16 * smooth(0.1, 0.5, seen), seen * (0.42 if back else 0.68), luma, alpha)
            mass = lay(parts, back)
            field = 1 - np.exp(-(0.75 * blur(mass, 0.95 * s) + 0.25 * blur(mass, 1.9 * s)) * 2.1)
            a, l = water(field, 0.3, 13 * s / 2, 0.13)
            luma, alpha = over(l * (0.86 if back else 1), a * (0.7 if back else 1), luma, alpha)
        # where it comes out of the water
        foot = np.hypot(x / (0.2 + 0.62 * time), (y - base) / (tilt * (0.2 + 0.62 * time)))
        foam = np.exp(-((foot - 0.92 - 0.12 * ragged) / 0.24) ** 2) * clamp(0.55 + 0.7 * bubbles)
        luma, alpha = over(1.0, 0.5 * foam * smooth(1.0, 0.25, time), luma, alpha)
        mist = blur(alpha, 5 * s)
        luma, alpha = over(1.0, 0.16 * mist * smooth(0.05, 0.4, time), luma, alpha)
        alpha = clamp(alpha * 1.3) * smooth(1.04, 0.72, time)
        cells.append((down(alpha, s), down(luma * alpha, s) / np.maximum(down(alpha, s), 1e-4)))
    sheet("splash", cells, 4, 4, False)


@texture
def ripples():
    x, y = canvas(256)
    r, angle = np.hypot(x, y), np.arctan2(y, x)
    r_ = rng("ripples")
    r = r * (1 + 0.008 * around(angle, 6, r_))
    wave = np.zeros_like(r)
    for radius, width, strength in ((0.88, 0.022, 1), (0.71, 0.026, 0.7), (0.53, 0.032, 0.42), (0.34, 0.04, 0.2)):
        d = (r - radius) / width
        wave += strength * (np.exp(-d ** 2) - 0.45 * np.exp(-((d + 1.7) / 1.1) ** 2)) * (0.85 + 0.15 * around(angle, 5, r_))
    a = np.where(wave > 0, wave, -wave * 0.8)
    luma = smooth(-0.06, 0.06, wave) * 0.9 + 0.1
    a, luma = clamp(a), luma
    shape("ripples", down(a), down(luma * a) / np.maximum(down(a), 1e-4))


@texture
def bubble():
    """A skin of soap: colours that change with how one looks through it."""
    s = 4
    x, y = canvas(128, s)
    r = np.hypot(x, y) / 0.92
    angle = np.arctan2(y, x)
    r_ = rng("bubble")
    z = np.sqrt(clamp(1 - r ** 2))
    swirl = fbm(x.shape, 3, 4, r_)
    film = 1.6 + 2.2 * (1 - z) + 0.9 * y + 1.1 * swirl
    rgb = np.stack([0.5 + 0.5 * np.cos(TAU * (film * k + p)) for k, p in ((0.8, 0.0), (1.0, 0.36), (1.22, 0.7))], -1)
    rgb = mix(np.array([0.86, 0.95, 1.0]), rgb, 0.62)
    inside = smooth(1.0, 0.975, r)
    rim = clamp(1 - z) ** 2.2
    alpha = inside * (0.07 + 0.72 * rim)
    # a window in it, and the same again upside down through the back
    def pane(cx, cy, radius, wide, high):
        out = np.hypot(x, y)
        off = np.abs((angle - np.arctan2(cy, cx) + np.pi) % TAU - np.pi)
        return smooth(high, high * 0.45, np.abs(out - radius)) * smooth(wide, wide * 0.6, off)
    shine = pane(-0.6, 0.7, 0.7, 0.42, 0.075) * 0.95 + pane(0.6, -0.7, 0.76, 0.28, 0.035) * 0.55
    shine += 0.8 * np.exp(-(np.hypot(x - 0.3, y - 0.52) / 0.05) ** 2)
    shine = clamp(shine) * inside
    rgb = mix(rgb, np.ones(3), shine[..., None])
    alpha = clamp(alpha + shine * (1 - alpha))
    a = down(alpha, s)
    colour("bubble", down(rgb * alpha[..., None], s) / np.maximum(a, 1e-4)[..., None], a)


@texture
def caustics():
    """Light bent by a moving surface: every ray is followed to the ground and counted there."""
    n, k = 256, 6
    r = rng("caustics")
    m = n * k
    u, v = np.meshgrid((np.arange(m) + 0.5) / m, (np.arange(m) + 0.5) / m)
    height = np.zeros((m, m))
    for _ in range(90):
        fx, fy = r.integers(-9, 10), r.integers(-9, 10)
        f = np.hypot(fx, fy)
        if f < 2.5 or f > 9.2:
            continue
        height += np.cos(TAU * (fx * u + fy * v) + r.uniform(0, TAU)) / f ** 1.2
    height /= height.std()
    gy, gx = np.gradient(np.pad(height, 1, mode="wrap"), 1 / m)
    gx, gy = gx[1:-1, 1:-1], gy[1:-1, 1:-1]
    light = np.zeros((n, n))
    for depth, weight in ((0.0019, 0.6), (0.0027, 0.4)):
        px = ((u - gx * depth * 0.42) * n) % n
        py = ((v - gy * depth * 0.42) * n) % n
        light += weight * np.histogram2d(py.ravel(), px.ravel(), bins=n, range=((0, n), (0, n)))[0] / k ** 2
    light = blur(light, 0.8, True) + 0.25 * blur(light, 3, True)
    pattern("caustics", 1 - np.exp(-np.maximum(light - 0.62, 0) * 0.62))


# ---- nature --------------------------------------------------------------------------------------------------------

def flake(tag, spec):
    s, n = 4, 128
    x, y = canvas(n, s)
    r, angle = np.hypot(x, y), np.arctan2(x, y)
    # one arm, six times and mirrored
    a = np.abs((angle + np.pi / 6) % (np.pi / 3) - np.pi / 6)
    u, v = r * np.sin(a), r * np.cos(a)
    out = stroke(u, v, (0, 0), (0, 0.9), 0.021, 0.009)
    for at, long, back in spec["branches"]:
        lean = np.pi / 3
        tip = np.sin(lean) * long, at + np.cos(lean) * long * back
        out = np.maximum(out, stroke(u, v, (0, at), tip, 0.015, 0.006))
        if long > 0.2:
            for share in (0.45, 0.72):
                b = tip[0] * share, mix(at, tip[1], share)
                out = np.maximum(out, stroke(u, v, b, (b[0], b[1] + long * 0.34), 0.009, 0.005))
    plate = np.zeros_like(out)
    six = v
    for radius, fill in spec["plates"]:
        plate = np.maximum(plate, smooth(radius + 0.004, radius - 0.004, six) * fill)
        out = np.maximum(out, smooth(0.013, 0.006, np.abs(six - radius)) * 0.9)
    for at, size in spec.get("tips", ()):
        d = np.maximum(np.abs(u) * 0.87 + np.abs(v - at) * 0.5, np.abs(v - at))
        plate = np.maximum(plate, smooth(size, size - 0.006, d) * 0.55)
        out = np.maximum(out, smooth(0.012, 0.005, np.abs(d - size)) * 0.9)
    a = clamp(np.maximum(out, plate))
    a = clamp(a + 0.22 * blur(a, 5 * s))
    luma = 0.8 + 0.2 * smooth(0.3, 0.9, a)
    return down(a), down(luma)


@texture
def snowflakes():
    sheet("snowflakes", [
        flake("a", {"branches": ((0.26, 0.2, 1), (0.42, 0.3, 1), (0.58, 0.22, 1), (0.72, 0.13, 1)), "plates": ((0.13, 0.35),)}),
        flake("b", {"branches": ((0.44, 0.17, 1), (0.6, 0.26, 1)), "plates": ((0.32, 0.3), (0.17, 0.5)), "tips": ((0.84, 0.075),)}),
        flake("c", {"branches": ((0.2, 0.12, 1), (0.34, 0.17, 1), (0.48, 0.24, 1), (0.62, 0.19, 1), (0.75, 0.1, 1)), "plates": ()}),
        flake("d", {"branches": ((0.5, 0.31, 0.7), (0.7, 0.16, 1)), "plates": ((0.22, 0.42),), "tips": ((0.45, 0.06),)}),
    ], 2, 2)


def leaf(tag, half, veins, bend, serrate, stem=0.2):
    """half is how wide it is on the way from the stem (0) to the tip (1)."""
    s, n = 4, 128
    r = rng(tag)
    x, y = canvas(n, s)
    x = x - bend * (y ** 2 - 0.35)
    low = -0.92 + stem * 2
    t = (y - low) / (0.92 - low)
    width = half(clamp(t))
    side = np.where(x < 0, 0, 1)
    if serrate:
        teeth, deep = serrate
        saw = (t * teeth + np.abs(x) * 1.2 + side * 0.5) % 1
        width = width * (1 - deep * saw)
    q = np.abs(x) / np.maximum(width, 1e-4)
    body = ((q < 1) & (t > 0) & (t < 1)).astype(float)
    # veins leave the rib at an angle and bend towards the tip
    along = t - np.abs(x) * 0.62 + 0.18 * x ** 2
    phase = (along * veins + side * 0.5) % 1
    off = np.minimum(phase, 1 - phase) / veins
    vein = smooth(0.012, 0.004, off) * smooth(1, 0.7, q) * (t < 0.93)
    fine = norm(fbm(x.shape, 26, 2, r))
    rib = smooth(0.016 * (1.3 - clamp(t)) + 0.004, 0.004, np.abs(x)) * (t > -0.4)
    fold = np.where(x < 0, 0.8, 0.62) + 0.1 * np.sin(phase * TAU) * np.where(x < 0, 1, -1)
    luma = fold + 0.08 * (fine - 0.5) - 0.16 * q ** 4 + 0.24 * vein
    luma = mix(luma, 0.97, rib)
    luma = luma * mix(0.82, 1.05, clamp(t))
    stalk = smooth(0.02, 0.012, np.abs(x)) * ((t <= 0.02) & (y > -0.93))
    alpha = np.maximum(body, stalk)
    luma = np.where((body < 0.5) & (stalk > 0), 0.68, luma)
    return down(alpha), down(luma * alpha) / np.maximum(down(alpha), 1e-4)


@texture
def leaves():
    def maple():
        s, n = 4, 128
        r = rng("maple")
        x, y = canvas(n, s)
        at = 0, -0.38
        px, py = x - at[0], y - at[1]
        d, angle = np.hypot(px, py), np.arctan2(px, py)
        lobes = ((0, 1.24, 0.3), (0.95, 1.0, 0.3), (-0.95, 1.0, 0.3), (1.95, 0.56, 0.3), (-1.95, 0.56, 0.3))
        edge = np.full_like(x, 0.2)
        vein = np.zeros_like(x)
        for heading, long, wide in lobes:
            off = np.abs((angle - heading + np.pi) % TAU - np.pi)
            u, v = d * np.sin(off), d * np.cos(off)
            t = clamp(v / long)
            half = wide * long * (np.sin(np.pi * clamp(t * 0.93 + 0.07) ** 1.15) ** 0.9) * (1 - 0.3 * ((t * 4.2) % 1) * (t > 0.3))
            edge = np.maximum(edge, np.where((np.abs(u) < half) & (v > 0) & (v < long) & (off < 1.5), d + 0.01, 0))
            vein = np.maximum(vein, smooth(0.016 * (1.2 - t) + 0.003, 0.003, u) * (v > 0) * (v < long * 0.97))
            ribs = ((v - u * 0.8) / long * 4.2) % 1
            vein = np.maximum(vein, 0.5 * smooth(0.05, 0.015, np.minimum(ribs, 1 - ribs)) * (u < half * 0.8) * (v > 0.12) * (v < long))
        body = (d < edge).astype(float)
        fine = norm(fbm(x.shape, 24, 3, r))
        luma = 0.74 + 0.12 * np.sin(angle * 5) * clamp(d * 1.4) + 0.1 * (fine - 0.5) + 0.24 * vein
        stalk = smooth(0.024, 0.016, np.abs(x - 0.16 * (y - at[1]) ** 2)) * (y < at[1] + 0.02) * (y > -0.93)
        alpha = np.maximum(body, stalk)
        luma = np.where((body < 0.5) & (stalk > 0), 0.66, luma)
        return down(alpha), down(luma * alpha) / np.maximum(down(alpha), 1e-4)

    sheet("leaves", [
        leaf("beech", lambda t: 0.52 * np.sin(np.pi * t ** 0.78) ** 0.82, 8, 0.1, (11, 0.1)),
        maple(),
        leaf("willow", lambda t: 0.27 * np.sin(np.pi * t ** 0.85) ** 0.9, 11, -0.24, None, 0.12),
        leaf("aspen", lambda t: 0.68 * np.sin(np.pi * clamp(t) ** 0.6) ** 0.72, 6, 0.06, (14, 0.07), 0.26),
    ], 2, 2)


@texture
def feather():
    s, n = 4, 128
    r = rng("feather")
    x, y = canvas(n, s)
    bent = x - 0.16 * (y + 0.1) ** 2 + 0.03
    t = (y + 0.62) / 1.54
    side = np.where(bent < 0, 0, 1)
    width = np.where(side == 0, 0.27, 0.37) * np.sin(np.pi * clamp(t * 0.96 + 0.04) ** 0.62) ** 0.75
    # barbs run up and out; where they come apart there is a gap
    lean = t - np.abs(bent) * 1.35
    parts = [r.uniform(0.1, 0.85, 4), r.uniform(0.1, 0.85, 5)]
    split = np.zeros_like(x)
    for i in (0, 1):
        for at in parts[i]:
            gap = smooth(0.022, 0.004, np.abs(lean - at + 0.15 * np.abs(bent))) * smooth(0.25, 0.9, np.abs(bent) / np.maximum(width, 1e-3))
            split = np.where(side == i, np.maximum(split, gap), split)
    ragged = np.interp(lean, np.linspace(-1, 1, 700), blur(r.random(700), 1.1))
    q = np.abs(bent) / np.maximum(width * (0.82 + 0.36 * ragged), 1e-4)
    vane = smooth(1.03, 0.9, q) * ((t > 0) & (t < 1)) * (1 - split)
    barbs = 0.5 + 0.5 * np.sin(lean * 210)
    # down at the root
    fluff = np.zeros_like(x)
    for i in range(34):
        root = r.uniform(-0.7, -0.35)
        way = r.choice([-1, 1])
        tip = way * r.uniform(0.12, 0.34), root + r.uniform(-0.05, 0.26)
        mid = tip[0] * 0.5, root + (tip[1] - root) * 0.15
        fluff = np.maximum(fluff, 0.75 * polyline(bent, y, [(0, root), mid, tip], 0.012, 0.003))
    shaft = smooth(0.02 * (1.15 - clamp(t)) + 0.004, 0.005, np.abs(bent)) * (y > -0.95) * (t < 0.97)
    alpha = np.maximum(np.maximum(vane * (0.86 + 0.14 * barbs), fluff), shaft)
    luma = 0.86 + 0.1 * barbs - 0.16 * smooth(0.5, 0, np.abs(bent) / 0.12) - 0.1 * side
    luma = np.where(shaft > 0.5, 1.0, luma)
    shape("feather", down(alpha), down(luma * alpha) / np.maximum(down(alpha), 1e-4))


@texture
def petals():
    def petal(tag, wide, notch, curl):
        s, n = 4, 128
        r = rng(tag)
        x, y = canvas(n, s)
        x = x + curl * 0.16 * (y + 0.3) ** 2
        t = (y + 0.86) / 1.72
        half = wide * np.sin(np.pi * clamp(t) ** 1.45 * 0.93 + 0.02) ** 0.62 * (t > 0)
        top = 0.97 - notch * np.exp(-(np.abs(x) / 0.13)) - 0.24 * (x / wide) ** 2
        q = np.abs(x) / np.maximum(half, 1e-4)
        body = smooth(1.02, 0.97, q) * smooth(top + 0.01, top - 0.01, t) * (t > 0)
        fan = np.arctan2(x, y + 1.05)
        veins = 0.5 + 0.5 * np.cos(fan * 44 + 0.6 * fbm(x.shape, 4, 2, r))
        luma = mix(0.5, 1.0, smooth(0.0, 0.85, t)) - 0.05 * veins * smooth(0.1, 0.5, t) * smooth(1, 0.6, t)
        # one half of a bent petal is in the shade
        luma = luma - 0.16 * smooth(0.12, -0.2, x * np.sign(curl)) * (0.4 + 0.6 * t) + 0.05 * q ** 3
        return down(body), clamp(down(luma))

    sheet("petals", [petal("p0", 0.6, 0.16, 0.6), petal("p1", 0.5, 0.12, -1.2), petal("p2", 0.66, 0.05, 0.9), petal("p3", 0.38, 0.1, -1.7)], 2, 2)


def polyhedron(n, s, tag, planes, flat, slim, light=(-0.5, 0.62, 0.6)):
    """A convex stone: what is left of space when each plane has cut its side off. Height, facet normals, and cover."""
    r = rng(tag)
    x, y = canvas(n, s)
    front, back = np.full(x.shape, 9.0), np.full(x.shape, -9.0)
    normals = np.zeros((*x.shape, 3))
    tone = np.zeros(x.shape)
    ways = r.normal(size=(planes, 3)) * np.array([1, slim, flat])
    ways /= np.linalg.norm(ways, axis=1, keepdims=True)
    for way in ways:
        far = r.uniform(0.42, 0.74)
        at = (far - way[0] * x - way[1] * y) / (way[2] if abs(way[2]) > 1e-3 else 1e-3)
        if way[2] > 0:
            nearer = at < front
            front = np.where(nearer, at, front)
            normals = np.where(nearer[..., None], way, normals)
            tone = np.where(nearer, r.uniform(-0.05, 0.05), tone)
        else:
            back = np.maximum(back, at)
    cover = (front > back).astype(float)
    light = np.array(light) / np.linalg.norm(light)
    return x, y, front, normals, clamp(normals @ light) + tone, cover


@texture
def debris():
    """Bits of rock, sixteen of them."""
    s, n = 4, 64
    cells = []
    for i in range(16):
        r = rng(f"rock {i}")
        x, y, front, normals, lit, cover = polyhedron(n, s, f"debris {i}", 15 + i % 5, r.uniform(0.7, 1.3), r.uniform(0.75, 1.5))
        cover = cover * (np.hypot(x, y) < 0.95)
        grain = fbm(x.shape, 10, 4, r, 0.65)
        height = np.where(cover > 0, front, 0)
        gy, gx = np.gradient(height + 0.02 * grain)
        step = np.abs(np.gradient(normals[..., 0])[0]) + np.abs(np.gradient(normals[..., 1])[1]) + np.abs(np.gradient(normals[..., 1])[0])
        ridge = clamp(blur(step, 1.6) * 4) * 0.22
        luma = clamp(0.34 + 0.6 * clamp(lit) ** 0.9 + 0.2 * grain + ridge - 0.14 * smooth(0, 6 * s, -(ndimage.distance_transform_edt(cover) - 6 * s)))
        # its underside is dark
        luma = luma * mix(0.72, 1.0, smooth(-0.6, 0.3, y))
        a = down(cover)
        cells.append((a, down(luma * cover) / np.maximum(a, 1e-4)))
    sheet("debris", cells, 4, 2)


@texture
def shards():
    """Splinters of glass or ice."""
    s, n = 4, 128
    cells = []
    outlines = (
        [(-0.1, 0.92), (0.34, 0.2), (0.2, -0.88), (-0.3, -0.3)],
        [(0.05, 0.9), (0.52, -0.42), (-0.12, -0.8), (-0.5, -0.15)],
        [(-0.2, 0.93), (0.16, 0.5), (0.3, -0.6), (0.02, -0.92), (-0.24, -0.2)],
        [(-0.42, 0.62), (0.3, 0.84), (0.56, -0.1), (0.05, -0.86)],
    )
    for i, outline in enumerate(outlines):
        r = rng(f"shard {i}")
        x, y = canvas(n, s)
        m = len(outline)
        inside = np.full(x.shape, 9.0)
        facet = np.zeros(x.shape)
        for k in range(m):
            (ax, ay), (bx, by) = outline[k], outline[(k + 1) % m]
            long = np.hypot(bx - ax, by - ay)
            nx, ny = -(by - ay) / long, (bx - ax) / long
            d = -((x - ax) * nx + (y - ay) * ny)
            nearer = d < inside
            inside = np.where(nearer, d, inside)
            facet = np.where(nearer, clamp(0.5 + 0.5 * (-0.6 * nx + 0.8 * ny)), facet)
        bevel = 0.075
        body = smooth(-0.004, 0.004, inside)
        flat = inside > bevel
        shine = norm(np.sin((x * 0.9 + y * 0.55) * 5.5 + r.uniform(0, TAU)))
        streaks = smooth(0.72, 0.8, shine) * 0.35 + smooth(0.45, 0.5, shine) * 0.1
        alpha = np.where(flat, 0.26 + streaks + 0.14 * smooth(-0.6, 0.9, y), 0.38 + 0.5 * facet)
        line = smooth(0.012, 0.003, np.abs(inside - bevel)) * 0.7 + smooth(0.02, 0.004, np.abs(inside - 0.006)) * 0.9
        alpha = clamp(np.maximum(alpha, line)) * body
        luma = np.where(flat, 0.78 + 0.22 * shine, 0.55 + 0.45 * facet)
        luma = clamp(np.maximum(luma, line))
        a = down(alpha)
        cells.append((a, down(luma * alpha) / np.maximum(a, 1e-4)))
    sheet("shards", cells, 2, 2)


# ---- magic --------------------------------------------------------------------------------------------------------

def glyph(r, kind=None):
    """A letter nobody can read: a stave, what hangs on it, a mark. Lines in -1..1 by -1..1.4."""
    kind = r.integers(0, 7) if kind is None else kind
    lines, dots = [], []
    if kind not in (4, 5):
        lines.append([(0, -1.2), (0, 1.2)])
    if kind == 0:
        side = r.choice([-1, 1])
        a = r.uniform(0.2, 0.9)
        lines += [[(0, 1.1), (side * 0.75, a - 0.1), (0, a - 0.75)], [(0, -0.35), (-side * 0.6, -0.95)]]
    elif kind == 1:
        h = r.uniform(0.3, 0.9)
        lines += [[(-0.72, h - 0.45), (0, h + 0.25), (0.72, h - 0.45)], [(-0.5, -0.9), (0.5, -0.45)]]
        dots.append((r.choice([-0.55, 0.55]), 1.0))
    elif kind == 2:
        side = r.choice([-1, 1])
        lines += [[(0, 1.15), (side * 0.8, 0.65)], [(0, 0.55), (side * 0.8, 0.05)], [(0, -1.1), (-side * 0.62, -0.5)]]
    elif kind == 3:
        h = r.uniform(0.3, 0.6)
        lines += [[(0, h + 0.55), (0.5, h), (0, h - 0.55), (-0.5, h), (0, h + 0.55)], [(-0.55, -0.95), (0, -0.6), (0.55, -0.95)]]
        if r.random() < 0.5:
            dots.append((0, -1.35))
    elif kind == 5:
        h = r.uniform(-0.2, 0.7)
        lines += [[(-0.45, -1.2), (-0.45, 1.2)], [(0.5, -1.2), (0.5, 1.2)], [(-0.45, h), (0.5, h - r.choice([-0.55, 0.55]))]]
        dots.append((0.02, h - 0.95))
    elif kind == 6:
        lines += [[(-0.65, 1.2), (0, 0.45), (0.65, 1.2)], [(0, -0.3), (r.choice([-0.6, 0.6]), -0.85)]]
        dots.append((0, 1.15))
    else:
        lines += [[(-0.6, 1.15), (0.6, 0.1), (-0.6, -1.15)], [(0.62, 1.15), (0.1, 0.62)], [(0.62, -1.15), (-0.05, -0.55)]]
        dots.append((-0.62, 0.0))
    if r.random() < 0.4 and kind != 3:
        lines.append([(-0.45, 1.3), (0.45, 1.3)])
    return lines, dots


def draw_glyph(x, y, what, wide, soft=0.02):
    lines, dots = what
    out = np.zeros_like(x)
    for points in lines:
        for i in range(len(points) - 1):
            out = np.maximum(out, stroke(x, y, points[i], points[i + 1], wide, wide * 0.62, soft))
    for at in dots:
        out = np.maximum(out, disc(x, y, wide * 1.7, at, soft))
    return out


def letters(x, y, radius, high, count, tag, gaps=()):
    """Letters around a circle, their feet inwards."""
    r = rng(tag)
    out = np.zeros_like(x)
    for i in range(count):
        what = glyph(r)
        if i in gaps:
            continue
        turn = (i + 0.5) / count * TAU
        c, s = np.cos(turn), np.sin(turn)
        u, v = x * c - y * s, x * s + y * c - radius
        near = np.hypot(u, v) < high * 2.2
        if not near.any():
            continue
        out[near] = np.maximum(out[near], draw_glyph(u[near] / high, v[near] / high, what, 0.13, 0.05))
    return out


def polygon(x, y, radius, count, step, width, turn=0.0, narrow=None):
    """Its corners joined, each to the one that many further."""
    out = np.zeros_like(x)
    for i in range(count):
        a, b = on_circle(i / count + turn, radius), on_circle((i + step) / count + turn, radius)
        out = np.maximum(out, stroke(x, y, a, b, width, narrow))
    return out


def ticks(x, y, inner, outer, count, width, every=0, longer=0.0):
    r, turn = np.hypot(x, y), (np.arctan2(x, y) / TAU) % 1
    i = np.round(turn * count)
    off = np.abs(turn * count - i) / count * TAU * r
    inside = inner - (np.where(i % every == 0, longer, 0) if every else 0)
    return smooth(width + 0.003, width - 0.003, off) * smooth(inside - 0.004, inside, r) * smooth(outer + 0.004, outer, r)


def ink(name, lines, s, edge=3):
    n = lines.shape[0] // s
    a = glowing(lines, (1.6 * s * n / 256, 0.4), (6 * s * n / 256, 0.26))
    x, y = canvas(n, s)
    shape(name, down(a * smooth(1.0, 0.965, np.hypot(x, y)), s), edge=edge)


@texture
def circle_arcane():
    """A star of seven in a ring of letters."""
    s = 3
    x, y = canvas(512, s)
    a = circle(x, y, 0.93, 0.0075)
    a = np.maximum(a, circle(x, y, 0.905, 0.0025))
    a = np.maximum(a, letters(x, y, 0.82, 0.042, 28, "arcane outer"))
    a = np.maximum(a, circle(x, y, 0.735, 0.0045))
    a = np.maximum(a, ticks(x, y, 0.7, 0.725, 72, 0.0022, 6, 0.018))
    star = np.maximum(polygon(x, y, 0.68, 7, 3, 0.0058), 0.75 * polygon(x, y, 0.655, 7, 2, 0.0024))
    for i in range(7):
        at = on_circle(i / 7, 0.68)
        star = star * (1 - disc(x, y, 0.078, at))
        star = np.maximum(star, circle(x, y, 0.078, 0.0045, at))
        star = np.maximum(star, circle(x, y, 0.05, 0.002, at))
        u, v = (x - at[0]) / 0.024, (y - at[1]) / 0.024
        near = np.hypot(u, v) < 2.5
        star[near] = np.maximum(star[near], draw_glyph(u[near], v[near], glyph(rng(f"arcane star {i}")), 0.16, 0.06))
    # the ring passes behind the small ones
    for i in range(7):
        a = a * (1 - disc(x, y, 0.078, on_circle(i / 7, 0.68)))
    star = star * (1 - disc(x, y, 0.31))
    a = np.maximum(a, star)
    a = a * (1 - disc(x, y, 0.31))
    a = np.maximum(a, circle(x, y, 0.31, 0.005))
    a = np.maximum(a, circle(x, y, 0.2, 0.0025))
    a = np.maximum(a, letters(x, y, 0.255, 0.026, 12, "arcane inner"))
    turn = (np.arctan2(x, y) / TAU * 8) % 1
    r = np.hypot(x, y)
    petal = np.abs(turn - 0.5) * 2
    a = np.maximum(a, smooth(0.006, 0.002, np.abs(r - mix(0.17, 0.06, petal ** 0.7))))
    a = np.maximum(a, disc(x, y, 0.022))
    ink("circle_arcane", a, s)


@texture
def circle_celestial():
    """A sun, the moon in all its shapes, and the ways of the planets."""
    s = 3
    x, y = canvas(512, s)
    r = np.hypot(x, y)
    a = np.maximum(circle(x, y, 0.94, 0.004), circle(x, y, 0.79, 0.004))
    a = np.maximum(a, ticks(x, y, 0.905, 0.935, 120, 0.0018, 10, 0.03))
    moons = 12
    for i in range(moons):
        at = on_circle(i / moons, 0.848)
        c, s_ = np.cos(i / moons * TAU), np.sin(i / moons * TAU)
        u = ((x - at[0]) * c - (y - at[1]) * s_) / 0.038
        v = ((x - at[0]) * s_ + (y - at[1]) * c) / 0.038
        near = np.hypot(u, v) < 1.4
        u, v = u[near], v[near]
        phase = np.cos(i / moons * TAU)
        side = 1 if i <= moons // 2 else -1
        lit = (u * side > -phase * np.sqrt(clamp(1 - v * v))) if i % (moons // 2) else np.full(u.shape, i != 0)
        full = smooth(1.05, 0.95, np.hypot(u, v))
        rim = smooth(0.14, 0.06, np.abs(np.hypot(u, v) - 0.95))
        a[near] = np.maximum(a[near], np.maximum(full * lit * 0.95, rim))
    # rays, long and short, straight and in waves
    turn = (np.arctan2(x, y) / TAU) % 1
    for count, inner, outer, wide, wave in ((12, 0.27, 0.56, 0.036, 0), (12, 0.27, 0.45, 0.03, 0.018)):
        shift = 0.5 / count if wave else 0
        t = clamp((r - inner) / (outer - inner))
        off = ((turn + shift) * count + 0.5) % 1 - 0.5
        off = off / count * TAU * r + wave * np.sin(t * np.pi * 2.2) * t
        half = wide * (1 - t)
        ray = smooth(0.004, 0.001, np.abs(np.abs(off) - half)) * (r > inner) * (r < outer) * (half > 0.001)
        a = np.maximum(a, ray)
        if not wave:
            a = np.maximum(a, 0.55 * (off < 0) * (np.abs(off) < half) * (r > inner) * (r < outer))
    a = np.maximum(a, np.maximum(circle(x, y, 0.27, 0.0055), circle(x, y, 0.235, 0.0022)))
    a = np.maximum(a, polygon(x, y, 0.235, 7, 3, 0.0028))
    a = np.maximum(a, disc(x, y, 0.03))
    for i, (radius, at) in enumerate(((0.6, 0.08), (0.665, 0.41), (0.73, 0.77))):
        way = circle(x, y, radius, 0.0022)
        dash = smooth(0.32, 0.38, np.abs(((turn * (40 + 8 * i)) % 1) - 0.5)) if i == 1 else 0
        a = np.maximum(a, way * (1 - dash))
        spot = on_circle(at, radius)
        a = a * (1 - disc(x, y, 0.034, spot))
        a = np.maximum(a, np.maximum(circle(x, y, 0.027, 0.004, spot), disc(x, y, 0.012, spot)))
    for i, (at, radius, size) in enumerate(((0.21, 0.63, 0.03), (0.55, 0.635, 0.036), (0.9, 0.66, 0.028), (0.66, 0.7, 0.018), (0.33, 0.7, 0.016))):
        cx, cy = on_circle(at, radius)
        u, v = np.abs(x - cx) / size, np.abs(y - cy) / size
        a = np.maximum(a, smooth(1.05, 0.9, u ** 0.5 + v ** 0.5))
    ink("circle_celestial", a, s)


@texture
def circle_seal():
    """Squares turned against each other, woven, around a flower of circles."""
    s = 3
    x, y = canvas(512, s)
    r, turn = np.hypot(x, y), (np.arctan2(x, y) / TAU) % 1
    a = np.maximum(circle(x, y, 0.925, 0.012), circle(x, y, 0.89, 0.0025))
    # gaps and studs in the heavy ring
    for i in range(8):
        at = on_circle((i + 0.5) / 8, 0.925)
        a = a * (1 - disc(x, y, 0.05, at))
        u = np.abs(x - at[0]) + np.abs(y - at[1])
        a = np.maximum(a, smooth(0.0045, 0.0015, np.abs(u - 0.038)))
        a = np.maximum(a, smooth(0.016, 0.012, u))
    lines = []
    for k in range(3):
        for i in range(4):
            p, q = on_circle(i / 4 + k / 12, 0.87), on_circle((i + 1) / 4 + k / 12, 0.87)
            lines.append((p, q, k))
    weave = np.zeros_like(x)
    for order in range(2):
        for i, (p, q, k) in enumerate(lines):
            d, t = to_segment(x, y, p, q)
            # over and under by turns
            up = (np.floor(t * 7 + 0.5 * k).astype(int) + i) % 2 == order
            band = smooth(0.0145, 0.012, d)
            edges = smooth(0.0035, 0.001, np.abs(d - 0.0095))
            weave = np.where(up & (band > 0), np.maximum(weave * (1 - band), edges), np.maximum(weave, 0))
    a = np.maximum(a, weave)
    a = np.maximum(a, np.maximum(circle(x, y, 0.585, 0.004), circle(x, y, 0.47, 0.004)))
    a = np.maximum(a, letters(x, y, 0.527, 0.034, 20, "seal letters"))
    flower = np.zeros_like(x)
    ring = 0.225
    for i in range(6):
        flower = np.maximum(flower, circle(x, y, ring, 0.0032, on_circle(i / 6, ring)))
        flower = np.maximum(flower, circle(x, y, ring, 0.0018, on_circle(i / 6 + 1 / 12, ring * np.sqrt(3))))
    flower = np.maximum(flower, circle(x, y, ring, 0.0032))
    a = np.maximum(a, flower * smooth(0.452, 0.446, r))
    a = np.maximum(a, circle(x, y, 0.452, 0.0022))
    a = np.maximum(a, disc(x, y, 0.02))
    a = np.maximum(a, ticks(x, y, 0.6, 0.622, 60, 0.002))
    ink("circle_seal", a, s)


@texture
def runes():
    s, n = 4, 64
    cells = []
    seen = set()
    r = rng("runes")
    while len(cells) < 16:
        what = glyph(r, len(cells) % 7)
        kind = str([[tuple(np.round(p, 1)) for p in line] for line in what[0]]) + str(len(what[1]))
        if kind in seen:
            continue
        seen.add(kind)
        x, y = canvas(n, s)
        a = draw_glyph(x / 0.5, (y + 0.02) / 0.5, what, 0.115, 0.03)
        a = glowing(a, (1.8 * s, 0.42), (5 * s, 0.24)) * smooth(1, 0.8, np.maximum(np.abs(x), np.abs(y)))
        cells.append((down(a), np.ones((n, n))))
    sheet("runes", cells, 4)


@texture
def slash():
    """The way of a blade, clockwise: sharp outside, torn inside, thin at both ends."""
    s = 3
    x, y = canvas(256, s)
    r_ = rng("slash")
    from_, to, outer = -1.95, 1.75, 0.93
    t = (np.arctan2(x, y) - from_) / (to - from_)
    there = (t > 0) & (t < 1)
    t = clamp(t)
    r = np.hypot(x, y)
    inwards = outer - r
    thick = 0.56 * np.sin(np.pi * t ** 1.35) ** 1.25
    streaks = wrapped(norm(fbm((512, 512), (26, 2), 4, r_, 0.62)), t * 0.55, clamp(inwards) * 1.7)
    body = clamp(1 - inwards / np.maximum(thick, 1e-4)) * (inwards > 0)
    body = body ** 1.35 * (0.35 + 0.9 * smooth(0.36, 0.72, streaks)) * smooth(0, 0.35, t)
    edge = np.where(inwards >= 0, np.exp(-inwards / 0.022), 0.4 * np.exp(inwards / 0.016)) * np.sin(np.pi * t) ** 0.6 * clamp(t * 1.5) ** 0.7
    shape("slash", down(clamp(body * 0.9 + edge) * there, s))


@texture
def swirl():
    """Arms that wind into the middle."""
    s = 2
    x, y = canvas(256, s)
    r_ = rng("swirl")
    r, turn = np.hypot(x, y), np.arctan2(y, x) / TAU
    wind = turn + 0.42 * np.log(np.maximum(r, 0.01))
    fine = wrapped(norm(fbm((512, 1024), (3, 9), 5, r_, 0.58)), wind, -np.log(np.maximum(r, 0.01)) * 0.32)
    big = 0.5 + 0.5 * np.cos(wind * 3 * TAU)
    a = clamp(smooth(0.36, 0.78, fine) * (0.45 + 0.75 * big) + 0.25 * big * smooth(0.3, 0.7, fine))
    a = a * smooth(0.97, 0.5, r) * smooth(0.02, 0.2, r) + 0.75 * np.exp(-(r / 0.1) ** 2)
    shape("swirl", down(clamp(a), s))


# ---- trails: from the oldest point (left) to the newest, across it top to bottom ---------------------------------

@texture
def trail_soft():
    x, y = canvas(64)
    band("trail_soft", down(np.exp(-(y / 0.36) ** 2) * smooth(1, 0.55, np.abs(y))))


def band(name, alpha, luma=None, ends=False):
    """A trail: nothing at its two sides; its ends go on in the next picture unless it has some of its own."""
    alpha[[0, -1]] = 0
    if ends:
        alpha[:, 0] = 0
    a = to_bytes(alpha, name)
    l = np.full_like(a, 255) if luma is None else to_bytes(luma, name + " luma")
    write(name, Image.fromarray(np.stack([l, a], -1), "LA"), not ends)


@texture
def trail_streaks():
    r = rng("trail_streaks")
    n, h, s = 256, 64, 3
    x, y = canvas(n, s, h)
    u = (x + 1) / 2
    a = np.zeros_like(x)
    for i in range(46):
        at = np.clip(r.normal(0, 0.36), -0.86, 0.86)
        start, long = r.random(), r.uniform(0.18, 0.75)
        t = ((u - start) % 1) / long
        wide = r.uniform(0.012, 0.05)
        line = np.exp(-((y - at - 0.03 * np.sin(TAU * (u + start))) / wide) ** 2)
        a += line * (t < 1) * np.sin(np.pi * clamp(t)) ** 0.8 * r.uniform(0.2, 0.9)
    a = 1 - np.exp(-a * 1.15)
    a = a * smooth(1, 0.6, np.abs(y)) + 0.22 * np.exp(-(y / 0.34) ** 2)
    band("trail_streaks", down(clamp(a), s))


@texture
def trail_electric():
    r = rng("trail_electric")
    n, h, s = 256, 64, 3
    x, y = canvas(n, s, h)
    u = (x + 1) / 2

    def bolt(amount, count, phase):
        """Corners that close after one picture."""
        at = np.arange(count) / count + r.uniform(-0.3, 0.3, count) / count
        value = r.uniform(-1, 1, count) * amount
        return np.interp((u + phase) % 1, at, value, period=1)

    path = bolt(0.34, 9, 0) + bolt(0.13, 27, 0)
    slope = np.abs(np.gradient(path, axis=1)) * n * s / 2 / (h * s / 2) * 4
    d = np.abs(y - path) / np.sqrt(1 + np.minimum(slope, 9) ** 2 * 0.06)
    a = np.exp(-(d / 0.045) ** 2) * 1.1 + 0.34 * np.exp(-d / 0.12)
    for _ in range(3):
        other = path * 0.55 + bolt(0.42, 8, r.random()) + bolt(0.12, 25, 0)
        d = np.abs(y - other)
        there = clamp(np.interp(u % 1, np.arange(6) / 6, r.uniform(-0.5, 1, 6), period=1))
        a += there * (0.65 * np.exp(-(d / 0.028) ** 2) + 0.16 * np.exp(-d / 0.08))
    band("trail_electric", down(clamp(a) * smooth(1, 0.72, np.abs(y)), s))


@texture
def trail_torn():
    """A strip whose end comes apart in tatters."""
    r = rng("trail_torn")
    n, h, s = 256, 64, 3
    x, y = canvas(n, s, h)
    u = (1 - x) / 2
    threads = norm(fbm((h * s, n * s), (9, 3), 4, r, 0.6))
    lanes = np.interp(y, np.linspace(-1, 1, 160), norm(blur(r.random(160), 1.6)))
    solid = 0.42 + 0.55 * lanes + 0.35 * (threads - 0.5)
    a = smooth(solid + 0.07, solid - 0.02, u)
    side = 0.8 + 0.1 * (norm(fbm((h * s, n * s), (1, 14), 3, r)) - 0.5) * 2 - 0.22 * smooth(0.3, 1, u)
    a = a * smooth(side + 0.05, side - 0.03, np.abs(y))
    luma = 0.72 + 0.28 * smooth(0.35, 0.65, threads)
    a = a * (0.78 + 0.22 * smooth(0.2, 0.6, threads)) * smooth(1.0, 0.85, u)
    band("trail_torn", down(a, s), down(luma, s), True)


@texture
def beam_core():
    r = rng("beam_core")
    n, h, s = 128, 64, 3
    x, y = canvas(n, s, h)
    wobble = fbm((h * s, n * s), (2, 3), 3, r) * 0.06
    d = np.abs(y + wobble * smooth(0.06, 0.4, np.abs(y)))
    halo = norm(fbm((h * s, n * s), (5, 4), 3, r))
    a = np.exp(-(d / 0.13) ** 2) * 1.1 + (0.36 + 0.3 * (halo - 0.5)) * np.exp(-d / 0.24)
    band("beam_core", down(clamp(a * smooth(1, 0.62, np.abs(y))), s))


# ---- patterns: they tile -----------------------------------------------------------------------------------------

@texture
def noise_value():
    pattern("noise_value", norm(fbm((256, 256), 4, 6, rng("noise_value"), 0.55)))


@texture
def noise_cells():
    r = rng("noise_cells")
    f1, _, _ = voronoi(256, 7, r)
    g1, _, _ = voronoi(256, 15, r)
    pattern("noise_cells", clamp(1.05 - norm(f1) * 0.95 - 0.18 * norm(g1)))


@texture
def noise_cracks():
    """Dry ground: gaps between plates, wide ones and thin ones."""
    r = rng("noise_cracks")
    n, k = 256, 2
    m = n * k
    bend = fbm((m, m), 5, 4, r) * 0.055, fbm((m, m), 5, 4, r) * 0.055
    u, v = np.meshgrid((np.arange(m) + 0.5) / m, (np.arange(m) + 0.5) / m)
    out = np.zeros((m, m))
    for cells, wide, strength in ((5, 0.05, 1), (11, 0.045, 0.55)):
        f1, f2, _ = voronoi(m, cells, r)
        gap = wrapped(f2 - f1, u + bend[0], v + bend[1])
        width = wide * (0.6 + 0.8 * norm(fbm((m, m), 6, 2, r)))
        out = np.maximum(out, strength * smooth(width, width * 0.25, gap))
    pattern("noise_cracks", down(out, k))


@texture
def noise_wisps():
    """Threads of smoke: a noise pushed along another one, again and again."""
    r = rng("noise_wisps")
    n = 512
    u, v = np.meshgrid((np.arange(n) + 0.5) / n, (np.arange(n) + 0.5) / n)
    flow = fbm((n, n), 3, 2, r, 0.4)
    gy, gx = np.gradient(np.pad(flow, 1, mode="wrap"), 1 / n)
    gx, gy = gx[1:-1, 1:-1], gy[1:-1, 1:-1]
    base = ridged((n, n), (4, 4), 3, r, 0.45)
    p, q = u, v
    for _ in range(16):
        p, q = p + wrapped(gy, p, q) * 0.0022, q - wrapped(gx, p, q) * 0.0022
    a = norm(wrapped(base, p, q))
    cover = norm(fbm((n, n), 3, 3, r))
    pattern("noise_wisps", down(blur(clamp(smooth(0.35, 1.0, a) ** 1.4 * (0.35 + cover)), 1.2, True), 2))


@texture
def scanlines():
    """Lines of a projection, none quite like the next, and one brighter bar that passes."""
    r = rng("scanlines")
    n, lines = 128, 32
    y = (np.arange(n * 4) + 0.5) / (n * 4)
    strength = r.uniform(0.62, 1, lines)[(y * lines).astype(int)]
    a = strength * smooth(0.0, 0.3, 0.5 - np.abs((y * lines) % 1 - 0.5)) ** 1.2
    bar = np.exp(-((np.abs((y - 0.3 + 0.5) % 1 - 0.5)) / 0.05) ** 2)
    a = clamp(0.16 + 0.62 * a + 0.35 * bar * (0.4 + 0.6 * a))
    pattern("scanlines", a.reshape(n, 4).mean(1)[:, None].repeat(n, 1))


@texture
def hexagons():
    """Eight rows of seven, a little squashed to close."""
    r = rng("hexagons")
    s, n, columns, rows = 4, 256, 7, 8
    m = n * s
    u, v = np.meshgrid((np.arange(m) + 0.5) / m * columns, (np.arange(m) + 0.5) / m * rows * np.sqrt(3) / 2)
    best = np.full((m, m), np.inf)
    second = np.full((m, m), np.inf)
    who = np.zeros((m, m), int)
    row = np.floor(v / (np.sqrt(3) / 2)).astype(int)
    for dy in range(-1, 3):
        j = row + dy
        shift = np.where(j % 2 == 0, 0.0, 0.5)
        near = np.floor(u - shift).astype(int)
        for dx in range(0, 2):
            i = near + dx
            d = np.hypot(u - i - shift, v - j * np.sqrt(3) / 2)
            closer = d < best
            second = np.where(closer, best, np.minimum(second, d))
            who = np.where(closer, (j % rows) * columns + i % columns, who)
            best = np.minimum(best, d)
    gap = (second - best) / 2
    line = smooth(0.05, 0.028, gap)
    glow = 0.42 * np.exp(-gap / 0.085)
    fill = 0.05 + 0.2 * r.random(columns * rows)[who] ** 2
    pattern("hexagons", down(clamp(np.maximum(line, glow + fill))))


@texture
def glitch():
    """Blocks of a broken signal, sixteen pictures."""
    r = rng("glitch")
    n, cells = 64, []
    for i in range(16):
        a, l = np.zeros((n, n)), np.ones((n, n))
        for _ in range(r.integers(9, 17)):
            long = r.random() < 0.6
            w = int(r.integers(8, 40) if long else r.integers(2, 10)) // 2 * 2
            h = int(r.integers(1, 3) if long else r.integers(2, 10)) * (2 if long else 1)
            cx, cy = np.clip(r.normal(32, 13), 4, 60), np.clip(r.normal(32, 14), 4, 60)
            x0, y0 = int(np.clip(cx - w / 2, 2, 62)) // 2 * 2, int(np.clip(cy - h / 2, 2, 62)) // 2 * 2
            x1, y1 = min(x0 + w, 62), min(y0 + h, 62)
            strength = r.choice([0.25, 0.5, 0.75, 1.0], p=[0.3, 0.3, 0.2, 0.2])
            block = np.full((y1 - y0, x1 - x0), strength)
            if r.random() < 0.35:
                block[::2] *= 0.3
            elif r.random() < 0.3:
                block[:, (np.arange(x1 - x0) // 2) % 2 == 0] *= 0.25
            a[y0:y1, x0:x1] = np.maximum(a[y0:y1, x0:x1], block)
        cells.append((a, l))
    sheet("glitch", cells, 4, 1)


@texture
def mask_round():
    x, y = canvas(64)
    pattern("mask_round", down(smooth(1.0, 0.25, np.hypot(x, y))), False)


@texture
def mask_box():
    """A square whose sides fade."""
    x, y = canvas(64)
    pattern("mask_box", down(smooth(1.0, 0.6, np.abs(x)) * smooth(1.0, 0.6, np.abs(y))), False)


@texture
def mask_up():
    """All of it at the bottom, nothing at the top."""
    x, y = canvas(64)
    pattern("mask_up", down(smooth(0.97, -0.9, y)), False)


# ---- films of the simulation --------------------------------------------------------------------------------------

def film(name, box=(0, 0, 1, 1), columns=8, size=128):
    """Its pictures, colour times alpha, made smaller; box is what is taken of each. None if there is no such film."""
    path = FILMS / f"{name}.png"
    if not path.exists():
        print(f"  no film of {name}: run the scenario vfx_looks_bake, what is there stays")
        return None
    image = np.asarray(Image.open(path).convert("RGBA")).astype(np.float32) / 255
    image[..., :3] *= image[..., 3:]
    big = image.shape[1] // columns
    pad = big // 4
    taken = [pad + v * big for v in box]
    pictures = []
    for at in range(image.shape[0] // big * columns):
        y, x = at // columns * big, at % columns * big
        picture = np.pad(image[y:y + big, x:x + big], ((pad, pad), (pad, pad), (0, 0)))
        small = [Image.fromarray(picture[..., c]).resize((size, size), Image.Resampling.BICUBIC, taken) for c in range(4)]
        pictures.append(clamp(np.stack([np.asarray(c) for c in small], -1).astype(float)))
    return pictures


def loop(pictures, length):
    """The pictures after the last ones are blended into the first ones."""
    extra = len(pictures) - length
    return [mix(pictures[i], pictures[i + length], smooth(1, 0, (i + 0.5) / extra)) if i < extra else pictures[i] for i in range(length)]


def soft_sides(picture, pixels, above=0):
    """@param above: how many at the top, where more of it goes on"""
    faded = fade_edges(np.ones(picture.shape[:2]), pixels)
    if above:
        faded = faded * smooth(0, above, np.arange(len(faded)))[:, None]
    return picture * faded[..., None]


def heat_of(picture):
    """How far on the way from red to white: the colour is up to the material."""
    alpha = picture[..., 3]
    rgb = picture[..., :3] / np.maximum(alpha, 1e-4)[..., None]
    heat = clamp(rgb[..., 1] * 1.02 - 0.06)
    known = alpha > 0.03
    if known.any():
        nearest = ndimage.distance_transform_edt(~known, return_distances=False, return_indices=True)
        heat = heat[nearest[0], nearest[1]]
    return alpha, heat


@texture
def flame():
    """A lick of flame that comes off and goes out, once."""
    pictures = film("flame", (0.17, -0.02, 0.83, 1.03))
    if pictures:
        cells = []
        for i, picture in enumerate(pictures):
            share = i / len(pictures)
            cells.append(heat_of(soft_sides(picture, 4, 18) * smooth(0, 0.07, share + 0.012) * smooth(1, 0.85, share)))
        sheet("flame", cells, 8, dither=False)


@texture
def fire():
    """A fire that goes on for ever."""
    pictures = film("fire", (0.2, -0.02, 0.8, 1.02))
    if pictures:
        sheet("fire", [heat_of(soft_sides(p, 4, 18)) for p in loop(pictures, 64)], 8, dither=False)


@texture
def smoke():
    """A puff that swells and goes, once."""
    pictures = film("smoke")
    if pictures:
        cells = []
        for i, picture in enumerate(pictures):
            share = i / len(pictures)
            picture = soft_sides(picture, 8)
            alpha = picture[..., 3]
            luma = picture[..., 0] / np.maximum(alpha, 1e-4)
            cells.append((alpha * smooth(0, 0.05, share + 0.015) * smooth(1, 0.55, share), clamp((luma - 0.5) * 1.75 + 0.42)))
        sheet("smoke", cells, 8, dither=False)


@texture
def explosion():
    """Fire that turns to smoke, once."""
    pictures = film("explosion", (0.06, -0.06, 0.98, 0.86))
    if not pictures:
        return
    r = rng("explosion")
    n = pictures[0].shape[0]
    rows, columns = np.meshgrid(np.arange(n), np.arange(n), indexing="ij")
    push = [fbm((n, n), 5, 4, r, 0.6) for _ in range(2)]
    push = [p / p.std() for p in push]
    lumps = fbm((n, n), 7, 4, r, 0.55)
    lumps = lumps / lumps.std()
    colours = np.array([[0.055, 0.05, 0.05], [0.2, 0.035, 0.015], [0.72, 0.13, 0.02], [1.0, 0.42, 0.06], [1.0, 0.78, 0.3], [1.0, 0.97, 0.8]])
    cells = []
    for i, picture in enumerate(pictures):
        share = i / len(pictures)
        # the ball it begins as is torn
        torn = 2.6 * smooth(0.3, 0.0, share)
        picture = np.stack([ndimage.map_coordinates(picture[..., c], [rows + push[0] * torn, columns + push[1] * torn], order=1) for c in range(4)], -1)
        picture = soft_sides(picture, 6)
        alpha = picture[..., 3]
        luma = picture[..., :3].mean(-1) / np.maximum(alpha, 1e-4)
        luma = np.where(alpha > 0.05, luma, luma[alpha > 0.05].mean() if (alpha > 0.05).any() else 0)
        fine = luma - blur(luma, 5)
        fine = fine / max(fine[alpha > 0.3].std(), 1e-3) if (alpha > 0.3).any() else fine
        deep = clamp(blur(alpha, 7) * 1.7 - 0.62)
        # hot inside, and soot comes up between what still burns
        left = 1.12 * (1 - smooth(0.05, 0.74, share)) + 0.1 * smooth(0.12, 0.0, share)
        heat = left * (0.42 + 0.68 * deep) - 0.13 * fine * smooth(0.02, 0.2, share) - 0.1 * lumps * smooth(0.06, 0.3, share)
        heat = clamp(heat - 0.2 * smooth(0.3, 0.66, share))
        rgb = np.stack([np.interp(heat, np.linspace(0, 1, 6), colours[:, c]) for c in range(3)], -1)
        # smoke is lit from above
        down_, right_ = np.gradient(blur(alpha, 4) + 0.03 * blur(fine, 1.2))
        lit = clamp(0.5 + 9 * (0.8 * down_ + 0.45 * right_))
        rgb = rgb + (0.2 * lit ** 1.3 * smooth(0.45, 0.1, heat))[..., None] * np.array([1.0, 0.96, 0.93])
        cells.append(np.concatenate([clamp(rgb), (alpha * smooth(1, 0.6, share))[..., None]], -1))
    image = np.concatenate([np.concatenate(cells[at:at + 8], 1) for at in range(0, 64, 8)], 0)
    colour("explosion", image[..., :3], image[..., 3], cells=(8, 8))


@texture
def own():
    """Stands for whatever is on the model: a face, as on a skin."""
    colours = {"a": (196, 150, 118), "b": (168, 122, 94), "h": (92, 60, 42), "w": (255, 255, 255), "i": (76, 106, 170), "m": (128, 78, 64)}
    rows = ["hhhhhhhh", "hhhhhhhh", "habaabah", "habaabah", "awiabiwa", "babaabab", "aabmmbaa", "abaabaab"]
    image = np.array([[colours[c] for c in row] for row in rows], np.uint8).repeat(2, 0).repeat(2, 1)
    Image.fromarray(image).save(OUT / "own.png")


def main():
    global FILMS
    wanted = sys.argv[1:]
    if wanted[:1] == ["--films"]:
        FILMS = Path(wanted[1])
        wanted = wanted[2:]
    for name, make in TEXTURES.items():
        if wanted and name not in wanted:
            continue
        make()
        print(name)


if __name__ == "__main__":
    main()
