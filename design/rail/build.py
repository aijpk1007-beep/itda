"""옆 줄로 보는 풍경첩과 여행 시안: python3 build.py (그림은 앱의 풍경 그림을 줄여 쓴다)"""
import base64, io, json, pathlib
from PIL import Image
here = pathlib.Path(__file__).parent; A = here / '../../app/src/main/assets/scene'; B = here / '../scene/pic'; t = (here / 'page.html').read_text(); Z = {}; GJ = ('동구', '서구', '남구', '북구', '광산구')
def uri(n):
    p = next(p for p in (B / f'{n}.webp', A / f'{n}.webp') if p.exists()); b = io.BytesIO(); im = Image.open(p).convert('RGB'); im = im.crop((im.width // 3, 0, im.width, im.height)); im.resize((250, 250 * im.height // im.width), Image.LANCZOS).save(b, 'WEBP', quality=68); return 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
for l in (A / 'index.txt').read_text().split('\n'):
    f = l.split('|')
    if len(f) < 8 or not f[5]: continue
    z, _, c = f[1].partition(' ')
    if z == '전남광주': z = '광주' if c in GJ else '전남'
    if any((d / f'{f[0]}.webp').exists() for d in (A, B)): Z.setdefault(z, []).append(dict(k=f[0], n=f[7].strip(), t=c))
L = []
for z, l in sorted(Z.items(), key=lambda q: '부산 서울 인천 경기 강원 충북 충남 대전 세종 전북 광주 전남 경북 대구 울산 경남 제주'.split().index(q[0])):
    c = len(l); l = l[:26 if z == '부산' else 9]; town = list(dict.fromkeys(s['t'] for s in l)); L.append(dict(n=z, c=c, l=sorted(l, key=lambda s: town.index(s['t']))))
t = t.replace('/*PICS*/', json.dumps({s['k']: uri(s['k']) for z in L for s in z['l']})).replace('/*ZONES*/', json.dumps(L, ensure_ascii=False)); (here / 'index.html').write_text(t); print(len(t) // 1000, 'KB', [(z['n'], z['c']) for z in L])
