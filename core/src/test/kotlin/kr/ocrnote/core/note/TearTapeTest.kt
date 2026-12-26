package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TearTapeTest {
    private val tape = InkPoints(listOf(InkPoint(100f, 50f), InkPoint(300f, 50f)), 0, cover = Washi.DOT)
    private fun tear(x1: Float, y1: Float, x2: Float, y2: Float, whole: Boolean = false, r: Float = 5f) =
        tape.tearTape(20f, InkPoint(x1, y1), InkPoint(x2, y2), r, whole)?.map { p -> p.tapeBox(20f).let { it.x to it.x + it.w } }

    @Test fun rubbedPartIsTornAway() {
        assertEquals(listOf(100f to 145f, 185f to 300f), tear(150f, 50f, 180f, 50f))
        assertEquals(listOf(135f to 300f), tear(100f, 50f, 130f, 50f))
        assertEquals(emptyList<Any>(), tear(90f, 50f, 310f, 50f))
        assertEquals(Washi.DOT, tape.tearTape(20f, InkPoint(200f, 50f), InkPoint(200f, 50f), 5f, false)!!.first().cover)
    }

    @Test fun onlyThePartCrossingTheTapeCounts() {
        assertNull(tear(150f, 70f, 180f, 70f))
        assertNull(tear(80f, 50f, 90f, 50f))
        // 비스듬히 지나가면 띠 높이에 걸친 만큼만 뜯긴다
        val (a, b) = tear(100f, 0f, 200f, 100f)!!
        assertEquals(130f, a.second, .01f); assertEquals(170f, b.first, .01f)
        assertEquals(emptyList<Any>(), tear(200f, 50f, 200f, 50f, whole = true))
    }

    @Test fun coveredWritingIsNotTouched() {
        val cover = listOf(TapeCover(tape, 20f))
        val line = InkPoints(listOf(InkPoint(50f, 50f), InkPoint(350f, 50f)))
        fun hit(x: Float) = line.touchedOutside(cover, 2f, InkPoint(x, 50f), InkPoint(x, 50f), 5f)
        assertFalse(hit(200f)); assertTrue(hit(70f)); assertTrue(hit(330f))
        assertFalse(InkPoints(listOf(InkPoint(200f, 50f))).touchedOutside(cover, 2f, InkPoint(200f, 50f), InkPoint(200f, 50f), 5f))
        assertTrue(line.touchedOutside(emptyList(), 2f, InkPoint(200f, 50f), InkPoint(200f, 50f), 5f))
    }
}
