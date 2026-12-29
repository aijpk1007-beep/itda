"""날씨 풍경: 또렷한 윤곽과 깨끗한 면으로 그린다. python3 cel.py <출력 폴더> [이름…]"""
import numpy as np, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
OUT=sys.argv[1]; only=sys.argv[2:]; W,H=1200,800; S=2.5; OW=1500
def hx(s): return tuple(int(s[i:i+2],16) for i in (1,3,5))
def mix(a,b,t): a,b=hx(a),hx(b); return '#%02x%02x%02x'%tuple(int(p*(1-t)+q*t) for p,q in zip(a,b))
class C:
    def __init__(s,w=W,h=H): s.w,s.h=w,h; s.im=Image.new('RGBA',(int(w*S),int(h*S)),(0,0,0,0)); s.d=ImageDraw.Draw(s.im,'RGBA')
    def poly(s,p,c,a=255): s.d.polygon([(x*S,y*S) for x,y in p],fill=hx(c)+(a,))
    def line(s,p,c,w,a=255): 
        s.d.line([(x*S,y*S) for x,y in p],fill=hx(c)+(a,),width=max(1,round(w*S)),joint='curve')
    def dot(s,x,y,r,c,ry=None,a=255): ry=ry or r; s.d.ellipse([(x-r)*S,(y-ry)*S,(x+r)*S,(y+ry)*S],fill=hx(c)+(a,))
    def clip(s,mask,f):
        t=C(s.w,s.h); f(t); al=ImageChops.multiply(t.im.getchannel('A'),mask); t.im.putalpha(al); s.im.alpha_composite(t.im); s.d=ImageDraw.Draw(s.im,'RGBA')
    def save(s,n,q=88,rgb=False): 
        im=s.im.resize((round(s.w*OW/W),round(s.h*OW/W)),Image.LANCZOS); (im.convert('RGB') if rgb else im).save(f'{OUT}/{n}.webp',quality=q,alpha_quality=92,method=6)
def grad(stops,w,h):
    v=np.linspace(0,1,h); ps=[p for p,_ in stops]; cs=np.array([hx(c) for _,c in stops],float); a=np.stack([np.interp(v,ps,cs[:,i]) for i in range(3)],1)[:,None,:].repeat(w,1); return Image.fromarray(a.astype(np.uint8)).convert('RGBA')
def curve(pts,n=24):
    p=[pts[0]]+list(pts)+[pts[-1]]; o=[]
    for i in range(1,len(p)-2):
        a,b,c,d=[np.array(q,float) for q in p[i-1:i+3]]
        for t in np.linspace(0,1,n,endpoint=False): o.append(tuple(.5*((2*b)+(c-a)*t+(2*a-5*b+4*c-d)*t*t+(3*b-a-3*c+d)*t**3)))
    return o+[tuple(pts[-1])]
def bump(c,x,y,r,col,rr,ry=.86,n=11):
    """가장자리가 몽글몽글한 덩어리"""
    c.dot(x,y,r*.9,col,r*.9*ry); ph=rr.uniform(0,1)
    for i in range(n): a=(i+ph)/n*6.283; q=r*rr.uniform(.2,.31); c.dot(x+np.cos(a)*r*.8,y+np.sin(a)*r*.8*ry,q,col)
