package kr.itda

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.core.Todo
import kr.itda.core.threeTwo
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h800dp-port-420dpi")
class SoonScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun open(s: CalState = Sample.state(), dark: Boolean = false, calm: Boolean = true): CalState { s.greeted = calm; c.setContent { ItdaTheme(dark) { App(s) { s.now } } }; if (calm) c.waitForIdle(); return s }
    private fun shot(n: String) { c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$n.png") }
    /** 지금 보이는 카드의 말 */
    private fun card() = c.onNode(SemanticsMatcher("곧 카드") { it.config.getOrNull(SemanticsProperties.StateDescription).orEmpty().contains("개 가운데") })
    private fun words() = card().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    private fun count() = card().fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private fun tap(t: String) { c.onNodeWithContentDescription(t).performClick(); c.waitForIdle() }

    @Test fun `처음 열 때 점이 떨어지고 한 바퀴를 돈 뒤 가까운 일에서 멎는다`() { c.mainClock.autoAdvance = false; open(calm = false)
        for (t in listOf(100, 300, 300, 200, 300, 400)) { c.mainClock.advanceTimeBy(t.toLong()); shot("sn-drop${(++n)}") }; assertEquals("전기설비 점검 20분 뒤 10:00", words())
        c.mainClock.advanceTimeBy(2300); assertEquals("점심 식사 2시간 20분 뒤 12:00", words()); c.mainClock.advanceTimeBy(30_000); assertEquals("전기설비 점검 20분 뒤 10:00", words()) }
    private var n = 0
    @Test fun `넘겨 보고 눌러서 연다`() { val s = open(); assertEquals("7개 가운데 1번째", count()); card().performTouchInput { swipeLeft() }; c.waitForIdle(); assertEquals("점심 식사 2시간 20분 뒤 12:00", words()); card().performClick(); c.waitForIdle(); assertEquals(1, s.tab) }
    @Test fun `다가오면 바뀌고 끝나면 지난 알림으로 간다`() { val s = open(); s.tick(Sample.now.withHour(9).withMinute(55)); c.waitForIdle(); assertEquals("전기설비 점검 5분 뒤 10:00", words()); shot("sn-near"); s.tick(Sample.now.withHour(11).withMinute(59)); c.waitForIdle(); assertEquals("전기설비 점검 지금 12:00까지", words()); shot("sn-now")
        s.tick(Sample.now.withHour(12).withMinute(0)); c.waitForIdle(); assertTrue(words().startsWith("점심 식사 지금")); assertEquals("7개 가운데 1번째", count()); shot("sn-next"); tap("지난 알림"); c.onNodeWithText("모두 지우기").assertIsDisplayed(); c.onNodeWithContentDescription("전기설비 점검 지우기").assertIsDisplayed(); shot("sn-past")
        tap("전기설비 점검 지우기"); c.onNodeWithContentDescription("전기설비 점검 지우기").assertDoesNotExist(); c.onNodeWithText("되돌리기").performClick(); c.waitForIdle(); c.onNodeWithContentDescription("전기설비 점검 지우기").assertIsDisplayed()
        c.onNodeWithText("모두 지우기").performClick(); c.waitForIdle(); c.onNodeWithText("지난 알림이 없어요").assertIsDisplayed(); shot("sn-past-none"); tap("지난 알림 닫기"); c.onNodeWithText("지난 알림이 없어요").assertDoesNotExist() }
    @Test fun `할 일과 밤 근무`() { val s = Sample.state(ViewPrefs(plans = listOf(threeTwo(LocalDate.of(2026, 12, 21))))); s.events = emptyList(); s.todos = listOf(Todo("a", "전화하기", s.today), Todo("b", "장보기", s.today)); open(s); assertTrue(words().startsWith("야간근무")); shot("sn-night"); card().performTouchInput { swipeLeft() }; c.waitForIdle(); assertTrue(words(), words().startsWith("할 일 2개 오늘")) ; shot("sn-todo"); card().performClick(); c.waitForIdle(); assertTrue(s.dayCard) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `태블릿에서도 카드 밑에 지난 알림이 열린다`() { open(); tap("지난 알림"); shot("sn-past-tab") }
    @Test fun `어두운 지난 알림`() { open(dark = true); tap("지난 알림"); shot("sn-past-dark") }
}
