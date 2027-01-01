package kr.itda.ui.ieum

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.launch
import kr.itda.core.Bunch
import kr.itda.core.Outing
import kr.itda.core.Pic
import kr.itda.core.Scene
import kr.itda.core.Thing
import kr.itda.core.Trip
import kr.itda.core.within
import kr.itda.core.Twin
import kr.itda.core.apart
import kr.itda.core.apartness
import kr.itda.core.cameras
import kr.itda.core.clock
import kr.itda.core.facts
import kr.itda.core.josa
import kr.itda.core.left
import kr.itda.core.less
import kr.itda.core.set
import kr.itda.core.sortPics
import kr.itda.core.span
import kr.itda.core.tour
import kr.itda.core.twins
import kr.itda.data.Finder
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.home.SightFace
import kr.itda.ui.home.tripSpan
import kr.itda.ui.tap
import kr.ocrnote.ui.photo.PLACE_PERMISSIONS

internal val Away = Color(0xFFD9622B)

/** 사진 한 장. 이 기기에 없으면 빈 바탕이다 */
@Composable
internal fun Shot(f: Finder?, id: Long, modifier: Modifier, /** 크게 볼 것 */ big: Boolean = false) { val b by produceState<ImageBitmap?>(null, id, big, f?.photos?.get(id)) { val x = f?.photos?.get(id) ?: return@produceState; value = (if (big) f.shelf.full(x, 900) else f.shelf.thumb(x))?.asImageBitmap() }
    b?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) } ?: Box(modifier.background(LocalPalette.current.s2)) }

/** 카드에 보일 사진들: 카메라로 찍은 것이 앞이고 크다 */
internal fun Finder.faces(sight: String, day: Long): List<Long> = of(sight, day).map { it.id }.let { l -> if (l.any { it in big }) l.filter { it in big }.spread(1) + l.filter { it !in big }.spread(2).ifEmpty { l.filter { it in big }.drop(1).spread(2) } else l.spread(3) }.distinct().take(3)
private fun List<Long>.spread(n: Int): List<Long> = if (size <= n) this else List(n) { this[it * size / n] }

/** 판 위의 명소 카드. 계획판에서는 갈 시각과 그림, 추억판에서는 그날의 사진이 나온다 */
@Composable
internal fun SightCard(i: IeumState, t: Thing) { val p = LocalPalette.current; val v = i.sights; val x = v?.all?.firstOrNull { it.key == t.ref }; val went = i.went(t); val memory = t.page != 0; val missed = memory && went == null; val extra = i.extra(t); val f = i.finder
    val pics = if (went != null && f != null) remember(f.seen, f.photos, f.big, t.id) { f.faces(t.ref.orEmpty(), t.page.toLong()) } else emptyList()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(3.dp)) { if (pics.isEmpty()) { if (x != null) SightFace(x, Modifier.fillMaxSize(), missed || !memory && v[x.key].let { !it.been && !it.quiet }) else Box(Modifier.fillMaxSize().background(p.s2), Alignment.Center) { Icon(Glyph.PIN, 26.dp, p.mut) } }
            else { Shot(f, pics[0], Modifier.weight(1.9f).fillMaxHeight(), true); if (pics.size > 1) Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(3.dp)) { pics.drop(1).forEach { Shot(f, it, Modifier.fillMaxWidth().weight(1f)) } } } }
        Column(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp), Arrangement.Center) {
            Row(Modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { if (!memory && t.from.isNotEmpty()) T(t.from, 15.sp, color = p.cal, weight = FontWeight.Bold, lines = 1); T(i.title(t).ifBlank { "명소" }, 16.sp, Modifier.weight(1f, false), if (missed) p.mut else p.ink, FontWeight.Bold, 1) }
            T(if (extra) "계획에 없던 곳 · ${i.sub(t)}" else if (memory) i.sub(t) else x?.area.orEmpty(), 12.5.sp, color = if (extra) Away else p.mut, weight = if (extra) FontWeight.Bold else FontWeight.Normal, lines = 1) } } }

