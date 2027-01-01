package kr.itda.ui.ieum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.UUID
import kr.itda.core.Ago
import kr.itda.core.Hint
import kr.itda.core.Kind
import kr.itda.core.Outing
import kr.itda.core.Season
import kr.itda.core.Thing
import kr.itda.core.Trip
import kr.itda.core.Where
import kr.itda.core.narrow
import kr.itda.core.outings
import kr.itda.core.soon
import kr.itda.core.where
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.DayPick
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.PickRow
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.TimeWheel
import kr.itda.ui.cal.Wide
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.home.Album
import kr.itda.ui.home.Chips
import kr.itda.ui.home.Cover
import kr.itda.ui.home.Help
import kr.itda.ui.home.InGallery
import kr.itda.ui.home.LocalFinder
import kr.itda.ui.home.LocalSights
import kr.itda.ui.home.Next
import kr.itda.ui.home.SightFace
import kr.itda.ui.home.Thumbs
import kr.itda.ui.home.Title
import kr.itda.ui.home.Top
import kr.itda.ui.home.tripSpan
import kr.itda.ui.tap

private fun whole(d: LocalDate) = "${d.year}년 ${dateText(d)} ${nameOf(d)}"

/** 이음 첫 화면의 여행 한 줄 */
@Composable
internal fun TripRow(i: IeumState) { val v = i.sights ?: return; val p = LocalPalette.current; val today = i.s.today.toEpochDay(); val next = v.trips.filter { it.lastDay >= today }.minByOrNull { it.day }; val t = next ?: v.trips.firstOrNull()
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 72.dp).clip(RoundedCornerShape(20.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(20.dp)).tap("여행 열기") { i.going = true }.semantics(mergeDescendants = true) {}.padding(10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        if (t != null) Cover(v, i.finder, t, Modifier.size(92.dp, 56.dp).clip(RoundedCornerShape(13.dp))) else Box(Modifier.size(56.dp).clip(RoundedCornerShape(15.dp)).background(p.tabsB[4]), Alignment.Center) { Icon(Glyph.PIN, 26.dp, p.tabs[4]) }
        Column(Modifier.weight(1f)) { T("여행", 17.sp, weight = FontWeight.Bold, lines = 1); T(if (next != null) "${next.name} · ${kr.itda.core.left(next, today)}" else if (t != null) "다녀온 여행 ${v.trips.size} · 풍경첩" else "여행판과 풍경첩", 14.sp, color = p.mut, lines = 1) }; Icon(Glyph.RIGHT, 18.dp, p.mut) } }

/** 이음의 여행: 여행판 목록과 풍경첩 */
@Composable
internal fun TripsScreen(i: IeumState, wide: Boolean) { val s = i.s; val v = i.sights; val f = i.finder; LaunchedEffect(f, v?.ready) { if (v != null && v.ready) f?.peek(v.all) }; var digging by remember { mutableStateOf(false) }
    val head: @Composable () -> Unit = { Segments(listOf(false to "여행판", true to "풍경첩"), i.album, Modifier.fillMaxWidth().padding(bottom = 12.dp), true) { i.album = it } }
    BackHandler { if (digging && !i.album) digging = false else i.going = false }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) { Column(Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(horizontal = if (wide) 24.dp else 16.dp)) {
        if (v == null) return@Column
        if (i.album) Album(s, Sheet.Album(), true, head)
        else if (digging) { Top("눌러서 좁히기", { digging = false }); Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 90.dp)) { Dig(i, null) } }
        else { Top("여행", { i.going = false }); Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 90.dp)) { head(); Trips(i) { digging = true } } } } } }

