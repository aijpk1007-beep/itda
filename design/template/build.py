"""무엇을 할지 고르는 이음판 시안: python3 build.py (그림은 앱의 풍경 그림, 지도는 design/relief의 땅 모양, shapely가 있어야 한다)"""
import base64, io, json, pathlib
from PIL import Image
here = pathlib.Path(__file__).parent; A = here / '../../app/src/main/assets/scene'; B = here / '../scene/pic'; J = {}; P = {}
for l in (A / 'index.txt').read_text().split('\n'):
    f = l.split('|')
    if len(f) < 8 or not f[1].startswith('제주') or not f[5]: continue
    p = next((d / f'{f[0]}.webp' for d in (B, A) if (d / f'{f[0]}.webp').exists()), None)
    if p is None or f[0] in ('j_airport', 'j_aqua', 'j_worldcup'): continue
    y, x = map(float, f[5].split(',')[:2]); J[f[0]] = dict(n=f[7].strip(), t=f[1].split(' ')[1], x=x, y=y)
    b = io.BytesIO(); im = Image.open(p).convert('RGB'); im = im.crop((im.width // 3, 0, im.width, im.height)); im.resize((230, 230 * im.height // im.width), Image.LANCZOS).save(b, 'WEBP', quality=68); P[f[0]] = 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
from shapely.geometry import Polygon
from shapely.ops import unary_union
K = .8085; Z = json.loads((here / '../relief/zones.json').read_text())['z']['제주']  # 바닷가의 굴곡은 남기고 모서리만 굴린다
G = [Polygon([(r[i] * K, -r[i + 1]) for i in range(0, len(r), 2)]).buffer(0) for r in Z if len(r) > 7]
G = unary_union([g for g in G if g.area > 20000 and g.centroid.y > -336500]).simplify(18).buffer(45).buffer(-90).buffer(60)
G = [g for g in getattr(G, 'geoms', [G]) if g.area > 20000]; R = [[round(v) for p in g.exterior.simplify(6).coords for v in p] for g in G]
xs = [v for r in R for v in r[::2]]; ys = [v for r in R for v in r[1::2]]
m = 560; box = f'{min(xs) - m} {min(ys) - m} {max(xs) - min(xs) + 2 * m} {max(ys) - min(ys) + 2 * m}'
d = ''.join('M' + 'L'.join(f'{r[i]} {r[i + 1]}' for i in range(0, len(r), 2)) + 'Z' for r in R)
W = [f for f in (l.split('|') for l in (A / 'plain.txt').read_text().split('\n')) if len(f) > 5 and f[2].startswith('제주') and f[3] in ('박물관', '미술관', '수족관')]
W = [[f[1].replace('(제주)', ''), float(f[4]), float(f[5])] for f in W]
t = (here / 'page.html').read_text()
for k, v in (('LIB', json.loads((here / 'lib.json').read_text())), ('RAIN', W), ('PICS', P), ('JEJU', J), ('LAND', dict(d=d, box=box))): t = t.replace(f'/*{k}*/', json.dumps(v, ensure_ascii=False))
(here / 'index.html').write_text(t); print(len(t) // 1000, 'KB', len(J), box)
