"""여행 지도의 바탕: 해안선, 큰 강과 호수, 이름난 산. land.py <Overture land> <water> <peaks> <나갈 파일>
자리와 모양은 모두 지도 자료에서 온다. © OpenStreetMap 기여자 (Overture Maps base)
한 줄기 = 종류(0 땅, 1 물) + 점의 수 + 1만분의 1도로 적은 점들의 차이(zigzag varint). 끝에 산(2): 이름과 자리"""
import sys,shapely,pyarrow.parquet as pq,pyarrow.compute as pc
B=shapely.box(125.0,33.0,131.95,38.75);JP=shapely.Polygon([(129.12,33.9),(129.12,34.75),(129.6,35.0),(132.2,35.6),(132.2,32),(128.9,32),(128.9,33.9)])
g=[shapely.from_wkb(x.as_py()) for x in pq.read_table(sys.argv[1],columns=['geometry'])['geometry']]
g=[x for x in g if x.geom_type.endswith('Polygon')];g=[x for x in g if not JP.contains(shapely.box(*x.bounds).centroid) and x.bounds[2]-x.bounds[0]<6 or x.bounds[0]<129]
u=shapely.intersection(shapely.union_all(g,grid_size=1e-6),B)
# 좁은 물길로 갈라진 자국을 메우고 아주 작은 섬은 뺀다
parts=[p for p in getattr(u,'geoms',[u]) if p.geom_type=='Polygon' and not JP.contains(p.centroid)]
rings=[]
for p in parts:
    if p.area<2e-5: continue
    q=p.simplify(.0006);q=max(getattr(q,'geoms',[q]),key=lambda a:a.area)
    if len(q.exterior.coords)>3: rings.append((0,q.exterior.coords[:-1]));rings+=[(1,h.coords[:-1]) for h in q.interiors if shapely.Polygon(h).area>3e-5]
t=pq.read_table(sys.argv[2],columns=['subtype','geometry']);w=[]
for s,x in zip(t['subtype'].to_pylist(),t['geometry']):
    if s in('river','lake','reservoir'):
        x=shapely.from_wkb(x.as_py())
        if x.geom_type.endswith('Polygon') and B.contains(x.centroid): w.append(x)
w=shapely.union_all(w,grid_size=1e-6)
for p in w.geoms:
    if p.area<1.2e-4: continue
    q=p.simplify(.0007);q=max(getattr(q,'geoms',[q]),key=lambda a:a.area)
    if len(q.exterior.coords)>3: rings.append((1,q.exterior.coords[:-1]))
# 같은 이름의 산이 여러 곳에 있어 있을 만한 자리에서만 찾는다. 없으면 봉우리 이름으로 찾는다
NEAR={'한라산':(126.53,33.36,'백록담'),'지리산':(127.73,35.34,'천왕봉'),'설악산':(128.465,38.12,'대청봉'),'북한산':(126.98,37.66,'백운대'),'관악산':(126.96,37.445,''),'오대산':(128.54,37.80,'비로봉'),'치악산':(128.05,37.37,'비로봉'),'태백산':(128.92,37.10,'장군봉'),'소백산':(128.48,36.96,'비로봉'),
 '속리산':(127.87,36.54,'천왕봉'),'월악산':(128.10,36.88,'영봉'),'계룡산':(127.21,36.34,'천황봉'),'덕유산':(127.75,35.86,'향적봉'),'내장산':(126.89,35.48,'신선봉'),'무등산':(126.99,35.13,'천왕봉'),'월출산':(126.70,34.77,'천황봉'),'주왕산':(129.17,36.39,''),'가야산':(128.12,35.82,'칠불봉'),'팔공산':(128.70,36.02,'비로봉'),
 '금정산':(129.055,35.285,'고당봉'),'신불산':(129.054,35.54,''),'마이산':(127.41,35.76,'암마이봉'),'두륜산':(126.62,34.47,'가련봉'),'모악산':(127.09,35.73,''),'대둔산':(127.32,36.12,'마천대'),'비슬산':(128.523,35.715,'천왕봉')}
pk=pq.read_table(sys.argv[3],columns=['names','class','geometry']);pos={};far={}
for n,c,x in zip(pk['names'],pk['class'].to_pylist(),pk['geometry']):
    n=(n.as_py() or {}).get('primary') or ''
    for k,(a,b,top) in NEAR.items():
        r=2 if n!=k and not n.startswith(k) else 1
        if r==2 and not(top and top in n): continue
        q=shapely.from_wkb(x.as_py()).centroid;d=abs(q.x-a)+abs(q.y-b)
        if d<.07 and (r,d)<far.get(k,(9,9)): far[k]=(r,d);pos[k]=(q.x,q.y)
out=bytearray()
def num(n):
    while n>127: out.append(n&127|128);n>>=7
    out.append(n)
zz=lambda n:(n<<1)^(n>>63)
for k,c in rings:
    out.append(k);num(len(c));a=b=0
    for x,y in c:
        x=round(x*1e4);y=round(y*1e4);num(zz(x-a));num(zz(y-b));a,b=x,y
for k,(x,y) in pos.items():
    e=k.encode();out.append(2);num(len(e));out+=e;num(zz(round(x*1e4)));num(zz(round(y*1e4)))
open(sys.argv[4],'wb').write(out);import zlib
print(len(rings),'줄기',sum(len(c) for _,c in rings),'점',len(out),'바이트, 묶으면',len(zlib.compress(bytes(out),9)),pos,'없는 산',[k for k in NEAR if k not in pos])
if len(sys.argv)>5:
    from PIL import Image,ImageDraw
    im=Image.new('RGB',(1400,1500),'#cfe6ee');d=ImageDraw.Draw(im);f=lambda x,y:((x-125)*200,(38.75-y)*250)
    for k,c in rings:d.polygon([f(*p) for p in c],fill='#f6f3e4' if k==0 else '#a8d3e0',outline='#7fa890')
    for k,v in pos.items():d.regular_polygon((*f(*v),6),3,fill='#5b8a5b')
    im.save(sys.argv[5])