/** 여행판의 머리: 날짜와 세 쪽 */
@Composable
internal fun TripHead(i: IeumState, t: Trip, wide: Boolean) { val p = LocalPalette.current; val say = tripSpan(t) + (left(t, i.s.today.toEpochDay())?.let { " · $it" } ?: i.sights?.went.orEmpty().sumOf { (_, l) -> l.filter { it.day in t }.sumOf { it.count } }.let { if (it > 0) " · 사진 ${it}장" else "" })
    @Composable fun seg(m: Modifier) = Segments(Tour.entries.map { it to it.label }, i.tour, m, true) { i.turnTour(it) }
    if (wide) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { T(say, 15.sp, Modifier.weight(1f), p.mut, lines = 1); seg(Modifier.width(400.dp)) }
    else Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 8.dp)) { T(say, 14.sp, Modifier.padding(bottom = 6.dp), p.mut, lines = 1); seg(Modifier.fillMaxWidth()) } }

@Composable
internal fun Pill(t: String, on: Boolean, c: Color = LocalPalette.current.tabs[4], g: Glyph? = null, tap: () -> Unit) { val p = LocalPalette.current; Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) c else p.s2).tap(onClick = tap).semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (g != null) Icon(g, 15.dp, if (on) Color.White else p.ink); T(t, 14.5.sp, color = if (on) Color.White else p.ink, weight = FontWeight.SemiBold, lines = 1) } }
@Composable
private fun Fact(big: String, t: String) { val p = LocalPalette.current; Column(Modifier.fillMaxWidth().padding(top = 14.dp)) { Box(Modifier.fillMaxWidth().height(2.dp).background(p.s2)); T(big, 22.sp, Modifier.padding(top = 9.dp), weight = FontWeight.Bold); T(t, 15.sp, Modifier.padding(top = 2.dp), p.mut) } }

