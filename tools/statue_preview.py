#!/usr/bin/env python3
"""
Software preview of the generated statue models (used by gen_statue_assets.py --preview DIR): renders the sliced
cell models exactly as written (textures, UVs, rotations, Minecraft-like face shading) from the front-left and the
back-right, plus the item model, into one PNG per tier. Needs numpy. Only for checking the art by eye.
"""
import math
from pathlib import Path

import numpy as np

FACE_CORNERS = {  # TL, TR, BR, BL as seen from outside (matches Minecraft's auto UV orientation)
    "north": lambda f, t: [(t[0], t[1], f[2]), (f[0], t[1], f[2]), (f[0], f[1], f[2]), (t[0], f[1], f[2])],
    "south": lambda f, t: [(f[0], t[1], t[2]), (t[0], t[1], t[2]), (t[0], f[1], t[2]), (f[0], f[1], t[2])],
    "west": lambda f, t: [(f[0], t[1], f[2]), (f[0], t[1], t[2]), (f[0], f[1], t[2]), (f[0], f[1], f[2])],
    "east": lambda f, t: [(t[0], t[1], t[2]), (t[0], t[1], f[2]), (t[0], f[1], f[2]), (t[0], f[1], t[2])],
    "up": lambda f, t: [(f[0], t[1], f[2]), (t[0], t[1], f[2]), (t[0], t[1], t[2]), (f[0], t[1], t[2])],
    "down": lambda f, t: [(f[0], f[1], t[2]), (t[0], f[1], t[2]), (t[0], f[1], f[2]), (f[0], f[1], f[2])],
}
NORMALS = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}


def rot_matrix(axis, ang):
    a = math.radians(ang)
    c, s = math.cos(a), math.sin(a)
    if axis == "x":
        return np.array(((1, 0, 0), (0, c, -s), (0, s, c)))
    if axis == "y":
        return np.array(((c, 0, s), (0, 1, 0), (-s, 0, c)))
    return np.array(((c, -s, 0), (s, c, 0), (0, 0, 1)))


def quads_of(elements, offset):
    """Yields (corners[4] world, normal, uv rect, texture key, glow) for every face of the given model elements."""
    for el in elements:
        f, t = el["from"], el["to"]
        rot = el.get("rotation")
        m = rot_matrix(rot["axis"], rot["angle"]) if rot else None
        o = np.array(rot["origin"]) if rot else None
        for face, fd in el["faces"].items():
            pts = np.array(FACE_CORNERS[face](f, t), dtype=float)
            n = np.array(NORMALS[face], dtype=float)
            if m is not None:
                pts = (pts - o) @ m.T + o
                n = m @ n
            yield pts + np.array(offset), n, fd["uv"], fd["texture"][1:], el.get("shade", True) is False


class Canvas:
    def __init__(self, w, h, bg=(38, 40, 46)):
        self.w, self.h = w, h
        self.img = np.zeros((h, w, 3), dtype=np.float32)
        self.img[:] = bg
        self.z = np.full((h, w), np.inf, dtype=np.float32)

    def tri(self, p, depth, col):
        xs, ys = p[:, 0], p[:, 1]
        x0, x1 = max(0, int(math.floor(xs.min()))), min(self.w - 1, int(math.ceil(xs.max())))
        y0, y1 = max(0, int(math.floor(ys.min()))), min(self.h - 1, int(math.ceil(ys.max())))
        if x1 < x0 or y1 < y0:
            return
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)

        def edge(a, b):
            return (b[0] - a[0]) * (gy - a[1]) - (b[1] - a[1]) * (gx - a[0])

        e0, e1, e2 = edge(p[0], p[1]), edge(p[1], p[2]), edge(p[2], p[0])
        inside = ((e0 >= 0) & (e1 >= 0) & (e2 >= 0)) | ((e0 <= 0) & (e1 <= 0) & (e2 <= 0))
        zr = self.z[y0:y1 + 1, x0:x1 + 1]
        mask = inside & (depth < zr)
        zr[mask] = depth
        self.img[y0:y1 + 1, x0:x1 + 1][mask] = col


