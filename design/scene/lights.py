"""밤의 빛을 만든다: python3 lights.py [이름 ...]  scene.py 다음에 돌린다.
<이름>_l.webp: 검은 바탕에 비추는 빛과 물에 비친 빛(밤 그림 위에 더한다). index.txt: 창문 하나하나의 자리와 줄지어 선 등."""
import sys, pathlib, colorsys, multiprocessing, zlib
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / 'pic'; app = here / '../../app/src/main/assets/scene'; W, H = 1500, 500
REV = 72  # 명소 목록의 판. 그림이나 자리를 고쳐 다시 만들 때 그 앱의 버전으로 올린다. 풍경 묶음의 판이 앱보다 크면 묶음의 것을 쓴다
rows = [l.rstrip('\n').split('|') for l in open(here / 'scenes.txt') if l.strip()]; more = [l.rstrip('\n').split('|') for l in open(here / 'more.txt') if l.strip()]
spec, key = {}, None
for l in open(here / 'lights.txt'):
    l = l.split('#')[0].split()
    if len(l) == 1: key = l[0]; spec[key] = []
    elif l: spec[key].append(l)
pt = lambda s: tuple(float(v) for v in s.split(','))
rgb = lambda c: np.array([int(c[i:i + 2], 16) for i in (0, 2, 4)]) / 255
blur = lambda a, r: np.asarray(Image.fromarray(np.clip(a, 0, 255).astype('uint8')).filter(ImageFilter.GaussianBlur(r))).astype(float)
def windows(im, land, boxes, key):
    """네모 안에서 창 하나하나를 모양대로 찾아 골고루 고른다. 벽보다 어두운 네모난 조각만 창으로 치고 숲, 지붕, 그늘은 뺀다"""
    pic = lambda q: Image.fromarray(q.astype('uint8')); a = im.astype(float); lum = a @ [.3, .59, .11]; r = np.random.default_rng(zlib.crc32(key.encode())); got = []; seen = np.zeros((H, W), bool)
    green = (a[..., 1] > a[..., 2] + 14) & (a[..., 1] > a[..., 0] + 6); leaf = blur(green * 255, 2.2) / 255; warm = a[..., 0] > a[..., 2] + 70
    for x, y, w, h, n, *small in boxes:
        near = h > .15 and not small; k = 17 if near else 9
        # 좁고 어두운 곳만 메워 본 밝기(벽의 밝기)와 견준다. 넓은 그늘은 메워지지 않아 창으로 치지 않는다
        x0, y0, x1, y1 = int(x * W), int(y * H), min(int((x + w) * W), W), min(int((y + h) * H), H); cells = []; u0, v0, u1, v1 = max(x0 - 40, 0), max(y0 - 40, 0), min(x1 + 40, W), min(y1 + 40, H)
        l = lum[v0:v1, u0:u1]; wall = np.asarray(pic(l).filter(ImageFilter.MaxFilter(k)).filter(ImageFilter.MinFilter(k))).astype(float); gap = (wall - l) / np.maximum(wall, 1); bar = (l - np.asarray(pic(l).filter(ImageFilter.MinFilter(5)).filter(ImageFilter.MaxFilter(5)))) / np.maximum(wall, 1); top = 16 if near else 8
        ok = np.zeros(l.shape, bool); ok[y0 - v0:y1 - v0, x0 - u0:x1 - u0] = True; ok &= (wall > 70) & ((leaf < .3) & land & ~seen & ~warm)[v0:v1, u0:u1]
        # 벽이 초록이면 숲이나 옥상이다
        side = [np.asarray(pic(a[v0:v1, u0:u1, c]).filter(ImageFilter.MaxFilter(k)).filter(ImageFilter.MinFilter(k))).astype(float) for c in range(3)]; ok &= ~((side[1] > side[0] + 9) & (side[1] > side[2] - 12)) & ~((side[1] > side[0] + 45) & (side[1] < 190))
        if not near: q = a[v0:v1, u0:u1]; ok &= ~((q[..., 1] > q[..., 0] + 12) & (q[..., 1] > q[..., 2] - 4))
        # 유리는 벽보다 푸르거나 아주 어둡다. 회색 벽과 그늘은 뺀다
        q = a[v0:v1, u0:u1]; blue = q[..., 2] - q[..., 0]; ok &= (blue > side[2] - side[0] + (18 if near else 4)) | (l < 58)
        # 옆 창과 붙어 있으면 조금씩 더 엄하게 재어 창살에서 나눈다
        for cut, thin in (((.2, 1), (.27, 1), (.34, 1), (.41, 1), (.48, 1), (.55, 1), (.2, .12), (.2, .08), (.2, .05), (.26, .04), (.32, .03)) if near else ((.17, 1), (.22, 1), (.27, 1), (.34, 1), (.41, 1), (.2, .08), (.2, .05))):
            now = ok & (gap > cut) & (bar < thin); ok = np.zeros_like(ok)
            for j, i in np.argwhere(now):
                if not now[j, i]: continue
                part = [(j, i)]; now[j, i] = False
                for v, u in part:
                    for q, s in ((v + 1, u), (v - 1, u), (v, u + 1), (v, u - 1)):
                        if 0 <= q < now.shape[0] and 0 <= s < now.shape[1] and now[q, s]: now[q, s] = False; part.append((q, s))
                ys, xs = np.array(part).T; ww, hh = int(np.ptp(xs)) + 1, int(np.ptp(ys)) + 1
                if ww > top or hh > top + 2 or len(part) < .66 * ww * hh: ok[ys, xs] = True; continue
                if len(part) >= (12 if near else 4) and min(ww, hh) >= (3 if near else 2) and hh <= ww * 3 and ww <= hh * 2.5: cells.append((u0 + int(xs.min()), v0 + int(ys.min()), ww, hh)); seen[v0 + ys, u0 + xs] = True
        # 벽 전체가 유리라 창이 나뉘지 않는 고층은 유리면 안쪽에만 층을 맞춰 더한다
        if near and len(cells) < n * 1.5:
            hue = a[..., 2] - a[..., 0]; pane = (hue > 24) & (lum < 150) & (leaf < .15) & land & ~seen; more = []
            for j in range(y0, y1 - 5, 7):
                for i in range(x0, x1 - 4, 6):
                    if pane[max(j - 1, 0):j + 6, max(i - 1, 0):i + 5].mean() > .97: more.append((i, j, 4, 5))
            r.shuffle(more); cells += more[:int(n * 1.7) - len(cells)]
        r.shuffle(cells); got += cells[:int(n * 2.2)]
    r.shuffle(got); return got
