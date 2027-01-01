"""풍경 그림을 앱이 쓰는 꼴로 줄여 pic에 둔다(busan만 앱에 든다. 나머지는 pack.py로 풍경 묶음을 만든다): python3 scene.py <그림들이 있는 폴더> [이름 ...]
scenes.txt의 이름마다 <이름>.png를 1500x500 webp로 줄이고, 하늘이 아닌 곳을 가리키는 마스크를 만든다. check.png로 마스크를 눈으로 확인한다."""
import sys, pathlib, multiprocessing
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
here = pathlib.Path(__file__).parent; out = here / 'pic'; src = pathlib.Path(sys.argv[1])
# 줄에 매달려 땅에 닿지 않는 것
HANG = {'songdo': (1165, 200), 's_hanyang': (1480, 60), 's_ttukseom': (1440, 80), 's_magic': (1494, 155)}
GAPS = {'songdo', 'gwangan', 'harborbridge', 'geumbit', 'huinnyeoul', 'igidae',
        *('s_' + x for x in 'banghwa ttukseom acha hwarang dongjak seongsan wcbridge magic dongnim seoulsup hanyang peace olybridge museum railbridge station yongma kyunghee'.split()),
        *('j_' + x for x in 'sinchang woljeong hamdeok gimnyeong jeongbang oedolgae soesokkak saeyeon worldcup camellia'.split())}
# 줄이 촘촘한 다리(밤 그림이 있는 곳): 줄이 있는 자리
CORDS = {'harborbridge': [[(918, 3), (914, 46), (838, 162), (1112, 162), (962, 40), (958, 3)], [(788, 98), (770, 162), (838, 162), (810, 98)]]}
# 하늘빛이 옆으로 많이 달라지는 그림
WIDE = {'a_asiad', 'a_culture', 'a_library', 'a_dream', 'a_dalmaji', 'p_nongae', 'p_jeondong', 'p_bandi', 'n_sebang', 'w_hanbando', 'w_cheongnyeongpo', 'w_hwajinpo', 'w_paro', 'w_hanbanisland', 'w_naerin', 'd_gyesan', 'b_dansan', 's_hwarang', 's_ttukseom', 's_kyunghee', 's_museum', 's_olybridge', 's_hanyang', 'j_halla', 'j_jusang', 'j_soesokkak', 'j_camellia'}
# 사이의 하늘을 이 높이 위에서만 찾는다(아래의 흰 벽과 폭포를 하늘로 치지 않게)
ABOVE = {'a_kkangtong': 0, 'a_museum': 0, 'a_f1963': 0, 'a_science': 0, 'a_maritime': 0, 'a_dream': 0, 'a_library': 0, 'a_concert': 0, 'a_moca': .5, 'a_culture': 0, 'a_songsang': 0, 'a_jeonpo': 0, 'a_dongmun': .3,
         'q_uncheon': 0, 'q_penguin': .2, 'p_gangcheon': .08, 'p_wibong': .1, 'p_gomso': .3, 'n_odongdo': .3, 'n_hyangiram': .3, 'n_naro': .1, 'n_ullim': .4, 'n_bigo': .42, 'n_hpexpo': .3, 'n_ttangkkeut': .3, 'n_seomjin': .2,
         'w_jeongdongjin': .4, 'w_haslla': .02, 'w_guryongsa': .25, 'w_abai': .3, 'w_vivaldi': .3, 'w_samyang': .35, 'w_manhang': .5, 'w_taebaek': .3, 'w_hanbanisland': .2, 'w_birch': .4, 'w_wanggok': .35, 'w_ulsanbawi': .3, 'w_woljeongsa': .4,
         'j_jeongbang': .28, 'j_woljeong': .2, 'j_saeyeon': .62, 'j_oedolgae': .16, 'j_camellia': .3, 'g_yongji': .3, 'g_yeojwa': .5}
