"""Makes the textures that look painted: fire, water and smoke drawn out along a flow. Needs what gen_vfx_textures.py needs.

    python scripts/gen_vfx_strands.py [name ...]
"""
import sys

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage
from scipy.interpolate import PchipInterpolator

from gen_vfx_textures import TAU, blur, canvas, clamp, colour, down, fade_edges, fbm, mix, norm, pattern, ridged, rng, shape, smooth, voronoi, wrapped

MAKES = {}


def makes(function):
    MAKES[function.__name__] = function
    return function


def curled(shape_, period, octaves, r, gain=0.5):
    """A flow without sources, in pixels: x, y."""
    potential = fbm(shape_, period, octaves, r, gain)
    dy, dx = np.gradient(np.pad(potential, 1, mode="wrap"))
    dy, dx = dy[1:-1, 1:-1], dx[1:-1, 1:-1]
    size = np.sqrt((dx * dx + dy * dy).mean()) + 1e-9
    return -dy / size, dx / size


def drawn_out(noise, flow_x, flow_y, length, step=1.0):
    """Each pixel is the mean of what lies along the flow through it; darker towards one end, as a brush leaves it."""
    h, w = noise.shape
    y0, x0 = np.mgrid[0:h, 0:w].astype(np.float64)
    size = np.hypot(flow_x, flow_y) + 1e-9
    fx, fy = flow_x / size * step, flow_y / size * step
    total, weight = np.zeros_like(noise), 0.0
    take = lambda field, y, x: ndimage.map_coordinates(field, [y, x], order=1, mode="grid-wrap")
    for way in (1, -1):
        x, y = x0.copy(), y0.copy()
        steps = int(length * (0.8 if way > 0 else 0.45) / step)
        for i in range(steps):
            k = (1 - i / steps) ** 1.2
            total += take(noise, y, x) * k
            weight += k
            vx, vy = take(fx, y, x), take(fy, y, x)
            x, y = x + vx * way, y + vy * way
    return total / weight


def spread_out(a, low=1, high=99):
    """The same picture with all of the range used."""
    a0, a1 = np.percentile(a, (low, high))
    return clamp((a - a0) / (a1 - a0))


def strands(w, h, tag, along, bend, length, grain, lumps, octaves=3):
    """Tiles both ways. Drawn along +y of the image. Gives how high a strand stands and how much of it there is."""
    r = rng(tag)
    size = (h, w)
    cx, cy = curled(size, bend, octaves, r)
    fx, fy = cx * 1.0, cy * 1.0 + along
    fine = r.random(size)
    fine = blur(fine, grain, wrap=True)
    fine = drawn_out(spread_out(fine), fx, fy, length)
    middle = drawn_out(spread_out(blur(r.random(size), grain * 3.2, wrap=True)), fx, fy, length * 1.3)
    coarse = drawn_out(norm(fbm(size, lumps, 4, r, 0.55)), fx, fy, length * 0.6)
    fine, middle, coarse = spread_out(fine), spread_out(middle), spread_out(coarse)
    high = spread_out(coarse * 0.5 + middle * 0.33 + fine * 0.3)
    return high, coarse, middle, fine


def lit_side(high, amount, size=1.2):
    """Light from the upper left on it as if it were a relief."""
    dy, dx = np.gradient(np.pad(blur(high, size, wrap=True), 1, mode="wrap"))
    slope = (dx + dy)[1:-1, 1:-1]
    return clamp(0.5 - slope / (np.abs(slope).max() * 0.35 + 1e-9) * 0.5 * amount)


@makes
def flame_strands():
    high, coarse, middle, fine = strands(512, 1024, "flame_strands", 2.4, (3, 4), 110, 1.1, (3, 4))
    luma = clamp(high ** 1.35 * mix(0.72, 1.25, lit_side(high, 1.0)))
    cover = smooth(0.18, 0.62, coarse * 0.62 + middle * 0.3 + fine * 0.18)
    shape("flame_strands", cover, spread_out(luma, 0.5, 99.7), tile=True)


@makes
def water_strands():
    high, coarse, middle, fine = strands(512, 1024, "water_strands", 3.2, (3, 5), 150, 1.0, (4, 4))
    relief = lit_side(high, 1.0, 1.0)
    luma = clamp(high ** 1.1 * mix(0.55, 1.35, relief))
    cover = smooth(0.2, 0.75, coarse * 0.5 + middle * 0.35 + fine * 0.3)
    shape("water_strands", cover, spread_out(luma, 0.5, 99.5), tile=True)


