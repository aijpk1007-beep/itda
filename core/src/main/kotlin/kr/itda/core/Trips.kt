package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

/** 한 명소에 다녀온 하루. [count]는 그날 거기서 찍은 사진 수, [from]과 [to]는 첫 사진과 끝 사진의 시각(분)이다. 사진 없이 적은 날은 0장이고 시각이 없다 */
data class Visit(val day: Long, val count: Int = 0, val from: Int? = null, val to: Int? = null) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
    val stay: Int get() = if (from != null && to != null) to - from else 0
}
/** "날:장:첫 시각:끝 시각"을 쉼표로 잇는다. 읽지 못하는 것은 버린다 */
fun readVisits(x: String?): List<Visit> = x?.split(',')?.mapNotNull { v -> val c = v.split(':'); c[0].toLongOrNull()?.let { Visit(it, c.getOrNull(1)?.toIntOrNull() ?: 0, c.getOrNull(2)?.toIntOrNull(), c.getOrNull(3)?.toIntOrNull()) } }.orEmpty().distinctBy { it.day }.sortedBy { it.day }
fun List<Visit>.text(): String? = sortedBy { it.day }.joinToString(",") { v -> if (v.from == null) "${v.day}:${v.count}" else "${v.day}:${v.count}:${v.from}:${v.to ?: v.from}" }.ifEmpty { null }
/** 같은 날은 [new]의 것으로 바꾼다 */
fun List<Visit>.with(new: List<Visit>): List<Visit> { val d = new.mapTo(HashSet()) { it.day }; return (filter { it.day !in d } + new).sortedBy { it.day } }

/** 사진이 찍힌 자리와 때 */
data class Shoot(val lat: Double, val lon: Double, val at: LocalDateTime)

/** 사진이 이 명소의 것이라고 볼 거리(km). 모양을 알면 그 둘레이고, 모르면 넓은 명소일수록 멀다 */
val Scene.close: Double get() = shape?.margin ?: (reach * .4).coerceIn(.4, 1.6)
/** 두 명소의 거리가 이만큼(km)도 차이 나지 않으면 어느 쪽인지 묻는다 */
const val EVEN = .12
const val AT = .1
/**
 * 사진이 찍힌 명소와, 거의 비슷하게 가까운 다른 명소. 가까운 명소가 없으면 null.
 * 넓은 공원 안에서 찍었으면 그 공원이다. 다만 공원 안의 다리처럼 100m 안에 다른 명소가 있으면 그쪽을 먼저 권하고 묻는다
 */
fun List<Scene>.photoAt(lat: Double, lon: Double): Pair<Scene, Scene?>? = around(lat, lon).let { l -> val a = l.firstOrNull() ?: return null; if (a.first.shape?.within(lat, lon) == true) return l.firstOrNull { it.first.shape?.within(lat, lon) != true && it.second <= AT }?.let { it.first to a.first } ?: (a.first to null); a.first to l.getOrNull(1)?.takeIf { it.second - a.second < EVEN }?.first }
/** 가까운 명소부터. 멀면 빠진다 */
fun List<Scene>.around(lat: Double, lon: Double, far: Double = 1.0): List<Pair<Scene, Double>> = filter { it.lat != null && it.name.isNotEmpty() }.map { it to it.off(lat, lon) }.filter { (s, d) -> d <= s.close * far }.sortedWith(compareBy({ it.second }, { apart(lat, lon, it.first.lat!!, it.first.lon!!) }))

/** 명소가 정해진 사진 하나. [rival]이 있으면 그 명소일 수도 있다 */
data class Seen(val id: Long, val sight: String, val day: Long, val minute: Int, val rival: String? = null, /** 그림 없는 곳까지의 거리(m) */ val off: Int? = null) { val pair: Set<String> get() = setOfNotNull(sight, rival) }

