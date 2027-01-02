package kr.itda.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** 명소 지도의 한 자리. [x]와 [y]는 땅 위의 자리이고 [s]는 위도 1도의 크기(dp)다. 나라 전체를 한 눌림으로 그려서 옮겨도 꼴이 바뀌지 않는다 */
data class MapAt(val x: Double, val y: Double, val s: Double) {
    /** 화면의 점을 그대로 둔 채 [k]배로. [dx]와 [dy]는 화면 가운데에서 그 점까지(dp)다 */
    fun zoomed(k: Double, dx: Double, dy: Double): MapAt { val to = (s * k).coerceIn(LEAST, MOST); return MapAt(x + dx * (1 / s - 1 / to), y + dy * (1 / s - 1 / to), to).held() }
    fun moved(dx: Double, dy: Double) = MapAt(x - dx / s, y - dy / s, s).held()
    /** 나라 밖으로 나가지 않는다 */
    fun held() = MapAt(x.coerceIn(wide(124.5), wide(131.0)), y.coerceIn(-38.7, -32.9), s.coerceIn(LEAST, MOST))
    /** [to]까지 가는 길의 [k](0에서 1). 크기와 자리가 함께 자연스럽게 바뀐다 */
    fun toward(to: MapAt, k: Double): MapAt { if (k >= 1) return to; val now = s * Math.pow(to.s / s, k); val r = if (abs(to.s / s - 1) < .01) k else (1 / s - 1 / now) / (1 / s - 1 / to.s); return MapAt(x + (to.x - x) * r, y + (to.y - y) * r, now) }
    companion object { const val LEAST = 60.0; const val MOST = 9000.0; private val FLAT = cos(Math.toRadians(36.0)); fun wide(lon: Double) = lon * FLAT
        fun of(lat: Double, lon: Double, s: Double) = MapAt(wide(lon), -lat, s)
        /** 모든 자리가 보이게. 아래의 [low]만큼은 카드가 가린다 */
        fun fit(l: List<Pair<Double, Double>>, w: Float, h: Float, low: Float = 0f, most: Double = 3200.0): MapAt? { if (l.isEmpty() || w <= 0 || h <= 0) return null; val a = l.minOf { wide(it.second) }; val b = l.maxOf { wide(it.second) }; val c = l.minOf { -it.first }; val d = l.maxOf { -it.first }
            val s = minOf(max(w - 120.0, 60.0) / max(b - a, .012), max(h - low - 140.0, 60.0) / max(d - c, .012), most).coerceAtLeast(LEAST); return MapAt((a + b) / 2, (c + d) / 2 + low / 2 / s - 20 / s, s) }
        /** 나라 전체 */ fun nation(w: Float, h: Float) = MapAt(wide(127.95), -35.95, min(w / 5.1, h / 6.9).coerceAtLeast(LEAST)) } }

/** 지도에 놓을 것 하나. [x]와 [y]는 핀 끝의 자리(dp), [rank]가 작을수록 먼저 자리를 잡는다 */
class PinAsk(val key: String, val x: Float, val y: Float, val rank: Float, /** 그림이 있어 핀이 될 수 있다 */ val face: Boolean, /** 고른 것은 겹쳐도 핀이다 */ val must: Boolean = false)
/** 겹치지 않는 것만 그림 핀으로, 나머지는 점으로 나눈다. [w]는 핀의 폭, [tag]는 이름이 차지하는 높이 */
fun pinned(l: List<PinAsk>, w: Float, tag: Float, most: Int = 60): Pair<List<String>, List<String>> { val got = ArrayList<FloatArray>(); val pins = ArrayList<String>(); val dots = ArrayList<String>()
    for (o in l.sortedBy { it.rank }) { val k = if (o.must) 1.22f else 1f; val h = w * k * 2 / 3; val r = floatArrayOf(o.x - w * k / 2 - 4, o.y - h - 11, o.x + w * k / 2 + 4, o.y + 2 + tag)
        if (o.face && (o.must || pins.size < most && got.none { a -> a[0] < r[2] && r[0] < a[2] && a[1] < r[3] && r[1] < a[3] })) { got += r; pins += o.key } else dots += o.key }
    return pins to dots }
