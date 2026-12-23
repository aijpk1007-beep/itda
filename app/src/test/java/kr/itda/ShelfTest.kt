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
class ShelfTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }; c.runOnIdle { s.tab = 2 }
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("전기 공부").fetchSemanticsNodes().isNotEmpty() }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun first(t: String) { c.onAllNodesWithText(t).onFirst().performClick(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }

    @Test fun `서재에서 고르고 바꾸고 잇는다`() {
        val s = open(); shot("sf-phone"); first("교재"); c.onNodeWithText("전기 공부").assertDoesNotExist(); c.onAllNodesWithText("펌프 매뉴얼").onFirst().assertExists(); first("전체")
        tap("추가"); shot("sf-make"); dismiss()
        tap("서재 더보기"); shot("sf-more"); dismiss()
        tap("보기와 정렬"); text("목록"); shot("sf-view"); dismiss(); shot("sf-list"); tap("보기와 정렬"); text("표지"); dismiss()
        tap("전기 공부 메뉴"); shot("sf-book"); text("잇기"); settle(); assertTrue("${s.sheet}", s.sheet is kr.itda.ui.cal.Sheet.PlaceBook)
        c.runOnIdle { s.sheet = null }; settle()
        // 휴지통으로 옮기고 되돌린다
        tap("보기와 정렬"); text("여러 권 고르기"); text("펌프 점검표"); text("휴지통"); shot("sf-throw"); text("삭제")
        c.waitUntil(15000) { c.waitForIdle(); s.notice?.text == "1권을 휴지통으로 옮겼어요" && !notes.busy }; settle(); c.onNodeWithText("펌프 점검표").assertDoesNotExist()
        c.runOnIdle { s.notice!!.undo!!.invoke() }; c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("펌프 점검표").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun dismiss() { c.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss); settle() }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 서재`() {
        val s = open(); shot("sf-tablet"); text("펌프 매뉴얼"); c.waitUntil(15000) { c.waitForIdle(); s.tab == 3 && notes.reader.isOpen }
    }
}