@Composable
private fun Trips(i: IeumState, dig: () -> Unit) { val v = i.sights ?: return; val p = LocalPalette.current; val today = i.s.today.toEpochDay(); val (next, past) = v.trips.partition { it.lastDay >= today }; val went = v.went
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Go(Glyph.ADD, "새 여행 계획", Modifier.weight(1f)) { i.s.sheet = Sheet.TripEdit() }; Quiet("눌러서 좁히기", Modifier.weight(1f), Glyph.FIND, true, dig) }
    @Composable fun grid(l: List<Trip>) = BoxWithConstraints(Modifier.fillMaxWidth()) { val n = (maxWidth / 330.dp).toInt().coerceIn(1, 3); Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { t -> val k = went.map { (x, d) -> x to d.filter { it.day in t } }.filter { it.second.isNotEmpty() }; val c = k.sumOf { (_, d) -> d.sumOf { it.count } }; val plan = i.all.firstOrNull { it.id == TRIP + t.id }?.pans?.firstOrNull()?.spots?.keys?.count { it.startsWith("sight:") } ?: 0
        Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(20.dp)).tap("여행 열기") { i.openTrip(t) }.semantics(mergeDescendants = true) {}) { Cover(v, i.finder, t, Modifier.fillMaxWidth().aspectRatio(2.1f)); Column(Modifier.padding(14.dp, 11.dp)) { T(t.name, 18.sp, weight = FontWeight.Bold, lines = 1); T(tripSpan(t), 14.sp, color = p.mut, lines = 1); T(listOfNotNull(kr.itda.core.left(t, today), if (k.isNotEmpty()) "명소 ${k.size}곳" else if (plan > 0) "갈 곳 ${plan}곳" else null, if (c > 0) "사진 ${c}장" else null).joinToString(" · ").ifEmpty { "비어 있어요" }, 14.sp, color = if (t.lastDay >= today) p.tabs[4] else p.mut, lines = 1) } } }
        repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
    if (next.isNotEmpty()) { T("다가오는 여행", 17.sp, Modifier.padding(top = 18.dp, bottom = 9.dp), weight = FontWeight.Bold); grid(next.sortedBy { it.day }) }
    if (past.isNotEmpty()) { T("다녀온 여행", 17.sp, Modifier.padding(top = 18.dp, bottom = 9.dp), weight = FontWeight.Bold); grid(past) }
    if (v.trips.isEmpty()) T("아직 여행이 없어요. 새 여행 계획을 만들거나, 풍경첩의 사진에서 찾기로 다녀온 여행을 찾아보세요.", 15.sp, Modifier.padding(vertical = 20.dp), p.mut) }