def burning(im, boxes, key):
    """밤 그림에서 켜진 창을 찾는다. 앱은 밤이 깊으면 이 창들을 하나씩 끈다. 둘레보다 밝고 누런 작은 조각만 친다"""
    a = im.astype(float); lum = a @ [.3, .59, .11]; dim = np.asarray(Image.fromarray(lum.astype('uint8')).filter(ImageFilter.MinFilter(9)).filter(ImageFilter.GaussianBlur(2))).astype(float); hot = (a[..., 0] > 125) & (a[..., 0] > a[..., 2] + 28) & (lum > dim + 42); seen = ~hot; got = []
    for x, y, w, h, *_ in boxes:
        x0, y0, x1, y1 = int(x * W), int(y * H), min(int((x + w) * W), W), min(int((y + h) * H), H)
        for j, i in np.argwhere(~seen[y0:y1, x0:x1]) + [y0, x0]:
            if seen[j, i]: continue
            part = [(j, i)]; seen[j, i] = True
            for v, u in part:
                for q in ((v + 1, u), (v - 1, u), (v, u + 1), (v, u - 1)):
                    if y0 <= q[0] < y1 and x0 <= q[1] < x1 and not seen[q]: seen[q] = True; part.append(q)
            ys, xs = np.array(part).T; ww, hh = int(np.ptp(xs)) + 1, int(np.ptp(ys)) + 1
            if len(part) >= 5 and 2 <= ww <= 13 and 2 <= hh <= 13 and len(part) > .55 * ww * hh:
                # 창은 유리나 벽에 둘러싸여 있다. 잎과 담장 사이의 불빛은 뺀다
                rim = a[max(j - 4, 0):j + hh + 4, max(int(xs.min()) - 4, 0):int(xs.max()) + 5]; rim = rim[rim.sum(axis=2) < 330]
                if len(rim) < 12 or (rim[:, 1] > rim[:, 2] + 2).mean() > .4: continue
                got.append((max(int(xs.min()) - .5, 0), max(int(ys.min()) - .5, 0), ww + 1, hh + 1))
    np.random.default_rng(zlib.crc32(key.encode())).shuffle(got); return got
