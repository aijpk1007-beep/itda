package kr.itda.core

import kotlin.math.abs
import kotlin.math.cos

/** 땅이나 물의 테두리 하나. [at]은 경도와 위도가 번갈아 든다 */
class Ring(val water: Boolean, val at: DoubleArray) { val west: Double; val east: Double; val south: Double; val north: Double
    init { var w = 999.0; var e = -999.0; var s = 999.0; var n = -999.0; for (i in at.indices step 2) { w = minOf(w, at[i]); e = maxOf(e, at[i]); s = minOf(s, at[i + 1]); n = maxOf(n, at[i + 1]) }; west = w; east = e; south = s; north = n } }
class Peak(val name: String, val lat: Double, val lon: Double)
/** 여행 지도의 밑그림. 해안선과 강, 호수, 이름난 산뿐이고 길은 없다 */
class Land(val rings: List<Ring>, val peaks: List<Peak>)

/** design/map/land.py가 만든 파일을 읽는다. 칸마다 종류 하나, 점의 수, 앞 점과의 차이(만분의 1도)가 든다 */
fun readLand(b: ByteArray): Land {
    var at = 0
    fun whole(): Int { var v = 0; var s = 0; while (true) { val x = b[at++].toInt(); v = v or ((x and 127) shl s); if (x >= 0) return v; s += 7 } }
    fun step(): Int { val v = whole(); return (v ushr 1) xor -(v and 1) }
    val rings = ArrayList<Ring>(); val peaks = ArrayList<Peak>()
    while (at < b.size) { val kind = b[at++].toInt()
        if (kind == 2) { val n = whole(); val name = String(b, at, n, Charsets.UTF_8); at += n; val lon = step() / 1e4; peaks += Peak(name, step() / 1e4, lon); continue }
        val n = whole(); val p = DoubleArray(n * 2); var x = 0; var y = 0; for (i in 0 until n) { x += step(); y += step(); p[i * 2] = x / 1e4; p[i * 2 + 1] = y / 1e4 }; rings += Ring(kind == 1, p) }
    return Land(rings, peaks)
}

/** 땅의 한 자리를 그림의 점으로 옮긴다. 위도에 따라 가로를 줄여 꼴이 눌리지 않는다 */
class Frame(val lat: Double, val lon: Double, /** 위도 1도의 크기 */ val unit: Double, val w: Float, val h: Float) {
    private val flat = cos(Math.toRadians(lat))
    fun on(lat: Double, lon: Double) = Pt((w / 2 + (lon - this.lon) * flat * unit).toFloat(), (h / 2 - (lat - this.lat) * unit).toFloat())
    val west get() = lon - w / 2 / flat / unit; val east get() = lon + w / 2 / flat / unit; val south get() = lat - h / 2 / unit; val north get() = lat + h / 2 / unit
    /** 이 그림에 걸친 테두리 */
    fun sees(r: Ring) = r.east > west && r.west < east && r.north > south && r.south < north
    /** 그림 둘레에서 잘라 낸 테두리. x와 y가 번갈아 든다. 너무 촘촘한 점은 뺀다 */
    fun cut(r: Ring, more: Float = 12f): FloatArray { var l = FloatArray(r.at.size); var n = 0
        for (i in r.at.indices step 2) { val p = on(r.at[i + 1], r.at[i]); if (n >= 2 && i < r.at.size - 2 && abs(p.x - l[n - 2]) < .7f && abs(p.y - l[n - 1]) < .7f) continue; l[n++] = p.x; l[n++] = p.y }; l = l.copyOf(n)
        for (side in 0..3) { if (l.isEmpty()) break; val to = FloatArray(l.size * 2 + 4); var m = 0
            fun inside(x: Float, y: Float) = when (side) { 0 -> x >= -more; 1 -> x <= w + more; 2 -> y >= -more; else -> y <= h + more }
            var px = l[l.size - 2]; var py = l[l.size - 1]
            for (i in l.indices step 2) { val x = l[i]; val y = l[i + 1]; val a = inside(px, py); val b = inside(x, y)
                if (a != b) { val t = when (side) { 0 -> (-more - px) / (x - px); 1 -> (w + more - px) / (x - px); 2 -> (-more - py) / (y - py); else -> (h + more - py) / (y - py) }; to[m++] = px + (x - px) * t; to[m++] = py + (y - py) * t }
                if (b) { to[m++] = x; to[m++] = y }; px = x; py = y }
            l = to.copyOf(m) }
        return l }
}
/** 들른 곳이 모두 들어오는 그림. 둘레를 [pad]만큼 남기고, 한곳에 몰려 있어도 [least]도보다 좁게 보지 않는다 */
fun frame(l: List<Pair<Double, Double>>, w: Float, h: Float, pad: Float, least: Double = .12): Frame? { if (l.isEmpty()) return null
    val s = l.minOf { it.first }; val n = l.maxOf { it.first }; val a = l.minOf { it.second }; val b = l.maxOf { it.second }; val mid = (s + n) / 2; val flat = cos(Math.toRadians(mid))
    return Frame(mid, (a + b) / 2, minOf((h - pad * 2).coerceAtLeast(20f) / (n - s).coerceAtLeast(least), (w - pad * 2).coerceAtLeast(20f) / ((b - a) * flat).coerceAtLeast(least)), w, h) }
