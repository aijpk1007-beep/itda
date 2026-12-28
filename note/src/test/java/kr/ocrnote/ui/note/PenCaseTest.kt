package kr.ocrnote.ui.note

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kr.ocrnote.core.note.Nib
import kr.ocrnote.data.InkTool
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PenCaseTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun kinds(ink: InkSettings) = ink.pens.filter { !it.laser && it.brush.tool == InkTool.PEN }.map { it.brush.nib }.toSet()

    @Test fun firstCaseHoldsEveryKindAndDroppedPensStayAway() {
        val ink = InkSettings(app)
        assertEquals(11, ink.pens.size)
        assertEquals(Nib.pens.toSet(), kinds(ink))
        ink.press(10, false)
        ink.dropPen()
        assertEquals(10, InkSettings(app).pens.size)
    }

    // 0.1.6에서 쓰던 필통: 있던 펜은 그대로 두고 없는 종류만 뒤에 붙인다.
    @Test fun oldCaseKeepsItsPensAndGainsMissingKinds() {
        val ink = InkSettings(app)
        ink.press(0, false)
        ink.applyBrush(ink.brush.copy(color = 0xff123456.toInt()))
        val before = ink.pens.take(4)
        app.getSharedPreferences("ink", 0).edit().remove("allKinds").putInt("case0.count", 4).commit()
        val old = InkSettings(app)
        assertEquals(before, old.pens.take(4))
        assertEquals(Nib.pens.toSet(), kinds(old))
        // 다른 필통은 손대지 않는다
        assertEquals(ink.cases.drop(1), old.cases.drop(1))
    }

    // 마커가 든 필통으로 새 판을 열면 마커만 빠지고, 다른 펜과 쥔 펜은 그대로다. 마커를 쥐고 있었으면 사인펜을 쥔다
    @Test fun markerLeavesTheCaseAlone() {
        val prefs = app.getSharedPreferences("ink", 0)
        fun old(held: Int): InkSettings { prefs.edit().clear().commit(); val ink = InkSettings(app); ink.press(3, false); ink.applyBrush(ink.brush.copy(color = 0xff123456.toInt()))
            prefs.edit().putString("case0.2.nib", "MARKER").putInt("penAt", held).commit(); if (held == 2) prefs.edit().putString("last.nib", "MARKER").putBoolean("last.marker", false).commit(); return ink }
        for (held in listOf(3, 2)) {
            val was = old(held).pens.toList(); val now = InkSettings(app)
            assertEquals(was.filterIndexed { i, _ -> i != 2 }, now.pens)
            if (held == 3) assertEquals(was[3], now.pen) else { assertEquals(Nib.SIGN, now.pen!!.brush.nib); assertEquals(now.pen!!.brush, now.brush) }
            val again = InkSettings(app); assertEquals(now.pens, again.pens); assertEquals(now.penAt, again.penAt)
        }
    }

    // 0.1.7까지 고른 '전부'는 가리개까지 켜진 것으로, 하나만 고른 것은 그대로 읽는다
    @Test fun eraserKindsAreToggledOneByOne() {
        val prefs = app.getSharedPreferences("ink", 0)
        assertEquals(Erase.entries.toSet(), InkSettings(app).erases)
        prefs.edit().putString("eraseOnly", "ALL").commit()
        assertEquals(Erase.entries.toSet(), InkSettings(app).erases)
        prefs.edit().putString("eraseOnly", "MARKER").commit()
        val ink = InkSettings(app)
        assertEquals(setOf(Erase.MARKER), ink.erases)
        ink.toggleErase(Erase.MARKER)
        assertEquals(setOf(Erase.MARKER), ink.erases)
        ink.toggleErase(Erase.TAPE)
        assertEquals(setOf(Erase.MARKER, Erase.TAPE), InkSettings(app).erases)
        assertEquals(Erase.PEN, Erase.of(InkTool.SHAPE))
    }

    // 에어 커맨드에서 펜 종류를 골라도 필통의 다른 펜이 바뀌지 않는다
    @Test fun takingAKindLeavesTheCaseAlone() {
        val ink = InkSettings(app); val before = ink.pens
        ink.press(3, false); assertEquals(InkTool.HIGHLIGHTER, ink.brush.tool)
        ink.take(Nib.PENCIL)
        assertEquals(Nib.PENCIL, ink.brush.nib); assertEquals(before, ink.pens); assertEquals(Nib.PENCIL, ink.pen!!.brush.nib)
        // 필통에 없는 종류는 쓰던 색으로 쥐기만 한다
        ink.dropPen(); val less = ink.pens; ink.press(0, false); val color = ink.brush.color
        ink.take(Nib.PENCIL)
        assertEquals(less, ink.pens); assertEquals(-1, ink.penAt); assertEquals(Nib.PENCIL, ink.brush.nib); assertEquals(color, ink.brush.color)
    }

    // 종류마다 쓰던 굵기를 따로 기억한다
    @Test fun eachKindKeepsItsOwnWidth() {
        val ink = InkSettings(app); ink.press(0, false); ink.applyBrush(ink.brush.copy(color = 0xff123456.toInt()))
        ink.take(Nib.CALLIGRAPHY); assertEquals(-1, ink.penAt); assertEquals(.6f, ink.brush.mm, .01f); ink.applyBrush(ink.brush.withMm(1.3f))
        ink.take(Nib.SIGN); assertEquals(.5f, ink.brush.mm, .01f); ink.applyBrush(ink.brush.withMm(.8f))
        ink.take(Nib.CALLIGRAPHY); assertEquals(1.3f, ink.brush.mm, .01f)
        val again = InkSettings(app); again.take(Nib.SIGN); assertEquals(.8f, again.brush.mm, .01f)
    }
}
