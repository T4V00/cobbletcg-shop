"""Draws an icon for every block that has only a 3D model, as the inventory shows it, into tools/site/icons3d (used by gen_site.py).
Run: python -X utf8 tools/gen_block_icons.py <minecraft 1.21.1 client jar> [id ...]   (needs numpy)"""
import json, pathlib, re, struct, sys, zipfile, zlib
from concurrent.futures import ProcessPoolExecutor
import numpy as np
R = pathlib.Path(__file__).resolve().parent.parent
A = R / 'common/src/main/resources/assets/tcgshop'
OUT = R / 'tools/site/icons3d'
SIZE, SS = 128, 3
Z = None
def raw(loc, kind, ext):
    ns, p = loc.split(':') if ':' in loc else ('minecraft', loc)
    if ns == 'tcgshop':
        return (A / kind / f'{p}.{ext}').read_bytes()
    global Z
    Z = Z or zipfile.ZipFile(sys.argv[1])
    return Z.read(f'assets/{ns}/{kind}/{p}.{ext}')
def png(b):
    pos, idat, pal, tr = 8, b'', None, b''
    while pos < len(b):
        n, t = struct.unpack('>I4s', b[pos:pos + 8]); d = b[pos + 8:pos + 8 + n]; pos += 12 + n
        if t == b'IHDR': w, h, bit, ct, _, _, inter = struct.unpack('>IIBBBBB', d)
        elif t == b'PLTE': pal = np.frombuffer(d, np.uint8).reshape(-1, 3)
        elif t == b'tRNS': tr = d
        elif t == b'IDAT': idat += d
    assert not inter
    ch = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ct]; bpp = max(1, ch * bit // 8); st = (w * ch * bit + 7) // 8
    s = zlib.decompress(idat); prev = bytearray(st); rows = []
    for y in range(h):
        f = s[y * (st + 1)]; r = bytearray(s[y * (st + 1) + 1:(y + 1) * (st + 1)])
        for i in range(st):
            a = r[i - bpp] if i >= bpp else 0; u = prev[i]; c = prev[i - bpp] if i >= bpp else 0
            if f == 1: r[i] = r[i] + a & 255
            elif f == 2: r[i] = r[i] + u & 255
            elif f == 3: r[i] = r[i] + (a + u) // 2 & 255
            elif f == 4:
                p = a + u - c; pa, pb, pc = abs(p - a), abs(p - u), abs(p - c)
                r[i] = r[i] + (a if pa <= pb and pa <= pc else u if pb <= pc else c) & 255
        rows.append(np.frombuffer(bytes(r), np.uint8)); prev = r
    m = np.array(rows)
    if bit < 8:
        m = np.unpackbits(m, axis=1).reshape(h, -1, bit); m = (m * (1 << np.arange(bit)[::-1])).sum(2)[:, :w]
        if ct == 0: m = m * 255 // ((1 << bit) - 1)
    m = m.reshape(h, w, ch).astype(np.uint8); o = np.full((h, w, 4), 255, np.uint8)
    if ct == 3:
        o[..., :3] = pal[m[..., 0]]; al = np.full(256, 255, np.uint8); al[:len(tr)] = list(tr); o[..., 3] = al[m[..., 0]]
    elif ct in (0, 4):
        o[..., :3] = m[..., :1]
        if ct == 4: o[..., 3] = m[..., 1]
        elif tr: o[..., 3] = np.where(m[..., 0] == struct.unpack('>H', tr)[0], 0, 255)
    else: o[..., :ch] = m
    return o
def save(p, im):
    h, w = im.shape[:2]; c = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    p.write_bytes(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + c(b'IDAT', zlib.compress(b''.join(b'\0' + r.tobytes() for r in im), 9)) + c(b'IEND', b''))
TEXC = {}
def tex(loc):
    if loc not in TEXC:
        t = png(raw(loc, 'textures', 'png')); h, w = t.shape[:2]
        try: anim = bool(raw(loc, 'textures', 'png.mcmeta'))
        except (KeyError, OSError): anim = False
        TEXC[loc] = t[:w] if anim and h > w else t   # first frame
    return TEXC[loc]
# The Booster Box is drawn by code from each set's art: this is a plain one, for the icon only.
_b = lambda f, t, x, c: {'from': f, 'to': t, 'faces': {k: {'texture': x, 'uv': [0, 0, 16, 16], 'rgb': c} for k in ('north', 'south', 'east', 'west', 'up', 'down')}}
P = 'tcgshop:block/box_print'
SPECIAL = {'booster_box': {'textures': {}, 'elements': [_b([1, 0, 3], [15, 9, 13], P, (44, 74, 168)), _b([.7, 6.5, 2.7], [15.3, 9.6, 13.3], P, (58, 96, 206)),
    _b([.6, 5.9, 2.6], [15.4, 6.5, 13.4], P, (244, 196, 60)), _b([.6, 9.6, 6.6], [15.4, 9.8, 9.4], P, (244, 196, 60)),
    _b([6.6, 9.8, 6.6], [9.4, 9.95, 9.4], P, (250, 246, 236)), _b([.9, 1.2, 2.9], [15.1, 1.8, 13.1], P, (244, 196, 60))]}}
def model(loc):
    m = {'textures': {}, 'gui': None, 'elements': None, 'light': None}
    while loc:
        j = json.loads(raw(loc, 'models', 'json'))
        m['textures'] = {**j.get('textures', {}), **m['textures']}
        m['elements'] = m['elements'] or j.get('elements'); m['gui'] = m['gui'] or j.get('display', {}).get('gui')
        loc = j.get('parent')
        if loc and 'builtin/' in loc: break
    return m
def rot(ax, deg):
    a = np.radians(deg); c, s = np.cos(a), np.sin(a)
    return np.array({'x': [[1, 0, 0], [0, c, -s], [0, s, c]], 'y': [[c, 0, s], [0, 1, 0], [-s, 0, c]], 'z': [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[ax])
# corners in the order top-left, bottom-left, bottom-right, top-right of the texture
def corners(d, f, t):
    (x0, y0, z0), (x1, y1, z1) = f, t
    return np.array({'north': [(x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)], 'south': [(x0, y1, z1), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1)],
        'west': [(x0, y1, z0), (x0, y0, z0), (x0, y0, z1), (x0, y1, z1)], 'east': [(x1, y1, z1), (x1, y0, z1), (x1, y0, z0), (x1, y1, z0)],
        'up': [(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)], 'down': [(x0, y0, z1), (x0, y0, z0), (x1, y0, z0), (x1, y0, z1)]}[d], float)
def uvs(d, f, t):
    (x0, y0, z0), (x1, y1, z1) = f, t
    return {'north': (16 - x1, 16 - y1, 16 - x0, 16 - y0), 'south': (x0, 16 - y1, x1, 16 - y0), 'west': (z0, 16 - y1, z1, 16 - y0), 'east': (16 - z1, 16 - y1, 16 - z0, 16 - y0),
            'up': (x0, z0, x1, z1), 'down': (x0, 16 - z1, x1, 16 - z0)}[d]
def draw(i):
    m = {**SPECIAL[i], 'gui': None} if i in SPECIAL else model(f'tcgshop:item/{i}')
    if not m['elements']: return i, 'no elements'
    T = m['textures']; r = (m['gui'] or {}).get('rotation', [30, 225, 0])
    V = rot('x', r[0]) @ rot('y', r[1]) @ rot('z', r[2]); faces = []
    for e in m['elements']:
        f, t = e['from'], e['to']; er = e.get('rotation'); M = np.eye(3); o = np.zeros(3)
        if er and er.get('angle'):
            M = rot(er['axis'], er['angle']); o = np.array(er['origin'], float)
            if er.get('rescale'):
                s = np.full(3, 1 / np.cos(np.radians(er['angle']))); s['xyz'.index(er['axis'])] = 1; M = M @ np.diag(s)
        for d, q in e.get('faces', {}).items():
            c = (corners(d, f, t) - o) @ M.T + o; k = q['texture']; n0 = 0
            while k.startswith('#') and n0 < 9: k = T.get(k[1:], ''); n0 += 1
            if not k: continue
            p = (c - 8) @ V.T; n = np.cross(p[1] - p[0], p[2] - p[0])
            if n[2] <= 1e-9: continue
            wn = np.cross(c[1] - c[0], c[2] - c[0]); wn /= np.linalg.norm(wn)
            shade = 1.0 if e.get('shade') is False or e.get('light_emission') else (wn[1] ** 2 * (1 if wn[1] > 0 else .5) + wn[2] ** 2 * .84 + wn[0] ** 2 * .64)
            u0, v0, u1, v1 = q.get('uv') or uvs(d, f, t); uv = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]; w = q.get('rotation', 0) // 90
            faces.append((p, np.array(uv[w:] + uv[:w]) / 16, tex(k), shade, q.get('rgb')))
    if not faces: return i, 'no faces'
    P2 = np.concatenate([x[0] for x in faces])[:, :2]; lo, hi = P2.min(0), P2.max(0); N = SIZE * SS
    k = N * .94 / max(hi - lo); mid = (lo + hi) / 2; X, Y, Zs, C = [], [], [], []
    for p, uv, tx, sh, rgb in faces:
        a = np.c_[(p[:, 0] - mid[0]) * k + N / 2, N / 2 - (p[:, 1] - mid[1]) * k]; o, e1, e2 = a[0], a[3] - a[0], a[1] - a[0]   # parallelogram
        det = e1[0] * e2[1] - e1[1] * e2[0]
        if abs(det) < 1e-6: continue
        x0, y0 = np.maximum(np.floor(a.min(0)), 0).astype(int); x1, y1 = np.minimum(np.ceil(a.max(0)), N).astype(int)
        gx, gy = np.meshgrid(np.arange(x0, x1), np.arange(y0, y1)); dx, dy = gx + .5 - o[0], gy + .5 - o[1]
        s, t = (dx * e2[1] - dy * e2[0]) / det, (e1[0] * dy - e1[1] * dx) / det
        ok = (s >= 0) & (s < 1) & (t >= 0) & (t < 1); s, t = s[ok], t[ok]
        st = uv[0] + s[:, None] * (uv[3] - uv[0]) + t[:, None] * (uv[1] - uv[0]); h, w = tx.shape[:2]
        c = tx[np.clip((st[:, 1] * h).astype(int), 0, h - 1), np.clip((st[:, 0] * w).astype(int), 0, w - 1)].astype(np.float32) / 255
        if rgb: c[:, :3] *= np.array(rgb) / 255
        c[:, :3] *= sh; v = c[:, 3] > .02
        X.append(gx[ok][v]); Y.append(gy[ok][v]); C.append(c[v]); Zs.append((p[0, 2] + s * (p[3, 2] - p[0, 2]) + t * (p[1, 2] - p[0, 2]))[v])
    X, Y, Zs, C = map(np.concatenate, (X, Y, Zs, C)); idx = Y * N + X; od = np.lexsort((Zs, idx)); idx, C = idx[od], C[od]
    first = np.r_[True, idx[1:] != idx[:-1]]; start = np.maximum.accumulate(np.where(first, np.arange(len(idx)), 0)); layer = np.arange(len(idx)) - start
    im = np.zeros((N * N, 4), np.float32)   # premultiplied, back to front
    for l in range(layer.max() + 1):
        g = layer == l; c = C[g]; al = c[:, 3:]; j = idx[g]; im[j] = np.c_[c[:, :3] * al, al] + im[j] * (1 - al)
    im = im.reshape(SIZE, SS, SIZE, SS, 4).mean((1, 3)); al = im[..., 3:]; rgb = np.where(al > 0, im[..., :3] / np.maximum(al, 1e-6), 0)
    save(OUT / f'{i}.png', (np.clip(np.concatenate([rgb, al], 2), 0, 1) * 255 + .5).astype(np.uint8)); return i, None
def wanted():
    L = json.loads((A / 'lang/en_us.json').read_text(encoding='utf-8')); out = set()
    for k in L:
        m = re.fullmatch(r'(item|block)\.tcgshop\.([a-z0-9_]+)', k)
        if not m or not (A / f'models/item/{m[2]}.json').exists(): continue
        if m[2] in SPECIAL or model(f'tcgshop:item/{m[2]}')['elements']: out.add(m[2])
    return sorted(out)
if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True); todo = sys.argv[2:] or wanted()
    with ProcessPoolExecutor(6) as ex: bad = [r for r in ex.map(draw, todo, chunksize=4) if r[1]]
    print(len(todo), 'icons, not drawn:', bad)
