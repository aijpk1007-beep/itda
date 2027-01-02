package kr.itda.ui.home

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.Guess
import kr.itda.core.Memo
import kr.itda.core.MemoText
import kotlinx.coroutines.launch
import kr.itda.core.Scene
import kr.itda.core.Tie
import kr.itda.core.Trip
import kr.itda.core.Visit
import kr.itda.core.apart
import kr.itda.core.clock
import kr.itda.core.plain
import kr.itda.core.within
import kr.itda.data.Finder
import kr.itda.data.Sights
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.TieCard
import kr.itda.ui.cal.Wide
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.cal.tiedTitle
import kr.itda.ui.ieum.Find
import kr.itda.ui.tap
import kr.ocrnote.ui.photo.Access
import kr.ocrnote.ui.photo.PLACE_PERMISSIONS
import kr.ocrnote.ui.photo.ShelfPhoto

/** 풍경첩 위의 한 줄. 새 사진에서 찾은 곳이 있으면 알린다 */
@Composable
internal fun FindRow(v: Sights, f: Finder, open: () -> Unit) { val p = LocalPalette.current; val bad = f.wrong(v).size; val n = remember(f.seen, f.picked, v.went, v.all) { if (f.began) f.guess(v, true).size else 0 }
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).background(p.calB).tap(onClick = open).semantics(mergeDescendants = true) {}.padding(12.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(p.cal), Alignment.Center) { Icon(Glyph.PICTURE, 22.dp, p.bg) }
        Column(Modifier.weight(1f)) { T("사진에서 찾기", 15.5.sp, weight = FontWeight.Bold, lines = 1); T(if (f.again) "명소 자리를 고쳐서 다시 보고 있어요" else if (f.stale(v.all)) "명소 자리를 고쳤어요. 다시 찾아 주세요" else if (bad > 0) "자리가 틀린 곳 ${bad}곳을 찾았어요" else if (n > 0) "새로 다녀온 곳 ${n}곳을 찾았어요" else "갤러리 사진으로 다녀온 곳을 채워요", 13.5.sp, color = p.mut, lines = 1) }; Icon(Glyph.RIGHT, 18.dp, p.mut) } }

private fun far(a: Scene, b: Scene): String { val m = (apart(a.lat!!, a.lon!!, b.lat!!, b.lon!!) * 100).toInt() * 10; return if (m >= 1000) "%.1fkm".format(m / 1000f) else "${m}m" }

/** 전에 적었지만 다시 보니 자리가 틀린 곳. 빼는 것은 사용자가 누를 때만 한다 */
@Composable
private fun WrongCard(s: CalState, v: Sights, f: Finder) { val p = LocalPalette.current; val off = f.wrong(v); if (off.isEmpty()) return; val by = v.all.associateBy { it.key }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(p.slip).padding(14.dp, 11.dp)) { T("전에 적은 ${off.size}곳은 자리가 틀렸어요", 15.5.sp, weight = FontWeight.Bold)
        T(off.keys.mapNotNull { by[it]?.name }.joinToString(", "), 13.5.sp, Modifier.padding(top = 2.dp), p.slipMut); T("명소의 자리를 고치고 다시 보니 그날 사진은 다른 곳에서 찍은 것이에요.", 13.5.sp, Modifier.padding(top = 2.dp, bottom = 4.dp), p.slipMut); Act("풍경첩에서 빼기") { val undo = f.mend(v); s.notice = Notice("${off.size}곳을 뺐어요", undo = undo) } } }

