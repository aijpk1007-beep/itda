"""땅 모양: 500m쯤(0.005도)마다 도시, 강, 산, 들판, 바다, 호수 가운데 하나를 정한다. ground.py <Overture land_cover> <water> <land> <나갈 파일>
land_cover는 ESA WorldCover 2020(CC BY 4.0), 물과 해안선은 © OpenStreetMap 기여자(ODbL). 모두 Overture Maps 2026-12-16.0에서 한국만 받은 parquet이다.
나가는 꼴: gzip(왼쪽, 아래(천분의 1도, int32), 칸(천분의 1도), 가로, 세로(int16) + 칸마다 한 바이트(0 모름, 1 도시, 2 강, 3 산, 4 들판, 5 바다, 6 호수). 아래 줄부터)"""
import sys, struct, gzip, numpy as np, shapely, pyarrow.parquet as pq, pyarrow.compute as pc
from PIL import Image, ImageDraw
W0, S0, W1, S1 = 125.0, 33.0, 131.0, 38.7; K = 1000; W, H = round((W1 - W0) * K), round((S1 - S0) * K); N = 5
def paint(polys, vals=None):
    """넓은 것부터 칠해 구멍 안의 작은 것이 위에 오게 한다"""
    im = Image.new('L', (W, H), 0); d = ImageDraw.Draw(im); polys = np.array(polys, object); a = shapely.area(polys)
    for i in np.argsort(-a):
        g = polys[i]; v = 1 if vals is None else vals[i]
        for p in getattr(g, 'geoms', [g]):
            if p.geom_type != 'Polygon': continue
            q = (np.asarray(p.exterior.coords)[:, :2] - (W0, S0)) * K; d.polygon([tuple(x) for x in q], fill=int(v))
            if vals is None:
                for r in p.interiors: d.polygon([tuple(x) for x in (np.asarray(r.coords)[:, :2] - (W0, S0)) * K], fill=0)
    return np.asarray(im)
def share(m): return m.reshape(H // N, N, W // N, N).mean((1, 3))
def round3(a): b = np.pad(a, 1, 'edge'); return sum(b[1 + y:b.shape[0] - 1 + y, 1 + x:b.shape[1] - 1 + x] for y in (-1, 0, 1) for x in (-1, 0, 1)) / 9
kind = {'urban': 1, 'forest': 2, 'shrub': 2, 'crop': 3, 'grass': 3, 'barren': 3, 'wetland': 3}
t = pq.read_table(sys.argv[1], columns=['subtype', 'geometry', 'cartography']); t = t.filter(pc.greater(pc.struct_field(t['cartography'].combine_chunks(), 'max_zoom'), 7))
cover = paint(shapely.from_wkb(t['geometry'].to_numpy()), [kind.get(s, 3) for s in t['subtype'].to_pylist()]); del t
land = pq.read_table(sys.argv[3], columns=['geometry']); g = shapely.from_wkb(land['geometry'].to_numpy()); dry = paint([x for x in g if x.geom_type.endswith('Polygon')])
w = pq.read_table(sys.argv[2], columns=['subtype', 'class', 'geometry']); g = shapely.from_wkb(w['geometry'].to_numpy()); s = w['subtype'].to_pylist(); c = w['class'].to_pylist()
area = [x.geom_type.endswith('Polygon') for x in g]; print({k: sum(1 for a, q in zip(area, s) if a and q == k) for k in set(s)})
river = paint([x for x, a, q in zip(g, area, s) if a and q in ('river', 'canal')]); lake = paint([x for x, a, q in zip(g, area, s) if a and q in ('lake', 'reservoir', 'water') and x.area > 2e-6])
sea = share(1 - dry); rv, lk = share(river), share(lake); ground = 1 - sea; near = lambda v: round3(share(cover == v)); city, wood = near(1), near(2)
out = np.where(city >= .33, 1, np.where(wood >= .6, 3, 4)).astype(np.uint8)
out[round3(sea) >= .2] = 5; out[(lk >= .2) & (lk > rv)] = 6; out[(rv >= .15) & (rv >= lk)] = 2; out[sea > .97] = 5
# 섬도 땅도 없는 먼바다는 모르는 것으로 둔다
far = share(dry); 
for _ in range(4): far = round3(far)
out[far == 0] = 0
open(sys.argv[4], 'wb').write(gzip.compress(struct.pack('>iiHHH', round(W0 * 1000), round(S0 * 1000), N, W // N, H // N) + out.tobytes(), 9, mtime=0))
if len(sys.argv) > 5:
    pal = np.array([[255, 255, 255], [150, 150, 160], [40, 110, 220], [60, 140, 70], [200, 210, 110], [140, 200, 240], [120, 60, 200]], np.uint8); Image.fromarray(pal[out[::-1]]).save(sys.argv[5])
at = lambda la, lo: '모름 도시 강 산 들판 바다 호수'.split()[out[int((la - S0) * K / N), int((lo - W0) * K / N)]]
for n, la, lo in [('서면', 35.158, 129.059), ('광안리', 35.153, 129.119), ('구포대교', 35.208, 128.995), ('금정산', 35.27, 129.05), ('김해평야', 35.19, 128.91), ('회동저수지', 35.235, 129.125), ('한강', 37.52, 126.995), ('여의도', 37.525, 126.925), ('호남평야', 35.80, 126.80), ('설악산', 38.12, 128.46), ('소양호', 37.95, 127.85), ('대전', 36.35, 127.385), ('제주시', 33.499, 126.53), ('한라산', 33.36, 126.53)]: print(n, at(la, lo), end=' | ')
print('\n', np.bincount(out.ravel()))
