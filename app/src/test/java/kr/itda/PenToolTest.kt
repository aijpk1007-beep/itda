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
import kr.ocrnote.core.note.tapeBox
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
    private val hover = kr.ocrnote.ui.note.HoverButton()
    private val colors = listOf(0xffefc4b8, 0xffb7d3c0, 0xffb5cbe6, 0xffefd9a0, 0xffcfc2e6, 0xffc9b79f).map { it.toInt() }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun open(under: Boolean = false): CalState {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = true)) }
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        val note = Note(id = "tape", title = "외우기", cover = "stripe", updatedAt = NoteSample.study.updatedAt + 1000, paper = Paper.LINED)
        val base = Sheet(Page(noteId = note.id, position = 0, paper = Paper.LINED)); val l = base.activeId
        fun text(i: Int, t: String) = Element(layerId = l, z = i, type = BlockType.TEXT, x = 40f, y = 40f + 48 * i, w = 420f, h = 30f, text = t)
        fun tape(i: Int, w: Washi, x: Float = 150f, y: Float = 54f + 48 * i, h: Float = 26f) = Stroke(id = w.name, layerId = l, z = 50 + i, tool = InkTool.TAPE, color = colors[i], width = h,
            points = InkPoints(listOf(InkPoint(x, y), InkPoint(x + 190, y)), 0, cover = w))
        runBlocking(Dispatchers.IO) { notes.store.save(Document(note, listOf(base.copy(elements = Washi.entries.mapIndexed { i, w -> text(i, "${i + 1}번 답은 ${w.label}") }, strokes = Washi.entries.mapIndexed { i, w -> tape(i, w) } +
            // 물방울 가리개 아래에서 밖까지 이어지는 획
            listOfNotNull(Stroke(id = "under", layerId = l, z = 60, tool = InkTool.PEN, color = 0xff222222.toInt(), width = 2f, points = InkPoints(listOf(InkPoint(160f, 150f), InkPoint(380f, 150f)))).takeIf { under }))))) }
        c.setContent { ItdaTheme { androidx.compose.runtime.CompositionLocalProvider(kr.ocrnote.ui.note.LocalHover provides hover) { App(s, notes) { s.now } } } }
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
        c.onNodeWithContentDescription("내 펜 6 가리개").press(); settle(); c.onNodeWithContentDescription("내 펜 6 가리개").press(); settle()
        c.onNodeWithContentDescription("무늬 꽃").performClick(); settle(); shot("tp-panel")
        c.onNodeWithText("네모").performClick(); settle(); c.onNodeWithContentDescription("내 펜 6 가리개").press(); settle()
        val k = (line(1).top - line(0).top) / 48f; val o = line(0).topLeft - Offset(40f, 40f) * k
        pen(listOf(350f to 180f, 450f to 220f, 560f to 280f).map { (x, y) -> o + Offset(x, y) * k })
        val box = strokes().last(); assertEquals(Washi.FLOWER, box.points.cover); assertEquals(100f, box.width, 3f); assertEquals(7, strokes().size)
        // 콕 누르면 말려 올라가고 다시 누르면 덮인다
        fun tap(i: Int) = pen(listOf(o + Offset(250f, 54f + 48 * i) * k))
        pen(listOf(o + Offset(450f, 80f) * k)); assertEquals(7, strokes().size)
        tap(2); tap(4); shot("tp-open"); tap(2); shot("tp-shut"); assertEquals(7, strokes().size)
        c.onNodeWithContentDescription("되돌리기").performClick(); settle(); assertEquals(6, strokes().size)
    }

    @Test fun `올가미로 고른 부분을 일정에 잇는다`() {
        val s = open(); val k = (line(1).top - line(0).top) / 48f; val o = line(0).topLeft - Offset(40f, 40f) * k
        c.onNodeWithContentDescription("올가미").press(); settle()
        pen(listOf(20f to 20f, 480f to 20f, 480f to 180f, 20f to 180f, 20f to 20f).map { (x, y) -> o + Offset(x, y) * k })
        c.onNodeWithText("잘라내기").assertIsDisplayed(); shot("tp-lasso"); c.onAllNodesWithText("잇기").onFirst().performClick(); settle(); shot("tp-tie")
        c.onNodeWithText("날짜").performClick(); settle(); c.onAllNodesWithText("오늘").onLast().performClick(); settle(); c.onAllNodesWithText("잇기").onLast().performClick(); settle()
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
        shot("tp-row-end"); myPen(12).press(); settle()
myPen(12).assertIsDisplayed(); shot("tp-row-marker")
    }

    private fun carry(from: Offset, to: Offset, name: String? = null) {
        val root = c.onAllNodes(isRoot()).onFirst()
        root.performTouchInput { down(from); repeat(12) { i -> moveTo(from + (to - from) * ((i + 1) / 12f)) } }
        if (name != null) shot(name)
        root.performTouchInput { up() }; settle()
    }
    private fun grip() = c.onNodeWithContentDescription("펜 줄 옮기기").fetchSemanticsNode().boundsInRoot

    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-420dpi")
    fun `휴대폰에서 펜 줄을 띄우고 접고 다시 붙인다`() {
        open(); if (c.onAllNodesWithContentDescription("펜으로 쓰기").fetchSemanticsNodes().isNotEmpty()) tap("펜으로 쓰기")
        val d = 420 / 160f; val top = grip().center
        carry(top, Offset(180 * d, 500 * d), "bar-carry"); shot("bar-pill")
        // 떠 있을 때는 지금 펜과 색, 바로 전 펜만 있는 알약이다
        val pill = c.onNodeWithContentDescription("펜 줄 펼치기", substring = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("${pill.width / d}", pill.width < 160 * d); myPen(6).assertDoesNotExist()
        c.onNodeWithContentDescription("펜 줄 펼치기", substring = true).performClick(); settle(); shot("bar-open")
        myPen(6).assertIsDisplayed().performClick(); settle(); myPen(6).assertDoesNotExist(); c.onNodeWithContentDescription("펜 줄 펼치기, 지금은 가리개").assertIsDisplayed()
        // 옆에 붙이면 좁고, 화면 높이를 다 차지하지 않는다
        carry(grip().center, Offset(405 * d, 520 * d), "bar-zone"); shot("bar-side"); assertTrue(grip().left > 350 * d); assertEquals(48 * d, grip().width, 2f); assertTrue(grip().top > 230 * d)
        // 제목 줄 근처에 놓아도 위에 붙는다
        carry(grip().center, Offset(200 * d, 40 * d), "bar-top"); assertEquals(top.y, grip().center.y, 2f)
        carry(grip().center, Offset(200 * d, 870 * d)); shot("bar-bottom"); assertTrue(grip().top > 700 * d)
    }

    @Test fun `태블릿에서 펜 줄을 옆에 붙이고 띄운다`() {
        open(); carry(grip().center, Offset(10f, 900f), "bar-t-zone"); shot("bar-t-side"); myPen(1).assertIsDisplayed(); myPen(12).assertIsNotDisplayed(); assertTrue(grip().left < 20f)
        carry(grip().center, Offset(1000f, 900f)); shot("bar-t-float"); myPen(1).assertIsDisplayed(); c.onNodeWithContentDescription("펜 줄 펼치기", substring = true).assertDoesNotExist()
        carry(grip().center, Offset(1000f, 60f)); for (i in 1..12) myPen(i).assertIsDisplayed()
    }

    @Test fun `태블릿에서 펜 줄을 접고 편다`() {
        open(); c.onNodeWithContentDescription("펜 줄 접기").performClick(); settle(); shot("bar-t-few")
        myPen(1).assertDoesNotExist(); c.onNodeWithContentDescription("지우개").assertIsDisplayed()
        // 바로 전 펜으로 갈아탄다
        c.onNodeWithContentDescription("바로 전 펜", substring = true).performClick(); settle(); c.onNodeWithContentDescription("펜 줄 펼치기", substring = true).assertIsDisplayed().performClick(); settle(); myPen(1).assertIsDisplayed()
        c.onNodeWithContentDescription("펜 줄 옮기기").performTouchInput { doubleClick() }; settle(); myPen(1).assertDoesNotExist()
        // 떠 있는 줄은 쓰기 시작하면 접힌다
        c.onNodeWithContentDescription("펜 줄 펼치기", substring = true).performClick(); settle()
        carry(grip().center, Offset(1000f, 900f)); myPen(1).assertIsDisplayed(); myPen(6).performClick(); settle(); val at = paper(); pen(listOf(at(60f, 330f), at(100f, 330f), at(140f, 335f))); shot("bar-t-float-few"); myPen(1).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-420dpi")
    fun `마지막 쪽에서 위로 당겨 새 쪽을 만들고 펜 옆 손바닥은 무시한다`() {
        open(); tap("펜으로 쓰기"); val root = c.onRoot(); fun pages() = notes.document!!.sheets.size
        /** [hold]면 떼기 전에 잠깐 머문다 */
        fun drag(from: Float, to: Float, hold: Boolean = true) { root.performTouchInput { val x = width * .5f; down(Offset(x, height * from)); repeat(12) { moveTo(Offset(x, height * (from + (to - from) * (it + 1) / 12))) } }; if (hold) c.mainClock.advanceTimeBy(400); root.performTouchInput { up() }; settle() }
        fun hover(action: Int) = c.runOnIdle { val e = MotionEvent.obtain(0, SystemClock.uptimeMillis(), action, 1, arrayOf(MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_STYLUS }), arrayOf(MotionEvent.PointerCoords().apply { x = 9f; y = 900f }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0); hover.observe(e); e.recycle() }
        shot("new-foot")
        hover(MotionEvent.ACTION_HOVER_MOVE); drag(.8f, .25f); assertEquals(1, pages())
        hover(MotionEvent.ACTION_HOVER_EXIT); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(800))
        fun top(i: Int) = c.onNodeWithTag(notes.document!!.sheets[i].page.id).fetchSemanticsNode().positionInRoot.y
        // 끝까지 넘긴 손짓은 아무리 길어도 끝에서 멈춘다. 조금 당기거나 튕기면 제자리로 돌아온다
        val rest = top(0); drag(.85f, .05f); assertEquals(1, pages()); val still = top(0); assertTrue("$still", still < rest - 100)
        repeat(2) { drag(.8f, .6f) }; assertEquals(1, pages()); shot("new-short"); repeat(3) { drag(.85f, .2f, false) }; assertEquals(1, pages()); assertEquals(still, top(0), 2f)
        // 떼는 순간 보던 쪽이 건너뛰지 않고, 새 쪽이 바로 아래에 붙는다
        root.performTouchInput { val x = width * .5f; down(Offset(x, height * .85f)); repeat(14) { moveTo(Offset(x, height * (.85f - .045f * (it + 1)))) } }; c.mainClock.advanceTimeBy(400); shot("new-pull"); val held = top(0); assertTrue("$held $still", held < still - 100)
        root.performTouchInput { up() }; settle(); assertEquals(2, pages()); shot("new-added"); assertEquals(held, top(0), 2f)
        // 비어 있어도 당길 때마다 하나씩 는다. 되돌리기 한 번에 하나씩 빠진다
        repeat(8) { if (pages() < 3) drag(.85f, .2f) }; assertEquals(3, pages()); shot("new-page"); c.onNodeWithContentDescription("되돌리기").performClick(); settle(); assertEquals(2, pages())
        c.onNodeWithContentDescription("되돌리기").performClick(); settle(); assertEquals(1, pages())
    }

    @Test fun `태블릿에서는 모든 펜이 한 줄에 보인다`() {
        open(); for (i in 1..12) myPen(i).assertIsDisplayed()
        shot("tp-row-tablet")
    }

    /** 종이 위의 자리를 화면 자리로 바꾼다 */
    private fun paper(): (Float, Float) -> Offset { val k = (line(1).top - line(0).top) / 48f; val o = line(0).topLeft - Offset(40f, 40f) * k; return { x, y -> o + Offset(x, y) * k } }
    private fun tape(id: Washi) = strokes().filter { it.points.cover == id }.map { s -> s.points.tapeBox(s.width).let { it.x to it.x + it.w } }.sortedBy { it.first }

    @Test fun `지우개로 가리개를 지우고 펜으로 돌아온다`() {
        open(); val at = paper()
        fun rub(y: Float) = pen((0..6).map { at(200f + it * 6, y) })
        tap("지우개"); rub(54f); assertEquals(5, strokes().size)
        tap("되돌리기"); assertEquals(6, strokes().size)
        tap("지우개"); shot("tp-eraser"); tap("지우개 자세히"); shot("tp-eraser-more"); tap("가리개 지우기"); tap("지운 뒤 펜으로"); tap("지우개"); rub(54f); assertEquals(6, strokes().size)
        tap("지우개"); tap("지우개 자세히"); tap("가리개 지우기"); tap("지우개"); rub(54f); assertEquals(5, strokes().size)
        // 펜으로 돌아왔으니 지우개를 한 번 누르면 창 없이 지우개만 쥔다
        tap("지우개"); c.onNodeWithText("지울 것과 자세히").assertDoesNotExist()
        // 걷어 둔 가리개는 지우개에 걸리지 않는다
        tap("내 펜 6 가리개"); paper().let { now -> pen(listOf(now(245f, 54f + 48 * 2))) }; tap("지우개"); rub(54f + 48 * 2); assertEquals(5, strokes().size)
        tap("지우개"); tap("이 쪽 비우기"); assertEquals(0, strokes().size); tap("되돌리기"); assertEquals(5, strokes().size)
    }

    @Test fun `부분 지우개는 문지른 만큼만 뜯고 덮인 답은 남긴다`() {
        open(under = true); val at = paper()
        tap("지우개"); tap("지우개"); text("닿은 곳만"); tap("지우개")
        pen((0..6).map { at(220f + it * 5, 150f) }); shot("tp-torn")
        val (a, b) = tape(Washi.DOT); assertEquals(150f, a.first, 1f); assertEquals(208f, a.second, 3f); assertEquals(262f, b.first, 3f); assertEquals(340f, b.second, 1f)
        assertTrue(strokes().any { it.id == "under" }); assertTrue(strokes().any { it.id == Washi.DOT.name })
        // 이제 드러난 자리는 지워진다
        pen((0..4).map { at(228f + it * 3, 150f) }); assertFalse(strokes().any { it.id == "under" }); assertEquals(2, tape(Washi.DOT).size)
    }

    @Test fun `가리개를 꾹 눌러 고치고 올가미로 옮긴다`() {
        open(); tap("내 펜 6 가리개"); val at = paper(); val spot = at(245f, 150f); val id = Washi.DOT.name
        val t = SystemClock.uptimeMillis(); val who = MotionEvent.PointerProperties().apply { this.id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        fun send(action: Int, after: Long) = c.runOnIdle { MotionEvent.obtain(t, t + after, action, 1, arrayOf(who), arrayOf(MotionEvent.PointerCoords().apply { x = spot.x; y = spot.y; pressure = .6f }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0).let { c.activity.window.decorView.dispatchTouchEvent(it); it.recycle() } }
        send(MotionEvent.ACTION_DOWN, 0); settle(); c.mainClock.advanceTimeBy(700); settle(); c.onNodeWithContentDescription("가리개 옮기기").assertExists(); send(MotionEvent.ACTION_UP, 700); settle()
        c.onNodeWithContentDescription("가리개 옮기기").assertExists(); shot("tp-edit")
        tap("무늬 꽃"); assertEquals(Washi.FLOWER, strokes().first { it.id == id }.points.cover)
        fun box() = strokes().first { it.id == id }.let { it.points.tapeBox(it.width) }
        val k = at(1f, 0f).x - at(0f, 0f).x
        c.onNodeWithContentDescription("가리개 오른쪽 끝").performTouchInput { down(center); repeat(10) { moveBy(Offset(6f * k, 0f)) }; up() }; settle()
        box().let { assertEquals(150f, it.x, 1f); assertTrue("${it.w}", it.w in 225f..252f) }
        c.onNodeWithContentDescription("가리개 옮기기").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, 5f * k)) }; up() }; settle()
        assertTrue("${box().y}", box().y > 170f); shot("tp-edited")
        val n = strokes().size; pen(listOf(at(500f, 250f))); c.onNodeWithContentDescription("가리개 옮기기").assertDoesNotExist(); assertEquals(n, strokes().size)
        tap("올가미"); val now = paper(); pen(listOf(140f to 30f, 360f to 30f, 360f to 75f, 140f to 75f, 140f to 30f).map { (x, y) -> now(x, y) })
        c.onNodeWithText("잘라내기").assertIsDisplayed(); shot("tp-lasso-tape"); text("잘라내기"); assertEquals(n - 1, strokes().size); assertFalse(strokes().any { it.id == Washi.PLAIN.name })
    }

    private fun tap(label: String) { c.onNodeWithContentDescription(label).press(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun arrange(vararg names: String) { tap("더보기"); c.onNodeWithText("도구 줄 고치기").performScrollTo().performClick(); settle(); for (n in names) { c.onAllNodesWithText(n).onLast().performScrollTo().performClick(); settle() } }
    private fun back() { c.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss); settle() }

    @Test fun `도구 줄을 고치고 가리개를 한 번에 걷는다`() {
        // 층과 표는 늘 나와 있다. 밀어서 보는 줄이라 넷보다 많이 꺼낸다
        open(); arrange("가리개 모두", "새 쪽", "문서 조각"); shot("tp-tools")
        text("사진"); c.onNodeWithText("넷까지 꺼낼 수 있어요", substring = true).assertDoesNotExist()
        tap("가리개 모두 앞으로"); back(); shot("tp-bar")
        val x = listOf("가리개 모두", "새 쪽", "문서 조각", "사진").map { c.onNodeWithContentDescription(it).fetchSemanticsNode().positionInRoot.x }; assertEquals(x.sorted(), x)
        tap("가리개 모두"); c.onNodeWithText("가리개를 모두 걷었어요").assertExists(); shot("tp-peel"); tap("가리개 모두"); c.onNodeWithText("가리개로 모두 가렸어요").assertExists()
        tap("새 쪽"); assertEquals(2, notes.document!!.sheets.size)
    }

    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-420dpi") fun `펜 줄의 묶음으로 건너뛰고 순서를 바꾸고 접는다`() {
        open(); if (c.onAllNodesWithContentDescription("펜으로 쓰기").fetchSemanticsNodes().isNotEmpty()) tap("펜으로 쓰기")
        c.onNodeWithContentDescription("층").assertIsNotDisplayed(); tap("쪽 도구로"); c.onNodeWithContentDescription("층").assertIsDisplayed()
        tap("내 펜 도구로"); myPen(1).assertIsDisplayed(); tap("글씨 돕기 도구로")
        // 스마트선은 처음부터 켜져 있다. 누르면 꺼지고 다시 누르면 켜진다
        fun smart() = c.activity.getSharedPreferences("ink", 0).all.toString()
        val was = smart(); tap("스마트선"); val off = smart(); assertNotEquals(was, off); tap("스마트선"); assertNotEquals(off, smart())
        c.onNodeWithContentDescription("스마트선").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick); settle(); shot("tp-hand"); androidx.test.espresso.Espresso.pressBack(); settle()
        tap("순서 바꾸기"); shot("tp-order"); tap("쪽 앞으로"); tap("쪽 앞으로"); tap("쪽 앞으로"); tap("쪽 앞으로"); androidx.test.espresso.Espresso.pressBack(); settle()
        fun x(t: String) = c.onNodeWithContentDescription("$t 도구로").fetchSemanticsNode().positionInRoot.x
        assertTrue(x("쪽") < x("내 펜")); assertTrue(x("내 펜") < x("색과 굵기")); shot("tp-ordered")
        tap("펜 줄 접기"); c.onNodeWithContentDescription("쪽 도구로").assertDoesNotExist(); c.onNodeWithContentDescription("펜 줄 펼치기", substring = true).performClick(); settle(); c.onNodeWithContentDescription("쪽 도구로").assertExists()
    }

    @Test fun `공책 위에 뜬 교재에서 조각을 가져온다`() {
        val s = open(); arrange("문서 조각"); back(); tap("문서 조각")
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("어떤 문서를 열까요").fetchSemanticsNodes().isNotEmpty() || notes.reader.isOpen }
        if (!notes.reader.isOpen) text("소방설비기사 문서")
        c.waitUntil(15000) { c.waitForIdle(); notes.reader.isOpen && !notes.reader.busy }; settle(); shot("tp-book")
        c.runOnIdle { notes.reader.open("book", "book-1") }; settle(); tap("네모로 고르기")
        fun TouchInjectionScope.at(x: Int, y: Int) = Offset(x * width / 360f, y * width / 360f)
        fun around() { c.onNodeWithTag("book-1").performTouchInput { down(at(26, 118)); for (i in 1..8) { advanceEventTime(16); moveTo(at(26 + 308 * i / 8, 118 + 66 * i / 8)) }; up() }; settle() }
        around(); shot("tp-book-pick"); assertEquals(6, strokes().size); text("노트에")
        c.waitUntil(15000) { c.waitForIdle(); s.notice?.text == "외우기 노트에 붙였어요" }; settle(); shot("tp-book-put")
        fun pieces() = notes.document!!.sheets.flatMap { it.elements }.filter { it.link != null }
        assertEquals("book-1", pieces().single().link!!.pageId)
        // 끌어다 놓으면 놓은 자리에 붙는다
        tap("네모로 고르기"); around(); c.onNodeWithTag("book-1").performTouchInput { down(at(180, 150)); for (i in 1..6) { advanceEventTime(16); moveBy(Offset(-120f, 10f)) }; up() }
        c.waitUntil(15000) { c.waitForIdle(); pieces().size == 2 }; settle(); shot("tp-book-drop")
        fun saved() = runBlocking(Dispatchers.IO) { notes.store.load("tape") }!!.sheets.flatMap { it.elements }.count { it.link != null }
        c.runOnIdle { notes.flush() }
        c.waitUntil(15000) { c.waitForIdle(); Thread.sleep(40); saved() == 2 }
        tap("문서 닫기"); c.onAllNodesWithTag("book-1").assertCountEquals(0); assertFalse(notes.reader.showsNote)
    }

    @Test @Config(qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi") fun `휴대폰은 교재를 골라 Viewer로 간다`() {
        val s = open(); arrange("문서 조각", "가리개 모두"); shot("tp-tools-phone"); back(); text("펜"); shot("tp-bar-phone"); c.onNodeWithContentDescription("문서 조각").performScrollTo(); tap("문서 조각"); shot("tp-pick-phone"); text("소방설비기사 문서")
        c.waitUntil(15000) { c.waitForIdle(); s.tab == 3 && notes.reader.isOpen && !notes.reader.busy }; settle(); assertEquals("book", notes.reader.bookId)
        text("노트"); c.waitUntil(15000) { c.waitForIdle(); s.tab == 2 && notes.editingBook && !notes.busy }; assertEquals("tape", notes.document!!.note.id)
    }
}
