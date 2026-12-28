package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.*
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.Source
import kr.itda.ui.ieum.spread
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.both
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 창이 둘 이상 열리는 곳을 기종마다, 키보드를 올린 채로 본다. 자료는 모두 예시다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class WindowsTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var ie: IeumState
    private lateinit var notes: NotesModel
    private lateinit var s: CalState
    private val tag = System.getProperty("shots") ?: "m34"
    private fun open() {
        s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        ie = IeumState(s); ie.show(listOf(project())); s.tab = 4
        c.setContent { ItdaTheme(false) { App(s, notes, ie = ie, time = { s.now }) } }; settle(); c.runOnIdle { ie.open("i1") }; settle()
    }
    private fun project() = Ieum("i1", "소방설비기사 자격증", made = 1, touched = 5).with(Thing.of(ThingKind.EVENT, "g")).with(Thing("m1", ThingKind.MEMO, "감지기 종류 외우기")).pan(0) { it.copy(spots = mapOf("event:g" to Pt(40f, 40f), "m1" to Pt(300f, 60f))) }
        .copy(desk = DeskOf(listOf(DeskFolder("f1", "1과목")), listOf(DeskItem("book", true, "소방설비기사 문서", "f1", 1), DeskItem("study", false, "전기 공부", "f1", 2), DeskItem("b4", false, "오답 정리", "f1", 3))))
    private fun settle() { repeat(10) { Thread.sleep(20); c.waitForIdle() } }
    private fun waitFor(ok: () -> Boolean) { c.waitUntil(15000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); c.waitForIdle(); ok() }; settle() }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$tag$name.png") }
    private fun hit(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun label(t: String) { c.onAllNodesWithContentDescription(t).onFirst().performClick(); settle() }
    /** 키보드를 [dp]만큼 올린다. 0이면 내린다 */
    private fun keys(dp: Int) {
        ime = dp
        c.runOnIdle {
            val px = (dp * c.activity.resources.displayMetrics.density).toInt(); val ime = WindowInsetsCompat.Type.ime()
            val w = WindowInsetsCompat.Builder().setInsets(ime, Insets.of(0, 0, 0, px)).setVisible(ime, dp > 0).build()
            fun walk(v: android.view.View) { ViewCompat.dispatchApplyWindowInsets(v, w); if (v is android.view.ViewGroup) for (k in 0 until v.childCount) walk(v.getChildAt(k)) }
            walk(c.activity.window.decorView)
        }; settle()
    }
    private fun note() { c.runOnIdle { ie.spread(notes, "study", false, "전기 공부") }; waitFor { notes.document?.note?.id == "study" && !notes.busy } }
    private fun book() { c.runOnIdle { ie.spread(notes, "book", true, "소방설비기사 문서") }; waitFor { notes.reader.bookId == "book" && !notes.reader.busy } }
    /** 글을 길게 쓴다. 커서는 끝에 있다 */
    private fun write() { c.onAllNodesWithContentDescription("글로 쓰기").onLast().performClick(); settle(); c.onAllNodes(hasSetTextAction()).onLast().performTextInput((1..16).joinToString("\n") { "${it}번째 줄, 저항이 커지면 전류는 작아진다" }); settle() }

    /** 글을 치는 중에 손가락으로 쪽을 내렸다가, 다시 치면 커서로 돌아온다 */
    private fun drag(k: String) {
        fun top() = c.onAllNodes(hasSetTextAction()).onLast().fetchSemanticsNode().positionInRoot.y
        val was = top(); val root = c.onAllNodes(isRoot()).onFirst(); val size = root.fetchSemanticsNode().size
        val d = c.activity.resources.displayMetrics.density; val y = (50 + 60) * d; val x = size.width * .5f
        root.performTouchInput { down(androidx.compose.ui.geometry.Offset(x, y)); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, 30f)); advanceEventTime(16) }; up() }; settle(); shot("$k-drag")
        val moved = top()
        c.onAllNodes(hasSetTextAction()).onLast().performTextInput("요"); settle(); shot("$k-typed"); if (tight()) org.junit.Assert.assertTrue("$k: 손가락으로 넘어가지 않았다 $was $moved", moved > was + 20); follow("$k-typed")
    }

    private fun tight() = c.onAllNodesWithContentDescription("키보드 내리기").fetchSemanticsNodes().isNotEmpty()
    /** 커서가 도구 줄 아래, 키보드 위에 있다 */
    private fun follow(k: String) {
        val at = notes.caret; org.junit.Assert.assertNotNull("$k: 커서가 없다", at); at!!
        val body = c.onAllNodes(hasSetTextAction()).onLast().fetchSemanticsNode(); val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        body.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(out); val y = body.positionInRoot.y + out[0].getCursorRect(at.at).bottom
        val d = c.activity.resources.displayMetrics.density; val floor = c.activity.window.decorView.height - ime * d
        org.junit.Assert.assertTrue("$k: 커서 ${y / d} 아래 끝 ${floor / d}", y <= floor && y > 50 * d)
    }
    private var ime = 0
    private fun look(k: String, ime: Int) {
        open(); note(); write(); shot("$k-note"); keys(ime); shot("$k-note-key"); follow("$k-note"); drag("$k-note"); keys(0)
        c.runOnIdle { ie.noteOnly = false }; book(); hit("나란히"); shot("$k-both"); if (c.onAllNodesWithContentDescription("글로 쓰기").fetchSemanticsNodes().isNotEmpty()) { c.onAllNodesWithContentDescription("글로 쓰기").onLast().performClick(); settle() }; keys(ime); shot("$k-both-key"); follow("$k-both"); keys(0)
    }
    private fun panels(k: String, ime: Int) {
        open(); c.runOnIdle { ie.turnDesk(false); ie.panel = Source.WRITE }; shot("$k-put"); c.onNodeWithContentDescription("내용").performScrollTo().performClick(); keys(ime); shot("$k-put-key"); keys(0)
        c.runOnIdle { ie.panel = Source.VIEW }; shot("$k-put-view"); c.runOnIdle { ie.panel = Source.NET }; shot("$k-put-net"); keys(ime); shot("$k-put-net-key"); keys(0)
        c.runOnIdle { ie.panel = null; ie.newMemo() }; keys(ime); shot("$k-memo-key")
    }
    @Test fun `휴대폰`() = look("p", 300)
    @Test fun `휴대폰 넣기`() = panels("p", 300)
    @Test @Config(qualifiers = "ko-rKR-w800dp-h360dp-land-420dpi") fun `눕힌 휴대폰`() = look("l", 190)
    @Test @Config(qualifiers = "ko-rKR-w800dp-h360dp-land-420dpi") fun `눕힌 휴대폰 넣기`() = panels("l", 190)
    @Test @Config(qualifiers = "ko-rKR-w1024dp-h640dp-land-400dpi") fun `작은 태블릿`() = look("y", 300)
    @Test @Config(qualifiers = "ko-rKR-w1024dp-h640dp-land-400dpi") fun `작은 태블릿 넣기`() = panels("y", 300)
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-400dpi") fun `세운 작은 태블릿`() = look("v", 320)
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-400dpi") fun `세운 작은 태블릿 넣기`() = panels("v", 320)
    @Test @Config(qualifiers = "ko-rKR-w1480dp-h924dp-land-320dpi") fun `큰 태블릿`() = look("t", 380)
    /** 이음 밖의 탭: 노트, Viewer, Calendar, Home */
    private fun others(k: String, ime: Int) {
        open(); c.runOnIdle { ie.close(); s.tab = 2; notes.openSoon("study") }; waitFor { notes.document?.note?.id == "study" && !notes.busy }; write(); keys(ime); shot("$k-n-key"); follow("$k-n"); keys(0)
        if (k != "p") { c.onAllNodesWithContentDescription("펜으로 쓰기").onLast().performClick(); settle(); c.runOnIdle { notes.reader.javaClass.methods.first { it.name.startsWith("showBeside") }.invoke(notes.reader) }; settle(); shot("$k-n-beside"); keys(ime); shot("$k-n-beside-key"); keys(0); label("문서 닫기") }
        c.runOnIdle { s.tab = 3; notes.reader.open("book", "book-1") }; waitFor { notes.reader.bookId == "book" && !notes.reader.busy }; shot("$k-v")
        if (c.onAllNodesWithContentDescription("노트 작은 창").fetchSemanticsNodes().isNotEmpty()) { label("노트 작은 창"); settle(); shot("$k-v-win"); write2(); keys(ime); shot("$k-v-win-key"); keys(0); c.runOnIdle { notes.reader.both = true }; settle(); shot("$k-v-both"); c.runOnIdle { notes.reader.both = false }; settle() }
        c.runOnIdle { s.tab = 1; s.create(s.today) }; settle(); keys(ime); shot("$k-c-new-key"); keys(0); shot("$k-c-new"); c.runOnIdle { s.dropDraft(); s.newTodo(s.today) }; settle(); keys(ime); shot("$k-c-todo-key"); keys(0); c.runOnIdle { s.dropDraft(); s.sheet = kr.itda.ui.cal.Sheet.MemoEdit("n1") }; settle(); keys(ime); shot("$k-h-memo-key"); keys(0)
        c.runOnIdle { s.sheet = kr.itda.ui.cal.Sheet.FlowEdit("h") }; settle(); keys(ime); shot("$k-c-flow-key")
    }
    private fun write2() { val l = c.onAllNodesWithContentDescription("글로 쓰기"); if (l.fetchSemanticsNodes().isNotEmpty()) { l.onLast().performClick(); settle() } }
    @Test fun `휴대폰 다른 탭`() = others("p", 300)
    @Test @Config(qualifiers = "ko-rKR-w800dp-h360dp-land-420dpi") fun `눕힌 휴대폰 다른 탭`() = others("l", 190)
    @Test @Config(qualifiers = "ko-rKR-w1024dp-h640dp-land-400dpi") fun `작은 태블릿 다른 탭`() = others("y", 300)
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-400dpi") fun `세운 작은 태블릿 다른 탭`() = others("v", 320)
}
