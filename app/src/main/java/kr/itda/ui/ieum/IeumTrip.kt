package kr.itda.ui.ieum

import java.time.LocalDate
import kr.itda.core.EventColor
import kr.itda.core.Ieum
import kr.itda.core.IeumDesk
import kr.itda.core.Memo
import kr.itda.core.Pan
import kr.itda.core.Pt
import kr.itda.core.Scene
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.Trip
import kr.itda.core.Visit
import kr.itda.core.ranked
import kr.itda.core.stops
import kr.itda.core.within
import kr.itda.ui.cal.Notice

/** 여행판의 번호 앞에 붙는 말. 여행 하나에 판이 하나라서 어느 기기에서 만들어도 같은 판이 된다 */
const val TRIP = "trip-"
/** 날짜 기둥의 너비와 사이 */
private const val LANE = 318f
/** 지도의 날마다의 색과 같은 쪽의 색 */
private val LANES = listOf(EventColor.CAL, EventColor.NOTE, EventColor.HOME, EventColor.VIEW, EventColor.YELLOW, EventColor.WATER, EventColor.PINK)
private fun lane(n: Int) = "day-$n"

/** 여행의 지역. 정하지 않았으면 가장 많이 들른 시도다 */
fun IeumState.regionOf(t: Trip): String? { t.region?.let { return it }; val v = sights ?: return null; return v.went.filter { (_, l) -> l.any { it.day in t } }.map { it.first.region }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key }
/** 이 여행이 견줄 지난 여행. 이미 다녀온 여행이면 그 여행이다 */
fun IeumState.pastOf(t: Trip): Trip? = if (t.lastDay < s.today.toEpochDay()) t else sights?.let { v -> kr.itda.core.lastTime(v.trips, t, s.today.toEpochDay()) { kr.itda.core.wider(regionOf(it)) } }
/** 추억판 카드의 그날. 가지 않았으면 null */
fun IeumState.went(t: Thing): Visit? = if (t.kind != ThingKind.SIGHT || t.page == 0) null else sights?.visits(t.ref.orEmpty())?.firstOrNull { it.day == t.page.toLong() }
private fun Ieum.key(id: String) = things[id]?.takeIf { it.kind == ThingKind.SIGHT }?.ref
/** 계획에 없던 곳 */
fun IeumState.extra(t: Thing): Boolean { if (t.page == 0 || trip == null) return false; val x = now ?: return false; val plan = x.pans[0].spots.keys.mapNotNull { x.key(it) }; return plan.isNotEmpty() && t.ref !in plan && went(t) != null }

/** 여행을 연다. 처음이면 날짜만 늘어놓은 판을 만든다 */
fun IeumState.openTrip(t: Trip, at: Tour? = null) { val key = TRIP + t.id; val was = all.firstOrNull { it.id == key }; val x = lined(was ?: Ieum(key, t.name, pans = listOf(Pan("계획"), Pan("추억")), made = System.currentTimeMillis()), t).copy(name = t.name, trashed = null)
    if (x != was) keep(x); open(key); if (at != null) turnTour(at) }
/** 날마다 기둥 하나씩: 날짜 카드와 그날의 일정이 든 그룹이다. 날짜를 바꿨거나 여행이 길어졌으면 맞춘다 */
private fun IeumState.lined(x: Ieum, t: Trip): Ieum { var y = x; val n = (t.lastDay - t.day).toInt() + 1
    while (y.pans.size < 2) y = y.copy(pans = y.pans + Pan("추억"))
    // 날짜가 옮겨졌으면 기둥의 날짜 카드를 새 날짜로 바꾼다
    val moved = (0 until n).mapNotNull { k -> val id = y.pans[0].groups[lane(k)]?.firstOrNull { y.things[it]?.kind == ThingKind.DATE } ?: y.pans[1].groups[lane(k)]?.firstOrNull { y.things[it]?.kind == ThingKind.DATE }; val to = Thing.day(LocalDate.ofEpochDay(t.day + k).toString()); if (id == null || id == to.id) null else id to to }
    for ((a, _) in moved) y = y.copy(things = y.things - a, pans = y.pans.map { it.renamed(a, "$a~") })
    for ((a, b) in moved) y = y.with(b).copy(pans = y.pans.map { it.renamed("$a~", b.id) })
    for (k in 0 until n) { val d = LocalDate.ofEpochDay(t.day + k); val date = Thing.day(d.toString()); val g = Thing(lane(k), ThingKind.GROUP, "${k + 1}일째", color = IeumDesk.FIRST + LANES[k % LANES.size].ordinal)
        for (at in 0..1) { if (date.id in y.pans[at].spots) continue; val more = if (at == 0) s.on(d).filter { !it.holiday }.map { Thing.of(ThingKind.EVENT, it.id, it.name) }.filter { it.id !in y.pans[0].spots } else emptyList(); val l = listOf(date) + more; y = l.fold(y) { a, b -> a.with(b) }.with(g)
            y = y.pan(at) { p -> val left = p.spots.values.maxOfOrNull { it.x }?.let { (kotlin.math.floor(it / LANE) + 1) * LANE } ?: 0f; val x0 = if (k == 0) 0f else maxOf(left, 0f); val ids = l.map { it.id }
                p.copy(spots = p.spots + ids.mapIndexed { i, c -> c to Pt(x0, i * 400f) }, groups = p.groups + (g.id to ids), rows = p.rows + g.id) } } }
    return if (y == x) x else y.copy(pans = y.pans.map { IeumDesk(y.things, sizes).ranked(it, null) }) }
