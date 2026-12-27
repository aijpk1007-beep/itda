"""리뷰를 만든다: python3 -I build.py <화면 사진 폴더>"""
import os, sys, re
from PIL import Image
H = os.path.dirname(os.path.abspath(__file__)); O = os.path.dirname(H); os.makedirs(O + '/img', exist_ok=True)
D = open(os.path.join(O, '../../design/ieum-board2/index.html'), encoding='utf-8').read().split('\n')
v15 = next(l for l in D if l.startswith('const V15=')); p = next(l for l in D if l.startswith('const P={')); pen = next(l for l in D if l.startswith('const COL=')); ps = next(l for l in D if l.startswith('penSvg='))
lib = v15 + '\n' + p + '\n' + re.sub(r'^const COL=.*?PENS=', 'const PENS=', pen) + '\n' + ps + "\nconst $=i=>document.getElementById(i),FI='<svg class=\"l\" width=\"21\" height=\"21\" viewBox=\"0 0 24 24\"><path d=\"M11 5a6 6 0 100 12 6 6 0 000-12M15.500 15.500L20 20\"/></svg>';"
FIX = [
 ('vw', 'v-p-strip', '펜을 쥐면 문서가 좁아집니다', ['휴대폰에서 펜을 쥐면 위쪽 단추가 네 줄이 되고, 화면의 4분의 1을 넘게 씁니다. 문서를 보려고 펜을 든 것인데 문서가 가장 작아집니다.', 'Viewer는 보라색인데 펜 줄만 갈색이라 다른 앱의 부품처럼 보이기도 합니다.', '<b>제안:</b> 자주 쓰는 펜 넷만 한 줄에 두고 나머지는 아래 화살표에 넣습니다. 펜을 쥐는 단추는 엄지가 닿는 아래로 옮깁니다. 색은 있는 탭을 따릅니다.'], '펜을 고르고 문서에 그어 보세요. 왼쪽 위 ✓를 누르면 읽기로 돌아갑니다.'),
 ('tie', 'ie-p-board', '이음판이 너무 작게 열립니다', ['전체를 보여 주려고 줄이다 보니 카드 글자를 읽을 수 없습니다. 열 때마다 먼저 키워야 합니다.', '‘책상, 판’ 단추가 자리를 차지해서 프로젝트 이름도 잘립니다.', '<b>제안:</b> 마지막에 만지던 카드를 가운데 두고 읽을 수 있는 크기로 엽니다. 화면 밖 카드는 몇 장인지 숫자로 알려 줍니다. 책상으로 가는 단추는 아래로 내립니다.'], '양옆의 숫자를 누르면 그쪽 카드로 갑니다. 끌어도 움직입니다.'),
 ('vw', 'v-p-eraser', '지우개 설정이 화면을 다 덮습니다', ['크기 하나 바꾸려는데 단추가 열 개 넘게 나옵니다. S펜 단추 설정까지 섞여 있습니다.', '<b>제안:</b> 방법, 크기, 비우기만 바로 보입니다. 지울 것과 문질러 지우기는 한 번 더 눌러 폅니다. S펜 단추는 설정으로 옮깁니다. 빠지는 기능은 없습니다.'], '이 쪽 비우기를 누르고 다시 눌러 되돌려 보세요. 자세히도 펴 보세요.'),
 ('tie', 'dk-p-list', '하던 것보다 새 단추가 먼저 보입니다', ['이음 탭은 대부분 하던 일을 이어서 하려고 엽니다. 그런데 새로 만드는 단추 다섯 개가 위쪽 절반을 차지합니다.', '<b>제안:</b> 맨 위에 보던 곳을 두고, 새로 시작하는 다섯 가지는 + 하나에 모읍니다. 목록은 이름이 잘리지 않게 한 줄에 하나씩 둡니다.'], '오른쪽 아래 +를 눌러 보세요.'),
 ('home', 'h-top', '새로 넣는 단추가 탭마다 다른 곳에 있습니다', ['Calendar는 오른쪽 아래, Home과 Note는 오른쪽 위입니다. 가장 많이 누르는 단추인데 탭을 옮기면 손이 헤맵니다. 큰 휴대폰은 위쪽에 엄지가 닿지 않습니다.', '<b>제안:</b> 모든 탭에서 오른쪽 아래로 모읍니다. 나오는 창의 모양도 같게 합니다.'], '+를 누르고 하나를 골라 보세요.'),
 ('cal', 'h-month', '근무 색이 요일 색과 겹칩니다', ['주간은 파랑, 야간은 빨강입니다. 토요일도 파랑이고 일요일과 공휴일도 빨강이라 한눈에 갈리지 않습니다.', '<b>제안:</b> 근무는 색 대신 모양으로 나눕니다. 야간은 채운 칸, 주간은 테두리입니다. 색을 구별하기 어려운 사람도 알아볼 수 있습니다.', '지금의 글자만, 파스텔 바탕은 그대로 두고 설정에 하나를 더하는 방식입니다.'], '아래에서 근무만을 눌러 보세요.')]
h = ''
for n, (c, f, t, ps_, tr) in enumerate(FIX, 1):
    src = next((q for d in sys.argv[1:] if os.path.exists(q := os.path.join(d, f + '.png'))), None); to = f'{O}/img/{f}.webp'
    if src: im = Image.open(src).convert('RGB'); im.resize((640, round(im.height * 640 / im.width)), Image.LANCZOS).save(to, quality=84, method=6)
    w, hh = Image.open(to).size; m = {1: 1, 2: 2, 3: 4, 4: 3, 5: 6, 6: 5}[n]
    h += f'<div class="fix {c}"><div class="say"><h3>{t}</h3>' + ''.join(f'<p>{x}</p>' for x in ps_) + f'<p class="try">{tr}</p></div><div class="pair"><figure><figcaption>지금</figcaption><div class="old"><img src="img/{f}.webp" width="{w}" height="{hh}" alt="지금 앱: {t}" loading="lazy"></div></figure><figure><figcaption><span>제안</span></figcaption><div class="ph" id="m{m}"></div></figure></div></div>\n'
s = open(H + '/page.html', encoding='utf-8').read().replace('{{FIX}}', h).replace('{{LIB}}', lib)
open(O + '/index.html', 'w', encoding='utf-8').write(s); print(len(s))