@makes
def foam_flow():
    """Water seen from above: foam that eddies have pulled into veins, thin over deep water."""
    r = rng("foam_flow")
    size = (1024, 1024)
    cx, cy = curled(size, 3, 4, r, 0.55)
    fine = drawn_out(spread_out(blur(r.random(size), 1.5, wrap=True)), cx, cy, 60)
    middle = drawn_out(spread_out(blur(r.random(size), 5, wrap=True)), cx, cy, 90)
    veins = drawn_out(spread_out(ridged(size, 6, 4, r, 0.55)), cx, cy, 34)
    lumps = norm(fbm(size, 4, 4, r))
    fine, middle, veins = spread_out(fine), spread_out(middle), spread_out(veins)
    high = spread_out(veins * 0.62 + middle * 0.3 + fine * 0.22 + lumps * 0.35)
    luma = clamp(high ** 1.4 * mix(0.6, 1.3, lit_side(high, 1.0, 1.0)))
    shape("foam_flow", down(smooth(0.3, 0.92, high), 2), down(spread_out(luma, 0.5, 99.6), 2), tile=True)


@makes
def water_whirl():
    """Water carried along by a current: soft lumps of it, and thin torn lines of foam on their ridges."""
    r = rng("water_whirl")
    size = (1024, 512)
    cx, cy = curled(size, (5, 3), 4, r, 0.55)
    flow = cx * 0.75, cy * 0.75 + 1.7
    lumps = spread_out(drawn_out(norm(fbm(size, (4, 3), 4, r, 0.55)), *flow, 150))
    ridges = spread_out(drawn_out(spread_out(ridged(size, (6, 5), 3, r, 0.6)), *flow, 110))
    fine = spread_out(drawn_out(spread_out(blur(r.random(size), 1.1, wrap=True)), *flow, 70))
    broad = spread_out(drawn_out(spread_out(blur(r.random(size), 4.5, wrap=True)), *flow, 130))
    grains = spread_out(blur(r.random(size), 0.9, wrap=True))
    body = clamp(lumps * 0.62 + broad * 0.38)
    crest = ridges * 0.55 + broad * 0.3 + fine * 0.28 + lumps * 0.3
    foam = smooth(0.76, 1.14, crest + (grains - 0.5) * 0.2)
    luma = clamp(body ** 1.3 * mix(0.38, 0.68, fine) + foam * 0.7)
    cover = clamp(smooth(0.05, 0.85, body) * 0.8 + foam)
    shape("water_whirl", cover, luma, tile=True, dither=False)


@makes
def foam_burst():
    """Water thrown over the ground from a middle, for a polar uv: out along u, round along v. A cover that ends in fingers with holes in them."""
    r = rng("foam_burst")
    size = (1024, 1024)
    x = np.arange(1024)[None] / 1024
    cx, cy = curled(size, (7, 3), 3, r, 0.5)
    flow = cx * 0.6 + 1.5, cy * 0.6
    fingers = spread_out(drawn_out(spread_out(ridged(size, (11, 3), 3, r, 0.55)), *flow, 90))
    lumps = spread_out(drawn_out(norm(fbm(size, (6, 3), 4, r, 0.55)), *flow, 60))
    streaks = spread_out(drawn_out(spread_out(blur(r.random(size), 1.6, wrap=True)), *flow, 150))
    holes = spread_out(blur(ridged(size, (16, 9), 2, r, 0.5), 1.0, wrap=True))
    high = fingers * 0.5 + lumps * 0.34 + holes * 0.26 + streaks * 0.12
    level = mix(0.1, 1.08, smooth(0.2, 1.0, x))
    edge = high - level
    cover = smooth(0, 0.035, edge)
    rim = np.exp(-clamp(edge) / 0.07)
    inside = mix(0.5, 0.2, smooth(0.45, 0.85, x)) * mix(0.72, 1.25, streaks) * mix(0.8, 1.15, lumps)
    luma = clamp(inside + rim * 0.8 * smooth(0.2, 0.55, x) + smooth(0.9, 1.0, holes) * 0.12)
    alpha = cover * clamp(mix(0.95, 0.5, smooth(0.4, 0.8, x)) + rim * 0.7)
    shape("foam_burst", down(alpha, 2), down(luma, 2), filled=True)


