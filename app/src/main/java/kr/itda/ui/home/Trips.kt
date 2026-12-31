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
import kr.itda.core.stops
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

/** 크게 보는 사진들과 그 명소 */
internal class Shown(val ids: List<Long>, val at: Int, val sight: Scene)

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
internal fun ColumnScope.FindPhotos(s: CalState, v: Sights, f: Finder, back: () -> Unit, filled: (Finder.Filled) -> Unit) { val p = LocalPalette.current; val activity = LocalActivity.current
    var step by remember { mutableStateOf(0) }; var blocked by remember { mutableStateOf(false) }; var flips by remember { mutableStateOf<Set<String>>(emptySet()) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (f.allowed) step = 1 else blocked = activity != null && PLACE_PERMISSIONS.none { activity.shouldShowRequestPermissionRationale(it) } }
    LaunchedEffect(step) { if (step == 1) f.search(v.all) { step = 2 } }
    when (step) {
        0 -> if (f.began) FindAgain(s, v, f, blocked, back, { flips = emptySet(); step = 1 }) { if (f.allowed) step = 1 else ask.launch(PLACE_PERMISSIONS) } else { Top("사진에서 찾기", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 20.dp)) {
            T("사진에 적힌 위치를 우리 앱의 명소와 견줘서 다녀온 곳을 찾아요.", 16.sp); listOf("위치는 휴대폰 안에서만 읽고 보내지 않아요", "사진을 옮기거나 베끼지 않아요", "맞다고 한 곳만 풍경첩에 적어요").forEach { Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { Icon(Glyph.OK, 20.dp, p.cal); T(it, 15.sp) } }
            Spacer(Modifier.height(14.dp)); if (blocked) { Help("사진 보기가 막혀 있어요. 휴대폰 설정의 권한에서 사진을 허용해 주세요."); Wide("설정 열기", Glyph.GEAR, true, solid = true) { runCatching { activity?.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))) }; back() } }
            else Wide("찾기 시작", Glyph.FIND, true, solid = true) { if (f.allowed) step = 1 else ask.launch(PLACE_PERMISSIONS) } } }
        1 -> { Top("사진에서 찾기", back); val (n, all) = f.busy ?: (0 to 0); Column(Modifier.fillMaxWidth().padding(vertical = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T("%,d장".format(all), 38.sp, weight = FontWeight.Bold, lines = 1); T(if (all == 0) "사진첩을 여는 중" else "가운데 %,d장을 보았어요".format(n), 15.sp, Modifier.padding(top = 2.dp), p.mut)
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp).height(9.dp).clip(CircleShape).background(p.calB)) { if (all > 0 && n > 0) Box(Modifier.fillMaxWidth(n / all.toFloat()).fillMaxHeight().clip(CircleShape).background(p.cal)) }
            T("처음 한 번만 오래 걸려요. 그만두어도 본 곳부터 이어서 찾아요.", 14.sp, color = p.mut); T("명소의 자리 © OpenStreetMap 기여자", 12.sp, Modifier.padding(top = 10.dp), p.mut) } }
        else -> { val l = remember(f.seen, f.picked, v.went, v.all) { f.guess(v) }; val on = l.filter { f.first(it) != (it.sight in flips) }.mapTo(HashSet()) { it.sight }; val by = v.all.associateBy { it.key }; val asked = remember(f.seen, f.picked, v.went, v.all, f.photos) { f.asks(v) }
            Top(if (l.isEmpty()) "새로 찾은 곳이 없어요" else "다녀오신 것 같아요", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                if (l.isEmpty()) Help("위치가 적힌 사진과 그 앞뒤에 찍은 사진에서 찾아요. 카카오톡으로 받은 사진은 위치가 지워진 때가 많아요. 그런 사진은 명소를 열어 직접 넣어 주세요. 카메라 설정의 위치 태그도 확인해 보세요.") else Help("맞는 곳만 남겨 주세요. 잠깐 지나친 곳은 꺼 두었어요.")
                WrongCard(s, v, f)
                if (f.access == Access.SOME) Row(verticalAlignment = Alignment.CenterVertically) { T("허용한 사진만 보았어요", 14.sp, Modifier.weight(1f), p.mut); Act("더 고르기") { step = 0; ask.launch(PLACE_PERMISSIONS) } }
                asked.forEach { (pair, l) -> val a = by[pair.first()]; val b = by[pair.last()]; if (a != null && b != null) Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(p.slip).padding(14.dp, 11.dp)) {
                    T("여기는 어디였나요?", 15.5.sp, weight = FontWeight.Bold); T("사진 ${l.size}장 · 두 곳이 ${far(a, b)} 떨어져 있어요", 13.5.sp, Modifier.padding(bottom = 8.dp), p.slipMut); Puzzle(f, l); Spacer(Modifier.height(4.dp)); Chips(listOf(a.key to a.name, b.key to b.name), f.picked[pair] ?: "") { f.picked = f.picked + (pair to it) } } }
                l.forEach { g -> by[g.sight]?.let { x -> androidx.compose.runtime.key(g.sight) { val yes = g.sight in on
                    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).tap { flips = if (g.sight in flips) flips - g.sight else flips + g.sight }.semantics(mergeDescendants = true) { selected = yes }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        SightFace(x, Modifier.size(78.dp, 54.dp).clip(RoundedCornerShape(12.dp)), !yes); Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T(said(g), 13.5.sp, color = p.mut, lines = 1); T(x.area, 13.sp, color = p.mut, lines = 1) }
                        Box(Modifier.size(26.dp).border(1.8.dp, if (yes) p.cal else p.mut, RoundedCornerShape(8.dp)).background(if (yes) p.cal else Color.Transparent, RoundedCornerShape(8.dp)), Alignment.Center) { if (yes) Icon(Glyph.OK, 16.dp, p.bg, 2.4f) } } } } } }
            if (l.isNotEmpty()) Box(Modifier.padding(bottom = 14.dp)) { Wide(if (on.isEmpty()) "모두 아니에요" else "${on.size}곳 채우기", Glyph.OK, true, solid = true) { val g = f.fill(v, l, on); s.notice = if (g.sights.isEmpty()) null else Notice("${g.sights.size}곳을 채웠어요" + when (g.trips.size) { 0 -> ""; 1 -> ". ${g.trips[0].name}도 찾았어요"; else -> ". 여행 ${g.trips.size}개도 찾았어요" }, undo = g.undo); if (g.sights.isEmpty()) back() else filled(g) } } } }
}
/** 찾은 기록을 비우면 사라지는 것과 남는 것 */
internal const val CLEARS = "사진에서 찾아 적은 날과 여행이 사라져요. 손으로 적은 날, 가고 싶은 곳, 내 명소는 남아요. 갤러리의 사진은 그대로예요. 동기화를 켰으면 다른 기기의 풍경첩에서도 비워져요."
private fun said(g: Guess) = when { g.often -> "자주 가는 곳 같아요 · ${g.visits.size}번"; g.brief -> "잠깐 지나친 것 같아요 · 사진 ${g.photos}장"; else -> "${g.visits.size}번 다녀옴 · 사진 ${g.photos}장" }

