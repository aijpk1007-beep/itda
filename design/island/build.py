"""근무 칸 시안을 만든다: python3 build.py  앱 시험이 찍은 cr-metro, cr-metro-night 화면을 바탕으로 쓴다(글은 모두 예시)."""
import base64, io, json, pathlib, sys
import numpy as np
from PIL import Image
here = pathlib.Path(__file__).parent; shots = here / '../../app/build/outputs/roborazzi'; BG = (255, 254, 249)
def uri(im, q=88): b = io.BytesIO(); im.save(b, 'WEBP', quality=q, method=6); return 'data:image/webp;base64,' + base64.b64encode(b.getvalue()).decode()
def clean(n):
    """근무 알약과 날짜를 지운 윗부분. 날짜는 따로 움직인다"""
    a = np.asarray(Image.open(shots / f'{n}.png').convert('RGB')).astype(float).copy(); a[190:366, 30:382] = BG
    edge = a[366:456, 440].copy(); t = np.clip((np.arange(30, 440) - 330) / 110, 0, 1)[None, :, None] ** 1.6; a[366:456, 30:440] = np.array(BG) * (1 - t) + edge[:, None] * t
    return Image.fromarray(a.astype('uint8')).crop((0, 0, 1023, 490))
day = Image.open(shots / 'cr-metro.png').convert('RGB'); a = np.asarray(day); print('card', a[800, 600], 'yellow', a[1040, 500], 'pill', a[440, 200])
for x0, x1, n in ((215, 260, '주'), (355, 395, '야')): r = a[660:690, x0:x1].reshape(-1, 3); print(n, r[r.sum(1).argmin()])
pics = dict(DAY=uri(clean('cr-metro')), NIGHT=uri(clean('cr-metro-night')), DATE=uri(day.crop((37, 215, 382, 365)), 92), WEEK=uri(day.crop((0, 490, 1023, 745))), GOT=uri(day.crop((60, 790, 165, 890)), 92), MEMO=uri(day.crop((0, 955, 1023, 1240))))
t = (here / 'page.html').read_text()
for k, v in pics.items(): t = t.replace(f'/*{k}*/', v)
(here / 'index.html').write_text(t); print(len(t) // 1000, 'KB')
