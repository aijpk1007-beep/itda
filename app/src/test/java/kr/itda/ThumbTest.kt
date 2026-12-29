package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.data.Thumb
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.fanAt
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 엄지 버튼: 밀어서 옮기기, 톡 눌러 고르기, 숨는 때 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class ThumbTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private val button get() = c.onNodeWithContentDescription("엄지 버튼")
    private fun open(o: ViewPrefs = Sample.state().prefs, dark: Boolean = false): CalState { val s = Sample.state(o); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }; settle(); return s }
    private fun settle() { repeat(6) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(n: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun slide(x: Float, y: Float, up: Boolean = true) { button.performTouchInput { val u = width / 56f; down(center); repeat(8) { moveBy(Offset(x * u / 8, y * u / 8), 16) }; if (up) up() }; settle() }

    @Test fun `방향으로 탭을 고른다`() {
        assertEquals(-1, fanAt(-20f, -20f, false)); assertEquals(0, fanAt(0f, -130f, false)); assertEquals(2, fanAt(-100f, -90f, false)); assertEquals(4, fanAt(-130f, 10f, false)); assertEquals(4, fanAt(130f, 10f, true)); assertEquals(-1, fanAt(100f, 60f, false))
        // 버튼에서 멀리 밀어도 방향만 본다
        assertEquals(1, fanAt(-120f, -300f, false))
    }
    @Test fun `밀어서 옮기고 되돌아오면 그만둔다`() {
        val s = open(); shot("th-home"); slide(-50f, -120f, up = false); shot("th-fan"); button.performTouchInput { up() }; settle(); assertEquals(1, s.tab); shot("th-cal"); slide(0f, -130f); assertEquals(0, s.tab)
        button.performTouchInput { val u = width / 56f; down(center); repeat(6) { moveBy(Offset(-20 * u, 0f), 16) }; repeat(6) { moveBy(Offset(20 * u, 0f), 16) }; up() }; settle(); assertEquals(0, s.tab); button.assert(hasStateDescription("접힘"))
    }
    @Test fun `톡 누르면 펼친 채로 있고 바깥을 누르면 접힌다`() {
        val s = open(ViewPrefs(order = listOf(4, 2, 0, 1, 3), thumb = Thumb.LEFT), dark = true); button.performClick(); settle(); button.assert(hasStateDescription("펼침")); shot("th-left"); c.onAllNodesWithContentDescription("이음").onLast().performClick(); settle(); assertEquals(4, s.tab)
        button.performClick(); settle(); c.onRoot().performTouchInput { click(Offset(width * .8f, height * .3f)) }; settle(); button.assert(hasStateDescription("접힘")); assertEquals(4, s.tab)
        slide(0f, -130f); assertEquals(4, s.tab); slide(130f, 15f); assertEquals(3, s.tab)
    }
    @Test fun `내려 읽으면 숨고 올리면 나온다`() {
        val s = open(); c.onRoot().performTouchInput { swipeUp(height * .8f, height * .3f, 300) }; settle(); button.assertDoesNotExist(); c.onRoot().performTouchInput { swipeDown(height * .4f, height * .6f, 300) }; settle(); button.assertExists()
        s.sheet = kr.itda.ui.cal.Sheet.Add(s.today); settle(); button.assertDoesNotExist(); s.sheet = null; settle(); button.assertExists(); s.set(s.prefs.copy(thumb = Thumb.OFF)); settle(); button.assertDoesNotExist()
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-240dpi") fun `태블릿에도 있다`() { val s = open(); slide(-90f, -90f, up = false); shot("th-tablet"); button.performTouchInput { up() }; settle(); assertEquals(2, s.tab) }
    @Test fun `고른 자리는 이 기기에 남는다`() { val a = c.activity; ViewPrefs(thumb = Thumb.LEFT).save(a); assertEquals(Thumb.LEFT, ViewPrefs.load(a).thumb); assertEquals(false, ViewPrefs.dump(a).has("thumb")) }
}
