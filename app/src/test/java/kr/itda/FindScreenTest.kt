package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.LocalDateTime
import kr.itda.core.RecordKind
import kr.itda.core.Tie
import kr.itda.core.Todo
import kr.itda.core.WorkRecord
import kr.itda.ui.ItdaTheme
import kr.itda.ui.Trail
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class FindScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private val trail = Trail()
    private fun open(): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        val e = s.events.first { it.id == "d" }
        s.events = s.events + (1..11).map { e.copy(id = "r$it", day = LocalDate.of(2026, 1, 24).plusMonths(it - 1L), lastDay = LocalDate.of(2026, 1, 24).plusMonths(it - 1L), note = "", steps = emptyList(), series = "r") } + e.copy(id = "old", name = "펌프 정비", day = LocalDate.of(2025, 12, 7), lastDay = LocalDate.of(2025, 12, 7), note = "점검 업체 방문", steps = emptyList())
        s.todos = listOf(Todo("t1", "저항 문제 5개 풀기", s.today), Todo("t2", "펌프실 열쇠 돌려주기", LocalDate.of(2026, 12, 2), done = LocalDateTime.of(2026, 12, 2, 9, 0)))
        s.records = listOf(WorkRecord("w", RecordKind.LEAVE, LocalDate.of(2026, 12, 26), name = "반차", start = 22 * 60, minutes = 240))
        s.links = listOf(Tie("t1", "book", "book-1", 1, "소방설비기사 문서", true, 1, eventId = "d"))
        c.setContent { ItdaTheme { App(s, notes, trail) { s.now } } }; settle(); return s
    }
    private fun kr.ocrnote.ui.note.Reader.query() = javaClass.methods.first { it.name.startsWith("getQuery$") }.invoke(this) as String
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(15000) { c.waitForIdle(); ok() }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun back() { c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun find(s: CalState, word: String) { c.onNodeWithContentDescription("찾을 말").performTextReplacement(word); waitFor { s.finding.asked == word }; settle() }

    @Test fun `Home에서 모두 찾고 열었다가 목록으로 돌아온다`() {
        val s = open(); shot("fd-home"); tap("찾기"); assertEquals(0, s.find); shot("fd-empty")
        find(s, "전기"); shot("fd-all"); c.onNodeWithContentDescription("일정 6개").assertExists()
        tap("같은 일정 10번 더 보기"); shot("fd-more"); tap("접기")
        c.onNodeWithText("10:00, 28일 전").performClick(); settle(); assertNull(s.find); assertEquals(1, s.tab); assertEquals(LocalDate.of(2026, 11, 24), s.day); shot("fd-event")
        back(); assertEquals(0, s.find); assertEquals("전기", s.finding.word); assertEquals(0, s.tab); c.onNodeWithText("10:00, 28일 전").assertExists()
        find(s, "ㅂㅊ"); c.onNodeWithText("22:00부터 02:00까지, 4일 뒤").performClick(); settle(); assertTrue(s.sheet is Sheet.Work); back(); assertNull(s.sheet); assertEquals(0, s.find)
        find(s, "펌프"); shot("fd-pump"); tap("메모 1개"); c.onNodeWithText("17:30, 내일").assertDoesNotExist(); c.onAllNodesWithText("펌프 소음 물어보기").onLast().performClick(); settle(); assertEquals(Sheet.MemoEdit("n2"), s.sheet); back()
        find(s, "작년 12월"); c.onNodeWithText("10:00, 1년 전. 점검 업체 방문").assertExists(); c.onAllNodesWithText("작년 12월").assertCountEquals(2)
        find(s, "없는말"); c.onNodeWithText("없는말, 찾은 것이 없어요").assertExists(); shot("fd-none")
        tap("찾을 말 지우기"); shot("fd-recent"); c.onNodeWithText("펌프").performClick(); waitFor { s.finding.asked == "펌프" }
        back(); assertNull(s.find); assertEquals(0, s.tab)
    }
    @Test fun `Viewer와 Note에서 열면 그 탭 것이 먼저다`() {
        val s = open(); c.runOnIdle { s.tab = 3 }; settle(); tap("찾기"); assertEquals(3, s.find)
        find(s, "옴의 법칙"); shot("fd-view"); c.onAllNodesWithText("2쪽:", substring = true).onFirst().performClick(); settle()
        waitFor { notes.reader.isOpen && !notes.reader.busy }; settle(); assertEquals("book", notes.reader.bookId); assertEquals("옴의 법칙", notes.reader.query()); shot("fd-read")
        back(); assertEquals(3, s.find); back(); assertNull(s.find); assertEquals(3, s.tab)
        c.runOnIdle { trail.restart(); s.tab = 2 }; settle(); tap("찾기"); assertEquals(2, s.find); find(s, "공부"); shot("fd-note")
        c.onAllNodesWithText("전기 공부").onFirst().performClick(); waitFor { notes.editingBook }; settle(); assertEquals(2, s.tab); assertNull(s.find)
        back(); waitFor { !notes.editingBook }; settle(); assertEquals(2, s.find); back(); assertNull(s.find)
    }
    @Test @Config(qualifiers = "+night") fun `Calendar의 찾기 밤`() {
        val s = open(); c.runOnIdle { s.tab = 1 }; settle(); shot("fd-cal"); tap("찾기"); find(s, "점검"); shot("fd-dark"); back(); assertNull(s.find); assertEquals(1, s.tab)
    }
}
