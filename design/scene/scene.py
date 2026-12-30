"""풍경 그림을 앱에 넣을 꼴로 줄인다: python3 scene.py <그림들이 있는 폴더> [이름 ...]
scenes.txt의 이름마다 <이름>.png를 1500x500 webp로 줄이고, 하늘이 아닌 곳을 가리키는 마스크를 만든다. check.png로 마스크를 눈으로 확인한다."""
import sys, pathlib, multiprocessing
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / '../../app/src/main/assets/scene'; src = pathlib.Path(sys.argv[1])
# 줄에 매달려 땅에 닿지 않는 것
HANG = {'songdo': (1165, 200), 's_hanyang': (1480, 60), 's_ttukseom': (1440, 80), 's_magic': (1494, 155)}
GAPS = {'songdo', 'gwangan', 'harborbridge', 'geumbit', 'huinnyeoul', 'igidae',
        *('s_' + x for x in 'banghwa ttukseom acha hwarang dongjak seongsan wcbridge magic dongnim seoulsup hanyang peace olybridge museum railbridge station yongma kyunghee'.split()),
        *('j_' + x for x in 'sinchang woljeong hamdeok gimnyeong jeongbang oedolgae soesokkak saeyeon worldcup camellia'.split())}
# 줄이 촘촘한 다리(밤 그림이 있는 곳): 줄이 있는 자리
CORDS = {'harborbridge': [[(918, 3), (914, 46), (838, 162), (1112, 162), (962, 40), (958, 3)], [(788, 98), (770, 162), (838, 162), (810, 98)]]}
# 하늘빛이 옆으로 많이 달라지는 그림
WIDE = {'s_hwarang', 's_ttukseom', 's_kyunghee', 's_museum', 's_olybridge', 's_hanyang', 'j_halla', 'j_jusang', 'j_soesokkak', 'j_camellia'}
# 사이의 하늘을 이 높이 위에서만 찾는다(아래의 흰 벽과 폭포를 하늘로 치지 않게)
ABOVE = {'j_jeongbang': .28, 'j_woljeong': .2, 'j_saeyeon': .62, 'j_oedolgae': .16, 'j_camellia': .3}
# 하늘빛과 비슷해도 땅인 곳
LAND = {'j_saeyeon': [[(1243, 4), (1280, 43), (1313, 90), (1337, 133), (1353, 177), (1363, 227), (1364, 267), (1363, 307), (1312, 297), (1320, 247), (1322, 207), (1317, 160), (1303, 110), (1280, 63)],
                      [(1243, 4), (1263, 43), (1275, 83), (1277, 160), (1270, 233), (1247, 307), (1213, 347), (1287, 300), (1295, 253), (1298, 207), (1297, 150), (1290, 100), (1280, 63)]]}
