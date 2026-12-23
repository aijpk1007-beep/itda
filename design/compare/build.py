"""참고 화면 비교 시안 만들기: python3 -I build.py
색과 아이콘은 ../standard와 ../frame에서 가져온다. ref1~6.jpg(보내준 참고 그림)는 남의 화면이라 저장소에 넣지 않는다."""
import json,os
D=os.path.dirname(os.path.abspath(__file__));R=lambda n:open(os.path.join(D,n)).read()
ns={'__file__':os.path.join(D,'../standard/build.py')};exec(R('../standard/build.py'),ns)
f=R('../frame/build.py');a=f.index('J=dict(');exec(f[a:f.index('\n',a)])
s=R('../standard/src.html');tok=s[s.index(':root{'):s.index('*{box-sizing')]
X=dict(wr='<path d="M14.500 6.500a4 4 0 015-1.200l-2.700 2.700 1.600 1.700 2.600-2.600a4.200 4.200 0 01-5.700 5.200L8.800 19a2.200 2.200 0 01-3.100-3.100l6.600-6.600a4 4 0 012.200-2.800z"/>',cup='<path d="M4 11h16a8 8 0 01-5 7.400V20H9v-1.600A8 8 0 014 11zM9 7.500c0-1.500 1.500-1.500 1.500-3M13.500 7.500c0-1.500 1.500-1.500 1.500-3"/>',ppl='<circle cx="9" cy="9" r="3"/><path d="M3.500 19c.3-3.300 2.400-5 5.500-5s5.200 1.700 5.500 5M15.500 6.300a3 3 0 010 5.400M17.500 14.500c1.900.7 2.900 2.200 3 4.500"/>',bk='<path d="M12 6.500C10 5 7 4.700 4 5v13c3-.3 6 0 8 1.500 2-1.500 5-1.800 8-1.500V5c-3-.3-6 0-8 1.500zM12 6.500v13"/>')
h=R('src.html').replace('%TOKENS%',tok).replace('%ICONS%',json.dumps({**ns['I'],**J,**X}))
open(os.path.join(D,'index.html'),'w').write(h);print(len(h))