@makes
def water_shreds():
    """Water torn off in the air: thin skins with bright rims, drawn out upwards and breaking into drops."""
    r = rng("water_shreds")
    cells = []
    for i in range(4):
        w, h = 512, 1024
        size = (h, w)
        cx, cy = curled(size, (4, 2), 3, r, 0.55)
        flow = cx * 0.9, cy * 0.9 - 1.5
        web = spread_out(drawn_out(spread_out(ridged(size, (7, 5), 3, r, 0.6)), *flow, 70))
        lumps = spread_out(drawn_out(norm(fbm(size, (4, 3), 4, r, 0.55)), *flow, 60))
        fine = spread_out(drawn_out(spread_out(blur(r.random(size), 1.8, wrap=True)), *flow, 40))
        x, y = canvas(w, 1, h)
        x = x / np.abs(x).max()
        up = (y - y.min()) / (y.max() - y.min())
        x = x - 0.22 * np.sin(up * 2.6 + i * 1.7) * up
        wide = 0.34 + 0.4 * smooth(0, 0.5, up) - 0.42 * smooth(0.55, 1.0, up)
        inside = 1 - np.abs(x) / wide
        high = web * 0.55 + lumps * 0.35 + fine * 0.14
        edge = high - mix(0.42, 0.72, smooth(0.0, 0.9, up)) - 0.55 * smooth(0.55, -0.1, inside)
        cover = smooth(0, 0.03, edge) * smooth(0, 0.05, up)
        rim = np.exp(-clamp(edge) / 0.045)
        glints = smooth(0.62, 0.95, fine * 0.6 + web * 0.5)
        cells.append((down(cover * clamp(0.34 + rim + glints * 0.7), 2), down(clamp(0.22 + 0.4 * lumps * fine + rim * 0.9 + glints * 0.6), 2)))
    shape("water_shreds", np.concatenate([a for a, _ in cells], 1), np.concatenate([b for _, b in cells], 1))


def grainy(size, r, *flow, length):
    """What fine drops in the air look like: clumps of dots, drawn out a little."""
    dots = spread_out(drawn_out(spread_out(blur(r.random(size) ** 3, 0.8, wrap=True)), *flow, length))
    return dots


@makes
def spray_jets():
    """Water shot up as spray: white spikes side by side, thick below, with shadows between them."""
    r = rng("spray_jets")
    cells = []
    for i in range(4):
        w, h = 256, 512
        size = (h, w)
        cx, cy = curled(size, (5, 3), 3, r, 0.55)
        flow = cx * 0.8, cy * 0.8 - 1.9
        dots = grainy(size, r, *flow, length=14)
        strands_ = spread_out(drawn_out(spread_out(blur(r.random(size), 2.2, wrap=True)), *flow, 50))
        lumps = spread_out(drawn_out(norm(fbm(size, (6, 3), 4, r, 0.6)), *flow, 24))
        x, y = canvas(w, 1, h)
        x = x / np.abs(x).max()
        up = (y - y.min()) / (y.max() - y.min())
        thick = np.full(size, -1.0)
        for k in range(6):
            at, lean, tall, wide = r.uniform(-0.34, 0.34), r.uniform(-0.12, 0.12), r.uniform(0.45, 0.8), r.uniform(0.13, 0.24)
            if k == 0:
                at, lean, tall, wide = 0, r.uniform(-0.05, 0.05), 0.96, 0.24
            left = clamp(1 - up / tall)
            thick = np.maximum(thick, (1 - np.abs(x - at - lean * up * 2) / (wide * (0.12 + 0.88 * left ** 0.8) + 0.02)) - 1 + np.minimum(1, left * 5))
        high = thick + (lumps - 0.5) * 0.9 + (strands_ - 0.5) * 0.5
        cover = smooth(0.0, 0.55, high + (dots - 0.45) * 0.8) * smooth(-0.3, 0.1, thick) * smooth(0, 0.06, up)
        relief = lit_side(blur(clamp(high), 3) + strands_ * 0.25, 1.0, 1.5)
        luma = clamp(mix(0.5, 1.0, relief) * mix(0.8, 1.0, smooth(0.1, 0.8, high)) * mix(0.85, 1.08, dots))
        cells.append((clamp(cover), luma))
    shape("spray_jets", np.concatenate([a for a, _ in cells], 1), np.concatenate([b for _, b in cells], 1), dither=False)