/** 찾아 본 적이 있을 때의 첫 화면. 새 사진만 볼지 처음부터 볼지 고른 뒤에 찾는다 */
@Composable
private fun ColumnScope.FindAgain(s: CalState, v: Sights, f: Finder, blocked: Boolean, back: () -> Unit, fresh: () -> Unit, more: () -> Unit) { val p = LocalPalette.current; var sure by remember { mutableStateOf(false) }; val activity = LocalActivity.current; val n = remember(f.seen, f.picked, v.went, v.all) { f.guess(v, true).size }
    Top("사진에서 찾기", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 20.dp), Arrangement.spacedBy(10.dp)) { WrongCard(s, v, f)
        Help(if (f.again) "명소 자리를 고쳐서 사진을 다시 보고 있어요. 그대로 두어도 끝까지 봐요." else if (n > 0) "새로 다녀온 곳 ${n}곳을 찾아 두었어요. 새 사진만 찾기를 누르면 보여 드려요." else "지난번에 본 사진은 건너뛰고, 그 뒤에 찍은 사진만 보면 금방 끝나요.")
        if (blocked) { Help("사진 보기가 막혀 있어요. 휴대폰 설정의 권한에서 사진을 허용해 주세요."); Wide("설정 열기", Glyph.GEAR, true, solid = true) { runCatching { activity?.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))) }; back() } }
        else { Wide("새 사진만 찾기", Glyph.FIND, true, solid = true, onClick = more)
            if (!sure) Wide("처음부터 다시 찾기", Glyph.LOOP, true) { sure = true } else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.s2).padding(14.dp, 11.dp)) { T("찾은 기록을 비우고 다시 찾을까요?", 15.5.sp, weight = FontWeight.Bold); Help(CLEARS); Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { Act("비우고 다시 찾기") { f.reset(v) { undo -> s.notice = Notice("찾은 기록을 비웠어요", undo = undo); if (f.allowed) fresh() } }; Act("그만두기", p.mut) { sure = false } } } }
        if (f.spots.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { T("명소가 아니라고 한 자리 ${f.spots.size}곳", 14.sp, Modifier.weight(1f), p.mut); Act("모두 지우기") { val undo = f.forget(); s.notice = Notice("명소가 아니라고 한 자리를 지웠어요", undo = undo) } } } }

