"""풍경 그림을 앱에 넣을 꼴로 줄인다: python3 scene.py <그림들이 있는 폴더>
scenes.txt의 이름마다 <이름>.png를 1500x500 webp로 줄이고, 하늘이 아닌 곳을 가리키는 마스크를 만든다. check.png로 마스크를 눈으로 확인한다."""
import sys, pathlib
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / '../../app/src/main/assets/scene'; src = pathlib.Path(sys.argv[1])
rows = [l.strip().split('|') for l in open(here / 'scenes.txt') if l.strip() and l[0] != '!']; tiles = []
for key, area, line, *_ in rows:
    f = src / f'{key}.png'
    if not f.exists(): print('없음', key); continue
    im = Image.open(f).convert('RGB'); assert abs(im.width / im.height - 3) < .02, (key, im.size); im = im.resize((1500, 500), Image.LANCZOS); im.save(out / f'{key}.webp', quality=84, method=6)
    a = np.asarray(im).astype(int); end = int(float(line) * 500); tone = np.median(a[:, 5:260], axis=1)[:, None]
    sky = np.abs(a - tone).max(axis=2) < 46; sky[end:] = False
    i = Image.fromarray((sky * 255).astype('uint8')).copy(); ImageDraw.floodfill(i, (10, 10), 128)
    i = Image.fromarray(((np.asarray(i) != 128) * 255).astype('uint8')).filter(ImageFilter.MedianFilter(3)); q = np.asarray(i).copy(); q[end:] = 255
    # 구름은 땅에 이어지지 않으니 하늘로 돌린다
    i = Image.fromarray(q).copy(); ImageDraw.floodfill(i, (10, 480), 128); land = Image.fromarray(((np.asarray(i) == 128) * 255).astype('uint8')).resize((750, 250), Image.LANCZOS)
    Image.merge('LA', (Image.new('L', land.size, 0), land)).save(out / f'{key}_m.webp', lossless=True, method=6)
    v = im.resize((900, 300)); tiles.append(Image.composite(Image.new('RGB', v.size, (255, 40, 40)), v, land.resize(v.size).point(lambda x: x // 2)))
sheet = Image.new('RGB', (900, 300 * len(tiles)))
for n, t in enumerate(tiles): sheet.paste(t, (0, 300 * n))
sheet.save(src / 'check.png'); (out / 'index.txt').write_text(open(here / 'scenes.txt').read())
