"""공용 그림을 앱이 쓰는 꼴로 줄이고 묶음을 만든다: python3 common.py <그림 폴더> <묶음을 둘 폴더>
common.txt의 줄마다 폴더에서 `*<받은 이름>_낮.*`을 찾아 1500x500 webp와 하늘 마스크, 밤의 빛을 pic에 만든다. 있으면 `_밤`은 _n, `_비`는 _r, `_눈`은 _s가 된다(낮과 같은 구도).
수채화라 하늘이 옅고 종이결이 있다. 줄마다 왼쪽의 하늘빛을 재고, 맨 위에서 이어진 곳만 하늘로 친다. check.png로 마스크를 눈으로 본다."""
import sys, pathlib, zipfile, multiprocessing
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / 'pic'; src = pathlib.Path(sys.argv[1]); to = pathlib.Path(sys.argv[2]); sys.argv = sys.argv[:1]; sys.path.insert(0, str(here))
import lights
REV = 80; W, H = 1500, 500
rows = [l.rstrip('\n').split('|') for l in open(here / 'common.txt') if l.strip() and l[0] != '!']
# 옅은 건물이 하늘과 비슷한 그림은 더 엄하게 가른다. 하늘빛이 옆으로 달라지면 조금 너그럽게
TIGHT = {}
def find(name, tail): return next((f for f in sorted(src.rglob(f'*_{name}_{tail}.*'))), None)
def one(r):
    key, name, line, water, boxes = r; f = find(name, '낮')
    if f is None: return None
    for tail, end in (('낮', ''), ('밤', '_n'), ('비', '_r'), ('눈', '_s')):
        if p := find(name, tail): im = Image.open(p).convert('RGB'); assert abs(im.width / im.height - 3) < .02, (key, tail, im.size); im.resize((W, H), Image.LANCZOS).save(out / f'{key}{end}.webp', quality=78, method=6)
    im = Image.open(f).convert('RGB').resize((W, H), Image.LANCZOS); a = np.asarray(im.filter(ImageFilter.GaussianBlur(1.2))).astype(float); end = int(float(line) * H)
    # 줄마다의 하늘빛. 왼쪽 절반에서 재고 위아래로 고르게 한다
    tone = np.median(a[:, 20:600], axis=1); pad = np.pad(tone, ((12, 12), (0, 0)), 'edge'); tone = np.stack([np.convolve(pad[:, c], np.ones(25) / 25, 'valid') for c in range(3)], 1)
    # 땅이 시작하는 곳의 위 30점에서는 산과 나무가 섞이니 그 위의 빛을 이어 쓴다
    tone[end - 50:] = tone[end - 50]
    # 오른쪽으로 갈수록 달라지는 빛은 맨 위 80줄에서 잰다
    side = np.median(a[:80], axis=0); side = np.stack([np.convolve(np.pad(side[:, c], 60, 'edge'), np.ones(121) / 121, 'valid') for c in range(3)], 1); side = np.where((side[:, 2:] - side[:, :1] > 14), side - np.median(side[:600], axis=0), 0)
    d = np.abs(a - tone[:, None] - side[None] * .6); sky = (d.max(axis=2) < TIGHT.get(key, 15)) & (a[..., 2] > a[..., 0] + 8); sky[end:] = False
    # 종이결로 생긴 작은 구멍은 메운다
    m = Image.fromarray((sky * 255).astype('uint8')).filter(ImageFilter.MaxFilter(3)).filter(ImageFilter.MinFilter(3)).copy(); ImageDraw.floodfill(m, (10, 5), 128); q = np.asarray(m) == 128
    # 잎과 줄 사이로 보이는 하늘
    hole = (np.asarray(m) == 255) & (d.max(axis=2) < 11); q = q | hole
    land = Image.fromarray(((~q) * 255).astype('uint8')); land = Image.fromarray(np.where(np.asarray(land.filter(ImageFilter.MinFilter(5)).filter(ImageFilter.MaxFilter(7))) > 0, np.asarray(land), 0).astype('uint8')).filter(ImageFilter.GaussianBlur(1)).resize((750, 250), Image.LANCZOS)
    Image.merge('LA', (Image.new('L', land.size, 0), land)).save(out / f'{key}_m.webp', lossless=True, method=6)
    row = lights.one([key, '공용', line, water, boxes, '', '', '']); v = im.resize((750, 250)); return '|'.join(row), Image.composite(Image.new('RGB', v.size, (255, 40, 40)), v, land.point(lambda x: x // 2)), v
if __name__ == '__main__':
    with multiprocessing.Pool(4) as p: done = p.map(one, rows)
    left = [r[1] for r, d in zip(rows, done) if d is None]; rows = [r for r, d in zip(rows, done) if d]; done = [d for d in done if d]
    sheet = Image.new('RGB', (1500, 250 * ((len(done) + 1) // 2))); [sheet.paste(d[1], (i % 2 * 750, i // 2 * 250)) for i, d in enumerate(done)]; sheet.save(to / 'check.png')
    name = '잇다 풍경 12 공용'; f = to / f'{name}.zip'
    with zipfile.ZipFile(f, 'w', zipfile.ZIP_STORED) as z:
        put = lambda n, b, how=zipfile.ZIP_DEFLATED: z.writestr(zipfile.ZipInfo(n, (2027, 1, 1, 0, 0, 0)), b, how)
        put('pack.txt', f'itda-scenery 1\nid common\nname {name}\nrev {REV}\n'); put('index.txt', f'!이름|동네|땅|물|창문|자리|등@등대|이름|물인 자리|판 {REV}\n' + '\n'.join(d[0] for d in done) + '\n'); put('where.txt', '!공용 그림은 자리가 없다\n')
        for r in rows:
            for t in ('', '_n', '_m', '_l', '_r', '_s'):
                if (p := out / f'{r[0]}{t}.webp').exists(): put(p.name, p.read_bytes(), zipfile.ZIP_STORED)
    print(f.name, len(rows), '장', round(f.stat().st_size / 1e6, 1), 'MB', '| 아직 없는 그림', left)
