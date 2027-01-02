package kr.itda.core

/** 행정구역을 나누는 선. [zone]은 시도, [inner]는 시군구. 둘 다 아니면 광주와 전남 사이라서 묶어 볼 때는 시군구의 선이 된다 */
class Edge(val zone: Boolean, val inner: Boolean, val at: DoubleArray) { private fun span(k: Int) = (k until at.size step 2).let { l -> l.minOf { at[it] } to l.maxOf { at[it] } }; val west: Double; val east: Double; val south: Double; val north: Double
    init { val (w, e) = span(0); val (s, n) = span(1); west = w; east = e; south = s; north = n }
    fun wide(one: Boolean) = zone || !inner && !one }
/** 시도나 시군구의 이름과 놓을 자리. [room]은 가장 가까운 둘레까지의 거리(도)다 */
class Area(val zone: Boolean, val name: String, val lat: Double, val lon: Double, val room: Double)
class Bounds(val edges: List<Edge>, val places: List<Area>)

/** design/map/bounds.py가 만든 파일을 읽는다 */
fun readBounds(b: ByteArray): Bounds { var at = 0
    fun whole(): Int { var v = 0; var s = 0; while (true) { val x = b[at++].toInt(); v = v or ((x and 127) shl s); if (x >= 0) return v; s += 7 } }
    fun step(): Int { val v = whole(); return (v ushr 1) xor -(v and 1) }
    val edges = ArrayList<Edge>(); val places = ArrayList<Area>()
    while (at < b.size) { val kind = b[at++].toInt(); val n = whole()
        if (kind >= 4) { val name = String(b, at, n, Charsets.UTF_8); at += n; val lon = step() / 1e4; val lat = step() / 1e4; places += Area(kind == 4, name, lat, lon, whole() / 1e4); continue }
        val p = DoubleArray(n * 2); var x = 0; var y = 0; for (i in 0 until n) { x += step(); y += step(); p[i * 2] = x / 1e4; p[i * 2 + 1] = y / 1e4 }; edges += Edge(kind == 0, kind == 1, p) }
    return Bounds(edges, places) }