/** 카드의 높이가 바뀌었으면 기둥을 다시 세운다. 고친 것으로 치지 않는다 */
fun IeumState.align() { val x = now ?: return; if (trip == null) return; val y = x.copy(pans = x.pans.map { IeumDesk(x.things, sizes).ranked(it, null) }); if (y.pans.indices.any { k -> y.pans[k].spots.any { (c, p) -> x.pans[k].spots[c]!!.let { kotlin.math.abs(it.x - p.x) + kotlin.math.abs(it.y - p.y) > 1f } } }) keep(y) }

/** 계획판의 날마다 갈 곳. 판에 놓인 차례다 */
fun IeumState.planned(x: Ieum? = now): List<List<Scene>> { val p = x?.pans?.getOrNull(0) ?: return emptyList(); val n = trip?.let { (it.lastDay - it.day).toInt() + 1 } ?: return emptyList(); return (0 until n).map { k -> p.groups[lane(k)].orEmpty().filter { it in p.spots }.sortedBy { p.spots.getValue(it).y }.mapNotNull { c -> x.key(c)?.let { sights?.find(it) } } } }
/** 지난 여행에서 날마다 들른 곳 */
fun IeumState.walked(t: Trip): List<List<Scene>> = sights?.went.orEmpty().let { w -> (t.day..t.lastDay).map { d -> stops(w, d).map { it.first } } }
/** 명소를 몇째 날에 넣는다 */
fun IeumState.plan(l: List<Scene>, k: Int) { if (trip == null) return; sights?.hold(l); val n = k.coerceAtLeast(0); val new = l.map { Thing.sight(it.key, it.name) }.filter { now?.pans?.get(0)?.spots?.contains(it.id) == false }; if (new.isEmpty()) { s.notice = Notice("이미 계획에 있어요"); return }
    edit { it.sown(new, n) }; flash = new.mapTo(HashSet()) { it.id }; s.notice = Notice(if (new.size == 1) "${new[0].text}, ${n + 1}일째에 넣었어요" else "${new.size}곳을 ${n + 1}일째에 넣었어요") { undo() } }
/** 판을 열지 않고 명소 하나를 여행의 몇째 날에 넣는다 */
fun IeumState.into(t: Trip, x: Scene, k: Int) { sights?.hold(listOf(x)); val key = TRIP + t.id; val was = all.firstOrNull { it.id == key }; val base = lined(was ?: Ieum(key, t.name, pans = listOf(Pan("계획"), Pan("추억")), made = System.currentTimeMillis()), t); val new = Thing.sight(x.key, x.name)
    if (new.id in base.pans[0].spots) { s.notice = Notice("이미 ${t.name}에 있어요"); return }; val y = base.sown(listOf(new), k); keep(y.copy(pans = y.pans.map { IeumDesk(y.things, sizes).ranked(it, null) })); s.notice = Notice("${t.name} ${k + 1}일째에 넣었어요") { if (was == null) drop(key) else keep(was) } }
