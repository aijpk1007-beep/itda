package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.math.hypot

class FoldTest {
    private fun area(l: List<Point>) = kotlin.math.abs(l.indices.sumOf { i -> val a = l[i]; val b = l[(i + 1) % l.size]; (a.x * b.y - b.x * a.y).toDouble() } / 2)
    @Test fun startsFlatAndEndsTurned() {
        val a = Fold(100f, 150f, true, 100f, 150f); assertTrue(a.flat)
        val z = Fold(100f, 150f, true, -100f, 150f)
        assertEquals(0f, z.mid.x, .01f); assertEquals(15000.0, area(z.part(true)), 1.0); assertEquals(0.0, area(z.part(false)), 1.0)
        assertEquals(-100f, z.mirror(Point(100f, 0f)).x, .01f)
    }
    @Test fun partsCoverThePaperOnce() {
        for (low in listOf(true, false)) for (x in listOf(80f, 20f, -40f)) for (y in listOf(10f, 90f, 150f)) {
            val f = Fold(100f, 150f, low, x, y)
            assertEquals(15000.0, area(f.part(true)) + area(f.part(false)), 2.0)
            // 모서리는 놓은 자리로 오고, 책등의 위아래 끝은 넘어가지 않는다
            val c = f.mirror(Point(100f, if (low) 150f else 0f)); assertEquals(f.p.x, c.x, .1f); assertEquals(f.p.y, c.y, .1f)
            for (e in listOf(0f, 150f)) assertTrue((0f - f.mid.x) * f.n.x + (e - f.mid.y) * f.n.y <= .6f, "$low $x $y $e")
            assertTrue(hypot(f.p.x, f.p.y - if (low) 150f else 0f) <= 100.1f)
        }
    }
}