/** 섬처럼 이 지역이 한눈에 들어올 때는 들른 곳만이 아니라 섬 모두를 보인다 */
fun Land.around(l: List<Pair<Double, Double>>): List<Pair<Double, Double>> { if (l.isEmpty()) return l; val s = l.minOf { it.first }; val n = l.maxOf { it.first }; val a = l.minOf { it.second }; val b = l.maxOf { it.second }; val mid = (s + n) / 2 to (a + b) / 2
    val home = rings.filter { !it.water && it.north - it.south < .8 && it.east - it.west < 1.4 && it.north - it.south > .15 && it.south <= mid.first && it.north >= mid.first && it.west <= mid.second && it.east >= mid.second }.maxByOrNull { (it.north - it.south) * (it.east - it.west) } ?: return l
    return l + listOf(home.south to home.west, home.north to home.east) }

/** 이름표 하나의 자리. [x]와 [y]는 왼쪽 위다 */
class Tag(val x: Float, val y: Float)
/**
 * 점 옆에 이름을 놓는다. 오른쪽, 왼쪽, 아래, 위 가운데 다른 점과 이름, 그림 밖에 가장 덜 걸리는 곳이다.
 * [size]는 이름마다의 폭과 높이, [r]은 점의 반지름이다. 자리가 없어 이름이 크게 겹치면 null이고 그 이름은 그리지 않는다. 먼저 온 것이 먼저 자리를 잡는다
 */
fun tags(at: List<Pt>, size: List<Pair<Float, Float>>, r: Float, w: Float, h: Float): List<Tag?> { val put = ArrayList<Room>(); val dots = at.map { Room(it.x - r, it.y - r, r * 2, r * 2) }
    fun over(a: Room, b: Room): Float { val x = minOf(a.right, b.right) - maxOf(a.x, b.x); val y = minOf(a.bottom, b.bottom) - maxOf(a.y, b.y); return if (x > 0 && y > 0) x * y else 0f }
    return at.mapIndexed { i, p -> val (tw, th) = size[i]; val g = r + 4
        val best = listOf(p.x + g to p.y - th / 2, p.x - g - tw to p.y - th / 2, p.x - tw / 2 to p.y + g - 1, p.x - tw / 2 to p.y - g - th + 1, p.x + r to p.y + r, p.x - tw - r to p.y - th - r, p.x + r to p.y - th - r, p.x - tw - r to p.y + r).mapIndexed { k, (x, y) -> val b = Room(x, y, tw, th)
            val out = maxOf(0f, 2 - x) + maxOf(0f, b.right - w + 2) + maxOf(0f, 2 - y) + maxOf(0f, b.bottom - h + 2); b to dots.sumOf { over(b, it).toDouble() } * 1.5 + put.sumOf { over(b, it).toDouble() } * 3 + out * th * 3 + k * tw * th * .012 }.minBy { it.second }
        if (best.second > tw * th * .55) null else { put += best.first; Tag(best.first.x, best.first.y) } } }
