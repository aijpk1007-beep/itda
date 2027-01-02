"""그림 없는 명소: 관광공사 목록에서 구경할 만한 곳만 추려 앱에 넣는다. build.py <tour.json.gz> <Overture division_area> <나갈 파일>
출처: 한국관광공사 TourAPI 국문 관광정보. 캠핑장, 체험장, 도서관, 공연장, 동네 공원, 골프장 들은 뺀다. 앱에 그림이 있는 명소와 같은 곳도 뺀다
한 줄 = 번호|이름|동네|갈래|위도|경도"""
import gzip,json,sys,re,collections,math,shapely,pyarrow.parquet as pq
d=json.load(gzip.open(sys.argv[1]));N={c['lclsSystm3Cd']:(c['lclsSystm2Nm'],c['lclsSystm3Nm']) for c in d['codes']}
REG={'11':'서울','26':'부산','27':'대구','28':'인천','12':'전남광주','30':'대전','31':'울산','36110':'세종','36':'세종','41':'경기','51':'강원','43':'충북','44':'충남','52':'전북','47':'경북','48':'경남','50':'제주'}
# 세분류 이름 -> 앱에서 부르는 말. 여기 없는 것은 넣지 않는다
K={'불교':'절','사당':'사당과 서원','시민공원':'공원','주제공원':'공원','박물관':'박물관','산, 고개, 오름, 봉우리':'산','해변. 해수욕장':'해변','기타역사유적지':'유적','미술관/화랑':'미술관','항구/포구':'항구','골목길, 문화거리':'거리','생태관광지':'자연','계곡':'계곡','섬':'섬','탑ㆍ비석ㆍ기념탑':'탑과 비석','마을관광지':'마을','자연휴양림':'휴양림','테마파크':'테마파크','고택':'고택','기타자연관광':'자연','수목원ㆍ정원':'수목원','타워 / 전망대':'전망대','고분, 능':'능','성ㆍ산성ㆍ성곽':'성','저수지':'호수','기념관':'기념관','다리 / 대교':'다리','불상':'불상','민속마을':'마을','기독교':'성당과 교회','희귀동.식물':'자연','온천 / 사우나 / 스파':'온천','스키/스노보드':'스키장','기암괴석':'바위','관광단지':'관광지','생가':'생가','폭포':'폭포','건물':'건물','숲':'숲','강':'강','둘레길':'길','유람선/잠수함관광':'유람선','고궁':'궁','선사유적지':'유적','근대건축물':'근대 건물','사적지':'유적','호수':'호수','과학관':'과학관','해안절경':'바닷가','등대':'등대','지질공원':'자연','체험목장':'목장','국립공원':'국립공원','기타자연생태':'자연','기타 종교성지':'성지','동물원':'동물원','생태습지':'습지','천문대':'천문대','동굴':'동굴','문':'문','워터파크':'워터파크','기타역사유물':'유적','동상':'동상','도립공원':'도립공원','안보관광시설':'안보 관광지','약수터':'약수터','기차역':'기차역','연못·늪':'연못','터널':'터널','군립공원':'군립공원','안보유적지':'안보 관광지','분수':'분수','수족관 / 아쿠라리움':'수족관','댐':'댐','기타 건축/조형물':'건물','기타안보관광지':'안보 관광지','염전':'염전','선사유물':'유적','근대산업유산':'근대 건물'}
A=[(x['names']['primary'],shapely.from_wkb(x['geometry'])) for x in pq.read_table(sys.argv[2],filters=[('subtype','=','county'),('class','=','land')]).to_pylist()]
NAMES={n for n,_ in A};T=shapely.STRtree([g for _,g in A])
def real(x,y):
    p=shapely.Point(x,y);i=T.query(p,predicate='intersects')
    if len(i): return A[i[0]][0]
    i=T.nearest(p);return A[i][0] if A[i][1].distance(p)<.06 else None
plain=lambda s:re.sub(r'[^0-9A-Za-z가-힣]','',re.sub(r'[(\[].*?[)\]]','',s))
km=lambda a,b,c,e:math.hypot((a-c)*111.2,(b-e)*111.2*math.cos(math.radians(a)))
mine=[c for c in(l.split('|') for l in open('app/src/main/assets/scene/index.txt',encoding='utf-8') if l[0]!='!') if len(c)>7 and c[7] and c[5]];mine=[(plain(c[7]),*map(float,c[5].split(',')[:2]),c[1]) for c in mine]
out=[];why=collections.Counter();odd=[]
for x in d['items']:
    k=K.get(N.get(x['lclsSystm3'],('',''))[1])
    if x['contenttypeid']=='28' and k not in('스키장','워터파크','동굴'): k=None
    if not k: why['갈래']+=1;continue
    try: lo,la=float(x['mapx']),float(x['mapy'])
    except ValueError: why['자리 없음']+=1;continue
    r=REG.get(x['lDongRegnCd']);a=x['addr1'].split();t=''
    if not r or not(124<lo<132 and 33<la<38.7): why['자리 없음']+=1;continue
    if r!='세종':
        t=next((w for w in a[1:3] if re.fullmatch(r'[가-힣]+[시군구]',w)),'')
        if t.endswith('시') and len(a)>a.index(t)+1 and re.fullmatch(r'[가-힣]+구',a[a.index(t)+1]): t+=a[a.index(t)+1]
    c=real(lo,la)
    if c is None: why['바다 먼 곳']+=1;continue
    if r!='세종' and not t.startswith(c): odd.append((x['title'],x['addr1'],c));
    if r!='세종' and not any(t==n or t.startswith(n) and re.fullmatch('[가-힣]+구',t[len(n):]) for n in NAMES): t=c
    n=re.sub(r'\s+',' ',x['title'].replace('|',' ')).strip();n=re.sub(r'\s*\[[^\]]*\]$','',n);q=plain(n)
    if any((q==m or len(m)>2 and len(q)>2 and(m in q or q in m) and min(len(m),len(q))/max(len(m),len(q))>=.5) and km(la,lo,b,e)<2 or q==m and km(la,lo,b,e)<8 for m,b,e,_ in mine): why['그림 있는 곳']+=1;continue
    out.append([x['contentid'],n,(r+' '+t).strip(),k,round(la,5),round(lo,5),x['modifiedtime']])
seen={};res=[]
for o in sorted(out,key=lambda o:o[6],reverse=True):
    q=plain(o[1]);l=seen.setdefault(q,[])
    if any(km(o[4],o[5],a,b)<1.5 for a,b in l): why['겹침']+=1;continue
    l.append((o[4],o[5]));res.append(o)
res.sort(key=lambda o:(o[2],o[1]));t='!한국관광공사 TourAPI '+d['got']+'\n'+'\n'.join('|'.join(map(str,o[:6])) for o in res)+'\n';open(sys.argv[3],'w',encoding='utf-8').write(t)
print(len(res),'곳',len(t.encode()),'바이트, 묶으면',len(gzip.compress(t.encode(),9)),dict(why));print('주소와 자리가 다른 곳',len(odd),collections.Counter((a.split()[1] if len(a.split())>1 else '',c) for _,a,c in odd).most_common(25))
print(collections.Counter(o[3] for o in res).most_common());areas={l.split('|')[1] for l in open('app/src/main/assets/scene/index.txt',encoding='utf-8')};print('명소 목록에 없는 동네',sorted({o[2] for o in res}-areas))
