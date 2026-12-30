"""Makes the textures that look painted: fire, water and smoke drawn out along a flow. Needs what gen_vfx_textures.py needs.

    python scripts/gen_vfx_strands.py [name ...]
"""
import sys

import numpy as np
from scipy import ndimage

from gen_vfx_textures import TAU, blur, canvas, clamp, down, fbm, mix, norm, ridged, rng, shape, smooth, voronoi, wrapped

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
def mist_strands():
    high, coarse, middle, fine = strands(512, 512, "mist_strands", 2.0, (2, 3), 120, 4.5, (3, 4))
    shape("mist_strands", spread_out(blur(high * coarse, 1.5, wrap=True)), mix(0.7, 1.0, high), tile=True)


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


def main():
    for name in sys.argv[1:] or MAKES:
        MAKES[name]()


if __name__ == "__main__":
    main()
