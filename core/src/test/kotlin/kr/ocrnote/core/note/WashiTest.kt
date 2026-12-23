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
    @Test fun `네모는 끈 만큼의 높이를 갖는다`() {
        val drag = InkPoints(listOf(InkPoint(20f, 50f), InkPoint(60f, 80f), InkPoint(140f, 130f)), 0, cover = Washi.FLOWER)
        val mark = marks(drag, 20f, MarkerMode.BOX, emptyList()).single()
        assertEquals(PaperBox(20f, 50f, 120f, 80f), mark.points.tapeBox(mark.width))
        assertEquals(Washi.FLOWER, mark.points.cover)
    }
}
