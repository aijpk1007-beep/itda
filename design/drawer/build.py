# 사진 서랍 시안에 앱과 같은 메모 글씨체를 넣는다. 쓰인 글자만 담는다. python3 build.py
import base64, io
from fontTools import subset
from fontTools.ttLib import TTFont
t = open('src.html').read(); ft = TTFont('../../kit/src/main/res/font/nanum_pen.ttf')
s = subset.Subsetter(); s.populate(text=''.join(sorted(set(t)))); s.subset(ft)
b = io.BytesIO(); ft.flavor = 'woff'; ft.save(b)
t = t.replace('/*HAND*/', 'data:font/woff;base64,' + base64.b64encode(b.getvalue()).decode())
open('index.html', 'w').write(t); print(len(t))