# 왼쪽은 하늘빛이 아래까지 내려오는 그림
DEEP = {'b_hwangridan', 'b_dosan', 'b_jikji', 'b_wine', 'j_camellia', 'g_yeojwa', 'g_sangnim', 'g_haeinsa', 'g_movie'}
# 하늘이 목록에 적는 높이(.3에서 .85까지)보다 위에서 끝나거나 더 아래까지 내려오는 그림
END = {'a_asiad': .13, 'a_cheonghak': .22, 'a_postbox': .19, 'a_dongmun': .3, 'a_haebeach': .385, 'a_taejongdae': .165, 'a_daebyeon': .36, 'p_jeondong': .87, 'p_wanggung': .89}
# 하늘빛과 비슷해도 땅인 곳
LAND = {'bukhang_5': [[(107, 340), (118, 306), (153, 244), (229, 168), (382, 89), (573, 42), (765, 26), (956, 38), (1147, 84), (1281, 149), (1362, 206), (1339, 382), (114, 382)]], 'station_2': [[(340, 205), (475, 125), (660, 105), (900, 88), (1350, 130), (1350, 360), (330, 360)]],
        'a_jeonpo': [[(700, 18), (818, 18), (822, 360), (700, 360)]],
        'n_naro': [[(338, 370), (355, 310), (385, 268), (425, 238), (470, 222), (530, 220), (580, 235), (640, 262), (660, 370)]],
        'w_byeolmaro': [[(1000, 150), (1030, 80), (1080, 35), (1130, 28), (1190, 60), (1235, 110), (1250, 150)]],
        'w_hanbando': [[(485, 192), (520, 172), (550, 152), (590, 128), (630, 114), (660, 106), (690, 94), (730, 80), (765, 72), (795, 78), (830, 63), (865, 50), (900, 58), (955, 56), (985, 64), (985, 130), (700, 180), (600, 250)], [(850, 100), (950, 82), (1040, 90), (1100, 80), (1170, 70), (1200, 66), (1260, 86), (1330, 76), (1380, 66), (1410, 62), (1470, 74), (1500, 84), (1500, 140), (850, 140)]],
        'w_paro': [[(0, 250), (25, 252), (75, 244), (95, 246), (140, 236), (170, 233), (200, 237), (240, 236), (275, 229), (300, 233), (350, 219), (390, 215), (430, 218), (470, 204), (520, 194), (550, 192), (595, 199), (640, 194), (680, 191), (735, 178), (770, 180), (830, 168), (860, 170), (900, 150), (950, 132), (985, 128), (1025, 136), (1055, 122), (1095, 117), (1130, 125), (1165, 111), (1195, 119), (1235, 116), (1280, 107), (1330, 118), (1330, 200), (900, 280), (0, 280)]],
        'w_hanbanisland': [[(1372, 52), (1405, 48), (1420, 43), (1445, 40), (1500, 44), (1500, 130), (1360, 130)]],
        'w_hwajinpo': [[(600, 202), (650, 192), (715, 180), (755, 181), (790, 176), (850, 160), (900, 154), (950, 149), (1000, 158), (1045, 164), (1085, 156), (1130, 146), (1180, 158), (1240, 160), (1300, 152), (1300, 230), (600, 230)], [(900, 160), (1040, 158), (1100, 150), (1130, 144), (1180, 150), (1260, 158), (1260, 200), (900, 200)]],
        'd_opera': [[(650, 109), (850, 125), (1000, 142), (1127, 159), (1292, 184), (1445, 227), (1445, 262), (1290, 222), (1127, 192), (850, 150), (650, 130)]],
        'd_stadium': [[(1080, 131), (1158, 129), (1249, 141), (1318, 169), (1345, 195), (1250, 192), (1158, 160)]], 'd_ayang': [[(1080, 32), (1200, 50), (1215, 110), (1120, 130)]],
        'u_ganjeol': [[(1110, 105), (1180, 105), (1180, 225), (1100, 225)], [(1192, 197), (1370, 203), (1370, 238), (1192, 235)]],
        'b_bohyeon': [[(1070, 150), (1085, 110), (1110, 82), (1150, 65), (1180, 63), (1220, 79), (1250, 110), (1264, 150), (1266, 175), (1285, 187), (1370, 192), (1370, 207), (1450, 238), (1400, 260), (1350, 300), (900, 290), (870, 272), (985, 255), (975, 215), (985, 195), (1075, 185)]],
        'b_sunrise': [[(1080, 118), (1162, 118), (1170, 200), (1179, 250), (1065, 250)]],
        'b_sobaek': [[(795, 262), (850, 248), (895, 245), (920, 300), (780, 300)], [(1145, 60), (1175, 58), (1205, 66), (1205, 90), (1160, 88)]],
        'b_buncheon': [[(1000, 140), (1030, 132), (1060, 128), (1090, 130), (1120, 140), (1120, 170), (1000, 170)], [(1148, 135), (1320, 158), (1330, 230), (1480, 260), (1480, 330), (930, 330), (960, 285), (1090, 215)], [(470, 312), (500, 300), (520, 292), (540, 280), (580, 275), (700, 300), (780, 300), (780, 360), (440, 360)], [(620, 236), (660, 232), (720, 232), (720, 250), (610, 250)], [(905, 232), (925, 215), (950, 215), (972, 240), (972, 262), (905, 262)]],
        'b_yongmun': [[(522, 246), (545, 232), (562, 223), (590, 218), (625, 217), (625, 235), (540, 262)]], 'b_unmun': [[(800, 335), (865, 335), (885, 360), (800, 365)]],
        'b_ganggu': [[(1060, 180), (1180, 140), (1240, 125), (1300, 130), (1400, 160), (1500, 150), (1500, 270), (1060, 270)]], 'b_dodong': [[(1260, 248), (1310, 250), (1370, 268), (1370, 285), (1260, 285)]],
        'b_wolyeong': [[(230, 200), (300, 197), (320, 215), (230, 225)]], 'b_bridge': [[(610, 285), (650, 290), (700, 295), (765, 300), (765, 312), (610, 305)]], 'b_gyeongcheon': [[(180, 225), (520, 225), (520, 265), (150, 265)]],
        'b_hoeryong': [[(700, 140), (1000, 140), (1000, 175), (700, 175)]], 'b_dansan': [[(1060, 200), (1170, 200), (1190, 260), (1180, 310), (1060, 310)]],
        'b_spacewalk': [[(1100, 215), (1115, 198), (1126, 200), (1100, 250), (1076, 290), (1064, 290)]], 'b_guryongpo': [[(1170, 85), (1220, 65), (1220, 165), (1170, 165)]], 'b_hwangridan': [[(1110, 185), (1400, 190), (1400, 330), (1110, 330)]],
        'j_saeyeon': [[(1243, 4), (1280, 43), (1313, 90), (1337, 133), (1353, 177), (1363, 227), (1364, 267), (1363, 307), (1312, 297), (1320, 247), (1322, 207), (1317, 160), (1303, 110), (1280, 63)],
                      [(1243, 4), (1263, 43), (1275, 83), (1277, 160), (1270, 233), (1247, 307), (1213, 347), (1287, 300), (1295, 253), (1298, 207), (1297, 150), (1290, 100), (1280, 63)]],
        'g_yongji': [[(958, 125), (1030, 125), (1030, 280), (958, 280)]],
        'g_wiyang': [[(0, 218), (25, 218), (60, 212), (100, 208), (150, 208), (185, 215), (225, 221), (260, 217), (310, 205), (340, 202), (395, 191), (430, 200), (500, 202), (500, 283), (0, 283)]],
        'g_baenae': [[(250, 173), (275, 173), (320, 186), (365, 171), (400, 168), (430, 166), (470, 155), (500, 142), (515, 139), (540, 142), (600, 151), (560, 200), (440, 240), (300, 220)]],
        'g_haeinsa': [[(650, 160), (700, 132), (780, 114), (830, 95), (860, 78), (900, 62), (930, 53), (960, 57), (1000, 59), (1050, 57), (1100, 67), (1160, 81), (1100, 200), (700, 200)], [(200, 500), (200, 480), (340, 440), (800, 410), (1190, 470), (1190, 500)], [(610, 315), (720, 315), (720, 360), (610, 360)]],
        'g_mireuk': [[(0, 176), (30, 173), (90, 177), (130, 171), (180, 175), (230, 169), (250, 175), (300, 175), (340, 173), (420, 175), (450, 169), (500, 166), (500, 205), (0, 205)]],
        'g_ybridge': [[(680, 194), (720, 184), (800, 168), (850, 149), (880, 142), (940, 153), (1000, 139), (1020, 180), (900, 200), (700, 205)]]}
