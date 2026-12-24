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
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("펌프 점검표").fetchSemanticsNodes().isNotEmpty() || c.onAllNodesWithContentDescription("폴더 공부, 1권").fetchSemanticsNodes().isNotEmpty() }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun first(t: String) { c.onAllNodesWithText(t).onFirst().performClick(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }

    @Test fun `서재에서 고르고 바꾸고 잇는다`() {
        val s = open(); shot("sf-phone"); text("거르기"); text("문서"); shot("sf-filter"); dismiss(); c.onNodeWithText("전기 공부").assertDoesNotExist(); c.onAllNodesWithText("펌프 매뉴얼").onFirst().assertExists(); first("문서")
        tap("추가"); shot("sf-make"); dismiss()
        tap("책장 더보기"); shot("sf-more"); dismiss()
        tap("보기 방식, 지금은 표지"); shot("sf-view"); text("목록"); shot("sf-list"); tap("보기 방식, 지금은 목록"); text("크게"); shot("sf-big"); tap("보기 방식, 지금은 크게"); text("표지")
        tap("정렬, 최신순"); shot("sf-sort"); text("이름순"); dismiss(); shot("sf-name"); tap("정렬, 이름순"); text("최신순"); dismiss()
        tap("폴더 공부, 1권"); c.onAllNodesWithText("전기 공부").onFirst().performTouchInput { longClick() }; settle(); shot("sf-book"); text("잇기"); settle(); assertTrue("${s.sheet}", s.sheet is kr.itda.ui.cal.Sheet.PlaceBook)
        c.runOnIdle { s.sheet = null }; settle(); tap("뒤로")
        // 휴지통으로 옮기고 되돌린다
        tap("책장 더보기"); text("여러 권 고르기"); text("펌프 점검표"); text("휴지통"); shot("sf-throw"); text("삭제")
        c.waitUntil(15000) { c.waitForIdle(); s.notice?.text == "1권을 휴지통으로 옮겼어요" && !notes.busy }; settle(); c.onNodeWithText("펌프 점검표").assertDoesNotExist()
        c.runOnIdle { s.notice!!.undo!!.invoke() }; c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("펌프 점검표").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun dismiss() { c.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss); settle() }

    @Test fun `표지를 꾹 눌렀다 떼면 메뉴만 열린다`() {
        open(); c.onAllNodesWithText("펌프 매뉴얼").onFirst().performTouchInput { longClick() }; settle(); shot("sf-long")
        c.onNodeWithText("고정").assertExists(); c.onNodeWithText("인쇄").assertExists()
    }

    @Test fun `일정 이름에 이모지를 붙인다`() {
        val s = open(); c.runOnIdle { s.tab = 1; s.edit(s.event("e")!!) }; settle(); shot("em-event")
        tap("이모지 붙이기"); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("소화기"); settle(); c.onNodeWithText("🧯").performClick(); settle(); shot("em-event-on")
        assertEquals("🧯 점심 식사", s.draft!!.event.name); c.runOnIdle { assertTrue(s.save()) }; settle()
        assertEquals("🧯 점심 식사", s.event("e")!!.name)
    }
    @Test fun `이모지를 붙이고 떼고 폴더 색을 바꾼다`() {
        open(); fun menu() { c.onAllNodesWithText("펌프 점검표", substring = true).onFirst().performTouchInput { longClick() }; settle() }
        fun title() = kotlinx.coroutines.runBlocking { notes.nameOf("form") }
        menu(); text("이모지"); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodes(hasText("🧯")).fetchSemanticsNodes().isNotEmpty() }; shot("em-pick")
        c.onNode(hasSetTextAction()).performTextInput("소화기"); settle(); shot("em-find"); text("🧯"); c.waitUntil(15000) { c.waitForIdle(); title() == "🧯 펌프 점검표" }; settle(); shot("em-shelf")
        // 이름을 바꿔도 이모지는 남고, 떼면 이름만 남는다
        menu(); text("이름"); c.onNode(hasSetTextAction()).performTextReplacement("순찰표"); text("확인"); c.waitUntil(15000) { c.waitForIdle(); title() == "🧯 순찰표" }; settle()
        c.onAllNodesWithText("순찰표", substring = true).onFirst().performTouchInput { longClick() }; settle(); text("이모지"); text("떼기"); c.waitUntil(15000) { c.waitForIdle(); title() == "순찰표" }; settle()
        fun folder() = c.onNodeWithContentDescription("폴더 공부, 1권").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick).also { settle() }
        folder(); tap("폴더 색 3"); c.onNodeWithContentDescription("폴더 색 3").assertIsSelected(); text("이모지"); text("📚"); settle(); shot("em-folder"); c.onAllNodesWithText("📚").onFirst().assertExists()
        c.onNodeWithContentDescription("폴더 공부, 1권").assertExists()
    }

    @Test fun `폴더를 만들고 끌어다 넣고 이름을 바꾼다`() {
        open(); tap("추가"); text("새 폴더"); c.onNode(hasSetTextAction()).performTextInput("점검"); text("확인")
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("폴더 점검, 0권").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("sf-folder-new")
        val to = c.onNodeWithContentDescription("폴더 점검, 0권").fetchSemanticsNode().boundsInRoot.center
        val from = c.onAllNodesWithText("펌프 매뉴얼").onFirst().fetchSemanticsNode().boundsInRoot.center
        c.mainClock.autoAdvance = false
        c.onRoot().performTouchInput { down(from) }; c.mainClock.advanceTimeBy(700)
        c.onRoot().performTouchInput { for (i in 1..10) { advanceEventTime(16); moveTo(from + (to - from) * (i / 10f)) } }; c.mainClock.advanceTimeBy(100)
        c.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/sf-drag.png")
        c.onRoot().performTouchInput { up() }; c.mainClock.autoAdvance = true
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("폴더 점검, 1권").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("sf-folder")
        c.onNodeWithText("펌프 매뉴얼").assertDoesNotExist(); tap("폴더 점검, 1권"); c.onAllNodesWithText("펌프 매뉴얼").onFirst().assertExists(); shot("sf-inside"); tap("뒤로")
        c.onNodeWithContentDescription("폴더 점검, 1권").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick); settle(); shot("sf-folder-menu"); text("이름 바꾸기")
        c.onNode(hasSetTextAction()).performTextReplacement("소방 점검"); text("확인")
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("폴더 소방 점검, 1권").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 서재`() {
        val s = open(); shot("sf-tablet"); text("펌프 매뉴얼"); c.waitUntil(15000) { c.waitForIdle(); s.tab == 3 && notes.reader.isOpen }
    }
}