/**
 * 어느 쪽인지 모르는 사진을 정한다. 그날 분명히 둘 가운데 한 곳에만 있었으면 그곳이고, 두 곳 다 갔으면 앞뒤 30분 안에 분명히 있던 곳이다. 그래도 모르면 고른 곳([picked]), 고르지 않았으면 더 가까운 곳이다.
 * 정해진 것과, 물어볼 짝마다의 사진들을 준다
 */
fun settle(l: List<Seen>, picked: Map<Set<String>, String> = emptyMap()): Pair<List<Seen>, Map<Set<String>, List<Long>>> {
    val sure = l.filter { it.rival == null }.groupBy { it.day }; val ask = LinkedHashMap<Set<String>, ArrayList<Long>>()
    return l.map { x -> if (x.rival == null) return@map x; val there = sure[x.day].orEmpty().filter { it.sight in x.pair }; val by = there.mapTo(HashSet()) { it.sight }; if (by.size == 1) return@map x.copy(sight = by.first(), rival = null)
        there.minByOrNull { abs(it.minute - x.minute) }?.takeIf { abs(it.minute - x.minute) <= 30 && there.none { o -> o.sight != it.sight && abs(o.minute - x.minute) == abs(it.minute - x.minute) } }?.let { return@map x.copy(sight = it.sight, rival = null) }
        ask.getOrPut(x.pair) { ArrayList() } += x.id; (picked[x.pair] ?: return@map x).let { x.copy(sight = it, rival = null) } } to ask
}

/** 카메라로 찍은 사진 하나. [sight]는 [placed]일 때의 명소이고, 명소가 아닌 곳이면 null이다 */
data class Click(val id: Long, val day: Long, val minute: Int, val placed: Boolean, val sight: String?)
/** 자리가 적히지 않은 사진의 명소를 앞뒤 사진으로 정한다. 앞뒤 30분 안의 두 사진이 같은 명소이거나, 한쪽만 있으면 10분 안일 때다 */
fun between(l: List<Click>): List<Seen> = l.groupBy { it.day }.values.flatMap { d -> val s = d.sortedBy { it.minute }; s.mapIndexedNotNull { i, x -> if (x.placed) return@mapIndexedNotNull null
    val a = s.subList(0, i).lastOrNull { it.placed }?.takeIf { x.minute - it.minute <= 30 }; val b = s.subList(i + 1, s.size).firstOrNull { it.placed }?.takeIf { it.minute - x.minute <= 30 }; val k = listOfNotNull(a, b)
    val at = k.firstOrNull()?.sight ?: return@mapIndexedNotNull null; if (k.any { it.sight != at } || k.size == 1 && abs(k[0].minute - x.minute) > 10) null else Seen(x.id, at, x.day, x.minute) } }

/** 다녀온 것 같은 명소 하나. [often]은 늘 다니는 곳, [brief]는 잠깐 지나친 곳 같다는 뜻이다 */
data class Guess(val sight: String, val visits: List<Visit>, val often: Boolean, val brief: Boolean) { val photos: Int get() = visits.sumOf { it.count } }
const val OFTEN = 30
fun guesses(l: List<Seen>): List<Guess> = l.groupBy { it.sight }.map { (k, x) -> val v = x.groupBy { it.day }.map { (d, y) -> Visit(d, y.size, y.minOf { it.minute }, y.maxOf { it.minute }) }.sortedBy { it.day }
    Guess(k, v, v.size >= OFTEN, v.size == 1 && v[0].count <= 2 && v[0].stay < 10) }

/** 여행 하나. 날짜만 적고, 들른 곳과 사진, 일정과 메모는 그날의 것을 보인다 */
data class Trip(val id: String, val name: String, val day: Long, val lastDay: Long, /** 표지로 쓰는 명소 */ val cover: String? = null, val made: Long = 0, /** 시도. 계획할 때 고른다. 모르면 들른 곳으로 안다 */ val region: String? = null) { operator fun contains(d: Long) = d in day..lastDay }

