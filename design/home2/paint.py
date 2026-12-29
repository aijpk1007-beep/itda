"""날씨 띠: 또렷한 윤곽과 깨끗한 면으로 그린다. python3 cel.py <출력 폴더> [이름…]"""
import numpy as np, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
OUT=sys.argv[1]; only=sys.argv[2:]; W,H=1000,370; S=3; OW=1200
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
P={
'sun':dict(cl=['#ffffff','#d5e8fa','#a4cbf0','#86b6e6'],mt=['#1f6f86','#2f8f8c','#175a78'],sea=['#0b5fc0','#1580d6','#2aa6e4','#5cc8ec'],g=['#1c6b2c','#2f9236','#58b83c','#a3dc52'],b=['#ffffff','#b7cfe8'],m=('#ffffff',0)),
'cloud':dict(cl=['#f6f9fc','#d2dde8','#aebfd0','#93a8be'],mt=['#4a7787','#5d8f92','#3c6579'],sea=['#3f75a3','#5189b3','#6ea5c4','#93c0d4'],g=['#2a6039','#417d43','#649e4c','#9cbf66'],b=['#f3f6f8','#b3c2d1'],m=('#8fa6b8',.18)),
'rain':dict(cl=['#8599ad','#6d849b','#566f89','#465d78'],mt=['#345466','#43677a','#2a4759'],sea=['#294f70','#345f80','#467590','#6590a5'],g=['#1a463a','#2a6046','#437a50','#6b9a62'],b=['#c4cfd9','#7f93a6'],m=('#2c4258',.4)),
'snow':dict(cl=['#ffffff','#dde7f1','#bccde0','#a3b8d1'],mt=['#c6d6e6','#e3ecf5','#a9c0d8'],sea=['#3f74a3','#4f86b3','#6b9fc4','#93bcd6'],g=['#a3bad4','#c6d6e8','#e4edf6','#ffffff'],b=['#ffffff','#b5c7db'],m=('#b9cbe0',.12)),
'night':dict(cl=['#7389c6','#566ba8','#40568f','#33477c'],mt=['#1c2f66','#27407d','#142453'],sea=['#13296a','#1a357d','#264a97','#3b66b2'],g=['#0c2c40','#14435a','#1f5f6c','#3a8583'],b=['#8c9ccf','#4f629e'],m=('#141f55',.55))}
HZ=258
def streak(c,x,y,w,h,T,seed):
    """가로로 길게 흐르는 조각구름"""
    r=np.random.default_rng(seed)
    for i in range(7):
        a=x+r.uniform(-.34,.34)*w; b=y+r.uniform(-.5,.5)*h-(a-x)*.14; q=w*r.uniform(.12,.3); e=h*r.uniform(.12,.26)
        up=[(a-q+2*q*t,b-e*np.sin(t*3.14)**.8*(1+.35*np.sin(t*17+i))) for t in np.linspace(0,1,30)]; c.poly(up+[(a+q*.5,b+e*.35),(a-q*.4,b+e*.4)],T[1] if i<2 else T[0])
def clouds(k,p):
    c=C(1100,HZ+4); T=p['cl']
    if k in('sun','night'): cloud(c,1000,262,420,150 if k=='sun' else 120,T,14); cloud(c,890,246,300,205 if k=='sun' else 130,T,5); cloud(c,700,240,230,46,T,31,True); streak(c,700,84,190,26,T,3); streak(c,560,176,150,18,T,4); streak(c,470,226,120,12,T,6)
    else:
        for x,b,w,h,s in((960,250,430,190,14),(700,246,330,110,5),(480,250,260,50,31)): cloud(c,x,b,w,h,T,s,h<60)
        for x,y,w,h,q in((600,70,230,24,3),(470,150,170,18,4),(760,38,180,16,6)): streak(c,x,y,w,h,T,q)
    c.save(f'{k}-c')
