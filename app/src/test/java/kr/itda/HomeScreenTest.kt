package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.YearMonth
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.core.StepKind
import org.junit.Assert.assertFalse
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
class HomeScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun open(s: CalState = Sample.state(), dark: Boolean = false, tab: Int = 0): CalState {
        c.setContent { ItdaTheme(dark) { App(s) { s.now } } }
        s.tab = tab; c.waitForIdle(); return s
    }
    private fun shot(name: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tapText(t: String) { c.onNodeWithText(t).performClick(); c.waitForIdle() }
    private fun tapLabel(t: String) { c.onNodeWithContentDescription(t).performClick(); c.waitForIdle() }

    private fun type(label: String, t: String) { c.onNodeWithContentDescription(label).performTextInput(t); c.waitForIdle() }
    private fun toText(t: String) { c.onAllNodesWithText(t).onLast().performScrollTo(); c.waitForIdle() }
    private fun event(s: CalState, id: String) = s.events.first { it.id == id }

    @Test fun `오늘`() { open(); shot("h-top"); c.onNodeWithText("펼치기").performScrollTo().performClick(); shot("h-mid"); toText("부산 여행"); shot("h-end") }
    @Test fun `어두운 오늘`() { open(dark = true); shot("h-dark"); toText("부산 여행"); shot("h-dark-end") }
    @Test @Config(qualifiers = TABLET) fun `태블릿 가로`() { val s = open(); shot("ht-home"); s.sheet = Sheet.FlowEdit("h"); shot("ht-flow"); s.sheet = null; s.select(LocalDate.of(2026, 12, 23)); s.timeline = true; shot("ht-timeline") }
    @Test @Config(qualifiers = UPRIGHT) fun `태블릿 세로`() { open(); shot("hu-home") }
    @Test fun `일정이 진행 중일 때`() { val s = open(); s.tick(Sample.now.withHour(11)); shot("h-live"); s.tick(Sample.now.withHour(21)); shot("h-night") }
    @Test fun `처음 연 빈 화면`() { val s = Sample.state(ViewPrefs()); s.events = emptyList(); s.memos = emptyList(); open(s); shot("h-empty") }

    @Test fun `flow를 하나씩 끝낸다`() {
        val s = open()
        toText("전기설비 점검"); tapText("전기설비 점검"); tapLabel("작업 전 확인"); assertTrue(event(s, "d").steps[0].done); tapLabel("차단기 내리기"); tapLabel("절연저항 재기")
        c.onNodeWithText("다 했어요.").assertExists(); shot("h-done")
        assertFalse(event(s, "d").steps[3].done)
        tapLabel("절연저항 재기, 했음"); assertFalse(event(s, "d").steps[2].done)
        c.onNodeWithText("업무 회의").performScrollTo().performClick(); c.waitForIdle(); shot("h-open-other")
        tapLabel("예산표 챙기기"); assertTrue(event(s, "f").steps.all { it.done })
    }

    @Test fun `flow 만들기`() {
        val s = open(); s.sheet = Sheet.FlowEdit("e"); c.waitForIdle(); shot("h-flow-new")
        tapText("번호"); type("1번째 줄", "자리 잡기"); c.onNodeWithContentDescription("1번째 줄").performImeAction(); c.waitForIdle()
        type("2번째 줄", "주문하기"); tapText("다른 flow"); type("3번째 줄", "계산하기"); shot("h-flow")
        tapLabel("3번째 줄 모양 번호"); tapText("저장")
        val a = event(s, "e").steps
        assertEquals(listOf("자리 잡기", "주문하기", "계산하기"), a.map { it.text }); assertEquals(listOf(StepKind.NUMBER, StepKind.NUMBER, StepKind.CHECK), a.map { it.kind }); assertEquals(listOf(false, false, true), a.map { it.split })
        s.sheet = Sheet.FlowEdit("e"); c.waitForIdle()
        val px = c.density.density
        c.onNodeWithContentDescription("1번째 줄 옮기기").performTouchInput { down(center); repeat(24) { moveBy(Offset(0f, 3 * px)) }; up() }; c.waitForIdle()
        tapText("저장"); assertEquals(listOf("주문하기", "자리 잡기", "계산하기"), event(s, "e").steps.map { it.text })
        s.sheet = Sheet.FlowEdit("e"); c.waitForIdle(); tapText("flow 지우기"); assertTrue(event(s, "e").steps.isEmpty())
        tapText("되돌리기"); assertEquals(3, event(s, "e").steps.size)
    }

    @Test fun `여러 줄 붙여 넣기와 가져오기와 여덟 줄`() {
        val s = open(); s.sheet = Sheet.FlowEdit("e"); c.waitForIdle()
        type("1번째 줄", (1..10).joinToString("\n") { "- 줄 $it" }); assertEquals(8, c.onAllNodesWithText("줄 ", substring = true).fetchSemanticsNodes().count { it.config.contains(SemanticsProperties.EditableText) })
        tapText("한 줄"); c.onNodeWithText("한 일정에 여덟 줄까지 넣을 수 있어요").assertExists()
        s.sheet = Sheet.FlowEdit("g"); c.waitForIdle(); c.onAllNodesWithText("펌프실 순회").onLast().performScrollTo().performClick(); tapText("저장")
        assertEquals(7, event(s, "g").steps.size); assertTrue(event(s, "g").steps[5].split)
    }

    @Test fun `일정 창에서 flow를 고치고 저장한다`() {
        val s = open(); s.edit(event(s, "d")); c.waitForIdle(); tapText("4줄"); tapLabel("4번째 줄 지우기"); tapText("저장"); assertEquals(4, event(s, "d").steps.size)
        shot("h-edit"); tapLabel("고치기"); assertEquals(3, event(s, "d").steps.size)
    }

    @Test fun `일정 옆 한 줄 메모`() {
        val s = open(); tapText("점심 식사"); c.onNodeWithContentDescription("점심 식사 메모").performScrollTo().performClick(); c.waitForIdle()
        c.onNodeWithContentDescription("점심 식사 메모 한 줄").run { performTextReplacement("김밥"); performImeAction() }; c.waitForIdle()
        assertEquals("김밥", event(s, "e").note)
    }

    @Test fun `메모를 적으면 이을 곳을 알려 준다`() {
        val s = open()
        type("메모 적기", "내일 펌프 소리 녹음"); shot("h-typing"); tapText("붙이기"); shot("h-suggest")
        tapText("내일 펌프실 순회에 잇기")
        val m = s.memos.first { it.text == "내일 펌프 소리 녹음" }; assertEquals("h", m.eventId); assertEquals(s.today, m.written)
        tapText("되돌리기"); assertNull(s.memo(m.id)!!.eventId)
        s.sheet = Sheet.Place(m.id); shot("h-place"); tapText("flow로"); shot("h-place-flow")
        c.onAllNodesWithText("펌프실 순회").onLast().performScrollTo().performClick(); c.waitForIdle()
        assertEquals("내일 펌프 소리 녹음", event(s, "h").steps.last().text); assertEquals("h", s.memo(m.id)!!.eventId)
    }

    @Test fun `번호로 시작하면 여러 줄 메모가 열린다`() {
        val s = open(); type("메모 적기", "1. 우유"); tapText("붙이기")
        c.onNodeWithText("1. 우유\n2. ").assertExists(); type("메모 내용", "빵"); shot("h-memo")
        tapText("체크"); s.sheet = null; c.waitForIdle()
        assertEquals("1. 우유\n[ ] 빵", s.memos.maxBy { it.order }.text)
    }

    @Test fun `메모를 떼고 되돌린다`() {
        val s = open(); s.sheet = Sheet.MemoEdit("n2"); c.waitForIdle(); tapText("메모 지우기"); assertNull(s.memo("n2")); assertNull(s.sheet)
        tapText("되돌리기"); assertEquals(Sample.memos.toSet(), s.memos.toSet())
    }

    @Test fun `날짜에 두고 일정으로 옮기고 푼다`() {
        val s = open(); s.sheet = Sheet.Attach(Target(day = s.today)); shot("h-attach"); c.onAllNodesWithText("드라이버 챙기기").onLast().performClick(); c.waitForIdle()
        shot("h-day-tie"); assertEquals(s.today, s.memo("n3")!!.day)
        s.sheet = Sheet.Ties(Target(day = s.today)); c.waitForIdle(); tapText("일정으로 옮기기"); shot("h-ties"); c.onAllNodesWithText("10:00 전기설비 점검").onLast().performClick(); c.waitForIdle(); assertEquals("d", s.memo("n3")!!.eventId)
        s.sheet = Sheet.Ties(Target("d")); c.waitForIdle(); c.onAllNodesWithText("이음 풀기").onLast().performClick(); c.waitForIdle(); assertEquals(1, s.ties(Target("d")).size)
        s.delete(listOf(event(s, "d"))); assertTrue(s.slips(s.today).any { it.id == "n4" })
    }

    @Test fun `메모로 새 일정 만들기`() {
        val s = open(); s.sheet = Sheet.MemoEdit("n2"); c.waitForIdle(); c.onNodeWithText("새 일정으로 만들기").performScrollTo().performClick(); c.waitForIdle()
        assertEquals("펌프 소음 물어보기", s.draft!!.event.name); tapLabel("넣기"); assertNull(s.memo("n2")); assertTrue(s.events.any { it.name == "펌프 소음 물어보기" })
        tapText("되돌리기"); assertEquals("펌프 소음 물어보기", s.memo("n2")!!.text); assertEquals(Sample.events.size, s.events.size)
    }

    @Test fun `못 끝낸 것을 오늘로`() {
        val s = open(); c.onNodeWithText("펼치기").performScrollTo().performClick(); toText("저항 문제 5개 풀기"); c.onAllNodesWithText("오늘로").onFirst().performClick(); c.waitForIdle()
        assertEquals("저항 문제 5개 풀기", event(s, "g").steps.single().text); assertEquals(2, event(s, "c").steps.size); shot("h-left")
        tapText("되돌리기"); assertTrue(event(s, "g").steps.isEmpty()); assertEquals(3, event(s, "c").steps.size)
    }

    @Test fun `옆으로 밀면 내일`() {
        val s = open(); fun swipe(k: Float) { c.onRoot().performTouchInput { down(Offset(width * .5f, height * .12f)); repeat(10) { moveBy(Offset(width * .04f * k, 0f)) }; up() }; c.waitForIdle() }
        swipe(-1f); assertEquals(LocalDate.of(2026, 12, 23), s.home); shot("h-tomorrow"); c.onAllNodesWithText("오늘로").onFirst().performClick(); c.waitForIdle(); assertEquals(s.today, s.home)
        s.select(LocalDate.of(2026, 12, 25)); shot("h-christmas"); s.select(LocalDate.of(2026, 12, 27)); shot("h-sunday")
    }

    @Test fun `시간표에 flow와 이음이 펼쳐진다`() {
        val s = open(); s.select(LocalDate.of(2026, 12, 23)); s.timeline = true; shot("h-timeline")
        c.onAllNodesWithText("이음").onLast().performClick(); c.waitForIdle(); shot("h-timeline-ties"); tapText("flow"); tapLabel("압력계 읽기"); assertTrue(event(s, "h").steps[0].done)
        c.onRoot().performTouchInput { click(Offset(120 * density, height * .72f)) }; c.waitForIdle()
        s.sheet = Sheet.Card("h"); shot("h-card"); s.sheet = null; s.select(LocalDate.of(2026, 12, 25)); shot("h-timeline-holiday")
        s.select(LocalDate.of(2026, 12, 22)); shot("h-timeline-today")
    }

    @Test fun `달력에 메모가 보인다`() { val s = open(tab = 1); s.tie(s.memo("n3")!!, Target(day = LocalDate.of(2026, 12, 24))); s.notice = null; tapLabel("접기"); shot("h-month"); tapLabel("보기 설정"); shot("h-settings") }
}
