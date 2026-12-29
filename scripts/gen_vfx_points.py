"""Makes the two scans the point clouds of vfx graphs come with: a bed of azaleas and an old tree on its rock.

    python scripts/gen_vfx_points.py

Everything is grown here, nothing is loaded. The files are ordinary binary .ply, places in millimetres.
"""
import math
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/photon/points"
luck = np.random.default_rng(7)


def write(name, parts, most):
    places = np.concatenate([p for p, _ in parts])
    colors = np.concatenate([np.broadcast_to(c, p.shape) for p, c in parts])
    kept = luck.permutation(len(places))[:most]
    places, colors = places[kept], np.clip(colors[kept], 0, 1)
    data = np.zeros(len(places), dtype=[(axis, "<i2") for axis in "xyz"] + [(c, "u1") for c in ("red", "green", "blue")])
    for i, axis in enumerate("xyz"):
        data[axis] = np.round(places[:, i] * 1000).astype(np.int16)
    for i, color in enumerate(("red", "green", "blue")):
        data[color] = np.round(colors[:, i] * 255).astype(np.uint8)
    head = "ply\nformat binary_little_endian 1.0\ncomment scripts/gen_vfx_points.py\nelement vertex %d\n" % len(places)
    head += "".join(f"property short {axis}\n" for axis in "xyz") + "".join(f"property uchar {c}\n" for c in ("red", "green", "blue")) + "end_header\n"
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f"{name}.ply").write_bytes(head.encode() + data.tobytes())
    print(f"{name}: {len(places)} points, {(OUT / (name + '.ply')).stat().st_size // 1024} KB")


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)


def lumps(p, scale, seed):
    """Smooth and between -1 and 1."""
    turn = np.random.default_rng(seed)
    out = np.zeros(p.shape[:-1])
    for k in range(5):
        way = unit(turn.normal(size=3)) * scale * 1.7 ** (k * 0.5)
        out += np.sin(p @ way + turn.uniform(0, 6.28)) / 5 * 1.6
    return out


def around(way):
    side = unit(np.cross(way, np.where(np.abs(way[..., 1:2]) < 0.9, [[0, 1, 0]], [[1, 0, 0]])))
    return side, np.cross(way, side)


def discs(places, ways, wide, each, colors, spread, cup=0.0):
    """Little round things: a blossom, a leaf. All points of one have its colour, lighter towards the rim."""
    side, up = around(ways)
    n = len(places)
    angle, far = luck.uniform(0, 2 * math.pi, (n, each)), np.sqrt(luck.uniform(0, 1, (n, each)))
    lobes = 0.75 + 0.25 * np.cos(angle * 5)
    r = (far * lobes * wide.reshape(-1, 1))[..., None]
    p = places[:, None] + side[:, None] * np.cos(angle)[..., None] * r + up[:, None] * np.sin(angle)[..., None] * r + ways[:, None] * r * cup
    c = colors[:, None] * (0.72 + 0.4 * far)[..., None] + luck.normal(0, spread, (n, each, 1))
    return p.reshape(-1, 3), c.reshape(-1, 3)


def blades(places, ways, long, each, colors, droop):
    """Narrow leaves that bend down."""
    t = luck.uniform(0, 1, (len(places), each))[..., None]
    p = places[:, None] + ways[:, None] * long.reshape(-1, 1, 1) * t
    p[..., 1] -= (droop * long.reshape(-1, 1) * t[..., 0] ** 2)
    p += luck.normal(0, 0.006, p.shape)
    return p.reshape(-1, 3), (colors[:, None] * (0.75 + 0.45 * t)).reshape(-1, 3)


def ground(wide, deep, n, height, stones, seed):
    a, r = luck.uniform(0, 2 * math.pi, n), np.sqrt(luck.uniform(0, 1, n))
    rim = 1 + 0.06 * np.sin(a * 3 + 1) + 0.05 * np.sin(a * 7)
    p = np.stack([np.cos(a) * r * wide * rim, np.zeros(n), np.sin(a) * r * deep * rim], axis=1)
    p[:, 1] = height * (1 - r ** 2) + 0.05 * lumps(p, 2.3, seed) + luck.normal(0, 0.008, n)
    grain = lumps(p, 9, seed + 1)
    c = np.array([0.5, 0.42, 0.3]) * (0.85 + 0.22 * grain[:, None]) + luck.normal(0, 0.045, (n, 1))
    pebbles = r > stones
    c[pebbles] = np.array([0.7, 0.62, 0.46]) * (0.85 + 0.25 * luck.uniform(0, 1, (pebbles.sum(), 1)))
    return p, c


