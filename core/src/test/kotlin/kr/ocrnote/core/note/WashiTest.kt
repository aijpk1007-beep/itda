package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class WashiTest {
    private fun tape(cover: Washi) = InkPoints(listOf(InkPoint(20f, 50f), InkPoint(140f, 50f)), 0, cover = cover)

    @Test fun `무늬는 저장했다가 그대로 읽는다`() {
        for (cover in Washi.entries) assertEquals(tape(cover), decodeInk(encodeInk(tape(cover))))
        val brush = InkPoints(listOf(InkPoint(1f, 2f), InkPoint(3f, 4f)), nib = Nib.CALLIGRAPHY, angle = 30)
        assertEquals(brush, decodeInk(encodeInk(brush)))
    }
    @Test fun `예전에 붙인 가리개는 저장 모양이 같고 빗금으로 보인다`() {
        val old = InkPoints(listOf(InkPoint(20f, 50f), InkPoint(140f, 50f)), 0)
        assertEquals(Washi.STRIPE, decodeInk(encodeInk(old)).cover)
    }
    @Test fun `톱니는 자리 밖으로 나가지 않는다`() {
        val torn = tape(Washi.DOT).tornTape(24f)
        assertEquals(PaperBox(20f, 38f, 120f, 24f), tape(Washi.DOT).tapeBox(24f))
        assertTrue(torn.all { it.x in 20f..140f && it.y in 38f..62.01f })
        assertTrue(torn.count { it.x > 20f && it.x < 140f } >= 6)
    }
    @Test fun `무늬는 가리개 전체를 채운다`() {
        val box = PaperBox(20f, 38f, 120f, 24f)
        for (cover in Washi.entries) {
            val shapes = cover.inks(box).first().shapes
            assertTrue(shapes.isNotEmpty(), cover.name)
            assertTrue(shapes.minOf { s -> s.minOf { it.x } } < 34f && shapes.maxOf { s -> s.maxOf { it.x } } > 126f, cover.name)
            assertTrue(shapes.minOf { s -> s.minOf { it.y } } < 48f && shapes.maxOf { s -> s.maxOf { it.y } } > 52f, cover.name)
        }
    }
    @Test fun `세로와 비스듬한 띠도 놓인 자리로 가리고 뜯는다`() {
        val up = marks(InkPoints(listOf(InkPoint(50f, 140f), InkPoint(52f, 20f)), 0), 24f, MarkerMode.STRAIGHT, emptyList()).single().points
        assertEquals(90f, up.tapeTurn(), .01f)
        val box = up.tapeAround(24f)
        assertEquals(38f, box.x, .01f); assertEquals(20f, box.y, .01f); assertEquals(24f, box.w, .01f); assertEquals(120f, box.h, .01f)
        assertTrue(up.tapeHolds(24f, InkPoint(50f, 30f))); assertFalse(up.tapeHolds(24f, InkPoint(80f, 80f)))
        assertTrue(TapeCover(up, 24f).holds(InkPoint(50f, 130f)))
        // 가운데를 문지르면 위아래 두 조각이 남는다
        val parts = up.tearTape(24f, InkPoint(20f, 80f), InkPoint(80f, 80f), 10f, false)!!
        assertEquals(listOf(50f, 50f), parts.map { it.tapeAround(24f).h }.map { Math.round(it).toFloat() })
        assertNull(up.tearTape(24f, InkPoint(100f, 20f), InkPoint(100f, 140f), 10f, false))
        val lean = marks(InkPoints(listOf(InkPoint(0f, 0f), InkPoint(100f, 100f)), 0), 20f, MarkerMode.STRAIGHT, emptyList()).single().points
        assertEquals(45f, lean.tapeTurn(), .01f); assertTrue(lean.tapeHolds(20f, InkPoint(90f, 92f))); assertFalse(lean.tapeHolds(20f, InkPoint(90f, 10f)))
    }
    @Test fun `네모는 끈 만큼의 높이를 갖는다`() {
        val drag = InkPoints(listOf(InkPoint(20f, 50f), InkPoint(60f, 80f), InkPoint(140f, 130f)), 0, cover = Washi.FLOWER)
        val mark = marks(drag, 20f, MarkerMode.BOX, emptyList()).single()
        assertEquals(PaperBox(20f, 50f, 120f, 80f), mark.points.tapeBox(mark.width))
        assertEquals(Washi.FLOWER, mark.points.cover)
    }
}
