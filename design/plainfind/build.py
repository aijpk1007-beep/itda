"""그림 없는 곳도 사진에서 찾기 시안을 만든다: python3 build.py  (예시 사진은 풍경 그림으로 대신한다)"""
import base64, io, json, pathlib, re
from PIL import Image
here = pathlib.Path(__file__).parent; t = (here / 'page.html').read_text()
def uri(n): b = io.BytesIO(); im = Image.open(here / f'../scene/pic/{n}.webp').convert('RGB'); im = im.crop((im.width // 2, 0, im.width, im.height)); im.resize((480, 480 * im.height // im.width), Image.LANCZOS).save(b, 'WEBP', quality=80); return 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
t = t.replace('/*PICS*/', json.dumps({n: uri(n) for n in sorted(set(re.findall(r"'([jz]_\w+)'", t)))})); (here / 'index.html').write_text(t); print(len(t) // 1000, 'KB')