/** 사진에서 찾기: 허락받고, 찾고, 맞는 곳만 고른다 */
@Composable
internal fun ColumnScope.FindPhotos(s: CalState, v: Sights, f: Finder, back: () -> Unit, tour: (String) -> Unit, filled: (Finder.Filled) -> Unit) { val p = LocalPalette.current; val activity = LocalActivity.current
    var got by remember { mutableStateOf<Finder.Filled?>(null) }; var step by remember { mutableStateOf(0) }; var blocked by remember { mutableStateOf(false) }; var flips by remember { mutableStateOf<Set<String>>(emptySet()) }; val bare = remember { PlainPick() }; val scroll = rememberScrollState()
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (f.allowed) step = 1 else blocked = activity != null && PLACE_PERMISSIONS.none { activity.shouldShowRequestPermissionRationale(it) } }
    LaunchedEffect(step) { if (step == 1) f.search(v.all, v) { step = 2 } }
    got?.let { g -> Found(v, f, g, { filled(g) }, tour); return }
    bare.big?.let { (g, name) -> androidx.activity.compose.BackHandler { bare.big = null }; PhotoBig(s, v, f, g.pics.map { it.id }, 0, name, null) { bare.big = null }; return }
    when (step) {
        0 -> if (f.began) FindAgain(s, v, f, blocked, back, { flips = emptySet(); bare.on = emptySet(); step = 1 }) { if (f.allowed) step = 1 else ask.launch(PLACE_PERMISSIONS) } else { Top("사진에서 찾기", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 20.dp)) {
            T("사진에 적힌 위치를 우리 앱의 명소와 견줘서 다녀온 곳을 찾아요.", 16.sp); listOf("위치는 휴대폰 안에서만 읽고 보내지 않아요", "사진을 옮기거나 베끼지 않아요", "맞다고 한 곳만 풍경첩에 적어요").forEach { Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { Icon(Glyph.OK, 20.dp, p.cal); T(it, 15.sp) } }
            Spacer(Modifier.height(14.dp)); if (blocked) { Help("사진 보기가 막혀 있어요. 휴대폰 설정의 권한에서 사진을 허용해 주세요."); Wide("설정 열기", Glyph.GEAR, true, solid = true) { runCatching { activity?.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))) }; back() } }
            else Wide("찾기 시작", Glyph.FIND, true, solid = true) { if (f.allowed) step = 1 else ask.launch(PLACE_PERMISSIONS) } } }
        1 -> { Top("사진에서 찾기", back); val (n, all) = f.busy ?: (0 to 0); Column(Modifier.fillMaxWidth().padding(vertical = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T("%,d장".format(all), 38.sp, weight = FontWeight.Bold, lines = 1); T(if (all == 0) "사진첩을 여는 중" else "가운데 %,d장을 보았어요".format(n), 15.sp, Modifier.padding(top = 2.dp), p.mut)
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp).height(9.dp).clip(CircleShape).background(p.calB)) { if (all > 0 && n > 0) Box(Modifier.fillMaxWidth(n / all.toFloat()).fillMaxHeight().clip(CircleShape).background(p.cal)) }
            T("처음 한 번만 오래 걸려요. 그만두어도 본 곳부터 이어서 찾아요.", 14.sp, color = p.mut); T("명소의 자리 © OpenStreetMap 기여자", 12.sp, Modifier.padding(top = 10.dp), p.mut) } }
        else -> { val l = remember(f.seen, f.picked, v.went, v.all) { f.guess(v) }; val on = l.filter { f.first(it) != (it.sight in flips) }.mapTo(HashSet()) { it.sight }; val by = v.all.associateBy { it.key }; val asked = remember(f.seen, f.picked, v.went, v.all, f.photos) { f.asks(v) }; val m = remember(f.seen, f.picked, v.went, v.plain, f.photos) { f.guessPlain(v) }; val more = m.filter { it.guess.sight in bare.on }
            Top(if (l.isEmpty() && m.isEmpty()) "새로 찾은 곳이 없어요" else "다녀오신 것 같아요", back); Column(Modifier.weight(1f, false).verticalScroll(scroll).padding(bottom = 12.dp)) {
                if (l.isEmpty() && m.isNotEmpty()) Help("그림이 있는 명소에서는 새로 찾은 곳이 없어요.") else if (l.isEmpty()) Help("위치가 적힌 사진과 그 앞뒤에 찍은 사진에서 찾아요. 카카오톡으로 받은 사진은 위치가 지워진 때가 많아요. 그런 사진은 명소를 열어 직접 넣어 주세요. 카메라 설정의 위치 태그도 확인해 보세요.") else Help("맞는 곳만 남겨 주세요. 잠깐 지나친 곳은 꺼 두었어요.")
                WrongCard(s, v, f)
                if (f.access == Access.SOME) Row(verticalAlignment = Alignment.CenterVertically) { T("허용한 사진만 보았어요", 14.sp, Modifier.weight(1f), p.mut); Act("더 고르기") { step = 0; ask.launch(PLACE_PERMISSIONS) } }
                asked.forEach { (pair, l) -> val a = by[pair.first()]; val b = by[pair.last()]; if (a != null && b != null) Ask(f, a, b, l) }
                l.forEach { g -> by[g.sight]?.let { x -> androidx.compose.runtime.key(g.sight) { val yes = g.sight in on
                    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).tap { flips = if (g.sight in flips) flips - g.sight else flips + g.sight }.semantics(mergeDescendants = true) { selected = yes }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        SightFace(x, Modifier.size(78.dp, 54.dp).clip(RoundedCornerShape(12.dp)), !yes); Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T(said(g), 13.5.sp, color = p.mut, lines = 1); T(x.area, 13.sp, color = p.mut, lines = 1) }
                        Tick(yes) } } } }
                PlainFound(v, f, m, asked.filterKeys { k -> k.any { it !in by } }, bare, s.today, scroll) }
            if (l.isNotEmpty() || m.isNotEmpty()) Box(Modifier.padding(bottom = 14.dp)) { Wide(if (on.isEmpty() && more.isEmpty()) { if (l.isEmpty()) "고르지 않고 닫기" else "모두 아니에요" } else "${on.size + more.size}곳 채우기", Glyph.OK, true, solid = true) { val g = f.fill(v, l + more.map { it.guess }, on + more.map { it.guess.sight }); s.notice = if (g.sights.isEmpty()) null else Notice("${g.sights.size}곳을 채웠어요" + when (g.trips.size) { 0 -> ""; 1 -> ". ${g.trips[0].name}도 찾았어요"; else -> ". 여행 ${g.trips.size}개도 찾았어요" }, undo = g.undo); if (g.sights.isEmpty()) back() else got = g } } } }
}
/** 어느 쪽인지 모르는 사진을 묻는다 */
@Composable
internal fun Ask(f: Finder, a: Scene, b: Scene, l: List<ShelfPhoto>) { val p = LocalPalette.current; val pair = setOf(a.key, b.key); Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(p.slip).padding(14.dp, 11.dp)) {
    T("여기는 어디였나요?", 15.5.sp, weight = FontWeight.Bold); T("사진 ${l.size}장 · 두 곳이 ${far(a, b)} 떨어져 있어요", 13.5.sp, Modifier.padding(bottom = 8.dp), p.slipMut); Puzzle(f, l); Spacer(Modifier.height(4.dp)); Chips(listOf(a.key to a.name, b.key to b.name), f.picked[pair] ?: "") { f.picked = f.picked + (pair to it) } } }
