"""디자인 지도의 둥근 모양: shape.py <자료 폴더> <나갈 json>. 시도와 시군구의 모서리를 둥글리고 아주 작은 섬은 뺀다
© OpenStreetMap 기여자 (Overture Maps 2026-12-16.0)"""
import sys,json,math,shapely,pyarrow.parquet as pq
from shapely import affinity
F=math.cos(math.radians(36));src=open('draw.py').read();ns={};sys.argv=[sys.argv[0],sys.argv[1],sys.argv[2]]
exec(src[:src.index("C=np.array")].replace("O=sys.argv[1]+'/',sys.argv[2]+'/'","O=sys.argv[1]+'/',''"),ns);Z,KP,BU,area=ns['Z'],ns['KP'],ns['BU'],ns['area']
land=shapely.union_all([g for g in ns['land'] if g.bounds[0]>124 and g.bounds[2]<131.3 or g.area>5],grid_size=1e-6)
flat=lambda g:affinity.scale(g,F,-1,origin=(0,0))
def soft(g,r,least):
    g=g.simplify(r/5).buffer(r).buffer(-2*r).buffer(r) if least<1 else g
    l=[p for p in getattr(g,'geoms',[g]) if p.geom_type=='Polygon' and p.area>least];return l
def ring(p,tol):
    c=list(p.simplify(tol).exterior.coords)[:-1]
    for _ in range(2): c=[q for a,b in zip(c,c[1:]+c[:1]) for q in((a[0]*.75+b[0]*.25,a[1]*.75+b[1]*.25),(a[0]*.25+b[0]*.75,a[1]*.25+b[1]*.75))]
    return [round(v*1e4) for q in c for v in q]
def out(g,r,least,tol): return [ring(p,tol) for p in soft(g,r,least)]
dry=lambda g:flat(g.buffer(1e-4).intersection(land))
L={k:dry(g) for k,g in Z.items()};kp=dry(KP);allk=shapely.union_all([*L.values(),kp]);box=flat(shapely.box(128.3,34.6,129.9,35.9))
res=dict(z={k:out(g,.018,.0016,.012) for k,g in L.items()},kp=out(kp,.03,.004,.02),all=out(allk,.022,.0016,.012),
 zd={k:out(L[k].intersection(box),.0035,2e-5,.0022) for k in('부산','경남','울산','경북','대구')},alld=out(allk.intersection(box),.0035,2e-5,.0022),g={x['names']['primary']:out(dry(x['g']),.0022,1e-5,.0016) for x in BU})
json.dump(res,open(sys.argv[2],'w'),ensure_ascii=False,separators=(',',':'));print({k:(len(v),len(json.dumps(v))) for k,v in res.items()})
