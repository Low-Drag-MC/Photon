"""Draws the small animated models the swarms of vfx graphs are made of, with their textures.

    python scripts/gen_vfx_creatures.py

Everything is made up here, nothing is loaded. The models look along +z, are one block long and swim or flutter in place;
where each particle is in that comes from its custom data.
"""
import json
import math
import struct
from pathlib import Path

import numpy as np
from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/photon"
KEYS = 24


class Mesh:
    def __init__(self):
        self.points, self.uvs, self.faces = [], [], []

    def add(self, point, uv):
        self.points.append(point)
        self.uvs.append(uv)
        return len(self.points) - 1

    def quad(self, a, b, c, d):
        self.faces += [(a, b, c), (a, c, d)]

    def rings(self, rings, around, u, v):
        """rings: z, half height, half width, middle y. The seam is at the bottom; v goes from the back to the belly on both sides."""
        rows = []
        for z, high, wide, y in rings:
            row = []
            for i in range(around + 1):
                a = 2 * math.pi * i / around
                share = 1 - abs(i / around - 0.5) * 2
                row.append(self.add((-math.sin(a) * wide, y - math.cos(a) * high, z), (u(z), v(1 - share))))
            rows.append(row)
        for a, b in zip(rows, rows[1:]):
            for i in range(around):
                self.quad(a[i], a[i + 1], b[i + 1], b[i])
        return rows

    def sheet(self, outline, uv):
        """A flat piece, a fan around its first point."""
        ids = [self.add(p, uv(p)) for p in outline]
        for i in range(1, len(ids) - 1):
            self.faces.append((ids[0], ids[i], ids[i + 1]))

    def normals(self):
        p = np.array(self.points, dtype=np.float64)
        n = np.zeros_like(p)
        for a, b, c in self.faces:
            face = np.cross(p[b] - p[a], p[c] - p[a])
            for i in (a, b, c):
                n[i] += face
        # corners at one place share theirs, which hides the seam
        groups = {}
        for i, point in enumerate(np.round(p, 5)):
            groups.setdefault(tuple(point), []).append(i)
        for ids in groups.values():
            n[ids] = n[ids].sum(axis=0)
        length = np.linalg.norm(n, axis=1, keepdims=True)
        return np.where(length > 1e-12, n / np.maximum(length, 1e-12), [0, 1, 0]).astype(np.float32)


