"""명소의 진짜 자리와 모양을 만든다: python3 places.py <지도 자료 폴더>  그다음 lights.py를 돌린다.
places.txt(고른 것)를 읽어 앱의 where.txt를 쓰고, scenes.txt의 자리를 모양의 가운데로 고친다.

지도 자료는 Overture Maps 2026-12-16.0에서 한국만 받은 land_use, water, land, infrastructure의 parquet이다. 부산은 이름 있는 건물(buildings/building)도 받았다.
이 자료는 OpenStreetMap에서 왔다. © OpenStreetMap 기여자, ODbL 1.0 (openstreetmap.org/copyright). where.txt도 같은 조건이다."""
import sys, re, math, pathlib, numpy as np, shapely, pyarrow.parquet as pq
from shapely.ops import unary_union, nearest_points
here = pathlib.Path(__file__).parent; out = here / '../../app/src/main/assets/scene/where.txt'; src = pathlib.Path(sys.argv[1])
nz = lambda s: re.sub(r"[\s·\-()\[\],.’']", '', s or '')
want = {l.split('|')[0]: l.strip().split('|') for l in open(here / 'places.txt') if l.strip() and l[0] != '!'}
names = {nz(s[1:].partition('@')[0]) for w in want.values() for s in w[2].split(';') if s[0] == '='}
by = {}
for t in ('land_use', 'water', 'land', 'infrastructure'):
    d = pq.read_table(src / f'{t}.parquet', columns=['names', 'class', 'geometry']); g = d['geometry']
    for i, (n, c) in enumerate(zip(d['names'].to_pylist(), d['class'].to_pylist())):
        for k in {nz(n['primary']), *(nz(v) for l, v in n.get('common') or [] if l == 'ko')} & names: by.setdefault(k, []).append((c, shapely.from_wkb(g[i].as_py())))
# 건물은 넓은 곳의 이름과 겹치지 않게 갈래를 building이라고 적은 것만 찾는다(busan_building.parquet: 부산의 이름 있는 건물)
if (src / 'busan_building.parquet').exists():
    d = pq.read_table(src / 'busan_building.parquet', columns=['names', 'geometry'])
    for n, g in zip(d['names'].to_pylist(), d['geometry']):
        if (k := nz(n['primary'])) in names: by.setdefault(k, []).append(('building', shapely.from_wkb(g.as_py())))
def simple(g, la):
    c = math.cos(math.radians(la)); g = shapely.transform(g, lambda p: np.column_stack((p[:, 0] * 111 * c, p[:, 1] * 111))); back = lambda p: np.column_stack((p[:, 0] / 111 / c, p[:, 1] / 111))
    if g.geom_type.endswith('Polygon'):
        g = unary_union([shapely.make_valid(shapely.Polygon(p.exterior)) for p in getattr(g, 'geoms', [g])]); l = [p for p in getattr(g, 'geoms', [g]) if p.geom_type == 'Polygon']; big = max(p.area for p in l)
        return [('A', back(np.array(p.simplify(.02 if g.area < 4 else .05).exterior.coords)[:-1])) for p in l if p.area > big * .02]
    if 'Line' in g.geom_type: return [('L', back(np.array(p.simplify(.03).coords))) for p in getattr(g, 'geoms', [g])]
    return [('P', back(np.array(g.coords)))]
rows = open(here / 'scenes.txt').read().split('\n'); text = ['!이름|둘레(km)|모양: P 자리, L 길, A 넓은 곳. 위도,경도. 지도 자료 © OpenStreetMap 기여자(ODbL), Overture Maps']
for i, l in enumerate(rows):
    r = l.split('|')
    if l[:1] == '!' or len(r) < 6 or ',' not in r[5]: continue
    if r[0] not in want: print('places.txt에 없다', r[0]); continue
    q = r[5].split(','); la, lo = map(float, q[:2]); shapes = []
    for s in want[r[0]][2].split(';'):
        if s[0] == '=':
            n, _, c = s[1:].partition('@'); hit = [g for k, g in by.get(nz(n), []) if (k == c if c else g.geom_type.endswith('Polygon') and k != 'building') and abs(sum(g.bounds[1::2]) / 2 - la) < .06 and abs(sum(g.bounds[::2]) / 2 - lo) < .07]
            if not hit: print('지도에 없다', r[0], s)
            for g in hit: shapes += simple(g, la)
        else: p = np.array([[float(x) for x in z.split(',')][::-1] for z in s.split('>')]); shapes.append(('L' if len(p) > 1 else 'P', p))
    all_ = unary_union([shapely.Polygon(p) if t == 'A' else shapely.LineString(p) if t == 'L' else shapely.Point(p[0]) for t, p in shapes]); c = nearest_points(all_, all_.centroid)[0]
    r[5] = ','.join([f'{c.y:.4f}', f'{c.x:.4f}'] + q[2:]); rows[i] = '|'.join(r)
    text.append(f"{r[0]}|{want[r[0]][1]}|" + ';'.join(t + ' '.join(f'{y:.4f},{x:.4f}' for x, y in p) for t, p in shapes))
open(here / 'scenes.txt', 'w').write('\n'.join(rows)); open(out, 'w').write('\n'.join(text) + '\n')