def azaleas():
    parts = [ground(3.1, 1.75, 15000, 0.12, 0.86, 3)]
    pinks = np.array([[0.93, 0.42, 0.76], [0.96, 0.6, 0.83], [0.85, 0.35, 0.72], [0.98, 0.76, 0.84], [0.95, 0.5, 0.6]])
    bushes = [(-2.2, 0.15, 0.62, 0.7, 2), (-1.45, -0.35, 0.78, 0.86, 0), (-0.75, 0.3, 0.72, 0.8, 1), (0, -0.25, 0.85, 0.95, 0), (0.75, 0.3, 0.74, 0.84, 4), (1.45, -0.2, 0.86, 1.05, 3),
              (2.2, 0.15, 0.66, 0.92, 3), (0.2, 0.75, 0.55, 0.55, 2), (-1.6, 0.7, 0.5, 0.5, 2), (1.6, 0.75, 0.5, 0.56, 4)]
    for x, z, wide, high, tone in bushes:
        n = int(290 * wide * high / 0.6)
        way = unit(luck.normal(size=(n, 3)) * [1, 1, 1] + [0, 0.35, 0])
        way[:, 1] = np.abs(way[:, 1]) * np.sign(way[:, 1] + 0.35)
        bumps = 1 + 0.24 * lumps(way, 4.2, int(x * 10) + 90)
        p = np.array([x, high * 0.52, z]) + way * [wide, high * 0.62, wide * 0.92] * bumps[:, None]
        p += luck.normal(0, 0.035, p.shape)
        keep = p[:, 1] > 0.12
        p, way = p[keep], way[keep]
        lit = 0.62 + 0.42 * np.clip((p[:, 1] / high), 0, 1.1) + 0.1 * lumps(p, 5, 21)
        low = p[:, 1] < high * (0.32 + 0.12 * luck.uniform(size=len(p)))
        flowers = ~low & (luck.uniform(size=len(p)) < 0.93)
        base = pinks[np.where(luck.uniform(size=len(p)) < 0.72, tone, luck.integers(0, 5, len(p)))] * lit[:, None]
        parts.append(discs(p[flowers], unit(way[flowers] + luck.normal(0, 0.5, (flowers.sum(), 3))), luck.uniform(0.045, 0.08, flowers.sum()), 15, base[flowers], 0.03, -0.25))
        green = np.array([0.3, 0.45, 0.16]) * (0.55 + 0.75 * luck.uniform(size=(len(p), 1)))
        parts.append(discs(p[~flowers], way[~flowers], np.full((~flowers).sum(), 0.05), 9, green[~flowers], 0.03))
        # sprigs that stick out at the top, and the dark within
        k = int(14 * wide)
        tips = np.array([x, high * 0.95, z]) + luck.normal(0, 1, (k, 3)) * [wide * 0.45, 0.06, wide * 0.4]
        parts.append(blades(tips, unit(luck.normal(0, 0.35, (k, 3)) + [0, 1, 0]), luck.uniform(0.12, 0.3, k), 10, np.tile([0.42, 0.33, 0.22], (k, 1)), 0))
        ends = tips + [0, 0.17, 0] + luck.normal(0, 0.05, (k, 3))
        parts.append(discs(ends, unit(luck.normal(size=(k, 3)) + [0, 1, 0]), np.full(k, 0.06), 12, pinks[luck.integers(0, 5, k)] * 1.05, 0.03))
        d = int(260 * wide)
        inner = np.array([x, high * 0.35, z]) + luck.normal(0, 0.4, (d, 3)) * [wide, high * 0.5, wide]
        inner[:, 1] = np.abs(inner[:, 1]) + 0.05
        parts.append((inner, np.array([0.2, 0.22, 0.1]) * luck.uniform(0.6, 1.3, (d, 1))))
    write("azaleas", parts, 48_000)


