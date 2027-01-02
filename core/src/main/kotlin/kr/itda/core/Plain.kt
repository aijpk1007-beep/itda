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
