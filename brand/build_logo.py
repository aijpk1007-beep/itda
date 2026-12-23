"""it:da 확정 로고(중간 굵기)를 SVG로 만든다.

사용법: pip install fonttools && python3 build_logo.py <Roboto 가변 폰트.ttf>
폰트: https://github.com/google/fonts/tree/main/ofl/roboto (글자는 윤곽선으로 바뀌어 저장된다)
"""
import math,os,sys
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont as inst
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
O=os.path.dirname(os.path.abspath(__file__))+'/'
def hx(c):return[int(c[i:i+2],16)for i in(1,3,5)]
def mix(a,b,r):return'#%02X%02X%02X'%tuple(round(x+(y-x)*r)for x,y in zip(hx(a),hx(b)))

# --- 심볼 ---
PI=math.pi
def center(r=38,c=50,ext=.62,sm=9):
    """원 두 개를 접선으로 이은 누운 8자. 가운데 아래쪽 길에서 시작해 거기서 끝난다"""
    b=math.acos(r/c);L=c*math.sin(b);P=[]
    # 왼쪽 원의 접점 각도 ±b (원 중심 기준, y는 아래가 +)
    l0=(-c+r*math.cos(b),-r*math.sin(b))
    for i in range(60):
        u=(1-ext)+ext*i/60;P.append((l0[0]*u,l0[1]*u))
    for i in range(400):
        t=-b-(2*PI-2*b)*i/400;P.append((-c+r*math.cos(t),r*math.sin(t)))
    l1=(-c+r*math.cos(b),r*math.sin(b))
    for i in range(80):
        u=1-i/80;P.append((l1[0]*u,l1[1]*u))
    P+=[(0,0)]+[(-x,-y)for x,y in reversed(P)]
    # 일정 간격으로 다시 나눈 뒤 곡률을 부드럽게
    D=[0]
    for p,q in zip(P,P[1:]):D.append(D[-1]+math.dist(p,q))
    n=900;Q=[];j=0
    for i in range(n+1):
        s=D[-1]*i/n
        while j<len(D)-2 and D[j+1]<s:j+=1
        f=(s-D[j])/((D[j+1]-D[j])or 1);Q.append(tuple(P[j][k]+(P[j+1][k]-P[j][k])*f for k in(0,1)))
    for _ in range(3):
        w=sm*2;Q=[tuple(sum(Q[m][k]for m in range(i-min(w,i,n-i),i+min(w,i,n-i)+1))/(2*min(w,i,n-i)+1)for k in(0,1))for i in range(n+1)]
    return Q
STOPS=[(0,'#B9A9F2'),(.12,'#9C8CEB'),(.3,'#5B76E6'),(.44,'#2F55CC'),(.5,'#2A5FC2'),(.57,'#23789F'),(.72,'#2C9F86'),(.88,'#6CC7A4'),(1,'#A5DFC6')]
def col(u,S):
    for (a,c),(b,d) in zip(S,S[1:]):
        if u<=b:return mix(c,d,(u-a)/(b-a))
    return S[-1][1]