@makes
def spray_puff():
    """Clouds of fine drops that fly apart from a middle, 4 in a row."""
    r = rng("spray_puff")
    cells = []
    for i in range(4):
        n = 256
        size = (n, n)
        x, y = canvas(n, 1)
        x, y = x / np.abs(x).max(), y / np.abs(y).max()
        away = np.hypot(x, y) + 1e-6
        cx, cy = curled(size, 3, 3, r, 0.55)
        flow = x / away * 1.2 + cx * 0.5, -y / away * 1.2 + cy * 0.5
        dots = grainy(size, r, *flow, length=7)
        rays = spread_out(drawn_out(spread_out(blur(r.random(size), 3.5, wrap=True)), *flow, 40))
        lumps = spread_out(drawn_out(norm(fbm(size, 4, 4, r, 0.6)), *flow, 16))
        thick = 0.85 - away * 0.95 + (lumps - 0.5) * 1.1 + (rays - 0.5) * 0.4
        cover = smooth(0.0, 0.8, thick) * mix(0.6, 1.0, dots) * smooth(0.98, 0.75, away)
        luma = clamp(mix(0.4, 0.9, lit_side(blur(clamp(thick), 3), 1.0, 2)) * mix(0.85, 1.05, rays) + smooth(0.6, 1, dots) * 0.3)
        cells.append((cover, luma))
    shape("spray_puff", np.concatenate([a for a, _ in cells], 1), np.concatenate([b for _, b in cells], 1))


@makes
def mist_strands():
    high, coarse, middle, fine = strands(512, 512, "mist_strands", 2.0, (2, 3), 120, 4.5, (3, 4))
    shape("mist_strands", spread_out(blur(high * coarse, 1.5, wrap=True)), mix(0.7, 1.0, high), tile=True)


def ranked(a):
    """The share of the picture that is darker, so that a cut at 0.7 leaves 30 % of it."""
    order = np.argsort(np.argsort(a + rng("ranked").random(a.shape) * 1e-7, axis=None))
    return (order.reshape(a.shape) + 0.5) / a.size


@makes
def torn_sheets():
    """Sheets drawn along u whose ends fray into strands wherever they are cut: for what is eaten away while it flies. Tiles both ways."""
    r = rng("torn_sheets")
    size = (512, 1024)
    cx, cy = curled(size, (4, 5), 3, r)
    flow = cx + 3.4, cy
    fine = spread_out(drawn_out(spread_out(blur(r.random(size), 1.1, wrap=True)), *flow, 70))
    middle = spread_out(drawn_out(spread_out(blur(r.random(size), 4.0, wrap=True)), *flow, 90))
    coarse = spread_out(drawn_out(norm(fbm(size, (4, 3), 3, r, 0.42)), *flow, 60))
    pattern("torn_sheets", ranked(coarse + middle * 0.3 + fine * 0.13))


@makes
def noise_ends():
    """Where a sheet lasts: patches of noise around u that run out towards the top. Mixed into what eats it away, its end frays."""
    r = rng("noise_ends")
    n = 256
    v = np.broadcast_to(((np.arange(n) + 0.5) / n)[:, None], (n, n))
    patches = ranked(fbm((n, n), (3, 3), 4, r))
    pattern("noise_ends", clamp((0.22 + 0.78 * patches) * smooth(0.01, 0.38, v) ** 0.8), False)


@makes
def tendril():
    """How deep inside an arm each point lies: from its root on the left over a thin neck to a torn hand on the right."""
    r = rng("tendril")
    w, h, s = 512, 128, 2
    x, y = canvas(w, s, h)
    along = (x + 1) / 2
    bent = fbm(x.shape, (2, 5), 3, r)
    y = y + 0.16 * bent * smooth(0.0, 0.3, along)
    strands = drawn_out(spread_out(blur(r.random(x.shape), 3, wrap=True)), np.ones(x.shape), 0.25 * bent, 90)
    wide = PchipInterpolator((0, 0.12, 0.45, 0.62, 0.8, 0.9, 1), (0.95, 0.6, 0.3, 0.34, 0.8, 0.66, 0.05))(along)
    # the hand falls apart into fingers
    fingers = 1 - 0.75 * smooth(0.68, 0.95, along) * smooth(0.45, 0.9, np.abs(np.sin(y * 4.6 + 0.6 + 1.4 * bent)))
    inside = clamp(1.15 * (1 - np.abs(y) / wide)) * fingers
    pattern("tendril", down(clamp(inside * mix(0.72, 1.12, spread_out(strands))) * smooth(1.0, 0.95, along), s), False)


