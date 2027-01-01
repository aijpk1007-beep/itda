package kr.itda.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** 여행의 하루에 들른 곳. 들른 차례다 */
class TourDay(val day: Long, val stops: List<Pair<Scene, Visit>>) { val photos get() = stops.sumOf { it.second.count } }
fun tour(went: List<Pair<Scene, List<Visit>>>, t: Trip): List<TourDay> = (t.day..t.lastDay).map { TourDay(it, stops(went, it)) }

/** 지난 여행이 알려 주는 것. [pace]는 하루에 들른 곳 수, [stay]는 한 곳에 머문 시간(분)이고 사진 사이로 짐작한 것이라 모를 때가 있다 */
class Facts(val pace: Int, val stay: Int?, val early: Pair<Scene, Visit>?)
fun facts(l: List<TourDay>): Facts? { val d = l.filter { it.stops.isNotEmpty() }; if (d.isEmpty()) return null; val s = d.flatMap { it.stops }.map { it.second.stay }.filter { it >= 10 }.sorted()
    return Facts((d.sumOf { it.stops.size } / d.size.toDouble()).roundToInt().coerceAtLeast(1), s.takeIf { it.isNotEmpty() }?.let { (it[it.size / 2] / 10.0).roundToInt() * 10 }, d.flatMap { it.stops }.filter { it.second.from != null }.minByOrNull { it.second.from!! }) }
/** 100분을 "1시간 40분"으로 */
fun span(m: Int) = listOfNotNull("${m / 60}시간".takeIf { m >= 60 }, "${m % 60}분".takeIf { m % 60 > 0 || m < 60 }).joinToString(" ")

/** 가장 덜 간 쪽. [been]은 그쪽에서 들른 곳, [left]는 아직 안 간 곳이다 */
class Less(val side: String, val been: List<Scene>, val left: List<Scene>)
/** 지역을 동서남북으로 나누어 명소는 많은데 들른 곳이 적은 쪽을 찾는다. 고르게 갔으면 null이다 */
fun less(all: List<Scene>, been: Set<String>): Less? { val l = all.filter { it.lat != null && it.lon != null }; if (l.size < 6 || l.none { it.key in been }) return null
    val s = l.minOf { it.lat!! }; val n = l.maxOf { it.lat!! }; val w = l.minOf { it.lon!! }; val e = l.maxOf { it.lon!! }
    fun side(x: Scene): List<String> { val v = (x.lat!! - s) / (n - s).coerceAtLeast(1e-6); val h = (x.lon!! - w) / (e - w).coerceAtLeast(1e-6); return listOfNotNull(if (v < .4) "남쪽" else if (v > .6) "북쪽" else null, if (h < .35) "서쪽" else if (h > .65) "동쪽" else null) }
    val by = listOf("남쪽", "동쪽", "서쪽", "북쪽").associateWith { k -> l.filter { k in side(it) } }.filterValues { it.size >= 3 }; fun rate(x: List<Scene>) = x.count { it.key in been } / x.size.toDouble()
    val (k, x) = by.entries.minByOrNull { rate(it.value) } ?: return null; val left = x.filter { it.key !in been }.sortedBy { when (k) { "남쪽" -> it.lat!!; "북쪽" -> -it.lat!!; "서쪽" -> it.lon!!; else -> -it.lon!! } }; if (left.size < 2 || rate(x) > .6 * rate(l)) return null; return Less(k, x - left.toSet(), left) }

/** 이 여행과 견줄 지난 여행: 같은 지역에서 이 여행보다 먼저, 이미 끝난 것 가운데 가장 가까운 것 */
fun lastTime(all: List<Trip>, t: Trip, today: Long, region: (Trip) -> String?): Trip? { val r = region(t) ?: return null; return all.filter { it.id != t.id && it.lastDay < minOf(today, t.day) && region(it) == r }.maxByOrNull { it.lastDay } }
/** Home에 보일 여행과 할 말: 두 주 안에 떠나거나 지금 여행 중이다 */
fun soon(l: List<Trip>, today: Long): Pair<Trip, String>? = l.filter { today <= it.lastDay && it.day - today <= 14 }.minByOrNull { it.day }?.let { t -> t to if (today < t.day) "${t.day - today}일 전" else "${today - t.day + 1}일째" }
fun left(t: Trip, today: Long): String? = if (today < t.day) "${t.day - today}일 남음" else if (today in t) "${today - t.day + 1}일째" else null