/** 지난 여행 지도. 들른 차례를 지도에 잇고 그 여행이 알려 주는 것을 적는다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PastPage(i: IeumState, t: Trip, wide: Boolean) { val p = LocalPalette.current; val v = i.sights ?: return; val past = i.pastOf(t); val ahead = t.lastDay >= i.s.today.toEpochDay(); var only by remember(t.id) { mutableStateOf<Int?>(null) }; var over by remember(t.id) { mutableStateOf(false) }; var into by remember(t.id) { mutableStateOf(false) }
    val region = i.regionOf(t); val went = v.went
    if (past == null) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 24.dp else 16.dp).padding(bottom = 90.dp)) { T("${region ?: "이곳"} 여행은 처음이에요", 24.sp, Modifier.padding(vertical = 8.dp), weight = FontWeight.Bold); T("다녀온 여행이 생기면 여기에서 그때 다닌 길을 보며 계획할 수 있어요. 지도에는 가고 싶은 곳을 적어 두었어요.", 16.sp, color = p.mut)
            val want = v.all.filter { it.within(region) && it.lat != null && v[it.key].want }; if (want.isNotEmpty() || i.planned().any { it.isNotEmpty() }) TripMap(TripView(listOf(want), i.planned(), dotted = true).let { if (want.isEmpty()) TripView(i.planned(), dotted = true) else TripView(want.map { x -> listOf(x) }, i.planned()) }, Modifier.padding(top = 14.dp)); Go(null, "계획 짜기", Modifier.padding(top = 16.dp)) { i.turnTour(Tour.PLAN) } }; return }
    val days = remember(went, past) { tour(went, past) }; val l = days.map { d -> d.stops.map { it.first } }; val plan = i.planned(); val count = days.sumOf { it.photos }; val fact = facts(days); val few = region?.let { r -> less(v.all.filter { it.within(r) }, went.mapTo(HashSet()) { it.first.key }) }; val best = days.flatMap { it.stops }.maxByOrNull { it.second.count }
    @Composable fun map() { Column { if (past.id != t.id) { T("지난 ${past.name}", 26.sp, weight = FontWeight.Bold); T(tripSpan(past) + if (count > 0) " · 사진 ${count}장" else "", 15.sp, Modifier.padding(top = 2.dp, bottom = 10.dp), p.mut) }
        TripMap(if (over) TripView(plan, l, dotted = true) else TripView(l, only = only), say = "지난 여행 지도")
        FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(7.dp), Arrangement.spacedBy(7.dp)) { Pill("모두", only == null && !over) { only = null; over = false; into = false }; l.indices.forEach { k -> Pill("${k + 1}일", only == k && !over, tripInk(k)) { only = k; over = false; into = false } }; if (ahead && plan.any { it.isNotEmpty() }) Pill("이번 계획 겹쳐 보기", over) { over = !over; only = null; into = false } }
        T(if (over) "회색 선이 지난번에 다닌 길, 점선이 이번 계획이에요." else "선은 들른 차례예요. 실제로 지나간 길은 아니에요.", 13.5.sp, Modifier.padding(top = 9.dp), p.mut)
        val k = only; if (ahead && k != null && l[k].isNotEmpty()) { if (!into) Quiet("이 날을 계획에 넣기", Modifier.padding(top = 8.dp), Glyph.ADD, true) { into = true } else Column(Modifier.padding(top = 10.dp)) { T("${l[k].joinToString(", ") { it.name }.josa("을", "를")} 며칠째에 넣을까요?", 15.sp, weight = FontWeight.SemiBold); FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(7.dp), Arrangement.spacedBy(7.dp)) { plan.indices.forEach { n -> Pill("${n + 1}일째", false) { i.plan(l[k], n); into = false } } } } } } }
    @Composable fun said() { Column { if (fact != null) Fact("하루 ${fact.pace}곳", (if (past.id == t.id) "이 여행에서 다닌 속도예요." else "지난번에 다닌 속도예요.") + (fact.stay?.let { " 한 곳에 ${span(it)}쯤 머물렀어요. 사진을 찍은 시각으로 짐작했어요." } ?: ""))
            if (few != null) Fact("${few.side}을 덜 갔어요", (if (few.been.isEmpty()) "아직 아무 데도 들르지 않았어요. " else if (few.been.size == 1) "${few.been[0].name} 한 곳만 들렀어요. " else "${few.been.size}곳만 들렀어요. ") + few.left.take(3).joinToString(", ") { it.name }.josa("은", "는") + " 아직이에요.")
            fact?.early?.let { (x, y) -> Fact("${x.name} ${clock(y.from!!)}", (if (y.count > 0) "사진 ${y.count}장. " else "") + "가장 일찍 시작한 날이에요.") }; if (best != null && best.first.key != fact?.early?.first?.key && best.second.count > 3) Fact("${best.first.name} ${best.second.count}장", "사진을 가장 많이 찍은 곳이에요.")
            Spacer(Modifier.height(18.dp)); if (ahead) Go(Glyph.ADD, "이걸 보며 계획 짜기") { i.turnTour(Tour.PLAN) } else { val next = v.trips.firstOrNull { it.day > i.s.today.toEpochDay() && kr.itda.core.wider(i.regionOf(it)) == kr.itda.core.wider(region) }; Go(Glyph.ADD, "이걸 보며 계획 짜기") { if (next != null) i.openTrip(next, Tour.PAST) else i.s.sheet = Sheet.TripEdit(region = region) } } } }
    BoxWithConstraints(Modifier.fillMaxSize()) { val two = maxWidth >= 820.dp; Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 24.dp else 16.dp).padding(bottom = 90.dp)) { if (two) Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) { Box(Modifier.weight(1.9f)) { map() }; Box(Modifier.weight(1f)) { said() } } else { map(); said() } } } }

/** 판 옆(휴대폰은 위)의 여행 정보 */
@Composable
internal fun TripSide(i: IeumState, t: Trip, modifier: Modifier) = Column(modifier) { LaunchedEffect(i.sizes, i.sights?.went, t, i.tour) { i.align() }; if (i.tour == Tour.PLAN) PlanSide(i, t) else MemorySide(i, t) }
/** 접었을 때의 한 줄 */
@Composable
internal fun sideWord(i: IeumState, t: Trip): String = if (i.tour == Tour.PLAN) { val l = i.planned(); val n = l.maxOfOrNull { it.size } ?: 0; if (n == 0) "아직 안 간 곳 ${i.left(t).size}" else "하루 ${n}곳까지 · 아직 안 간 곳 ${i.left(t).size}" } else { val n = i.walked(t).flatten().size; if (n == 0) "여행 사진 모으기" else "${n}곳 다녀옴 · 지도와 보내기" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanSide(i: IeumState, t: Trip) { val p = LocalPalette.current; val plan = i.planned(); val past = i.pastOf(t); val v = i.sights ?: return; val went = v.went; val most = plan.maxOfOrNull { it.size } ?: 0; var all by remember(t.id) { mutableStateOf(false) }; var pick by remember(t.id) { mutableStateOf<Int?>(null) }
    val to = pick ?: plan.indices.minByOrNull { plan[it].size } ?: 0; val l = i.left(t); val say = past?.let { facts(tour(went, it)) }
    if (most > 0) TripMap(TripView(plan, dotted = true), high = 200.dp, say = "계획 지도")
    if (most > 0) Fact("하루 ${most}곳까지", (if (say != null && past.id != t.id) "지난번에는 하루 ${say.pace}곳이었어요. " else "") + if (most > maxOf(3, (say?.pace ?: 0) + 1)) "조금 빡빡할 수 있어요." else "이 정도면 괜찮아요.")
    T(if (past != null && past.id != t.id) "지난번에 안 간 곳" else "아직 안 간 곳", 17.sp, Modifier.padding(top = 16.dp), weight = FontWeight.Bold); T("누르면 ${to + 1}일째에 들어가요", 13.5.sp, Modifier.padding(bottom = 8.dp), p.mut)
    if (plan.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) { plan.indices.forEach { k -> Pill("${k + 1}일", k == to, tripInk(k)) { pick = k } } }
    if (l.isEmpty()) T("모두 넣었어요", 15.sp, color = p.mut) else FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { (if (all) l else l.take(10)).forEach { x -> Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(p.tabsB[4]).tap("${to + 1}일째에 넣기") { pick = to; i.plan(listOf(x), to) }.semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Icon(if (v[x.key].want) Glyph.STAR else Glyph.ADD, 14.dp, p.tabs[4]); T(x.name, 14.5.sp, color = p.tabs[4], weight = FontWeight.SemiBold, lines = 1) } }
        if (!all && l.size > 10) Pill("${l.size - 10}곳 더 보기", false) { all = true } }
    if (i.regionOf(t) == null) Quiet("어디로 가는지 정하기", Modifier.padding(top = 10.dp), soft = true) { i.s.sheet = Sheet.TripEdit(t.id) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemorySide(i: IeumState, t: Trip) { val p = LocalPalette.current; val v = i.sights ?: return; val went = v.went; val days = remember(went, t) { tour(went, t) }; val l = days.map { d -> d.stops.map { it.first } }; val n = l.flatten().distinctBy { it.key }; val plan = i.planned(); val planned = plan.flatten().mapTo(HashSet()) { it.key }; val c = LocalContext.current; val scope = rememberCoroutineScope(); var making by remember { mutableStateOf(false) }
    Fill(i, t)
    if (n.isEmpty()) return; val fresh = n.count { it.key !in planned }
    TripMap(TripView(l, plan), Modifier.padding(top = 10.dp), 200.dp, "다녀온 지도")
    Fact("${n.size}곳" + days.sumOf { it.photos }.let { if (it > 0) " · ${it}장" else "" }, if (planned.isEmpty()) "지도의 선은 들른 차례예요." else if (fresh == 0) "모두 계획대로 다녀왔어요." else "${n.size - fresh}곳은 계획대로, ${fresh}곳은 새로 들렀어요. 회색이 계획이에요.")
    val miss = i.missed(); if (miss.isNotEmpty()) { Fact("못 간 곳", miss.joinToString(", ") { it.name }); val left = miss.filter { !v[it.key].want }; if (left.isNotEmpty()) Quiet("가고 싶은 곳에 넣기", Modifier.padding(top = 8.dp), Glyph.STAR, true) { val was = left.map { v[it.key] }; v.set(was.map { it.copy(want = true) }); i.s.notice = Notice("${left.size}곳을 가고 싶은 곳에 넣었어요") { v.set(was) } } else T("가고 싶은 곳에 들어 있어요", 14.sp, Modifier.padding(top = 4.dp), p.tabs[4]) }
    Go(Glyph.SHARE, if (making) "만드는 중" else "가족에게 한 장으로 보내기", Modifier.fillMaxWidth().padding(top = 18.dp), !making) { making = true; scope.launch { val ok = sendTrip(c, i, t); making = false; if (!ok) i.s.notice = Notice("그림을 만들지 못했어요") } }
    T("지도와 사진이 든 그림 한 장이에요. 보낼 곳은 직접 골라요.", 13.sp, Modifier.padding(top = 6.dp), p.mut) }

/** 여행 사진을 모아 판에 채운다. 물어볼 것이 있으면 한 번에 하나만 묻는다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Fill(i: IeumState, t: Trip) { val p = LocalPalette.current; val v = i.sights ?: return; val f = i.finder; val scope = rememberCoroutineScope(); var turn by remember(t.id) { mutableStateOf(0) }; var go by remember(t.id) { mutableStateOf(false) }; var told by remember(t.id) { mutableStateOf<Map<Long, String>>(emptyMap()) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { turn++ }
    val pics by produceState<List<Pic>?>(null, t, turn, f) { value = if (f != null && f.allowed && t.day <= i.s.today.toEpochDay()) f.pics(v, t) else null }
    val blank = i.walked(t).flatMapIndexed { k, l -> l.map { Thing.went(it.key, it.name, t.day + k).id } }.count { it !in i.now?.pans?.getOrNull(1)?.spots.orEmpty() }
    val l = pics; val cams = l?.let(::cameras).orEmpty(); val open = cams.filter { f?.ahead(t, it) == null }; val sorted = remember(l, f?.clocks, told) { if (l == null || f == null) null else sortPics(l.set(cams.mapNotNull { k -> f.ahead(t, k)?.let { k to it } }.toMap()), cams.toSet(), told) }
    val new = sorted?.seen?.count { f?.at(it.id) == null } ?: 0; val asks = sorted?.asks.orEmpty(); val some = new > 0 || asks.isNotEmpty() || open.isNotEmpty()
    fun fill() { val x = sorted ?: return; val g = f ?: return; val no = told.filterValues { it.isEmpty() }.keys; val undo = g.take(v, x.seen, l.orEmpty().filter { it.cam in cams }.mapTo(HashSet()) { it.id }, l.orEmpty().let { a -> sortPics(a, cams.toSet()).asks.filter { it.id in no }.flatMap { b -> b.pics.map { it.id } } }); val n = i.recall(); go = false; told = emptyMap(); turn++; i.s.notice = Notice("${x.seen.size}장을 판에 채웠어요") { undo(); if (n > 0) i.undo(); turn++ } }
    if (go && open.isEmpty() && asks.isEmpty() && sorted != null) LaunchedEffect(Unit) { fill() }
    @Composable fun card(body: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(p.slip).padding(15.dp, 13.dp)) { body() }
    when {
        t.day > i.s.today.toEpochDay() -> card { T("다녀온 뒤에 채워요", 17.sp, weight = FontWeight.Bold); T("여행을 다녀오면 그날 찍은 사진을 모아서 들른 차례대로 판에 놓아요. 계획과 달라진 것도 보여요.", 14.sp, Modifier.padding(top = 3.dp), p.slipMut) }
        f != null && !f.allowed -> card { T("여행 사진을 모을까요?", 17.sp, weight = FontWeight.Bold); T("그날 찍은 사진을 찾아 판에 놓아요. 사진은 옮기지 않고, 위치는 이 기기 안에서만 읽어요.", 14.sp, Modifier.padding(top = 3.dp, bottom = 10.dp), p.slipMut); Go(Glyph.PICTURE, "사진 보기 허용") { ask.launch(PLACE_PERMISSIONS) } }
        go && open.isNotEmpty() -> card { Clock(f!!, t, open[0], l!!) }
        go && asks.isNotEmpty() -> card { val b = asks[0]; androidx.compose.runtime.key(b.id) { Which(i, t, f!!, b) { told = told + (b.id to it) } } }
        some || blank > 0 -> card { val phone = l.orEmpty().count { it.cam !in cams }
            if (some) { T("여행 사진 ${l!!.size}장을 찾았어요", 18.sp, weight = FontWeight.Bold); T(if (cams.isEmpty()) "찍은 곳과 시각을 보고 들른 차례대로 놓아요." else "폰 사진 ${phone}장, " + cams.joinToString(", ") { k -> "${k.replace('_', ' ')} 사진 ${l.count { it.cam == k }}장" } + ". 카메라 사진에는 위치가 없어서 찍은 시각으로 맞춰요.", 14.sp, Modifier.padding(top = 3.dp, bottom = 10.dp), p.slipMut); Go(Glyph.PICTURE, "판에 채우기") { go = true } }
            else { T("다녀온 곳 ${blank}곳이 아직 판에 없어요", 17.sp, weight = FontWeight.Bold); Go(Glyph.ADD, "판에 놓기", Modifier.padding(top = 10.dp)) { val n = i.recall(); i.s.notice = Notice("${n}곳을 놓았어요") { i.undo() } } } }
        f != null && f.allowed && l == null -> T("여행 사진을 찾는 중이에요", 14.sp, Modifier.padding(vertical = 12.dp), p.mut)
        i.walked(t).all { it.isEmpty() } -> card { T(if (l.isNullOrEmpty()) "이 기기에는 여행 사진이 없어요" else "여행 사진 ${l.size}장에 위치가 없어요", 17.sp, weight = FontWeight.Bold); T(if (!l.isNullOrEmpty()) "위치가 적힌 사진이 한 장도 없으면 어디였는지 맞출 수 없어요. 넣기의 명소에서 다녀온 곳을 손으로 놓아 주세요." else "카메라 사진은 휴대폰이나 태블릿의 갤러리로 옮긴 뒤에 찾을 수 있어요. 넣기의 명소에서 다녀온 곳을 손으로 놓아도 돼요.", 14.sp, Modifier.padding(top = 3.dp), p.slipMut) }
    } }

/** 카메라 시계 맞추기. 휴대폰 사진과 닮은 것을 하나씩 보여 준다 */
@Composable
private fun Clock(f: Finder, t: Trip, cam: String, l: List<Pic>) { val p = LocalPalette.current; var at by remember(cam) { mutableStateOf(0) }; var by by remember(cam) { mutableStateOf(0) }; val name = cam.replace('_', ' '); val n = l.count { it.cam == cam }
    val pairs by produceState<List<Twin>?>(null, cam) { val a = l.filter { it.cam == cam }; val b = l.filter { it.placed }; val near = b.filter { x -> a.any { kotlin.math.abs(it.at - x.at) <= 20 } }.take(150); val far = a.filter { x -> near.any { kotlin.math.abs(it.at - x.at) <= 20 } }.take(200); val h = HashMap<Long, FloatArray>(); (near + far).forEach { x -> f.hues(x.id)?.let { h[x.id] = it } }; value = twins(near, far, 20) { x, y -> h[x.id]?.let { q -> h[y.id]?.let { apartness(q, it) } } }.take(6) }
    val x = pairs?.getOrNull(at)
    if (pairs == null) { T("같은 때 찍은 사진을 찾는 중이에요", 16.sp, weight = FontWeight.Bold); return }
    if (x != null) { T("두 사진은 같은 때 찍은 건가요?", 18.sp, weight = FontWeight.Bold); Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(10.dp)) { listOf(x.phone to "폰", x.camera to name).forEach { (q, w) -> Column(Modifier.weight(1f)) { Shot(f, q.id, Modifier.fillMaxWidth().height(118.dp).clip(RoundedCornerShape(11.dp)).semantics { contentDescription = "$w 사진" }, true); T("$w ${clock(q.minute)}", 14.sp, Modifier.padding(top = 4.dp), lines = 1) } } }
        T(if (x.ahead == 0) "맞으면 카메라 시계가 맞는 거예요. 그대로 쓸게요." else "맞으면 카메라 시계가 ${kotlin.math.abs(x.ahead)}분 ${if (x.ahead > 0) "빠른" else "늦은"} 거예요. $name 사진 ${n}장을 한꺼번에 맞춰요.", 14.sp, Modifier.padding(bottom = 10.dp), p.slipMut)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Go(null, "같은 때예요") { f.ahead(t, cam, x.ahead) }; Quiet("아니에요", soft = true) { at++ } } }
    else { val first = l.first { it.cam == cam }; T("$name 시계가 맞나요?", 18.sp, weight = FontWeight.Bold); T("첫 사진의 시각을 실제로 찍은 때로 맞춰 주세요. 나머지 ${n - 1}장도 똑같이 옮겨요.", 14.sp, Modifier.padding(top = 3.dp, bottom = 8.dp), p.slipMut); Shot(f, first.id, Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(11.dp)), true)
        val m = first.at - by; T("${dateText(LocalDate.ofEpochDay(Math.floorDiv(m, 1440L)))} ${clock(Math.floorMod(m, 1440L).toInt())}", 20.sp, Modifier.padding(vertical = 6.dp), weight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { listOf(60 to "1시간 앞으로", 5 to "5분 앞으로", 1 to "1분 앞으로", -1 to "1분 뒤로", -5 to "5분 뒤로", -60 to "1시간 뒤로").forEach { (d, w) -> Quiet(w, soft = true) { by += d } } }
        Go(Glyph.OK, if (by == 0) "맞아요, 그대로 쓰기" else "이 시각으로 맞추기", Modifier.padding(top = 10.dp)) { f.ahead(t, cam, by) } } }

