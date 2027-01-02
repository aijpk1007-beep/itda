"""새 명소 지도와 사진 폴더 시안: python3 build.py (먼저 draw.py로 바탕을 그린다. 예시 사진은 풍경 그림이다)"""
import base64, io, json, pathlib
from PIL import Image
here = pathlib.Path(__file__).parent; A = here / '../../app/src/main/assets/scene'; t = (here / 'page.html').read_text(); b64 = lambda b: 'data:image/webp;base64,' + base64.b64encode(b).decode()
def uri(n):
    b = io.BytesIO(); im = Image.open(here / f'../scene/pic/{n}.webp').convert('RGB'); im = im.crop((im.width // 2, 0, im.width, im.height)); im.resize((300, 300 * im.height // im.width), Image.LANCZOS).save(b, 'WEBP', quality=76); return b64(b.getvalue())
L = [l.split('|') for l in (A / 'index.txt').read_text().split('\n')]; first = ['lct', 'cheongsapo', 'gwangan', 'yonggungsa', 'haeundae']; S = []
for f in L:
    if len(f) < 8 or not f[1].startswith('부산 ') or not (here / f'../scene/pic/{f[0]}.webp').exists(): continue
    a, o = map(float, f[5].split(',')[:2]); S.append(dict(k=f[0], n=f[7].strip(), z=f[1][3:], a=a, o=o, b=int(f[0] in ('haeundae', 'yonggungsa'))))
S.sort(key=lambda s: first.index(s['k']) if s['k'] in first else 9); S = S[:26]
D = [l.split('|') for l in (A / 'plain.txt').read_text().split('\n') if '|부산' in l]; D = [[float(x[5]), float(x[4])] for x in D]
for k, v in dict(PICS={n: uri(n) for n in sorted({s['k'] for s in S} | {'haeundae', 'z_lake1', 'z_field1', 'z_metro1', 'z_river1'})}, MAPS={p.stem: b64(p.read_bytes()) for p in sorted(here.glob('?_?.webp'))}, ZONES=json.loads((here / 'zones.json').read_text()), SPOTS=S, DOTS=D).items(): t = t.replace(f'/*{k}*/', json.dumps(v, ensure_ascii=False, separators=(',', ':')))
(here / 'index.html').write_text(t); print(len(t) // 1000, 'KB', len(S), len(D))