# 구름: 큰 덩어리를 겹치고, 빛은 오른쪽 위에서 온다
TW=[(-.86,.1,.12),(-.62,.15,.17),(.86,.09,.11),(.64,.14,.16),(-.36,.2,.22),(.36,.19,.21),(0,.22,.24),(-.44,.42,.17),(.42,.4,.18),(-.2,.52,.21),(.17,.54,.22),(-.24,.74,.15),(.02,.78,.19),(.25,.72,.14),(.06,.92,.12)]
def cloud(c,cx,base,w,h,T,seed,low=False):
    """T = 밝음, 옅은 그늘, 그늘, 바닥 그늘"""
    r=np.random.default_rng(seed); f=-1 if r.random()<.5 else 1; B=[]
    if low:
        n=max(4,int(w/(h*.62)))
        for i in range(n): u=-1+2*(i+.5)/n; q=h*(.24+.16*(1-u*u))*r.uniform(.85,1.15); B.append((cx+u*w/2*.9,base-q*.62,q))
        for i in range(max(2,n//2)): u=(-1+2*(i+.5)/max(2,n//2))*.55+r.uniform(-.06,.06); q=h*(.26+.1*(1-u*u)); B.append((cx+u*w/2,base-h*.62+q*.3*abs(u),q))
    else: B=[(cx+f*x*w/2+r.uniform(-.02,.02)*w,base-y*h,q*h*r.uniform(.93,1.08)*(.55+.45*min(1.6,w/h/1.5))) for x,y,q in TW]
    m=Image.new('L',c.im.size,0); t=C(c.w,c.h); top=base-h; S0=np.random.default_rng(seed+1)
    for x,y,q in B: bump(t,x,y,q,T[0],S0,.9,12)
    sil=t.im.getchannel('A').copy()
    for x,y,q in sorted(B,key=lambda b:b[1]):
        v=(y-top)/h; a=(T[1],T[0]) if v<.62 else (T[2],T[0]) if v<.8 else (T[2],T[1]); st=S0.bit_generator.state; bump(t,x,y,q,a[0],S0,.9,12); S0.bit_generator.state=st; bump(t,x+q*.13,y-q*.13,q*.9,a[1],S0,.9,12)
    for x,y,q in B:
        if (y-top)/h>.6: bump(t,x-q*.1,base+q*.12,q*.62,T[2],S0,.5,8)
    for i in range(int(w/26)+2): u=r.uniform(-.92,.92); t.dot(cx+u*w/2,base+h*.03,w*.055,T[3],min(16,h*.07))
    md=ImageDraw.Draw(m); md.rectangle([0,0,c.im.size[0],base*S],fill=255); rr=h*.07 if low else 10
    x0=min(b[0]-b[2]*.8 for b in B); x1=max(b[0]+b[2]*.8 for b in B); md.ellipse([x0*S,(base-rr)*S,x1*S,(base+rr)*S],fill=255)
    t.im.putalpha(ImageChops.multiply(ImageChops.lighter(sil,t.im.getchannel('A')),m)); c.im.alpha_composite(t.im); c.d=ImageDraw.Draw(c.im,'RGBA')
def ceiling(c,y,T,seed,amp):
    """하늘을 덮은 낮은 구름의 아랫배"""
    r=np.random.default_rng(seed); X=[]; x=-60
    while x<c.w+80: q=r.uniform(52,104); X.append((x,y+amp*np.sin(x/170+seed)+r.uniform(-14,14)-q*.5,q)); x+=q*1.02
    for x,yy,q in X: bump(c,x,yy,q,T[1],r,.62,12)
    for x,yy,q in X: bump(c,x+q*.1,yy-q*.15,q*.93,T[0],r,.62,12)
    c.d.rectangle([0,0,c.w*S,(y-56)*S],fill=hx(T[0])+(255,))
P={
'sun':dict(sky=[(0,'#0f6fd6'),(.3,'#2f97ea'),(.5,'#7cc9f5'),(.62,'#cdeefb'),(1,'#e4f7fb')],cl=['#ffffff','#d3e8f8','#a5caeb','#8db8e2'],sea=['#1c86cf','#38a5df','#7fd0ec'],far=['#6fa9d6','#8fc1e2'],g=['#1f7a45','#36a04b','#62c24e','#a5de5c'],tr=['#125239','#1f7a45','#44a94a','#93d653'],road=['#f0dfb6','#d9c190'],roof=['#e2523f','#b93a35'],wall=['#fffaf0','#c9d5e6'],pole='#5b5660'),
'cloud':dict(sky=[(0,'#5c8fbd'),(.35,'#86b1d2'),(.6,'#c4dbe6'),(1,'#dfe9ec')],cl=['#f4f8fb','#cfdbe6','#a8bacc','#8ea3b9'],sea=['#4486ad','#5f9dbe','#93c1d3'],far=['#7ba0ba','#94b4c8'],g=['#2c7049','#45914f','#6cae55','#a0c862'],tr=['#184a39','#2a6c46','#4d944d','#86ba58'],road=['#e2d5b4','#c6b48c'],roof=['#cf5747','#a53f3b'],wall=['#f3f0e8','#bcc7d6'],pole='#54525c'),
'rain':dict(sky=[(0,'#2f4868'),(.35,'#4d6c8c'),(.6,'#86a2b5'),(1,'#a3b8c4')],cl=['#8399ae','#6b839b','#546d87','#425a75'],sea=['#2f5f7e','#437590','#688fa3'],far=['#56758f','#6b889e'],g=['#1b5143','#2b6d4c','#438656','#6da061'],tr=['#0f3832','#1d5442','#33704a','#5b9155'],road=['#b5b39f','#918f80'],roof=['#a94643','#7f3238'],wall=['#cfd4d6','#93a1b3'],pole='#3d424f'),
'snow':dict(sky=[(0,'#6e93c2'),(.35,'#9ab8d8'),(.6,'#d2e0ec'),(1,'#e9eff4')],cl=['#fafcfe','#d9e3ee','#b8c8dc','#a0b4ce'],sea=['#4d7fa9','#6b9abd','#9fc0d6'],far=['#a9c0d8','#c9d8e7'],g=['#b3c9e2','#d1e0f0','#e9f1f8','#ffffff'],tr=['#5d82a6','#9dbbd6','#d6e4f0','#ffffff'],road=['#dbe6f1','#b9cce1'],roof=['#fdfeff','#c4d5e8'],wall=['#f3e6d2','#b9b9cb'],pole='#56596a'),
'night':dict(sky=[(0,'#0a1445'),(.3,'#172a6b'),(.5,'#2e4c94'),(.64,'#5f7fbc'),(1,'#7b97c8')],cl=['#6a80bd','#51689f','#3e5389','#334778'],sea=['#1a3572','#26488a','#4468a8'],far=['#273f7d','#34508f'],g=['#0c2a45','#12405a','#1c5a68','#33807a'],tr=['#081d38','#0e3049','#17495b','#2b6d6c'],road=['#6d7ba6','#4a5a8a'],roof=['#7a3a5c','#552a4d'],wall=['#8791b8','#56639a'],pole='#141d3e')}
def sky(k,p):
    c=C(); c.im=grad(p['sky'],*c.im.size); c.d=ImageDraw.Draw(c.im,'RGBA'); r=np.random.default_rng(4)
    def glow(x,y,R,col,a): 
        g=Image.new('L',c.im.size,0); ImageDraw.Draw(g).ellipse([(x-R)*S,(y-R)*S,(x+R)*S,(y+R)*S],fill=a); g=g.resize((480,320)).filter(ImageFilter.GaussianBlur(R*.18)).resize(c.im.size); L=Image.new('RGBA',c.im.size,hx(col)+(0,)); L.putalpha(g); c.im.alpha_composite(L); c.d=ImageDraw.Draw(c.im,'RGBA')
    if k=='sun': glow(925,165,170,'#dff6ff',150); glow(925,165,88,'#fff7cf',235); c.dot(925,165,54,'#fffdf0')
    if k=='night':
        for i in range(330): 
            x,y=r.uniform(0,W),r.uniform(0,H*.5)**1.0; q=.7+r.random()**6*2.4; c.dot(x,y,q,'#fff7dc' if r.random()<.7 else '#bcd4ff',a=int(130+125*r.random()))
        for i in range(9): x,y=r.uniform(330,1100),r.uniform(40,330); q=r.uniform(5,9); c.poly([(x,y-q),(x+q*.2,y-q*.2),(x+q,y),(x+q*.2,y+q*.2),(x,y+q),(x-q*.2,y+q*.2),(x-q,y),(x-q*.2,y-q*.2)],'#fffbe6')
        glow(925,165,130,'#a9c4ff',110); m=Image.new('L',c.im.size,0); d=ImageDraw.Draw(m); d.ellipse([(925-52)*S,(165-52)*S,(925+52)*S,(165+52)*S],fill=255); d.ellipse([(900-50)*S,(148-50)*S,(900+50)*S,(148+50)*S],fill=0); c.clip(m,lambda t:(t.dot(925,165,60,'#ffe9a6'),t.dot(936,160,50,'#fff8d8')))
    c.save(f'{k}-sky',90,True)
def clouds(k,p):
    T=p['cl']; a=C(1600,620); b=C(1600,620)
    if k in('sun','night'):
        n=k=='night'; cloud(b,1080,468,560,84,T,11,True); cloud(b,250,470,400,120,T,8,True); cloud(b,1480,470,360,210,T,14); cloud(b,540,474,500,330 if not n else 200,T,5)
        cloud(a,330,140,150,40,T,21,True); cloud(a,1010,330,230,56,T,22,True); cloud(a,1420,190,200,50,T,23,True)
    elif k=='cloud':
        cloud(b,900,470,600,120,T,8,True); cloud(b,340,472,480,250,T,5); cloud(b,1380,472,460,240,T,12); cloud(a,300,205,470,120,T,21,True); cloud(a,900,165,430,100,T,25,True); cloud(a,1390,225,420,120,T,23,True)
    else:
        cloud(b,950,468,760,130,T,8,True); cloud(b,330,470,520,210,T,5); cloud(b,1430,470,500,200,T,12); ceiling(a,212,[T[1],T[2]] if k=='snow' else [T[2],T[3]],3,16); ceiling(b,128,[T[0],T[1]] if k=='snow' else [T[1],T[2]],7,14)
    a.save(f'{k}-c1'); b.save(f'{k}-c2')
MIX={'sun':('#ffffff',0),'cloud':('#8fa6b8',.22),'rain':('#2c4258',.5),'snow':('#b9cbe0',.22),'night':('#141f55',.64)}
def busan(c,k,p,hz,mix):
    """광안대교, 마린시티, 오륙도, 등대 두 개"""
    night=k=='night'; snow=k=='snow'; t=lambda q:mix(q,*MIX[k]); r=np.random.default_rng(5); air=lambda q,a:mix(t(q),p['sky'][-2][1],a)
    # 마린시티: 휘어진 유리 건물
    def tower(x,w,h,lean,cl,sh):
        y=hz; n=16; L=[(x+lean*np.sin(i/n*1.57)*w,y-h*i/n) for i in range(n+1)]; R=[(x+w-(lean*.5)*np.sin(i/n*1.57)*w*(1 if lean>=0 else -1),y-h*(.93 if lean else 1)*i/n) for i in range(n+1)]
        c.poly(L+R[::-1],cl); M=[(a[0]+(b[0]-a[0])*.38,a[1]+(b[1]-a[1])*.38) for a,b in zip(L,R)]; c.poly(L+M[::-1],sh)
        for i in range(1,n): 
            c.line([L[i],R[i]],mix(cl,sh,.75),.7)
            if night or k=='rain':
                for u in np.arange(.1,.95,.16):
                    if r.random()<(.5 if night else .22): a=L[i];b=R[i]; q=(a[0]+(b[0]-a[0])*u,a[1]+(b[1]-a[1])*u); c.d.rectangle([q[0]*S,(q[1]+1)*S,(q[0]+w*.09)*S,(q[1]+h/n*.62)*S],fill=hx('#ffe08a' if r.random()<.75 else '#fff6d8')+(255,))
    a,b=air('#9cc9ea',.12),air('#5f9bcb',.12); a2,b2=air('#dfeef8',.15),air('#a4c4de',.15)
    for x,w,h,l,q in[(846,24,62,0,1),(1088,26,84,0,1),(1122,24,60,0,0),(872,26,88,0,0),(1060,28,112,0,0),(898,34,128,.25,1),(938,36,168,.3,0),(980,38,186,-.25,0),(1022,34,146,-.3,1)]: tower(x,w,h,l,*((a,b) if q==0 else (a2,b2)))
    for i in range(16): x=820+i*21; h=14+r.random()*22; c.d.rectangle([x*S,(hz-h)*S,(x+18)*S,hz*S],fill=hx(a2 if i%2 else b2)+(255,))
    # 광안대교
    dk=hz-20; col=t('#f4f8fb') if not snow else '#ffffff'; sh=t('#8fa9c0'); X0,X1=232,858; A,B=430,664; top=hz-116
    c.d.rectangle([X0*S,(dk+2)*S,X1*S,(dk+9)*S],fill=hx(sh)+(255,)); 
    for x in np.arange(X0,X1,7): c.line([(x,dk+2),(x+3.5,dk+9)],col,.8); c.line([(x+3.5,dk+9),(x+7,dk+2)],col,.8)
    for x in (X0+20,X0+78,X0+136,A+4,B+4,X1-136,X1-78,X1-20): c.poly([(x-4,dk+9),(x+4,dk+9),(x+5,hz+5),(x-5,hz+5)],sh)
    cab=lambda x:(top+4+(dk-6-top)*((x-(A+B)/2)/((B-A)/2))**2*-1+(dk-6-top)) if A<=x<=B else (top+4+(dk-top-4)*min(1,(A-x)/134)**.8 if x<A else top+4+(dk-top-4)*min(1,(x-B)/134)**.8)
    for x in np.arange(A-128,B+129,8.4): c.line([(x,cab(x)),(x,dk)],col,.75,230)
    P=[(x,cab(x)) for x in np.arange(A-134,B+135,3)]; c.line([(x,y+1.4) for x,y in P],sh,1.6); c.line(P,col,2.2)
    for x in(A,B):
        for d,q in((5,sh),(-3,col)): c.poly([(x+d-3,hz+4),(x+d+3,hz+4),(x+d+2.4,top),(x+d-2.4,top)],q)
        for y in(top+8,top+36,dk-8): c.d.rectangle([(x-4)*S,y*S,(x+7)*S,(y+4)*S],fill=hx(col)+(255,))
        c.poly([(x-14,hz+4),(x+16,hz+4),(x+13,hz+10),(x-11,hz+10)],sh)
    c.d.rectangle([X0*S,(dk-1.500)*S,X1*S,(dk+2.200)*S],fill=hx(col)+(255,))
    if night:
        cs=['#62e6ff','#7fa8ff','#c98bff','#ff8fd0','#ffd479']
        for i,x in enumerate(np.arange(A-130,B+131,8.4)): q=cs[int((x-A+130)/(B-A+261)*4.99)]; c.dot(x,cab(x),2.1,q); c.dot(x,dk+5,1.7,q); w=r.uniform(5,12); y=hz+8+r.random()*46; c.line([(x-w,y),(x+w,y)],q,1.5,a=150)
        for x in(A,B): c.line([(x+1,hz),(x+1,top)],'#a8f1ff',1.6)
    # 방파제와 등대 두 개
    G=p['g']; br=t('#cfd8de'); bs=t('#8c9ba8'); c.poly([(462,502),(640,500),(652,512),(448,513)],bs); c.poly([(466,498),(636,496),(640,503),(460,505)],br if not snow else '#ffffff')
    for i in range(26): x=452+i*7.6; q=r.uniform(4,6.5); c.poly([(x-q,515),(x,515-q*1.9),(x+q,515)],[br,bs,mix(br,bs,.5)][i%3])
    for x,m,d in((500,t('#ea4b3c'),t('#b2322f')),(604,t('#ffffff'),t('#b9cbdc'))):
        y=498; c.poly([(x-8,y),(x+8,y),(x+5.4,y-46),(x-5.4,y-46)],m); c.poly([(x-8,y),(x-2.6,y),(x-1.8,y-46),(x-5.4,y-46)],d); c.d.rectangle([(x-7.500)*S,(y-49)*S,(x+7.500)*S,(y-45.500)*S],fill=hx(d)+(255,)); c.d.rectangle([(x-4)*S,(y-57)*S,(x+4)*S,(y-49)*S],fill=hx('#ffe58a' if night or k=='rain' else '#8fc6e4')+(255,)); c.poly([(x-6,y-57),(x+6,y-57),(x,y-65)],m if not snow else '#ffffff')
    # 오륙도
    for x,y,w,h in((300,488,26,30),(336,492,20,22),(268,490,20,18),(366,494,13,13)):
        K=t('#7f7a72'); D=t('#5a5a62'); c.poly([(x-w,y),(x-w*.7,y-h*.7),(x-w*.2,y-h),(x+w*.45,y-h*.86),(x+w,y)],K); c.poly([(x-w,y),(x-w*.7,y-h*.7),(x-w*.2,y-h),(x-w*.1,y)],D); c.poly([(x-w*.72,y-h*.68),(x-w*.2,y-h*1.04),(x+w*.47,y-h*.9),(x+w*.6,y-h*.62),(x+w*.1,y-h*.76),(x-w*.3,y-h*.66)],G[2] if not snow else '#ffffff'); c.line([(x-w*1.2,y+1),(x+w*1.2,y+1)],'#ffffff',1.6,a=200)
def village(c,k,p):
    """산비탈에 층층이 앉은 색색의 집"""
    r=np.random.default_rng(31); t=lambda q:mix(q,*MIX[k]); snow=k=='snow'; lit=k in('night','rain'); C6=['#7fd0e4','#ffd366','#ff9e8a','#8fdcb4','#f7f4ec','#7fa9ee','#ffb95e','#f7a8c4','#c3b2f2']; top=lambda x:np.interp(x,[660,740,860,1000,1200],[528,506,484,462,436])
    last=-1
    for row in range(6):
        x=640+row*7+r.uniform(0,12)
        while x<1230:
            w=r.uniform(27,42); h=r.uniform(22,31); y=top(x+w/2)+16+row*21; 
            if y>top(x)+16+5*21+2 or x<690-row*12: x+=w; continue
            i=int(r.integers(0,9)); i=(i+1)%9 if i==last else i; last=i; m=t(C6[i]); d=mix(m,'#23305e',.28); e=mix(m,'#ffffff',.38 if not lit else .1)
            c.poly([(x,y),(x+w,y),(x+w,y-h),(x,y-h)],m); c.poly([(x,y),(x+w*.24,y),(x+w*.24,y-h),(x,y-h)],d); rf='#ffffff' if snow else e
            if i%3==1: Q=t(['#3f7fc4','#d9573f','#2f9a78'][int(r.integers(0,3))]) if not snow else '#ffffff'; c.poly([(x-2,y-h),(x+w+2,y-h),(x+w-5,y-h-9),(x+5,y-h-9)],Q); c.poly([(x-2,y-h),(x+w+2,y-h),(x+w+1,y-h-2.400),(x-1,y-h-2.400)],mix(Q,'#23305e',.3))
            else:
                c.poly([(x-1.500,y-h),(x+w+1.500,y-h),(x+w+1.500,y-h-3.600),(x-1.500,y-h-3.600)],rf)
                if r.random()<.5: tx=x+w*r.uniform(.45,.7); tc=t('#2f86d6' if r.random()<.6 else '#f2c531'); c.poly([(tx,y-h-3.600),(tx+8,y-h-3.600),(tx+7,y-h-12),(tx+1,y-h-12)],tc); c.dot(tx+4,y-h-12,3.200,mix(tc,'#ffffff',.3 if not snow else .9),1.500)
            for u in((.34,.68) if w>31 else (.5,)):
                on=lit and r.random()<.7; q=x+w*u; g='#ffdc7c' if on else t('#4f86b4'); c.poly([(q,y-h+6),(q+7.500,y-h+6),(q+7.500,y-h+14.500),(q,y-h+14.500)],g); 
                if not on: c.poly([(q,y-h+6),(q+5,y-h+6),(q,y-h+12)],t('#d5effb'))
            if r.random()<.45: q=x+w*.5; c.poly([(q,y),(q+6,y),(q+6,y-9),(q,y-9)],mix(m,'#23305e',.5))
            x+=w+r.uniform(-1,3)
def land(k,p):
    c=C(); snow=k=='snow'; night=k=='night'; r=np.random.default_rng(12); G=p['g']; hz=452
    # 먼 산과 섬
    c.poly([(0,hz)]+curve([(0,418),(90,392),(190,410),(280,434),(380,hz)])+[(380,hz)],p['far'][1]); c.poly([(0,hz)]+curve([(0,434),(80,420),(170,434),(250,hz)])+[(250,hz)],p['far'][0])
    c.poly(curve([(820,hz),(900,424),(990,386),(1080,400),(1200,360)])+[(1200,hz+10)],p['far'][1]); c.poly(curve([(930,hz),(1020,424),(1110,416),(1200,392)])+[(1200,hz+10)],p['far'][0])
    # 바다
    sea=p['sea']; c.d.rectangle([0,hz*S,W*S,640*S],fill=hx(sea[1])+(255,)); c.d.rectangle([0,hz*S,W*S,(hz+13)*S],fill=hx(sea[0])+(255,)); c.poly([(0,520)]+curve([(0,520),(300,512),(600,522),(900,514),(1200,520)])+[(1200,640),(0,640)],sea[2])
    for i in range(120):
        x=r.normal(860,190) if k in('sun','night') else r.uniform(0,W); y=hz+4+r.random()**1.4*70; w=(5+(y-hz)*.32)*r.uniform(.5,1.3); c.line([(x-w,y),(x+w,y)],'#ffffff' if not night else '#ffeeb8',.9+(y-hz)*.016,a=int(r.uniform(90,230)))
    busan(c,k,p,hz,mix)
    # 언덕 뒤편과 마을
    back=curve([(560,560),(660,516),(780,500),(900,488),(1040,470),(1200,440)]); c.poly(back+[(1200,700),(400,700)],G[1]); c.poly(curve([(640,524),(780,500),(900,488),(1040,470),(1200,440)])+[(1200,474),(1040,494),(900,506),(760,518)],G[2])
    def tree(x,y,s,seed,trunk=True):
        q=np.random.default_rng(seed); T=p['tr']
        if trunk: tc='#6e4a3a' if not night else '#141c3a'; c.poly([(x-6*s,y),(x+7*s,y),(x+4*s,y-52*s),(x-3*s,y-52*s)],tc); c.poly([(x-6*s,y),(x-1*s,y),(x-.5*s,y-52*s),(x-3*s,y-52*s)],mix(tc,'#1d1626',.35)); c.line([(x,y-34*s),(x+20*s,y-58*s)],tc,3.4*s)
        B=[(-30,-62,27),(28,-60,28),(-14,-92,30),(20,-94,29),(2,-66,30),(4,-116,22)]
        if not trunk: B=[(-18,-14,17),(16,-13,18),(0,-26,19)]
        for bx,by,b in B: bump(c,x+bx*s,y+by*s,b*s,T[0],q)
        for bx,by,b in B: bump(c,x+(bx+4)*s,y+(by-4)*s,b*.84*s,T[1],q)
        for bx,by,b in B: bump(c,x+(bx+9)*s,y+(by-9)*s,b*.56*s,T[2],q,.7,9)
        for bx,by,b in B: 
            if bx>-20: bump(c,x+(bx+13)*s,y+(by-14)*s,b*.27*s,T[3],q,.62,7)
        if trunk:
            for i in range(26): a=q.uniform(0,6.283); d=q.uniform(.4,1); xx=x+np.cos(a)*48*s*d; yy=y-88*s+np.sin(a)*36*s*d; c.dot(xx,yy,2.4*s,T[3 if np.cos(a)*.6-np.sin(a)>0 else 1],1.6*s)
    def house(x,y,s,R=None):
        R=R or p['roof']; q=lambda a,b:(x+a*s,y+b*s); A=p['wall']
        c.poly([q(0,0),q(44,0),q(44,-27),q(0,-27)],A[0]); c.poly([q(0,0),q(-20,-5),q(-20,-31),q(0,-27)],A[1]); c.poly([q(-20,-31),q(0,-27),q(-9,-49)],A[1]); c.poly([q(0,-27),q(44,-27),q(44,-22),q(0,-22)],A[1])
        c.poly([q(-4,-25),q(49,-25),q(38,-51),q(-10,-51)],R[0]); c.poly([q(-4,-25),q(-10,-51),q(-25,-30),q(-22,-28),q(-10,-44)],R[1]); c.poly([q(-4,-25),q(49,-25),q(48,-28.5),q(-5,-28.5)],R[1])
        if not snow: 
            for i in (1,2,3): c.line([q(-4-1.6*i,-25-6.5*i),q(49-2.8*i,-25-6.5*i)],R[1],.7*s)
        lit=night or k=='rain'; g='#ffd977' if lit else '#6fb4dc'; 
        for a in (6,17): c.poly([q(a,-18),q(a+8.5,-18),q(a+8.5,-7),q(a,-7)],g); 
        if not lit: c.poly([q(6,-18),q(11,-18),q(6,-11)],'#d5f0fb'); c.poly([q(17,-18),q(22,-18),q(17,-11)],'#d5f0fb')
        c.poly([q(31,0),q(40,0),q(40,-19),q(31,-19)],'#8f5a43' if not night else '#3c2f55'); c.poly([q(28,-51),q(34,-51),q(34,-61),q(28,-61)],A[1]); c.poly([q(26.5,-61),q(35.5,-61),q(35.5,-64),q(26.5,-64)],A[0] if snow else R[1])
    village(c,k,p)
    # 앞 언덕
    F=curve([(0,566),(140,556),(300,552),(460,558),(600,572),(740,556),(880,534),(1040,526),(1200,520)]); c.poly(F+[(1200,H),(0,H)],G[1])
    fy=lambda x:np.interp(x,[q[0] for q in F],[q[1] for q in F])
    c.poly(F+curve([(1200,556),(1040,560),(880,572),(740,594),(600,606),(460,588),(300,580),(140,584),(0,592)]),G[3] if not snow else G[3]); c.poly(curve([(0,592),(140,584),(300,580),(460,588),(600,606),(740,594),(880,572),(1040,560),(1200,556)])+curve([(1200,650),(1000,640),(820,668),(640,690),(420,664),(200,672),(0,650)]),G[2])
    # 구름 그림자처럼 넓은 면
    c.poly(curve([(0,700),(180,680),(380,706),(560,700),(760,722),(980,690),(1200,716)])+[(1200,H),(0,H)],G[1]); 
    # 길
    L=curve([(604,574),(588,590),(600,614),(648,644),(672,690),(640,740),(560,H+10)]); R=curve([(622,574),(612,590),(632,612),(700,640),(748,690),(748,740),(730,H+10)]); c.poly(L+R[::-1],p['road'][0]); Li=[(x+(R[i][0]-x)*.2,y) for i,(x,y) in enumerate(L)]; c.poly(L+Li[::-1],p['road'][1])
    # 풀 무늬
    inroad=lambda x,y:any(abs(q[1]-y)<3 and q[0]-8<x<t[0]+8 for q,t in zip(L,R))
    for i in range(330):
        x=r.uniform(0,W); y=r.uniform(fy(x)+14,H); s=.4+(y-540)/170
        if inroad(x,y): continue
        col=G[3] if r.random()<.55 else G[1]; 
        if y>700: col=G[2] if r.random()<.7 else G[0]
        for a in (-.5,0,.55): c.poly([(x+a*5*s-1.3*s,y),(x+a*5*s+1.3*s,y),(x+a*13*s,y-(11-abs(a)*4)*s)],col)
    tree(1150,fy(1150)+40,1.35,52); tree(1040,fy(1040)+30,.8,53); tree(170,fy(170)+34,1.7,54); tree(60,fy(60)+26,1.25,55)
    # 전봇대
    pol=[(372,1.7,40),(552,.95,10)]; tops=[]; pc=p['pole']
    for x,s,o in pol:
        y=fy(x)+o; t=y-150*s; c.poly([(x-2.4*s,y),(x+2.4*s,y),(x+1.7*s,t),(x-1.7*s,t)],pc)
        for h_,w_ in((9,25),(23,18)): c.line([(x-w_*s,t+h_*s),(x+w_*s,t+h_*s)],pc,2.6*s)
        c.poly([(x+4*s,t+30*s),(x+12*s,t+30*s),(x+12*s,t+44*s),(x+4*s,t+44*s)],mix(pc,'#ffffff',.35)); 
        for w_ in(-23,-10,10,23): c.dot(x+w_*s,t+6*s,1.9*s,'#e9eef4' if not night else '#5b6aa0')
        tops.append([(x-23*s,t+5*s),(x+23*s,t+5*s),(x+16*s,t+20*s)])
        if snow: c.poly([(x-25*s,t+7.6*s),(x+25*s,t+7.6*s),(x+24*s,t+4.6*s),(x-24*s,t+4.6*s)],'#ffffff')
    wire=lambda a,b,sag:c.line([(a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t+sag*4*t*(1-t)) for t in np.linspace(0,1,26)],pc,1.1)
    for A,B in zip(tops,tops[1:]): [wire(a,b,13) for a,b in zip(A,B)]
    for a in tops[0]: wire((-20,a[1]-110),a,30)
    for a in tops[1]: wire(a,(742,506),12)
    c.save(f'{k}-land',88)
def grass(k,p,layer):
    r=np.random.default_rng(60+layer); c=C(W,300); G=p['g']; snow=k=='snow'; cols=[G[0],G[1],G[2]] if layer==0 else [G[1],G[2],G[3]]
    if snow: cols=['#a79c86','#c3b99f','#8d95a6']
    n=(250 if layer==0 else 170) if not snow else 34
    for i in range(n):
        x=r.uniform(-20,W+20); e=.62+.38*np.sin(x/120+layer*2.2)+(.3 if x<330 or x>1010 else 0); l=(88 if layer==0 else 72)*e*r.uniform(.6,1.25); a=r.normal(.22,.34); w=r.uniform(4,8)*(.4 if snow else 1); T=np.linspace(0,1,14); m=[(x+a*l*t*t*.8,304-l*t) for t in T]; le=[(q[0]-w*(1-t)**.7,q[1]) for q,t in zip(m,T)]; ri=[(q[0]+w*(1-t)**.7,q[1]) for q,t in zip(m,T)]; j=int(r.integers(0,3)); c.poly(le+ri[::-1],cols[j]); 
        if layer and not snow: c.poly(m+ri[::-1],mix(cols[j],G[0],.22))
    if k in('sun','cloud'):
        for i in range(17 if layer else 13):
            x=(i+r.uniform(.1,.9))*W/(17 if layer else 13); y=300-r.uniform(52,118); s=r.uniform(7,11); col,cd=[('#ffffff','#cfe0f2'),('#ffd23f','#f0a52a'),('#ff8a9b','#e4607c')][int(r.integers(0,3))]; c.line([(x,y),(x-4,304)],G[0],2.4)
            for a in range(6): q=a/6*6.283+.3; c.dot(x+np.cos(q)*s*.72,y+np.sin(q)*s*.6,s*.5,cd if np.sin(q)>.4 else col,s*.44)
            c.dot(x,y,s*.36,'#f59a23' if col!='#ffd23f' else '#a85a1c')
    c.save(f'{k}-g{layer}',88)
for k,p in P.items():
    if only and k not in only: continue
    sky(k,p); clouds(k,p); land(k,p); grass(k,p,0); grass(k,p,1); print(k,flush=True)