private fun full(d: LocalDate) = "${d.year}년 ${dateText(d)} ${nameOf(d)}"
/** 명소에 다녀온 날마다의 사진 */
@Composable
internal fun Visits(s: CalState, v: Sights, f: Finder, x: Scene, l: List<Visit>, big: (List<Long>, Int) -> Unit, tour: (String) -> Unit) { val p = LocalPalette.current; var more by remember(x.key) { mutableStateOf(false) }; val all = l.asReversed()
    (if (more) all else all.take(6)).forEach { y -> androidx.compose.runtime.key(y.day) { Row(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) { T(full(y.date), 16.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); IconTap(Glyph.CLOSE, "${dateText(y.date)} 빼기", size = 16.dp, box = 44.dp, color = p.mut) { val undo = v.drop(x.key, y.day); f.refuse(x.key, y.day); s.notice = Notice("${dateText(y.date)}을 뺐어요", undo = undo) } }
        Thumbs(f, f.of(x.key, y.day), y.count, x.name) { i -> big(f.of(x.key, y.day).map { it.id }, i) }
        v.trips.firstOrNull { y.day in it }?.let { t -> Next(t.name) { tour(t.id) } } } }
    if (!more && all.size > 6) Next("앞서 다녀온 ${all.size - 6}번 더 보기", Glyph.DOWN) { more = true } }

