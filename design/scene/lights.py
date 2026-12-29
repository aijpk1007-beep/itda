"""밤의 빛을 만든다: python3 lights.py [이름 ...]  scene.py 다음에 돌린다.
<이름>_l.webp: 검은 바탕에 비추는 빛과 물에 비친 빛(밤 그림 위에 더한다). index.txt: 창문 하나하나의 자리와 줄지어 선 등."""
import sys, pathlib, colorsys, multiprocessing, zlib
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / '../../app/src/main/assets/scene'; W, H = 1500, 500
rows = [l.rstrip('\n').split('|') for l in open(here / 'scenes.txt') if l.strip()]
spec, key = {}, None
for l in open(here / 'lights.txt'):
    l = l.split('#')[0].split()
    if len(l) == 1: key = l[0]; spec[key] = []
    elif l: spec[key].append(l)
pt = lambda s: tuple(float(v) for v in s.split(','))
rgb = lambda c: np.array([int(c[i:i + 2], 16) for i in (0, 2, 4)]) / 255
blur = lambda a, r: np.asarray(Image.fromarray(np.clip(a, 0, 255).astype('uint8')).filter(ImageFilter.GaussianBlur(r))).astype(float)
def windows(im, land, boxes, key):
    """네모 안에서 둘레보다 어두운 작은 칸(창)을 찾아 골고루 고른다. 숲과 하늘은 뺀다"""
    a = im.astype(float); lum = a @ [.3, .59, .11]; far = blur(lum, 7) - lum; green = (a[..., 1] > a[..., 2] + 14) & (a[..., 1] > a[..., 0] - 4);  r = np.random.default_rng(zlib.crc32(key.encode())); got = []
    for x, y, w, h, n in boxes:
        near = h > .15; ok = (far > (9 if near else 6)) & ~green & land; cw, ch = (6, 7) if near else (4, 4); x0, y0, x1, y1 = int(x * W), int(y * H), int((x + w) * W), int((y + h) * H); cells = []
        for j in range(y0, min(y1, H - ch), ch + 1):
            for i in range(x0, min(x1, W - cw), cw + 1):
                m = ok[j:j + ch, i:i + cw]
                if m.mean() > .42: ys, xs = np.nonzero(m); cells.append((i + int(xs.min()), j + int(ys.min()), max(2, int(np.ptp(xs)) + 1), max(2, int(np.ptp(ys)) + 1)))
        r.shuffle(cells); got += cells[:int(n * 2.2)]
    r.shuffle(got); return got