# 가지나 지붕 뒤로 보이는 하늘인데 왼쪽 하늘빛과 많이 다른 곳. 이 안에서는 밝고 푸르면 하늘로 친다
AIR = {'a_dongmun': [(150, 0), (800, 0), (600, 24), (500, 42), (470, 110), (420, 140), (180, 140)], 'a_dream': [(0, 100), (185, 60), (170, 260), (0, 400)],
       'a_library': [(0, 60), (450, 0), (1050, 0), (1130, 110), (1500, 60), (1500, 330), (1230, 260), (1128, 200), (1128, 60), (1000, 10), (450, 10), (330, 200), (200, 350), (0, 350)],
       'a_culture': [(750, 0), (1370, 0), (1290, 40), (1230, 50), (1160, 105), (935, 38), (750, 95)], 'a_jeonpo': [(740, 0), (900, 0), (900, 110), (885, 140), (822, 130), (817, 30), (740, 18)],
       'b_cheongnyang': [(1200, 0), (1500, 0), (1500, 95), (1350, 85), (1200, 70)], 'b_saejae': [(1230, 0), (1500, 0), (1500, 125), (1300, 130), (1230, 100)], 'b_juwang': [(1150, 0), (1500, 0), (1500, 110), (1300, 102), (1230, 100), (1150, 50)],
       'b_yongmun': [(1245, 0), (1500, 0), (1500, 90), (1300, 88), (1245, 30)], 'b_bangok': [(1200, 0), (1500, 0), (1500, 210), (1200, 210)], 'b_homigot': [(1150, 250), (1250, 250), (1250, 332), (1150, 332)]}