rows = [l.strip().split('|') for l in open(here / 'scenes.txt') if l.strip() and l[0] != '!']; only = sys.argv[2:]; rows = [r for r in rows if not only or r[0] in only]
def one(r):
    key, area, line, *more = r
    x0, x1 = map(int, more[3].split('-')) if len(more) > 3 and more[3] else (5, 260)
    f = src / f'{key}.png'
    if not f.exists(): print('없음', key); return None
    im = Image.open(f).convert('RGB'); assert abs(im.width / im.height - 3) < .02, (key, im.size); im = im.resize((1500, 500), Image.LANCZOS); im.save(out / f'{key}.webp', quality=84, method=6)
    # 밤 그림이 따로 있으면(<이름>_n.png, 낮과 같은 구도) 밤에는 그것을 쓴다
    if (n := src / f'{key}_n.png').exists(): Image.open(n).convert('RGB').resize((1500, 500), Image.LANCZOS).save(out / f'{key}_n.webp', quality=86, method=6)
    # 하늘이 없는 곳은 모두 땅으로 친다
    if more[0] == '2': Image.merge('LA', (Image.new('L', (750, 250), 0), Image.new('L', (750, 250), 255))).save(out / f'{key}_m.webp', lossless=True, method=6); return im.resize((900, 300))
    a = np.asarray(im).astype(int); end = 500 if key == 'j_camellia' else int(float(line) * 500); tone = np.median(a[:, x0:x1], axis=1)[:, None]
    # 재는 칸에서 하늘이 먼저 끝나면 마지막 하늘빛을 이어 쓴다
    for y in range(90, end):
        if np.abs(tone[y] - tone[y - 1]).max() > 14: tone[y:] = tone[y - 1]; break
    sky = np.abs(a - tone).max(axis=2) < (np.where(np.arange(500)[:, None] < 80, 72, 46) if key == 'j_oedolgae' else 72 if key in WIDE else 56 if key == 's_magic' else 46); sky[end:] = False; wall = Image.new('L', im.size); [ImageDraw.Draw(wall).polygon(z, fill=255) for z in LAND.get(key, [])]; sky[np.asarray(wall) > 0] = False
    i = Image.fromarray((sky * 255).astype('uint8')).copy(); ImageDraw.floodfill(i, ((x0 + x1) // 2, 10), 128)
    # 다리의 줄이나 가지 사이로 보이는 하늘. 하늘빛인 넓은 조각은 하늘로 친다
    top = int(ABOVE.get(key, 1) * 500)
    while key in GAPS and (left := np.argwhere(np.asarray(Image.fromarray(((np.asarray(i) == 255) * 255).astype('uint8')).filter(ImageFilter.MinFilter(7)))[:top] == 255)).size:
        y, x = left[0]; ImageDraw.floodfill(i, (int(x), int(y)), 128)
    i = Image.fromarray(((np.asarray(i) != 128) * 255).astype('uint8')).filter(ImageFilter.MedianFilter(3)); q = np.asarray(i).copy(); q[end:] = 255
    # 구름은 땅에 이어지지 않으니 하늘로 돌린다
    i = Image.fromarray(q).copy(); ImageDraw.floodfill(i, (10, 480) if key != 'j_camellia' else (700, 480), 128)
    # 구름이 없는 그림이면 떨어진 것(멀리 있는 바람개비, 물보라)도 땅이다
    if key.startswith('j_'): i = Image.fromarray(np.where(q == 255, 128, 0).astype('uint8'))
    if key in HANG: at = np.argwhere(q == 255); y, x = at[np.argmin(np.hypot(at[:, 1] - HANG[key][0], at[:, 0] - HANG[key][1]))]; ImageDraw.floodfill(i, (int(x), int(y)), 128)
    q = (np.asarray(i) == 128) * 255.
    if key in CORDS:
        # 줄 사이로 비치는 하늘을 걷고 줄만 옅게 남긴다. 낮과 밤 그림에서 둘레의 하늘보다 밝은 가는 선을 찾는다
        ink = np.zeros_like(q)
        def bare(p): return np.asarray(p.filter(ImageFilter.MinFilter(7)).filter(ImageFilter.MaxFilter(7))).astype(float)
        back = np.stack([bare(c) for c in im.split()], -1); air = (back[..., 2] - back[..., 0] > 62) & (back[..., 2] > 190) & (a[..., 2] - a[..., 0] > 18)
        for f, lo, hi in ((im, 14, 60), (Image.open(out / f'{key}_n.webp').convert('RGB'), 16, 60)):
            r = f.split()[0]; ink = np.maximum(ink, np.clip((np.asarray(r) - bare(r) - lo) / (hi - lo), 0, 1) * 255)
        box = Image.new('L', im.size); [ImageDraw.Draw(box).polygon(z, fill=255) for z in CORDS[key]]; q = np.where((np.asarray(box) > 0) & air, ink, q)
    land = Image.fromarray(q.astype('uint8')); land = land.filter(ImageFilter.GaussianBlur(.5)) if key in CORDS else land.resize((750, 250), Image.LANCZOS)
    Image.merge('LA', (Image.new('L', land.size, 0), land)).save(out / f'{key}_m.webp', lossless=True, method=6)
    v = im.resize((900, 300)); return (Image.composite(Image.new('RGB', v.size, (255, 40, 40)), v, land.resize(v.size).point(lambda x: x // 2)))
with multiprocessing.Pool(4) as p: tiles = [x for x in p.map(one, rows) if x]
sheet = Image.new('RGB', (1800, 300 * ((len(tiles) + 1) // 2)))
for n, t in enumerate(tiles): sheet.paste(t, (n % 2 * 900, n // 2 * 300))
sheet.save(src / 'check.png')  # 이어서 lights.py를 돌려 밤의 빛과 index.txt를 만든다
