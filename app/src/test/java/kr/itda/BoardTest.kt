package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.Board
import kr.itda.core.Tie
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Target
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
class BoardTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        val e = s.events.first { it.id == "h" }
        s.links = listOf(Tie("t1", "book", "book-1", 1, "소방설비기사 문서", true, 1, eventId = e.id), Tie("t2", "study", null, 0, "전기 공부", false, 2, eventId = e.id), Tie("t3", "book", "book-3", 3, "소방설비기사 문서", true, 3, eventId = e.id, area = "28,98,304,62"))
        s.memos = s.memos.mapIndexed { i, m -> if (i == 0) m.copy(eventId = e.id, day = null) else m }
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }
        c.runOnIdle { s.openBoard(e.id) }; settle(); settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun card(t: String) = c.onNodeWithContentDescription("$t 카드")

    @Test fun `휴대폰은 두 줄로 펼친다`() {
        val s = open(); shot("b-phone"); assertNull(s.boardOf("h"))
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertNull(s.board)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 옮기고 잇는다`() {
        val s = open(); val b = s.boardOf("h")!!; assertEquals(s.ties(Target("h")).size + 1, b.spots.size); shot("bt-board")
        card("전기 공부").performTouchInput { swipe(center, center + Offset(0f, 300f), 200) }; settle()
        val at = s.boardOf("h")!!.spots.getValue("t2"); assertTrue("$at", at.y > b.spots.getValue("t2").y + 50); assertEquals(b.spots.getValue("t2").w, at.w)
        c.onAllNodesWithContentDescription("카드 크기 바꾸기")[0].performTouchInput { swipe(center, center + Offset(120f, 0f), 200) }; settle()
        assertTrue(s.boardOf("h")!!.spots.values.any { it.w > 240 })
        c.onNodeWithText("선 긋기").performClick(); settle(); card("소방설비기사 문서 2쪽").performClick(); card("할 일").performClick(); settle(); shot("bt-line")
        assertEquals(listOf("t1" to Board.FLOW), s.boardOf("h")!!.lines)
        c.onNodeWithText("선 긋기").performClick(); c.onNodeWithText("가지런히").performClick(); settle(); assertEquals(listOf("t1" to Board.FLOW), s.boardOf("h")!!.lines)
        // 나중에 이은 것은 옆에 모였다가 누르면 놓인다
        c.runOnIdle { s.tie(Tie("t9", "pump", "pump-0", 0, "펌프 매뉴얼", true, 9), Target("h")) }; settle(); shot("bt-rest")
        c.onNodeWithText("펌프 매뉴얼 1쪽").performClick(); settle(); assertTrue("t9" in s.boardOf("h")!!.spots); shot("bt-put")
        card("펌프 매뉴얼 1쪽").performClick(); settle(); assertEquals(3, s.tab); assertEquals("h", s.board)
    }
}
