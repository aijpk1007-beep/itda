"""한국관광공사 국문 관광정보(data.go.kr 15101578)의 관광지, 문화시설, 레포츠 목록을 한 번 받는다. GitHub Actions에서만 돈다
열쇠는 환경 변수 TOUR_API_KEY로만 받고 어디에도 적지 않는다. 주소에 열쇠가 들어가므로 오류에는 종류만 적는다. 전화번호는 받지 않고 버린다"""
import gzip,json,os,sys,time,urllib.error,urllib.parse,urllib.request
K=os.environ.get('TOUR_API_KEY','').strip()
if not K: sys.exit('열쇠가 없습니다')
if '%' in K: K=urllib.parse.unquote(K)
B='https://apis.data.go.kr/B551011/KorService2/';calls=0
def ask(name,**q):
    global calls
    q={'serviceKey':K,'MobileOS':'ETC','MobileApp':'itda','_type':'json',**q};why=''
    for n in range(5):
        calls+=1
        if calls>200: sys.exit('너무 많이 불러서 멈춥니다')
        try:
            with urllib.request.urlopen(B+name+'?'+urllib.parse.urlencode(q),timeout=60) as r: t=r.read().decode('utf-8','replace')
            d=json.loads(t)
            if 'response' in d and d['response']['header']['resultCode']=='0000': return d['response']['body']
            h=d.get('OpenAPI_ServiceResponse',{}).get('cmmMsgHeader',{}) or d.get('response',{}).get('header',{}) or d
            why='답: '+' '.join(str(h.get(k,'')) for k in('errMsg','returnAuthMsg','returnReasonCode','resultCode','resultMsg'))
        except urllib.error.HTTPError as e:
            b=e.read().decode('utf-8','replace');why=f'HTTP {e.code} '+next((w for w in('NOT_REGISTERED','SERVICE_KEY_IS_NULL','LIMITED','EXPIRED','UNREGISTERED_IP','ACCESS_DENIED','Forbidden','Unauthorized') if w in b),'')
        except Exception as e: why=type(e).__name__
        print(name,q.get('contentTypeId',''),q.get('pageNo',''),why.replace(K,'***'),flush=True);time.sleep(4*(n+1))
    sys.exit('받지 못했습니다')
KEEP=('contentid','contenttypeid','title','addr1','mapx','mapy','lDongRegnCd','lDongSignguCd','lclsSystm1','lclsSystm2','lclsSystm3','cat1','cat2','cat3','modifiedtime')
out=[]
for ty in(12,14,28):
    page=1;got=0
    while True:
        b=ask('areaBasedList2',numOfRows=1000,pageNo=page,arrange='A',contentTypeId=ty);l=(b.get('items') or {}).get('item') or []
        out+=[{k:x.get(k,'') for k in KEEP}|{'pic':bool(x.get('firstimage'))} for x in l];got+=len(l)
        if not l or got>=int(b['totalCount']): break
        page+=1;time.sleep(.3)
    print(ty,got,'/',b['totalCount'],flush=True)
b=ask('lclsSystmCode2',numOfRows=1000,pageNo=1,lclsSystmListYn='Y');codes=(b.get('items') or {}).get('item') or []
t=json.dumps({'got':time.strftime('%Y-%m-%d',time.gmtime()),'items':out,'codes':codes},ensure_ascii=False,separators=(',',':'))
assert K not in t
with gzip.open(sys.argv[1],'wt',encoding='utf-8') as f:f.write(t)
print(len(out),'곳',len(codes),'갈래',os.path.getsize(sys.argv[1]),'바이트')
