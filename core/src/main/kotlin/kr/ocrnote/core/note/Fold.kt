package kr.ocrnote.core.note

import kotlin.math.hypot

/**
 * 책장을 넘길 때의 접힌 줄. 책등이 x=0이고 종이는 오른쪽으로 [w], 아래로 [h]다.
 * 바깥 모서리([low]면 아래, 아니면 위)가 ([px], [py])로 오도록 접는다. 책등에서 찢어지지 않는 만큼만 움직인다.
 */
class Fold(val w: Float, val h: Float, low: Boolean, px: Float, py: Float) {
    private val cy = if (low) h else 0f
    /** 모서리가 놓인 자리 */
    val p: Point
    /** 접힌 줄 위의 한 점과, 넘어간 쪽을 가리키는 방향 */
    val mid: Point; val n: Point
    /** 아직 접히지 않았다 */
    val flat: Boolean
    init {
        var x = px; var y = py
        fun keep(ax: Float, ay: Float, most: Float) { val d = hypot(x - ax, y - ay); if (d > most) { x = ax + (x - ax) * most / d; y = ay + (y - ay) * most / d } }
        // 두 번째로 줄이면 첫 번째가 다시 넘칠 수 있어 한 번 더 맞춘다
        repeat(2) { keep(0f, h - cy, hypot(w, h)); keep(0f, cy, w) }
        p = Point(x, y)
        val dx = w - x; val dy = cy - y; val d = hypot(dx, dy)
        flat = d < 1f
        n = if (flat) Point(1f, 0f) else Point(dx / d, dy / d)
        mid = Point((w + x) / 2, (cy + y) / 2)
    }
    private fun far(q: Point) = (q.x - mid.x) * n.x + (q.y - mid.y) * n.y
    /** 접힌 줄에 비춘 자리 */
    fun mirror(q: Point): Point { val d = 2 * far(q); return Point(q.x - d * n.x, q.y - d * n.y) }
    /** 종이에서 아직 누워 있는 부분([turned]가 거짓)이나 넘어간 부분의 꼭짓점들 */
    fun part(turned: Boolean): List<Point> {
        val box = listOf(Point(0f, 0f), Point(w, 0f), Point(w, h), Point(0f, h)); val out = ArrayList<Point>()
        fun inside(d: Float) = if (turned) d >= 0 else d <= 0
        for (i in box.indices) {
            val a = box[i]; val b = box[(i + 1) % 4]; val da = far(a); val db = far(b)
            if (inside(da)) out += a
            if (inside(da) != inside(db)) { val t = da / (da - db); out += Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t) }
        }
        return out
    }
}
