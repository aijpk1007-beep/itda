package kr.itda.core

/** 그림 없는 명소. 이름과 자리만 있다. [kind]는 절, 해변 같은 갈래다 */
class Plain(val scene: Scene, val kind: String)
/** 그림 없는 명소의 이름은 이것으로 시작한다 */
const val PLAIN = "t_"
val Scene.plain: Boolean get() = key.startsWith(PLAIN)
/** 자리 둘레 300m를 그곳으로 본다 */
fun plainScene(key: String, name: String, area: String, lat: Double, lon: Double) = Scene(key, area, .64f, false, emptyList(), lat, lon, reach = .5, name = name, shape = Ground(.3, "P$lat,$lon"))
/** design/tour/build.py가 만든 목록: 번호|이름|동네|갈래|위도|경도 */
fun readPlain(t: String): List<Plain> = t.lineSequence().filter { it.isNotBlank() && it[0] != '!' }.mapNotNull { l -> val c = l.split('|'); val la = c.getOrNull(4)?.toDoubleOrNull(); val lo = c.getOrNull(5)?.toDoubleOrNull(); if (la == null || lo == null) null else Plain(plainScene(PLAIN + c[0], c[1], c[2], la, lo), c[3]) }.toList()
/** 점이 너무 많으면 [cell]칸마다 하나만 남긴다. 0이면 모두 둔다 */
fun <X> thin(l: List<X>, cell: Float, x: (X) -> Float, y: (X) -> Float): List<X> { if (cell <= 0) return l; val had = HashSet<Long>(); return l.filter { a -> had.add(Math.floor((x(a) / cell).toDouble()).toLong() * 100_000 + Math.floor((y(a) / cell).toDouble()).toLong()) } }

/** 그림 없는 곳은 자리가 한 점이라, 사진은 이만큼(km) 안에서 찍은 것만 그곳으로 본다 */
const val BARE = .15
/** 두 곳까지의 거리가 이만큼(km)도 차이 나지 않으면 어느 쪽인지 묻는다 */
private const val TIE = .04
/** 사진 자리에서 가장 가까운 그림 없는 곳을 빠르게 찾는다. 만 곳이 넘어 0.01도 칸으로 나누어 둔다. [known]은 이미 적은 곳이고 300m까지 본다 */
class BareMap(rest: List<Scene>, known: List<Scene> = emptyList()) {
    private class Spot(val x: Scene, val most: Double)
    private val cells = HashMap<Long, ArrayList<Spot>>()
    private fun cell(a: Int, b: Int) = a * 100_000L + b
    private fun at(v: Double) = Math.floor(v * 100).toInt()
    init { (known.map { Spot(it, it.close) } + rest.map { Spot(it, BARE) }).forEach { s -> val a = s.x.lat; val b = s.x.lon; if (a != null && b != null) cells.getOrPut(cell(at(a), at(b))) { ArrayList() } += s } }
    /** 가장 가까운 곳, 헷갈리는 다른 곳, 거리(m) */
    fun near(lat: Double, lon: Double): Triple<Scene, Scene?, Int>? { val l = (-1..1).flatMap { i -> (-1..1).flatMap { j -> cells[cell(at(lat) + i, at(lon) + j)].orEmpty() } }.map { it to apart(lat, lon, it.x.lat!!, it.x.lon!!) }.filter { (s, d) -> d <= s.most }.sortedBy { it.second }
        val (a, d) = l.firstOrNull() ?: return null; return Triple(a.x, l.getOrNull(1)?.takeIf { it.second - d < TIE }?.first?.x, Math.round(d * 100).toInt() * 10) }
}
/** 여러 달에 걸쳐 거듭 간 곳. 사는 동네나 일터 둘레일 때가 많다 */
fun Guess.daily(): Boolean = visits.size >= 6 && months() >= 3
fun Guess.months(): Int = visits.mapTo(HashSet()) { java.time.YearMonth.from(it.date) }.size
