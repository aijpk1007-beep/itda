"""풍경 그림을 앱에 넣을 꼴로 줄인다: python3 scene.py <그림들이 있는 폴더> [이름 ...]
scenes.txt의 이름마다 <이름>.png를 1500x500 webp로 줄이고, 하늘이 아닌 곳을 가리키는 마스크를 만든다. check.png로 마스크를 눈으로 확인한다."""
import sys, pathlib, multiprocessing
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / '../../app/src/main/assets/scene'; src = pathlib.Path(sys.argv[1])
# 줄에 매달려 땅에 닿지 않는 것
HANG = {'songdo': (1165, 200), 's_hanyang': (1480, 60), 's_ttukseom': (1440, 80), 's_magic': (1494, 155)}
GAPS = {'songdo', 'gwangan', 'harborbridge', 'geumbit', 'huinnyeoul', 'igidae',
        *('s_' + x for x in 'banghwa ttukseom acha hwarang dongjak seongsan wcbridge magic dongnim seoulsup hanyang peace olybridge museum railbridge station yongma kyunghee'.split())}
# 하늘빛이 옆으로 많이 달라지는 그림
WIDE = {'s_hwarang', 's_ttukseom', 's_kyunghee', 's_museum', 's_olybridge', 's_hanyang'}
rows = [l.strip().split('|') for l in open(here / 'scenes.txt') if l.strip() and l[0] != '!']; only = sys.argv[2:]; rows = [r for r in rows if not only or r[0] in only]
def one(r):
    key, area, line, *more = r
    x0, x1 = map(int, more[3].split('-')) if len(more) > 3 else (5, 260)
    f = src / f'{key}.png'
    if not f.exists(): print('없음', key); return None
    im = Image.open(f).convert('RGB'); assert abs(im.width / im.height - 3) < .02, (key, im.size); im = im.resize((1500, 500), Image.LANCZOS); im.save(out / f'{key}.webp', quality=84, method=6)
    a = np.asarray(im).astype(int); end = int(float(line) * 500); tone = np.median(a[:, x0:x1], axis=1)[:, None]
    # 재는 칸에서 하늘이 먼저 끝나면 마지막 하늘빛을 이어 쓴다
    for y in range(200, end):
        if np.abs(tone[y] - tone[y - 1]).max() > 14: tone[y:] = tone[y - 1]; break
    sky = np.abs(a - tone).max(axis=2) < (72 if key in WIDE else 56 if key == 's_magic' else 46); sky[end:] = False
    i = Image.fromarray((sky * 255).astype('uint8')).copy(); ImageDraw.floodfill(i, ((x0 + x1) // 2, 10), 128)
    # 다리의 줄이나 가지 사이로 보이는 하늘. 하늘빛인 넓은 조각은 하늘로 친다
    while key in GAPS and (left := np.argwhere(np.asarray(Image.fromarray(((np.asarray(i) == 255) * 255).astype('uint8')).filter(ImageFilter.MinFilter(7))) == 255)).size:
        y, x = left[0]; ImageDraw.floodfill(i, (int(x), int(y)), 128)
    i = Image.fromarray(((np.asarray(i) != 128) * 255).astype('uint8')).filter(ImageFilter.MedianFilter(3)); q = np.asarray(i).copy(); q[end:] = 255
    # 구름은 땅에 이어지지 않으니 하늘로 돌린다
    i = Image.fromarray(q).copy(); ImageDraw.floodfill(i, (10, 480), 128)
    if key in HANG: at = np.argwhere(q == 255); y, x = at[np.argmin(np.hypot(at[:, 1] - HANG[key][0], at[:, 0] - HANG[key][1]))]; ImageDraw.floodfill(i, (int(x), int(y)), 128)
    land = Image.fromarray(((np.asarray(i) == 128) * 255).astype('uint8')).resize((750, 250), Image.LANCZOS)
    Image.merge('LA', (Image.new('L', land.size, 0), land)).save(out / f'{key}_m.webp', lossless=True, method=6)
    v = im.resize((900, 300)); return (Image.composite(Image.new('RGB', v.size, (255, 40, 40)), v, land.resize(v.size).point(lambda x: x // 2)))
with multiprocessing.Pool(4) as p: tiles = [x for x in p.map(one, rows) if x]
sheet = Image.new('RGB', (1800, 300 * ((len(tiles) + 1) // 2)))
for n, t in enumerate(tiles): sheet.paste(t, (n % 2 * 900, n // 2 * 300))
sheet.save(src / 'check.png'); (out / 'index.txt').write_text(open(here / 'scenes.txt').read())
