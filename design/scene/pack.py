"""풍경 묶음을 만든다: python3 pack.py <받을 폴더>  lights.py 다음에 돌린다.
앱의 `풍경 넣기`가 읽는 zip이다: pack.txt(꼴, 이름, 판), index.txt와 where.txt(그 묶음의 명소), 명소마다 <이름>.webp와 _n, _m, _l.
한 번 나눠 준 묶음의 이름(id)은 바꾸지 않는다. 새 지역은 PACKS에 한 줄을 더하면 되고, 그때 앱을 새로 만들지 않아도 된다."""
import sys, pathlib, zipfile
here = pathlib.Path(__file__).parent; app = here / '../../app/src/main/assets/scene'; to = pathlib.Path(sys.argv[1])
# id, 파일 이름, 명소 이름의 앞머리(''는 앞머리가 없는 부산과 양산, 'a_'는 나중에 더한 부산, 't_'는 나중에 더한 서울)
PACKS = [('first', '잇다 풍경 1 부산 서울 제주 경상 강원', {'', 's_', 'j_', 'g_', 'b_', 'd_', 'u_', 'w_'}), ('jeonnam', '잇다 풍경 2 전남', {'n_'}), ('jeonbuk', '잇다 풍경 3 전북', {'p_'}), ('gwangju', '잇다 풍경 4 광주', {'q_'}), ('busan2', '잇다 풍경 5 부산 추가', {'a_'}), ('seoul2', '잇다 풍경 7 서울 추가', {'t_'}), ('capital', '잇다 풍경 8 인천 경기', {'i_', 'k_'}), ('chungnam', '잇다 풍경 9 충남', {'c_'}), ('chungbuk', '잇다 풍경 10 충북', {'h_'}), ('daejeon', '잇다 풍경 11 대전 세종', {'f_', 'e_'})]
# 같은 명소의 다른 그림(more.txt). 앱의 `넘겨 보기`에 쓰고, 명소의 수에는 들지 않는다. 서울의 것은 묶음 7에 명소와 함께 들었다
xhead, *extra = (here / 'more_index.txt').read_text().splitlines(); with_ = {'seoul2': [r for r in extra if r[:2] in ('s_', 't_')]}; extra = [xhead, *(r for r in extra if r[:2] not in ('s_', 't_'))]
part = lambda r: r[:2] if r[1] == '_' else ''
head, *rows = (app / 'index.txt').read_text().splitlines(); note, *spots = (app / 'where.txt').read_text().splitlines(); rev = head.rsplit('판 ', 1)[1]; seen = set()
for id_, name, heads in PACKS:
    mine = [r for r in rows if part(r) in heads and r.split('|')[0] != 'busan']; keys = [r.split('|')[0] for r in mine]; seen |= set(keys); f = to / f'{name}.zip'
    with zipfile.ZipFile(f, 'w', zipfile.ZIP_STORED) as z:
        put = lambda n, b, how=zipfile.ZIP_DEFLATED: z.writestr(zipfile.ZipInfo(n, (2027, 1, 1, 0, 0, 0)), b, how)
        put('pack.txt', f'itda-scenery 1\nid {id_}\nname {name}\nrev {rev}\n'); put('index.txt', '\n'.join([head, *mine]) + '\n'); put('where.txt', '\n'.join([note, *(s for s in spots if s.split('|')[0] in set(keys))]) + '\n')
        if id_ in with_: put('more.txt', '\n'.join([xhead, *with_[id_]]) + '\n')
        for k in keys + [r.split('|')[0] for r in with_.get(id_, [])]:
            for t in ('', '_n', '_m', '_l'):
                if (p := here / 'pic' / f'{k}{t}.webp').exists(): put(p.name, p.read_bytes(), zipfile.ZIP_STORED)
    print(f.name, len(keys), '곳', len(with_.get(id_, [])), '장', round(f.stat().st_size / 1e6, 1), 'MB')
f = to / '잇다 풍경 6 넘겨 보기.zip'
with zipfile.ZipFile(f, 'w', zipfile.ZIP_STORED) as z:
    put = lambda n, b, how=zipfile.ZIP_DEFLATED: z.writestr(zipfile.ZipInfo(n, (2027, 1, 1, 0, 0, 0)), b, how)
    put('pack.txt', f'itda-scenery 1\nid more1\nname 잇다 풍경 6 넘겨 보기\nrev {rev}\n'); put('more.txt', '\n'.join(extra) + '\n')
    for k in (r.split('|')[0] for r in extra[1:]):
        for t in ('', '_n', '_m', '_l'): put(f'{k}{t}.webp', (here / 'pic' / f'{k}{t}.webp').read_bytes(), zipfile.ZIP_STORED)
print(f.name, len(extra) - 1, '장', round(f.stat().st_size / 1e6, 1), 'MB')
left = [r.split('|')[0] for r in rows if r.split('|')[0] not in seen and not r.startswith('busan|')]; print('묶음에 없는 명소', left) if left else None