@Composable
private fun thumb(f: Finder, x: ShelfPhoto) = produceState<ImageBitmap?>(null, x.id) { value = f.shelf.thumb(x)?.asImageBitmap() }
/** 하루의 사진. 처음에는 한 줄이고 마지막 것을 누르면 모두 편다 */
@Composable
private fun Thumbs(f: Finder, l: List<ShelfPhoto>, count: Int, name: String, open: (Int) -> Unit) { val p = LocalPalette.current; var all by remember { mutableStateOf(false) }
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

/** 사진 크게 보기. 옆으로 넘긴다 */
@Composable
internal fun ColumnScope.PhotoBig(s: CalState, v: Sights, f: Finder, x: Shown, trip: Trip?, back: () -> Unit) { val p = LocalPalette.current; val pager = rememberPagerState(x.at.coerceIn(0, (x.ids.size - 1).coerceAtLeast(0))) { x.ids.size }; val id = x.ids.getOrNull(pager.currentPage) ?: return; val at = f.at(id); var moving by remember(id) { mutableStateOf(false) }
    val others by produceState<List<Scene>?>(null, id, moving) { value = if (moving) f.others(v.all, id) else null }; val tour = trip ?: at?.let { a -> v.trips.firstOrNull { a.day in it } }
    val scope = rememberCoroutineScope(); val placed by produceState(false, id, moving) { value = moving && f.placed(id) }
    fun moved(to: Scene?) { val undo = f.move(v, id, to?.key); s.notice = Notice(if (to == null) "${x.sight.name}에서 뺐어요" else "${to.name}에 옮겼어요", undo = undo); back() }
    Top(x.sight.name, back) { T("${pager.currentPage + 1}/${x.ids.size}", 14.sp, color = p.mut, lines = 1) }; Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(18.dp)).background(p.s2), key = { x.ids[it] }) { i -> val y = f.photos[x.ids[i]]; val b by produceState<ImageBitmap?>(null, x.ids[i]) { value = y?.let { f.shelf.full(it, 1600) }?.asImageBitmap() }
            b?.let { Image(it, "${x.sight.name} 사진 ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        if (at != null) T("${full(LocalDate.ofEpochDay(at.day))} ${clock(at.minute)}", 15.sp, Modifier.padding(top = 10.dp), p.mut, lines = 1)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { Big("이 명소가 아니에요", null, moving) { moving = !moving }; if (tour != null) { val on = f.covers[tour.id] == id; Big(if (on) "표지에서 내리기" else "여행 표지로 쓰기", null, on) { f.cover(tour.id, if (on) null else id) } } }
        InGallery(f.photos[id]) { m, go -> Row(m.padding(top = 8.dp)) { Big("갤러리에서 보기", Glyph.PICTURE, false, onClick = go) } }
        if (moving) { others?.forEach { o -> Next("${o.name}에 옮기기") { moved(o) } }; Next("${x.sight.name}에서 빼기", Glyph.CLOSE) { moved(null) }
            if (placed) Next("이 근처는 명소가 아니에요", Glyph.CLOSE) { scope.launch { f.notHere(v, id)?.let { (n, undo) -> s.notice = Notice("이 근처 사진 ${n}장을 뺐어요. 앞으로도 찾지 않아요", undo = undo); back() } } } } } }

private fun span(t: Trip): String { val a = LocalDate.ofEpochDay(t.day); val b = LocalDate.ofEpochDay(t.lastDay); return "${a.year}년 ${dateText(a)}" + if (a == b) "" else if (a.year != b.year) " – ${b.year}년 ${dateText(b)}" else if (a.month == b.month) " – ${b.dayOfMonth}일" else " – ${dateText(b)}" }
/** 여행의 표지. 고른 사진이 이 기기에 없으면 명소의 그림이다 */
@Composable
private fun Cover(v: Sights, f: Finder?, t: Trip, modifier: Modifier) { val y = f?.covers?.get(t.id)?.let { f.photos[it] }; val b by produceState<ImageBitmap?>(null, y?.id) { value = y?.let { f.shelf.full(it, 1200) }?.asImageBitmap() }; val x = v.all.firstOrNull { it.key == t.cover } ?: v.went.firstOrNull { (_, l) -> l.any { it.day in t } }?.first
    b?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) } ?: if (x != null) SightFace(x, modifier) else Box(modifier.background(LocalPalette.current.calB)) }