def tongues(name, tag, count, w, h, length, grain, profile, ragged, bend, core):
    """Single ones side by side, coming from the bottom and torn towards the top."""
    r = rng(tag)
    cells = []
    for i in range(count):
        size = (h, w)
        cx, cy = curled(size, bend, 3, r)
        flow = cx, cy - 2.2
        fine = spread_out(drawn_out(spread_out(blur(r.random(size), grain, wrap=True)), *flow, length))
        middle = spread_out(drawn_out(spread_out(blur(r.random(size), grain * 3.4, wrap=True)), *flow, length * 1.3))
        coarse = spread_out(drawn_out(norm(fbm(size, (3, 3), 3, r)), *flow, length * 0.5))
        x, y = canvas(w, 1, h)
        x = x / np.abs(x).max()
        up = (y - y.min()) / (y.max() - y.min())
        x = x - 0.16 * np.sin(up * 3.1 + i * 2.1) * up
        wide = profile(up)
        inside = 1 - np.abs(x) / (wide + 1e-6)
        torn = (coarse * 0.55 + middle * 0.35 + fine * 0.2 - 0.55) * mix(ragged[0], ragged[1], up)
        cover = smooth(0.0, 0.3, inside + torn) * smooth(0.0, 0.035, up) * smooth(1.0, 0.86, up + torn * 0.12)
        heat = clamp((coarse * 0.35 + middle * 0.4 + fine * 0.35) * mix(0.55, 1.5, clamp(inside + 0.1)) * mix(core, 0.75, up ** 0.7))
        cells.append((cover, clamp(heat)))
    shape(name, np.concatenate([a for a, _ in cells], 1), np.concatenate([b for _, b in cells], 1))


@makes
def flame_tongues():
    tongues("flame_tongues", "flame_tongues", 4, 256, 512, 75, 1.1, lambda up: 0.2 + 0.5 * smooth(0, 0.34, up) * (1 - smooth(0.3, 1.05, up) * 0.92),
            (0.45, 1.5), (3, 2), 1.5)


@makes
def splash_tongues():
    tongues("splash_tongues", "splash_tongues", 4, 256, 512, 60, 0.9, lambda up: 0.24 + 0.34 * smooth(0, 0.3, up) * (1 - smooth(0.35, 1.0, up) * 0.75),
            (0.7, 2.1), (4, 2), 1.15)


@makes
def cracks_burst():
    """What a blow leaves in glass: needles of all lengths out of one point, splinters at their sides, and scratches around it."""
    r = rng("cracks_burst")
    n, s = 512, 3
    m = n * s
    fine, soft = (Image.new("F", (m, m)) for _ in range(2))
    pens = ImageDraw.Draw(fine), ImageDraw.Draw(soft)
    at = lambda reach, turn: (m / 2 * (1 + reach * np.cos(turn)), m / 2 * (1 + reach * np.sin(turn)))

    def line(points, bright, wide, pen=0):
        pens[pen].line([at(*p) for p in points], fill=float(bright), width=max(1, int(round(wide * s))), joint="curve")

    for i in range(230):
        turn = r.uniform(0, TAU)
        begins, ends = r.uniform(0, 0.12), min(0.94, 0.1 + r.exponential(0.2))
        steps = int(3 + ends * 14)
        reach = np.linspace(begins, ends, steps)
        turns = turn + np.cumsum(r.normal(0, 0.012, steps))
        bright = r.uniform(0.25, 1) ** 1.4
        for j in range(steps - 1):
            left = 1 - j / (steps - 1)
            line([(reach[j], turns[j]), (reach[j + 1], turns[j + 1])], bright * (0.25 + 0.75 * left), 0.6 + 2.2 * left * bright)
            if r.random() < 0.3 * left:
                side = r.choice((-1, 1)) * r.uniform(0.05, 0.16)
                line([(reach[j], turns[j]), (reach[j] + r.uniform(0.03, 0.09), turns[j] + side)], bright * 0.6, 0.8)
        if i % 6 == 0:
            line([(begins, turn), (ends * 0.7, turns[-1])], bright, 9 + 14 * r.random(), 1)
    # scratches that go around, broken off where needles cross
    for _ in range(60):
        reach, turn, long = r.uniform(0.15, 0.85), r.uniform(0, TAU), r.uniform(0.05, 0.4)
        turns = np.linspace(turn, turn + long, 10)
        line(list(zip(reach + 0.05 * np.sin(turns * 7), turns)), r.uniform(0.1, 0.4), 0.8)
    fine, soft = np.asarray(fine, np.float64), blur(np.asarray(soft, np.float64), 7 * s)
    x, y = canvas(n, s)
    away = np.hypot(x, y)
    heart = np.exp(-(away / 0.03) ** 2) + 0.2 * np.exp(-(away / 0.1) ** 2)
    shape("cracks_burst", down(clamp(fine + soft * 0.55 + heart) * smooth(1.0, 0.75, away), s))