/** 어디인지 모르는 묶음 하나 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Which(i: IeumState, t: Trip, f: Finder, b: Bunch, told: (String) -> Unit) { val p = LocalPalette.current; val v = i.sights!!; var find by remember { mutableStateOf<String?>(null) }; val d = LocalDate.ofEpochDay(b.day); val all = v.all
    val l = remember(b.id) { val by = all.associateBy { it.key }; val side = b.beside.mapNotNull(by::get); val plan = i.planned().getOrNull((b.day - t.day).toInt()).orEmpty(); val near = side.filter { it.lat != null }.flatMap { s -> all.filter { it.lat != null && it.key != s.key }.map { it to apart(s.lat!!, s.lon!!, it.lat!!, it.lon!!) }.filter { it.second < 12 } }.sortedBy { it.second }.map { it.first }; (side + plan + near).distinctBy { it.key }.take(6) }
    T("여기는 어디였나요?", 18.sp, weight = FontWeight.Bold); T("${dateText(d)} ${clock(b.from)}부터 ${clock(b.to)}까지 찍은 사진 ${b.pics.size}장. 이때는 폰 사진이 없어요.", 14.sp, Modifier.padding(top = 3.dp, bottom = 10.dp), p.slipMut)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { b.pics.let { x -> List(minOf(3, x.size)) { x[it * x.size / minOf(3, x.size)] } }.forEach { Shot(f, it.id, Modifier.weight(1f).height(104.dp).clip(RoundedCornerShape(11.dp)), true) } }
    FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(7.dp), Arrangement.spacedBy(7.dp)) { val w = find; val show = if (w.isNullOrBlank()) l else all.filter { kr.itda.core.Find.hits(w, it.name) }.take(8); show.forEach { x -> Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(p.bg).tap { told(x.key) }.semantics(mergeDescendants = true) {}.padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) { T(x.name, 14.5.sp, weight = FontWeight.SemiBold, lines = 1) } }
        if (w == null) Quiet("다른 곳 찾기", g = Glyph.FIND) { find = "" }; Quiet("명소가 아니에요") { told("") } }
    find?.let { Find(it, "명소 이름", slim = true) { x -> find = x } } }

/** 휴대폰에서 판 위의 한 줄. 누르면 펴진다 */
@Composable
internal fun TripStrip(i: IeumState, t: Trip, high: androidx.compose.ui.unit.Dp) { val p = LocalPalette.current; var open by rememberSaveable(t.id, i.tour) { mutableStateOf(i.now?.pans?.getOrNull(if (i.tour == Tour.PLAN) 0 else 1)?.spots?.keys?.none { it.startsWith("sight:") || it.startsWith("went:") } != false) }
    Column(Modifier.fillMaxWidth().background(p.bg)) { Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).tap { open = !open }.semantics(mergeDescendants = true) { stateDescription = if (open) "펼침" else "접힘" }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { T(sideWord(i, t), 15.sp, Modifier.weight(1f), weight = FontWeight.SemiBold, lines = 1); Icon(if (open) Glyph.UP else Glyph.DOWN, 17.dp, p.mut) }
        if (open) TripSide(i, t, Modifier.fillMaxWidth().heightIn(max = high).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 14.dp)) else LaunchedEffect(i.sizes, i.sights?.went, t, i.tour) { i.align() }; Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln)) } }