def one(row):
    k = row[0]; im = np.asarray(Image.open(out / f'{k}.webp').convert('RGB')); m = np.asarray(Image.open(out / f'{k}_m.webp').convert('LA').resize((W, H)))[..., 1] / 255; land = m > .5; lum = (im.astype(float) @ [.3, .59, .11]) / 255
    veg = (im[..., 1] > im[..., 2] / .58) & (im[..., 1] > im[..., 0] * .95); bare = 1 - .88 * blur(veg * 255, 2) / 255; light = np.zeros((H, W, 3)); lamps = []; reflect = float(row[2]) if row[3] == '1' else None; beam = ''
    wins = windows(im, land, [tuple(map(float, b.split(','))) for b in row[4].split(';') if b], k)
    # 밤 그림이 따로 있으면 불은 그림에 이미 켜져 있다. 움직이는 것(흐르는 무지갯빛, 등대)만 남긴다
    dark = (out / f'{k}_n.webp').exists()
    if dark: wins = burning(np.asarray(Image.open(out / f'{k}_n.webp').convert('RGB')), [tuple(map(float, b.split(','))) for b in row[4].split(';') if b], k); reflect = None
    for op, *a in spec.get(k, []):
        if dark and not (op == 'b' or op == 'c' and a[-2] == 'rainbow'): continue
        if op == 'r': reflect = float(a[0]); continue
        if op == 'b': beam = a[0]; continue
        if op == 'g':
            x, y = pt(a[0]); q = float(a[1]) * H; yy, xx = np.mgrid[:H, :W]; d = np.hypot(xx - x * W, yy - y * H) / q; light += (np.exp(-d * d * 1.4) * .55 + np.exp(-d * d * 22) * .9)[..., None] * rgb(a[2]); continue
        path = [pt(s) for s in a[:-2]]
        if op == 'c': lamps.append((path, a[-2], int(a[-1]))); continue
        if op == 's':
            # 다리의 줄: 네모 안에서 둘레보다 밝은 가는 선만 찾아 비춘다. 잎과 잔디는 뺀다
            s = Image.new('L', (W, H)); ImageDraw.Draw(s).polygon([(x * W, y * H) for x, y in path], fill=255); g = Image.fromarray(im.min(axis=2)); thin = im.min(axis=2) - np.asarray(g.filter(ImageFilter.MinFilter(7)).filter(ImageFilter.MaxFilter(7))).astype(float)
            # 줄이 뻗는 쪽(탑의 왼쪽이면 / 오른쪽이면 \\)으로 길게 이어진 것만 남긴다
            thin = np.clip((thin - 14) / 50, 0, 1); top = min(path, key=lambda q: q[1])[0]; way = 1 if sum(q[0] for q in path) / len(path) > top else -1; n = 17; best = np.zeros((H, W))
            for deg in range(24, 80, 4):
                e = np.deg2rad(deg); best = np.maximum(best, sum(np.roll(thin, (round(j * np.sin(e)), round(j * np.cos(e)) * way), (0, 1)) for j in range(-n, n + 1)) / (2 * n + 1))
            thin = np.clip((best - .45) / .25, 0, 1) * np.maximum(thin ** 1.5, .06) * (np.asarray(s) > 0); glow = blur(thin * 255, 2.2) / 255; light += np.clip(thin * .85 + glow * .22, 0, 1)[..., None] * rgb(a[-2]) * float(a[-1]); continue
        s = Image.new('L', (W, H)); ImageDraw.Draw(s).polygon([(x * W, y * H) for x, y in path], fill=255); s = blur(np.asarray(s), 2.5 if op != 'f' else 1.6) / 255 * m; s = s if op == 't' else s * bare; col = a[-2]
        c = np.array([[colorsys.hls_to_rgb((x / W - path[0][0]) / (max(q[0] for q in path) - path[0][0]) * .85 % 1, .68, 1) for x in range(W)]]) if col == 'rainbow' else rgb(col)
        light += (s * float(a[-1]) * ((.1 + .95 * lum ** 1.3) if op != 'f' else np.clip(.18 + 1.0 * lum + .012 * (lum * 255 - blur(lum * 255, 12)), 0, 1.3)))[..., None] * c
    if reflect:
        shine = light.copy()
        for x, y, w, h in wins[:len(wins) * 6 // 10]: shine[y:y + h, x:x + w] += rgb('ffd080')
        for path, col, n in lamps:
            for x, y in along(path, n): shine[int(min(y, .99) * H) - 1:int(y * H) + 2, int(min(x, .998) * W) - 1:int(x * W) + 2] += rgb('a0b0ff' if col == 'rainbow' else col)
        top = int(reflect * H); water = np.zeros((H, W, 3)); src = shine[:top][::-1]; n = min(H - top, top); water[top:top + n] = src[:n]; a = im.astype(float); wet = (a[..., 2] > a[..., 0] + 34) & (a[..., 2] >= a[..., 1] - 8); wet[:top] = False; sea = np.kron(wetland(im, reflect), np.ones((10, 15))) > 0; wet &= np.asarray(Image.fromarray((sea * 255).astype("uint8")).filter(ImageFilter.MaxFilter(15))) > 0
        # 물결에 위아래로 길게 번진다
        w2 = np.stack([np.asarray(Image.fromarray(np.clip(water[..., i] * 255, 0, 255).astype('uint8')).resize((W // 2, 22), Image.BOX).resize((W, H), Image.BICUBIC)).astype(float) / 255 for i in range(3)], -1)
        ripple = .72 + .28 * np.sin(np.arange(H) * 1.1)[:, None] * np.sin(np.arange(W) * .05 + np.arange(H)[:, None] * .3); light += (w2 * 1.5 + water * .16) * np.clip(1 - light.max(axis=2) * 5, 0, 1)[..., None] * (wet * ripple * np.clip(1.15 - (np.arange(H)[:, None] - top) / (H - top) * .9, 0, 1))[..., None]
    Image.fromarray(np.clip(light * 255, 0, 255).astype('uint8')).resize((750, 250), Image.LANCZOS).save(out / f'{k}_l.webp', quality=78, method=6)
    f = lambda v: f'{v:.4f}'.lstrip('0').rstrip('0') or '0'
    # 창틀이 남게 조금 안쪽만 비춘다
    if not dark: wins = [(x + e, y + e, w - 2 * e, h - 2 * e) for x, y, w, h in wins for e in [1 if min(w, h) >= 7 else .5 if min(w, h) >= 4 else 0]]
    row = row + [''] * (8 - len(row)); row[4] = ';'.join(f'{f(x / W)},{f(y / H)},{f(w / W)},{f(h / H)},1' for x, y, w, h in wins); row[6] = ';'.join(f'{c},' + ','.join(f(v) for q in along(p, n) for v in q) for p, c, n in lamps) + '@' + beam
    row = row[:8] + [''.join(f'{int("".join(map(str, x[20:68].astype(int))), 2):012x}' for x in wetland(im, float(row[2]), .5 if row[0] == 'w_kkeomeok' else .8)) if row[3] == '1' else '']
    return row
def wetland(im, line, full=.8):
    """물인 자리: 가로 100, 세로 50칸. 물빛인 칸이 넓게 이어진 곳만 친다(그늘진 바닥이나 파란 지붕을 뺀다)"""
    a = im.astype(float); r, g, b = a[..., 0], a[..., 1], a[..., 2]; c = ((b > r + 22) & (b > g - 14)).reshape(50, 10, 100, 15).mean(axis=(1, 3)) > full; c[:int(line * 50 + .999)] = False; out = np.zeros_like(c); seen = ~c
    for s in zip(*np.nonzero(c)):
        if seen[s]: continue
        q = [s]; seen[s] = True
        for y, x in q:
            for p in ((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)):
                if 0 <= p[0] < 50 and 0 <= p[1] < 100 and not seen[p]: seen[p] = True; q.append(p)
        if len(q) >= 60: out[tuple(zip(*q))] = True
    return out
def along(path, n):
    """길을 매끈하게 잇고 고르게 n곳을 찍는다"""
    p = np.array(path); 
    if len(p) > 2: t = np.arange(len(p)); fine = np.linspace(0, len(p) - 1, 200); q = np.vstack([p[0] * 2 - p[1], p, p[-1] * 2 - p[-2]]); i = np.minimum(fine.astype(int), len(p) - 2); u = (fine - i)[:, None]; a, b, c, d = q[i], q[i + 1], q[i + 2], q[i + 3]; p = .5 * (2 * b + (c - a) * u + (2 * a - 5 * b + 4 * c - d) * u ** 2 + (3 * b - a - 3 * c + d) * u ** 3)
    s = np.r_[0, np.cumsum(np.hypot(np.diff(p[:, 0]) * 3, np.diff(p[:, 1])))]; at = np.linspace(0, s[-1], n); return [(float(np.interp(v, s, p[:, 0])), float(np.interp(v, s, p[:, 1]))) for v in at]
if __name__ == '__main__':
    with multiprocessing.Pool(4) as p:
        # 같은 명소의 다른 그림. 앱에는 들지 않고 풍경 묶음의 more.txt가 된다
        extra = p.map(one, [r for r in more if r[0][0] != '!']); (here / 'more_index.txt').write_text(f'!이름|동네|땅|물|창문|자리|등@등대|이름|물인 자리|판 {REV}\n' + '\n'.join('|'.join(r) for r in extra) + '\n')
        if 'more' in sys.argv: sys.exit()
        done = p.map(one, [r for r in rows if r[0][0] != '!'])
    (app / 'index.txt').write_text(f'!이름|동네|땅|물|창문|자리|등@등대|이름|물인 자리(세로 50줄, 줄마다 가로 20~67칸)|판 {REV}\n' + '\n'.join('|'.join(r) for r in done) + '\n')
