package kr.ocrnote.ui.note

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kr.ocrnote.core.note.Nib
import kr.ocrnote.data.InkTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        assertEquals(12, ink.pens.size)
        assertEquals(Nib.pens.toSet(), kinds(ink))
        ink.press(11, false)
        ink.dropPen()
        assertEquals(11, InkSettings(app).pens.size)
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

    @Test fun eraserTakesOnlyWhatWasChosen() {
        assertFalse(EraseOnly.ALL.takes(InkTool.TAPE))
        assertTrue(EraseOnly.ALL.takes(InkTool.SHAPE))
        assertEquals(listOf(InkTool.HIGHLIGHTER), InkTool.entries.filter(EraseOnly.MARKER::takes))
        assertEquals(listOf(InkTool.TAPE), InkTool.entries.filter(EraseOnly.TAPE::takes))
    }
}