/** 보이는 것을 다시 정할 만큼 지도가 움직였는가 */
fun MapAt.strayed(from: MapAt, still: Boolean): Boolean = abs(ln(s / from.s)) > (if (still) .002 else .14) || Math.hypot((x - from.x) * s, (y - from.y) * s) > if (still) 1.0 else 80.0

/** 이어진 쉬는 날 */
data class Rest(val from: LocalDate, val to: LocalDate) { val days: Int get() = (to.toEpochDay() - from.toEpochDay()).toInt() + 1
    val word: String get() = DAYS.getOrNull(days - 1) ?: "${days}일"
    /** 이 날수로 갈 만한 곧은 거리(km). 사흘부터는 전국이다 */ val reach: Double? get() = when (days) { 1 -> 80.0; 2 -> 200.0; else -> null }
    /** 여러 날이면 이보다 가까운 곳은 권하지 않는다 */ val least: Double get() = if (days > 1) 35.0 else 0.0
    private companion object { val DAYS = listOf("하루", "이틀", "사흘", "나흘", "닷새", "엿새", "이레", "여드레", "아흐레", "열흘") } }
/** [from]부터 [span]일 안의 쉬는 날들 */
fun rests(from: LocalDate, span: Int = 60, most: Int = 8, off: (LocalDate) -> Boolean): List<Rest> { val out = ArrayList<Rest>(); var d = from; val end = from.plusDays(span.toLong())
    while (d < end && out.size < most) { if (!off(d)) { d = d.plusDays(1); continue }; val a = d; while (d < end.plusDays(14) && off(d)) d = d.plusDays(1); out += Rest(a, d.minusDays(1)) }; return out }

/** 함께 갈 만한 곳들. [km]는 떠나는 곳에서 가장 가까운 곳까지의 곧은 거리 */
class Flock(val name: String, val sights: List<Scene>, val km: Double?)
/** 가고 싶은 곳을 가까운 것끼리 묶는다. 많이 모인 것이 앞이다. 떠나는 곳([from])을 모르면 거리는 보지 않는다 */
fun flocks(want: List<Scene>, from: Pair<Double, Double>?, rest: Rest, most: Int = 3): List<Flock> { fun Scene.far() = from?.let { apart(it.first, it.second, lat!!, lon!!) }
    val near = if (rest.days > 2) 75.0 else 45.0; val out = ArrayList<ArrayList<Scene>>()
    for (x in want.filter { it.lat != null && it.lon != null && it.far().let { d -> d == null || d >= rest.least && (rest.reach == null || d <= rest.reach!!) } }.sortedBy { it.far() ?: 0.0 }) (out.firstOrNull { l -> l.all { apart(it.lat!!, it.lon!!, x.lat!!, x.lon!!) < near } } ?: ArrayList<Scene>().also { out += it }) += x
    return out.map { l -> Flock(l.groupingBy { it.spotName() }.eachCount().entries.sortedByDescending { it.value }.take(2).joinToString(", ") { it.key }.ifEmpty { "가고 싶은 곳" }, l, l[0].far()) }.sortedWith(compareBy({ -it.sights.size }, { it.km ?: 0.0 })).take(most) }
/** 묶음을 부르는 이름: 도 안의 시는 시의 이름, 나머지는 시도의 이름 */
private fun Scene.spotName(): String = region.let { r -> if (r in WIDE && town.endsWith("시") || r == JOINED && town !in listOf("동구", "서구", "남구", "북구", "광산구") && town.endsWith("시")) town.removeSuffix("시") else zone(false) }
/** 들를 차례를 정해 날마다 고르게 나눈다. 떠나는 곳에서 가까운 곳부터 다음 가까운 곳으로 간다 */
fun List<Scene>.spread(days: Int, from: Pair<Double, Double>?): List<List<Scene>> { if (isEmpty()) return emptyList(); val rest = toMutableList(); val way = ArrayList<Scene>(); var at = from ?: (first().lat!! to first().lon!!)
    while (rest.isNotEmpty()) { val x = rest.minBy { apart(at.first, at.second, it.lat!!, it.lon!!) }; rest -= x; way += x; at = x.lat!! to x.lon!! }
    val n = days.coerceIn(1, way.size); return (0 until n).map { k -> way.subList(k * way.size / n, (k + 1) * way.size / n) } }
