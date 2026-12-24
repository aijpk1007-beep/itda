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
}
