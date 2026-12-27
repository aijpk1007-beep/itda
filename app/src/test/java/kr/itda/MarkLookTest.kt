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
class MarkLookTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private val trail = kr.itda.ui.Trail()
    private fun open(book: String? = "book", page: String? = "book-1"): CalState {
        val s = Sample.state()
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        s.links = listOf(Tie("t1", "book", "book-1", 1, "소방설비기사 문서", true, 1, eventId = "d"))
        c.setContent { ItdaTheme { App(s, notes, trail) { s.now } } }
        if (book != null) { c.runOnIdle { s.tab = 3; notes.reader.open(book, page) }; ready() }
        return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    /** 시험의 시계는 화면을 누를 때만 간다. 저장은 0.45초 뒤에 하므로 기다리는 동안 시계도 보낸다 */
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(15000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); c.waitForIdle(); ok() }
    private fun ready() { waitFor { notes.reader.isOpen && !notes.reader.busy }; settle(); settle() }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).press(); settle() }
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

    @Test fun `칠한 곳만 이어 보고 접힌 쪽을 편다`() {
        open(); tap("더보기"); shot("m33-more"); text("칠한 곳만 보기"); settle(); shot("m33-only")
        c.onNodeWithText("3곳").assertExists(); c.onNodeWithText("1쪽 접힘").assertExists(); c.onNodeWithText("4쪽 접힘").assertExists()
        text("4쪽 접힘"); settle(); c.onNodeWithTag("book-3").assertExists(); shot("m33-only-open"); c.onNodeWithTag("reader").performScrollToNode(hasText("4쪽 다시 접기")); c.onNodeWithText("4쪽 다시 접기").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle(); c.onNodeWithText("4쪽 접힘").assertExists()
        // 색을 끄면 그 색만 빠진다. 3쪽은 칠한 것이 없어져 4쪽과 함께 접힌다
        tap("파랑 보기"); c.onNodeWithText("2곳").assertExists(); c.onNodeWithText("3–4쪽 접힘").assertExists(); tap("파랑 보기")
        // 조각을 누르면 문서에서 누른 것과 같은 창이 나온다
        c.onAllNodesWithContentDescription("칠한 글").onFirst().performTouchInput { click() }; settle(); c.onNodeWithText("복습에").assertExists(); shot("m33-only-pick")
        tap("칠한 곳 보기 끄기"); c.onNodeWithText("3곳").assertDoesNotExist(); assertEquals(2, marks().size)
    }
    @Test fun `가리고 하나씩 떠올린다`() {
        val s = open(); tap("더보기"); text("칠한 곳 가리기"); settle(); c.onNodeWithText("3곳 중 0곳 열림").assertExists(); shot("m33-hide")
        c.onNodeWithTag("book-1").performTouchInput { click(at(80, 75)) }; settle(); c.onNodeWithText("3곳 중 1곳 열림").assertExists(); shot("m33-hide-open")
        text("복습에"); waitFor { s.notice?.text == "복습에 넣었어요" }; waitFor { c.onAllNodesWithText("복습에 있음").fetchSemanticsNodes().isNotEmpty() }
        text("다시 가리기"); c.onNodeWithText("3곳 중 0곳 열림").assertExists()
        // 둘을 함께 켠다
        tap("더보기"); text("칠한 곳만 보기"); settle(); c.onNodeWithText("칠한 곳만").assertExists(); assertEquals(3, c.onAllNodesWithContentDescription("가린 글").fetchSemanticsNodes().size)
        c.onAllNodesWithContentDescription("가린 글").onFirst().performTouchInput { click() }; settle(); c.onNodeWithText("3곳 중 1곳 열림").assertExists(); shot("m33-both")
        text("가리기"); c.onNodeWithText("3곳").assertExists()
    }
    @Test fun `칠한 글을 복습한다`() {
        val s = open(); c.onNodeWithTag("book-1").performTouchInput { click(at(80, 75)) }; settle(); shot("m33-pick"); text("복습에"); waitFor { s.notice?.text == "복습에 넣었어요" }
        c.onNodeWithTag("book-1").performTouchInput { click(at(80, 75)) }; waitFor { c.onAllNodesWithText("복습에서 빼기").fetchSemanticsNodes().isNotEmpty() }
        c.runOnIdle { s.notice = null; notes.reader.toHome(); s.tab = 2; notes.reviewing = true }; settle(); waitFor { c.onAllNodesWithText("오늘 복습 1").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("m33-review")
        c.onNodeWithText("소방설비기사 문서 · 2쪽").assertExists(); text("눌러서 답 보기"); shot("m33-review-open")
        c.onNodeWithText("앎", substring = true).performClick(); waitFor { s.notice?.text?.endsWith("일 뒤에 다시 나와요") == true }; waitFor { c.onAllNodesWithText("오늘 복습 0").fetchSemanticsNodes().isNotEmpty() }
        c.runOnIdle { s.notice!!.undo!!() }; waitFor { c.onAllNodesWithText("오늘 복습 1").fetchSemanticsNodes().isNotEmpty() }
        settle(); text("원래 자리로"); waitFor { s.tab == 3 }; ready(); assertEquals("book", notes.reader.bookId); shot("m33-back")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 칠한 곳만 본다`() {
        open(); tap("더보기"); text("칠한 곳만 보기"); settle(); shot("m33t-only"); text("가리기"); settle(); shot("m33t-both"); tap("칠한 곳 보기 끄기"); tap("더보기"); text("칠한 곳 가리기"); settle(); shot("m33t-hide")
    }
}
