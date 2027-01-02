"""스터디판 시안의 뼈대(옮기기, 펜, 옆 패널, 블록판)에 업무판의 내용을 얹는다."""
import re,pathlib
H=pathlib.Path(__file__).parent;L=(H.parent/'study/index.html').read_text().split('\n')
def at(s):
    n=[i for i,x in enumerate(L) if x.startswith(s)];assert len(n)==1,(s,n);return n[0]
css='\n'.join(L[3:at('</style>')]);k=lambda a,b:'\n'.join(L[at(a):at(b)])
h0=L[at('<script>{')]
LAMP='''const MTR='<svg viewBox="0 0 120 74"><rect width="120" height="74" fill="#cfd8dc"/><path d="M0 52 120 40v34H0z" fill="#b5c1c6"/><path d="M22 14 98 8l4 14-78 7z" fill="#fff"/><path d="m28 18 66-5M29 23l67-6" stroke="#f2c14e" stroke-width="3.400" stroke-linecap="round"/><path d="m30 34-6 14M62 32v16M92 28l8 14" stroke="#f7e3a6" stroke-width="2.400" stroke-linecap="round"/></svg>';'''
parts=[h0,k('const sv=','Object.assign(IC,{tie'),re.sub(r"const CIR='.*$",'',L[at('Object.assign(IC,{tie')]),L[at('const T0=')],(H/'work.js').read_text(),
 LAMP,L[at('const cardIn=')],k('function enter(','const pathOf'),L[at('const pathOf')],k('const uOf=','function grid('),k('function flip(','const SG='),k('function look(','function ask('),
 L[at('const MINI=')],L[at('function start(')],k('function sheet(','const NTS='),"const NTS=['현장 메모','주간 회의','전화 메모'],NTX=['① 등 네 개 깜빡임<br>② 사다리 필요<br>③ 점심때 하기<br><br>안정기부터 보기','주차선 다시 긋기<br>비상 연락망 고치기<br><br>다음 주에<br>다시 이야기','업체: 월요일 오전<br>견적은 사흘 안에<br><br>사진 먼저 보내기'];",
 k('const PG=','const DAYS='),"const DAYS={0:[{t:'event',n:'주간 회의',s:'오늘 14:00',as:'meet'},{t:'todo',n:'공사 안내문 붙이기'},{t:'memo',n:'사다리는 창고 안쪽'}],3:[{t:'event',n:'업체 방문',s:'1월 11일 10:00'}],4:[{t:'event',n:'소방설비 점검',s:'1월 12일',as:'check'}],5:[{t:'event',n:'안전 회의',s:'1월 13일 10:00'}]},LKS=[['조명 부품 찾기','parts.example'],['공사 안내문 견본','form.example'],['날씨와 공사 일정','weather.example']];",
 k('const body=','function exam('),k('function write(','function tap('),k('function touch(','zzz') if 0 else '\n'.join(L[at('function touch('):])]
j='\n'.join(parts)
def r(a,b,n=1):
    global j
    assert j.count(a)==n,(j.count(a),a[:90]);j=j.replace(a,b)
