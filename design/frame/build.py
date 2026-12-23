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
J=dict(lh='<path d="M6 5v14M18 5v14M6 12h12"/>',ln='<path d="M10 6.500h10M10 12h10M10 17.500h10M4 5l1.500-.8v4.600M3.800 15.700c.4-1.300 2.700-1.200 2.500.2-.1.900-1.500 1.700-2.500 3h2.700"/>',lb='<path d="M10 6.500h10M10 12h10M10 17.500h10"/><path d="M5 6.500h.01M5 12h.01M5 17.500h.01" stroke-width="3.200"/>',lc='<rect x="3.500" y="4" width="6" height="6" rx="1.600"/><rect x="3.500" y="14" width="6" height="6" rx="1.600"/><path d="M5 7l1.200 1.200L8.300 6M13 7h7M13 17h7"/>',tie='<path d="M9.500 14.500l5-5M10.500 6.800l1.700-1.700a4.500 4.500 0 016.400 6.400l-1.700 1.700M13.500 17.200l-1.700 1.700a4.500 4.500 0 01-6.400-6.400l1.700-1.700"/>',x='<path d="M6.500 6.500l11 11M17.500 6.500l-11 11"/>',grip='<path d="M5 9.500h14M5 14.500h14"/>',go='<path d="M7 17L17 7M9 7h8v8"/>',clk='<circle cx="12" cy="12" r="8.500"/><path d="M12 7v5l3.500 2"/>',add='<path d="M12 5v14M5 12h14"/>',star='<path d="M12 3.800l2.500 5.200 5.700.8-4.100 4 1 5.700-5.100-2.700-5.100 2.700 1-5.700-4.100-4 5.700-.8z"/>',fold='<path d="M3.500 7.500A2 2 0 015.500 5.500H9l2.200 2.500h7.300a2 2 0 012 2v7a2 2 0 01-2 2h-13a2 2 0 01-2-2z"/>',ok='<path d="M5 12.500l4.500 4.500L19 7.500"/>',sort='<path d="M4 7h16M4 12h11M4 17h6"/>',tag='<path d="M4 12.500V5.500A1.500 1.500 0 015.500 4h7L20 11.500 12.500 19z"/><path d="M8.500 8.500h.01" stroke-width="3"/>',copy='<rect x="8.500" y="8.500" width="11" height="11.500" rx="2.500"/><path d="M15.500 5.500A1.500 1.500 0 0014 4H6a2 2 0 00-2 2v8.500A1.500 1.500 0 005.500 16"/>',trash='<path d="M4.500 7h15M9.500 7V4.500h5V7M6.500 7l1 13h9l1-13M10 11v5M14 11v5"/>',loop='<path d="M19 8.500A8 8 0 004.500 10M5 15.500A8 8 0 0019.500 14"/><path d="M19.500 4v4.500H15M4.500 20v-4.500H9"/>',cut='<rect x="4" y="4" width="16" height="16" rx="3" stroke-dasharray="3 3"/><path d="M8 10h8M8 14h5"/>',set='<circle cx="12" cy="12" r="3"/><path d="M12 3.500v2.500M12 18v2.500M3.500 12H6M18 12h2.500M6 6l1.800 1.800M16.200 16.200L18 18M18 6l-1.800 1.800M7.800 16.200L6 18"/>')
h=R('src.html')
for k,v in dict(TOKENS=tok,TABCSS=css,TILES=tiles,ICONJS=ic,ART=art,ICONS=json.dumps({**ns['I'],**J}),LIB=R('lib.js'),HOME=R('home.js')+R('tie.js')+R('note.js'),HOMECSS=R('home.css')).items():
    assert h.count('%'+k+'%')==1,k;h=h.replace('%'+k+'%',v)
open(os.path.join(D,'index.html'),'w').write(h);print(len(h))
