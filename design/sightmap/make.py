"""명소 지도 시안의 자료: 앱에 든 해안선과 명소 자리, 시도마다 작은 그림 한 장. make.py (design/sightmap에서)"""
import json,math,os
from PIL import Image
A='../../app/src/main/';PIC='../scene/pic/';b=open(A+'res/raw/land.bin','rb').read();i=0
def num():
    global i
    n=s=0
    while True:
        c=b[i];i+=1;n|=(c&127)<<s;s+=7
        if c<128:return n
zz=lambda n:(n>>1)^-(n&1)
rings=[];peaks=[]
while i<len(b):
    k=b[i];i+=1;n=num()
    if k==2: name=b[i:i+n].decode();i+=n;x=zz(num());y=zz(num());peaks.append([name,x/1e4,y/1e4]);continue
    a=c=0;p=[]
    for _ in range(n): a+=zz(num());c+=zz(num());p+=[a,c]
    rings.append([k]+p)
DOS='경기 강원 충북 충남 전북 경북 경남 제주'.split();L=[]
for l in open(A+'assets/scene/index.txt').read().split('\n')[1:]:
    f=l.split('|')
    if len(f)<8 or not f[5]: continue
    la,lo=map(float,f[5].split(',')[:2]);z,_,t=f[1].partition(' ')
    if z=='전남광주': z='광주' if t in('동구','서구','남구','북구','광산구') else '전남'
    L.append([f[0],f[7],z,t,la,lo])
zones=list(dict.fromkeys(x[2] for x in L));W,H,N=168,112,10;os.makedirs('pic',exist_ok=True);size=0
for z in zones:
    l=[x for x in L if x[2]==z];im=Image.new('RGB',(W*N,H*math.ceil(len(l)/N)))
    for n,x in enumerate(l):
        q=next(p for p in(PIC+x[0]+'.webp',A+'assets/scene/'+x[0]+'.webp') if os.path.exists(p));g=Image.open(q).convert('RGB');w,h=g.size;e=h*3//2
        r=int(w*.93);im.paste(g.crop((r-e,0,r,h)).resize((W,H),Image.LANCZOS),(n%N*W,n//N*H));x.append(n)
    k=zones.index(z);im.save(f'pic/{k}.webp',quality=62,method=6);size+=os.path.getsize(f'pic/{k}.webp')
json.dump({'land':rings,'peaks':peaks},open('land.json','w'),ensure_ascii=False,separators=(',',':'))
json.dump({'zones':zones,'sights':L},open('sights.json','w'),ensure_ascii=False,separators=(',',':'))
print(len(L),zones,size//1024,'KB',os.path.getsize('land.json')//1024,len(peaks),sum(len(r) for r in rings)//2)

# 안 가본 곳에 쓰는 흐린 그림
from PIL import Image as _I, ImageOps as _O
for _z in range(17):
    _p = _I.open(f'pic/{_z}.webp').convert('RGB')
    _I.blend(_O.grayscale(_p).convert('RGB'), _I.new('RGB', _p.size, '#f1f6f9'), .6).save(f'pic/g{_z}.webp', quality=62, method=6)