// ---- 여행 사진 모으기
/** 여행 중에 찍은 사진 한 장. [cam]은 찍은 기계의 이름이고, [at]은 그 기계의 시계로 센 분(0은 1970년)이다 */
data class Pic(val id: Long, val at: Long, val cam: String?, val placed: Boolean, val sight: String? = null, /** 손으로 정했거나 이미 채운 사진 */ val kept: Boolean = false) { val day get() = Math.floorDiv(at, 1440L); val minute get() = Math.floorMod(at, 1440L).toInt() }
/** 위치를 한 번도 적지 않은 카메라들. 휴대폰은 위치를 적은 사진이 섞여 있다 */
fun cameras(l: List<Pic>): List<String> = l.filter { it.cam != null }.groupBy { it.cam!! }.filterValues { x -> x.none { it.placed } }.entries.sortedByDescending { it.value.size }.map { it.key }.let { c -> if (l.none { it.placed }) emptyList() else c }
/** 카메라의 시계를 맞춘다. [by]는 카메라마다 빠른 분이다 */
fun List<Pic>.set(by: Map<String, Int>): List<Pic> = if (by.isEmpty()) this else map { p -> by[p.cam]?.let { p.copy(at = p.at - it) } ?: p }
/** 같은 때 찍었을 만한 두 장. [less]는 빛깔이 다른 만큼(0이 같음)이다. 비슷하고 시각이 가까운 것부터다 */
class Twin(val phone: Pic, val camera: Pic, val less: Float) { /** 카메라가 빠른 분 */ val ahead get() = (camera.at - phone.at).toInt() }
/** [far]분 안의 짝 가운데 빛깔이 비슷한 것부터. 한 사진은 한 번만 묻는다 */
fun twins(phone: List<Pic>, camera: List<Pic>, far: Int, less: (Pic, Pic) -> Float?): List<Twin> { val all = ArrayList<Twin>(); val c = camera.sortedBy { it.at }
    for (p in phone) for (x in c) { val d = x.at - p.at; if (d < -far) continue; if (d > far) break; less(p, x)?.let { all += Twin(p, x, it) } }
    val a = HashSet<Long>(); val b = HashSet<Long>(); return all.sortedBy { it.less + abs(it.ahead) * .0015f }.filter { it.less < .3f && it.phone.id !in a && it.camera.id !in b && a.add(it.phone.id) && b.add(it.camera.id) } }
/** 사진을 가로 4, 세로 3으로 나눈 칸의 평균 빛깔(r, g, b 차례)끼리 견준다. 밝기가 통째로 다른 것은 덜 센다 */
fun apartness(a: FloatArray, b: FloatArray): Float { if (a.size != b.size || a.isEmpty()) return 1f; val lift = (b.average() - a.average()).toFloat() * .6f; var s = 0f; for (i in a.indices) s += abs(b[i] - a[i] - lift); return s / a.size + abs(lift) * .25f }

