package kr.itda

import android.app.Application
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import kr.itda.ui.cal.Field
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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

    private fun wheel(t: String, i: Int) { c.waitForIdle(); c.onNodeWithContentDescription(t).performSemanticsAction(SemanticsActions.SetProgress) { it(i.toFloat()) }; c.waitForIdle() }
    private fun type(t: String, x: String) { c.waitForIdle(); c.onNodeWithContentDescription("$t 시").performSemanticsAction(SemanticsActions.OnClick); c.waitForIdle(); c.onNodeWithContentDescription("$t 치기").performTextInput(x); c.waitForIdle(); c.onNodeWithText("확인").performClick(); c.waitForIdle() }

    @Test fun `일정과 복무를 오가도 날짜와 시간과 이름이 남는다`() {
        val s = open(); s.set(s.prefs.copy(official = true)); s.create(D, 480, 60); c.waitForIdle(); c.onNodeWithContentDescription("일정 이름").performTextInput("치과"); shot("e-new"); hit("복무")
        s.work!!.record.let { assertEquals(listOf(RecordKind.LEAVE, D, 480, 60), listOf(it.kind, it.day, it.start, it.minutes)) }; assertNull(s.draft)
        hit("연가"); assertEquals("연가" to 60, s.work!!.record.let { it.name to it.minutes }); hit("일정"); assertEquals(listOf("치과", 480, 540), s.draft!!.event.let { listOf(it.name, it.start, it.end) })
        hit("복무"); assertEquals("연가", s.work!!.record.name); hit("출장"); assertEquals(listOf(RecordKind.TRIP, 480, 540), s.work!!.record.let { listOf(it.kind, it.start, it.end) })
        s.back(); assertEquals(Sheet.Quit, s.sheet); hit("계속 쓰기"); assertNotNull(s.work); s.back(); hit("그만 쓰기"); assertNull(s.work); assertNull(s.draft)
        s.create(D, 600); c.waitForIdle(); hit("복무"); hit("일정"); s.back(); assertNull("고치지 않았으면 묻지 않는다", s.draft); assertNull(s.sheet)
    }
    @Test fun `휴가를 길이 단추와 휠로 정한다`() {
        val s = open(); s.set(s.prefs.copy(official = true)); s.openWork(D, RecordKind.LEAVE); c.waitForIdle(); hit("연가"); hit("시작"); shot("w-hours-0"); hit("2시간"); assertEquals(120 to null, s.work!!.record.let { it.minutes to it.start }); shot("w-hours")
        hit("늦게 출근"); assertEquals(480, s.work!!.record.start); hit("끝"); type("끝", "930"); assertEquals(listOf(480, 90), s.work!!.record.let { listOf(it.start, it.minutes) }); shot("w-hours-end")
        type("끝", "1700"); hit("일찍 퇴근"); assertNull(s.work!!.record.start); hit("하루 종일"); assertEquals(0, s.work!!.record.minutes); hit("2시간"); label("넣기"); assertEquals("연가 2시간", s.records.single().title)
    }
    @Test fun `휠을 손으로 굴리면 한 칸씩 바뀐다`() {
        val s = open(); s.set(s.prefs.copy(official = true)); s.create(D, 480, 60); s.draft = s.draft!!.copy(field = Field.START); c.waitForIdle()
        val px = c.density.density
        c.onNodeWithContentDescription("시작 시").performTouchInput { down(center); repeat(20) { advanceEventTime(30); moveBy(Offset(0f, -8 * px)) }; advanceEventTime(400); up() }; c.waitForIdle()
        val h = s.draft!!.event.start; assertTrue("$h", h in 600..720 && h % 60 == 0); assertEquals(h + 60, s.draft!!.event.end); shot("e-wheel")
        type("시작", "2599"); assertEquals(h, s.draft!!.event.start); shot("e-type-wrong"); c.onNodeWithContentDescription("시작 치기").performTextReplacement("2300"); hit("확인"); hit("끝"); hit("1시간"); wheel("끝 시", 0); assertEquals(23 * 60 + 5, s.draft!!.event.end)
        s.change { it.copy(start = 480, end = 1000) }; hit("시작"); hit("끝"); assertEquals(480 to 1000, s.draft!!.event.let { it.start to it.end }); s.change { it.copy(start = 900) }; c.waitForIdle(); assertEquals(1000, s.draft!!.event.end)
    }
    @Test fun `복무마다 창이 다르다`() {
        val s = open(); fun go(k: RecordKind, d: java.time.LocalDate = D) { s.openWork(d, k); shot("w-new-${k.name}") }
        go(RecordKind.COVER); hit("야간"); label("넣기"); assertEquals("야간", s.records.single().shift!!.label)
        go(RecordKind.SWAP); label("넣기"); assertTrue(s.records.any { it.kind == RecordKind.SWAP && it.other != null })
        go(RecordKind.TRAINING, D.plusDays(7)); c.onNodeWithContentDescription("교육 이름").performTextInput("소방 교육"); hit("12월 29일 화요일"); hit("하루 종일"); hit("시작"); shot("w-training"); type("시작", "1000"); label("넣기"); assertEquals(listOf("소방 교육", 600, 780), s.records.single { it.kind == RecordKind.TRAINING }.let { listOf(it.name, it.start, it.end) })
        go(RecordKind.TRIP, D.plusDays(8)); hit("끝은 나중에"); hit("끝"); shot("w-trip-both"); label("넣기"); assertEquals(660, s.records.single { it.kind == RecordKind.TRIP }.end)
        go(RecordKind.OVERTIME, D.plusDays(1)); hit("3시간"); label("넣기"); assertEquals(180, s.records.single { it.kind == RecordKind.OVERTIME }.minutes)
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `태블릿 복무 창`() { val s = open(dark = true); s.openWork(D, RecordKind.LEAVE); hit("시작"); hit("4시간"); shot("w-leave-wide") }

    @Test fun `근무 형태를 고르고 오늘 근무를 맞춘다`() {
        val s = open(Sample.state(ViewPrefs())); s.workOpen = true; shot("w-empty"); c.onNodeWithText("공무원 휴가").performScrollTo().performClick(); c.waitForIdle(); assertTrue(s.prefs.official); hit("간단히")
        hit("4조 2교대"); hit("야간", false); shot("w-form"); label("주간 시작 08:00"); shot("w-form-wheel"); label("주간 시작 08:00"); hit("이대로 쓰기")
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
        val s = open(); s.sheet = Sheet.Work(D); shot("w-day"); hit("휴가"); shot("w-leave-new"); label("넣기"); assertEquals("휴가 종류를 골라 주세요", s.work!!.problem); s.set(s.prefs.copy(official = true)); hit("연가"); shot("w-leave"); label("넣기")
        assertEquals("주간 → 연가", s.work(D)!!.text); assertNull(s.sheet); shot("w-leave-month")
        s.tie(Sample.memos[0], Target("leave:연가")); assertEquals(1, s.ties(Target("leave:연가")).size); assertTrue(!s.free(s.memo("n1")!!))
        s.openWork(D, RecordKind.LEAVE, s.records.single().id); c.waitForIdle(); c.onNode(hasText("참고 문서")).performScrollTo().assertIsDisplayed(); shot("w-leave-old")
        hit("기록 지우기"); assertEquals("주간", s.work(D)!!.text); s.notice!!.undo!!(); assertEquals("주간 → 연가", s.work(D)!!.text)
    }
    @Test fun `육아시간은 당긴 퇴근을 알린다`() {
        val s = open(); s.putRecord(WorkRecord("a", RecordKind.LEAVE, D, name = "육아시간", minutes = 120))
        assertEquals(listOf("육아시간 2시간, 퇴근" to 900), s.todosOnAll(D).filter { it.from != null }.map { it.name to it.time })
        s.dropRecord(s.records.single()); assertTrue(s.todos.none { it.from != null })
    }
    private fun CalState.todosOnAll(d: LocalDate) = todos.filter { it.day == d }
    @Test fun `출장은 한 줄로 보이고 시작을 완료하면 끝을 묻는다`() {
        val s = open(); s.newTodo(D); c.waitForIdle(); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("내일 13시 출장"); hit("출장으로 넣기"); shot("w-trip"); label("넣기")
        val r = s.records.single(); assertEquals(listOf(D.plusDays(1), 780, null), listOf(r.day, r.start, r.end)); assertEquals(listOf("출장 시작", "출장 종료"), s.todos.filter { it.from != null }.map { it.name })
        assertTrue(s.todosOn(r.day).none { it.from != null }); s.select(r.day); shot("w-trip-day")
        s.finish(s.todos.single { it.name == "출장 시작" }); assertEquals(Sheet.TripEnd(r.id), s.sheet); shot("w-trip-end"); label("종료 11:40"); shot("w-trip-end-wheel"); hit("이때 알리기")
        assertEquals(11 * 60 + 40, s.todos.single { it.name == "출장 종료" }.time); assertNotNull(s.todos.single { it.name == "출장 시작" }.done)
    }

    @Test fun `할 일을 적고 끝낸다`() {
        val s = open(tab = 0); shot("t-home"); c.onAllNodes(hasText("소화기 압력 확인")).onLast().performScrollTo(); shot("t-home-todo")
        label("할 일 적기"); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("모레 아침 8시 퇴근"); shot("t-new"); label("넣기"); assertNull(s.task)
        s.todos.single { it.name == "퇴근" }.let { assertEquals(listOf(D.plusDays(2), 480), listOf(it.day, it.time)) }
        hit("모두 오늘로"); assertEquals(D, s.todo("1")!!.day)
        c.mainClock.autoAdvance = false; s.finish(s.todo("3")!!); assertEquals(1, s.todos.count { it.name == "우유 사기" && it.done == null }); s.finish(s.todo("3")!!); assertEquals(TodoRepeat.WEEKLY, s.todos.single { it.name == "우유 사기" }.repeat); c.mainClock.autoAdvance = true
    }
    @Test fun `할 일도 일정과 같은 창에서 적고 셋을 오간다`() {
        val s = open(); hit("할 일"); assertEquals(D, s.task!!.base); assertNull(s.sheet); shot("t-form"); label("넣기"); assertEquals("할 일을 적어 주세요", s.task!!.problem)
        val box = c.onNodeWithContentDescription("할 일 적기"); box.performTextInput("내일 우유"); c.waitForIdle(); s.made(s.task!!).let { assertEquals(listOf("우유", D.plusDays(1), null), listOf(it.name, it.day, it.time)) }
        // 판에서 고른 것이 글보다 앞서고, 글에 새로 적으면 글을 따른다
        hit("시각 없음"); assertEquals(540, s.made(s.task!!).time); type("시각", "1830"); shot("t-form-time"); assertEquals(1110, s.made(s.task!!).time); label("할 일 적기"); box.performTextReplacement("모레 10시 우유"); c.waitForIdle(); s.made(s.task!!).let { assertEquals(listOf("우유", D.plusDays(2), 600), listOf(it.name, it.day, it.time)) }
        hit("일정"); s.draft!!.event.let { assertEquals(listOf("우유", D.plusDays(2), 600, 660), listOf(it.name, it.day, it.start, it.end)) }; hit("복무"); s.work!!.record.let { assertEquals(D.plusDays(2), it.day) }; hit("할 일"); s.made(s.task!!).let { assertEquals(listOf("우유", D.plusDays(2), 600), listOf(it.name, it.day, it.time)) }
        s.back(); assertEquals(Sheet.Quit, s.sheet); hit("계속 쓰기"); hit("반복"); hit("야간마다"); assertEquals(D.plusDays(4), s.made(s.task!!).day); hit("알림"); assertEquals(5, s.task!!.before); shot("t-form-repeat"); label("넣기")
        s.todos.single { it.name == "우유" }.let { assertEquals(listOf(D.plusDays(4), 600, 5, TodoRepeat.NIGHT_SHIFT), listOf(it.day, it.time, it.before, it.repeat)) }
        // 고르지 않은 일정 시각은 할 일의 알림이 되지 않고, 고치지 않았으면 묻지 않는다
        s.create(D); c.waitForIdle(); hit("할 일"); assertNull(s.made(s.task!!).time); hit("일정"); s.back(); assertNull(s.sheet); assertTrue(!s.writing)
        // 쉬는 날은 대직으로 연다. 이미 넣은 복무는 줄로 보인다
        s.putRecord(WorkRecord("r", RecordKind.LEAVE, D, name = "연가", minutes = 60)); s.openWork(D); shot("w-again"); hit("넣은 복무: 연가 1시간"); assertEquals("r", s.work!!.record.id); s.back(); assertTrue(!s.writing)
        val off = (0L..6L).map(D::plusDays).first { s.book.base(it)?.works == false }; s.openWork(off); assertEquals(RecordKind.COVER, s.work!!.record.kind); shot("w-off")
    }
    @Test fun `애매한 시각은 오전 오후를 묻는다`() {
        val s = open(); s.newTodo(); c.waitForIdle(); val at = c.onAllNodes(hasSetTextAction()).onLast(); at.performTextInput("11시 필터 주문"); c.waitForIdle(); hit("오후"); shot("t-halves"); assertEquals(1380, s.made(s.task!!).time)
        at.performTextReplacement("오전 11시 필터 주문"); c.waitForIdle(); c.onNodeWithText("오후").assertDoesNotExist(); label("넣기"); s.todos.single { it.name == "필터 주문" }.let { assertEquals(660, it.time) }
        // 이름을 고치면서 시각을 적어도 알아듣고, 정해 둔 날은 지킨다
        s.sheet = Sheet.TodoEdit("4"); c.waitForIdle(); c.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("16시 택배 보내기"); hit("완료"); assertEquals(listOf<Any?>("택배 보내기", D.plusDays(1), 960), s.todo("4")!!.let { listOf(it.name, it.day, it.time) })
    }
    @Test fun `달력에 나오는 날을 켜고 끈다`() {
        val s = open(); assertEquals(listOf("동지"), s.almanac(D)); s.select(D); shot("al-first"); c.onAllNodes(hasText("동지")).onFirst().assertExists()
        s.setting = kr.itda.ui.cal.SetTab.CAL; c.waitForIdle(); c.onNodeWithText("24절기").performScrollTo(); shot("al-set"); hit("24절기"); assertTrue(s.almanac(D).isEmpty()); hit("법정기념일"); assertEquals(setOf(kr.itda.core.Almanac.DAYS), s.prefs.almanac)
        assertEquals(s.prefs.almanac, ViewPrefs.load(c.activity).also { s.prefs.save(c.activity) }.let { ViewPrefs.load(c.activity).almanac })
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `태블릿 할 일 창`() { val s = open(dark = true); s.newTodo(D); shot("t-form-wide") }
    @Test fun `할 일을 고치고 자료를 잇는다`() {
        val s = open(); s.sheet = Sheet.TodoEdit("2"); shot("t-edit"); hit("10분 전"); assertEquals(10, s.todo("2")!!.before); hit("켬"); assertTrue(s.todo("2")!!.loud); hit("야간마다"); assertEquals(D.plusDays(1), s.todo("2")!!.day); label("시각 14:00"); wheel("시각 시", 15); assertEquals(900, s.todo("2")!!.time); wheel("시각 분", 7); assertEquals(935, s.todo("2")!!.time); type("시각", "1837"); assertEquals(18 * 60 + 37, s.todo("2")!!.time); shot("t-edit-wheel")
        s.tie(Sample.memos[1], Target("todo:2")); assertEquals("소화기 압력 확인", s.nameOf("todo:2")); s.dropTodo(s.todo("2")!!); assertTrue(s.free(s.memo("n2")!!))
    }
    @Test fun `달력에 할 일이 보이고 끝낸 일은 줄을 긋는다`() { val s = open(); shot("t-month"); s.openDay(D, true); shot("t-day") }
    @Test fun `줄임말과 설정`() {
        val s = open(); s.sheet = Sheet.Cuts; c.waitForIdle(); c.onNode(hasContentDescription("줄임말")).performTextInput("보올"); c.onNode(hasContentDescription("바꿀 말")).performTextInput("보고서 올리기"); hit("줄임말 넣기"); shot("t-cuts")
        assertEquals("보고서 올리기", s.read("보올").name); s.sheet = Sheet.TodoSettings; shot("t-settings"); s.sheet = null; s.settingsOpen = true; shot("w-settings")
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `태블릿 달력과 근무`() { val s = open(); shot("t-wide"); s.workOpen = true; shot("w-wide") }

    @Test fun `파스텔 바탕 달력과 색 정하기`() {
        val s = open(); s.set(s.prefs.copy(pastel = true)); s.putRecord(WorkRecord("a", RecordKind.LEAVE, D.plusDays(6), name = "공가")); shot("p-month"); s.set(s.prefs.copy(pictures = true)); shot("p-month-picture")
        s.settingsOpen = true; shot("p-settings"); hit("색 정하기"); shot("p-colors"); hit("야간"); label("물빛"); assertEquals(kr.itda.core.EventColor.WATER, s.prefs.tints["야간"]); shot("p-colors-night"); s.sheet = null; shot("p-month-water")
        s.sheet = Sheet.Colors; c.waitForIdle(); c.onNode(hasText("처음 색으로")).performScrollTo(); hit("처음 색으로"); assertTrue(s.prefs.tints.isEmpty()); s.sheet = null; s.setting = null
        s.create(D); c.waitForIdle(); hit("색"); c.onNodeWithContentDescription("살구").performScrollTo(); label("살구"); assertEquals(kr.itda.core.EventColor.NOTE, s.draft!!.event.color); shot("p-event")
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `태블릿 파스텔 달력`() { val s = open(dark = true); s.set(s.prefs.copy(pastel = true, pictures = true)); shot("p-wide") }

    @Test fun `하루 보기는 카드가 먼저 뜬다`() {
        val s = open(); s.set(s.prefs.copy(plans = listOf(threeTwo(D)))); s.pick(D, false); c.waitForIdle(); hit("하루 보기"); assertTrue(s.dayCard && !s.dayOpen); shot("dc-app")
        label("소화기 압력 확인 완료"); assertNotNull(s.todos.single { it.name == "소화기 압력 확인" }.done); shot("dc-done")
        c.onNodeWithContentDescription("${kr.itda.ui.cal.dateText(D)}에 추가").performTextInput("16:20 부품 받기"); c.waitForIdle(); shot("dc-write"); c.onNodeWithContentDescription("넣기").performClick(); c.waitForIdle()
        assertEquals(D to 980, s.todos.single { it.name == "부품 받기" }.let { it.day to it.time })
        c.onRoot().performTouchInput { swipe(Offset(width * .8f, height * .45f), Offset(width * .2f, height * .45f), 200) }; c.waitForIdle(); assertEquals(D.plusDays(1), s.day); shot("dc-next")
        hit("자세히"); assertTrue(!s.dayCard && s.dayOpen); s.dayOpen = false; hit("하루 보기"); assertTrue(s.back()); assertTrue(!s.dayCard && !s.dayOpen)
    }

    private fun widget(kind: Class<*>, w: Int, h: Int, name: String, hide: Boolean = false, look: kr.itda.widget.Look = kr.itda.widget.Look()) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ViewPrefs(plans = listOf(threeTwo(D)), turn = DutyTurn(D.plusDays(1)), hideTitles = hide).save(app)
        val v = runBlocking(Dispatchers.IO) {
            Store.get(app).events().change(Sample.events.map { it.row() }, emptyList(), todos = TODOS.map { it.row() })
            Widgets.setLook(app, 1, look)
            Widgets.draw(app, kind, 1, h, Quick(app, Sample.now))
        }
        var seen: FrameLayout? = null
        c.activityRule.scenario.onActivity { a ->
            val box = FrameLayout(a); val px = a.resources.displayMetrics.density
            val back = FrameLayout(a); box.addView(v.apply(a, android.appwidget.AppWidgetHostView(a))); back.addView(box, FrameLayout.LayoutParams((w * px).toInt(), (h * px).toInt())); a.setContentView(back); seen = box
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS)
        c.activityRule.scenario.onActivity { seen!!.getChildAt(0).captureRoboImage("build/outputs/roborazzi/$name.png") }
        Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) }
    }
    @Test fun `위젯을 다시 그려도 줄이 쌓이지 않고 퇴근은 할 일에 없다`() {
        val app = ApplicationProvider.getApplicationContext<Application>(); ViewPrefs(plans = listOf(threeTwo(D))).save(app)
        val leave = WorkRecord("r", RecordKind.LEAVE, D, name = "육아시간", minutes = 120); val made = leave.todos(threeTwo(D).let { WorkBook(listOf(it)).base(D) })
        assertEquals(1, made.size)
        fun draw(kind: Class<*>, list: List<Todo>) = runBlocking(Dispatchers.IO) { Store.get(app).events().change(emptyList(), emptyList(), todos = list.map { it.row() }); Widgets.draw(app, kind, 1, 560, Quick(app, Sample.now)) }
        c.activityRule.scenario.onActivity { a ->
            fun rows(v: View): List<View> = v.findViewById<android.widget.ListView>(kr.itda.R.id.w_list).adapter?.let { x -> (0 until x.count).map { x.getView(it, null, FrameLayout(a)) } }.orEmpty()
            fun words(v: View): List<String> = when (v) { is android.widget.TextView -> listOf("${v.text}").filter { v.visibility == View.VISIBLE }; is android.view.ViewGroup -> (0 until v.childCount).flatMap { words(v.getChildAt(it)) }; else -> emptyList() }
            for (kind in listOf(TodoWidget::class.java, BothWidget::class.java)) {
                val v = draw(kind, TODOS + made).apply(a, android.appwidget.AppWidgetHostView(a)); val month = v.findViewById<android.view.ViewGroup?>(kr.itda.R.id.w_month); val n = month?.childCount
                val before = rows(v).flatMap(::words); assertTrue(before.isNotEmpty())
                repeat(3) { draw(kind, TODOS).reapply(a, v.also { x -> if (x.parent == null) android.appwidget.AppWidgetHostView(a).addView(x) }) }
                assertEquals(before, rows(v).flatMap(::words)); assertEquals(n, month?.childCount); assertTrue(before.none { "퇴근" in it })
            }
            // 끝내면 끝낸 일로 내려가고 되돌리기가 잠깐 뜬다. 새로 넣은 일은 짚어 준다
            fun todo(kind: Class<*> = TodoWidget::class.java, now: java.time.LocalDateTime = Sample.now) = runBlocking(Dispatchers.IO) { Widgets.draw(app, kind, 1, 560, Quick(app, now)) }.apply(a, android.appwidget.AppWidgetHostView(a))
            fun View.shown(id: Int) = findViewById<View>(id).visibility == View.VISIBLE
            runBlocking(Dispatchers.IO) { Quick(app, Sample.now).finish("2") }; Widgets.finished(app, "2", Sample.now)
            todo().let { v -> val w = rows(v).flatMap(::words); assertTrue("$w", w.indexOf("소화기 압력 확인") > w.indexOf("부품 주문")); assertTrue(v.shown(kr.itda.R.id.w_undo)) }
            assertTrue(!todo(now = Sample.now.plusSeconds(8)).shown(kr.itda.R.id.w_undo))
            Widgets.turn(app, "1"); val near = rows(todo()).size; Widgets.turn(app, "1"); assertTrue(rows(todo()).size > near); assertTrue(rows(todo()).flatMap(::words).any { "어제 17:00" in it })
            // 달을 넘기고 날을 고르고 오늘로 돌아온다. 날이 바뀌면 오늘이다
            val both = BothWidget::class.java; fun text(v: View, id: Int): String { val x = v.findViewById<android.widget.TextView>(id); return x.text.toString() }
            fun title(v: View) = text(v, kr.itda.R.id.w_title)
            fun sub(v: View) = text(v, kr.itda.R.id.w_sub)
            assertEquals("12월", title(todo(both))); assertTrue(!todo(both).shown(kr.itda.R.id.w_now)); Widgets.go(app, "1 2027-01-01", D); assertEquals("1월", title(todo(both))); assertTrue(todo(both).shown(kr.itda.R.id.w_now))
            Widgets.pick(app, "1 2026-12-23", D); assertEquals("23일 수 · 야간 17:00 출근", sub(todo(both))); assertEquals("12월", title(todo(both, Sample.now.plusDays(1)))); Widgets.home(app, "1"); assertEquals("22일 화 · 주간 17:00 퇴근", sub(todo(both))); assertTrue(!todo(both).shown(kr.itda.R.id.w_now))
        }
        Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) }
        val s = open(tab = 0); s.set(s.prefs.copy(plans = listOf(threeTwo(D)))); s.putRecord(leave); c.waitForIdle()
        assertTrue("알림은 남는다", s.todos.any { it.bell }); c.onAllNodes(hasText("육아시간 2시간, 퇴근")).assertCountEquals(0); assertTrue(s.work(D)!!.text, s.work(D)!!.text.endsWith("퇴근")); shot("h-duty-out")
    }
    @Test fun `할 일 위젯`() { widget(TodoWidget::class.java, 360, 309, "g-todo-3"); }
    @Test fun `할 일 위젯 낮게`() { widget(TodoWidget::class.java, 360, 206, "g-todo-2") }
    @Test fun `할 일 위젯 한 칸`() { widget(TodoWidget::class.java, 360, 103, "g-todo-1") }
    @Test fun `달력 위젯 한 칸`() = widget(MonthWidget::class.java, 360, 103, "g-month-1")
    @Test fun `달력 위젯 두 칸`() = widget(MonthWidget::class.java, 360, 206, "g-month-2")
    @Test fun `달력 위젯 세 칸`() = widget(MonthWidget::class.java, 360, 309, "g-month-3")
    @Test fun `달력 위젯`() = widget(MonthWidget::class.java, 360, 412, "g-month-4")
    @Test fun `달력 위젯 크게`() = widget(MonthWidget::class.java, 360, 515, "g-month-5", look = kr.itda.widget.Look(true, 60, false))
    @Test fun `합친 위젯`() = widget(BothWidget::class.java, 360, 515, "g-both-5")
    @Test fun `합친 위젯 세 칸`() = widget(BothWidget::class.java, 360, 309, "g-both-3")
    @Test fun `합친 위젯 두 칸`() = widget(BothWidget::class.java, 360, 206, "g-both-2")
    @Test fun `오늘 위젯`() = widget(kr.itda.widget.TodayWidget::class.java, 180, 206, "g-today")
    @Test fun `제목을 가린 위젯`() = widget(BothWidget::class.java, 360, 515, "g-hide", true)
    @Test @Config(qualifiers = "w390dp-h800dp-port-night-420dpi") fun `어두운 위젯`() = widget(BothWidget::class.java, 360, 515, "g-dark")
    @Test @Config(qualifiers = "w390dp-h800dp-port-night-420dpi") fun `어두운 달력 위젯`() = widget(MonthWidget::class.java, 360, 412, "g-month-dark")
}
