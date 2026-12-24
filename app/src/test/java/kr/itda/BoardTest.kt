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

    @Test fun `휴대폰은 두 줄로 펼치고 꾹 눌러 차례를 바꾼다`() {
        val s = open(); shot("b-phone"); assertNull(s.boardOf("h"))
        val ids = s.ties(Target("h")).map { it.id }; val a = c.onAllNodesWithText("소방설비기사 문서 2쪽", useUnmergedTree = true).onLast().fetchSemanticsNode().boundsInRoot.center; val b = c.onAllNodesWithText("전기 공부", useUnmergedTree = true).onLast().fetchSemanticsNode().boundsInRoot.center
        c.onRoot().performTouchInput { down(a) }; c.mainClock.advanceTimeBy(700); c.onRoot().performTouchInput { for (i in 1..10) { advanceEventTime(16); moveTo(a + (b - a) * (i / 10f)) }; up() }; settle(); shot("b-phone-moved")
        val now = s.ties(Target("h")).map { it.id }; assertEquals(ids.toSet(), now.toSet()); assertEquals("$ids $now", ids.indexOf("t2"), now.indexOf("t1"))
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
        card("펌프 매뉴얼 1쪽").performClick(); settle(); c.onNodeWithText("쪽 전체 놓기").assertExists(); shot("bt-big")
        c.onNodeWithText("열기").performClick(); settle(); assertEquals(3, s.tab); assertEquals("h", s.board)
    }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(15000) { c.waitForIdle(); ok() }
    private fun item(t: String) = c.onAllNodesWithContentDescription("$t 자료").onFirst()
    private fun pull(from: Offset, to: Offset, hold: Boolean = false) {
        c.onRoot().performTouchInput { down(from) }; if (hold) { c.mainClock.advanceTimeBy(700); c.waitForIdle() }
        c.onRoot().performTouchInput { for (i in 1..12) { advanceEventTime(16); moveTo(from + (to - from) * (i / 12f)) } }; settle(); if (hold) shot("bt-pull-low") else shot("bt-pull"); c.onRoot().performTouchInput { up() }; settle()
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `서랍에서 끌어 판에 놓는다`() {
        val s = open(); c.onNodeWithContentDescription("판에 넣기").performClick(); waitFor { c.onAllNodesWithText("최근에 본 쪽").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("bt-drawer")
        val n = s.links.size; val at = item("업무 회의 1쪽").fetchSemanticsNode().boundsInRoot.center
        // 판 밖에서 놓으면 아무 일도 없다
        pull(at, at + Offset(-90f, 0f)); assertEquals(n, s.links.size)
        pull(at, Offset(600f, 1300f)); val x = s.links.last(); assertEquals("b1", x.noteId); assertEquals("h", x.eventId); val spot = s.boardOf("h")!!.spots.getValue(x.id); assertTrue("$spot", spot.y > 200); shot("bt-dropped")
        c.onNodeWithText("놓음", useUnmergedTree = true).assertExists()
        // 누르면 크게 보이고, 고른 부분만 놓는다
        item("업무 회의 1쪽").performClick(); waitFor { c.onAllNodesWithContentDescription("크게 본 쪽").fetchSemanticsNodes().isNotEmpty() }; settle()
        c.onNodeWithText("고른 부분 놓기").assertDoesNotExist()
        c.onNodeWithContentDescription("크게 본 쪽").performTouchInput { down(Offset(width * .1f, height * .05f)); for (i in 1..8) { advanceEventTime(16); moveTo(Offset(width * (.1f + .07f * i), height * (.05f + .02f * i))) }; up() }; settle(); shot("bt-part")
        c.onNodeWithText("고른 부분 놓기").performClick(); settle(); val y = s.links.last(); assertNotNull(y.area); assertTrue(y.id in s.boardOf("h")!!.spots); assertEquals(n + 2, s.links.size)
        c.onNodeWithText("되돌리기").performClick(); settle(); assertEquals(n + 1, s.links.size)
        // 글자로 찾는다
        c.onNodeWithContentDescription("자료로 돌아가기").performClick(); settle(); c.onNodeWithContentDescription("자료 찾기").performTextInput("길수록"); waitFor { c.onAllNodesWithText("찾은 쪽 1").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("bt-search")
        item("전기 공부 2쪽").assertExists()
    }
    @Test @Config(qualifiers = "ko-rKR-w800dp-h1280dp-port-320dpi") fun `세운 태블릿은 서랍이 아래에 열린다`() {
        val s = open(); c.onNodeWithContentDescription("판에 넣기").performClick(); waitFor { c.onAllNodesWithText("최근에 본 쪽").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("bp-drawer")
        pull(item("업무 회의 1쪽").fetchSemanticsNode().boundsInRoot.center, Offset(500f, 900f), hold = true); assertEquals("b1", s.links.last().noteId); shot("bp-dropped")
    }
    @Test fun `날짜에 이은 것도 판으로 편다`() {
        val s = open(); val t = Target(day = s.today); c.runOnIdle { s.board = null; s.links = s.links + listOf(Tie("d1", "study", null, 0, "전기 공부", false, 11, day = s.today), Tie("d2", "book", "book-1", 1, "소방설비기사 문서", true, 12, day = s.today)) }; settle(); shot("h-day")
        c.onAllNodesWithText("자료").assertCountEquals(0)
        c.onAllNodesWithText("펼쳐 보기").onFirst().performClick(); settle(); assertEquals(t, s.boardTarget(s.board!!)); c.onNodeWithText("날짜에 이은 것 2").assertExists(); shot("b-day")
    }
    @Test fun `홈의 이음 쪽`() {
        val s = open(); c.runOnIdle { s.board = null; s.links = s.links + listOf(Tie("d1", "study", null, 0, "전기 공부", false, 11, day = s.today), Tie("d2", "book", "book-1", 1, "소방설비기사 문서", true, 12, eventId = "d")) }; settle()
        c.onNodeWithText("이음").performClick(); settle(); shot("h-ties"); c.onNodeWithText("오늘의 판").assertExists(); c.onNodeWithText("안 이은 노트").performScrollTo(); shot("h-ties-low")
        c.onNodeWithContentDescription("업무 회의 잇기").performScrollTo().performClick(); settle(); assertEquals("b1", (s.sheet as kr.itda.ui.cal.Sheet.PlaceBook).options.single().noteId)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 홈의 이음 쪽`() { val s = open(); c.runOnIdle { s.board = null }; settle(); c.onNodeWithText("이음").performClick(); settle(); shot("ht-ties"); assertTrue(s.prefs.homeTies) }
}
