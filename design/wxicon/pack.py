"""index.html의 날씨 그림을 앱이 읽는 글 하나로 묶는다: dump.js가 뽑은 json → app/src/main/res/raw/weather.xml"""
import json, re, sys
d = json.load(open(sys.argv[1]))
def tidy(x):
    x = re.sub(r'></(path|circle|ellipse|rect|stop)>', '/>', x)
    x = re.sub(r'\d+\.\d{3,}', lambda m: ('%.2f' % float(m.group())).rstrip('0').rstrip('.'), x)
    x = re.sub(r'style="animation-delay:-?([\d.]+)s"', r'dl="\1"', x).replace('style="animation-direction:reverse"', 'rv="1"')
    x = re.sub(r'style="transform-origin:([\d.]+)px ([\d.]+)px"', r'og="\1 \2"', x)
    return re.sub(r'\s*\n\s*', '', x)
o = '<w>' + tidy('<defs>' + d['defs'].strip() + '</defs>') + ''.join('\n<i n="%s">%s</i>' % (n, tidy(b)) for _, l in d['sets'] for n, _, b in l) + '\n</w>\n'
assert 'style=' not in o, re.findall('style="[^"]*"', o)[:5]
open(sys.argv[2], 'w').write(o); print(len(o))
