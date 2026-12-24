package kr.itda

import android.app.Application
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.itda.core.*
import kr.itda.data.Quick
import kr.itda.data.Store
import kr.itda.data.ViewPrefs
import kr.itda.data.row
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.cellText
import kr.itda.widget.BothWidget
import kr.itda.widget.MonthWidget
import kr.itda.widget.TodoWidget
import kr.itda.widget.Widgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val D = LocalDate.of(2026, 12, 22)
private val TODOS = listOf(
    Todo("1", "점검표 제출", D.minusDays(1), 17 * 60), Todo("2", "소화기 압력 확인", D, 14 * 60, order = 2), Todo("3", "우유 사기", D, 18 * 60 + 30, repeat = TodoRepeat.WEEKLY, order = 3),
    Todo("4", "택배 보내기", D.plusDays(1), 600), Todo("5", "부품 주문"), Todo("6", "회의실 예약", D, 540, done = LocalDateTime.of(2026, 12, 22, 9, 0)),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h800dp-port-420dpi")
class WorkTodoTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun open(s: CalState = Sample.state(), tab: Int = 1, dark: Boolean = false): CalState { s.todos = TODOS; c.setContent { ItdaTheme(dark) { App(s) { s.now } } }; s.tab = tab; c.waitForIdle(); return s }
    private fun shot(n: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun hit(t: String, last: Boolean = true) { c.waitForIdle(); c.onAllNodes(hasText(t)).let { if (last) it.onLast() else it.onFirst() }.run { runCatching { performScrollTo() }; performClick() }; c.waitForIdle() }
    private fun label(t: String) { c.waitForIdle(); c.onAllNodes(hasContentDescription(t)).onLast().run { runCatching { performScrollTo() }; performClick() }; c.waitForIdle() }

    @Test fun `근무 형태를 고르고 오늘 근무를 맞춘다`() {
        val s = open(Sample.state(ViewPrefs())); s.workOpen = true; shot("w-empty")
        hit("4조 2교대"); hit("야간", false); shot("w-form"); hit("이대로 쓰기")
        assertEquals(listOf("야간", "비번", "휴무", "주간"), (0L..3L).map { s.work(D.plusDays(it))!!.base!!.label }); assertEquals("주간", s.work(D.minusDays(1))!!.label)
        // 다음 달부터 다른 형태로
        hit("3조 2교대"); hit("1월 1일부터"); hit("이대로 쓰기")
        assertEquals("휴무", s.work(LocalDate.of(2026, 12, 28))!!.base!!.label); assertEquals(WorkForm.THREE_TWO, s.book.planOn(LocalDate.of(2027, 1, 1))!!.form); shot("w-later")
    }
    @Test fun `근무표를 직접 만든다`() {
        val s = open(Sample.state(ViewPrefs())); s.workOpen = true; c.waitForIdle()
        hit("직접 만들기"); repeat(3) { hit("하루 빼기") }; hit("주간"); hit("주간", false); hit("야간", false); hit("비번", false); shot("w-custom"); hit("이대로 쓰기")
        assertEquals(4, s.prefs.plans.single().order.size)
    }
    @Test fun `당번을 켜고 다른 날과 바꾼다`() {
        val s = open(); s.workOpen = true; c.waitForIdle()
        hit("켬"); assertEquals(LocalDate.of(2026, 12, 23), s.prefs.turn!!.first); assertEquals("야간★", cellText(s.work(D.plusDays(1))!!))
        hit("★ 12/23 수"); hit("12/26 토"); assertTrue(s.book.isDuty(LocalDate.of(2026, 12, 26))); assertTrue(!s.book.isDuty(LocalDate.of(2026, 12, 23)))
        label("12/23 수 되돌리기"); assertTrue(s.book.isDuty(LocalDate.of(2026, 12, 23))); shot("w-duty"); s.workOpen = false; shot("w-month-duty")
    }
    @Test fun `휴가를 적으면 근무가 바뀌고 규정을 이을 수 있다`() {
        val s = open(); s.sheet = Sheet.Work(D); shot("w-day"); hit("휴가"); hit("공무원 휴가"); hit("연가"); shot("w-leave"); hit("넣기")
        assertEquals("주간 → 연가", s.work(D)!!.text); assertNull(s.sheet); shot("w-leave-month")
        s.tie(Sample.memos[0], Target("leave:연가")); assertEquals(1, s.ties(Target("leave:연가")).size); assertTrue(!s.free(s.memo("n1")!!))
        s.sheet = Sheet.Work(D, RecordKind.LEAVE, s.records.single().id); c.waitForIdle(); c.onNode(hasText("연가 규정 보기")).performScrollTo().assertIsDisplayed()
        hit("기록 지우기"); assertEquals("주간", s.work(D)!!.text); s.notice!!.undo!!(); assertEquals("주간 → 연가", s.work(D)!!.text)
    }
    @Test fun `육아시간은 당긴 퇴근을 알린다`() {
        val s = open(); s.putRecord(WorkRecord("a", RecordKind.LEAVE, D, name = "육아시간", minutes = 120))
        assertEquals(listOf("육아시간 2시간, 퇴근" to 900), s.todosOnAll(D).filter { it.from != null }.map { it.name to it.time })
        s.dropRecord(s.records.single()); assertTrue(s.todos.none { it.from != null })
    }
    private fun CalState.todosOnAll(d: LocalDate) = todos.filter { it.day == d }
    @Test fun `출장은 한 줄로 보이고 시작을 완료하면 끝을 묻는다`() {
        val s = open(); s.sheet = Sheet.TodoNew(D); c.waitForIdle(); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("내일 13시 출장"); hit("출장으로 넣기"); shot("w-trip"); hit("넣기")
        val r = s.records.single(); assertEquals(listOf(D.plusDays(1), 780, null), listOf(r.day, r.start, r.end)); assertEquals(listOf("출장 시작", "출장 종료"), s.todos.filter { it.from != null }.map { it.name })
        assertTrue(s.todosOn(r.day).none { it.from != null }); s.select(r.day); shot("w-trip-day")
        s.finish(s.todos.single { it.name == "출장 시작" }); assertEquals(Sheet.TripEnd(r.id), s.sheet); shot("w-trip-end"); hit("이때 알리기")
        assertEquals(11 * 60 + 40, s.todos.single { it.name == "출장 종료" }.time); assertNotNull(s.todos.single { it.name == "출장 시작" }.done)
    }

    @Test fun `할 일을 적고 끝낸다`() {
        val s = open(tab = 0); shot("t-home"); c.onAllNodes(hasText("소화기 압력 확인")).onLast().performScrollTo(); shot("t-home-todo")
        label("할 일 적기"); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("모레 아침 8시 퇴근"); shot("t-new"); hit("넣기")
        s.todos.single { it.name == "퇴근" }.let { assertEquals(listOf(D.plusDays(2), 480), listOf(it.day, it.time)) }
        hit("모두 오늘로"); assertEquals(D, s.todo("1")!!.day)
        c.mainClock.autoAdvance = false; s.finish(s.todo("3")!!); assertEquals(1, s.todos.count { it.name == "우유 사기" && it.done == null }); s.finish(s.todo("3")!!); assertEquals(TodoRepeat.WEEKLY, s.todos.single { it.name == "우유 사기" }.repeat); c.mainClock.autoAdvance = true
    }
    @Test fun `할 일을 고치고 자료를 잇는다`() {
        val s = open(); s.sheet = Sheet.TodoEdit("2"); shot("t-edit"); hit("10분 전"); assertEquals(10, s.todo("2")!!.before); hit("켬"); assertTrue(s.todo("2")!!.loud); hit("야간마다"); assertEquals(D.plusDays(1), s.todo("2")!!.day); label("시 늘리기"); assertEquals(900, s.todo("2")!!.time)
        s.tie(Sample.memos[1], Target("todo:2")); assertEquals("소화기 압력 확인", s.nameOf("todo:2")); s.dropTodo(s.todo("2")!!); assertTrue(s.free(s.memo("n2")!!))
    }
    @Test fun `달력에 할 일이 보이고 끝낸 일은 줄을 긋는다`() { val s = open(); shot("t-month"); s.openDay(D, true); shot("t-day") }
    @Test fun `줄임말과 설정`() {
        val s = open(); s.sheet = Sheet.Cuts; c.waitForIdle(); c.onNode(hasContentDescription("줄임말")).performTextInput("보올"); c.onNode(hasContentDescription("바꿀 말")).performTextInput("보고서 올리기"); hit("줄임말 넣기"); shot("t-cuts")
        assertEquals("보고서 올리기", s.read("보올").name); s.sheet = Sheet.TodoSettings; shot("t-settings"); s.sheet = null; s.settingsOpen = true; shot("w-settings")
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `태블릿 달력과 근무`() { val s = open(); shot("t-wide"); s.workOpen = true; shot("w-wide") }

    private fun widget(kind: Class<*>, w: Int, h: Int, name: String, hide: Boolean = false) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ViewPrefs(plans = listOf(threeTwo(D)), turn = DutyTurn(D.plusDays(1)), hideTitles = hide).save(app)
        val v = runBlocking(Dispatchers.IO) {
            Store.get(app).events().change(Sample.events.map { it.row() }, emptyList(), todos = TODOS.map { it.row() })
            Widgets.draw(app, kind, 1, h, Quick(app, Sample.now))
        }
        c.activityRule.scenario.onActivity { a ->
            val box = FrameLayout(a); val px = a.resources.displayMetrics.density
            box.addView(v.apply(a, box)); a.setContentView(box)
            box.measure(View.MeasureSpec.makeMeasureSpec((w * px).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * px).toInt(), View.MeasureSpec.EXACTLY)); box.layout(0, 0, box.measuredWidth, box.measuredHeight)
            box.getChildAt(0).captureRoboImage("build/outputs/roborazzi/$name.png")
        }
        Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) }
    }
    @Test fun `할 일 위젯`() = widget(TodoWidget::class.java, 360, 260, "g-todo")
    @Test fun `달력 위젯`() = widget(MonthWidget::class.java, 360, 380, "g-month")
    @Test fun `합친 위젯`() = widget(BothWidget::class.java, 360, 560, "g-both")
    @Test fun `제목을 가린 위젯`() = widget(BothWidget::class.java, 360, 560, "g-hide", true)
    @Test @Config(qualifiers = "w390dp-h800dp-port-night-420dpi") fun `어두운 위젯`() = widget(BothWidget::class.java, 360, 560, "g-dark")
}