/** 찾은 다음: 채운 명소와 찾은 여행을 함께 본다 */
@Composable
private fun ColumnScope.Found(v: Sights, f: Finder, g: Finder.Filled, done: () -> Unit, tour: (String) -> Unit) { val p = LocalPalette.current; val by = v.all.associateBy { it.key }; val trips = g.trips.mapNotNull { t -> v.trips.firstOrNull { it.id == t.id } }; val l = g.sights.mapNotNull(by::get)
    Top("${l.size}곳을 채웠어요", done); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
        if (trips.isNotEmpty()) { Sub("찾은 여행 ${trips.size}"); trips.forEach { t -> Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 72.dp).clip(RoundedCornerShape(18.dp)).background(p.tabsB[4]).tap("여행판 열기") { tour(t.id) }.semantics(mergeDescendants = true) {}.padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(v, f, t, Modifier.size(92.dp, 54.dp).clip(RoundedCornerShape(12.dp))); Column(Modifier.weight(1f)) { T(t.name, 16.sp, weight = FontWeight.Bold, lines = 1); T(tripSpan(t), 13.5.sp, color = p.mut, lines = 1) }; Icon(Glyph.RIGHT, 17.dp, p.tabs[4]) } } }
        val (plain, drawn) = l.partition { it.plain && !v.pictured(it) }; listOf("채운 명소 ${drawn.size}" to drawn, "그림 없는 곳 ${plain.size} · 내 사진이 그림이 돼요" to plain).forEach { (t, l) -> if (l.isNotEmpty()) Sub(t); l.forEach { x -> Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { SightFace(x, Modifier.size(78.dp, 48.dp).clip(RoundedCornerShape(11.dp))); Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T("${v.visits(x.key).size}번 다녀옴 · ${x.area}", 13.5.sp, color = p.mut, lines = 1) } } } } }
    Box(Modifier.padding(bottom = 14.dp)) { Wide("풍경첩에서 보기", Glyph.OK, true, solid = true, onClick = done) } }
/** 찾은 기록을 비우면 사라지는 것과 남는 것 */
internal const val CLEARS = "사진에서 찾아 적은 날과 여행이 사라져요. 손으로 적은 날, 가고 싶은 곳, 내 명소는 남아요. 갤러리의 사진은 그대로예요. 동기화를 켰으면 다른 기기의 풍경첩에서도 비워져요."
private fun said(g: Guess) = when { g.often -> "자주 가는 곳 같아요 · ${g.visits.size}번"; g.brief -> "잠깐 지나친 것 같아요 · 사진 ${g.photos}장"; else -> "${g.visits.size}번 다녀옴 · 사진 ${g.photos}장" }

private fun full(d: LocalDate) = "${d.year}년 ${dateText(d)} ${nameOf(d)}"
/** 명소에 다녀온 날마다의 사진 */
@Composable
internal fun Visits(s: CalState, v: Sights, f: Finder?, x: Scene, l: List<Visit>, big: (List<Long>, Int) -> Unit, tour: (String) -> Unit) { val p = LocalPalette.current; var more by remember(x.key) { mutableStateOf(false) }; val all = l.asReversed()
    (if (more) all else all.take(6)).forEach { y -> androidx.compose.runtime.key(y.day) { Row(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) { T(full(y.date), 16.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); IconTap(Glyph.CLOSE, "${dateText(y.date)} 빼기", size = 16.dp, box = 44.dp, color = p.mut) { val undo = v.drop(x.key, y.day); if (y.count > 0) f?.refuse(x.key, y.day); s.notice = Notice("${dateText(y.date)}을 뺐어요", undo = undo) } }
        if (f != null) Thumbs(f, f.of(x.key, y.day), y.count, x.name) { i -> big(f.of(x.key, y.day).map { it.id }, i) }
        v.trips.firstOrNull { y.day in it }?.let { t -> Next(t.name) { tour(t.id) } } } }
    if (!more && all.size > 6) Next("앞서 다녀온 ${all.size - 6}번 더 보기", Glyph.DOWN) { more = true } }