/** 여행 목록 */
@Composable
internal fun ColumnScope.TripBook(s: CalState, v: Sights, f: Finder?, back: (() -> Unit)?, head: @Composable () -> Unit, open: (String) -> Unit) { val p = LocalPalette.current; Top("풍경첩", back)
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) { head()
        if (v.trips.isEmpty()) T("아직 없어요. 사진에서 찾기로 다녀온 곳을 채우면, 이어서 다녀온 날을 여행으로 묶어 드려요.", 15.sp, Modifier.padding(vertical = 20.dp), p.mut)
        BoxWithConstraints(Modifier.fillMaxWidth()) { val n = (maxWidth / 330.dp).toInt().coerceIn(1, 3); Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { v.trips.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { t -> val l = v.went.map { (x, d) -> x to d.filter { it.day in t } }.filter { it.second.isNotEmpty() }; val c = l.sumOf { (_, d) -> d.sumOf(Visit::count) }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(20.dp)).tap("여행 열기") { open(t.id) }.semantics(mergeDescendants = true) {}) { Cover(v, f, t, Modifier.fillMaxWidth().aspectRatio(2.1f)); Column(Modifier.padding(14.dp, 11.dp)) { T(t.name, 18.sp, weight = FontWeight.Bold, lines = 1); T(span(t), 14.sp, color = p.mut, lines = 1); T("명소 ${l.size}곳" + if (c > 0) " · 사진 ${c}장" else "", 14.sp, color = p.mut, lines = 1) } } }
            repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } } } }

/** 여행 하나를 날짜별로. 일정과 메모, 노트는 달력의 그날 것이라 어느 쪽에서 고쳐도 같다 */
@Composable
internal fun ColumnScope.TripOne(s: CalState, v: Sights, f: Finder?, t: Trip, back: () -> Unit, sight: (String) -> Unit, big: (List<Long>, Int, Scene) -> Unit) { val p = LocalPalette.current; var more by remember(t.id) { mutableStateOf(false) }; var name by remember(t.id) { mutableStateOf<String?>(null) }; val here = Sheet.Album(trip = t.id); val books = kr.itda.ui.cal.LocalBooks.current
    Top(t.name, back) { IconTap(Glyph.MORE, "여행 더 보기", size = 20.dp, box = 44.dp) { more = !more; name = null } }; Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        if (more) { val n = name; if (n == null) { Next("이름 바꾸기", Glyph.PEN) { name = t.name }; Next("여행 지우기", Glyph.TRASH) { v.setTrips(emptyList(), listOf(t.id)); s.notice = Notice("${t.name}을 지웠어요. 가본 곳과 사진은 그대로예요", undo = { v.set(t) }); back() } }
            else { Find(n, "여행 이름", slim = true) { name = it.take(30) }; Wide("이름 바꾸기", Glyph.OK, true, Modifier.padding(bottom = 10.dp), true) { if (n.isNotBlank()) { v.set(t.copy(name = n.trim())); more = false; name = null } } } }
        T(span(t), 15.sp, Modifier.padding(bottom = 10.dp), p.mut, lines = 1); Cover(v, f, t, Modifier.fillMaxWidth().aspectRatio(2.2f).clip(RoundedCornerShape(20.dp))); Spacer(Modifier.height(16.dp))
        for (day in t.day..t.lastDay) androidx.compose.runtime.key(day) { val d = LocalDate.ofEpochDay(day); val line = p.twig; val last = day == t.lastDay
            Column(Modifier.fillMaxWidth().drawBehind { val x = 8.dp.toPx(); val y = 13.dp.toPx(); if (!last) drawLine(line, Offset(x, y), Offset(x, size.height + y), 2.dp.toPx()); drawCircle(p.cal, 6.dp.toPx(), Offset(x, y)) }.padding(start = 28.dp, bottom = 16.dp)) {
                Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(7.dp), Alignment.Bottom) { T("${dateText(d)} ${nameOf(d)}", 17.sp, weight = FontWeight.Bold, lines = 1); T("${day - t.day + 1}일째", 14.sp, color = p.mut, lines = 1) }
                s.on(d).filter { !it.holiday }.forEach { e -> Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 46.dp).clip(RoundedCornerShape(13.dp)).background(p.calB).tap { s.visit(Sheet.Card(e.id), here) }.semantics(mergeDescendants = true) {}.padding(13.dp, 9.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Box(Modifier.size(4.dp, 22.dp).clip(CircleShape).background(p.cal)); T(e.name, 15.sp, Modifier.weight(1f), lines = 2); if (!e.allDay) T(clock(e.start), 14.sp, color = p.mut, lines = 1) } }
                stops(v.went, day).forEach { (x, y) -> Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(18.dp)).padding(9.dp)) {
                    Row(Modifier.fillMaxWidth().tap("명소 열기") { sight(x.key) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { SightFace(x, Modifier.size(82.dp, 54.dp).clip(RoundedCornerShape(11.dp))); Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); val say = listOfNotNull(y.from?.let(::clock), if (y.count > 0) "사진 ${y.count}장" else null).joinToString(" · "); if (say.isNotEmpty()) T(say, 13.5.sp, color = p.mut, lines = 1) } }
                    if (f != null && y.count > 0) Box(Modifier.padding(top = 9.dp)) { Thumbs(f, f.of(x.key, day), y.count, x.name) { i -> big(f.of(x.key, day).map { it.id }, i, x) } } } }
                s.ties(Target(day = d)).forEach { m -> if (m is Memo) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(p.slip).tap { s.visit(Sheet.MemoEdit(m.id), here) }.padding(14.dp, 9.dp), Alignment.CenterStart) { HandText(MemoText.preview(m.text), 20.sp, lines = 6) }
                    else Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 54.dp).tap { m as Tie; val memo = m.memoId; if (memo != null) s.visit(Sheet.MemoEdit(memo), here) else if (m.photo) s.visit(Sheet.Photo(m), here) else books?.open?.invoke(m) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { TieCard(m, Modifier.size(62.dp, 46.dp)); T(tiedTitle(m), 15.sp, Modifier.weight(1f), lines = 1) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Big("+ 메모", null, false) { s.memoOnDay(d, here) }; Big("+ 노트나 사진", null, false) { s.visit(Sheet.Attach(Target(day = d)), here) } } } }
    } }

/** 갤러리에 원본이 있는 사진에만 `갤러리에서 보기`를 보인다 */
@Composable
internal fun InGallery(x: ShelfPhoto?, show: @Composable (Modifier, () -> Unit) -> Unit) { if (x == null || x.id == 0L) return; val c = androidx.compose.ui.platform.LocalContext.current; show(Modifier) { if (!kr.ocrnote.ui.photo.openGallery(c, x.uri)) android.widget.Toast.makeText(c, "갤러리를 열지 못했어요", android.widget.Toast.LENGTH_SHORT).show() } }
/** 앱에 베껴 넣은 사진. 온 곳을 알고 원본이 아직 있을 때만 갤러리로 간다. 이 기기에서 넣은 사진만 그렇다 */
@Composable
fun CopyInGallery(note: String, show: @Composable (() -> Unit) -> Unit) { val c = androidx.compose.ui.platform.LocalContext.current; val id by produceState<Long?>(null, note) { value = kr.ocrnote.ui.photo.galleryId(c, kr.ocrnote.ui.photo.PhotoOrigins(c).of(note)) }; id?.let { x -> show { kr.ocrnote.ui.photo.openGallery(c, x) } } }
