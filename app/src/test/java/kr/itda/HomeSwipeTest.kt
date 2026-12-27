package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home을 손으로 밀어 넘기기. 큰 날짜는 하루, 요일 줄은 한 주, 나머지는 오늘과 노트와 이음 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class HomeSwipeTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026, 12, 22)
    private fun open(dark: Boolean = false): CalState {
        val s = Sample.state(); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(name: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun side(s: CalState) = if (s.prefs.homeTies) 2 else if (s.prefs.homeNotes) 1 else 0
    private fun at(m: SemanticsMatcher): Rect = c.onAllNodes(m).onFirst().fetchSemanticsNode().boundsInRoot
    /** 화면 폭의 [k]만큼 천천히 민다 */
    private fun drag(from: Offset, k: Float, up: Boolean = true) {
        c.onRoot().performTouchInput { down(from); repeat(20) { moveBy(Offset(width * k / 20, 0f), 25) }; if (up) { advanceEventTime(200); up() } }; if (up) settle() else c.waitForIdle()
    }
    private fun word(t: String) = c.onNode(hasText(t) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected) and hasAnySibling(hasText("노트") or hasText("이음")))

    @Test fun `아래를 밀면 세 쪽이 넘어가고 조금 밀면 돌아온다`() {
        val s = open(); val y = at(hasText("메모 적기")).center.y; val w = c.onRoot().fetchSemanticsNode().size.width
        shot("sw-today"); word("오늘").assertIsSelected()
        drag(Offset(w * .8f, y), -.2f); assertEquals(0, side(s))
        drag(Offset(w * .9f, y), -.35f, up = false); shot("sw-half"); c.onRoot().performTouchInput { moveBy(Offset(-width * .3f, 0f)); advanceEventTime(200); up() }; settle()
        assertEquals(1, side(s)); assertEquals(today, s.home); word("노트").assertIsSelected(); shot("sw-note")
        drag(Offset(w * .9f, at(hasText("오늘 일정에 쓸 것")).center.y), -.7f); assertEquals(2, side(s)); shot("sw-tie")
        // 끝에서 더 밀어도 그대로다
        drag(Offset(w * .9f, at(hasText("오늘의 판")).center.y), -.7f); assertEquals(2, side(s))
        drag(Offset(w * .1f, at(hasText("오늘의 판")).center.y), .7f); assertEquals(1, side(s))
        // 짧아도 빠르게 튕기면 넘어간다
        c.onRoot().performTouchInput { swipe(Offset(width * .4f, height * .5f), Offset(width * .7f, height * .5f), 70) }; settle(); assertEquals(0, side(s)); assertEquals(today, s.home)
    }

    @Test fun `글자를 누르거나 밖에서 바꿔도 따라간다`() {
        val s = open(); word("이음").performClick(); settle(); assertEquals(2, side(s)); word("이음").assertIsSelected(); c.onNodeWithText("안 이은 노트").assertExists()
        word("오늘").performClick(); settle(); assertEquals(0, side(s)); c.onNodeWithText("안 이은 노트").assertDoesNotExist()
        c.runOnIdle { s.set(s.prefs.copy(homeNotes = true)) }; settle(); assertEquals(1, side(s)); word("노트").assertIsSelected(); c.onNodeWithText("이어 보기").assertIsDisplayed()
        // 다른 탭에 다녀와도 그 쪽이다
        c.runOnIdle { s.tab = 1 }; settle(); c.runOnIdle { s.tab = 0 }; settle(); assertEquals(1, side(s)); c.onNodeWithText("이어 보기").assertIsDisplayed()
    }

    @Test fun `큰 날짜는 하루 요일 줄은 한 주만 넘긴다`() {
        val s = open(); val big = at(hasText("12월 화요일")); val week = at(hasContentDescription("날짜 줄")); val w = week.width
        drag(Offset(w * .6f, big.center.y), -.4f); assertEquals(today.plusDays(1), s.home); assertEquals(0, side(s)); shot("sw-day")
        drag(Offset(w * .2f, big.center.y), .4f); assertEquals(today, s.home)
        drag(Offset(w * .6f, big.center.y), -.06f); assertEquals(today, s.home)
        drag(Offset(w * .9f, week.center.y), -.7f); assertEquals(today.plusDays(7), s.home); assertEquals(0, side(s))
        drag(Offset(w * .1f, week.center.y), .7f); assertEquals(today, s.home); assertEquals(0, side(s))
    }

    @Test fun `옆으로 밀리는 줄은 저만 움직인다`() {
        val s = open(); word("노트").performClick(); settle(); val w = c.onRoot().fetchSemanticsNode().size.width
        val y = at(hasText("이어 쓰기")).center.y; val x = at(hasText("이어 쓰기")).left
        repeat(4) { drag(Offset(w * .9f, y), -.8f); assertEquals(1, side(s)) }
        assertTrue(c.onAllNodesWithText("이어 쓰기").fetchSemanticsNodes().none { it.boundsInRoot.left == x && it.boundsInRoot.width > 0 })
        // 폴더가 적어 다 보이는 줄에서는 쪽이 넘어간다
        c.onRoot().performTouchInput { swipe(Offset(width * .5f, height * .8f), Offset(width * .5f, height * .5f), 600) }; settle()
        drag(Offset(w * .9f, at(hasText("업무") and hasClickAction()).center.y), -.7f); assertEquals(2, side(s))
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `가로 태블릿은 오른쪽만 넘어간다`() {
        val s = open(); val w = c.onRoot().fetchSemanticsNode().size.width; val y = at(hasText("오늘 일정에 쓸 것")).center.y
        drag(Offset(w * .95f, y), -.5f); assertTrue(s.prefs.homeTies); c.onNodeWithText("오늘의 판").assertIsDisplayed(); c.onNodeWithText("메모 적기").assertIsDisplayed(); shot("sw-tablet")
        drag(Offset(w * .28f, at(hasText("메모 적기")).center.y), -.2f); assertTrue(s.prefs.homeTies); assertEquals(today, s.home)
        drag(Offset(w * .45f, at(hasText("오늘의 판")).center.y), .5f); assertEquals(false, s.prefs.homeTies)
    }

    @Test fun `어두운 화면의 점`() { open(true); shot("sw-dark") }

    @Test fun `설정 맨 아래에 앱 버전이 있다`() {
        val s = open(); c.runOnIdle { s.setting = kr.itda.ui.cal.SetTab.ALL }; settle()
        c.onNodeWithText("앱 버전").performScrollTo().assertIsDisplayed(); shot("sw-version")
        val name = c.activity.packageManager.getPackageInfo(c.activity.packageName, 0).versionName
        c.onNodeWithText(name ?: "알 수 없음").assertIsDisplayed()
    }
}