@Composable
internal fun thumb(f: Finder, x: ShelfPhoto) = produceState<ImageBitmap?>(null, x.id) { value = f.shelf.thumb(x)?.asImageBitmap() }
/** 하루의 사진. 처음에는 한 줄이고 마지막 것을 누르면 모두 편다 */
@Composable
internal fun Thumbs(f: Finder, l: List<ShelfPhoto>, count: Int, name: String, open: (Int) -> Unit) { val p = LocalPalette.current; var all by remember { mutableStateOf(false) }
    if (l.isEmpty()) { if (count > 0) T("사진 ${count}장은 찍은 기기에 있어요", 14.sp, Modifier.padding(vertical = 4.dp), p.mut); return }
    BoxWithConstraints(Modifier.fillMaxWidth()) { val n = (maxWidth / 116.dp).toInt().coerceIn(3, 8); val show = if (all) l else l.take(n); Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { show.chunked(n).forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEachIndexed { c, x -> val i = r * n + c; val rest = if (!all && i == n - 1) l.size - n else 0; val b by thumb(f, x)
            Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(11.dp)).background(p.s2).tap { if (rest > 0) all = true else open(i) }.semantics { contentDescription = if (rest > 0) "사진 ${rest}장 더 보기" else "$name 사진 ${i + 1}" }, Alignment.Center) { b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; if (rest > 0) Box(Modifier.fillMaxSize().background(Color(0x80000000)), Alignment.Center) { T("+$rest", 17.sp, color = Color.White, weight = FontWeight.Bold) } } }
        repeat(n - row.size) { Spacer(Modifier.weight(1f)) } } } } } }

