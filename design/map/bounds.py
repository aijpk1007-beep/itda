"""명소 지도의 행정구역: 시도와 시군구를 나누는 선과 이름 자리. bounds.py <Overture division_boundary> <division_area> <나갈 파일> [그림]
© OpenStreetMap 기여자, Overture Maps divisions. 바다의 선은 쓰지 않는다
한 줄 = 종류 + 내용. 0 시도 선, 1 시군구 선, 3 광주와 전남 사이 선: 점의 수 + 1만분의 1도 차이(zigzag varint). 4 시도 이름, 5 시군구 이름: 이름, 자리, 둘레까지의 거리"""
import sys,shapely,pyarrow.parquet as pq
from shapely import from_wkb
b=[x for x in pq.read_table(sys.argv[1]).to_pylist() if x['class']=='land'];a=[x for x in pq.read_table(sys.argv[2]).to_pylist() if x['class']=='land' and x['subtype'] in('county','region')]
for x in a+b: x['g']=from_wkb(x['geometry'])
SHORT={'KR-11':'서울','KR-26':'부산','KR-27':'대구','KR-28':'인천','KR-30':'대전','KR-31':'울산','KR-50':'세종','KR-41':'경기','KR-42':'강원','KR-43':'충북','KR-44':'충남','KR-45':'전북','KR-47':'경북','KR-48':'경남','KR-49':'제주'}
GJ=shapely.union_all([x['g'] for x in a if x['subtype']=='county' and x['region'] is None and x['names']['primary'] in('동구','서구','남구','북구','광산구')],grid_size=1e-6)
JN=shapely.union_all([x['g'] for x in a if x['subtype']=='region' and x['region'] is None]).difference(GJ.buffer(1e-5))
wide=shapely.union_all([x['g'] for x in b if x['subtype']=='region']);near=wide.buffer(2e-4);gj=GJ.boundary.buffer(2e-4)
def parts(g): return [p for p in getattr(shapely.line_merge(g),'geoms',[shapely.line_merge(g)]) if p.geom_type=='LineString' and p.length>1e-3]
out=[]
for p in parts(wide): out.append((0,p))
for x in b:
    if x['subtype']=='county':
        for p in parts(x['g']):
            if near.contains(p): continue
            out.append((3 if x['region'] is None and gj.contains(p) else 1,p))
out=[(k,p.simplify(.0005)) for k,p in out];names=[]
def spot(n,k,g):
    p=max(getattr(g,'geoms',[g]),key=lambda q:q.area);l=shapely.maximum_inscribed_circle(p,tolerance=.002);x,y=l.coords[0];names.append((k,n,x,y,l.length))
for x in a:
    if x['subtype']=='region' and x['region']: spot(SHORT[x['region']],4,x['g'])
    if x['subtype']=='county': spot(x['names']['primary'],5,x['g'])
spot('광주',4,GJ);spot('전남',4,JN)
o=bytearray()
def num(n):
    while n>127: o.append(n&127|128);n>>=7
    o.append(n)
zz=lambda n:(n<<1)^(n>>63)
for k,p in out:
    o.append(k);num(len(p.coords));u=v=0
    for x,y in p.coords: x=round(x*1e4);y=round(y*1e4);num(zz(x-u));num(zz(y-v));u,v=x,y
for k,n,x,y,r in names: e=n.encode();o.append(k);num(len(e));o+=e;num(zz(round(x*1e4)));num(zz(round(y*1e4)));num(round(r*1e4))
open(sys.argv[3],'wb').write(o);import zlib,collections
print(len(o),'바이트, 묶으면',len(zlib.compress(bytes(o),9)),collections.Counter(k for k,_ in out),sum(len(p.coords) for _,p in out),'점',len(names),'이름')
if len(sys.argv)>4:
    from PIL import Image,ImageDraw
    im=Image.new('RGB',(1100,1400),'#f6f3e4');d=ImageDraw.Draw(im);f=lambda x,y:((x-125.8)*260,(38.7-y)*260)
    for k,p in sorted(out,key=lambda q:-q[0]): d.line([f(*c) for c in p.coords],fill={0:'#555',1:'#bbb',3:'#d33'}[k],width=2 if k!=1 else 1)
    im.save(sys.argv[4])
