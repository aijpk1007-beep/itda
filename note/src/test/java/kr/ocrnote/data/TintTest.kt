package kr.ocrnote.data

import kr.ocrnote.ui.note.under
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@org.robolectric.annotation.Config(sdk = [35])
@RunWith(RobolectricTestRunner::class)
class TintTest {
    @Test fun `색과 진하기를 한 수에 담고 되돌린다`() {
        for (c in listOf(0, 3, 7, 0xffa1b2c3.toInt())) for (s in Strength.entries) { val t = Tint.of(c, s); assertEquals(c, Tint.color(t)); assertEquals(s, Tint.strength(t)) }
    }
    @Test fun `진하기가 없던 표시는 보통으로 읽는다`() { for (c in 0..3) { assertEquals(c, Tint.color(c)); assertEquals(Strength.MIDDLE, Tint.strength(c)) } }
    @Test fun `진할수록 고른 색에 가깝다`() {
        val blue = Strength.entries.map { android.graphics.Color.red(Tint.fill(Tint.of(3, it))) }
        assertEquals(blue.sortedDescending(), blue); assertEquals(MARK_FILL[3], Tint.fill(Tint.of(3, Strength.STRONG)))
    }
    @Test fun `새 색이 지나간 자리의 예전 색은 걷힌다`() {
        fun mark(area: String, memo: String = "", style: MarkStyle = MarkStyle.FILL) = Highlight(pageId = "p", style = style, tint = 17, area = area, memo = memo)
        val top = mark("40,100,20,10")
        assertEquals(listOf(10f to 30f, 60f to 50f), mark("10,100,100,10").under(top)!!.boxes.map { it.x to it.w })
        assertNull(mark("42,101,10,9").under(top))
        val far = mark("10,130,100,10"); assertEquals(far, far.under(top))
        for (kept in listOf(mark("42,101,10,9", "외울 것"), mark("42,101,10,9", style = MarkStyle.LINE))) assertTrue(kept.under(top) === kept)
    }
}
