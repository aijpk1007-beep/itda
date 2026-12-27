"""매뉴얼을 만든다: python3 -I build.py <화면 사진 폴더>... (앞의 폴더부터 찾는다)"""
import os, sys, html
from PIL import Image
HERE = os.path.dirname(os.path.abspath(__file__)); OUT = os.path.dirname(HERE); IMG = os.path.join(OUT, 'img'); os.makedirs(IMG, exist_ok=True)
ns = {}; exec(open(os.path.join(HERE, 'content.py'), encoding='utf-8').read(), ns); CH = ns['CH']
size = {}
def shot(n, wide):
    if n in size: return size[n]
    src = next((p for d in sys.argv[1:] if os.path.exists(p := os.path.join(d, n + '.png'))), None); to = os.path.join(IMG, n + '.webp')
    if src: im = Image.open(src).convert('RGB'); w = 1400 if wide else 560; im = im.resize((w, round(im.height * w / im.width)), Image.LANCZOS); im.save(to, quality=82, method=6)
    im = Image.open(to); size[n] = im.size; return im.size
def fig(f):
    w, h = shot(f['n'], f['wide']); a = html.escape(f['alt'])
    pins = ''.join(f'<i style="left:{x}%;top:{y}%">{k + 1}</i>' for k, (x, y, _) in enumerate(f['pins']))
    key = '<ol>' + ''.join(f'<li>{html.escape(t)}</li>' for *_, t in f['pins']) + '</ol>' if f['pins'] else ''
    return f'<figure class="{"wide" if f["wide"] else "tall"}"><div class="shot"><img src="img/{f["n"]}.webp" width="{w}" height="{h}" alt="{a}" loading="lazy">{pins}</div><figcaption><b>{a}</b>{key}</figcaption></figure>'
def topic(c, k, t):
    steps = '<ul class="steps">' + ''.join(f'<li>{x}</li>' for x in t['steps']) + '</ul>' if t['steps'] else ''
    tips = '<div class="tips"><h4>알아 두기</h4>' + ''.join(f'<p>{x}</p>' for x in t['tips']) + '</div>' if t['tips'] else ''
    figs = '<div class="figs">' + ''.join(map(fig, t['figs'])) + '</div>' if t['figs'] else ''
    kind = 'plain' if not t['figs'] else 'stack' if any(f['wide'] for f in t['figs']) or len(t['figs']) > 2 else 'side'
    return f'<article id="{c["id"]}-{k + 1}" class="{kind}"><div class="say"><h3>{t["name"]}</h3><p class="lead">{t["lead"]}</p>{steps}{tips}</div>{figs}</article>'
toc = ''.join(f'<li class="{c["color"]}"><a href="#{c["id"]}">{c["name"]}</a><span>' + ''.join(f'<a href="#{c["id"]}-{k + 1}">{t["name"]}</a>' for k, t in enumerate(c['topics'])) + '</span></li>' for c in CH)
body = ''.join(f'<section id="{c["id"]}" class="{c["color"]}"><header><h2>{c["name"]}</h2><p>{c["lead"]}</p></header>' + ''.join(topic(c, k, t) for k, t in enumerate(c['topics'])) + '</section>' for c in CH)
nav = ''.join(f'<a class="{c["color"]}" href="#{c["id"]}">{c["name"]}</a>' for c in CH) + '<a href="#help">막힐 때</a>'
five = ''.join(f'<a class="{k}" href="#{i}"><b>{n}</b><span>{w}</span><img src="img/{f}.webp" alt="" width="{shot(f, False)[0]}" height="{shot(f, False)[1]}"></a>' for k, i, n, w, f in [('home', 'home', 'Home', '오늘 볼 것', 'h-top'), ('cal', 'cal', 'Calendar', '일정과 근무', 'h-month'), ('note', 'note', 'Note', '쓰기', 'n-edit'), ('view', 'view', 'Viewer', '읽고 칠하기', 'v-pick'), ('tie', 'tie', '이음', '묶어서 일하기', 'dk-p-both')])
rest = '<section id="help" class="home"><header><h2>막힐 때</h2><p>자주 헷갈리는 것만 모았습니다.</p></header><div class="ask">' + ''.join(f'<div><h3>{q}</h3><p>{a}</p></div>' for q, a in ns['HELP']) + '</div><h3 class="no">아직 안 되는 것</h3><ul class="nots">' + ''.join(f'<li>{x}</li>' for x in ns['NOTYET']) + '</ul></section>'
page = open(os.path.join(HERE, 'page.html'), encoding='utf-8').read()
for k, v in dict(TOC=toc, BODY=body + rest, NAV=nav, FIVE=five).items(): page = page.replace('{{' + k + '}}', v)
open(os.path.join(OUT, 'index.html'), 'w', encoding='utf-8').write(page)
used = {f + '.webp' for f in size}
for f in os.listdir(IMG):
    if f not in used: os.remove(os.path.join(IMG, f))
print(len(size), '장', round(sum(os.path.getsize(os.path.join(IMG, f)) for f in used) / 1e6, 1), 'MB')