def shade(n):
    nx, ny, nz = n
    b = nx * nx * 0.6 + nz * nz * 0.8 + ny * ny * (1.0 if ny > 0 else 0.5)
    return b


def render(cells, tex_px, tm, cam_dir, w, h, glow_boost=True):
    """cells: [(offset, elements)] ; cam_dir: direction from the scene towards the camera."""
    c = np.array(cam_dir, dtype=float)
    c /= np.linalg.norm(c)
    fwd = -c
    right = np.cross(fwd, np.array((0.0, 1.0, 0.0)))
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    quads = []
    for off, els in cells:
        quads.extend(quads_of(els, off))
    allp = np.concatenate([q[0] for q in quads])
    sx, sy = allp @ right, -(allp @ up)
    scale = min((w - 20) / (sx.max() - sx.min()), (h - 20) / (sy.max() - sy.min()))
    ox = w / 2 - (sx.max() + sx.min()) / 2 * scale
    oy = h / 2 - (sy.max() + sy.min()) / 2 * scale
    cv = Canvas(w, h)
    texa = {}
    for pts, n, uv, key, glow in quads:
        if np.dot(n, fwd) >= 0:
            continue
        name = tm[key]
        if name not in texa:
            arr = np.array(tex_px[name], dtype=np.float32)[:, :, :3]
            texa[name] = arr[:arr.shape[1]]  # first animation frame
        tex = texa[name]
        tn = tex.shape[0]
        b = 1.0 if glow else shade(n)
        tl, tr, br, bl = pts
        wpx = np.linalg.norm(tr - tl)
        hpx = np.linalg.norm(bl - tl)
        nu = max(1, min(32, int(math.ceil(wpx * 2))))
        nv = max(1, min(32, int(math.ceil(hpx * 2))))
        for i in range(nu):
            for j in range(nv):
                a0, a1, b0, b1 = i / nu, (i + 1) / nu, j / nv, (j + 1) / nv

                def P(a, bb):
                    top = tl + (tr - tl) * a
                    bot = bl + (br - bl) * a
                    return top + (bot - top) * bb

                q = np.array([P(a0, b0), P(a1, b0), P(a1, b1), P(a0, b1)])
                am, bm = (a0 + a1) / 2, (b0 + b1) / 2
                u = uv[0] + (uv[2] - uv[0]) * am
                v = uv[1] + (uv[3] - uv[1]) * bm
                tx = min(tn - 1, max(0, int(u / 16 * tn)))
                ty = min(tn - 1, max(0, int(v / 16 * tn)))
                col = tex[ty, tx] * b
                s2 = np.stack([(q @ right) * scale + ox, -(q @ up) * scale + oy], axis=1)
                dep = float(np.mean(q @ fwd))
                cv.tri(s2[[0, 1, 2]], dep, col)
                cv.tri(s2[[0, 2, 3]], dep, col)
    return np.clip(cv.img, 0, 255).astype(np.uint8)


def write_png(path, arr):
    import struct
    import zlib
    h, w, _ = arr.shape
    raw = b"".join(b"\x00" + arr[y].tobytes() for y in range(h))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def render_all(results, tex_px, out_dir, corners_of=None):
    out_dir = Path(out_dir)
    for r in results:
        cells = [((c[0] * 16, c[1] * 16, c[2] * 16), r["pieces"].get(c, [])) for c in r["order"]]
        a = render(cells, tex_px, r["tm"], (-0.8, 0.55, -1.0), 520, 620)
        b = render(cells, tex_px, r["tm"], (1.0, 0.35, 0.7), 520, 620)
        it = render([((0, 0, 0), r["item"]["elements"])], tex_px, r["tm"], (-0.9, 0.85, -1.0), 200, 200)
        col = np.zeros((620, 200, 3), dtype=np.uint8)
        col[:] = (38, 40, 46)
        col[:200] = it
        img = np.concatenate([a, b, col], axis=1)
        write_png(out_dir / f"statue_{r['key']}.png", img)
        print("  preview", out_dir / f"statue_{r['key']}.png")
