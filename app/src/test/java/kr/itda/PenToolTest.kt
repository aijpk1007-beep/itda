package kr.itda

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.core.note.Washi
import kr.ocrnote.data.*
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 가리개와 올가미. 펜은 S펜 신호를 흉내 낸다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi")
class PenToolTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private val colors = listOf(0xffefc4b8, 0xffb7d3c0, 0xffb5cbe6, 0xffefd9a0, 0xffcfc2e6, 0xffc9b79f).map { it.toInt() }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun open(): CalState {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = true)) }
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        val note = Note(id = "tape", title = "외우기", cover = "stripe", updatedAt = NoteSample.study.updatedAt + 1000, paper = Paper.LINED)
        val base = Sheet(Page(noteId = note.id, position = 0, paper = Paper.LINED)); val l = base.activeId
        fun text(i: Int, t: String) = Element(layerId = l, z = i, type = BlockType.TEXT, x = 40f, y = 40f + 48 * i, w = 420f, h = 30f, text = t)
        fun tape(i: Int, w: Washi, x: Float = 150f, y: Float = 54f + 48 * i, h: Float = 26f) = Stroke(id = w.name, layerId = l, z = 50 + i, tool = InkTool.TAPE, color = colors[i], width = h,
            points = InkPoints(listOf(InkPoint(x, y), InkPoint(x + 190, y)), 0, cover = w))
        runBlocking(Dispatchers.IO) { notes.store.save(Document(note, listOf(base.copy(elements = Washi.entries.mapIndexed { i, w -> text(i, "${i + 1}번 답은 ${w.label}") }, strokes = Washi.entries.mapIndexed { i, w -> tape(i, w) })))) }
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }
        settle(); c.runOnIdle { s.tab = 2; notes.openBook("tape") }; c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy }; settle(); return s
    }
    private fun pen(at: List<Offset>) { c.runOnIdle {
        val t = SystemClock.uptimeMillis(); val who = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        for (i in 0..at.size) {
            val p = at[minOf(i, at.lastIndex)]
            val e = MotionEvent.obtain(t, t + i * 8L, if (i == 0) MotionEvent.ACTION_DOWN else if (i == at.size) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE, 1, arrayOf(who),
                arrayOf(MotionEvent.PointerCoords().apply { x = p.x; y = p.y; pressure = .6f }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            c.activity.window.decorView.dispatchTouchEvent(e); e.recycle()
        }
    }; settle() }
    /** 화면에서 글이 있는 자리 */
    private fun line(i: Int) = c.onNodeWithText("${i + 1}번 답은", substring = true).fetchSemanticsNode().boundsInRoot
    private fun strokes() = notes.document!!.sheets.single().strokes

    @Test fun `가리개 무늬를 고르고 띠와 네모로 붙인다`() {
        open(); shot("tp-all")
        c.onNodeWithContentDescription("내 펜 6 가리개").performClick(); settle(); c.onNodeWithContentDescription("내 펜 6 가리개").performClick(); settle()
        c.onNodeWithContentDescription("무늬 꽃").performClick(); settle(); shot("tp-panel")
        c.onNodeWithText("네모").performClick(); settle(); c.onNodeWithContentDescription("내 펜 6 가리개").performClick(); settle()
        val k = (line(1).top - line(0).top) / 48f; val o = line(0).topLeft - Offset(40f, 40f) * k
        pen(listOf(60f to 360f, 200f to 400f, 330f to 460f).map { (x, y) -> o + Offset(x, y) * k })
        val box = strokes().last(); assertEquals(Washi.FLOWER, box.points.cover); assertEquals(100f, box.width, 3f); assertEquals(7, strokes().size)
        // 콕 누르면 말려 올라가고 다시 누르면 덮인다
        fun tap(i: Int) = pen(listOf(o + Offset(250f, 54f + 48 * i) * k))
        pen(listOf(o + Offset(450f, 80f) * k)); assertEquals(7, strokes().size)
        tap(2); tap(4); shot("tp-open"); tap(2); shot("tp-shut"); assertEquals(7, strokes().size)
        c.onNodeWithContentDescription("실행 취소").performClick(); settle(); assertEquals(6, strokes().size)
    }

    @Test fun `올가미로 고른 부분을 일정에 잇는다`() {
        val s = open(); val k = (line(1).top - line(0).top) / 48f; val o = line(0).topLeft - Offset(40f, 40f) * k
        c.onNodeWithContentDescription("올가미").performClick(); settle()
        pen(listOf(20f to 20f, 480f to 20f, 480f to 180f, 20f to 180f, 20f to 20f).map { (x, y) -> o + Offset(x, y) * k })
        c.onNodeWithText("잘라내기").assertIsDisplayed(); shot("tp-lasso"); c.onAllNodesWithText("잇기").onFirst().performClick(); settle(); shot("tp-tie")
        c.onAllNodesWithText("오늘").onLast().performScrollTo().performClick(); settle()
        val tie = s.links.single(); assertEquals("tape", tie.noteId); assertNotNull(tie.area)
        val dir = File(c.activity.filesDir, "ties"); c.waitUntil(15000) { c.waitForIdle(); Thread.sleep(40); dir.listFiles().orEmpty().any { it.length() > 0 } }
        dir.listFiles()!!.first().let { f -> android.graphics.BitmapFactory.decodeFile(f.path).let { b -> File("build/outputs/roborazzi/tp-part.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; assertTrue("${b.width}x${b.height} ${tie.area}", b.width > 200) } }
    }

    private fun myPen(i: Int) = c.onNodeWithContentDescription("내 펜 $i ", substring = true)

    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-420dpi")
    fun `휴대폰에서 펜 줄을 밀어 모든 종류를 꺼낸다`() {
        open(); if (c.onAllNodesWithContentDescription("펜으로 쓰기").fetchSemanticsNodes().isNotEmpty()) tap("펜으로 쓰기")
        shot("tp-row"); myPen(12).assertIsNotDisplayed()
        val row = myPen(2).fetchSemanticsNode().boundsInRoot
        c.onAllNodes(isRoot()).onFirst().performTouchInput { swipe(Offset(row.right, row.center.y), Offset(row.right - 900f, row.center.y), 300) }; settle()
        c.onAllNodes(isRoot()).onFirst().performTouchInput { swipe(Offset(row.right, row.center.y), Offset(row.right - 900f, row.center.y), 300) }; settle()
        shot("tp-row-end"); myPen(12).assertIsDisplayed().performClick(); settle()
myPen(12).assertIsDisplayed(); shot("tp-row-marker")
    }

    @Test fun `태블릿에서는 모든 펜이 한 줄에 보인다`() {
        open(); for (i in 1..12) myPen(i).assertIsDisplayed()
        shot("tp-row-tablet")
    }

    @Test fun `지우개로 가리개만 지우고 펜으로 돌아온다`() {
        open(); val k = (line(1).top - line(0).top) / 48f; val o = line(0).topLeft - Offset(40f, 40f) * k
        fun rub(y: Float) = pen((0..6).map { o + Offset(200f + it * 6, y) * k })
        tap("지우개"); rub(54f); assertEquals(6, strokes().size)
        tap("지우개"); text("가리개만"); tap("지운 뒤 펜으로"); shot("tp-eraser"); tap("지우개")
        rub(54f); assertEquals(5, strokes().size)
        // 펜으로 돌아왔으니 지우개를 한 번 누르면 창 없이 지우개만 쥔다
        tap("지우개"); c.onNodeWithText("지울 것").assertDoesNotExist()
        c.onNodeWithContentDescription("실행 취소").performClick(); settle(); assertEquals(6, strokes().size)
    }

    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun arrange(vararg names: String) { tap("더보기"); c.onNodeWithText("도구 줄 고치기").performScrollTo().performClick(); settle(); for (n in names) { c.onAllNodesWithText(n).onLast().performScrollTo().performClick(); settle() } }
    private fun back() { c.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss); settle() }

    @Test fun `도구 줄을 고치고 가리개를 한 번에 걷는다`() {
        open(); arrange("가리개 모두", "새 쪽", "교재 조각"); shot("tp-tools")
        text("사진"); c.onNodeWithText("넷까지 꺼낼 수 있어요", substring = true).assertExists()
        tap("가리개 모두 앞으로"); back(); shot("tp-bar")
        val x = listOf("가리개 모두", "층", "새 쪽", "교재 조각").map { c.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.left }; assertEquals(x.sorted(), x)
        tap("가리개 모두"); c.onNodeWithText("가리개를 모두 걷었어요").assertExists(); shot("tp-peel"); tap("가리개 모두"); c.onNodeWithText("가리개로 모두 가렸어요").assertExists()
        tap("새 쪽"); assertEquals(2, notes.document!!.sheets.size)
    }

    @Test fun `공책 위에 뜬 교재에서 조각을 가져온다`() {
        val s = open(); arrange("교재 조각"); back(); tap("교재 조각")
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("어떤 교재를 열까요").fetchSemanticsNodes().isNotEmpty() || notes.reader.isOpen }
        if (!notes.reader.isOpen) text("소방설비기사 교재")
        c.waitUntil(15000) { c.waitForIdle(); notes.reader.isOpen && !notes.reader.busy }; settle(); shot("tp-book")
        c.runOnIdle { notes.reader.open("book", "book-1") }; settle(); tap("네모로 고르기")
        fun TouchInjectionScope.at(x: Int, y: Int) = Offset(x * width / 360f, y * width / 360f)
        fun around() { c.onNodeWithTag("book-1").performTouchInput { down(at(26, 118)); for (i in 1..8) { advanceEventTime(16); moveTo(at(26 + 308 * i / 8, 118 + 66 * i / 8)) }; up() }; settle() }
        around(); shot("tp-book-pick"); assertEquals(6, strokes().size); text("공책에")
        c.waitUntil(15000) { c.waitForIdle(); s.notice?.text == "외우기 공책에 붙였어요" }; settle(); shot("tp-book-put")
        fun pieces() = notes.document!!.sheets.flatMap { it.elements }.filter { it.link != null }
        assertEquals("book-1", pieces().single().link!!.pageId)
        // 끌어다 놓으면 놓은 자리에 붙는다
        tap("네모로 고르기"); around(); c.onNodeWithTag("book-1").performTouchInput { down(at(180, 150)); for (i in 1..6) { advanceEventTime(16); moveBy(Offset(-120f, 10f)) }; up() }
        c.waitUntil(15000) { c.waitForIdle(); pieces().size == 2 }; settle(); shot("tp-book-drop")
        fun saved() = runBlocking(Dispatchers.IO) { notes.store.load("tape") }!!.sheets.flatMap { it.elements }.count { it.link != null }
        c.runOnIdle { notes.flush() }
        c.waitUntil(15000) { c.waitForIdle(); Thread.sleep(40); saved() == 2 }
        tap("교재 닫기"); c.onAllNodesWithTag("book-1").assertCountEquals(0); assertFalse(notes.reader.showsNote)
    }

    @Test @Config(qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi") fun `휴대폰은 교재를 골라 Viewer로 간다`() {
        val s = open(); arrange("교재 조각", "가리개 모두", "층", "도형"); shot("tp-tools-phone"); back(); text("펜"); shot("tp-bar-phone"); c.onNodeWithContentDescription("교재 조각").performScrollTo(); tap("교재 조각"); shot("tp-pick-phone"); text("소방설비기사 교재")
        c.waitUntil(15000) { c.waitForIdle(); s.tab == 3 && notes.reader.isOpen && !notes.reader.busy }; settle(); assertEquals("book", notes.reader.bookId)
        text("공책"); c.waitUntil(15000) { c.waitForIdle(); s.tab == 2 && notes.editingBook && !notes.busy }; assertEquals("tape", notes.document!!.note.id)
    }
}
