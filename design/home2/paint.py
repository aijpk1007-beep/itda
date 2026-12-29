import numpy as np, sys
from PIL import Image, ImageDraw, ImageFilter
OUT=sys.argv[1]; only=sys.argv[2:] 
W,H=1200,800
def noise(w,h,cell,seed,oct=4,gain=.5):
    r=np.random.default_rng(seed); out=np.zeros((h,w),np.float32); a=1;t=0
    for o in range(oct):
        c=max(2,cell/2**o); g=r.random((int(h/c)+3,int(w/c)+3)).astype(np.float32)
        im=Image.fromarray(g).resize((int((g.shape[1])*c),int(g.shape[0]*c)),Image.BICUBIC); out+=a*np.asarray(im)[:h,:w]; t+=a; a*=gain
    return out/t-.5
def ss(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
def hx(s): return np.array([int(s[i:i+2],16) for i in (1,3,5)],np.float32)
def ramp(v,stops):
    out=np.zeros(v.shape+(3,),np.float32)+hx(stops[0][1])
    for (p0,c0),(p1,c1) in zip(stops,stops[1:]): t=np.clip((v-p0)/(p1-p0),0,1)[...,None]; m=(v>=p0)[...,None]; out=np.where(m,hx(c0)*(1-t)+hx(c1)*t,out)
    return out
def save(rgb,a,name,q=86):
    arr=np.clip(rgb,0,255); 
    if a is None: Image.fromarray(arr.astype(np.uint8)).save(f'{OUT}/{name}.webp',quality=q)
    else: Image.fromarray(np.dstack([arr,np.clip(a,0,1)*255]).astype(np.uint8),'RGBA').save(f'{OUT}/{name}.webp',quality=q,alpha_quality=88)
def puffs(w,h,ps,tones,seed,L=(.55,-.75,.45),warp=16,cuts=(.12,.42,.72),soft=.09,base=None):
    """둥근 덩어리를 쌓아 물감처럼 네 톤으로 칠한다"""
    n1=noise(w,h,70,seed,5,.6)*2; n2=noise(w,h,70,seed+1,5,.6)*2; f=noise(w,h,26,seed+2,4,.6)*2; big=noise(w,h,150,seed+3,3)*2
    yy,xx=np.mgrid[0:h,0:w].astype(np.float32); X=xx+n1*warp; Y=yy+n2*warp
    z=np.full((h,w),-1e9,np.float32); sh=np.zeros((h,w),np.float32); al=np.zeros((h,w),np.float32); L=np.array(L); L=L/np.linalg.norm(L)
    for (cx,cy,r,dz) in ps:
        x0,x1=max(0,int(cx-r-warp*2)),min(w,int(cx+r+warp*2)); y0,y1=max(0,int(cy-r-warp*2)),min(h,int(cy+r+warp*2))
        if x0>=x1 or y0>=y1: continue
        s=np.s_[y0:y1,x0:x1]; dx=(X[s]-cx)/r; dy=(Y[s]-cy)/r; d2=dx*dx+dy*dy; ins=d2<1; zz=np.where(ins,np.sqrt(np.clip(1-d2,0,1)),0)
        zv=np.where(ins,zz*r+dz,-1e9); m=zv>z[s]; z[s]=np.where(m,zv,z[s]); lit=dx*L[0]+dy*L[1]+zz*L[2]; sh[s]=np.where(m,lit,sh[s]); al[s]=np.maximum(al[s],ss(1,.93,np.sqrt(d2)))
    v=sh*.62+.3+f*.22+big*.16
    if base is not None: v-=ss(base-130,base,yy)*.5
    c=np.zeros((h,w,3),np.float32)+hx(tones[0])
    for k,t in enumerate(cuts): m=ss(t-soft,t+soft,v)[...,None]; c=c*(1-m)+hx(tones[k+1])*m
    c*=(1+noise(w,h,9,seed+5,3)[...,None]*.05)
    if base is not None: al*=1-ss(base-26,base+20,yy+n1*34)
    return c,al
def leaves(im,ps,tones,seed,size,n):
    """잎 덩어리: 어두운 바탕 위에 밝은 쪽일수록 밝은 잎을 붓으로 찍는다"""
    r=np.random.default_rng(seed); d=ImageDraw.Draw(im,'RGBA'); T=[hx(t) for t in tones]
    for x,y,q,z in ps: d.ellipse([x-q*.93,y-q*.93,x+q*.93,y+q*.93],fill=tuple(int(v) for v in T[0])+(255,))
    pts=[]
    for x,y,q,z in ps:
        for _ in range(int(n*q*q/300)+4):
            a=r.uniform(0,6.283); t=r.random()**.5*1.08; dx,dy=np.cos(a)*t,np.sin(a)*t; pts.append((dx*.45-dy*.72+r.normal(0,.2),x+dx*q,y+dy*q))
    pts.sort(key=lambda p:p[0])
    for l,x,y in pts:
        v=np.clip((l+.85)/1.75*3.3,0,2.999); i=int(v); c=T[i]*(1-(v-i))+T[i+1]*(v-i); c=np.clip(c*(1+r.normal(0,.035)),0,255); w=size*r.uniform(.6,1.3); d.ellipse([x-w,y-w*.62,x+w,y+w*.62],fill=tuple(int(v) for v in c)+(255,))
def cumulus(r,cx,base,width,height,n):
    ps=[]
    for i in range(n):
        u=r.uniform(-1,1); env=(1-abs(u)**1.7)*(.7+.3*np.sin(u*5+cx)**2); t=r.random()**.8
        rad=max(height*(.27-.13*t),width*.115*(1-.3*t))*(1-.35*abs(u))*r.uniform(.75,1.15); ps.append((cx+u*width/2,base-t*env*height,rad,t*-30+r.uniform(0,26)))
    return ps
# --- 날씨마다의 색
P={
'sun':dict(sky=[(0,'#2f7fc9'),(.35,'#5ba6de'),(.7,'#a3d3ec'),(1,'#dcefe9')],cl=('#8fb2d6','#c3d7e8','#f2f4ee','#fffdf2'),far='#8fb9c9',hill=['#6fa58e','#7cb06d','#86bb58'],g=['#3f7d3c','#62a040','#8fc24c','#c3dc6a'],tree=('#24523c','#357046','#559447','#93bd58'),mul=(1,1,1)),
'cloud':dict(sky=[(0,'#7fa3bf'),(.5,'#a9c3d1'),(1,'#d9e2dc')],cl=('#8a9cb0','#b1bfca','#d8dedd','#f3f1e8'),far='#93aeb8',hill=['#75988a','#7da071','#86a864'],g=['#446f40','#658f49','#88ab56','#b2c474'],tree=('#2a4d3e','#3e6748','#5c854e','#8ba663'),mul=(1,1,1)),
'rain':dict(sky=[(0,'#4e6478'),(.5,'#7488981'[:7]),(1,'#a7b6b8')],cl=('#4b5c6e','#66798a','#8696a2','#a9b4b8'),far='#71888f',hill=['#557a72','#587c60','#5e8557'],g=['#2c5538','#417040','#5d8a4b','#86a663'],tree=('#1c3a33','#2a5040','#426b48','#648a59'),mul=(1,1,1)),
'snow':dict(sky=[(0,'#8c9fb8'),(.5,'#b3c0cf'),(1,'#e4e5e6')],cl=('#96a3b8','#b6c0ce','#d6dbe2','#f1f1f1'),far='#b0bfce',hill=['#c5d1dd','#d5dee6','#e4eaee'],g=['#a9bccf','#cbd8e4','#e8eef2','#fbfcfb'],tree=('#50697a','#8ba1b1','#d4dee6','#fbfcfb'),mul=(1,1,1)),
'night':dict(sky=[(0,'#101b42'),(.5,'#23386b'),(.85,'#3f5d8d'),(1,'#6d86a6')],cl=('#26375f','#3a4e7a','#566d97','#8398b5'),far='#34507a',hill=['#254566','#22435a','#20424d'],g=['#0f2a35','#183c3f','#27534a','#477562'],tree=('#0c2230','#14323a','#204846','#3b6757'),mul=(1,1,1))}
P['rain']['sky'][1]=(.5,'#748898')
def strokes(d,r,n,ys,cols,ln,wd,nx,lean=0,snow=False):
    for _ in range(n):
        x=r.uniform(-10,W+10); y=ys(r,x); k=(y-H*.55)/(H*.45); k=np.clip(k,.05,1); v=nx[int(np.clip(y,0,H-1)),int(np.clip(x,0,W-1))]+r.normal(0,.12)+.5
        i=int(np.clip(v*len(cols),0,len(cols)-1)); c=tuple(int(q) for q in np.clip(hx(cols[i])*(1+r.normal(0,.03)),0,255)); l=ln*k*r.uniform(.6,1.3); a=lean+r.normal(0,.35)
        if snow: d.line([(x,y),(x+l*2.2,y+r.normal(0,1.5))],fill=c+(150,),width=max(1,int(wd*k)))
        else: d.line([(x,y),(x+a*l*.5,y-l*.6),(x+a*l,y-l)],fill=c+(255,),width=max(1,int(wd*k)))
def ridge(seed,base,amp,cell): 
    n=noise(W,8,cell,seed,3,.45)[3]; return base+n*2*amp
def land(k,p):
    snow=k=='snow'; night=k=='night'; rgb=np.zeros((H,W,3),np.float32); al=np.zeros((H,W),np.float32); yy,xx=np.mgrid[0:H,0:W].astype(np.float32)
    def lay(line,cols,seed,cell):
        nonlocal rgb,al
        e=noise(W,8,7,seed+9,2)[3]*4; m=ss(-1.2,1.2,yy-(line+e)[None,:]); n=noise(W,H,cell,seed,4)*1.4+noise(W,H,14,seed+3,3)*.7; dep=np.clip((yy-line[None,:])/170,0,1)
        c=ramp(np.clip(n+.5-dep*.12,0,1),[(i/(len(cols)-1),c) for i,c in enumerate(cols)]); rgb=rgb*(1-m[...,None])+c*m[...,None]; al=np.maximum(al,m)
    def mix(a,b,t): q=hx(a)*(1-t)+hx(b)*t; return '#%02x%02x%02x'%tuple(int(v) for v in q)
    # 먼 산
    l0=ridge(5,H*.545,62,330); lay(l0,[p['far'],mix(p['far'],p['hill'][0],.35)],11,170)
    l1=ridge(8,H*.6,40,260); lay(l1,[mix(p['far'],p['hill'][0],.7),p['hill'][0],mix(p['hill'][0],p['g'][2],.25)],12,120)
    im=Image.fromarray(np.dstack([rgb,al*255]).clip(0,255).astype(np.uint8),'RGBA')
    # 숲
    r=np.random.default_rng(3); ps=[]
    for i in range(210):
        x=r.uniform(0,W); 
        if 500<x<720 and r.random()<.8: continue
        g=l1[int(np.clip(x,0,W-1))]+34+10*np.sin(x/90); ps.append((x,g-r.uniform(0,17),r.uniform(9,21),r.uniform(0,8)))
    leaves(im,sorted(ps,key=lambda q:q[1]),[mix(t,p['hill'][0],.34) for t in p['tree']],41,2.6,60)
    rgb=np.asarray(im)[...,:3].astype(np.float32); al=np.asarray(im)[...,3].astype(np.float32)/255
    l2=ridge(17,H*.675,20,420); lay(l2,[p['hill'][1],p['hill'][2],p['g'][2] if not snow else p['hill'][2]],13,150)
    im=Image.fromarray(np.dstack([rgb,al*255]).clip(0,255).astype(np.uint8),'RGBA'); d=ImageDraw.Draw(im,'RGBA')
    # 밭과 길
    fy=lambda x:l2[int(np.clip(x,0,W-1))]
    path=[(560,fy(560)+4),(590,fy(560)+4),(566,H*.735),(640,H*.80),(720,H*.9),(850,H+5),(560,H+5),(520,H*.9),(535,H*.8),(515,H*.735)]
    # 부드러운 길
    big=Image.new('L',(W,H),0); ImageDraw.Draw(big).polygon(path,fill=255); big=big.filter(ImageFilter.GaussianBlur(9)); m=ss(.42,.58,np.asarray(big)/255+noise(W,H,22,77,3)*.35)[...,None]
    pc=ramp(np.clip(noise(W,H,46,78,4)*1.5+.5,0,1),[(0,'#c9b083'),(.5,'#dcc79a'),(1,'#ecdcb4')] if not snow else [(0,'#c4d0dd'),(1,'#dde5ec')]); 
    if night: pc=pc*.34+np.array([20,42,70])
    if k=='rain': pc=pc*.66+np.array([10,18,28])
    arr=np.asarray(im).astype(np.float32); arr[...,:3]=arr[...,:3]*(1-m*.95)+pc*m*.95; im=Image.fromarray(arr.clip(0,255).astype(np.uint8),'RGBA'); d=ImageDraw.Draw(im,'RGBA')
    # 풀
    nx=noise(W,H,95,55,4)*1.6; mk=np.asarray(big)
    def ys(r,x):
        while True:
            y=fy(x)+8+(H-fy(x))*r.random()**.85
            xi=int(np.clip(x,0,W-1)); yi=int(np.clip(y,0,H-1))
            return y if mk[yi,xi]<118 or r.random()<.03 else -50
    ord_=np.random.default_rng(9)
    if snow: strokes(d,ord_,1500,ys,p['g'][1:],20,3,nx,0,True); strokes(d,ord_,260,ys,['#8a8f86','#a59f88'],15,2,nx,.2)
    else: strokes(d,ord_,15000,ys,p['g'],21,3,nx,.35)
    # 집
    def tint(c,dk=.0): 
        c=hx(c); 
        if night: c=c*.36+np.array([14,24,52])
        if k=='rain': c=c*.74+np.array([8,14,22])
        return tuple(int(v) for v in np.clip(c*(1-dk),0,255))+(255,)
    def house(x,y,s,roof='#c8553d'):
        q=lambda px,py:(x+px*s,y+py*s); R='#e9eef2' if snow else roof
        d.polygon([q(0,0),q(46,0),q(46,-30),q(0,-30)],fill=tint('#f3e9d2')); d.polygon([q(46,0),q(68,-5),q(68,-33),q(46,-30)],fill=tint('#cfc0a4')); 
        d.polygon([q(-6,-28),q(51,-28),q(61,-56),q(8,-56)],fill=tint(R)); d.polygon([q(51,-28),q(73,-33),q(61,-56)],fill=tint(R,.22))
        for i in range(1,5): d.line([q(-6+3.4*i,-28-6.8*i+6),q(51+2.4*i,-28-6.8*i+6)],fill=tint(R,.12),width=max(1,int(s)))
        lit=(255,214,120,255) if night else tint('#6f8f9c'); d.rectangle([*q(7,-22),*q(18,-11)],fill=lit); d.rectangle([*q(30,-22),*q(39,0)],fill=lit if night else tint('#8a5a3c')); d.line([q(12.5,-22),q(12.5,-11)],fill=tint('#f3e9d2'),width=max(1,int(s)))
        d.rectangle([*q(43,-66),*q(49,-52)],fill=tint('#b9a48a'))
    hx0=700; house(hx0,fy(hx0)+22,1.25); house(830,fy(830)+13,.78,'#5f7f95')
    # 큰 나무
    def tree(x,y,s,seed):
        r=np.random.default_rng(seed); tr=tint('#6b4a33'); d.polygon([(x-7*s,y),(x+8*s,y),(x+4*s,y-60*s),(x-3*s,y-60*s)],fill=tr); ps=[]
        for i in range(26):
            a=r.uniform(0,6.283); q=r.random()**.55; ps.append((x+np.cos(a)*q*47*s,y-88*s+np.sin(a)*q*37*s,r.uniform(13,22)*s,0))
        ps.sort(key=lambda q:q[1]+q[0]*-.2,reverse=True); k3=len(ps)//3
        for a in range(0,len(ps),4): leaves(im,ps[a:a+4],p['tree'],seed+a,3.1*s**.5,95)
    tree(655,fy(655)+30,.95,61); tree(905,fy(905)+32,1.25,62); tree(965,fy(965)+36,.95,63); tree(120,fy(120)+42,1.5,64); tree(205,fy(205)+36,1.05,65)
    d=ImageDraw.Draw(im,'RGBA')
    # 전봇대
    pol=[(330,1.65),(452,1.08),(520,.78),(566,.56)]; tops=[]
    for x,s in pol:
        y=fy(x)+(30 if s>1.5 else 16 if s>1 else 8); t=y-132*s; d.line([(x,y),(x+1,t)],fill=tint('#5d5146'),width=max(2,int(5*s))); 
        for h_,w_ in((9,25),(23,19)): d.line([(x-w_*s,t+h_*s),(x+w_*s,t+(h_-3)*s)],fill=tint('#5d5146'),width=max(1,int(3*s)))
        tops.append([(x-24*s,t+8*s),(x+24*s,t+5*s),(x+18*s,t+20*s)])
    def wire(a,b,sag,w): pts=[(a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t+sag*4*t*(1-t)) for t in np.linspace(0,1,24)]; d.line(pts,fill=tint('#4a4540')[:3]+(190,),width=w)
    for A,B in zip(tops,tops[1:]): 
        for a,b in zip(A,B): wire(a,b,15,1)
    for a in tops[0]: wire((-20,a[1]-95),a,34,2)
    arr=np.asarray(im).astype(np.float32); al=arr[...,3]/255; rgb=arr[...,:3]*(1+noise(W,H,8,91,2)[...,None]*.06); save(rgb,al,f'{k}-land')
def grass(k,p,layer):
    r=np.random.default_rng(100+layer); im=Image.new('RGBA',(W,300),(0,0,0,0)); d=ImageDraw.Draw(im,'RGBA'); snow=k=='snow'
    cols=p['g'] if not snow else ['#9fb3c7','#c4d2df','#e6edf2','#b0a88e']; base=296
    for i in range(1500 if not snow else 330):
        x=r.uniform(-20,W+20); e=.55+.45*np.sin(x/140+layer*2)+(.35 if x<260 or x>960 else 0); l=(70+95*r.random())*e*(1 if layer else .8); a=r.normal(.25,.3); v=int(np.clip(r.normal(1.2+layer*.4,.9),0,len(cols)-1)); c=tuple(int(q) for q in hx(cols[v]))+(255,); w=r.uniform(2.5,5)
        pts=[(x+a*l*t*t*.7,base+6-l*t) for t in np.linspace(0,1,9)]; left=[(q[0]-w*(1-i/8.2),q[1]) for i,q in enumerate(pts)]; right=[(q[0]+w*(1-i/8.2),q[1]) for i,q in enumerate(pts)]; d.polygon(left+right[::-1],fill=c)
    if k in('sun','cloud'):
        for i in range(34): 
            x=r.uniform(0,W); y=base-r.uniform(45,125); s=r.uniform(4,7); c=[(255,253,240),(255,215,92),(240,142,120)][int(r.integers(0,3))]
            d.line([(x,y),(x-3,base)],fill=(80,130,60,255),width=2)
            for a in range(6): q=a/6*6.283; d.ellipse([x+np.cos(q)*s-s*.62,y+np.sin(q)*s*.8-s*.62,x+np.cos(q)*s+s*.62,y+np.sin(q)*s*.8+s*.62],fill=c+(255,))
            d.ellipse([x-s*.5,y-s*.5,x+s*.5,y+s*.5],fill=(232,160,50,255))
    im.save(f'{OUT}/{k}-g{layer}.webp',quality=84,alpha_quality=88)
def sky(k,p):
    yy,xx=np.mgrid[0:H,0:W].astype(np.float32); v=yy/(H*.66)+noise(W,H,260,31,3)*.16+noise(W,H,40,32,3)*.025; c=ramp(np.clip(v,0,1),p['sky']); c*=(1+noise(W,H,10,33,2)[...,None]*.02)
    if k=='sun': 
        d=np.hypot(xx-930,(yy-150)); g=np.exp(-(d/210)**2)[...,None]*.65; c=c*(1-g)+hx('#fff6d0')*g; m=ss(62,54,d+noise(W,H,30,34,3)*10)[...,None]; c=c*(1-m)+hx('#fffbe2')*m
    if k=='night':
        r=np.random.default_rng(7); im=Image.fromarray(c.clip(0,255).astype(np.uint8)); dr=ImageDraw.Draw(im,'RGBA')
        band=noise(W,H,200,35,4)
        for i in range(700):
            x,y=r.uniform(0,W),r.uniform(0,H*.6); s=r.random()**5*2.6+.5; dr.ellipse([x-s,y-s,x+s,y+s],fill=(255,248,220,int(90+165*r.random())))
        c=np.asarray(im).astype(np.float32); d=np.hypot(xx-930,yy-160); g=np.exp(-(d/170)**2)[...,None]*.4; c=c*(1-g)+hx('#cfe0ff')*g; m=ss(58,54,d)*(1-ss(50,54,np.hypot(xx-906,yy-145)*1)*0); cres=ss(56,53,np.hypot(xx-903,yy-142)); m=(m*(1-cres))[...,None]; c=c*(1-m)+hx('#fff1c2')*m
    save(c,None,f'{k}-sky')
def clouds(k,p):
    CW=1600; h=620
    def mk(name,groups,seed,**a):
        r=np.random.default_rng(seed); ps=[]; bs=[]
        rgb=np.zeros((h,CW,3),np.float32); al=np.zeros((h,CW),np.float32)
        for i,(cx,b,w,hh,n) in enumerate(groups): c,q=puffs(CW,h,cumulus(r,cx,b,w,hh,n),p['cl'],seed+i*7,base=b+16,**a); m=q[...,None]; rgb=rgb*(1-m)+c*m; al=np.maximum(al,q)
        save(rgb,al,f'{k}-{name}')
    if k=='sun': mk('c1',[(300,400,250,80,70),(800,455,230,70,60),(1230,300,300,85,80)],200,warp=16,soft=.13); mk('c2',[(260,455,620,350,150),(1010,350,300,95,46),(1420,440,420,220,90)],300,warp=24)
    elif k=='night': mk('c1',[(330,400,330,70,70),(1220,330,380,80,80)],200,warp=16,soft=.13); mk('c2',[(230,455,560,210,110),(1380,430,420,160,80)],300,warp=22)
    elif k=='cloud': mk('c1',[(260,440,560,200,90),(900,450,620,190,100),(1430,440,420,190,80)],210,warp=18); mk('c2',[(230,300,620,230,130),(860,270,600,200,130),(1400,320,520,240,120)],310,warp=26)
    else: mk('c1',[(200,430,700,240,120),(820,440,700,230,120),(1420,430,560,240,100)],220,warp=20,soft=.15); mk('c2',[(180,235,760,250,150),(820,215,800,240,160),(1450,235,640,250,140)],320,warp=30,soft=.15)
def icons():
    def spr(ps,cl,name,base): 
        c,a=puffs(260,200,ps,cl,71,warp=9,cuts=(.1,.34,.6),soft=.17,base=base); im=Image.fromarray(np.dstack([c,a*255]).clip(0,255).astype(np.uint8),'RGBA'); bb=im.getbbox(); im.crop(bb).save(f'{OUT}/{name}.webp',quality=90)
    q=[(62,132,34,0),(100,98,46,-4),(150,92,52,-6),(196,126,38,0),(120,138,34,14),(162,140,32,16),(84,118,26,12),(132,74,30,2)]
    spr(q,P['sun']['cl'],'i-cloud',168); spr(q,('#6d7f94','#8a9bac','#b0bdc7','#d3dade'),'i-rain',168)
    yy,xx=np.mgrid[0:200,0:200].astype(np.float32); d=np.hypot(xx-100,yy-100)+noise(200,200,34,5,3)*9; l=((xx-100)*.5-(yy-100)*.8)/80; c=ramp(np.clip(.5+l*.5+noise(200,200,40,6,3)*.5,0,1),[(0,'#f2a63c'),(.45,'#ffc95a'),(1,'#ffeeb0')]); save(c,ss(78,74,d),'i-sun',90)
    m=ss(80,76,d)*(1-ss(74,70,np.hypot(xx-66,yy-78)+noise(200,200,34,8,3)*7)); save(ramp(np.clip(.5+l*.4+noise(200,200,40,6,3)*.6,0,1),[(0,'#e2b04e'),(.5,'#f6d47c'),(1,'#fff0c0')]),m,'i-moon',90)
if not only: icons()
for k,p in P.items():
    if only and k not in only: continue
    sky(k,p); clouds(k,p); land(k,p); grass(k,p,0); grass(k,p,1); print(k,flush=True)
