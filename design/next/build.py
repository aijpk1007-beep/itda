# 시안에 지금 화면 그림(시험에서 찍은 예시 자료)과 이모지 이름을 넣는다. python3 build.py <emojibase-data/ko/compact.json>
import base64, io, json, sys
from PIL import Image
R = '../../app/build/outputs/roborazzi/'
now = {}
for k, f in dict(sf='sf-folder', fd='vh-find', ai='tp-row', hm='h-top', vw='v-pick').items():
    im = Image.open(R + f + '.png').convert('RGB'); im = im.resize((585, im.height * 585 // im.width), Image.LANCZOS)
    b = io.BytesIO(); im.save(b, 'JPEG', quality=82); now[k] = 'data:image/jpeg;base64,' + base64.b64encode(b.getvalue()).decode()
kind = {0: 1, 1: 1, 3: 2, 4: 3, 5: 4, 6: 5, 7: 6, 8: 7, 9: 8}
emo = [[e['unicode'], kind[e['group']], ' '.join([e['label']] + e.get('tags', []))] for e in sorted(json.load(open(sys.argv[1])), key=lambda e: e.get('order', 0)) if e.get('group') in kind]
t = open('src.html').read().replace('/*NOW*/{}', json.dumps(now)).replace('/*EMO*/[]', json.dumps(emo, ensure_ascii=False, separators=(',', ':')))
# 메모 글씨체는 앱과 같은 나눔손글씨 펜. 자주 쓰는 한글만 담는다
from fontTools import subset
from fontTools.ttLib import TTFont
ft = TTFont('../../kit/src/main/res/font/nanum_pen.ttf')
ks = [bytes([a, c]).decode('euc-kr') for a in range(0xb0, 0xc9) for c in range(0xa1, 0xff)]
s = subset.Subsetter(); s.populate(text=''.join(ks) + ''.join(map(chr, range(32, 127)))); s.subset(ft)
b = io.BytesIO(); ft.flavor = 'woff'; ft.save(b); t = t.replace('/*HAND*/', 'data:font/woff;base64,' + base64.b64encode(b.getvalue()).decode())
open('index.html', 'w').write(t); print(len(emo), len(t))
