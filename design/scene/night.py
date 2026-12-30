"""받은 밤 그림을 앱에 넣는다: python3 night.py <밤 그림이 있는 폴더> [이름 ...]  scene.py 다음, lights.py 앞에 돌린다. cv2가 있어야 한다.
파일 이름은 <이름>_...으로 시작한다. 낮 그림과 몇 점씩 어긋난 곳을 낮 그림에 맞춰 바로잡고 <이름>_n.webp로 줄인다."""
import sys, pathlib, multiprocessing
import numpy as np, cv2
from PIL import Image
here = pathlib.Path(__file__).parent; out = here / '../../app/src/main/assets/scene'; W, H = 1500, 500
def lines(im):
    """밝기와 상관없이 윤곽만 남긴다"""
    g = np.log(cv2.GaussianBlur(cv2.cvtColor(im, cv2.COLOR_RGB2GRAY), (0, 0), 1.5).astype(np.float32) + 12); e = np.hypot(cv2.Sobel(g, 5, 1, 0), cv2.Sobel(g, 5, 0, 1)); return np.minimum(e, np.percentile(e, 97)).astype(np.float32)
def drift(a, b):
    """칸마다 b가 a에서 얼마나 밀렸는지. 또렷이 맞는 칸만 믿는다"""
    got = []; T = 16
    for y in range(30, H - 60, 30):
        for x in range(20, W - 100, 40):
            p = a[y:y + 60, x:x + 90]
            if p.std() < .1: continue
            q = b[max(y - T, 0):y + 60 + T, max(x - T, 0):x + 90 + T]; r = cv2.matchTemplate(q, p, cv2.TM_CCOEFF_NORMED); _, v, _, m = cv2.minMaxLoc(r); dx, dy = m[0] - min(x, T), m[1] - min(y, T); r = r.copy(); cv2.circle(r, m, 5, -1, -1)
            if v > .5 and v - r.max() > .06 and np.hypot(dx, dy) < 13: got.append((x + 45, y + 30, dx, dy, (v - .4) * p.std()))
    return np.array(got).reshape(-1, 5)
def one(a):
    cv2.setNumThreads(1); key, f = a; day = np.asarray(Image.open(out / f'{key}.webp').convert('RGB')); im = Image.open(f).convert('RGB'); assert abs(im.width / im.height - 3) < .02, (key, im.size); n = np.asarray(im.resize((W, H), Image.LANCZOS)); e = lines(day)
    before = drift(e, lines(n)); big = ''
    if len(before) < 6:
        # 그림이 통째로 밀렸다. 큰 윤곽으로 먼저 옮긴다
        a, b = cv2.GaussianBlur(e, (0, 0), 3), cv2.GaussianBlur(lines(n), (0, 0), 3); best = max(((float(np.corrcoef(a[80:420, 80:1420].ravel(), b[80 + y:420 + y, 80 + x:1420 + x].ravel())[0, 1]), x, y) for y in range(-60, 61, 3) for x in range(-30, 31, 3)), key=lambda t: t[0])
        m = np.float32([[1, 0, best[1]], [0, 1, best[2]]]); _, m = cv2.findTransformECC(a, b, m, cv2.MOTION_AFFINE, (3, 200, 1e-6), None, 5); n = cv2.warpAffine(n, m, (W, H), flags=cv2.INTER_LANCZOS4 | cv2.WARP_INVERSE_MAP, borderMode=cv2.BORDER_REPLICATE); big = f' (통째로 {best[1]}, {best[2]} 옮김 {m.round(3).tolist()})'
    yy, xx = np.mgrid[:H, :W].astype(np.float32); mx = np.zeros((H, W), np.float32); my = mx.copy()
    for wide in (160, 70):
        d = drift(e, lines(cv2.remap(n, xx + mx, yy + my, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)))
        if len(d) < 6: break
        # 둘레와 따로 노는 칸은 잘못 맞은 것이다
        keep = [i for i, q in enumerate(d) if (lambda z: len(z) > 1 and np.hypot(*(np.median(z[:, 2:4], 0) - q[2:4])) < 3)(d[np.hypot(d[:, 0] - q[0], d[:, 1] - q[1]) < 130])]; d = d[keep]; s = np.zeros((3, H // 5, W // 5), np.float32)
        for x, y, dx, dy, w in d: s[:, int(y) // 5, int(x) // 5] += np.float32([w * dx, w * dy, w])
        b = [cv2.GaussianBlur(s[i], (0, 0), wide / 5) for i in range(3)]; q = b[2] + 2e-6; mx += cv2.resize(b[0] / q, (W, H), interpolation=cv2.INTER_CUBIC); my += cv2.resize(b[1] / q, (W, H), interpolation=cv2.INTER_CUBIC)
    done = cv2.remap(n, xx + mx, yy + my, cv2.INTER_LANCZOS4, borderMode=cv2.BORDER_REPLICATE); after = drift(e, lines(done)); far = lambda d: '%.1f/%.1f' % tuple(np.percentile(np.hypot(d[:, 2], d[:, 3]), (50, 90))) if len(d) else '-'
    Image.fromarray(done).save(out / f'{key}_n.webp', quality=82, method=6); return f'{key}: {far(before)} -> {far(after)}, 가장 크게 {np.hypot(mx, my).max():.1f}{big}'
if __name__ == '__main__':
    keys = [l.split('|')[0] for l in open(here / 'scenes.txt') if l.strip() and l[0] != '!']; jobs = []
    for f in sorted(pathlib.Path(sys.argv[1]).iterdir()):
        k = max((k for k in keys if f.stem.startswith(k + '_')), key=len, default=None)
        if k and (not sys.argv[2:] or k in sys.argv[2:]): jobs.append((k, f))
    with multiprocessing.Pool(4) as p: print(*p.imap(one, jobs), sep='\n')