def tree():
    parts = []
    # the rock it holds on to
    n = 4200
    way = unit(luck.normal(size=(n, 3)))
    rock = np.array([-0.35, 0.1, 0.1]) + way * [0.95, 0.5, 0.7] * (1 + 0.16 * lumps(way, 3.5, 5))[:, None]
    rock = rock[rock[:, 1] > -0.02]
    moss = np.clip(0.5 + 0.9 * lumps(rock, 3, 6) + rock[:, 1] - 0.3, 0, 1)[:, None]
    grain = 0.8 + 0.3 * lumps(rock, 11, 8)[:, None]
    parts.append((rock, (np.array([0.62, 0.6, 0.5]) * (1 - moss) + np.array([0.33, 0.47, 0.14]) * moss) * grain))
    parts.append(ground(1.35, 1.1, 2300, 0.08, 0.95, 12))
    ends, limbs = [], []

    def grow(at, way, long, thick, depth):
        steps = max(4, int(long / 0.05))
        path = []
        for _ in range(steps):
            way = unit(way + luck.normal(0, 0.12, 3) + [0, 0.035 if depth else 0.01, 0])
            at = at + way * long / steps
            path.append((at.copy(), way.copy()))
        limbs.append((path, thick, depth))
        if depth >= 4:
            ends.append((at, way))
            return
        for k in range(3 if depth < 3 else 2):
            t = 1 if k == 0 else luck.uniform(0.45, 0.95)
            from_, along = path[min(int(t * steps), steps - 1)]
            side = unit(luck.normal(size=3))
            grow(from_, unit(along * 0.75 + side * (0.4 if k == 0 else 0.95) + [0, 0.15, 0]), long * luck.uniform(0.6, 0.82), thick * 0.62, depth + 1)
        if depth >= 2:
            ends.extend(path[int(steps * 0.4)::4])

    grow(np.array([-0.1, 0.35, 0]), unit(np.array([0.28, 1, 0.05])), 0.95, 0.12, 0)
    grow(np.array([0.05, 0.3, 0.1]), unit(np.array([0.75, 0.8, -0.2])), 0.8, 0.08, 1)
    for path, thick, depth in limbs:
        n = int(len(path) * (46 if depth == 0 else 24 if depth < 3 else 9))
        pick = luck.integers(0, len(path), n)
        p, way = np.array([path[i][0] for i in pick]), np.array([path[i][1] for i in pick])
        side, up = around(way)
        a = luck.uniform(0, 2 * math.pi, (n, 1))
        out = side * np.cos(a) + up * np.sin(a)
        wide = thick * (1 - 0.35 * pick / len(path))
        p = p + out * wide[:, None] * (1 + 0.2 * np.sin(a * 5)) + way * luck.uniform(-0.03, 0.03, (n, 1))
        bark = np.array([0.4, 0.32, 0.23]) * (0.75 + 0.45 * out[:, 1:2] + 0.25 * luck.uniform(size=(n, 1)))
        parts.append((p, np.maximum(bark, 0.08)))
    for at, way in ends:
        n = luck.integers(7, 13)
        p = at + luck.normal(0, 0.085, (n, 3))
        sun = np.clip(0.35 + 0.42 * (at[1] - 1.1) + 0.42 * lumps(at[None], 1.6, 31)[0] - 0.25 * at[0], 0, 1)
        leaf = np.array([0.23, 0.4, 0.24]) * (1 - sun) + np.array([0.83, 0.78, 0.2]) * sun
        colors = leaf * luck.uniform(0.6, 1.25, (n, 1)) + luck.normal(0, 0.03, (n, 3))
        parts.append(blades(p, unit(luck.normal(0, 0.8, (n, 3)) + way + [0, -0.1, 0]), luck.uniform(0.08, 0.15, n), 7, colors, 0.6))
    # ferns about its foot, and leaves it has dropped
    for _ in range(24):
        a, r = luck.uniform(0, 2 * math.pi), luck.uniform(0.55, 1.15)
        foot = np.array([math.cos(a) * r, 0.08, math.sin(a) * r * 0.85])
        n = 9
        turn = luck.uniform(0, 6.28) + np.arange(n) * 2 * math.pi / n
        ways = unit(np.stack([np.cos(turn), np.full(n, 1.25), np.sin(turn)], axis=1))
        color = np.array([0.3, 0.52, 0.16]) if luck.uniform() < 0.7 else np.array([0.62, 0.42, 0.18])
        parts.append(blades(np.tile(foot, (n, 1)), ways, luck.uniform(0.25, 0.42, n), 26, np.tile(color, (n, 1)) * luck.uniform(0.7, 1.15, (n, 1)), 0.75))
    n = 130
    a, r = luck.uniform(0, 2 * math.pi, n), np.sqrt(luck.uniform(0, 1, n)) * 1.25
    p = np.stack([np.cos(a) * r, np.full(n, 0.09), np.sin(a) * r * 0.85], axis=1)
    parts.append(discs(p, unit(luck.normal(0, 0.3, (n, 3)) + [0, 1, 0]), np.full(n, 0.045), 8, np.array([0.55, 0.33, 0.14]) * luck.uniform(0.7, 1.4, (n, 1)), 0.03))
    write("old_tree", parts, 34_000)


if __name__ == "__main__":
    azaleas()
    tree()
