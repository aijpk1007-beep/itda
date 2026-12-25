package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DrawerTest {
    private fun inside(l: List<PaperBox>) = l.forEach { assertTrue(it.x >= 0 && it.y >= 0 && it.x + it.w <= 595.1f && it.y + it.h <= 842.1f, "$it") }

    @Test fun `한 장은 누른 곳이 가운데이고 쪽 밖으로 나가지 않는다`() {
        val a = arrange(listOf(PhotoShape(1.5f)), InkPoint(300f, 400f), 595f, 842f).single()
        assertEquals(300f, a.x + a.w / 2, .1f); assertEquals(400f, a.y + a.h / 2, .1f); assertEquals(1.5f, a.w / a.h, .01f)
        inside(arrange(listOf(PhotoShape(.4f)), InkPoint(0f, 0f), 595f, 842f)); inside(arrange(listOf(PhotoShape(0f)), InkPoint(900f, 900f), 595f, 842f))
        assertEquals(100f, arrange(listOf(PhotoShape(1f, 200)), InkPoint(300f, 400f), 595f, 842f).single().w)
    }

    @Test fun `여러 장은 줄마다 높이가 같고 겹치지 않는다`() {
        for (n in 2..10) {
            val l = arrange(List(n) { PhotoShape(if (it % 2 == 0) 1.5f else .67f) }, InkPoint(300f, 400f), 595f, 842f); assertEquals(n, l.size); inside(l)
            for (i in l.indices) for (j in 0 until i) { val a = l[i]; val b = l[j]; assertTrue(a.x >= b.x + b.w || b.x >= a.x + a.w || a.y >= b.y + b.h || b.y >= a.y + a.h) }
        }
        val four = arrange(List(4) { PhotoShape(1f) }, InkPoint(300f, 400f), 595f, 842f); assertEquals(four[0].y, four[1].y); assertTrue(four[2].y > four[1].y); assertEquals(four[2].h, four[3].h)
        inside(arrange(List(40) { PhotoShape(.7f) }, InkPoint(300f, 400f), 595f, 842f))
    }

    @Test fun `두른 칸을 고른다`() {
        val cells = List(8) { PaperBox((it % 4) * 100f, (it / 4) * 100f, 94f, 94f) }
        fun loop(x: Float, y: Float, r: Float, b: Float) = listOf(InkPoint(x, y), InkPoint(r, y), InkPoint(r, b), InkPoint(x, b))
        assertEquals(listOf(0, 1), roped(loop(-5f, -5f, 210f, 96f), cells))
        // 살짝 걸친 칸은 빼고, 절반 가까이 든 칸은 넣는다
        assertEquals(listOf(0), roped(loop(-5f, -5f, 120f, 96f), cells)); assertEquals(listOf(0, 1, 4, 5), roped(loop(-5f, -5f, 170f, 160f), cells))
        assertEquals(listOf(2), roped(loop(220f, 20f, 260f, 50f), cells)); assertEquals(emptyList<Int>(), roped(loop(220f, 20f, 222f, 22f), cells)); assertEquals(emptyList<Int>(), roped(loop(500f, 500f, 700f, 700f), cells))
    }
}
