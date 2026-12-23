"""메인탭과 태블릿 배치 시안 만들기: python3 -I build.py
색과 도구 아이콘은 ../standard, 메인탭은 V15 원본, 예시 쪽 그림은 ../prototype에서 가져온다."""
import json,os,re
D=os.path.dirname(os.path.abspath(__file__));R=lambda n:open(os.path.join(D,n)).read()
ns={'__file__':os.path.join(D,'../standard/build.py')};exec(R('../standard/build.py'),ns)
o=R('../v5.2-original/MAIN_TAB_FINAL.html');p=R('../prototype/src/app.js');s=R('../standard/src.html')
tok=s[s.index(':root{'):s.index('*{box-sizing')]
css=o[o.index('.tile{'):o.index('.workspace{')]
tiles=''.join(re.findall(r'<button class="tile".*?</button>',o,re.S));assert tiles.count('<button')==4
ic=o[o.index('const ink='):o.index('const items=')]+o[o.index('function play(i)'):o.index('function show()')]
art=p[p.index('const pt=('):p.index('function pageArt')]
h=R('src.html')
for k,v in dict(TOKENS=tok,TABCSS=css,TILES=tiles,ICONJS=ic,ART=art,ICONS=json.dumps(ns['I'])).items():
    assert h.count('%'+k+'%')==1,k;h=h.replace('%'+k+'%',v)
open(os.path.join(D,'index.html'),'w').write(h);print(len(h))
