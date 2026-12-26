package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PhonePaperTest {
    @Test fun `넓은 줄은 쪽에 적힌 대로 긋고 적히지 않은 쪽은 그대로다`() {
        fun lines(data: String?) = buildList { Stationery.LINED.draw(390f, 844f, gapOf(data) ?: LINE) { _, y, _, _ -> add(y) } }
        assertEquals(56f, lines(gapData(WIDE_LINE))[0]); assertEquals(28f, lines(null)[0]); assertEquals(28f, lines("kind=x")[0]); assertEquals(15, lines("gap 56").size)
    }
    @Test fun `다음 줄은 쓰던 줄의 왼쪽에서 한 줄 아래다`() {
        fun box(l: Float, t: Float, b: Float) = InkBox("$l$t", l, t, l + 10, b)
        val row = lastRow(listOf(box(20f, 5f, 26f), box(60f, 40f, 55f), box(80f, 34f, 54f), box(110f, 42f, 57f)), 28f)!!
        assertEquals(60f, row.left); assertEquals(84f, nextLine(row, 28f, true)); assertEquals(85f, nextLine(row, 28f, false)); assertNull(lastRow(emptyList(), 28f))
    }
    @Test fun `오른쪽 끝에 가까이 쓰면 따라오고 종이가 끝나면 멈춘다`() {
        assertEquals(0f, paperShift(200f, 900f, 390f, 30f)); assertEquals(300f - 117f, paperShift(300f, 900f, 390f, 30f), .01f)
        assertEquals(40f, paperShift(350f, 400f, 390f, 30f)); assertEquals(0f, paperShift(350f, 360f, 390f, 30f))
    }
}
