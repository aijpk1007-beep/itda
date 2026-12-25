package kr.ocrnote.core.note

import kotlin.math.abs
import kotlin.math.hypot

/** 그린 줄에서 찾은 표. [used]는 표를 이루는 획의 차례다 */
class DrawnTable(val x: Float, val y: Float, val cols: List<Float>, val rows: List<Float>, val used: Set<Int>)

private class Rule(val flat: Boolean, var at: Float, var from: Float, var to: Float) { val long get() = to - from }

/** 휘어진 정도가 [slack]보다 작은 점을 뺀다 */
private fun List<InkPoint>.corners(slack: Float): List<InkPoint> {
    if (size < 3) return this
    val keep = BooleanArray(size); keep[0] = true; keep[lastIndex] = true
    val todo = ArrayDeque(listOf(0 to lastIndex))
    while (todo.isNotEmpty()) {
        val (s, e) = todo.removeLast(); val a = this[s]; val b = this[e]; val l = hypot(b.x - a.x, b.y - a.y); var far = 0f; var at = -1
        for (i in s + 1 until e) { val q = this[i]
            val d = if (l < 1f) hypot(q.x - a.x, q.y - a.y) else abs((b.x - a.x) * (a.y - q.y) - (a.x - q.x) * (b.y - a.y)) / l
            if (d > far) { far = d; at = i } }
        if (at >= 0 && far > slack) { keep[at] = true; todo.add(s to at); todo.add(at to e) }
    }
    return filterIndexed { i, _ -> keep[i] }
}

/** 획이 거의 가로세로 줄로만 되어 있으면 그 줄들을 준다. 글씨와 그림은 null이다 */
private fun List<InkPoint>.rules(u: Float): List<Rule>? {
    if (size < 2) return null
    val b = inkBounds(this); val across = hypot(b.w, b.h); if (across < 34 * u) return null
    val q = corners((across * .045f).coerceIn(5 * u, 12 * u)); val out = mutableListOf<Rule>(); var all = 0f; var straight = 0f
    for (i in 1 until q.size) {
        val a = q[i - 1]; val z = q[i]; val w = abs(z.x - a.x); val h = abs(z.y - a.y); val l = hypot(w, h); all += l
        if (l < 24 * u) continue
        if (h < w * .27f) { straight += l; out.add(Rule(true, (a.y + z.y) / 2, minOf(a.x, z.x), maxOf(a.x, z.x))) }
        else if (w < h * .27f) { straight += l; out.add(Rule(false, (a.x + z.x) / 2, minOf(a.y, z.y), maxOf(a.y, z.y))) }
    }
    return out.takeIf { it.isNotEmpty() && straight >= all * .82f }
}

fun ruled(stroke: List<InkPoint>, unit: Float) = stroke.rules(unit) != null

/** 마지막 획과 이어진 줄들이 바깥 네모와 안쪽 줄을 이루면 표로 읽는다. 어긋난 간격은 비슷하면 고르게 맞춘다 */
fun findTable(strokes: List<List<InkPoint>>, unit: Float): DrawnTable? {
    class Line(val i: Int, val rules: List<Rule>, val box: PaperBox)
    val all = strokes.mapIndexedNotNull { i, s -> s.rules(unit)?.let { Line(i, it, inkBounds(s)) } }
    if (all.lastOrNull()?.i != strokes.lastIndex) return null
    val near = 14 * unit; val group = mutableListOf(all.last()); var k = 0
    while (k < group.size) { val g = group[k++].box
        for (x in all) if (x !in group && x.box.x < g.x + g.w + near && x.box.x + x.box.w > g.x - near && x.box.y < g.y + g.h + near && x.box.y + x.box.h > g.y - near) group.add(x) }
    fun merged(flat: Boolean): List<Rule> { val out = mutableListOf<Rule>()
        for (s in group.flatMap { it.rules }.filter { it.flat == flat }.sortedBy { it.at }) { val q = out.lastOrNull()
            if (q != null && s.at - q.at < 12 * unit) { q.at = (q.at * q.long + s.at * s.long) / (q.long + s.long); q.from = minOf(q.from, s.from); q.to = maxOf(q.to, s.to) }
            else out.add(Rule(flat, s.at, s.from, s.to)) }
        return out }
    var h = merged(true); var v = merged(false); if (h.size < 2 || v.size < 2) return null
    val wide = h.maxOf { it.long }; val tall = v.maxOf { it.long }
    h = h.filter { it.long > wide * .55f }; v = v.filter { it.long > tall * .55f }
    if (h.size < 2 || v.size < 2 || h.size + v.size < 5) return null
    val x = v[0].at; val y = h[0].at; val w = v.last().at - x; val high = h.last().at - y
    if (w < 80 * unit || high < 44 * unit || listOf(h[0], h.last()).any { it.long < w * .7f } || listOf(v[0], v.last()).any { it.long < high * .7f } || wide > w * 1.45f || tall > high * 1.6f) return null
    fun gaps(l: List<Rule>, least: Float): List<Float>? { val r = l.zipWithNext { a, b -> b.at - a.at }; if (r.min() < least) return null
        val m = r.average().toFloat(); return if (r.all { abs(it - m) < m * .12f }) r.map { m } else r }
    return DrawnTable(x, y, gaps(v, 16 * unit) ?: return null, gaps(h, 13 * unit) ?: return null, group.mapTo(HashSet()) { it.i })
}
