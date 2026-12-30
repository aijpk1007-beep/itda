package kr.itda.core

import kotlin.math.cos
import kotlin.math.hypot

/** 명소의 진짜 자리와 모양. [text]는 "P위도,경도"(자리), "L자리 자리 ..."(길, 다리), "A자리 자리 ..."(공원, 섬, 호수)를 ';'로 이은 것이고, [margin]은 둘레 어디까지 그 명소로 볼지(km)다 */
class Ground(val margin: Double, private val text: String) {
    /** 갈래와, 경도와 위도가 번갈아 든 자리들 */
    private val parts: List<Pair<Char, DoubleArray>> by lazy { text.split(';').filter { it.length > 3 }.map { p -> val l = p.substring(1).split(' ').map { it.split(',') }; p[0] to DoubleArray(l.size * 2) { i -> l[i / 2][1 - i % 2].toDouble() } } }
    /** 이 자리에서 모양까지의 거리(km). 넓은 곳의 안이면 0이다 */
    fun off(lat: Double, lon: Double) = look(lat, lon).let { if (it.second) 0.0 else it.first }
    /** 넓은 곳의 안인가 */
    fun within(lat: Double, lon: Double) = look(lat, lon).second
    /** 어느 명소가 더 가까운지 견줄 때의 거리. 넓은 공원의 안은 [AT]로 쳐서, 그 안의 다리나 탑에 서면 그쪽이 가깝다 */
    fun rank(lat: Double, lon: Double) = look(lat, lon).let { if (it.second) minOf(it.first, AT) else it.first }
    /** 가장 가까운 점, 선, 가장자리까지의 거리와, 넓은 곳의 안인지 */
    private fun look(lat: Double, lon: Double): Pair<Double, Boolean> { val kx = 111.2 * cos(Math.toRadians(lat)); val ky = 111.2; var best = Double.MAX_VALUE; var within = false
        for ((k, p) in parts) { val n = p.size / 2; var inside = false
            fun x(i: Int) = (p[i * 2] - lon) * kx
            fun y(i: Int) = (p[i * 2 + 1] - lat) * ky
            if (n == 1) { best = minOf(best, hypot(x(0), y(0))); continue }
            for (i in 0 until if (k == 'A') n else n - 1) { val j = (i + 1) % n; val ax = x(i); val ay = y(i); val dx = x(j) - ax; val dy = y(j) - ay; val m = dx * dx + dy * dy; val t = if (m == 0.0) 0.0 else (-(ax * dx + ay * dy) / m).coerceIn(0.0, 1.0)
                best = minOf(best, hypot(ax + t * dx, ay + t * dy)); if (k == 'A' && (ay > 0) != (y(j) > 0) && ax + dx * -ay / dy > 0) inside = !inside }
            if (inside) within = true }
        return best to within }
    override fun equals(other: Any?) = other is Ground && margin == other.margin && text == other.text
    override fun hashCode() = text.hashCode() * 31 + margin.hashCode()
}
/** 이름마다의 모양 */
fun readGrounds(x: String): Map<String, Ground> = x.lineSequence().filter { it.isNotBlank() && it[0] != '!' }.associate { l -> val c = l.split('|'); c[0] to Ground(c[1].toDouble(), c[2]) }
fun List<Scene>.shaped(m: Map<String, Ground>): List<Scene> = map { s -> m[s.key]?.let { s.copy(shape = it) } ?: s }
/** 명소까지의 거리(km). 모양을 알면 가장 가까운 가장자리까지이고 안이면 0이다 */
fun Scene.off(at: Double, on: Double): Double = shape?.off(at, on) ?: apart(at, on, lat!!, lon!!)
internal fun Scene.rank(at: Double, on: Double): Double = shape?.rank(at, on) ?: off(at, on)
