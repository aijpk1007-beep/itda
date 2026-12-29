package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.YearMonth
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.itda.core.Show
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w390dp-h800dp-port-420dpi"
private const val TABLET = "w1280dp-h800dp-land-320dpi"
private const val UPRIGHT = "w800dp-h1280dp-port-320dpi"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class ScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun open(s: CalState = Sample.state(), dark: Boolean = false, tab: Int = 1): CalState {
        c.setContent { ItdaTheme(dark) { App(s) { s.now } } }
        s.tab = tab; c.waitForIdle(); return s
    }
    private fun shot(name: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tapText(t: String) { c.onNodeWithText(t).performClick(); c.waitForIdle() }
    private fun tapLabel(t: String) { c.onNodeWithContentDescription(t).performClick(); c.waitForIdle() }

    @Test fun `월`() { open(); shot("p-month"); tapLabel("접기"); shot("p-month-closed") }
    @Test fun `어두운 월`() { open(dark = true); shot("p-month-dark") }
    @Test fun `주`() { open(); tapText("주"); shot("p-week"); tapText("7일"); shot("p-week7") }
    @Test fun `목록과 한눈에`() { val s = open(); tapText("목록"); shot("p-list"); s.show(Mode.YEAR); shot("p-year") }
    @Test fun `하루와 시간표`() { open(); tapText("하루 보기"); shot("p-day"); tapText("자세히"); shot("p-day-list"); c.onNodeWithText("하루 시간표").performScrollTo(); tapText("하루 시간표"); shot("p-timeline") }
    @Test fun `보기 설정`() { open(); tapLabel("보기 설정"); shot("p-settings") }
    @Test fun `메인탭 펼치기`() { open(); tapText("Calendar"); shot("p-tabs"); tapLabel("Home"); shot("p-home") }
    @Test fun `근무만 보기`() { open(Sample.state(ViewPrefs(show = Show.DUTY, plans = listOf(kr.itda.core.threeTwo(LocalDate.of(2026, 12, 22)))))); shot("p-duty") }
    @Test fun `처음 연 빈 달력`() { val s = Sample.state(ViewPrefs()); s.events = emptyList(); s.memos = emptyList(); open(s); shot("p-empty") }

    @Test @Config(qualifiers = TABLET) fun `태블릿 가로`() { val s = open(); shot("t-month"); tapText("주"); shot("t-week"); s.show(Mode.LIST); shot("t-list"); s.show(Mode.YEAR); shot("t-year"); s.show(Mode.MONTH); s.edit(Sample.events.first { it.id == "f" }); shot("t-edit") }
    @Test @Config(qualifiers = TABLET) fun `태블릿 어두운 화면`() { open(dark = true); shot("t-month-dark") }
    @Test @Config(qualifiers = UPRIGHT) fun `태블릿 세로`() { open(); shot("u-month") }

    @Test fun `새 일정 넣고 되돌리기`() {
        val s = open()
        tapLabel("일정 넣기"); shot("p-new")
        tapLabel("넣기"); c.onNodeWithText("일정 이름을 적어 주세요").assertExists()
        c.onNodeWithContentDescription("일정 이름").run { performTextInput("보고서 쓰기"); performImeAction() }; c.waitForIdle()
        tapText("시작"); shot("p-start"); c.onNodeWithContentDescription("시작 시").performSemanticsAction(SemanticsActions.OnClick); c.waitForIdle(); c.onNodeWithContentDescription("시작 치기").run { performTextInput("1330"); performImeAction() }; c.waitForIdle(); tapText("끝"); shot("p-end"); tapText("1시간 30분")
        tapLabel("넣기")
        val e = s.events.single { it.name == "보고서 쓰기" }
        assertEquals(LocalDate.of(2026, 12, 22), e.day); assertEquals(13 * 60 + 30 to 15 * 60, e.start to e.end); assertEquals(listOf(e), Sample.saved.put)
        shot("p-added"); tapText("되돌리기")
        assertTrue(s.events.none { it.name == "보고서 쓰기" })
    }

    @Test fun `주간근무마다 반복하고 이날부터 지우기`() {
        val s = open(); tapLabel("일정 넣기"); c.onNodeWithContentDescription("일정 이름").run { performTextInput("순회"); performImeAction() }; c.waitForIdle()
        tapText("반복"); tapText("주간근무마다"); shot("p-repeat")
        c.onAllNodesWithContentDescription("물빛").assertCountEquals(0); tapText("색"); shot("p-color"); tapLabel("물빛"); tapText("색"); tapLabel("넣기")
        val all = s.events.filter { it.name == "순회" }.sortedBy { it.day }
        assertEquals(122, all.size); assertTrue(all.all { it.color.label == "물빛" }); assertEquals(LocalDate.of(2026, 12, 25), all[1].day)
        s.edit(all[3]); c.waitForIdle(); tapText("일정 지우기"); shot("p-delete"); tapText("이날부터 119번 모두 지우기")
        assertEquals(3, s.events.count { it.name == "순회" })
    }

    private fun noted(): CalState = Sample.state().also { s ->
        val d = LocalDate.of(2026, 12, 17)
        s.memos = s.memos + listOf("장보기 우유 달걀 두부", "택배 찾기", "회의 자료 두 부 복사하고 자리마다 놓기", "전화하기").mapIndexed { i, x -> kr.itda.core.Memo("w$i", x, d, 5000L + i) } + kr.itda.core.Memo("w9", "새해 계획", LocalDate.of(2027, 1, 1), 6000L)
    }

    @Test fun `칸에 메모를 모두 보이고 날짜를 펼쳐 고친다`() {
        val s = open(noted()); s.pick(LocalDate.of(2026, 12, 17), true); shot("p-memos")
        listOf("장보기 우유 달걀 두부", "택배 찾기", "전화하기").forEach { assertTrue(it, c.onAllNodesWithText(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) }
        c.onNodeWithText("메모 2개 더", useUnmergedTree = true).assertDoesNotExist()
        tapLabel("메모 회의 자료 두 부 복사하고 자리마다 놓기"); assertEquals(kr.itda.ui.cal.Sheet.MemoEdit("w2"), s.sheet); s.sheet = null
        c.waitForIdle(); tapText("하루 보기"); shot("p-memos-day"); assertTrue(c.onAllNodesWithContentDescription("메모 택배 찾기").fetchSemanticsNodes().isNotEmpty())
        s.openTimeline(LocalDate.of(2026, 12, 17)); shot("p-memos-hours")
    }

    @Test fun `앞뒤 달의 1일은 달까지 적는다`() {
        open(noted(), dark = true); for (x in listOf("1/1", "12/1")) assertTrue(x, c.onAllNodesWithText(x, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()); shot("p-other-dark")
    }

    @Test fun `월에서 끌어서 다른 날로`() {
        val s = open(); tapLabel("접기")
        val from = c.onAllNodesWithText("업무 회의", useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced && it.layoutInfo.isAttached }.maxBy { it.boundsInRoot.top }.boundsInRoot.center
        val cell = c.onNodeWithContentDescription("12월 24일 목요일, 일정 0개").fetchSemanticsNode().boundsInRoot.center
        c.onRoot().performTouchInput { down(from); advanceEventTime(600); moveTo(from + Offset(5f, 5f)); moveTo(cell) }
        shot("p-carry")
        c.onRoot().performTouchInput { up() }; c.waitForIdle()
        assertEquals(LocalDate.of(2026, 12, 24), s.events.first { it.id == "f" }.day)
        c.onNodeWithText("12월 24일로 옮겼어요").assertExists(); shot("p-moved"); tapText("되돌리기")
        assertEquals(LocalDate.of(2026, 12, 22), s.events.first { it.id == "f" }.day)
    }

    @Test fun `공휴일은 옮길 수 없다`() {
        val s = open()
        val at = c.onAllNodesWithText("크리스마스", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.center
        c.onRoot().performTouchInput { down(at); advanceEventTime(600); moveBy(Offset(-80f, 0f)); up() }; c.waitForIdle()
        c.onNodeWithText("공휴일은 옮길 수 없어요").assertExists(); assertEquals(Sample.events, s.events)
    }

    @Test fun `시간표에서 옮기고 길이 바꾸기`() {
        val s = open(); s.timeline = true; c.waitForIdle()
        val px = c.density.density
        val box = c.onNodeWithContentDescription("업무 회의 14:00 – 15:00").fetchSemanticsNode().boundsInRoot
        c.onRoot().performTouchInput { down(box.center); advanceEventTime(600); repeat(8) { moveBy(Offset(0f, 8 * px)) } }
        shot("p-lift"); c.onRoot().performTouchInput { up() }; c.waitForIdle()
        assertEquals(15 * 60 to 16 * 60, s.events.first { it.id == "f" }.let { it.start to it.end })
        shot("p-handles")
        c.onNodeWithContentDescription("끝 시각 끌기").performTouchInput { down(center); repeat(20) { moveBy(Offset(0f, 2 * px)) }; up() }; c.waitForIdle()
        val e = s.events.first { it.id == "f" }
        assertEquals(15 * 60, e.start); assertTrue("${e.end}", e.end in 990..1000)
    }

    @Test fun `주에서 하루 뒤로`() {
        val s = open(); tapText("주")
        val box = c.onNodeWithContentDescription("업무 회의 14:00 – 15:00").fetchSemanticsNode().boundsInRoot; val col = box.width
        c.onRoot().performTouchInput { down(box.center); advanceEventTime(600); repeat(10) { moveBy(Offset(col / 10, 0f)) }; up() }; c.waitForIdle()
        assertEquals(LocalDate.of(2026, 12, 23) to 14 * 60, s.events.first { it.id == "f" }.let { it.day to it.start })
    }

    @Test fun `월에서 연 날에 복무를 넣는다`() {
        val s = open(); tapText("복무"); assertNull(s.sheet); assertEquals(LocalDate.of(2026, 12, 22) to kr.itda.core.RecordKind.LEAVE, s.work!!.record.let { it.day to it.kind }); shot("p-month-work")
    }

    @Test fun `주에서 빈 칸을 누르면 일정과 복무가 나온다`() {
        val s = open(); tapText("주"); c.waitForIdle()
        val b = c.onNodeWithContentDescription("업무 회의 14:00 – 15:00").fetchSemanticsNode().boundsInRoot; val at = Offset(b.center.x, b.bottom + 40 * c.density.density)
        c.onRoot().performTouchInput { click(at) }; c.mainClock.advanceTimeBy(500); c.waitForIdle(); shot("p-week-slot"); tapText("복무")
        assertNull(s.sheet); assertTrue(s.work!!.timed); s.work!!.record.let { assertEquals(listOf(LocalDate.of(2026, 12, 22), 15 * 60, 60), listOf(it.day, it.start, it.minutes)) }
    }

    @Test fun `빈 칸은 두 번 눌러야 새 일정`() {
        val s = open(); s.timeline = true; c.waitForIdle()
        val box = c.onNodeWithContentDescription("업무 회의 14:00 – 15:00").fetchSemanticsNode().boundsInRoot
        val at = Offset(box.center.x, box.bottom + 40 * c.density.density)
        c.onRoot().performTouchInput { click(at) }; c.waitForIdle(); assertNull(s.draft); shot("p-slot")
        c.mainClock.advanceTimeBy(500); c.onRoot().performTouchInput { click(at) }; c.waitForIdle()
        assertEquals(15 * 60, s.draft?.event?.start)
    }

    @Test fun `옆으로 밀면 다음 달`() {
        val s = open(); tapLabel("접기")
        c.onRoot().performTouchInput { down(Offset(width * .8f, height * .4f)); repeat(10) { moveBy(Offset(-width * .05f, 0f)) }; up() }; c.waitForIdle()
        assertEquals(YearMonth.of(2027, 1), s.month); shot("p-january")
    }
}
