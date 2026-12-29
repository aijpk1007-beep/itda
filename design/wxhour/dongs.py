import json,sys
d=json.load(open(sys.argv[1]));print(d['features'][0]['properties'],file=sys.stderr)
def ring(r):
    a=x=y=0
    for (p,q),(s,t) in zip(r,r[1:]): c=p*t-s*q;a+=c;x+=(p+s)*c;y+=(q+t)*c
    return abs(a/2),(x/3/a,y/3/a) if a else r[0]
def inside(p,r):
    o=False
    for (a,b),(c,e) in zip(r,r[1:]):
        if (b>p[1])!=(e>p[1]) and p[0]<(c-a)*(p[1]-b)/(e-b)+a:o=not o
    return o
rows=[]
for f in d['features']:
    g=f['geometry'];P=g['coordinates'] if g['type']=='MultiPolygon' else [g['coordinates']]
    r=max((q[0] for q in P),key=lambda r:ring(r)[0]);c=ring(r)[1]
    if not inside(c,r):
        # 가운데가 밖이면 같은 높이의 가장 긴 안쪽 토막의 가운데
        xs=sorted((s-p)*(c[1]-q)/(t-q)+p for (p,q),(s,t) in zip(r,r[1:]) if (q>c[1])!=(t>c[1]));k=max(zip(xs[::2],xs[1::2]),key=lambda z:z[1]-z[0]);c=((k[0]+k[1])/2,c[1])
    rows.append((f['properties']['adm_nm'],round(c[1],3),round(c[0],3)))
rows.sort();last=None;out=[]
for n,a,o in rows:
    w=n.split(' ');h=' '.join(w[:-1])
    if h!=last: out.append('#'+h);last=h
    out.append(f'{w[-1]}|{a}|{o}')
open(sys.argv[2],'w').write('\n'.join(out)+'\n');print(len(rows),len({x for x in out if x[0]=='#'}))
