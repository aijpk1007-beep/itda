"""명소 지도의 새 바탕 시안: draw.py <자료 폴더> <나갈 폴더>. 북한까지 넣고 높낮이를 그늘로 그린다
해안선·강·구역 © OpenStreetMap 기여자 (Overture Maps 2026-12-16.0), 높낮이 Terrain Tiles (AWS Open Data, SRTM·GMTED·ETOPO1)"""
import sys,json,math,numpy as np,shapely,pyarrow.parquet as pq
from PIL import Image,ImageDraw
from scipy import ndimage as nd
D,O=sys.argv[1]+'/',sys.argv[2]+'/';F=math.cos(math.radians(36))
def rows(n): return [dict(x,g=shapely.from_wkb(x['geometry'])) for x in pq.read_table(D+n+'.parquet').to_pylist()]
land=[x['g'] for x in rows('land') if x['class'] in(None,'land','island') and x['g'].geom_type.endswith('Polygon')]
water=[x['g'] for x in rows('water') if x['g'].geom_type.endswith('Polygon')]
area=[x for x in rows('area') if x['class']=='land'];line=[x for x in rows('line') if x['class']=='land']
JP=shapely.Polygon([(129.12,33.9),(129.12,34.75),(129.6,35.0),(131.0,35.3),(133,36.6),(133,32),(128.2,32),(128.2,33.9)]);land=[g for g in land if not JP.contains(shapely.box(*g.bounds).centroid) and not(g.bounds[0]>129 and g.bounds[1]<34.9 and JP.intersects(g))]
SH={'KR-11':'서울','KR-26':'부산','KR-27':'대구','KR-28':'인천','KR-30':'대전','KR-31':'울산','KR-50':'세종','KR-41':'경기','KR-42':'강원','KR-51':'강원','KR-43':'충북','KR-44':'충남','KR-45':'전북','KR-52':'전북','KR-47':'경북','KR-48':'경남','KR-49':'제주'}
GJ=shapely.union_all([x['g'] for x in area if x['country']=='KR' and x['subtype']=='county' and x['region'] is None and x['names']['primary'] in('동구','서구','남구','북구','광산구')],grid_size=1e-6)
Z={SH[x['region']]:x['g'] for x in area if x['country']=='KR' and x['subtype']=='region' and x['region'] in SH}
JN=[x['g'] for x in area if x['country']=='KR' and x['subtype']=='region' and x['region'] is None]
if JN: Z['전남']=shapely.union_all(JN).difference(GJ.buffer(1e-5));Z['광주']=GJ
print(len(Z),sorted(Z))
KR=shapely.union_all(list(Z.values()),grid_size=1e-5);KP=shapely.union_all([x['g'] for x in area if x['country']=='KP' and x['subtype']=='country'],grid_size=1e-5)
BU=[x for x in area if x['region']=='KR-26' and x['subtype']=='county'];print([x['names']['primary'] for x in BU])
C=np.array
def hexs(*l): return C([[int(h[i:i+2],16) for i in(0,2,4)] for h in l],float)
TINT=dict(zip('경기 강원 충북 충남 전북 전남 경북 경남 제주 서울 인천 대전 세종 대구 울산 부산 광주'.split(),hexs('F5E3B8','D5E6C6','F3D3BF','DCE8D0','F2DDC9','D3E7DD','EBDFC9','D8E3EE','F6DDA6','E9C8C4','D9DDF0','C9DDE9','F7E8C8','F1CBB6','CFE3D9','F4D6A8','F0D0D2')))
def make(dem,w,s,e,n,k,name):
    a=np.load(D+dem);z=int(a['z']);N=256*2**z;q=2;W,H=round((e-w)*F*k)*q,round((n-s)*k)*q
    lo=w+(np.arange(W)+.5)/W*(e-w);la=n-(np.arange(H)+.5)/H*(n-s);X=(lo+180)/360*N-int(a['x'])-.5;Y=(1-np.arcsinh(np.tan(np.radians(la)))/math.pi)/2*N-int(a['y'])-.5
    h=nd.map_coordinates(nd.gaussian_filter(a['h'].astype(np.float32),.8),np.meshgrid(Y,X,indexing='ij'),order=1,mode='nearest');h=np.maximum(h,0)
    f=lambda c:[((x-w)/(e-w)*W,(n-y)/(n-s)*H) for x,y,*_ in c];box=shapely.box(w-.05,s-.05,e+.05,n+.05)
    def mask(gs):
        im=Image.new('L',(W,H));d=ImageDraw.Draw(im)
        for g in sorted((g for g in gs if g.intersects(box)),key=lambda g:-g.area):
            for p in getattr(g,'geoms',[g]):
                if p.geom_type=='Polygon':
                    d.polygon(f(p.exterior.coords),fill=255)
                    for r in p.interiors: d.polygon(f(r.coords),fill=0)
        return np.asarray(im)>0
    L=mask(land);wa=mask([g for g in water if g.area>(6e-4 if k<400 else 2e-5)])&L;far=mask([g for g in land if 0]) ;kr=nd.binary_dilation(mask(Z.values()),iterations=5)&L;kp=mask([KP])&L&~kr
    m=111200/k/q;gy,gx=np.gradient(nd.gaussian_filter(h,1.0 if k<400 else 2.2),m);ex=7 if k<400 else 2.6;nx,ny=-gx*ex,gy*ex*-1;sh=(-nx*.6+-ny*.6*1+.75)/np.sqrt(nx*nx+ny*ny+1);sh=np.clip(sh/.75,.35,1.35)[...,None]
    def ramp(v,at,c): return np.stack([np.interp(v,at,c[:,i]) for i in range(3)],-1)
    dist=nd.distance_transform_edt(~L)/q;sea=ramp(dist,[0,5,16,44,110],hexs('E6F4F1','D8EEF0','CBE6EC','BEDDE7','B3D4E1'))
    def done(c,nm):
        c=np.where(wa[...,None],hexs('BFE0E8')[0],c);o=np.where(L[...,None],c,sea);edge=nd.binary_dilation(L,iterations=1)&~nd.binary_erosion(L,iterations=1);o[edge]=o[edge]*.45+hexs('8FB3A4')[0]*.55
        Image.fromarray(np.clip(o,0,255).astype(np.uint8)).resize((W//q,H//q),Image.LANCZOS).save(O+name+nm+'.webp',quality=82,method=6)
    top=[0,60,250,600,1100,1900];g=ramp(h,top,hexs('F4F2DE','E6EDCF','CFE0B9','B7D0A3','A6C198','A3B996'))
    # 그늘은 짙은 초록으로, 볕은 밝은 크림으로
    def lit(c,a=.55): return np.where(sh<1,c+(hexs('5F8272')[0]-c)*(1-sh)*a*1.5,c+(hexs('FFFDF0')[0]-c)*(sh-1)*1.3)
    G=lit(g);pale=lit(ramp(h,top,hexs('EFEFE4','E9EBDF','E0E5D8','D6DDD0','CED6CA','E0E2DA')),.4);G=np.where((kr|kp)[...,None],G,pale);G=np.where(kp[...,None],G*.72+pale*.28,G);done(G,'_a')
    P=np.broadcast_to(hexs('EDEDE4')[0],G.shape).copy();P[kp]=hexs('E3E6DC')[0]
    for nm,c in TINT.items():
        P[mask([Z[nm].buffer(.004)])&L]=c
    done(lit(P,.42),'_b')
    # 견줄 지금의 지도: 높낮이 없이, 북쪽은 38.45도에서 흐려진다
    o=np.where((L&~wa)[...,None],hexs('F6F3E4')[0],hexs('CFE6EE')[0]);ed=nd.binary_dilation(L,iterations=1)&~nd.binary_erosion(L,iterations=1);o[ed]=hexs('A9C9B4')[0];t=np.clip((la-38.45)/.25,0,1)[:,None,None];o=o*(1-t)+hexs('CFE6EE')[0]*t
    Image.fromarray(o.astype(np.uint8)).resize((W//q,H//q),Image.LANCZOS).save(O+name+'_0.webp',quality=82,method=6)
make('d8.npz',123.7,32.9,131.7,43.1,150,'n');make('d10.npz',128.7,34.9,129.5,35.5,1600,'d')
def path(g,tol):
    g=g.simplify(tol);o=[]
    for p in getattr(g,'geoms',[g]):
        if p.geom_type=='Polygon' and p.area>tol*tol*12: o.append([round(v*1e4) for c in p.exterior.coords[:-1] for v in c])
        if p.geom_type=='LineString': o.append([round(v*1e4) for c in p.coords for v in c])
    return o
ln=shapely.line_merge(shapely.union_all([x['g'] for x in line if x['country']=='KP' or x['subtype']=='country']))
json.dump(dict(z={k:path(g,.006) for k,g in Z.items()},bz=path(Z['부산'],.0008),g={x['names']['primary']:path(x['g'],.0008) for x in BU},c={x['names']['primary']:[round(v,4) for v in shapely.maximum_inscribed_circle(max(getattr(x['g'],'geoms',[x['g']]),key=lambda q:q.area),tolerance=.002).coords[0]] for x in BU},nb=path(ln,.006)),open(O+'zones.json','w'),ensure_ascii=False,separators=(',',':'))