def land(k,p):
    c=C(); r=np.random.default_rng(3); M=p['mt']; snow=k=='snow'; night=k=='night'; lit=night or k=='rain'; t=lambda q:mix(q,*p['m'])
    # 산
    R=curve([(400,HZ),(500,247),(590,232),(680,206),(760,198),(840,176),(920,170),(1000,150)]); c.poly(R+[(1000,HZ+20),(400,HZ+20)],M[0])
    ry=lambda x:np.interp(x,[a for a,_ in R],[b for _,b in R])
    for i in range(15): x=560+i*30+r.uniform(-8,8); y=ry(x)+3; h=(HZ-y)*r.uniform(.45,.85); w=r.uniform(16,34); c.poly([(x,y),(x+w*.9,y+h*.55),(x+w*1.3,y+h),(x+w*.3,y+h*.8),(x-w*.15,y+h*.35)],M[1] if i%2 else M[2])
    # 도시
    x=640
    while x<905:
        w=r.uniform(7,14); h=r.uniform(8,20)+(16 if 740<x<840 and r.random()<.55 else 0); c.poly([(x,HZ),(x+w,HZ),(x+w,HZ-h),(x,HZ-h)],p['b'][0]); c.poly([(x,HZ),(x+w*.38,HZ),(x+w*.38,HZ-h),(x,HZ-h)],p['b'][1])
        for q in np.arange(HZ-h+3,HZ-3,4.2): 
            if not lit: c.line([(x+w*.48,q),(x+w-1.4,q)],p['b'][1],1)
            elif r.random()<.7: c.line([(x+w*r.uniform(.15,.4),q),(x+w-1.6,q)],'#ffe08a',1.5)
        x+=w+r.uniform(0,3)
    # 광안대교
    dk=HZ-11; col=t('#ffffff'); sh=t('#a9c3dc'); A,B,top=478,584,HZ-56
    c.line([(392,dk+2.4),(676,dk+2.4)],sh,3); c.line([(392,dk),(676,dk)],col,2.2)
    cab=lambda x: top+2+(dk-4-top)*(1-((x-(A+B)/2)/((B-A)/2))**2) if A<=x<=B else top+2+(dk-top-2)*min(1,(A-x if x<A else x-B)/56)**.85
    for x in np.arange(A-54,B+55,6.6): c.line([(x,cab(x)),(x,dk)],col,.7,200)
    L=[(x,cab(x)) for x in np.arange(A-56,B+57,2)]; c.line(L,col,1.7)
    for x in(A,B): c.poly([(x-2.6,HZ),(x+2.6,HZ),(x+2,top),(x-2,top)],col); c.poly([(x-2.6,HZ),(x-.6,HZ),(x-.6,top),(x-2,top)],sh)
    for x in(400,424,638,662): c.line([(x,dk),(x,HZ)],sh,2.4)
    if night:
        for i,x in enumerate(np.arange(A-54,B+55,6.6)): q=['#6fe8ff','#8fb0ff','#cf97ff','#ff9ad4','#ffd97f'][min(4,int(i/33*5))]; c.dot(x,cab(x),1.5,q); c.dot(x,dk+1,1.2,q)
    # 바다
    S4=p['sea']; c.d.rectangle([0,HZ*S,W*S,H*S],fill=hx(S4[0])+(255,)); bands=[(HZ+16,S4[1]),(HZ+46,S4[2]),(HZ+82,S4[3])]
    for y,q in bands: e=[(x,y+3.5*np.sin(x/41+y)+2*np.sin(x/17+y)) for x in range(0,1001,8)]; c.poly(e+[(1000,H),(0,H)],q)
    for i in range(150):
        y=HZ+3+r.random()**1.3*104; d=(y-HZ)/110; x=r.uniform(-20,1000); w=(9+46*d)*r.uniform(.5,1.4); e=(.6+2.6*d)*r.uniform(.6,1.2); q=S4[min(3,int(d*3.2)+1)] if r.random()<.55 else S4[max(0,int(d*3))]; q='#ffffff' if r.random()<.2 and not night else q
        T=np.linspace(0,1,16); u=[(x-w+2*w*a,y-e*np.sin(a*3.14)+e*.5*np.sin(a*9)) for a in T]; v=[(x-w+2*w*a,y+e*.35*np.sin(a*3.14)+e*.5*np.sin(a*9)) for a in T]; c.poly(u+v[::-1],q)
    # 테트라포드와 등대
    tc=[t('#dfe3e4'),t('#aab3ba'),t('#7d8791')]; q=np.random.default_rng(8); X=[]
    for row,(n,y) in enumerate([(5,254),(8,264),(10,275),(11,287)]):
        for i in range(n): X.append((1012-(i+.5)*17-row*3+q.uniform(-4,4),y+q.uniform(-3,3)))
    for x,y in X:
        a=q.uniform(0,3.14)
        for j in range(3): b=a+j*2.09; c.line([(x,y),(x+np.cos(b)*9,y+np.sin(b)*6.5)],tc[2],8.5); c.dot(x+np.cos(b)*9,y+np.sin(b)*6.5,4.3,tc[2])
        for j in range(3): b=a+j*2.09; c.line([(x-.8,y-1.6),(x+np.cos(b)*8.6-.8,y+np.sin(b)*6-1.6)],tc[1],6); c.dot(x+np.cos(b)*9-.8,y+np.sin(b)*6.5-1.6,3.3,tc[0] if not snow else '#ffffff')
    x,y=934,252; R1,R2,R3=t('#ee4436'),t('#b9281f'),t('#ff7a62'); c.poly([(x-15,y),(x+15,y),(x+10.5,y-56),(x-10.5,y-56)],R1); c.poly([(x-15,y),(x-6,y),(x-4.4,y-56),(x-10.5,y-56)],R2); c.poly([(x+6,y),(x+10,y),(x+7,y-56),(x+4.6,y-56)],R3)
    c.d.rectangle([(x-14)*S,(y-60)*S,(x+14)*S,(y-55)*S],fill=hx(R2)+(255,)); c.d.rectangle([(x-7.5)*S,(y-74)*S,(x+7.5)*S,(y-60)*S],fill=hx('#ffe79a' if lit else '#bfe4f7')+(255,)); 
    for a in(-7.5,-2.5,2.5,7.5): c.line([(x+a,y-74),(x+a,y-60)],R2,1.3)
    c.poly([(x-10,y-73),(x+10,y-73),(x+5,y-81),(x-5,y-81)],R1 if not snow else '#ffffff'); c.line([(x,y-81),(x,y-88)],R2,1.6); c.poly([(x-3.4,y-30),(x+2.6,y-30),(x+2.6,y-38),(x-3.4,y-38)],t('#5b2a2c'))
    c.save(f'{k}-land',90)
