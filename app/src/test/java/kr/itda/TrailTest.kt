package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.core.RecordKind
import kr.itda.core.WorkRecord
import kr.itda.ui.ItdaTheme
import kr.itda.ui.Spot
import kr.itda.ui.Trail
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.itda.ui.cal.Sheet
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 뒤로 가기와 나가기, 복무가 시간표에 놓이는 것 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class TrailTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private val trail = Trail()
    private var exits = 0
    private fun open(s: CalState = Sample.state()): CalState {
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.fill(c.activity, notes)
        c.setContent { ItdaTheme { App(s, notes, trail, { exits++ }) { s.now } } }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(15000) { c.waitForIdle(); ok() }
    private fun back() { c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun shot(n: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun arrow() = c.onNodeWithContentDescription("뒤로")
    private fun pass(ms: Long) { android.os.SystemClock.setCurrentTimeMillis(android.os.SystemClock.uptimeMillis() + ms) }

    @Test fun `온 길을 하나씩 되짚는다`() {
        val s = open(); arrow().assertDoesNotExist(); c.runOnIdle { s.homeScroll.dispatchRawDelta(300f) }; settle(); val at = s.homeScroll.value; assertTrue(at > 0)
        // Home > 책장 > 노트 > 문서 > 노트 > 책장 > Home
        c.runOnIdle { s.tab = 2 }; settle(); arrow().assertExists(); c.onNodeWithText("Home").assertExists(); shot("b-shelf")
        c.runOnIdle { notes.openBook("study") }; waitFor { notes.editingBook && !notes.busy }; settle(); shot("b-note")
        c.runOnIdle { s.tab = 3; notes.reader.open("book", "book-1") }; waitFor { !notes.reader.home && !notes.reader.busy }; settle(); shot("b-view")
        assertEquals(listOf(0, 2, 2), trail.past.map { it.tab })
        arrow().performClick(); settle(); waitFor { s.tab == 2 && notes.editingBook }; assertEquals("study", notes.document!!.note.id)
        back(); waitFor { !notes.editingBook && !notes.busy }; settle(); assertEquals(2, s.tab)
        back(); assertEquals(0, s.tab); arrow().assertDoesNotExist(); assertTrue(trail.past.isEmpty()); assertEquals(at, s.homeScroll.value)
    }
    @Test fun `달력의 하루 창과 시간표도 되돌아온다`() {
        val s = open(); val d = LocalDate.of(2026, 12, 24)
        c.runOnIdle { trail.restart(); s.tab = 1; s.openDay(d, true) }; settle(); c.runOnIdle { s.openTimeline(d) }; settle(); assertTrue(s.timeline)
        c.runOnIdle { s.workOpen = true; s.timeline = false; s.dayOpen = false }; settle()
        back(); assertTrue(s.timeline); assertFalse(s.workOpen); assertEquals(d, s.day)
        back(); assertFalse(s.timeline); assertEquals(1, s.tab)
        c.runOnIdle { s.dayOpen = false }; settle(); back(); assertEquals(0, s.tab)
    }
    @Test fun `Home에서는 두 번 눌러 나간다`() {
        val s = open(); c.runOnIdle { trail.restart(); s.tab = 1 }; settle(); c.runOnIdle { s.show(Mode.YEAR) }; settle()
        back(); assertEquals(Mode.MONTH, s.mode); assertEquals(1, s.tab)
        // 연달아 눌러도 Home에 닿자마자 나가지 않는다
        c.runOnIdle { repeat(3) { c.activity.onBackPressedDispatcher.onBackPressed() } }; settle(); assertEquals(0, s.tab); assertEquals(0, exits)
        pass(3000); back(); c.onNodeWithText("한 번 더 누르면 나가요").assertExists(); assertEquals(0, exits); shot("b-exit"); pass(300); back(); assertEquals(1, exits)
    }
    @Test fun `쓰던 일정은 묻고 닫는다`() {
        val s = open(); c.runOnIdle { s.create() }; settle(); back(); assertNull(s.draft)
        c.runOnIdle { s.create(); s.change { it.copy(name = "순회") } }; settle(); back(); assertNotNull(s.draft); c.onNodeWithText("그만 쓸까요?").assertExists(); shot("b-quit")
        c.onNodeWithText("계속 쓰기").performClick(); settle(); assertEquals("순회", s.draft!!.event.name)
        back(); c.onNodeWithText("그만 쓰기").performClick(); settle(); assertNull(s.draft); assertTrue(s.events.none { it.name == "순회" })
    }
    @Test fun `노트 위에 열린 창부터 닫는다`() {
        val s = open(); c.runOnIdle { s.tab = 2; notes.openBook("study") }; waitFor { notes.editingBook && !notes.busy }; settle()
        c.runOnIdle { s.sheet = Sheet.TodoNew(s.today) }; settle(); back(); assertNull(s.sheet); assertTrue(notes.editingBook)
    }
    @Test fun `화면을 글로 담고 되돌린다`() {
        val x = Spot(3, "n", "p", "d", "q", side = 2, home = LocalDate.of(2026, 12, 1), day = LocalDate.of(2026, 12, 2), month = java.time.YearMonth.of(2026, 12))
        assertEquals(x.copy(note = null), Spot.decode(x.encode())); assertNull(Spot.decode("깨진 글"))
    }

    @Test fun `복무가 시간표와 목록에 보인다`() {
        val s = open(); val d = LocalDate.of(2026, 12, 23)
        c.runOnIdle { s.records = listOf(WorkRecord("a", RecordKind.LEAVE, d, name = "반차", start = 1320, minutes = 240), WorkRecord("b", RecordKind.TRIP, s.today, name = "본부 회의", start = 780, end = 900)) }
        c.runOnIdle { trail.restart(); s.tab = 1; s.openTimeline(s.today) }; settle(); shot("d-trip")
        c.runOnIdle { s.openTimeline(d) }; settle(); c.onNodeWithContentDescription("반차 22:00", substring = true).assertExists(); shot("d-leave")
        c.runOnIdle { s.openTimeline(d.plusDays(1)) }; settle(); shot("d-leave-next")
        c.runOnIdle { s.timeline = false; s.openDay(d, true) }; settle(); shot("d-list")
        c.runOnIdle { s.now = d.plusDays(1).atTime(3, 0); s.dayOpen = false; trail.restart(); s.tab = 0; s.select(s.today) }; settle(); shot("d-dawn")
        c.onNodeWithText("야간근무 중, 08:00까지").assertExists()
    }
    @Test fun `빈 시간에서 복무를 넣고 근무 줄을 눌러 고친다`() {
        val s = open(); c.runOnIdle { trail.restart(); s.tab = 1; s.openTimeline(LocalDate.of(2026, 12, 24)) }; settle()
        val px = c.density.density; val r = c.onRoot().fetchSemanticsNode().boundsInRoot
        c.onRoot().performTouchInput { click(Offset(r.width * .6f, r.height * .5f)) }; c.mainClock.advanceTimeBy(500); settle(); shot("d-slot")
        c.onNodeWithContentDescription("끝 끌기").performTouchInput { down(center); repeat(16) { moveBy(Offset(0f, 4 * px)) }; up() }; settle(); shot("d-slot-long")
        c.onAllNodesWithText("복무").onLast().performClick(); settle(); c.onNodeWithText("복무 추가").assertExists(); val x = s.sheet as Sheet.Work; assertTrue("${x.start} ${x.end}", x.end!! - x.start!! >= 90); shot("d-kinds")
        c.onNodeWithText("휴가").performClick(); settle(); assertTrue(s.work!!.timed && s.work!!.record.minutes >= 90); shot("d-edit")
        c.runOnIdle { s.dropDraft() }; settle()
        c.runOnIdle { s.openWork(LocalDate.of(2026, 12, 23), RecordKind.LEAVE) }; settle(); c.onNodeWithText("반차").performClick(); settle(); c.onNodeWithText("근무 사이").performClick(); settle(); shot("d-half")
        c.runOnIdle { s.dropDraft(); s.sheet = Sheet.Add(s.today) }; settle(); shot("d-add")
    }
}
