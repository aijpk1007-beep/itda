"""Viewer 비교 시안 만들기: python3 -I build.py
색과 아이콘은 ../standard와 ../frame, 비교 틀은 ../compare에서 가져온다. ref1~7.jpg(보내준 참고 그림)는 남의 화면이라 저장소에 넣지 않는다."""
import json,os
D=os.path.dirname(os.path.abspath(__file__));R=lambda n:open(os.path.join(D,n)).read()
ns={'__file__':os.path.join(D,'../standard/build.py')};exec(R('../standard/build.py'),ns)
f=R('../frame/build.py');a=f.index('J=dict(');exec(f[a:f.index('\n',a)])
s=R('../standard/src.html');tok=s[s.index(':root{'):s.index('*{box-sizing')]
c=R('../compare/src.html');css=c[c.index('*{box-sizing'):c.index('/* 1 시간표 */')]
h=R('src.html').replace('%TOKENS%',tok+css).replace('%ICONS%',json.dumps({**ns['I'],**J}))
open(os.path.join(D,'index.html'),'w').write(h);print(len(h))
