"""한곳에 모인 명소 시안을 만든다: python3 build.py (예시 사진은 풍경 그림으로 대신한다)"""
import base64, io, json, pathlib, re
from PIL import Image
here = pathlib.Path(__file__).parent; t = (here / 'page.html').read_text(); pic = here / '../scene/pic'; LO, HI, LA, LB = 128.80, 129.03, 37.70, 37.88
def uri(n):
    b = io.BytesIO(); im = Image.open(pic / f'{n}.webp').convert('RGB'); im = im.crop((im.width // (4 if n[0] == 'w' else 2), 0, im.width, im.height)); im.resize((480, 480 * im.height // im.width), Image.LANCZOS).save(b, 'WEBP', quality=78); return 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
# 강릉 둘레만 잘라 쓴다. 밖의 점은 테두리에 붙인다
land = []
for r in json.loads((here / '../sightmap/land.json').read_text())['land']:
    x, y = r[1::2], r[2::2]
    if min(x) > HI * 1e4 or max(x) < LO * 1e4 or min(y) > LB * 1e4 or max(y) < LA * 1e4: continue
    o = [r[0]]
    for a, b in zip(x, y):
        p = [min(max(a, int(LO * 1e4)), int(HI * 1e4)), min(max(b, int(LA * 1e4)), int(LB * 1e4))]
        if o[-2:] != p: o += p
    land.append(o)
L = [l.split('|') for l in (here / '../../app/src/main/assets/scene/plain.txt').read_text().split('\n') if l and l[0] != '!']; L = [(x[1], x[3], float(x[4]), float(x[5])) for x in L if LA < float(x[4]) < LB and LO < float(x[5]) < HI and '강릉' in x[2]]
L.sort(key=lambda x: x[0] != '아르떼뮤지엄 강릉'); G = []
for n, k, a, o in L:
    g = next((g for g in G if ((g['lat'] - a) * 111200) ** 2 + ((g['lon'] - o) * 88000) ** 2 < 3600), None)
    if g: g['n'].append(n); g['k'].append(k)
    else: G.append(dict(lat=a, lon=o, n=[n], k=[k]))
G[0].update(been=1, pic='z_metro1')
for k, n, a, o in (('w_gyeongpo', '경포대', 37.7976, 128.9043), ('w_anmok', '안목해변', 37.7726, 128.9479), ('w_ojukheon', '오죽헌', 37.7794, 128.8773)): G.append(dict(lat=a, lon=o, n=[n], k=['명소'], pic=k))
t = t.replace('/*LAND*/', json.dumps(land, separators=(',', ':'))).replace('/*DOTS*/', json.dumps(G, ensure_ascii=False, separators=(',', ':')))
names = sorted(set(re.findall(r"['\"]([zw]_[a-z]+\d?)['\"]", t)) | {'w_gyeongpo'}); t = t.replace('/*PICS*/', json.dumps({n: uri(n) for n in names})); (here / 'index.html').write_text(t); print(len(t) // 1000, 'KB', len(land), len(G), [g['n'] for g in G if len(g['n']) > 1])