@makes
def prism_ball():
    """What a ball of thin glass shows, looked up by where its surface faces: a rim in all colours, and torn sheens of violet and teal."""
    r = rng("prism_ball")
    n, s = 256, 2
    x, y = canvas(n, s)
    away, turn = np.hypot(x, y), np.arctan2(y, x)
    inside = np.minimum(away, 1)
    flow = curled(x.shape, (3, 3), 3, r)
    # brushed along the rim
    sheen = spread_out(drawn_out(norm(fbm(x.shape, (8, 8), 4, r, 0.6)), -y + 0.3 * flow[0], x + 0.3 * flow[1], 110))
    sheen = np.where(away < 1.2, sheen, 0)
    hue = lambda t: np.stack([0.5 + 0.5 * np.cos(TAU * (t - k)) for k in (0.0, 0.36, 0.64)], -1)
    # as thin as it is there it shows one colour after the other
    film = hue(0.62 + 0.9 * (1 - inside) * 4 + 0.16 * np.sin(turn * 2 + 1))
    rim = 0.6 * np.exp(-((1 - inside) / 0.018) ** 2)[..., None] * mix(film, np.array((0.72, 0.84, 1.0)), 0.6)
    wide = (inside ** 7)[..., None] * np.array((0.12, 0.17, 0.29))
    violet, teal, blue = np.array((0.44, 0.36, 0.62)), np.array((0.22, 0.46, 0.46)), np.array((0.28, 0.37, 0.56))
    above, right = smooth(-0.1, 0.7, y), smooth(-0.1, 0.65, x)
    band = smooth(0.12, 0.6, inside) * smooth(1.0, 0.88, inside)
    torn = smooth(0.36, 0.68, sheen)
    patches = (torn * band * above)[..., None] * mix(violet, teal, right[..., None]) * 0.75
    patches += (torn * band * (1 - above))[..., None] * blue * 0.3
    streaks = smooth(0.74, 0.95, sheen) * band * (0.3 + 0.7 * above)
    image = rim + wide + patches + streaks[..., None] * np.array((0.55, 0.62, 0.8)) * 0.6
    image = np.stack([down(clamp(image[..., k]), s) for k in range(3)], -1)
    colour("prism_ball", image, np.ones(image.shape[:2]), 0)


@makes
def beams():
    """Four beams out of one point at the bottom: each a bundle of threads that spreads and fades."""
    w, h, s = 128, 512, 2
    r = rng("beams")
    cells = []
    for i in range(4):
        x, y = canvas(w, s, h)
        up = (y + 1) / 2
        image = np.zeros(x.shape)
        for k in range(7):
            lean, thin = r.normal(0, 0.24), r.uniform(0.05, 0.22)
            half = 0.012 + thin * up
            image += np.exp(-((x - lean * up) / half) ** 2) * r.uniform(0.3, 1) * smooth(r.uniform(0.55, 1.0), 0.05, up) * (0.045 / half) ** 0.35
        image += np.exp(-(x / (0.02 + 0.4 * up)) ** 2) * (1 - up) ** 1.5 * 0.45
        image = clamp(image * 0.6) * smooth(0.98, 0.7, up) * smooth(0, 0.01, up)
        cells.append(fade_edges(down(image * smooth(1, 0.8, np.abs(x)), s)))
    shape("beams", np.concatenate(cells, 1))


def main():
    for name in sys.argv[1:] or MAKES:
        MAKES[name]()


if __name__ == "__main__":
    main()