/** 어디인지 묻는 사진들. 하나를 누르면 그 자리에서 크게 보고 찍은 때를 안다 */
@Composable
private fun Puzzle(f: Finder, l: List<ShelfPhoto>) { val p = LocalPalette.current; var on by remember(l) { mutableStateOf<Long?>(null) }; val x = l.firstOrNull { it.id == on }
    if (x != null) { val b by produceState<ImageBitmap?>(null, x.id) { value = f.shelf.full(x, 1200)?.asImageBitmap() }; Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).tap("작게 보기") { on = null }, Alignment.Center) { b?.let { Image(it, "묻는 사진", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        f.at(x.id)?.let { T("${full(LocalDate.ofEpochDay(it.day))} ${clock(it.minute)}", 13.5.sp, Modifier.padding(top = 4.dp), p.slipMut, lines = 1) }; InGallery(x) { m, go -> Row(m) { Act("갤러리에서 보기", onClick = go) } }; Spacer(Modifier.height(6.dp)) }
    Thumbs(f, l, l.size, "묻는") { on = l[it].id.takeIf { id -> id != on } } }

/** 사진 크게 보기. 풍경첩, 여행판, 눌러서 좁히기가 함께 쓴다 */
@Composable
internal fun ColumnScope.PhotoBig(s: CalState, x: Sheet.Photos) { val v = LocalSights.current ?: return; val f = LocalFinder.current ?: return; PhotoBig(s, v, f, x.ids, x.at, x.name, null) { s.sheet = null } }
/** 옆으로 넘기고, 명소에서 빼거나 옮기고, 여행의 표지로 쓰고, 갤러리로 간다. [sight]를 모르면 사진마다 정해진 명소를 쓴다 */
@Composable
internal fun ColumnScope.PhotoBig(s: CalState, v: Sights, f: Finder, ids: List<Long>, start: Int, name: String, sight: Scene?, back: () -> Unit) { val p = LocalPalette.current; val pager = rememberPagerState(start.coerceIn(0, (ids.size - 1).coerceAtLeast(0))) { ids.size }; val id = ids.getOrNull(pager.currentPage) ?: return; val at = f.at(id); val own = sight ?: at?.sight?.let { k -> v.all.firstOrNull { it.key == k } }; var moving by remember(id) { mutableStateOf(false) }
    val others by produceState<List<Scene>?>(null, id, moving) { value = if (moving) f.others(v.all, id) else null }; val time = at?.let { it.day to it.minute } ?: f.photos[id]?.at?.let { Math.floorDiv(it, 1440L) to Math.floorMod(it, 1440L).toInt() }; val tour = time?.let { (d, _) -> v.trips.firstOrNull { d in it } }
    val scope = rememberCoroutineScope(); val placed by produceState(false, id, moving) { value = moving && f.placed(id) }
    fun moved(to: Scene?) { val undo = f.move(v, id, to?.key); s.notice = Notice(if (to == null) "${own?.name}에서 뺐어요" else "${to.name}에 옮겼어요", undo = undo); back() }
    Top(name.ifEmpty { own?.name ?: "사진" }, back) { T("${pager.currentPage + 1}/${ids.size}", 14.sp, color = p.mut, lines = 1) }; Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(18.dp)).background(p.s2), key = { ids[it] }) { i -> val y = f.photos[ids[i]]; val b by produceState<ImageBitmap?>(null, ids[i]) { value = y?.let { f.shelf.full(it, 1600) }?.asImageBitmap() }
            b?.let { Image(it, "${own?.name ?: name} 사진 ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        if (time != null) T(listOfNotNull("${full(LocalDate.ofEpochDay(time.first))} ${clock(time.second)}", own?.name?.takeIf { it != name && name.isNotEmpty() }).joinToString(" · "), 15.sp, Modifier.padding(top = 10.dp), p.mut, lines = 1)
        if (at != null && own != null || tour != null) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { if (at != null && own != null) Big("이 명소가 아니에요", null, moving) { moving = !moving }; if (tour != null) { val on = f.covers[tour.id] == id; Big(if (on) "표지에서 내리기" else "여행 표지로 쓰기", null, on) { f.cover(tour.id, if (on) null else id) } } }
        InGallery(f.photos[id]) { m, go -> Row(m.padding(top = 8.dp)) { Big("갤러리에서 보기", Glyph.PICTURE, false, onClick = go) } }
        if (moving && own != null) { others?.forEach { o -> Next("${o.name}에 옮기기") { moved(o) } }; Next("${own.name}에서 빼기", Glyph.CLOSE) { moved(null) }
            if (placed) Next("이 근처는 명소가 아니에요", Glyph.CLOSE) { scope.launch { f.notHere(v, id)?.let { (n, undo) -> s.notice = Notice("이 근처 사진 ${n}장을 뺐어요. 앞으로도 찾지 않아요", undo = undo); back() } } } } } }

internal fun tripSpan(t: Trip): String { val a = LocalDate.ofEpochDay(t.day); val b = LocalDate.ofEpochDay(t.lastDay); return "${a.year}년 ${dateText(a)}" + if (a == b) "" else if (a.year != b.year) " – ${b.year}년 ${dateText(b)}" else if (a.month == b.month) " – ${b.dayOfMonth}일" else " – ${dateText(b)}" }
/** 여행의 표지로 쓸 명소 */
@Composable
internal fun coverSight(v: Sights, t: Trip): Scene? = v.find(t.cover) ?: v.went.firstOrNull { (_, l) -> l.any { it.day in t } }?.first
        // 아직 안 간 여행은 계획판의 첫 명소, 그것도 없으면 그 시·도의 첫 명소
        ?: kr.itda.ui.ieum.LocalIeum.current?.all?.firstOrNull { it.id == kr.itda.ui.ieum.TRIP + t.id }?.pans?.firstOrNull()?.spots?.entries?.filter { it.key.startsWith("sight:") }?.minWithOrNull(compareBy({ it.value.x }, { it.value.y }))?.let { m -> v.all.firstOrNull { "sight:" + it.key == m.key.substringBefore("#") } } ?: v.all.firstOrNull { it.within(t.region) }
/** 여행의 표지. 고른 사진이 이 기기에 없으면 명소의 그림이다 */
@Composable
internal fun Cover(v: Sights, f: Finder?, t: Trip, modifier: Modifier) { val y = f?.covers?.get(t.id)?.let { f.photos[it] }; val b by produceState<ImageBitmap?>(null, y?.id) { value = y?.let { f.shelf.full(it, 1200) }?.asImageBitmap() }; val x = coverSight(v, t)
    b?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) } ?: if (x != null) SightFace(x, modifier) else Box(modifier.background(LocalPalette.current.calB)) }

/** 갤러리에 원본이 있는 사진에만 `갤러리에서 보기`를 보인다 */
@Composable
internal fun InGallery(x: ShelfPhoto?, show: @Composable (Modifier, () -> Unit) -> Unit) { if (x == null || x.id == 0L) return; val c = androidx.compose.ui.platform.LocalContext.current; show(Modifier) { if (!kr.ocrnote.ui.photo.openGallery(c, x.uri)) android.widget.Toast.makeText(c, "갤러리를 열지 못했어요", android.widget.Toast.LENGTH_SHORT).show() } }
/** 앱에 베껴 넣은 사진. 온 곳을 알고 원본이 아직 있을 때만 갤러리로 간다. 이 기기에서 넣은 사진만 그렇다 */
@Composable
fun CopyInGallery(note: String, show: @Composable (() -> Unit) -> Unit) { val c = androidx.compose.ui.platform.LocalContext.current; val id by produceState<Long?>(null, note) { value = kr.ocrnote.ui.photo.galleryId(c, kr.ocrnote.ui.photo.PhotoOrigins(c).of(note)) }; id?.let { x -> show { kr.ocrnote.ui.photo.openGallery(c, x) } } }
