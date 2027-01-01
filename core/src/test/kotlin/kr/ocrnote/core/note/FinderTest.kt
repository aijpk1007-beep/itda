package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FinderTest {
    @Test fun `보는 쪽부터 가까운 쪽으로 읽는다`() {
        assertEquals(listOf(2, 3, 1, 4, 0, 5), nearFirst(6, 2)); assertEquals(listOf(0), nearFirst(1, 9)); assertEquals(emptyList<Int>(), nearFirst(0, 0))
        assertEquals((0 until 40).toSet(), nearFirst(40, 39).toSet()); assertEquals(40, nearFirst(40, 39).size)
    }
    @Test fun `잘라 낸 자리는 쪽 안에 있고 찾은 말을 담는다`() {
        for (b in listOf(PaperBox(0f, 0f, 20f, 12f), PaperBox(340f, 470f, 20f, 10f), PaperBox(20f, 100f, 320f, 14f), PaperBox(170f, 200f, 4f, 4f))) {
            val c = hitCrop(b, 360f, 480f, 4.5f)
            assertTrue(c.x >= 0 && c.y >= 0 && c.x + c.w <= 360.01f && c.y + c.h <= 480.01f)
            assertTrue(c.x <= b.x && c.x + c.w >= b.x + b.w && c.y <= b.y && c.y + c.h >= b.y + b.h); assertEquals(4.5f, c.w / c.h, .01f)
        }
    }
    @Test fun `줄 안에서 찾은 말의 자리를 어림한다`() {
        val b = wordBox(PaperBox(10f, 5f, 100f, 10f), "접지 저항 측정", "저항"); assertEquals(10f + 100f * 3 / 8, b.x, .01f); assertEquals(25f, b.w, .01f)
        assertEquals(PaperBox(10f, 5f, 100f, 10f), wordBox(PaperBox(10f, 5f, 100f, 10f), "접지", "없음"))
    }
    @Test fun `글자마다의 자리를 알면 폭이 다른 글자에도 네모가 맞는다`() {
        // 좁은 점과 넓은 한글이 섞이고 낱말 사이가 벌어진 줄
        fun c(t: String, l: Float, w: Float, y: Float = 50f) = PdfBox(t, l, y, l + w, y + 10)
        val row = listOf(c("1", 10f, 3f), c(".", 13f, 2f), c("접", 40f, 10f), c("지", 50f, 10f), c("저", 70f, 10f), c("항", 80f, 10f), c("접", 100f, 10f), c("지", 110f, 10f)); val line = PaperBox(10f, 50f, 110f, 10f)
        val rows = listOf(listOf(c("접", 10f, 9f, 20f), c("지", 19f, 9f, 20f)), row)
        assertEquals(listOf(PaperBox(70f, 50f, 20f, 10f)), wordBoxes(rows, line, "저항")); assertEquals(listOf(PaperBox(40f, 50f, 50f, 10f)), wordBoxes(rows, line, "접지저항"))
        assertEquals(listOf(40f, 100f), wordBoxes(rows, line, "ㅈㅈ").map { it.x }.let { l -> listOf(l.first(), l.last()) }); assertEquals(2, wordBoxes(rows, line, "접지").size)
        assertEquals(emptyList<PaperBox>(), wordBoxes(rows, line, "없음")); assertEquals(emptyList<PaperBox>(), wordBoxes(rows, PaperBox(10f, 300f, 5f, 5f), "접지")); assertEquals(emptyList<PaperBox>(), wordBoxes(rows, line, " "))
    }
}