/** 사진을 자주 찍는 곳을 어림하는 칸. 폭이 30km쯤이라 어느 동네인지는 모른다 */
fun cell(lat: Double, lon: Double): Pair<Int, Int> = Math.floor(lat / .3).toInt() to Math.floor(lon / .36).toInt()
/** 늘 지내는 곳으로 볼 칸. 사진을 찍은 날이 넉넉하고 한곳에 몰려 있을 때만 있다 */
fun usual(days: Map<Pair<Int, Int>, Set<Long>>): Pair<Int, Int>? { val all = days.values.flatten().toSet().size; val top = days.maxByOrNull { it.value.size } ?: return null; return top.key.takeIf { top.value.size >= 10 && top.value.size * 4 >= all } }
/** 늘 지내는 곳에서 먼 명소인가. 어디서 지내는지 모르면 멀다고 본다 */
fun far(s: Scene, home: Pair<Int, Int>?) = away(s, home)
private fun away(s: Scene, home: Pair<Int, Int>?): Boolean { val a = s.lat; val b = s.lon; return home == null || a != null && b != null && apart((home.first + .5) * .3, (home.second + .5) * .36, a, b) > 45 }

/** 이어진 날들. 하루는 비어도 이어진 것으로 본다 */
private fun runs(days: List<Long>): List<LongRange> { val out = ArrayList<LongRange>(); for (d in days.sorted()) { val l = out.lastOrNull(); if (l != null && d - l.last <= 2) out[out.lastIndex] = l.first..d else out += d..d }; return out }

/**
 * 다녀온 곳에서 여행을 찾는다. 늘 지내는 곳에서 먼 명소를 이어진 날에 두 곳 이상, 또는 이틀 이상 다녀왔으면 여행이다.
 * [new]의 날이 든 것만 찾는다. 이미 있는 여행([had])과 겹치거나 이어지면 그 여행의 날짜를 늘린다
 */
fun findTrips(went: List<Pair<Scene, List<Visit>>>, new: Set<Long>, home: Pair<Int, Int>?, had: List<Trip>, id: () -> String, now: Long = 0): List<Trip> {
    val far = went.filter { away(it.first, home) }; val out = ArrayList<Trip>()
    for (r in runs(far.flatMap { it.second.map(Visit::day) }.distinct())) { if (new.none { it in r }) continue
        val here = far.filter { (_, v) -> v.any { it.day in r } }; if (here.size < 2 && r.first == r.last) continue
        val old = had.filter { it.day <= r.last + 1 && it.lastDay >= r.first - 1 }
        if (old.isEmpty()) out += Trip(id(), tripName(here.map { it.first }), r.first, r.last, here.maxBy { (_, v) -> v.filter { it.day in r }.sumOf { it.count } }.first.key, now)
        else old.first().let { t -> val x = t.copy(day = minOf(t.day, r.first), lastDay = maxOf(t.lastDay, r.last)); if (x != t && old.size == 1) out += x } }
    return out
}
internal val WIDE = setOf("경기", "강원", "충북", "충남", "전북", "전남", "경북", "경남")
/** 도 안의 한 시군만 다녀왔으면 그 이름, 아니면 가장 많이 들른 시도의 이름을 쓴다 */
fun tripName(l: List<Scene>): String { val r = l.map { it.region }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return "여행"
    val towns = l.filter { it.region == r }.map { it.area.substringAfter(' ', "").replace(Regex("(시|군).*$"), "") }.filter { it.isNotEmpty() }.distinct(); return "${if (r in WIDE && towns.size == 1) towns[0] else r} 여행" }

/** 하루에 들른 곳을 들른 차례로 */
fun stops(went: List<Pair<Scene, List<Visit>>>, day: Long): List<Pair<Scene, Visit>> = went.mapNotNull { (s, v) -> v.firstOrNull { it.day == day }?.let { s to it } }.sortedWith(compareBy({ it.second.from ?: 1440 }, { it.first.name }))
