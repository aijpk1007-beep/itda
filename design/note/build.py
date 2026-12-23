"""Note 비교 시안 만들기: python3 -I build.py  (그림은 ../frame 시안을 찍은 것)"""
import os
D=os.path.dirname(os.path.abspath(__file__));R=lambda n:open(os.path.join(D,n)).read()
s=R('../standard/src.html');h=R('src.html').replace('%TOKENS%',s[s.index(':root{'):s.index('*{box-sizing')])
f=lambda n,b,t:f'<figure class="{"n" if n[:3]=="new" else ""}"><img src="{n}.jpg" alt="{b} 화면: {t}" loading="lazy"><figcaption><b>{b}</b>{t}</figcaption></figure>'
P=dict(A=[('now-A','지금','색 여섯과 굵기 셋이 늘 나와 있음'),('new-A','바꾸면','펜 다섯 자루, 공책 탭, 쪽 번호')],
B=[('now-B','지금','쪽을 넘길 수 없음'),('new-B','바꾸면','펜과 쪽 번호'),('new-G','바꾸면','쪽 보기')],
C=[('now-C','지금','펜이 하나뿐이라 매번 바꿈'),('new-C','바꾸면','다섯 종류, 형광펜도 같은 창')],
D=[('new-D','바꾸면','동그라미를 치고 멈춰서 고른 모습'),('new-E','바꾸면','S펜 단추를 콕 눌렀을 때')],
F=[('new-F','바꾸면','＋를 눌렀을 때')])
for k,v in P.items(): h=h.replace(f'%{k}%',''.join(f(*x) for x in v))
open(os.path.join(D,'index.html'),'w').write(h);print(len(h))