def write(name, mesh, joints, pose, held=None):
    """joints: where each is along z, between which the points are bent, or with held, which joint each point is held by, anywhere.
    pose(phase, joint) gives the shift of a joint and its turn as a quaternion."""
    blob, views, accessors = bytearray(), [], []

    def put(data, kind, component, target=None, bounds=False):
        data = np.asarray(data)
        while len(blob) % 4:
            blob.append(0)
        views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": data.nbytes, **({"target": target} if target else {})})
        blob.extend(data.tobytes())
        accessor = {"bufferView": len(views) - 1, "componentType": component, "count": len(data), "type": kind}
        if bounds:
            flat = data.reshape(len(data), -1)
            accessor |= {"min": [float(x) for x in flat.min(axis=0)], "max": [float(x) for x in flat.max(axis=0)]}
        accessors.append(accessor)
        return len(accessors) - 1

    points = np.array(mesh.points, dtype=np.float32)
    places = [(0, 0, joint) if held is None else joint for joint in joints]
    order = np.argsort([place[2] for place in places])
    along = np.array([place[2] for place in places])[order]
    ids, weights = np.zeros((len(points), 4), np.uint8), np.zeros((len(points), 4), np.float32)
    if held is not None:
        ids[:, 0], weights[:, 0] = held, 1
    for i, z in enumerate(points[:, 2] if held is None else ()):
        k = int(np.clip(np.searchsorted(along, z) - 1, 0, len(along) - 2))
        t = float(np.clip((z - along[k]) / (along[k + 1] - along[k]), 0, 1))
        ids[i, :2] = order[k], order[k + 1]
        weights[i, :2] = 1 - t, t
    attributes = {
        "POSITION": put(points, "VEC3", 5126, 34962, True),
        "NORMAL": put(mesh.normals(), "VEC3", 5126, 34962),
        "TEXCOORD_0": put(np.array(mesh.uvs, dtype=np.float32), "VEC2", 5126, 34962),
        "JOINTS_0": put(ids, "VEC4", 5121, 34962),
        "WEIGHTS_0": put(weights, "VEC4", 5126, 34962),
    }
    indices = put(np.array(mesh.faces, dtype=np.uint16).reshape(-1), "SCALAR", 5123, 34963)
    inverse = np.tile(np.eye(4, dtype=np.float32), (len(joints), 1, 1))
    for i, place in enumerate(places):
        inverse[i, 3, :3] = [-x for x in place]
    bind = put(inverse, "MAT4", 5126)
    times = put(np.linspace(0, 1, KEYS + 1, dtype=np.float32), "SCALAR", 5126, None, True)
    channels, samplers = [], []
    for i, joint in enumerate(joints):
        poses = [pose(k / KEYS, joint) for k in range(KEYS + 1)]
        shifts = put(np.array([np.add(p[0], places[i]) for p in poses], np.float32), "VEC3", 5126)
        turns = put(np.array([p[1] for p in poses], np.float32), "VEC4", 5126)
        for path, output in (("translation", shifts), ("rotation", turns)):
            samplers.append({"input": times, "output": output, "interpolation": "LINEAR"})
            channels.append({"sampler": len(samplers) - 1, "target": {"node": i + 1, "path": path}})
    while len(blob) % 4:
        blob.append(0)
    document = {
        "asset": {"version": "2.0", "generator": "scripts/gen_vfx_creatures.py"},
        "scene": 0, "scenes": [{"nodes": [0] + [i + 1 for i in range(len(joints))]}],
        "nodes": [{"name": name, "mesh": 0, "skin": 0}] + [{"name": f"joint{i}", "translation": list(place)} for i, place in enumerate(places)],
        "meshes": [{"primitives": [{"attributes": attributes, "indices": indices}]}],
        "skins": [{"joints": [i + 1 for i in range(len(joints))], "inverseBindMatrices": bind}],
        "animations": [{"name": "move", "channels": channels, "samplers": samplers}],
        "buffers": [{"byteLength": len(blob)}], "bufferViews": views, "accessors": accessors,
    }
    text = json.dumps(document, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    whole = struct.pack("<III", 0x46546C67, 2, 28 + len(text) + len(blob)) + struct.pack("<II", len(text), 0x4E4F534A) + text \
        + struct.pack("<II", len(blob), 0x004E4942) + bytes(blob)
    path = ASSETS / f"models/{name}.glb"
    path.write_bytes(whole)
    print(f"{name}: {len(mesh.points)} points, {len(mesh.faces)} triangles, {len(whole) // 1024} KB")


def wave(swing, length):
    """Runs from the head to the tail and swings the wider the farther back it comes. swing(z) is how far."""
    def pose(phase, z):
        def aside(at):
            return swing(at) * math.sin(2 * math.pi * (phase + at / length))
        turn = math.atan((aside(z + 1e-3) - aside(z - 1e-3)) / 2e-3) / 2
        return (aside(z), 0, 0), (0, math.sin(turn), 0, math.cos(turn))
    return pose


def picture(name, pixels, soft=True):
    path = ASSETS / f"textures/particle/vfx/{name}.png"
    Image.fromarray(np.clip(pixels * 255 + 0.5, 0, 255).astype(np.uint8), "RGBA").save(path, optimize=True)
    path.with_name(path.name + ".mcmeta").write_text('{"texture": {"blur": %s, "clamp": true}}\n' % str(soft).lower(), newline="\n")
    print(f"{name}.png {pixels.shape[1]}x{pixels.shape[0]}")


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


# ---- a fish -------------------------------------------------------------------------------------

FISH = [(0.5, 0.004, 0.004, -0.012), (0.465, 0.04, 0.028, -0.008), (0.39, 0.078, 0.05, -0.002), (0.27, 0.112, 0.066, 0), (0.11, 0.124, 0.068, 0),
        (-0.05, 0.106, 0.056, 0), (-0.19, 0.07, 0.035, 0.002), (-0.3, 0.036, 0.016, 0.004), (-0.35, 0.034, 0.006, 0.004)]


def fish(name, rings, around, fins):
    mesh = Mesh()
    along = lambda z: 0.5 - z
    mesh.rings(rings, around, along, lambda v: 0.02 + v * 0.7)
    flat = lambda p: (along(p[2]), 0.8 + min(abs(p[1]), 0.2) * 0.9)
    mesh.sheet([(0, 0.004, -0.4), (0, 0.034, -0.33), (0, 0.155, -0.5), (0, 0.004, -0.425)], flat)
    mesh.sheet([(0, 0.004, -0.4), (0, 0.004, -0.425), (0, -0.145, -0.5), (0, -0.026, -0.33)], flat)
    if fins:
        mesh.sheet([(0, 0.11, 0.2), (0, 0.19, 0.07), (0, 0.17, -0.06), (0, 0.075, -0.16)], flat)
        mesh.sheet([(0, -0.09, -0.04), (0, -0.05, -0.2), (0, -0.115, -0.2)], flat)
        for side in (-1, 1):
            mesh.sheet([(side * 0.062, -0.03, 0.22), (side * 0.13, -0.085, 0.08), (side * 0.06, -0.06, 0.12)], flat)
    write(name, mesh, [0.45, 0.25, 0.08, -0.08, -0.2, -0.31, -0.4, -0.5], wave(lambda z: 0.012 + 0.1 * smooth(0.25, -0.5, z), 0.95))


def fish_picture():
    high, wide = 64, 128
    v, u = np.mgrid[0:high, 0:wide] / np.array([high - 1, wide - 1]).reshape(2, 1, 1)
    body = np.clip((v - 0.02) / 0.7, 0, 1)
    stops = np.array([0, 0.2, 0.36, 0.46, 0.62, 1])
    colors = np.array([[0.3, 0.25, 0.5], [0.4, 0.3, 0.62], [0.72, 0.42, 0.8], [1, 0.72, 0.72], [1, 0.84, 0.66], [1, 0.96, 0.9]])
    rgb = np.stack([np.interp(body, stops, colors[:, i]) for i in range(3)], axis=-1)
    scales = np.sin(u * 150 + np.where(np.floor(body * 26) % 2, math.pi, 0)) * np.sin(body * 26 * math.pi)
    rgb *= (1 + 0.07 * scales * smooth(0.2, 0.3, u))[..., None]
    rgb *= (1 - 0.35 * np.exp(-((u - 0.2 - 0.05 * np.sin(body * 3.2)) / 0.012) ** 2) * (body > 0.2))[..., None]
    fin = v > 0.77
    rays = 0.75 + 0.25 * np.sin(v * 260 + u * 60)
    rgb[fin] = (np.array([0.85, 0.5, 0.75]) * rays[..., None])[fin]
    eye = np.hypot(u - 0.1, (body - 0.38) * 0.2)
    rgb = np.where((eye < 0.032)[..., None], 1.0, rgb)
    rgb = np.where((eye < 0.021)[..., None], 0.02, rgb)
    picture("fish", np.dstack([rgb, np.ones((high, wide))]))


# ---- a book that opens and shuts, and a loose page -------------------------------------------------

HINGE = 0.36
OPENS = math.radians(82)


def box(mesh, held, joint, low, high, uv):
    """uv(axis, a, b): where a place on a side is in the picture, a and b going from 0 to 1 over it."""
    for axis in range(3):
        a, b = (axis + 1) % 3, (axis + 2) % 3
        for side in (0, 1):
            ids = []
            for i, j in ((0, 0), (1, 0), (1, 1), (0, 1)):
                point = [0, 0, 0]
                point[axis], point[a], point[b] = (low, high)[side][axis], (low, high)[i][a], (low, high)[j][b]
                ids.append(mesh.add(tuple(point), uv(axis, i, j)))
                held.append(joint)
            mesh.quad(*(ids if side else ids[::-1]))


def leaf(phase, joint):
    """From shut to wide open, not back again."""
    angle = {0: 0, 1: -OPENS, 2: OPENS}[HOLDS.index(joint)] * phase
    return (0, 0, 0), (0, math.sin(angle / 2), 0, math.cos(angle / 2))


HOLDS = [(0, 0, HINGE), (-0.09, 0, HINGE - 0.02), (0.09, 0, HINGE - 0.02)]


def book():
    """Its back is towards +z, it stands upright and is 1 high. Covers and pages are apart, so that only the covers are dyed."""
    covers, held = Mesh(), []
    # the cover in the left two thirds of the picture, the back in the rest
    cover = lambda axis, a, b: (0.02 + 0.6 * (1 - b), 1 - a) if axis == 0 else (0.03, 0.5)
    back = lambda axis, a, b: (0.68 + 0.3 * a, 1 - b) if axis == 2 else (0.7, 0.5)
    box(covers, held, 1, (-0.115, -0.5, -HINGE), (-0.09, 0.5, HINGE), cover)
    box(covers, held, 2, (0.09, -0.5, -HINGE), (0.115, 0.5, HINGE), cover)
    box(covers, held, 0, (-0.115, -0.5, HINGE - 0.005), (0.115, 0.5, HINGE + 0.03), lambda axis, a, b: back(axis, a, b))
    write("book_cover", covers, HOLDS, leaf, held)
    pages, held = Mesh(), []
    edge = lambda axis, a, b: ((0.02 + 0.46 * (1 - b), 1 - a) if axis == 0 else (0.52 + 0.46 * a, 0.02 + 0.96 * b))
    box(pages, held, 1, (-0.089, -0.46, -HINGE + 0.04), (-0.002, 0.46, HINGE - 0.01), edge)
    box(pages, held, 2, (0.002, -0.46, -HINGE + 0.04), (0.089, 0.46, HINGE - 0.01), edge)
    write("book_pages", pages, HOLDS, leaf, held)


def page():
    mesh, rows = Mesh(), 8
    for i in range(rows + 1):
        z = 0.5 - i / rows
        for y in (-0.36, 0.36):
            mesh.add((0, y, z), (0.5 + y / 0.72 * 0.98, 0.01 + 0.98 * i / rows))
    for i in range(rows):
        k = i * 2
        mesh.quad(k, k + 1, k + 3, k + 2)
    write("page", mesh, [0.5 - i / rows for i in range(0, rows + 1, 2)], wave(lambda z: 0.05 + 0.09 * smooth(0.5, -0.5, z), 1.15))


def book_pictures():
    luck = np.random.default_rng(4)
    grain = lambda h, w, much: 1 + much * (luck.random((h, w)) - 0.5)
    # leather in grey, for the particles to dye: a frame, corners, a sign in the middle, and bands over the back
    h, w = 32, 48
    y, x = np.mgrid[0:h, 0:w]
    tone = 0.62 * grain(h, w, 0.22)
    front = x < 31
    ring = np.maximum(np.abs(x - 15) / 15.5, np.abs(y - 15.5) / 15.5)
    tone = np.where(front & (ring > 0.93), 0.44, tone)
    tone = np.where(front & (ring > 0.76) & (ring < 0.84), 0.95, tone)
    tone = np.where(front & (np.abs(np.abs(x - 15) + np.abs(y - 15.5) - 5) < 0.9), 0.95, tone)
    tone = np.where(front & (np.abs(x - 15) > 11) & (np.abs(y - 15.5) > 12), 0.9, tone)
    tone = np.where(~front & ((y % 9 == 3) | (y % 9 == 4)), 0.98, tone)
    tone = np.where(~front & ((x < 33) | (x > 46)), 0.42, tone)
    picture("book_cover", np.dstack([tone, tone, tone, np.ones((h, w))]), False)
    # left a page seen from the front, right the cut edges of all of them
    h, w = 32, 48
    y, x = np.mgrid[0:h, 0:w]
    paper = np.array([0.93, 0.87, 0.71])
    tone = grain(h, w, 0.06)
    left = x < 24
    tone = np.where(left & (x > 3) & (x < 20) & (y > 3) & (y < 28) & (y % 3 == 1) & (luck.random((h, w)) > 0.14), 0.5, tone)
    tone = np.where(~left & (x % 2 == 0), tone * 0.84, tone)
    picture("book_pages", np.dstack([tone[..., None] * paper, np.ones((h, w))]), False)
    h, w = 40, 28
    y, x = np.mgrid[0:h, 0:w]
    tone = grain(h, w, 0.07)
    words = (x > 3) & (x < 24) & (y > 4) & (y < 36) & (y % 3 == 1) & (luck.random((h, w)) > 0.16)
    words &= ~((x < 10) & (y < 12))
    tone = np.where(words, 0.48, tone)
    rgb = tone[..., None] * np.array([0.96, 0.91, 0.77])
    rgb[4:11, 4:10] = [0.62, 0.17, 0.12]
    rgb[6:9, 6:8] = [0.92, 0.76, 0.32]
    torn = (y == 0) & (luck.random((h, w)) > 0.5) | (x == w - 1) & (luck.random((h, w)) > 0.7)
    picture("page", np.dstack([rgb, np.where(torn, 0.0, 1.0)]), False)


# ---- a cell that swims with a long tail --------------------------------------------------------------

def cell(name, head, tail, around):
    """head and tail: so many rings each."""
    mesh, rings = Mesh(), [(0.5, 0.0005, 0.0005, 0)]
    for i in range(head):
        a = math.pi * (i + 0.35) / (head - 0.3)
        rings.append((0.405 + 0.095 * math.cos(a), 0.058 * math.sin(a) + 0.004, 0.047 * math.sin(a) + 0.004, 0))
    for i in range(tail):
        t = i / (tail - 1)
        thick = 0.0165 * (1 - t) ** 0.8 + 0.0022
        rings.append((0.29 - 0.79 * t, thick, thick, 0))
    mesh.rings(rings, around, lambda z: 0.5 - z, lambda v: v)
    write(name, mesh, [0.3, 0.2, 0.1, 0, -0.1, -0.2, -0.3, -0.4, -0.5], wave(lambda z: 0.1 * smooth(0.36, -0.35, z), 0.68))


def cell_picture():
    high, wide = 16, 128
    v, u = np.mgrid[0:high, 0:wide] / np.array([high - 1, wide - 1]).reshape(2, 1, 1)
    # a clear skin around a dark kernel, and a tail that lets the more light through the thinner it is
    kernel = np.exp(-((u - 0.085) / 0.045) ** 2 - ((v - 0.5) / 0.3) ** 2)
    tone = 0.92 - 0.5 * kernel
    tone = np.where(u > 0.19, 0.5 + 0.28 * smooth(0.2, 0.9, u), tone)
    blend = smooth(0.17, 0.23, u)
    rgb = tone[..., None] * ((1 - blend[..., None]) * np.array([1, 0.97, 0.95]) + blend[..., None] * np.array([0.95, 0.98, 1]))
    picture("cell", np.dstack([rgb, np.ones((high, wide))]))


# ---- a silverfish from far away, in the picture the game has of one ---------------------------------

def boxes(name, parts, wide, high):
    """parts: the lowest corner, the size, and where the box is in the picture with which size there; as the game lays them out."""
    lines, count = [f"# scripts/gen_vfx_creatures.py {name}"], 0
    for (x, y, z), (w, h, d), (u, v, a, b, c) in parts:
        x1, y1, z1 = x + w, y + h, z + d
        sides = [((0, 0, 1), [(x, y, z1), (x1, y, z1), (x1, y1, z1), (x, y1, z1)], (u + c, v + c, a, b)),
                 ((0, 0, -1), [(x1, y, z), (x, y, z), (x, y1, z), (x1, y1, z)], (u + 2 * c + a, v + c, a, b)),
                 ((0, 1, 0), [(x, y1, z1), (x1, y1, z1), (x1, y1, z), (x, y1, z)], (u + c, v, a, c)),
                 ((1, 0, 0), [(x1, y, z1), (x1, y, z), (x1, y1, z), (x1, y1, z1)], (u, v + c, c, b)),
                 ((-1, 0, 0), [(x, y, z), (x, y, z1), (x, y1, z1), (x, y1, z)], (u + c + a, v + c, c, b))]
        for normal, corners, (s, t, us, vs) in sides:
            lines += [f"v {p[0] / 16:.5g} {p[1] / 16:.5g} {p[2] / 16:.5g}" for p in corners]
            lines += [f"vt {(s + us * i) / wide:.5g} {1 - (t + vs * j) / high:.5g}" for i, j in ((0, 1), (1, 1), (1, 0), (0, 0))]
            lines.append("vn %d %d %d" % normal)
            count += 1
            k = count * 4 - 3
            lines += [f"f {k}/{k}/{count} {k + i}/{k + i}/{count} {k + i + 1}/{k + i + 1}/{count}" for i in (1, 2)]
    (ASSETS / f"models/{name}.obj").write_text("\n".join(lines) + "\n", newline="\n")
    print(f"{name}: {count * 2} triangles")


if __name__ == "__main__":
    fish("fish", FISH, 10, True)
    fish("fish_far", [FISH[0], FISH[2], FISH[4], FISH[6], FISH[8]], 4, False)
    fish_picture()
    book()
    page()
    book_pictures()
    cell("cell", 9, 15, 14)
    cell("cell_mid", 4, 12, 4)
    cell("cell_far", 2, 7, 3)
    cell("cell_tiny", 1, 4, 3)
    cell_picture()
    boxes("silverfish_far", [((-3, 0, -3), (6, 4.5, 7), (0, 9, 6, 4, 3)), ((-1.3, 0, -12.5), (2.6, 2.5, 9.5), (0, 22, 2, 2, 3))], 64, 32)
