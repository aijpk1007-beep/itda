"""Note 비교 시안 만들기: python3 -I build.py  (그림은 ../frame 시안을 찍은 것. ref*.jpg는 남의 화면이라 저장소에 넣지 않는다)"""
import os
D=os.path.dirname(os.path.abspath(__file__));R=lambda n:open(os.path.join(D,n)).read()
s=R('../standard/src.html');h=R('src.html').replace('%TOKENS%',s[s.index(':root{'):s.index('*{box-sizing')])
f=lambda n,b,t:f'<figure class="{"n" if n[0]!="w" else ""}"><img src="{n}.jpg" alt="{b} 화면: {t}" loading="lazy"><figcaption><b>{b}</b>{t}</figcaption></figure>'
P=dict(A=[('was-1','지난 시안','펜만 나와 있음'),('t1','이번 시안','색과 굵기를 바로 바꿈')],
B=[('was-2','지난 시안','굵기 셋, 색 여섯'),('t2','이번 시안','써 보기, 굵기와 강약'),('t3','이번 시안','색 모음을 폈을 때')],
C=[('t4','이번 시안','아래에 둔 필통과 필통 바꾸기'),('t5','이번 시안','왼쪽에 둔 필통, 오른쪽은 층')],
D=[('p2','가리개','펜 종류에서 고름'),('p3','가린 모습','죽 그으면 반듯해짐'),('p4','둘째 줄만 콕','비쳐 보임')],
E=[('p5','이번 시안','＋ 안의 도구 줄 고치기')],)
R_=dict(R1=[(4,'굿노트'),(7,'노트인')],R2=[(3,'굿노트'),(10,'노트인'),(17,'네보')],R3=[(13,'스타노트'),(15,'스타노트'),(6,'노트인')],R4=[(16,'스타노트'),(8,'노트인')],R5=[(5,'굿노트'),(9,'노트인'),(20,'네보')])
for k,v in P.items(): h=h.replace(f'%{k}%',''.join(f(*x) for x in v))
for k,v in R_.items(): h=h.replace(f'%{k}%','<div class="rf">'+''.join(f'<figure><img src="ref{n}.jpg" alt="보내주신 {n}번 그림"><figcaption>{n}번, {t}</figcaption></figure>' for n,t in v)+'</div>')
open(os.path.join(D,'index.html'),'w').write(h);print(len(h))