/** 어디인지 모르는 사진 한 묶음. 잇달아 찍은 것이다 */
class Bunch(val pics: List<Pic>, /** 앞뒤로 들른 명소 */ val beside: List<String>) { val day get() = pics[0].day; val from get() = pics[0].minute; val to get() = pics.last().minute; val id get() = pics[0].id }
class Sorted(val seen: List<Seen>, val asks: List<Bunch>)
/** 여행 사진에 명소를 정한다. 위치가 있으면 그곳이고, 없으면 앞뒤 사진으로 정한다. 그래도 모르는 카메라 사진은 40분 안에 잇달아 찍은 것끼리 묶어 묻는다. [told]는 이미 답한 묶음(첫 사진의 번호)이고 빈 글은 명소가 아니라는 답이다 */
fun sortPics(l: List<Pic>, cams: Set<String>, told: Map<Long, String> = emptyMap()): Sorted { val s = l.sortedBy { it.at }; val sure = s.filter { (it.placed || it.kept) && it.sight != null }.map { Seen(it.id, it.sight!!, it.day, it.minute) }
    val near = between(s.map { Click(it.id, it.day, it.minute, it.placed || it.kept, it.sight) }); val known = (sure + near).associateBy { it.id }; val out = ArrayList(known.values); val asks = ArrayList<Bunch>()
    for ((d, x) in s.filter { it.id !in known && !it.placed && it.cam in cams }.groupBy { it.day }) { val packs = ArrayList<ArrayList<Pic>>(); for (p in x) { val q = packs.lastOrNull(); if (q != null && p.at - q.last().at <= 40 && known.values.none { it.day == d && it.minute in q.last().minute + 1 until p.minute }) q += p else packs += arrayListOf(p) }
        for (q in packs) { val t = told[q[0].id]; if (t != null) { if (t.isNotEmpty()) q.forEach { out += Seen(it.id, t, it.day, it.minute) }; continue }
            val day = known.values.filter { it.day == d }.sortedBy { it.minute }; asks += Bunch(q, listOfNotNull(day.lastOrNull { it.minute <= q[0].minute }?.sight, day.firstOrNull { it.minute >= q.last().minute }?.sight).distinct()) } }
    return Sorted(out.sortedBy { it.day * 1440 + it.minute }, asks) }

// ---- 눌러서 좁히기
/** 다녀온 하루. [places]는 들른 명소, [count]는 사진 수다. 명소를 모르는 날도 있다 */
class Outing(val day: Long, val places: List<Scene>, val count: Int) { val date: LocalDate get() = LocalDate.ofEpochDay(day) }
enum class Season(val label: String, val months: IntRange) { SPRING("봄", 3..5), SUMMER("여름", 6..8), AUTUMN("가을", 9..11), WINTER("겨울", 12..14); operator fun contains(m: Int) = m in months || m + 12 in months }
enum class Ago(val label: String) { THIS("올해"), LAST("작년"), BEFORE("재작년"), OLD("더 전") }
enum class Where(val label: String) { NEAR("우리 동네"), FAR("멀리 갔을 때") }
enum class Kind(val label: String) { OFF("쉬는 날"), WORK("출근한 날"), PLAN("일정 있던 날") }
/** 기억나는 것만 고른다. null이면 모름이다 */
data class Hint(val season: Season? = null, val ago: Ago? = null, val where: Where? = null, val kind: Kind? = null) { val any get() = this != Hint() }
fun narrow(l: List<Outing>, h: Hint, today: LocalDate, far: (Scene) -> Boolean, kind: (LocalDate) -> Set<Kind>): List<Outing> = l.filter { o -> val d = o.date
    (h.season == null || d.monthValue in h.season) && (h.ago == null || when (today.year - d.year) { 0 -> Ago.THIS; 1 -> Ago.LAST; 2 -> Ago.BEFORE; else -> Ago.OLD } == h.ago) &&
        (h.where == null || o.places.isNotEmpty() && o.places.any(far) == (h.where == Where.FAR)) && (h.kind == null || h.kind in kind(d)) }.sortedByDescending { it.day }
/** 하루가 어디였는지 짧게: 가장 많이 들른 시군이나 시도 */
fun Outing.where(): String = places.map { s -> s.area.split(' ').let { a -> if (a.size > 1 && a[0] in WIDE) a[1].replace(Regex("(시|군)$"), "") else a[0] } }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
/** 사진이 [many]장 넘는 날과 명소에 들른 날 */
fun outings(went: List<Pair<Scene, List<Visit>>>, shots: Map<Long, Int>, many: Int = 10): List<Outing> { val by = HashMap<Long, ArrayList<Pair<Scene, Visit>>>(); went.forEach { (s, v) -> v.forEach { by.getOrPut(it.day) { ArrayList() } += s to it } }
    return (by.keys + shots.filterValues { it >= many }.keys).map { d -> val l = by[d].orEmpty().sortedBy { it.second.from ?: 1440 }; Outing(d, l.map { it.first }, maxOf(shots[d] ?: 0, l.sumOf { it.second.count })) } }
