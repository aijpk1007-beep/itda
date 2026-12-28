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

    @Test fun `덮인 곳은 남기고 보이는 곳만 자른다`() {
        val cover = listOf(TapeCover(tape, 20f)); val line = InkPoints(List(61) { InkPoint(50f + it * 5, 50f, .5f, 4) }, nib = Nib.BALL)
        val box = tape.tapeBox(20f)
        // 가리개 왼쪽 끝에 걸쳐 지운다. 잘린 뒤쪽 조각은 가리개가 시작하는 곳부터 이어진다
        val cut = line.eraseOutside(cover, 2f, InkPoint(box.x - 5, 50f), InkPoint(box.x + 40, 50f), 10f)!!
        assertEquals(2, cut.size); assertEquals(box.x, cut[1].samples.first().x, 3f); assertEquals(350f, cut[1].samples.last().x, .01f)
        assertTrue(cut[0].samples.last().x < box.x - 14)
        assertNull(line.eraseOutside(cover, 2f, InkPoint(200f, 50f), InkPoint(210f, 50f), 5f))
        assertNull(line.eraseOutside(cover, 2f, InkPoint(200f, 200f), InkPoint(210f, 200f), 5f))
        // 가리개가 멀면 그냥 지운 것과 같은 자리가 잘린다
        val far = line.eraseOutside(listOf(TapeCover(tape.copy(samples = tape.samples.map { it.copy(y = 500f) }), 20f)), 2f, InkPoint(200f, 50f), InkPoint(210f, 50f), 5f)!!
        val plain = eraseInk(line, 2f, InkPoint(200f, 50f), InkPoint(210f, 50f), 5f, false)!!
        assertEquals(plain.size, far.size); assertEquals(plain[0].samples.last().x, far[0].samples.last().x, .1f); assertEquals(plain[1].samples.first().x, far[1].samples.first().x, .1f)
    }
}