def grass(k,p):
    c=C(); r=np.random.default_rng(21); G=p['g']; snow=k=='snow'; t=lambda q:mix(q,*p['m']); hy=lambda x:np.interp(x,[270,380,520,700,850,1000],[372,356,336,312,300,292]); c.poly([(270,372)]+curve([(270,372),(380,360),(520,345),(700,326),(850,318),(1000,312)])+[(1000,372)],G[1] if not snow else G[3])
    if snow: c.poly([(330,372)]+curve([(330,372),(520,360),(760,344),(1000,340)])+[(1000,372)],G[2])
    n=330 if not snow else 46; O=sorted([(r.uniform(290,1015),r.random()) for _ in range(n)],key=lambda q:q[1])
    def plume(x,y,l,a):
        T=np.linspace(0,1,22); m=[(x+a*l*q**1.7,y-l*q+l*.22*q**3) for q in T]; c.line(m,G[1] if not snow else '#a8977a',2.2); e=m[13:]; w=[6.2*np.sin((i+.6)/len(e)*3.0)+.6 for i in range(len(e))]; A=t('#fff3da'); B=t('#e3c79c'); c.poly([(p0[0]-v*.35,p0[1]-v) for p0,v in zip(e,w)]+[(p0[0]+v*.35,p0[1]+v) for p0,v in zip(e,w)][::-1],A); c.poly(e+[(p0[0]+v*.35,p0[1]+v) for p0,v in zip(e,w)][::-1],B)
    done=False
    for i,(x,z) in enumerate(O):
        if z>.38 and not done:
            done=True
            for a in((472,64,.62),(585,92,.58),(668,104,.6),(768,92,.62),(872,82,.66)): plume(a[0],hy(a[0])+26,a[1],a[2])
        y=hy(x)+18+z*62; l=r.uniform(44,86)*(.6+.4*(x-290)/710); a=r.normal(.62,.26); w=r.uniform(2.6,4.6); T=np.linspace(0,1,13); m=[(x+a*l*q**1.8,y-l*q+l*.2*q**3) for q in T]; le=[(q[0]-w*(1-u)**.75,q[1]) for q,u in zip(m,T)]; ri=[(q[0]+w*(1-u)**.75,q[1]) for q,u in zip(m,T)]
        if snow: c.poly([(q[0]+(u-q[0])*.45,v) for q,(u,v) in zip(m,le)]+[(q[0]+(u-q[0])*.45,v) for q,(u,v) in zip(m,ri)][::-1],['#b3a284','#8fa3ba','#d0c3a6'][i%3]); continue
        j=int(np.clip(r.normal(1.1+z*1.3,.7),0,3)); c.poly(le+ri[::-1],G[j]); c.poly(m+ri[::-1],mix(G[j],G[0],.38))
    if not snow:
        for x,y,q in((800,322,27),(884,300,25),(862,345,15),(955,296,13)):
            for u in range(13): 
                b=u/13*6.283+.2; ca,sa=np.cos(b),np.sin(b)*.72; E=[(x+ca*q*v-sa*q*.17*np.sin(v**1.3*3.14),y+sa*q*v+ca*q*.17*np.sin(v**1.3*3.14)) for v in np.linspace(.1,1,12)]+[(x+ca*q*v+sa*q*.17*np.sin(v**1.3*3.14),y+sa*q*v-ca*q*.17*np.sin(v**1.3*3.14)) for v in np.linspace(1,.1,12)]; c.poly(E,t('#ffffff') if u%3 else t('#d7e6f5'))
            c.dot(x,y+1,q*.31,t('#e98a12'),q*.24); c.dot(x,y-.6,q*.27,t('#ffc928'),q*.19)
    c.save(f'{k}-g',90)
for k,p in P.items():
    if only and k not in only: continue
    clouds(k,p); land(k,p); grass(k,p); print(k,flush=True)
