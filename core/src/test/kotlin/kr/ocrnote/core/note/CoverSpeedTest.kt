package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** 가리개가 많은 쪽에서 지우개가 한 번 움직이는 계산. 0.1.41까지의 계산과 답이 같아야 한다 */
class CoverSpeedTest {
    private class OldCover(points: InkPoints, width: Float) {
        private val box = points.tapeBox(width); private val turn = points.tapeTurn(); private val o = points.tapeCentre()
        fun holds(p: InkPoint) = box.containsPoint(p.around(o, -turn))
    }
    private fun InkPoints.before(covers: List<OldCover>, width: Float, from: InkPoint, to: InkPoint, radius: Float): Boolean {
        fun hidden(p: InkPoint) = covers.any { it.holds(p) }
        val paths = if (figure?.breaks?.isNotEmpty() == true) contours() else listOf(samples)
        for (path in paths) {
            var run = ArrayList<InkPoint>()
            fun hit() = run.isNotEmpty() && eraseInk(copy(samples = run, figure = null), width, from, to, radius, whole = true) != null
            for (i in path.indices) {
                val a = path[max(0, i - 1)]
                val b = path[i]
                // 형광펜처럼 점이 둘뿐인 획도 가운데가 덮였는지 보도록 잘게 나눈다
                val steps = max(1, ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / 6f).toInt())
                for (s in 1..steps) {
                    val k = s / steps.toFloat()
                    val p = if (s == steps) b else a.copy(x = a.x + (b.x - a.x) * k, y = a.y + (b.y - a.y) * k)
                    if (!hidden(p)) run.add(p) else { if (hit()) return true; run = ArrayList() }
                }
            }
            if (hit()) return true
        }
        return false
    }

    @Test fun `멀리 있는 획을 빼도 답이 같고 훨씬 빠르다`() {
        val r = Random(5)
        val tapes = List(18) { val x = r.nextFloat() * 400; val y = r.nextFloat() * 500; InkPoints(listOf(InkPoint(x, y), InkPoint(x + 60 + r.nextFloat() * 120, y + if (it % 3 == 0) 20f else 0f))) }
        val covers = tapes.map { TapeCover(it, 20f) }; val old = tapes.map { OldCover(it, 20f) }
        val lines = List(120) { k -> val x = r.nextFloat() * 400; val y = r.nextFloat() * 600
            InkPoints(List(if (k % 9 == 0) 2 else 150) { i -> InkPoint(x + i * if (k % 9 == 0) 150f else 1.1f, y + 60 * sin(i * .11f + k), .5f, 8) }, nib = if (k % 2 == 0) Nib.FOUNTAIN else Nib.CALLIGRAPHY) }
        val moves = List(60) { val x = r.nextFloat() * 550; val y = r.nextFloat() * 700; InkPoint(x, y) to InkPoint(x + r.nextFloat() * 12, y + r.nextFloat() * 12) }
        fun <T> run(f: (InkPoints, Pair<InkPoint, InkPoint>) -> T): Pair<List<T>, Double> { var out = emptyList<T>(); var ms = 0.0
            repeat(3) { val t = System.nanoTime(); out = moves.flatMap { m -> lines.map { f(it, m) } }; ms = (System.nanoTime() - t) / 1e6 / moves.size }; return out to ms }
        for (radius in listOf(6f, 24f)) {
            val (a, was) = run { l, m -> l.before(old, 3f, m.first, m.second, radius) }
            val (b, now) = run { l, m -> l.touchedOutside(covers, 3f, m.first, m.second, radius) }
            assertEquals(a, b); println("COVER 반지름 $radius 한 번 움직일 때 ${"%.2f".format(was)}ms -> ${"%.3f".format(now)}ms, 닿음 ${a.count { it }}")
        }
    }
}
