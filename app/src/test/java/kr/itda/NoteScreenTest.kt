package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.ui.note.NotesModel
import kr.itda.core.Tie
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import androidx.compose.ui.test.*
import org.junit.Assert.*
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
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class NoteScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(dark: Boolean = false): CalState {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = true)) }
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }
        c.waitUntil(10000) { c.waitForIdle(); c.onAllNodesWithText("전기 공부").fetchSemanticsNodes().isNotEmpty() }
        settle(); return s
    }
    /** 저장소에서 읽는 동안 기다린다 */
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun ready() = c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy }

    @Test fun `홈의 노트 쪽에서 공책을 열고 돌아온다`() {
        val s = open(); shot("n-home")
        c.onAllNodesWithText("전기 공부").onFirst().performClick(); ready()
        assertEquals(2, s.tab); shot("n-edit")
        c.onNodeWithContentDescription("뒤로").performClick()
        c.waitUntil(10000) { c.waitForIdle(); !notes.editingBook && s.tab == 0 }
        c.onNodeWithText("책장").assertExists()
    }
    @Test fun `어두운 노트 쪽`() { open(true); shot("n-home-dark") }
    @Test fun `서재`() { val s = open(); c.onNodeWithText("서재 6권").performClick(); assertEquals(2, s.tab); shot("n-library") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿`() {
        open(); shot("nt-home"); c.onAllNodesWithText("이어 쓰기").onFirst().performClick(); ready(); shot("nt-edit"); assertTrue(notes.editingBook)
    }

    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun edit() { open(); c.onAllNodesWithText("이어 쓰기").onFirst().performClick(); ready(); settle() }

    @Test fun `도구 창들`() {
        edit()
        tap("내 펜 1 볼펜"); shot("n-pen")
        c.onNodeWithText("더 보기").performClick(); shot("n-pen-more"); c.onNodeWithText("접기").performClick()
        tap("펜 종류 레이저"); shot("n-laser")
        tap("펜 종류 볼펜"); tap("지우개"); assertTrue(notes.editingBook); tap("지우개"); shot("n-eraser")
        tap("필통"); shot("n-case"); tap("필통")
        tap("넣기"); shot("n-add"); tap("넣기")
        tap("더보기"); shot("n-more")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 도구 창들`() {
        edit(); tap("내 펜 1 볼펜"); shot("nt-pen"); tap("필통"); shot("nt-case")
        c.onNodeWithText("왼쪽").performClick(); shot("nt-left"); tap("쪽만 크게 보기"); shot("nt-full")
    }

    private fun text(t: String, last: Boolean = true) { c.onAllNodesWithText(t).let { if (last) it.onLast() else it.onFirst() }.performClick(); settle() }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(10000) { c.waitForIdle(); ok() }
    private val today get() = Target("d")

    @Test fun `일정에 공책을 잇고 그림으로 보고 연다`() {
        val s = open(); s.set(s.prefs.copy(homeNotes = false)); s.sheet = Sheet.Attach(today); settle(); shot("t-attach")
        c.onAllNodesWithText("전기 공부").onLast().performScrollTo().performClick(); settle()
        val x = s.links.single(); assertEquals("study", x.noteId); assertEquals("d", x.eventId); assertNull(x.pageId); shot("t-attach-on")
        c.onNodeWithText("완료").performScrollTo().performClick(); settle(); s.sheet = Sheet.Card("d"); shot("t-card")
        s.sheet = null; s.openTimeline(s.today); shot("t-time"); s.timeline = false
        s.sheet = Sheet.Ties(today); shot("t-ties"); s.sheet = Sheet.Card("d"); settle()
        c.onAllNodesWithText("전기 공부").onLast().performScrollTo().performClick(); ready(); settle()
        assertEquals("d" to "study", s.watching); assertNull(s.sheet); c.onNodeWithText("전기설비 점검에 이음", substring = true).assertExists(); shot("t-edit")
        tap("일정에 잇기"); shot("t-place"); text("공책 전체"); c.onAllNodesWithText("내일").onLast().performScrollTo().performClick(); settle()
        assertEquals(2, s.links.size); c.onNodeWithText("2곳에 이음").performClick(); settle(); shot("t-where"); text("내일")
        assertEquals(0, s.tab); assertEquals(s.today.plusDays(1), s.home); shot("t-day")
    }

    @Test fun `이 쪽만 이으면 그 쪽으로 간다`() {
        val s = open(); edit2(); notes.current = 2; settle()
        tap("일정에 잇기"); text("이 쪽, 3쪽"); c.onAllNodesWithText("오늘").onLast().performScrollTo().performClick(); settle()
        val x = s.links.single(); assertEquals(2, x.page); assertEquals("전기 공부 3쪽", x.title); assertEquals(s.today, x.day)
        c.onNodeWithContentDescription("뒤로").performClick(); waitFor { !notes.editingBook }
        c.runOnIdle { s.set(s.prefs.copy(homeNotes = false)); s.home = s.today }; settle()
        c.onAllNodesWithText("전기 공부 3쪽").onFirst().performScrollTo().performClick(); ready(); settle(); assertEquals(2, notes.current)
    }
    private fun edit2() { c.onAllNodesWithText("이어 쓰기").onFirst().performClick(); ready(); settle() }

    @Test fun `일정에서 연 공책에 쓰면 저절로 이어지고 되돌리면 다시 묻지 않는다`() {
        val s = open(); s.sheet = Sheet.Card("d"); settle()
        c.onNodeWithText("공책에 쓰기").performScrollTo().performClick(); ready(); settle()
        // 같은 이름의 공책이 있으면 그것을 연다
        assertEquals("b3", s.watching!!.second); assertTrue(s.links.isEmpty())
        c.runOnIdle { notes.title("전기설비 점검") }; waitFor { s.links.isNotEmpty() }
        assertEquals("d", s.links.single().eventId); shot("t-auto"); text("되돌리기"); assertTrue(s.links.isEmpty())
        c.runOnIdle { notes.title("전기설비 점검 2") }; settle(); assertTrue(s.links.isEmpty())
    }

    @Test fun `이름이 같은 공책이 없으면 새로 만들고 쓰지 않으면 남기지 않는다`() {
        val s = open(); s.sheet = Sheet.Card("h"); settle()
        c.onNodeWithText("공책에 쓰기").performScrollTo().performClick(); waitFor { s.watching != null }; ready(); settle()
        c.onAllNodesWithText("펌프실 순회").onFirst().assertExists(); shot("t-new")
        c.onNodeWithContentDescription("뒤로").performClick(); waitFor { !notes.editingBook }; settle(); assertNull(s.watching)
        c.onNodeWithText("서재 6권").assertExists()
    }

    @Test fun `원본이 없어지면 알려 주고 되돌리면 돌아온다`() {
        val s = open(); s.set(s.prefs.copy(homeNotes = false))
        s.links = listOf(Tie("a", "study", null, 0, "전기 공부", false, 1, "d"), Tie("b", "none", null, 0, "버린 공책", false, 2, "d"))
        notes.update(NoteSample.study.copy(trashed = true)); settle()
        s.sheet = Sheet.Card("d"); settle(); c.onAllNodesWithText("휴지통에 있음").onLast().assertExists(); c.onAllNodesWithText("원본 없음").onLast().assertExists(); shot("t-lost")
        notes.update(NoteSample.study); settle(); c.onAllNodesWithText("휴지통에 있음").assertCountEquals(0)
        s.sheet = null; s.delete(listOf(s.event("d")!!)); assertTrue(s.links.isEmpty()); s.notice!!.undo!!(); assertEquals(2, s.links.size)
    }

    @Test fun `메모를 메모 공책으로 옮기고 되돌린다`() {
        val s = open(); val n = s.memos.size; s.sheet = Sheet.MemoEdit("n1"); settle()
        c.onNodeWithText("메모 공책에 옮기기").performScrollTo().performClick(); waitFor { s.memos.size == n - 1 }; settle()
        val before = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { notes.store.load("b0")!!.sheets.sumOf { it.elements.size } }
        assertEquals(2, before); text("되돌리기"); assertEquals(n, s.memos.size)
        waitFor { kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { notes.store.load("b0")!!.sheets.sumOf { it.elements.size } } == 1 }
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 이음`() {
        val s = open(); s.links = listOf(Tie("a", "study", null, 0, "전기 공부", false, 1, "d"), Tie("b", "b1", null, 0, "업무 회의", false, 2, null, s.today)); settle(); shot("tt-home")
        s.openTimeline(s.today); shot("tt-time"); s.timeline = false; edit2(); shot("tt-edit"); tap("일정에 잇기"); shot("tt-place")
    }
}
