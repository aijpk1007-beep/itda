package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.itda.core.Tie
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.picture
import kr.ocrnote.data.MarkStyle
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
class ViewerScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(book: String? = "book", page: String? = "book-1"): CalState {
        val s = Sample.state()
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        s.links = listOf(Tie("t1", "book", "book-1", 1, "소방설비기사 문서", true, 1, eventId = "d"))
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }
        if (book != null) { c.runOnIdle { s.tab = 3; notes.reader.open(book, page) }; ready() }
        return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(15000) { c.waitForIdle(); ok() }
    private fun ready() { waitFor { notes.reader.isOpen && !notes.reader.busy }; settle(); settle() }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    /** 저장된 것을 본다 */
    private fun saved(id: String) = runBlocking(Dispatchers.IO) { notes.store.load(id) }
    private fun marks() = saved("book")!!.sheets[1].marks
    /** 쪽 좌표(너비 360)에서 누르고 끈다 */
    private fun TouchInjectionScope.at(x: Int, y: Int) = Offset(x * width / 360f, y * width / 360f)
    private fun hold(x: Int, y: Int, x2: Int, y2: Int, page: String = "book-1") {
        c.onNodeWithTag(page).performTouchInput { down(at(x, y)) }; c.mainClock.advanceTimeBy(600); c.waitForIdle()
        c.onNodeWithTag(page).performTouchInput { moveTo(at((x + x2) / 2, (y + y2) / 2)); advanceEventTime(30); moveTo(at(x2, y2)); advanceEventTime(30); up() }; settle()
    }
    private fun drag(x: Int, y: Int, x2: Int, y2: Int, page: String = "book-1") {
        c.onNodeWithTag(page).performTouchInput { down(at(x, y)); for (i in 1..8) { advanceEventTime(16); moveTo(at(x + (x2 - x) * i / 8, y + (y2 - y) * i / 8)) }; up() }; settle()
    }

    @Test fun `휴대폰에서 읽는다`() {
        open(); shot("v-read")
        tap("목차와 쪽 보기"); c.onNodeWithText("책갈피").assertExists(); shot("v-index")
        text("쪽"); shot("v-pages"); text("표시"); shot("v-marks"); c.onAllNodesWithText("시험에 자주 나옴").onFirst().assertExists()
        text("전류는 절반이 된다."); c.onNodeWithText("메모 고치기").assertExists(); shot("v-mark")
    }
    @Test fun `길게 눌러 글을 고르고 칠한다`() {
        open(); hold(30, 97, 140, 97); shot("v-pick")
        c.onNodeWithText("붙일 노트").assertExists(); tap("형광펜 초록")
        waitFor { marks().size == 3 }
        val m = marks().last(); assertEquals(MarkStyle.FILL, m.style); assertEquals(17, m.tint); assertEquals("이 관계를 옴의 법칙이라고", m.quote)
        tap("되돌리기"); waitFor { marks().size == 2 }
        tap("다시 하기"); waitFor { marks().size == 3 }
    }
    @Test fun `둘러싸서 공책에 붙이고 원문으로 돌아온다`() {
        val s = open(); text("발췌"); drag(26, 118, 334, 184); shot("v-clip"); text("노트에")
        waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }
        val e = saved("study")!!.sheets.flatMap { it.elements }.single { it.link != null }
        assertEquals("book-1", e.link!!.pageId); assertNotNull(e.imagePath); assertEquals(.072f, e.link!!.left, .02f)
        waitFor { settle(); true }; shot("v-clipped")
        text("보기"); waitFor { s.tab == 2 && notes.editingBook && !notes.busy }; settle(); shot("v-clip-note")
        c.onNodeWithText("문서 p.2", substring = true).performClick(); waitFor { s.tab == 3 }; ready(); assertEquals("book", notes.reader.bookId)
    }
    @Test fun `일부분만 일정에 잇는다`() {
        val s = open(); text("발췌"); drag(26, 118, 334, 184); c.onAllNodesWithText("잇기").onLast().performClick(); settle()
        val x = (s.sheet as Sheet.PlaceBook).options.single(); assertEquals("book-1", x.pageId); assertNotNull(x.area); shot("v-tie")
        c.runOnIdle { s.tie(x, kr.itda.ui.cal.Target("d")) }; settle(); shot("v-tied")
        assertEquals(1, s.parts("book", "book-1").size); assertEquals("소방설비기사 문서 2쪽 일부", s.links.last().title)
    }
    @Test fun `원본을 지워도 이은 부분의 그림은 남는다`() {
        val s = open(); val x = Tie("p", "book", "book-1", 1, "소방설비기사 문서", true, 9, eventId = "d", area = "28,120,304,62")
        c.runOnIdle { s.links = s.links + x }
        val f = x.picture(c.activity); waitFor { f.exists() }
        val b = android.graphics.BitmapFactory.decodeFile(f.path); assertEquals(312f / 70, b.width.toFloat() / b.height, .1f)
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed(); s.tab = 0; notes.delete("book") }; waitFor { saved("book") == null }; settle()
        c.runOnIdle { s.sheet = Sheet.Kept(x) }; settle(); shot("v-kept"); c.onAllNodesWithText("원본 없음").onFirst().assertExists()
    }
    @Test fun `형광펜과 지우개와 펜`() {
        open(); tap("형광펜"); tap("형광펜"); shot("v-hl"); tap("형광펜 파랑"); tap("형광펜")
        c.onNodeWithTag("book-1").performTouchInput { down(at(30, 405)); for (i in 1..8) { advanceEventTime(16); moveTo(at(30 + i * 20, 405)) }; up() }; settle()
        // 손가락은 넘기는 데 쓰므로 칠해지지 않는다
        assertEquals(2, marks().size)
        hold(30, 405, 190, 405); waitFor { marks().size == 3 }; assertEquals(19, marks().last().tint)
        tap("지우개"); tap("펜"); tap("펜"); shot("v-pen")
    }
    @Test fun `메모를 남긴다`() {
        open(); hold(30, 97, 60, 97); text("스티커"); c.onNodeWithContentDescription("이 부분에 남길 말").performTextInput("외울 것"); shot("v-memo"); text("저장")
        waitFor { marks().any { it.memo == "외울 것" } }; shot("v-memo-on")
    }
    @Test fun `교재에서 찾는다`() {
        open(); tap("목차와 쪽 보기"); c.onNodeWithContentDescription("이 문서에서 찾기").performTextInput("전체 저항")
        waitFor { c.onAllNodesWithText("2곳").fetchSemanticsNodes().isNotEmpty() }; shot("v-find")
        text("나란히 이으면 전체 저항은 작아진다."); c.onAllNodesWithText("3쪽").onFirst().assertExists(); shot("v-found")
    }
    @Test fun `몰입 보기와 더보기`() {
        open(); tap("더보기"); shot("v-more"); text("미색"); text("한 쪽씩"); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; shot("v-sepia")
        tap("몰입 보기"); assertTrue(notes.reader.full); shot("v-full")
        c.onNodeWithTag("book-1").performTouchInput { click() }; settle(); assertFalse(notes.reader.full)
    }
    @Test fun `교재가 없으면 고르게 한다`() { val s = open(null); c.runOnIdle { s.tab = 3 }; settle(); shot("v-empty"); text("펌프 매뉴얼"); ready(); assertEquals("pump", notes.reader.bookId) }
    @Test fun `양식을 일정용으로 쓴다`() {
        val s = open("form", null); shot("v-form"); text("일정용으로 쓰기"); shot("v-uses")
        c.onAllNodesWithText("오늘 날짜에").onLast().performClick(); waitFor { notes.reader.bookId != "form" && notes.reader.isOpen && !notes.reader.busy }; settle(); shot("v-copy")
        val id = notes.reader.bookId!!; assertEquals("form", saved(id)!!.note.formId); assertEquals(id, s.links.last().noteId); assertEquals(s.today, s.links.last().day)
        c.runOnIdle { s.notice!!.undo!!() }; waitFor { notes.reader.bookId == "form" }; assertTrue(s.links.none { it.noteId == id })
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 읽는다`() {
        open(); shot("vt-read"); text("표시"); shot("vt-marks"); tap("노트 작은 창"); waitFor { notes.editingBook && !notes.busy }; shot("vt-window")
        tap("나란히 보기"); shot("vt-both")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 발췌를 끌어다 놓는다`() {
        val s = open(); text("나란히"); waitFor { notes.editingBook && !notes.busy }; settle()
        text("발췌"); drag(26, 118, 334, 184); shot("vt-pick")
        c.onNodeWithTag("book-1").performTouchInput { down(at(180, 150)); for (i in 1..6) { advanceEventTime(16); moveBy(Offset(150f, 10f)) }; up() }; waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }
        shot("vt-dropped")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `두 쪽 펼침`() { open(); tap("더보기"); text("두 쪽"); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; shot("vt-spread") }
}
