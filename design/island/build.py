"""근무 칸 시안을 만든다: python3 build.py  앱 시험이 찍은 cr-metro, cr-metro-night 화면을 바탕으로 쓴다(글은 모두 예시)."""
import base64, io, json, pathlib, re
import numpy as np
from PIL import Image
here = pathlib.Path(__file__).parent; shots = here / '../../app/build/outputs/roborazzi'; BG = (255, 254, 249)
def uri(im, q=88): b = io.BytesIO(); im.save(b, 'WEBP', quality=q, method=6); return 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
day = Image.open(shots / 'cr-metro.png').convert('RGB'); a = np.asarray(day); print('card', a[800, 600], 'yellow', a[1040, 500], 'pill', a[440, 200])
for x0, x1, n in ((215, 260, '주'), (355, 395, '야')): r = a[660:690, x0:x1].reshape(-1, 3); print(n, r[r.sum(1).argmin()])
pic = lambda n: uri(Image.open(here / f'../scene/pic/{n}.webp').convert('RGB').resize((1200, 400), Image.LANCZOS), 84)
# 위의 단추와 로고는 풍경이 없는 화면에서, 종이색을 비워 담는다
h = np.asarray(Image.open(shots / 'hd-other.png').convert('RGB').crop((0, 0, 1023, 150))).astype(float); d = np.clip(np.abs(h - h[2, 2]).max(2) / 24, 0, 1)
W = (here / '../../app/src/main/res/raw/weather.xml').read_text(); icon = lambda n: re.search(f'<i n="{n}">(.*?)</i>', W, re.S).group(1)
pics = dict(TOP=uri(Image.fromarray(np.dstack([h, d * 255]).astype('uint8'), 'RGBA'), 92), WEEK=uri(day.crop((0, 490, 1023, 745))), GOT=uri(day.crop((60, 790, 165, 890)), 92), MEMO=uri(day.crop((0, 955, 1023, 1240))),
            GD=pic('gwangalli'), GN=pic('gwangalli_n'), RD=pic('z_river3'), ICONS=json.dumps([icon('쨍한 빛살'), icon('보름달')], ensure_ascii=False), DEFS=re.search(r'<defs>.*?</defs>', W, re.S).group(0))
t = (here / 'page.html').read_text()
for k, v in pics.items(): t = t.replace(f'/*{k}*/', v)
(here / 'index.html').write_text(t); print(len(t) // 1000, 'KB')
