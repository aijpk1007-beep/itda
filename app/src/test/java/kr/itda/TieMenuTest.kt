package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.LocalDateTime
import kr.itda.core.Tie
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 날짜 줄, 달력의 이음, 이음 카드 메뉴 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h800dp-port-420dpi")
class TieMenuTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private val xmas = LocalDate.of(2026, 12, 25)
    private fun open(s: CalState = Sample.state(), tab: Int = 0): CalState { c.setContent { ItdaTheme(false) { App(s) { s.now } } }; s.tab = tab; c.waitForIdle(); return s }
    private fun shot(name: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tapText(t: String) { c.onNodeWithText(t).performClick(); c.waitForIdle() }
    private fun hold(m: SemanticsMatcher) { c.onAllNodes(m).onFirst().performTouchInput { longClick() }; c.waitForIdle() }
    private fun strip(k: Float) { c.onNodeWithContentDescription("날짜 줄").performTouchInput { down(center); repeat(10) { moveBy(Offset(width * .045f * k, 0f)) }; up() }; c.waitForIdle() }

    @Test fun `날짜 줄은 한 주씩 넘어가고 고른 날이 따라간다`() {
        val s = open(); assertEquals(LocalDate.of(2026, 12, 22), s.today)
        for (d in 21..27) c.onNodeWithContentDescription("12월 ${d}일 보기").assertIsDisplayed()
        s.select(LocalDate.of(2026, 12, 24)); c.waitForIdle()
        strip(-1f); assertEquals(LocalDate.of(2026, 12, 31), s.home); shot("w-next")
        strip(1f); assertEquals(s.today, s.home)
        strip(1f); assertEquals(LocalDate.of(2026, 12, 15), s.home)
        c.onAllNodesWithText("오늘로").onFirst().performClick(); c.waitForIdle(); assertEquals(s.today, s.home)
        c.onNodeWithContentDescription("12월 22일 보기").assertIsDisplayed().assertIsSelected()
        s.select(LocalDate.of(2027, 3, 3)); c.waitForIdle(); c.onNodeWithContentDescription("3월 3일 보기").assertIsDisplayed().assertIsSelected()
    }

    @Test fun `메인탭을 펼치면 이름이 다 보인다`() {
        open(); tapText("Home"); shot("w-tabs")
        val name = c.onNodeWithText("Viewer").fetchSemanticsNode().boundsInRoot; val pill = c.onNodeWithText("12월 화요일").fetchSemanticsNode().boundsInRoot
        assertTrue("$name $pill", name.bottom < pill.top)
        c.onNodeWithContentDescription("Calendar").performClick(); c.waitForIdle(); c.onNodeWithContentDescription("보기 설정").assertExists()
    }

    @Test fun `빈 날 문구는 한 번만 나온다`() {
        val s = Sample.state(ViewPrefs()); s.events = emptyList(); s.memos = emptyList(); open(s)
        c.onNodeWithText("아직 적은 일정이 없어요.").assertDoesNotExist(); c.onNodeWithText("오늘은 적어 둔 일정이 없어요.", substring = true).assertExists()
        c.onAllNodesWithText("크리스마스 연휴", substring = true).onFirst().assertExists()
        s.select(LocalDate.of(2026, 12, 23)); c.waitForIdle(); c.onNodeWithText("적어 둔 일정이 없어요").assertExists()
    }

    @Test fun `달력에서 그날의 이음을 보고 푼다`() {
        val s = open(tab = 1); s.tie(s.memo("n3")!!, Target(day = xmas)); s.tie(s.memo("n2")!!, Target(day = xmas)); s.notice = null
        s.select(xmas); s.band = true; c.waitForIdle()
        c.onNodeWithContentDescription("12월 25일 금요일, 일정 1개, 이음 2개").assertExists(); shot("w-band")
        c.onNodeWithText("이음").assertExists(); c.onNodeWithText("시간이 정해진 일정이 없어요").assertDoesNotExist()
        hold(hasText("오늘 메모") and hasClickAction()); shot("w-menu")
        tapText("이음 풀기"); assertEquals(1, s.ties(Target(day = xmas)).size); tapText("되돌리기"); assertEquals(2, s.ties(Target(day = xmas)).size)
        assertEquals(2, s.prefs.tieHints); c.onNodeWithText("꾹 누르면 옮기거나 풀 수 있어요").assertDoesNotExist()
        s.show(Mode.LIST); shot("w-list"); s.show(Mode.WEEK); shot("w-week")
    }

    @Test fun `꾹 눌러 다른 날로 옮긴다`() {
        val s = open(); s.links = listOf(Tie("t1", "없는노트", null, 0, "설비 정리", false, 1, day = s.today)); c.waitForIdle()
        hold(hasText("설비 정리") and hasClickAction()); tapText("다른 날이나 일정으로 옮기기"); c.onNodeWithText("어디로 옮길까요").assertExists()
        c.onAllNodes(hasText("내일") and hasClickAction()).onLast().performClick(); c.waitForIdle(); tapText("옮기기")
        assertEquals(listOf(s.today.plusDays(1)), s.links.map { it.day }); tapText("되돌리기"); assertEquals(listOf(s.today), s.links.map { it.day })
    }

    @Test fun `자료 창에서 이어 둔 것을 끄고 켠다`() {
        val s = open(); val t = Target(day = s.today); s.tie(s.memo("n3")!!, t); s.notice = null; s.sheet = Sheet.Attach(t); shot("w-attach")
        val name = s.memo("n3")!!.title
        c.onNodeWithContentDescription("$name 이음 풀기").performClick(); c.waitForIdle(); assertTrue(s.ties(t).isEmpty()); assertNotNull(s.sheet)
        c.onNodeWithContentDescription("$name 다시 잇기").performClick(); c.waitForIdle(); assertEquals(1, s.ties(t).size)
    }
}
