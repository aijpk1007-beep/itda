"""무엇을 할지 고르는 이음판 시안: python3 build.py (그림은 앱의 풍경 그림을 줄여 쓴다)"""
import base64, io, json, pathlib
from PIL import Image
here = pathlib.Path(__file__).parent; A = here / '../../app/src/main/assets/scene'; B = here / '../scene/pic'; L = []; P = {}
for l in (A / 'index.txt').read_text().split('\n'):
    f = l.split('|'); p = next((d / f'{f[0]}.webp' for d in (B, A) if (d / f'{f[0]}.webp').exists()), None)
    if len(f) > 7 and f[1].startswith('제주') and f[5] and p and len(L) < 12:
        b = io.BytesIO(); im = Image.open(p).convert('RGB'); im = im.crop((im.width // 3, 0, im.width, im.height)); im.resize((250, 250 * im.height // im.width), Image.LANCZOS).save(b, 'WEBP', quality=68)
        L.append(dict(k=f[0], n=f[7].strip())); P[f[0]] = 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
t = (here / 'page.html').read_text().replace('/*PICS*/', json.dumps(P)).replace('/*JEJU*/', json.dumps(L, ensure_ascii=False)); (here / 'index.html').write_text(t); print(len(t) // 1000, 'KB', len(L))