/** 눌러서 좁히기. 기억나는 것만 누르면 그런 날이 모인다. [put]이 있으면 그날 들른 곳을 판에 놓는다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Dig(i: IeumState, put: ((Outing) -> Unit)?) { val p = LocalPalette.current; val s = i.s; val v = i.sights ?: return; val f = i.finder; var h by remember { mutableStateOf(Hint()) }; var at by remember { mutableStateOf<Long?>(null) }; var big by remember { mutableStateOf<Pair<List<Long>, Int>?>(null) }; var most by remember(h) { mutableStateOf(20) }
    LaunchedEffect(f, v.ready) { if (v.ready) f?.peek(v.all) }
    val all = remember(v.went, f?.photos) { outings(v.went, f?.shots().orEmpty()) }
    val kinds: (LocalDate) -> Set<Kind> = { d -> buildSet { val w = s.work(d); if (w != null) add(if (w.works) Kind.WORK else Kind.OFF); if (s.on(d).any { !it.holiday }) add(Kind.PLAN) } }
    val l = remember(all, h, s.events) { narrow(all, h, s.today, { f?.far(it) ?: true }, kinds) }; val one = l.indexOfFirst { it.day == at }
    fun photos(o: Outing) = f?.on(o.day).orEmpty()
    BackHandler(big != null || one >= 0) { if (big != null) big = null else at = null }
    val b = big; if (b != null && f != null) { Pages(f, b.first, b.second) { big = null }; return }
    if (one >= 0) { val o = l[one]; val pics = remember(o.day, f?.photos) { photos(o) }; val t = v.trips.firstOrNull { o.day in it }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Quiet("앞 날", g = Glyph.LEFT) { l.getOrNull(one + 1)?.let { at = it.day } }; Box(Modifier.weight(1f), Alignment.Center) { Quiet("목록으로") { at = null } }; Quiet("뒤 날", g = Glyph.RIGHT) { l.getOrNull(one - 1)?.let { at = it.day } } }
        T(whole(o.date), 22.sp, Modifier.padding(top = 6.dp), weight = FontWeight.Bold); T(listOfNotNull(o.where().ifEmpty { null }, "사진 ${o.count}장", s.work(o.date)?.label?.takeIf { it.isNotBlank() }).joinToString(" · "), 15.sp, Modifier.padding(bottom = 10.dp), p.mut)
        if (put != null && o.places.isNotEmpty()) Go(Glyph.ADD, "이날 들른 ${o.places.size}곳 놓기", Modifier.padding(bottom = 10.dp)) { put(o) }
        o.places.forEach { x -> Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).tap("명소 열기") { s.sheet = Sheet.Album(open = x.key) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { SightFace(x, Modifier.size(78.dp, 50.dp).clip(RoundedCornerShape(11.dp))); Column(Modifier.weight(1f)) { T(x.name, 16.sp, weight = FontWeight.SemiBold, lines = 1); v.visits(x.key).firstOrNull { it.day == o.day }?.from?.let { T("${kr.itda.core.clock(it)} 도착", 13.5.sp, color = p.mut, lines = 1) } } } }
        s.on(o.date).filter { !it.holiday }.forEach { e -> T(e.name, 15.sp, Modifier.padding(vertical = 3.dp), p.cal, lines = 1) }
        if (f != null) Box(Modifier.padding(top = 8.dp)) { Thumbs(f, pics, o.count, whole(o.date)) { n -> big = pics.map { it.id } to n } }
        if (t != null) Next(t.name, Glyph.PIN) { i.openTrip(t) }; return }
    @Composable fun <X> ask(q: String, opts: List<Pair<X, String>>, now: X?, set: (X?) -> Unit) { T(q, 16.sp, Modifier.padding(top = 12.dp, bottom = 7.dp), weight = FontWeight.Bold); FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { opts.forEach { (x, n) -> Pill(n, x == now) { set(if (x == now) null else x) } }; Pill("모름", now == null) { set(null) } } }
    ask("언제쯤?", Season.entries.map { it to it.label }, h.season) { h = h.copy(season = it) }; ask("몇 년 전?", Ago.entries.map { it to it.label }, h.ago) { h = h.copy(ago = it) }; ask("어디쯤?", Where.entries.map { it to it.label }, h.where) { h = h.copy(where = it) }; ask("어떤 날?", Kind.entries.map { it to it.label }, h.kind) { h = h.copy(kind = it) }
    T(if (l.isEmpty()) "그런 날이 없어요" else "이런 날이 ${l.size}번 있어요", 18.sp, Modifier.padding(top = 20.dp, bottom = 4.dp), weight = FontWeight.Bold); if (all.isEmpty()) T("풍경첩의 사진에서 찾기를 하면 다녀온 날이 여기에 모여요.", 15.sp, color = p.mut) else if (h.any && l.isEmpty()) T("하나를 모름으로 바꿔 보세요.", 15.sp, color = p.mut)
    l.take(most).forEach { o -> androidx.compose.runtime.key(o.day) { val pics = remember(o.day, f?.photos) { photos(o) }
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(18.dp)).tap("이날 보기") { at = o.day }.semantics(mergeDescendants = true) {}.padding(13.dp, 11.dp)) { T(whole(o.date), 16.sp, weight = FontWeight.Bold, lines = 1); T(listOfNotNull(o.where().ifEmpty { null }, o.places.take(3).joinToString(", ") { it.name }.ifEmpty { null }, "사진 ${o.count}장").joinToString(" · "), 14.sp, color = p.mut, lines = 2)
            if (pics.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(5.dp)) { val n = minOf(4, pics.size); List(n) { pics[it * pics.size / n] }.forEach { Shot(f, it.id, Modifier.weight(1f).height(74.dp).clip(RoundedCornerShape(10.dp))) }; repeat(4 - n) { Spacer(Modifier.weight(1f)) } } } } }
    if (l.size > most) Next("${l.size - most}번 더 보기", Glyph.DOWN) { most += 30 } }

/** 하루의 사진 크게 보기 */
@Composable
private fun Pages(f: kr.itda.data.Finder, l: List<Long>, at: Int, back: () -> Unit) { val p = LocalPalette.current; val pager = rememberPagerState(at.coerceIn(l.indices)) { l.size }
    Top("${pager.currentPage + 1}/${l.size}", back); HorizontalPager(pager, Modifier.fillMaxWidth().height(430.dp).clip(RoundedCornerShape(18.dp)).background(p.s2), key = { l[it] }) { i -> val b by produceState<ImageBitmap?>(null, l[i]) { value = f.photos[l[i]]?.let { f.shelf.full(it, 1600) }?.asImageBitmap() }; b?.let { Image(it, "사진 ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
    InGallery(f.photos[l[pager.currentPage]]) { m, go -> Quiet("갤러리에서 보기", m.padding(top = 8.dp), Glyph.PICTURE, true, go) } }

/** 넣기의 명소: 찾아 놓거나, 다녀온 날을 눌러서 좁힌다 */
@Composable
internal fun ColumnScope.SightSource(i: IeumState, wide: Boolean) { val v = i.sights; val p = LocalPalette.current; if (v == null) { Say("명소를 불러오지 못했어요"); return }; var days by remember { mutableStateOf(false) }; var word by remember { mutableStateOf("") }; var most by remember { mutableStateOf(40) }
    Segments(listOf(false to "명소", true to "다녀온 날"), days, Modifier.fillMaxWidth().padding(vertical = 8.dp), true) { days = it }
    if (days) { Dig(i) { o -> if (i.trip != null && i.tour == Tour.PLAN) i.plan(o.places, i.planned().let { l -> l.indices.minByOrNull { l[it].size } ?: 0 }) else i.place(o.places.map { Thing.went(it.key, it.name, o.day) }) }; return }
    val regions = remember(v.all) { v.all.map { it.region }.filter { it.isNotEmpty() }.distinct() }; var now by remember { mutableStateOf(i.trip?.let(i::regionOf) ?: "가고 싶은 곳") }
    Find(word, "명소 찾기") { word = it }; if (word.isBlank()) Chips((listOf("가고 싶은 곳") + regions).map { it to it }, now) { now = it; most = 40 }
    val l = v.all.filter { x -> if (word.isNotBlank()) kr.itda.core.Find.hits(word, x.name) else if (now == "가고 싶은 곳") v[x.key].want else x.region == now }
    if (l.isEmpty()) Say(if (word.isBlank()) "풍경첩에서 가고 싶은 곳을 고르면 여기에 나와요" else "그런 명소가 없어요"); l.take(most).forEach { x -> androidx.compose.runtime.key(x.key) { ThingRow(i, Thing.sight(x.key, x.name), wide) } }
    if (l.size > most) Next("${l.size - most}곳 더 보기", Glyph.DOWN) { most += 60 } }

/** 여행 계획 만들기와 고치기 */
@Composable
fun ColumnScope.TripEditSheet(i: IeumState, x: Sheet.TripEdit) { val s = i.s; val v = i.sights ?: return; val had = x.id?.let { id -> v.trips.firstOrNull { it.id == id } }; val p = LocalPalette.current; var region by remember { mutableStateOf(had?.let(i::regionOf) ?: x.region) }; var name by remember { mutableStateOf(had?.name) }; var from by remember { mutableStateOf(had?.let { LocalDate.ofEpochDay(it.day) } ?: s.today.plusDays(7)) }; var to by remember { mutableStateOf(had?.let { LocalDate.ofEpochDay(it.lastDay) } ?: s.today.plusDays(9)) }; var open by remember { mutableStateOf(0) }; var sure by remember { mutableStateOf(false) }
    val regions = remember(v.all) { v.all.map { it.region }.filter { it.isNotEmpty() }.distinct() }; val auto = region?.let { "$it 여행" } ?: "여행"
    Title(if (had == null) "새 여행 계획" else "여행 고치기"); T("어디로 가나요?", 15.sp, Modifier.padding(bottom = 7.dp), weight = FontWeight.Bold); Chips(regions.map { it to it }, region.orEmpty()) { region = if (region == it) null else it }
    Spacer(Modifier.height(8.dp)); PickRow("떠나는 날", whole(from), open == 1, { open = if (it) 1 else 0 }) { DayPick(s, from) { d -> val n = to.toEpochDay() - from.toEpochDay(); from = d; to = d.plusDays(n.coerceIn(0, 30)) } }
    PickRow("돌아오는 날", whole(to), open == 2, { open = if (it) 2 else 0 }) { DayPick(s, to) { d -> to = d.coerceIn(from, from.plusDays(30)) } }
    T("이름", 15.sp, Modifier.padding(top = 8.dp), weight = FontWeight.Bold); Find(name ?: auto, "여행 이름", slim = true) { name = it.take(30) }
    Wide(if (had == null) "${to.toEpochDay() - from.toEpochDay() + 1}일 여행 만들기" else "저장", Glyph.OK, true, solid = true) { val t = (had ?: Trip(UUID.randomUUID().toString(), auto, 0, 0)).copy(name = name?.trim()?.ifEmpty { null } ?: auto, day = from.toEpochDay(), lastDay = to.toEpochDay(), region = region); v.set(t); s.sheet = null; s.tab = 4; i.openTrip(t, if (had == null) Tour.PLAN else i.tour.takeIf { i.trip != null }) }
    if (had != null) { if (!sure) Next("여행 지우기", Glyph.TRASH) { sure = true } else { Help("여행판에 놓은 것이 함께 사라져요. 가본 곳과 사진, 달력의 일정은 그대로예요."); Wide("여행판까지 지우기", Glyph.TRASH, true) { s.sheet = null; i.erase(had) } } } }

/** 계획한 곳에 갈 시각 */
@Composable
fun ColumnScope.SightTimeSheet(i: IeumState, id: String) { val t = i.now?.things?.get(id) ?: return; val at = t.from.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { it[0] * 60 + it[1] }; var m by remember { mutableStateOf(at ?: 600) }
    Title("${i.title(t)}에 갈 시각"); Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kr.itda.ui.cal.Board).padding(vertical = 8.dp)) { TimeWheel(m, 0..1439, "갈 시각") { m = it } }
    Wide("이 시각으로", Glyph.OK, true, solid = true) { i.timeOf(id, m); i.s.sheet = null }; if (at != null) Next("시각 지우기", Glyph.CLOSE) { i.timeOf(id, null); i.s.sheet = null } }

/** Home의 여행 한 줄: 두 주 안에 떠나거나 여행 중일 때만 나온다 */
@Composable
fun SoonTrip(s: CalState, modifier: Modifier) { val v = LocalSights.current ?: return; val i = LocalIeum.current ?: return; val p = LocalPalette.current; val (t, say) = soon(v.trips, s.today.toEpochDay()) ?: return; val plan = i.all.firstOrNull { it.id == TRIP + t.id }; val n = plan?.pans?.firstOrNull()?.spots?.keys?.count { it.startsWith("sight:") } ?: 0
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp)).background(p.tabsB[4]).tap("여행판 열기") { s.tab = 4; i.openTrip(t) }.semantics(mergeDescendants = true) {}.padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(v, LocalFinder.current, t, Modifier.size(78.dp, 48.dp).clip(RoundedCornerShape(12.dp))); Column(Modifier.weight(1f)) { T("${t.name} $say", 16.sp, color = p.tabs[4], weight = FontWeight.Bold, lines = 1); T(tripSpan(t).substringAfter("년 ") + if (n > 0) " · 갈 곳 ${n}곳" else "", 13.5.sp, color = p.mut, lines = 1) }; Icon(Glyph.RIGHT, 17.dp, p.tabs[4]) } }
