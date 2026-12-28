package kr.ocrnote.core.note

import kr.itda.core.Ieum
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SpinTest {
    private val all = listOf(Spin.LEFT, Spin.RIGHT, Spin.ACROSS, Spin.DOWN)
    @Test fun `잇달아 한 것은 하나씩 한 것과 같은 자리로 간다`() {
        for (a in all + Spin(angle = 33f) + Spin(true, 100f)) for (b in all + Spin(angle = 250f) + Spin(true, 7f)) { val (x, y) = a.move(3f, 5f, 1f, 1f); val (p, q) = b.move(x, y, 1f, 1f); val (u, v) = a.then(b).move(3f, 5f, 1f, 1f); assertEquals(p, u, .01f, "$a $b"); assertEquals(q, v, .01f, "$a $b") }
    }
    @Test fun `되돌아오는 것과 상하 뒤집기`() {
        assertEquals(Spin(), Spin.LEFT.then(Spin.RIGHT)); assertEquals(Spin(), Spin.ACROSS.then(Spin.ACROSS)); assertEquals(Spin(), Spin.DOWN.then(Spin.DOWN)); assertEquals(Spin(), List(4) { Spin.RIGHT }.fold(Spin()) { a, b -> a.then(b) })
        assertEquals(3f to -5f, Spin.DOWN.move(3f, 5f, 0f, 0f)); assertEquals(-3f to 5f, Spin.ACROSS.move(3f, 5f, 0f, 0f)); assertEquals(-5f to 3f, Spin.RIGHT.move(3f, 5f, 0f, 0f)); assertEquals(0f, Spin.whole(359.999f)); assertEquals(350f, Spin.whole(-10f))
    }
    @Test fun `네모와 그 안의 그림`() {
        assertEquals(80f to 120f, Spin.RIGHT.around(120f, 80f)); assertEquals(120f to 80f, Spin.LEFT.inner(80f, 120f, 9f))
        val s = Spin(angle = 30f); val (w, h) = s.around(150f, 100f); val (a, b) = s.inner(w, h, 1.5f); assertEquals(150f, a, .01f); assertEquals(100f, b, .01f)
    }
    @Test fun `이음에 적고 읽는다`() {
        val i = Ieum("i", "판").with(Thing("a", ThingKind.PHOTO, spin = Spin(true, 90f))).with(Thing("b", ThingKind.PHOTO)); val r = Ieum.read("i", "판", i.body())
        assertEquals(Spin(true, 90f), r["a"]!!.spin); assertTrue(r["b"]!!.spin.plain); assertEquals(i.things, r.things)
        assertEquals(14, i.body().lines().first { it.startsWith("t\tb") }.split('\t').size)
    }
}