def one(row):
    k = row[0]; im = np.asarray(Image.open(out / f'{k}.webp').convert('RGB')); m = np.asarray(Image.open(out / f'{k}_m.webp').convert('LA').resize((W, H)))[..., 1] / 255; land = m > .5; lum = (im.astype(float) @ [.3, .59, .11]) / 255
    veg = (im[..., 1] > im[..., 2] / .58) & (im[..., 1] > im[..., 0] * .95); bare = 1 - .88 * blur(veg * 255, 2) / 255; light = np.zeros((H, W, 3)); lamps = []; reflect = float(row[2]) if row[3] == '1' else None; beam = ''
    wins = windows(im, land, [tuple(map(float, b.split(','))) for b in row[4].split(';') if b], k)
    for op, *a in spec.get(k, []):
        if op == 'r': reflect = float(a[0]); continue
        if op == 'b': beam = a[0]; continue
        if op == 'g':
            x, y = pt(a[0]); q = float(a[1]) * H; yy, xx = np.mgrid[:H, :W]; d = np.hypot(xx - x * W, yy - y * H) / q; light += (np.exp(-d * d * 1.4) * .55 + np.exp(-d * d * 22) * .9)[..., None] * rgb(a[2]); continue
        path = [pt(s) for s in a[:-2]]
        if op == 'c': lamps.append((path, a[-2], int(a[-1]))); continue
        s = Image.new('L', (W, H)); ImageDraw.Draw(s).polygon([(x * W, y * H) for x, y in path], fill=255); s = blur(np.asarray(s), 2.5 if op != 'f' else 1.6) / 255 * m; s = s if op == 't' else s * bare; col = a[-2]
        c = np.array([[colorsys.hls_to_rgb((x / W - path[0][0]) / (max(q[0] for q in path) - path[0][0]) * .85 % 1, .68, 1) for x in range(W)]]) if col == 'rainbow' else rgb(col)
        light += (s * float(a[-1]) * ((.1 + .95 * lum ** 1.3) if op != 'f' else np.clip(.18 + 1.0 * lum + .012 * (lum * 255 - blur(lum * 255, 12)), 0, 1.3)))[..., None] * c
    if reflect:
        shine = light.copy()
        for x, y, w, h in wins[:len(wins) * 6 // 10]: shine[y:y + h, x:x + w] += rgb('ffd080')
        for path, col, n in lamps:
            for x, y in along(path, n): shine[int(min(y, .99) * H) - 1:int(y * H) + 2, int(min(x, .998) * W) - 1:int(x * W) + 2] += rgb('a0b0ff' if col == 'rainbow' else col)
        top = int(reflect * H); water = np.zeros((H, W, 3)); src = shine[:top][::-1]; n = min(H - top, top); water[top:top + n] = src[:n]; a = im.astype(float); wet = (a[..., 2] > a[..., 0] + 34) & (a[..., 2] >= a[..., 1] - 8); wet[:top] = False
        # 물결에 위아래로 길게 번진다
        w2 = np.stack([np.asarray(Image.fromarray(np.clip(water[..., i] * 255, 0, 255).astype('uint8')).resize((W // 2, 22), Image.BOX).resize((W, H), Image.BICUBIC)).astype(float) / 255 for i in range(3)], -1)
        ripple = .72 + .28 * np.sin(np.arange(H) * 1.1)[:, None] * np.sin(np.arange(W) * .05 + np.arange(H)[:, None] * .3); light += (w2 * 1.5 + water * .16) * np.clip(1 - light.max(axis=2) * 5, 0, 1)[..., None] * (wet * ripple * np.clip(1.15 - (np.arange(H)[:, None] - top) / (H - top) * .9, 0, 1))[..., None]
    Image.fromarray(np.clip(light * 255, 0, 255).astype('uint8')).resize((750, 250), Image.LANCZOS).save(out / f'{k}_l.webp', quality=78, method=6)
    f = lambda v: f'{v:.4f}'.lstrip('0').rstrip('0') or '0'
    row = row + [''] * (8 - len(row)); row[4] = ';'.join(f'{f(x / W)},{f(y / H)},{f(w / W)},{f(h / H)},1' for x, y, w, h in wins); row[6] = ';'.join(f'{c},' + ','.join(f(v) for q in along(p, n) for v in q) for p, c, n in lamps) + '@' + beam
    return row
def along(path, n):
    """길을 매끈하게 잇고 고르게 n곳을 찍는다"""
    p = np.array(path); 
    if len(p) > 2: t = np.arange(len(p)); fine = np.linspace(0, len(p) - 1, 200); q = np.vstack([p[0] * 2 - p[1], p, p[-1] * 2 - p[-2]]); i = np.minimum(fine.astype(int), len(p) - 2); u = (fine - i)[:, None]; a, b, c, d = q[i], q[i + 1], q[i + 2], q[i + 3]; p = .5 * (2 * b + (c - a) * u + (2 * a - 5 * b + 4 * c - d) * u ** 2 + (3 * b - a - 3 * c + d) * u ** 3)
    s = np.r_[0, np.cumsum(np.hypot(np.diff(p[:, 0]) * 3, np.diff(p[:, 1])))]; at = np.linspace(0, s[-1], n); return [(float(np.interp(v, s, p[:, 0])), float(np.interp(v, s, p[:, 1]))) for v in at]
if __name__ == '__main__':
    with multiprocessing.Pool(4) as p: done = p.map(one, [r for r in rows if r[0][0] != '!'])
    (out / 'index.txt').write_text('!이름|동네|땅|물|창문|자리|등@등대|이름\n' + '\n'.join('|'.join(r) for r in done) + '\n')