r("function enter(k,from){if(edit)go(0);","function enter(k,from){if(edit)go(0);const jb=jobOf(k);")
r("const src=document.querySelector(`.g [data-k=${k}]`).getBoundingClientRect(),nm=k==='wrong'&&D.nu?'공책':NM[k][0];","const src=spotEl(k).getBoundingClientRect(),nm=nameOf(k);")
i=j.index("const main=k==='ox'");e=j.index(";cs.innerHTML=",i)
j=j[:i]+"const main=jb?`<h5><i class=\"st ${jb.st}\"></i>${jb.st==='wait'?'기다리는 중':'하는 중'}${jb.due==null?'':' · '+when(jb.due)}</h5><b>${esc(jb.n)}</b><small>${jb.st==='wait'?esc(jb.who||'무엇을 기다리나요?'):jb.nx?'다음: '+esc(jb.nx):'눌러서 다음에 할 것 적기'}</small>`:`<h5>${nm}</h5><b>이 블록에 이은 것</b>`"+j[e:]
i=j.index("if(!i){if(k==='ox'");e=j.index("const c=B.c[i-1];if(c.t==='todo')",i);j=j[:i]+"if(!i)return jb?jobEdit(jb):say('이 블록판의 주인 블록이에요');"+j[e:]
r("const b=document.querySelector(`.g [data-k=${k}]`);o.animate","const b=spotEl(k);o.animate")
r("IN={k,B,cv,dock,fit,cards,name:nm}","IN={k,B,cv,dock,fit,cards,shut,name:nm}")
r("교재에서 이 문제가 나온 자리예요. 누르면 그 쪽이 열려요.","누르면 그 쪽이 바로 열려요. 볼 곳에 칠을 해 둘 수 있어요.")
r("'① 전원 끄기<br>② 방전 확인<br>③ 재기'","'① 등 네 개<br>② 사다리<br>③ 점심때'")
r("<b>${D.grow&&D.bk==null?(has('gi')?'전기 시험':'새 스터디'):BOOKS[D.bk].n}</b><small>스터디판</small>","<b>${title()}</b><small>업무판</small>")
r("if(b.dataset.k!=='study')return say('이 시안에는 스터디판만 있어요')","if(b.dataset.k!=='work')return say('이 시안에는 업무판만 있어요')")
i=j.index("BK=['dday'");e=j.index("],cols=",i);j=j[:i]+"BK=['today','meet','job','check','week','his','rep','doc','pad','memo'"+j[e:]
r("${CIR}","${PLAN}",2)
i=j.index("${PLAN}<p>${[");e=j.index("][i]||''}",i);j=j[:i]+"${PLAN}<p>${['점검할 곳을 동그라미로 적어 두면 빠뜨리지 않는다.','고칠 때까지 쓰지 못하게 하고, 다른 길을 알려 준다.','사진은 고치기 전과 뒤를 같은 자리에서 찍는다.'"+j[e:]
j=j.replace('전기 기초','시설 관리 안내')
r("['절연저항계','병렬 회로','칠판','분전반'][i]","['깜빡이는 등','평면도','칠판','분전반'][i]")
r("[[0,0,'#ffe27a',1],[1,1,'#f5b8c4',14],[2,1,'#a9d3f0',31]]","[[0,0,'#ffe27a',3],[1,1,'#f5b8c4',12],[2,0,'#a9d3f0',21]]")
r("{t:'link',n:'병렬 회로 쉬운 설명',s:'blog.example'},chip('link'),'병렬 회로 쉬운 설명','blog.example'","{t:'link',n:'배수구 막힘 막는 법',s:'blog.example'},chip('link'),'배수구 막힘 막는 법','blog.example'")
r("{t:'memo',n:'접지는 땅으로 보내기'},chip('memo'),'접지는 땅으로 보내기'","{t:'memo',n:'공사 소음 미리 알리기'},chip('memo'),'공사 소음 미리 알리기'")
r("PS.src=IN?'VIEW':D.grow&&!lay[0].length?'VIEW':'BLK'","PS.src=IN?'VIEW':D.grow&&!lay[0].length?'CAL':'BLK'")
# 놓기: 진행 중인 일의 한 줄에도 놓인다
r("const t=!IN&&!c.blk&&n?.closest('.g .b');","const t=!IN&&!c.blk&&(n?.closest('.g [data-j]')||n?.closest('.g .b'));")
r("hot?`‘${hot.querySelector('h5')?.firstChild.textContent||NM[hot.dataset.k][0]}’에 잇기`","hot?hot.dataset.k==='today'&&['todo','memo'].includes(c.t)?'오늘 할 일로 넣기':`‘${nameOf(hk(hot))}’에 잇기`")
r("else if(hot){tieTo(hot.dataset.k,c);placed(c)}","else if(hot){if(hot.dataset.k==='today'&&['todo','memo'].includes(c.t)){D.todo.push([c.n,0]);grid();say('오늘 할 일에 넣었어요')}else tieTo(hk(hot),c);placed(c)}")
r("const tray=toggle;","const tray=toggle,hk=h=>h.dataset.j?'job'+h.dataset.j:h.dataset.k;")
i=j.index("const n=document.querySelector(`.g [data-k=${k}]`);n.animate([{boxShadow:'0 0 0 0 #1f6f83'}");e=j.index("say(`‘",i);e2=j.index("에 이었어요`)",e)
j=j[:i]+"const n=spotEl(k);n.animate([{boxShadow:'0 0 0 0 #1f6f83'},{boxShadow:'0 0 0 7px #1f6f8344'},{boxShadow:'0 0 0 0 #1f6f8300'}],{duration:700});say(`‘${nameOf(k)}’"+j[e2:]
i=j.index("if(k==='book'&&D.bk==null)return pick();");e=j.index("relay(()=>{put(k);grid()});born(k);panel()",i);j=j[:i]+"if(k==='meet'&&!D.meet||k==='check'&&!D.ck.length||k==='job'&&!D.jobs.length||k==='today'&&!D.todo.length)return ask(k);"+j[e:]
r("const k='z'+ ++ZN,q={...c};","if(c.as&&!has(c.as)){if(c.as==='meet')D.meet??={...MT.w,left:[],last:null};else if(!D.ck.length)D.ck.push(mk('fire',4,{last:null}));relay(()=>{put(c.as);grid()});born(c.as);return say(c.as==='meet'?'회의 일정이라 회의 블록으로 놓았어요':'점검 일정이라 점검 블록으로 놓았어요')}const k='z'+ ++ZN,q={...c};")
r("mn=k==='link'?1:k==='dday'||k==='prog'?1:2","mn=D.xs[k]?1:2")
r("Math.min(k==='dday'||k==='link'||k==='memo'?2:6,","Math.min(k==='memo'?2:6,")
r("['today','week','review','wrong','gi','ox','score','prog'].includes(k)?2:1","NM[k]&&!D.xs[k]&&k!=='memo'?2:1")
r("x.w=Math.max(nw","x.s=1;x.w=Math.max(nw")
r('data-k="${x.k}" style=','data-k="${x.k}" style=')
body='''<body><main><h1>업무판</h1><p>진행 중인 일, 회의, 점검이 캘린더와 노트, 문서에 이어져요.</p><div class="two" id="two"><div class="ph" id="ph"><div class="sh" id="sh"></div></div><div><h2>화면</h2><div class="row" id="st"><button data-v="0">판 고르기</button><button data-v="2">빈 업무판</button><button data-v="1">한참 쓴 뒤</button></div><h2>기기</h2><div class="row" id="dv"><button data-v="0">휴대폰</button><button data-v="1">태블릿 가로</button></div><h2>이렇게 움직여요</h2><ul><li><b>진행 중인 일</b>: 일을 누르면 그 일만의 블록판이 열려요. 가운데 카드를 누르면 <b>하는 중, 기다리는 중, 끝냄</b>을 바꿔요. 오래 기다린 일은 노란색이에요.</li><li><b>회의</b>: 지난번에 남은 일을 보면서 펜으로 적어요. 정해진 일은 <b>할 일</b>이나 <b>진행 중인 일</b>로 넣어요.</li><li><b>점검</b>: 이상이 있으면 그 자리에서 적고 사진을 붙여요. 끝내면 다음 날짜가 캘린더에 들어가요. 점검 줄은 모양을 보이려는 예시예요.</li><li><b>지난 이력</b>: 끝낸 일, 회의, 점검이 저절로 쌓여요.</li><li><b>이번 주 한 일</b>: 적힌 말을 그대로 모아 글로 꺼내요.</li><li><b>넣기</b>: 옆 패널에서 끌어다 일 한 줄 위에 놓으면 그 일에 이어져요.</li><li>꾹 누르면 옮기고, 크기를 바꾸고, 뺄 수 있어요.</li></ul></div></div></main>'''
out='<!DOCTYPE html><html lang="ko"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>업무판 시안</title>\n<meta name="claude:search" content="진행 중인 일, 회의, 점검, 지난 이력, 이번 주 한 일이 캘린더와 노트, 문서에 이어진 이음판의 업무 틀 시안. 휴대폰과 태블릿.">\n'+L[2]+'\n'+css+'\n'+(H/'work.css').read_text()+'</style></head>'+body+'\n'+j
(H/'index.html').write_text(out);print(len(out),[w for w in ('전압','기출','교재','시험','CIR','TXT[','plines') if w in out])
