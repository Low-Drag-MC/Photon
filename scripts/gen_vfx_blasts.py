"""What the presets of explosions are made of: a puff of smoke like a cauliflower, as a mesh and what lies in its folds.

    python scripts/gen_vfx_blasts.py
"""
import os

import numpy as np
from PIL import Image

ASSETS = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'photon')
LOBES = 27


def unit(v):
    return v / np.linalg.norm(v, axis=-1, keepdims=True)


def lobes():
    luck = np.random.default_rng(5)
    i = np.arange(LOBES) + 0.5
    height, around = 1 - 2 * i / LOBES, i * np.pi * (3 - np.sqrt(5))
    side = np.sqrt(1 - height ** 2)
    ways = unit(np.stack([side * np.cos(around), height, side * np.sin(around)], -1) + luck.normal(0, 0.11, (LOBES, 3)))
    return ways * luck.uniform(0.27, 0.37, (LOBES, 1)), luck.uniform(0.14, 0.215, LOBES)


CENTERS, RADII = lobes()


def surface(ways):
    """How far out it is each way, and how deep in a fold: 0 in the middle of one, 1 on top of a lobe."""
    along = ways @ CENTERS.T
    inside = RADII ** 2 - (CENTERS ** 2).sum(-1) + along ** 2
    far = np.where(inside > 0, along + np.sqrt(np.maximum(inside, 0)), 0.36)
    ordered = np.sort(far, -1)
    # folds are round, not cut with a knife
    k = 0.018
    out = k * np.log(np.exp(far / k).sum(-1))
    return out, np.clip((ordered[:, -1] - ordered[:, -2]) / 0.045, 0, 1)


def octahedral(ways):
    p = ways / np.abs(ways).sum(-1, keepdims=True)
    x, z = p[:, 0], p[:, 2]
    below = p[:, 1] < 0
    fx = np.where(below, (1 - np.abs(z)) * np.where(x >= 0, 1, -1), x)
    fz = np.where(below, (1 - np.abs(x)) * np.where(z >= 0, 1, -1), z)
    return np.stack([fx, fz], -1) * 0.5 + 0.5


def from_octahedral(uv):
    p = uv * 2 - 1
    y = 1 - np.abs(p).sum(-1)
    fold = np.maximum(-y, 0)
    x = p[:, 0] - np.where(p[:, 0] >= 0, fold, -fold)
    z = p[:, 1] - np.where(p[:, 1] >= 0, fold, -fold)
    return unit(np.stack([x, y, z], -1))


def mesh(steps):
    """An octahedron whose sides are cut into steps: its corners lie on the folds of the picture, so that no triangle goes across one."""
    corners, faces, known = [], [], {}

    def corner(p, side):
        # on a fold below the middle the same point is at two places of the picture
        uv = octahedral(unit(p[None] + side[None] * 1e-6))[0]
        key = tuple(np.round(np.concatenate([p, uv]), 4))
        if key not in known:
            known[key] = len(corners)
            corners.append((unit(p[None])[0], uv))
        return known[key]

    for sx in (1, -1):
        for sy in (1, -1):
            for sz in (1, -1):
                a, b, c = np.array([sx, 0, 0.]), np.array([0, sy, 0.]), np.array([0, 0, sz * 1.])
                middle = (a + b + c) / 3
                at = lambda i, j: corner((a * (steps - i - j) + b * i + c * j) / steps, middle)
                for i in range(steps):
                    for j in range(steps - i):
                        rounds = [(at(i, j), at(i + 1, j), at(i, j + 1))]
                        if i + j < steps - 1: rounds.append((at(i + 1, j), at(i + 1, j + 1), at(i, j + 1)))
                        for f in rounds: faces.append(f if sx * sy * sz > 0 else f[::-1])
    return np.array([c[0] for c in corners]), np.array([c[1] for c in corners]), faces


def normals(ways):
    e = 0.012
    side = unit(np.cross(ways, np.where(np.abs(ways[:, 1:2]) < 0.9, [[0, 1, 0]], [[1, 0, 0]])))
    other = np.cross(ways, side)
    at = lambda w: unit(w) * surface(unit(w))[0][:, None]
    n = unit(np.cross(at(ways + side * e) - at(ways - side * e), at(ways + other * e) - at(ways - other * e)))
    return np.where((n * ways).sum(-1, keepdims=True) < 0, -n, n)


def main():
    ways, uv, faces = mesh(16)
    points, turned = ways * surface(ways)[0][:, None], normals(ways)
    with open(os.path.join(ASSETS, 'models', 'puff.obj'), 'w', newline='\n') as f:
        f.write('# a puff of smoke like a cauliflower, see scripts/gen_vfx_blasts.py\n')
        for p in points: f.write('v %.4f %.4f %.4f\n' % tuple(p))
        for t in uv: f.write('vt %.4f %.4f\n' % (t[0], 1 - t[1]))
        for n in turned: f.write('vn %.3f %.3f %.3f\n' % tuple(n))
        for a in faces: f.write('f ' + ' '.join('%d/%d/%d' % (i + 1, i + 1, i + 1) for i in a) + '\n')

    size = 128
    y, x = np.mgrid[0:size, 0:size]
    ways = from_octahedral(np.stack([(x.ravel() + 0.5) / size, (y.ravel() + 0.5) / size], -1))
    out, top = surface(ways)
    deep = np.clip((out - 0.37) / 0.15, 0, 1)
    shade = (0.42 + 0.58 * top ** 0.7) * (0.55 + 0.45 * deep)
    grey = (np.clip(shade, 0, 1) * 255).astype(np.uint8).reshape(size, size)
    name = os.path.join(ASSETS, 'textures', 'particle', 'vfx', 'puff_folds.png')
    Image.fromarray(np.stack([grey] * 3 + [np.full_like(grey, 255)], -1), 'RGBA').save(name, optimize=True)
    with open(name + '.mcmeta', 'w', newline='\n') as f: f.write('{"texture": {"blur": true, "clamp": true}}')
    print(len(points), 'points', len(faces), 'triangles, reach', surface(ways)[0].max())


main()
