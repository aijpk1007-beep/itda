import re,sys
src=open(sys.argv[1]).read();page=open(sys.argv[2]).read();js=open(sys.argv[3]).read()
css=src[src.index('.tile{'):src.index('.workspace{')]
tiles=''.join(re.findall(r'<button class="tile".*?</button>',src,re.S));assert tiles.count('<button')==4
a=src.index("const ink=");icon=src[a:src.index("const items=")]
b=src.index("function play(i)");icon+=src[b:src.index("function show()")]
out=page.replace('%%TABCSS%%',css).replace('%%TILES%%',tiles).replace('%%APPJS%%',js.replace('%%ICONJS%%',icon))
open(sys.argv[4],'w').write(out)
for p in (css,tiles,icon): assert p in out
print(len(out))