private fun Ieum.sown(new: List<Thing>, n: Int): Ieum { var y = new.fold(this) { a, b -> a.with(b) }; val g = lane(n); y = y.pan(0) { p -> val had = p.groups[g].orEmpty().mapNotNull { p.spots[it] }; val at = had.minOfOrNull { it.x } ?: (n * LANE); val low = (had.maxOfOrNull { it.y } ?: 0f) + 1000f; p.copy(spots = p.spots + new.mapIndexed { i, t -> t.id to Pt(at, low + i * 400f) }, groups = p.groups + (g to p.groups[g].orEmpty() + new.map { it.id }), rows = p.rows + g) }; return y }
/** 갈 곳이 정해진 새 여행을 만들어 계획판을 연다. [days]는 날마다 갈 곳이다 */
fun IeumState.newTrip(t: Trip, days: List<List<Scene>>) { val v = sights ?: return; val key = TRIP + t.id; v.set(t); val base = lined(Ieum(key, t.name, pans = listOf(Pan("계획"), Pan("추억")), made = System.currentTimeMillis()), t); var y = base; days.forEachIndexed { k, l -> if (l.isNotEmpty()) y = y.sown(l.map { Thing.sight(it.key, it.name) }, k) }
    keep(y.copy(pans = y.pans.map { IeumDesk(y.things, sizes).ranked(it, null) })); openTrip(t, Tour.PLAN); s.notice = Notice("${t.name}을 만들고 ${days.sumOf { it.size }}곳을 넣었어요", undo = { erase(t); s.notice = null }) }
/** 갈 시각을 적는다 */
fun IeumState.timeOf(id: String, m: Int?) = edit { x -> x.things[id]?.let { x.with(it.copy(from = m?.let { kr.itda.core.clock(it) }.orEmpty())) } ?: x }

/** 추억판에 다녀온 곳과 그날의 메모, 일정을 채운다. 이미 있는 것과 사용자가 놓은 자리는 그대로 둔다. 계획했지만 못 간 곳도 흐리게 남는다 */
fun IeumState.recall(): Int { val t = trip ?: return 0; val v = sights ?: return 0; val went = v.went; val plan = planned(); val all = (t.day..t.lastDay).flatMap { d -> stops(went, d).map { it.first.key } }.toSet(); var n = 0
    edit { x0 -> var x = x0; val p0 = x.pans[1]; for (k in 0..(t.lastDay - t.day).toInt()) { val d = t.day + k; val day = LocalDate.ofEpochDay(d); val g = lane(k)
            val there = stops(went, d).map { Thing.went(it.first.key, it.first.name, d) }; val miss = plan.getOrNull(k).orEmpty().filter { it.key !in all }.map { Thing.went(it.key, it.name, d) }
            val rest = s.on(day).filter { !it.holiday }.map { Thing.of(ThingKind.EVENT, it.id, it.name) } + s.memosOn(day).filterIsInstance<Memo>().map { Thing.of(ThingKind.MEMO, it.id, it.title) }
            val want = there + miss + rest; val new = want.filter { it.id !in p0.spots }; n += there.count { it.id !in p0.spots }; x = new.fold(x) { a, b -> a.with(b) }
            x = x.pan(1) { p -> val had = p.groups[g].orEmpty().filter { it in p.spots }.sortedBy { p.spots.getValue(it).y }; val at = had.minOfOrNull { p.spots.getValue(it).x } ?: (k * LANE); val top = had.minOfOrNull { p.spots.getValue(it).y } ?: 0f
                val date = had.filter { x.things[it]?.kind == ThingKind.DATE }; val order = date + want.map { it.id }.filter { it in had || new.any { q -> q.id == it } } + had.filter { c -> c !in date && want.none { it.id == c } }
                p.copy(spots = p.spots + order.mapIndexed { i, c -> c to Pt(at, top + i * 1000f) }, groups = p.groups + (g to order), rows = p.rows + g) } }
        x }
    return n }
/** 계획했지만 못 간 곳 */
fun IeumState.missed(): List<Scene> { val t = trip ?: return emptyList(); val all = walked(t).flatten().mapTo(HashSet()) { it.key }; return planned().flatten().filter { it.key !in all } }
/** 이 지역에서 아직 안 간 곳. 가고 싶은 곳이 앞이고, 계획에 있는 것은 뺀다 */
fun IeumState.left(t: Trip): List<Scene> { val v = sights ?: return emptyList(); val r = regionOf(t); val on = planned().flatten().mapTo(HashSet()) { it.key }; return v.all.filter { it.within(r) && it.lat != null && it.key !in on && !v[it.key].been && !v[it.key].quiet }.sortedBy { !v[it.key].want } }
/** 여행과 그 판을 지운다. 가본 곳과 사진은 그대로다 */
fun IeumState.erase(t: Trip) { val v = sights ?: return; val x = all.firstOrNull { it.id == TRIP + t.id }; if (id == TRIP + t.id) close(); v.setTrips(emptyList(), listOf(t.id)); x?.let { drop(it.id) }; s.notice = Notice("${t.name}을 지웠어요. 가본 곳과 사진은 그대로예요") { v.set(t); x?.let(::keep) } }
