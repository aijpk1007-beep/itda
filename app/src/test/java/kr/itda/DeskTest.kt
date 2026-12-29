package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.*
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.holds
import kr.itda.ui.ieum.move2
import kr.itda.ui.ieum.spread
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.both
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 프로젝트의 책상. 자료는 모두 예시다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class DeskTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var ie: IeumState
    private lateinit var notes: NotesModel
    private fun open(fill: Boolean = true, dark: Boolean = false): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        ie = IeumState(s); ie.show(if (fill) listOf(project()) else emptyList()); s.tab = 4
        c.setContent { ItdaTheme(dark) { App(s, notes, ie = ie, time = { s.now }) } }; settle(); return s
    }
    private fun project() = Ieum("i1", "소방설비기사 자격증", made = 1, touched = 5).with(Thing.of(ThingKind.EVENT, "g")).with(Thing("m1", ThingKind.MEMO, "감지기 종류 외우기")).pan(0) { it.copy(spots = mapOf("event:g" to Pt(40f, 40f), "m1" to Pt(300f, 60f))) }
        .copy(desk = DeskOf(listOf(DeskFolder("f1", "1과목"), DeskFolder("f2", "기출")), listOf(DeskItem("book", true, "소방설비기사 문서", "f1", 1), DeskItem("study", false, "전기 공부", "f1", 2), DeskItem("b4", false, "오답 정리", "f2", 3)), listOf(Did(1, "문서를 담음", "book", null, true))))
    private fun settle() { repeat(12) { Thread.sleep(30); c.waitForIdle() } }
    private fun waitFor(ok: () -> Boolean) { c.waitUntil(15000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); c.waitForIdle(); ok() }; settle() }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun hit(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun label(t: String) { c.onAllNodesWithContentDescription(t).onFirst().performClick(); settle() }
    private fun load(id: String) = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { notes.store.load(id) }
    private fun back() { c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle() }

    @Test fun `휴대폰 책상`() = walk("p", false)
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 책상`() = walk("t", true)
    @Test @Config(qualifiers = "ko-rKR-w800dp-h1280dp-port-320dpi") fun `세운 태블릿 책상`() = walk("u", true)
    /** 파일 줄은 손잡이를 누르거나 밀어서 접고, 얇은 손잡이로 편다. 접어 둔 것은 다음에도 그대로다 */
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `파일 줄을 접었다 편다`() {
        open(); c.runOnIdle { ie.open("i1") }; settle()
        fun tree() = c.onAllNodesWithText("1과목").fetchSemanticsNodes().any { it.boundsInRoot.width > 0 && it.positionInRoot.x > 0 }
        fun grip(d: String) = c.onAllNodesWithContentDescription(d).onLast()
        assertTrue(tree())
        grip("파일 줄 접기").performTouchInput { down(center); repeat(12) { moveBy(Offset(-40f, 0f), 16) }; up() }; settle(); assertFalse(tree()); shot("dk-t-shut")
        grip("파일 줄 펴기").performClick(); settle(); assertTrue(tree()); grip("파일 줄 접기").performClick(); settle(); assertFalse(tree())
        assertFalse(c.activity.getSharedPreferences("desk", 0).getBoolean("files", true)); label("파일 펴기"); assertTrue(tree())
    }
    @Test fun `휴대폰 파일 줄은 밀어서 닫는다`() {
        open(); c.runOnIdle { ie.open("i1") }; settle(); label("파일 펴기"); assertTrue(ie.files); val at = c.onNodeWithText("1과목").fetchSemanticsNode().boundsInRoot.center
        c.onRoot().performTouchInput { down(at); repeat(10) { moveBy(Offset(-30f, 0f), 16) }; up() }; settle(); assertFalse(ie.files); c.onNodeWithText("1과목").assertDoesNotExist()
    }
    private fun beside(k: String) {
        val s = open(); c.runOnIdle { ie.open("i1") }; settle(); label("소방설비기사 문서"); waitFor { notes.reader.bookId == "book" && !notes.reader.busy }
        label("파일 접기"); hit("나란히"); assertTrue(notes.reader.both); c.onNodeWithText("노트 고르기").performClick(); settle(); shot("m33$k-choose"); hit("이음판"); assertTrue(ie.now!!.desk.beside); shot("m33$k-beside")
        assertTrue(Ieum.read("i1", "x", ie.now!!.body()).desk.beside)
        // 칠한 글을 꾹 눌러 끌어다 놓는다. 자리는 문서와 함께 남는다
        fun on(x: Float, y: Float): Offset { val b = c.onNodeWithTag("book-1").fetchSemanticsNode().boundsInRoot; return Offset(b.left + b.width * x / 360, b.top + b.width * y / 360) }
        c.runOnIdle { notes.reader.open("book", "book-1") }; settle()
        val from = on(80f, 75f); val to = ie.desk.let { Offset(it.center.x, it.top + it.height * .45f) }; val n = ie.pan.spots.size
        c.onRoot().performTouchInput { down(from); advanceEventTime(700); moveBy(Offset(4f, 0f)); repeat(12) { moveTo(from + (to - from) * ((it + 1) / 12f), 20) } }; shot("m33$k-lift"); c.onRoot().performTouchInput { up() }; settle()
        assertEquals(n + 1, ie.pan.spots.size); val card = ie.now!!.things.values.first { it.kind == ThingKind.QUOTE }; assertEquals("book-1", card.pageId); assertTrue(card.id in ie.pan.spots); assertTrue(ie.deskOn); assertTrue(notes.reader.both); shot("m33$k-drop")
        // 카드를 누르면 문서가 그 자리로 간다
        c.runOnIdle { notes.reader.open("book", "book-3") }; settle(); c.runOnIdle { ie.flash = emptySet() }
        val room = kr.itda.core.IeumDesk(ie.now!!.things, ie.sizes).room(ie.pan, card.id)!!; val spot = ie.desk.topLeft + ie.camera().on(room.mid)
        c.onRoot().performTouchInput { click(spot) }; settle(); assertEquals(card.id, ie.sel); assertEquals(1, notes.reader.shownSheet!!.page.position); shot("m33$k-card")
        // 칠한 글을 누르면 판이 그 카드로 간다. 멀리 밀어 두어도 돌아온다
        c.runOnIdle { ie.sel = null; ie.flash = emptySet(); ie.camera().move(Offset(-6000f, 0f)) }; c.mainClock.autoAdvance = false; c.onRoot().performTouchInput { click(on(80f, 75f)) }; c.mainClock.advanceTimeBy(200); assertEquals(setOf(card.id), ie.flash); c.mainClock.autoAdvance = true; settle()
        val v = ie.camera().view(); assertTrue(room.mid.x in v.x..v.right); assertNull(ie.sel)
        label("판 되돌리기"); assertEquals(n, ie.pan.spots.size)
        // 노트로 바꾼다
        hit("이음판"); hit("전기 공부"); waitFor { notes.document?.note?.id == "study" && !notes.busy }; assertFalse(ie.now!!.desk.beside); assertTrue(notes.reader.both); shot("m33$k-note")
        hit("전기 공부"); hit("이음판"); label("이음판 닫기"); assertFalse(notes.reader.both)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 문서와 이음판을 나란히 편다`() = beside("t")
    @Test @Config(qualifiers = "ko-rKR-w800dp-h1280dp-port-320dpi") fun `세운 태블릿에서는 위아래로 편다`() = beside("u")
    private fun walk(k: String, wide: Boolean) {
        val s = open(); shot("dk-$k-list"); assertEquals("문서 1, 노트 2, 메모 1, 일정 1", ie.holds(ie.all.first { it.id == "i1" })); c.runOnIdle { ie.open("i1") }; settle(); assertTrue(ie.deskOn); shot("dk-$k-empty")
        if (!wide) label("파일 펴기"); shot("dk-$k-tree"); label("소방설비기사 문서"); waitFor { notes.reader.bookId == "book" && !notes.reader.busy }; shot("dk-$k-doc"); assertEquals(4, s.tab); assertEquals("book", ie.now!!.desk.doc)
        if (!wide) label("파일 펴기"); label("전기 공부"); waitFor { notes.document?.note?.id == "study" && !notes.busy }; assertTrue(ie.noteOnly); assertEquals("study", ie.now!!.desk.note); shot("dk-$k-note")
        hit("나란히"); assertTrue(notes.reader.both); assertFalse(ie.noteOnly); shot("dk-$k-both")
        // 판에 다녀와도 그대로다
        hit("판"); assertFalse(ie.deskOn); shot("dk-$k-board"); assertTrue(ie.now!!.desk.board); hit(if (wide) "책상" else "책상으로"); assertTrue(ie.deskOn); assertTrue(notes.reader.both)
        // 한 일
        if (!wide) label("파일 펴기"); hit("한 일"); shot("dk-$k-log")
        var n = 0; while (ie.id != null && n++ < 5) back(); assertNull(ie.id); assertEquals(4, s.tab)
    }

    @Test fun `담고 옮기고 빼도 원본은 그대로다`() {
        val s = open(); c.runOnIdle { ie.open("i1"); ie.files = true }; settle()
        label("이 프로젝트에 새로 만들기"); shot("dk-p-add"); hit("새 노트"); waitFor { notes.document?.note?.title == "소방설비기사 자격증 노트" }; val id = notes.document!!.note.id; assertNotNull(ie.now!!.desk[id]); assertEquals(id, ie.now!!.desk.note); shot("dk-p-new")
        c.runOnIdle { ie.files = true }; settle(); label("전기 공부 더 보기"); shot("dk-p-row"); hit("‘기출’로 옮기기"); assertEquals("f2", ie.now!!.desk["study"]!!.folder)
        c.runOnIdle { s.notice!!.undo!!() }; settle(); assertEquals("f1", ie.now!!.desk["study"]!!.folder)
        label("전기 공부 더 보기"); hit("프로젝트에서 빼기"); assertNull(ie.now!!.desk["study"]); assertFalse(load("study")!!.note.trashed)
        label("오답 정리 더 보기"); hit("이름 바꾸기"); c.onNodeWithContentDescription("이름").performTextClearance(); c.onNodeWithContentDescription("이름").performTextInput("틀린 문제"); hit("저장"); waitFor { load("b4")!!.note.title == "틀린 문제" }; assertEquals("틀린 문제", ie.now!!.desk["b4"]!!.name)
        // 끌어서 폴더로 옮긴다
        val a = c.onAllNodesWithContentDescription("틀린 문제").onFirst().fetchSemanticsNode().boundsInRoot.center; val b = c.onAllNodesWithContentDescription("1과목").onFirst().fetchSemanticsNode().boundsInRoot.center
        c.onRoot().performTouchInput { down(a); advanceEventTime(700); moveBy(Offset(0f, -4f)); repeat(12) { moveTo(a + (b - a) * ((it + 1) / 12f), 20) } }; shot("dk-p-drag"); c.onRoot().performTouchInput { up() }; settle(); assertEquals("f1", ie.now!!.desk["b4"]!!.folder)
        label("이 프로젝트에 새로 만들기"); hit("Viewer에서 꺼내기"); shot("dk-p-pick"); c.runOnIdle { s.sheet = null }; settle()
        // 판에서 적은 메모가 파일에도 보인다
        label("이 프로젝트에 새로 만들기"); hit("새 메모"); c.onNodeWithContentDescription("이름").performTextInput("수신기 위치"); shot("dk-p-memo"); hit("저장"); c.runOnIdle { ie.files = true }; settle(); c.onAllNodesWithContentDescription("수신기 위치").onFirst().assertExists(); assertTrue(ie.deskOn)
        // 저장한 것을 다시 읽어도 같다
        val now = ie.now!!; assertEquals(now.desk, Ieum.read("i1", now.name, now.body()).desk)
    }

    @Test fun `쓴 것이 한 일에 적히고 고른 것을 판에 놓는다`() {
        open(); c.runOnIdle { ie.open("i1"); ie.spread(notes, "book", true, "소방설비기사 문서", "book-1") }; waitFor { notes.reader.bookId == "book" && !notes.reader.busy }; settle()
        fun TouchInjectionScope.at(x: Int, y: Int) = Offset(x * width / 360f, y * width / 360f)
        c.onNodeWithTag("book-1").performTouchInput { down(at(30, 97)) }; c.mainClock.advanceTimeBy(600); c.waitForIdle(); c.onNodeWithTag("book-1").performTouchInput { moveTo(at(90, 97)); advanceEventTime(30); moveTo(at(140, 97)); advanceEventTime(30); up() }; settle(); shot("dk-p-clip")
        val n = ie.pan.spots.size; hit("판에"); assertEquals(n + 1, ie.pan.spots.size); assertTrue(ie.now!!.things.values.any { it.kind == ThingKind.QUOTE }); assertTrue(ie.deskOn); shot("dk-p-toboard")
        assertTrue(ie.now!!.desk.log.last().text, ie.now!!.desk.log.last().text.startsWith("판에"))
    }
    @Test fun `빈 프로젝트는 책상에서 시작하고 어두운 화면도 본다`() { open(false, true); shot("dk-d-none"); hit("새 프로젝트"); assertTrue(ie.deskOn); shot("dk-d-new"); c.runOnIdle { ie.s.sheet = null; ie.files = true }; shot("dk-d-tree") }
}