# 노을처럼 푸르지 않은 하늘이 있는 곳. 이 안에서는 밝고 따뜻한 빛이면 하늘로 친다
GLOW = {'n_sebang': [(600, 60), (1500, 60), (1500, 172), (600, 172)]}
# 줄마다의 하늘빛 대신 푸른 정도로 하늘을 찾는 그림(more.txt)
BLUE = {'a_museum_2', 'a_opera_3', 'airport_4', 'busantower_2', 'arboretum_2', 'bukhang_3', 'bukhang_4', 'bukhang_5', 'p_chaeseok_2', 'songdo_3', 'q_seoseok_2', 'p_bung_2', 'a_bexco_3', 'a_asiad_3', 'sajik_4', 'bukhang_2', 'a_f1963_2'}
rows = [l.strip().split('|') for l in open(here / 'scenes.txt') if l.strip() and l[0] != '!']; rows += [l.strip().split('|') for l in open(here / 'more.txt') if l.strip() and l[0] != '!']; MORE = {r[0]: float(r[8]) for r in rows if len(r) > 8 and r[8]}; END.update(MORE); only = sys.argv[2:]; rows = [r for r in rows if not only or r[0] in only]
def one(r):
    key, area, line, *more = r
    x0, x1 = map(int, more[3].split('-')) if len(more) > 3 and more[3] else (5, 260)
    f = src / f'{key}.png'
    if not f.exists(): print('없음', key); return None
    im = Image.open(f).convert('RGB'); assert abs(im.width / im.height - 3) < .02, (key, im.size); im = im.resize((1500, 500), Image.LANCZOS); im.save(out / f'{key}.webp', quality=70, method=6)
    # 밤 그림이 따로 있으면(<이름>_n.png, 낮과 같은 구도) 밤에는 그것을 쓴다
    if (n := src / f'{key}_n.png').exists(): Image.open(n).convert('RGB').resize((1500, 500), Image.LANCZOS).save(out / f'{key}_n.webp', quality=70, method=6)
    # 하늘이 없는 곳은 모두 땅으로 친다
    if more[0] == '2': Image.merge('LA', (Image.new('L', (750, 250), 0), Image.new('L', (750, 250), 255))).save(out / f'{key}_m.webp', lossless=True, method=6); return im.resize((900, 300))
    a = np.asarray(im).astype(int); end = 500 if key in DEEP else int(END.get(key, float(line)) * 500); tone = np.median(a[:, x0:x1], axis=1)[:, None]
    # 재는 칸에서 하늘이 먼저 끝나면 마지막 하늘빛을 이어 쓴다
    for y in range(90, end):
        if np.abs(tone[y] - tone[y - 1]).max() > 14: tone[y:] = tone[y - 1]; break
    sky = np.abs(a - tone).max(axis=2) < (np.where(np.arange(500)[:, None] < 80, 72, 46) if key == 'j_oedolgae' else 72 if key in WIDE else 56 if key == 's_magic' else 46)
    if key in BLUE: sky = (a[..., 2] - a[..., 0] > 62) & (a[..., 2] > 212) & (a[..., 2] - a[..., 1] > 8)
    sky[end:] = False; wall = Image.new('L', im.size); [ImageDraw.Draw(wall).polygon(z, fill=255) for z in LAND.get(key, [])]; sky[np.asarray(wall) > 0] = False
    i = Image.fromarray((sky * 255).astype('uint8')).copy()
    if sky[10, (x0 + x1) // 2]: ImageDraw.floodfill(i, ((x0 + x1) // 2, 10), 128)
    # 다리의 줄이나 가지 사이로 보이는 하늘. 하늘빛인 넓은 조각은 하늘로 친다
    top = int(ABOVE.get(key, 1) * 500)
    while (key in GAPS or key in MORE or key.startswith(('g_', 'b_', 'd_', 'u_', 'w_', 'n_', 'p_', 'q_', 'a_'))) and (left := np.argwhere(np.asarray(Image.fromarray(((np.asarray(i) == 255) * 255).astype('uint8')).filter(ImageFilter.MinFilter(7)))[:top] == 255)).size:
        y, x = left[0]; ImageDraw.floodfill(i, (int(x), int(y)), 128)
    i = Image.fromarray(((np.asarray(i) != 128) * 255).astype('uint8')).filter(ImageFilter.MedianFilter(3)); q = np.asarray(i).copy(); q[end:] = 255
    # 구름은 땅에 이어지지 않으니 하늘로 돌린다
    i = Image.fromarray(q).copy(); ImageDraw.floodfill(i, (10, 480) if key not in DEEP else (700, 480), 128)
    # 구름이 없는 그림이면 떨어진 것(멀리 있는 바람개비, 물보라)도 땅이다
    if key.startswith(('j_', 'g_', 'b_', 'd_', 'u_', 'w_', 'n_', 'p_', 'q_', 'a_')) or key in MORE or key == 'yangsan': i = Image.fromarray(np.where(q == 255, 128, 0).astype('uint8'))
    if key in HANG: at = np.argwhere(q == 255); y, x = at[np.argmin(np.hypot(at[:, 1] - HANG[key][0], at[:, 0] - HANG[key][1]))]; ImageDraw.floodfill(i, (int(x), int(y)), 128)
    q = (np.asarray(i) == 128) * 255.
    if key in AIR: box = Image.new('L', im.size); ImageDraw.Draw(box).polygon(AIR[key], fill=255); q[(np.asarray(box) > 0) & (a[..., 2] - a[..., 0] > 90) & (a[..., 2] > 205)] = 0
    if key in GLOW: box = Image.new('L', im.size); ImageDraw.Draw(box).polygon(GLOW[key], fill=255); q[(np.asarray(box) > 0) & (a.min(axis=2) > 120) & (a[..., 0] > 165)] = 0
    if key in CORDS:
        # 줄 사이로 비치는 하늘을 걷고 줄만 옅게 남긴다. 낮과 밤 그림에서 둘레의 하늘보다 밝은 가는 선을 찾는다
        ink = np.zeros_like(q)
        def bare(p): return np.asarray(p.filter(ImageFilter.MinFilter(7)).filter(ImageFilter.MaxFilter(7))).astype(float)
        back = np.stack([bare(c) for c in im.split()], -1); air = (back[..., 2] - back[..., 0] > 62) & (back[..., 2] > 190) & (a[..., 2] - a[..., 0] > 18)
        for f, lo, hi in ((im, 14, 60), (Image.open(out / f'{key}_n.webp').convert('RGB'), 16, 60)):
            r = f.split()[0]; ink = np.maximum(ink, np.clip((np.asarray(r) - bare(r) - lo) / (hi - lo), 0, 1) * 255)
        box = Image.new('L', im.size); [ImageDraw.Draw(box).polygon(z, fill=255) for z in CORDS[key]]; q = np.where((np.asarray(box) > 0) & air, ink, q)
    land = Image.fromarray(q.astype('uint8')); land = land.filter(ImageFilter.GaussianBlur(.5)) if key in CORDS else land.resize((750, 250), Image.LANCZOS)
    Image.merge('LA', (Image.new('L', land.size, 0), land)).save(out / f'{key}_m.webp', lossless=True, method=6)
    v = im.resize((900, 300)); return (Image.composite(Image.new('RGB', v.size, (255, 40, 40)), v, land.resize(v.size).point(lambda x: x // 2)))
with multiprocessing.Pool(4) as p: tiles = [x for x in p.map(one, rows) if x]
sheet = Image.new('RGB', (1800, 300 * ((len(tiles) + 1) // 2)))
for n, t in enumerate(tiles): sheet.paste(t, (n % 2 * 900, n // 2 * 300))
sheet.save(src / 'check.png')  # 이어서 lights.py를 돌려 밤의 빛과 index.txt를 만든다