def sym(pid,sw=16,r=38,c=50,ext=.62,fade=26,stops=STOPS,mono=None,seg=6):
    Q=center(r,c,ext);n=len(Q)-1;N=[]
    for i in range(n+1):
        a,b=Q[max(i-1,0)],Q[min(i+1,n)];dx,dy=b[0]-a[0],b[1]-a[1];l=math.hypot(dx,dy);N.append((-dy/l*sw/2,dx/l*sw/2))
    pt=lambda i,s:'%.2f %.2f'%(Q[i][0]+s*N[i][0],Q[i][1]+s*N[i][1])
    o='';L=[0,0,0]
    def quad(i,j):
        I=list(range(i,j+1,2));return 'M'+'L'.join(pt(k,1)for k in I)+'L'+'L'.join(pt(k,-1)for k in reversed(I))+'Z'
    parts=[[],[],[]];e=n//5//seg*seg
    for i in range(0,n,seg):
        z=0 if i<e else 2 if i>=n-e else 1;j=min(i+seg+(2 if (i+seg<n and i+seg!=e and i+seg!=n-e) else 0),n)
        if i+seg in(e,n-e):j=i+seg+2
        parts[z].append(f'<path fill="{mono or col((i+seg/2)/n,stops)}" d="{quad(i,j)}"/>')
    # 끝 두 곳은 진행 방향으로 투명해진다
    d='';step=math.dist(Q[300],Q[301])
    for z,(i,j) in((0,(0,int(fade/step))),(2,(n,n-int(fade/step)))):
        x1,y1=Q[i];x2,y2=Q[j]
        d+=f'<linearGradient id="{pid}g{z}" gradientUnits="userSpaceOnUse" x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}"><stop offset="0" stop-color="#fff" stop-opacity="0"/><stop offset=".5" stop-color="#fff" stop-opacity=".45"/><stop offset="1" stop-color="#fff"/></linearGradient><mask id="{pid}m{z}" maskUnits="userSpaceOnUse" x="-130" y="-70" width="260" height="140"><rect x="-130" y="-70" width="260" height="140" fill="url(#{pid}g{z})"/></mask>'
    return f'<defs>{d}</defs><g mask="url(#{pid}m0)">{"".join(parts[0])}</g><g mask="url(#{pid}m2)">{"".join(parts[2])}</g>{"".join(parts[1])}'

# --- 글자 ---
f=inst(TTFont(sys.argv[1]),{'wght':700,'wdth':100});gs=f.getGlyphSet();cm=f.getBestCmap();k=100/f['head'].unitsPerEm
def word(txt,x):
    o=''
    for ch in txt:
        g=cm[ord(ch)];p=SVGPathPen(gs,lambda v:'%.1f'%v);gs[g].draw(TransformPen(p,(k,0,0,-k,x,0)));o+=p.getCommands();x+=gs[g].width*k-4.6
    return o,x
def wordmark(ink='#2F353E',b='#8CA3D8',g='#88B69E'):
    a,x=word('it',0);s=15.5;cx=x+13
    c=f'<rect x="{cx:.1f}" y="-47" width="{s}" height="{s}" rx="4.4" fill="{b}"/><rect x="{cx:.1f}" y="-{s}" width="{s}" height="{s}" rx="4.4" fill="{g}"/>'
    d,x=word('da',cx+s+9);return f'<path fill="{ink}" d="{a}{d}"/>{c}',x+4.6


# --- 조합 ---
wm,W=wordmark();wd,_=wordmark('#F4F2EE')
LIGHT=[(a,mix(c,'#FFFFFF',.28))for a,c in STOPS]
K=dict(r=34,c=52,ext=.6)
A=lambda pid='ita',**k:sym(pid,**{**K,'sw':18,**k})
S=lambda pid='its',**k:sym(pid,**{**K,'sw':22,**k})
def svg(vb,b):return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vb}" role="img" aria-label="it:da">{b}</svg>'
sq=lambda f:f'<rect width="512" height="512" rx="116" fill="{f}"/>'
hor=lambda w,y:svg(f'0 0 {W+116:.0f} 84',f'<g transform="translate(48 51) scale(.46)">{y}</g><g transform="translate(112 78)">{w}</g>')
stk=lambda y:svg(f'0 0 {W+20:.0f} 150',f'<g transform="translate({W/2+10:.1f} 30) scale(.58)">{y}</g><g transform="translate(10 144)">{wm}</g>')
ico=lambda f,y,z=1.9:svg('0 0 512 512',sq(f)+f'<g transform="translate(256 256) scale({z})">{y}</g>')
VB='-104 -52 208 104'
F={'symbol':svg(VB,A()),'symbol-mono':svg(VB,A('itm',mono='#2F353E')),
'wordmark':svg(f'-2 -78 {W+4:.0f} 82',wm),'logo-stacked':stk(A('itd')),'logo-horizontal':hor(wm,A('ite')),'logo-horizontal-dark':hor(wd,A('itk',stops=LIGHT)),
'app-icon':ico('#FFFFFF',S()),'app-icon-dark':ico('#2A313B',S('itj',stops=LIGHT))}
for n,s in F.items():open(O+n+'.svg','w').write(s)
