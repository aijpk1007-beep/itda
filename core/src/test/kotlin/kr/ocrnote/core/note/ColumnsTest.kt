package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ColumnsTest {
    private fun line(x: Float, y: Float, w: Float) = PaperBox(x, y, w, 12f)
    private fun two(from: Int, to: Int) = (from until to).flatMap { listOf(line(30f, it * 20f, 150f), line(200f, it * 20f + 3, 150f)) }

    @Test fun plainPageStaysWhole() {
        assertEquals(listOf(PaperBox(0f, 0f, 380f, 600f)), readingParts((2..25).map { line(30f, it * 20f, 320f) }, 380f, 600f))
        assertEquals(1, readingParts(emptyList(), 380f, 600f).size)
    }
    @Test fun readsTitleThenLeftThenRight() {
        val parts = readingParts(listOf(line(60f, 20f, 260f)) + two(3, 20), 380f, 600f)
        assertEquals(3, parts.size)
        assertEquals(380f, parts[0].w); assertEquals(0f, parts[0].y)
        assertTrue(parts[1].x < 30f && parts[1].x + parts[1].w in 180f..200f)
        assertEquals(parts[1].x + parts[1].w, parts[2].x); assertTrue(parts[2].x + parts[2].w >= 350f)
        assertEquals(600f, parts[2].y + parts[2].h)
    }
    @Test fun wideFigureSplitsColumnsInTwo() {
        val parts = readingParts(two(1, 10) + listOf(line(60f, 220f, 260f), line(60f, 240f, 260f)) + two(14, 24), 380f, 600f)
        assertEquals(listOf(false, false, true, false, false), parts.map { it.w == 380f })
        // 빈틈없이 이어진다
        assertEquals(parts[0].y + parts[0].h, parts[2].y); assertEquals(parts[2].y + parts[2].h, parts[3].y)
    }
    @Test fun indentedListIsNotColumns() {
        val l = (1..8).map { line(30f, it * 20f, 100f) } + (10..18).map { line(220f, it * 20f, 100f) }
        assertEquals(1, readingParts(l, 380f, 600f).size)
    }
    @Test fun rowsHoldingBothColumnsAreCut() {
        fun row(y: Float, x: Float, s: String) = s.mapIndexed { i, c -> PdfBox(c.toString(), x + i * 10, y, x + i * 10 + 10, y + 12) }
        val t = ReadText((1..8).map { row(it * 20f, 10f, "왼쪽 단의 글") + row(it * 20f, 200f, "오른쪽 단의 글") })
        assertEquals(16, t.pieces().size); assertEquals(PaperBox(10f, 20f, 70f, 12f), t.pieces().first())
        assertEquals(2, readingParts(t.pieces(), 380f, 300f).size)
    }
}
