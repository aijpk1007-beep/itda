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

    @Test fun `휴대폰에서 읽는다`() {
        open(); shot("v-read")
        tap("목차와 쪽 보기"); c.onNodeWithText("책갈피").assertExists(); shot("v-index")
        text("쪽"); shot("v-pages"); text("표시"); shot("v-marks"); c.onAllNodesWithText("시험에 자주 나옴").onFirst().assertExists()
        text("전류는 절반이 된다."); c.onNodeWithText("메모 고치기").assertExists(); shot("v-mark")
    }
    @Test fun `길게 눌러 글을 고르고 칠한다`() {
        open(); hold(30, 97, 140, 97); shot("v-pick")
        c.onNodeWithText("새 노트").assertDoesNotExist(); c.onNodeWithContentDescription("되돌리기").assertDoesNotExist(); tap("형광펜 초록")
        waitFor { marks().size == 3 }
        val m = marks().last(); assertEquals(MarkStyle.FILL, m.style); assertEquals(17, m.tint); assertEquals("이 관계를 옴의 법칙이라고", m.quote)
        tap("되돌리기"); waitFor { marks().size == 2 }
        tap("다시 하기"); waitFor { marks().size == 3 }
    }
    @Test fun `둘러싸서 공책에 붙이고 원문으로 돌아온다`() {
        val s = open(); tap("발췌"); drag(26, 118, 334, 184); shot("v-clip"); text("노트에"); shot("v-into"); text("전기 공부")
        waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }
        val e = saved("study")!!.sheets.flatMap { it.elements }.single { it.link != null }
        assertEquals("book-1", e.link!!.pageId); assertNotNull(e.imagePath); assertEquals(.072f, e.link!!.left, .02f)
        waitFor { settle(); true }; shot("v-clipped")
        text("보기"); waitFor { s.tab == 2 && notes.editingBook && !notes.busy }; settle(); shot("v-clip-note")
        c.onNodeWithText("문서 p.2", substring = true).performClick(); waitFor { s.tab == 3 }; ready(); assertEquals("book", notes.reader.bookId)
    }
    /** 문제가 다음 쪽으로 넘어가면 먼저 오린 조각을 두고 이어 오린다. 노트에는 한 장으로 붙는다 */
    @Test fun `여러 쪽에서 오려 한 장으로 붙인다`() {
        val s = open("book", "book-0"); tap("발췌"); drag(26, 60, 334, 420, "book-0"); shot("v-join-ask"); text("이어 오리기"); settle(); settle()
        c.onNodeWithText("조각 1개에 이어 붙일 곳을 고르세요").assertExists(); assertTrue(top("book-1") < 700f); shot("v-join-hold")
        // 그만두면 앞의 조각이 다시 골라진다
        tap("이어 오리기 그만"); c.onNodeWithText("다음 쪽에도 이어져요?").assertExists(); text("이어 오리기"); settle()
        drag(26, 90, 334, 180); shot("v-join-two"); c.onNodeWithText("조각 2개를 한 장으로 이어요").assertExists()
        text("노트에"); text("전기 공부"); waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }; c.onNodeWithText("이어 붙일 곳을 고르세요", substring = true).assertDoesNotExist()
        val e = saved("study")!!.sheets.flatMap { it.elements }.single { it.link != null }; assertEquals("book-0", e.link!!.pageId)
        val b = notes.store.image(e.imagePath!!).let { android.graphics.BitmapFactory.decodeFile(it.path) }; assertEquals((360f + 90f) / 308f, b.height.toFloat() / b.width, .06f)
        text("보기"); waitFor { s.tab == 2 && notes.editingBook && !notes.busy }; settle(); shot("v-join-note")
    }
    /** 어디서 열든 같은 보내기 창이다. Viewer 책장에서도 열린다 */
    @Test fun `보내기는 한 창에 모여 있다`() {
        open(); tap("더보기"); c.onNodeWithText("보내기").performScrollTo().performClick(); settle(); waitFor { c.onAllNodesWithText("다른 앱으로").fetchSemanticsNodes().isNotEmpty() }; shot("v-send")
        c.onNodeWithText("지금 2쪽").performClick(); settle(); text("다른 앱으로")
        fun sent(): android.content.Intent? { val go = org.robolectric.Shadows.shadowOf(c.activity).nextStartedActivity ?: return null; @Suppress("DEPRECATION") return go.getParcelableExtra(android.content.Intent.EXTRA_INTENT) }
        fun file(i: android.content.Intent): java.io.File { @Suppress("DEPRECATION") val u = i.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!; return java.io.File(c.activity.cacheDir, "backup-share").walk().single { it.isFile && it.name == u.lastPathSegment!!.substringAfterLast('/') } }
        var i: android.content.Intent? = null; waitFor { i = i ?: sent(); i != null }; assertEquals("application/pdf", i!!.type)
        val f = file(i!!); assertEquals("소방설비기사 문서.pdf", f.name); com.tom_roush.pdfbox.pdmodel.PDDocument.load(f).use { assertEquals(1, it.numberOfPages) }
        c.runOnIdle { notes.reader.toHome() }; settle(); c.onAllNodesWithText("펌프 매뉴얼").onFirst().performTouchInput { longClick() }; settle(); text("더보기"); text("보내기"); waitFor { c.onAllNodesWithText("it:da 파일").fetchSemanticsNodes().isNotEmpty() }
        text("it:da 파일"); shot("v-send-own"); c.onNodeWithText("인쇄").assertDoesNotExist(); text("다른 앱으로"); i = null; waitFor { i = i ?: sent(); i != null }
        val own = file(i!!); assertEquals("펌프 매뉴얼.ocrnote", own.name); java.util.zip.ZipFile(own).use { z -> assertNotNull(z.getEntry("rows.jsonl")) }
    }
    /** 동기화에서 글이 먼저 오고 파일이 뒤에 온다. 다시 열지 않아도 보인다 */
    @Test fun `문서 파일이 늦게 와도 꺼지지 않고 오면 보인다`() {
        val s = open(null); val id = runBlocking(Dispatchers.IO) { notes.store.load("book")!!.sheets[1].page.pdfId!! }; val f = java.io.File(c.activity.filesDir, "pdfs/$id.pdf"); val hid = java.io.File(f.path + ".away"); assertTrue(f.renameTo(hid))
        c.runOnIdle { s.tab = 3; notes.reader.open("book", "book-1") }; ready()
        fun waits() = c.onAllNodesWithText("문서 파일이 아직 오지 않았어요").fetchSemanticsNodes().isNotEmpty()
        waitFor { waits() }; shot("v-away"); assertTrue(hid.renameTo(f)); waitFor { !waits() }; settle(); shot("v-came")
    }
    @Test fun `일부분만 일정에 잇는다`() {
        val s = open(); tap("발췌"); drag(26, 118, 334, 184); c.onNodeWithText("잇기").performClick(); settle()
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
    @Test fun `문서에서도 노트의 펜을 모두 쓴다`() = penAll("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 문서에서도 노트의 펜을 모두 쓴다`() = penAll("t")
    /** [button]은 펜 단추가 눌리는 순간. 0이면 닿을 때부터고 -1이면 누르지 않는다 */
    private fun pen(vararg p: Pair<Int, Int>, button: Int = -1, up: Boolean = true) { val b = c.onNodeWithTag("book-1").fetchSemanticsNode(); val z = b.size.width / 360f; val l = p.toList(); val pts = l.zipWithNext().flatMap { (a, e) -> (0 until 6).map { Offset(a.first + (e.first - a.first) * it / 6f, a.second + (e.second - a.second) * it / 6f) } } + Offset(l.last().first.toFloat(), l.last().second.toFloat())
        c.runOnIdle { val t = android.os.SystemClock.uptimeMillis(); val who = android.view.MotionEvent.PointerProperties().apply { id = 0; toolType = android.view.MotionEvent.TOOL_TYPE_STYLUS }
            for (i in 0..(if (up) pts.size else pts.lastIndex)) { val q = b.positionInRoot + pts[minOf(i, pts.lastIndex)] * z
                val e = android.view.MotionEvent.obtain(t, t + i * 8L, if (i == 0) android.view.MotionEvent.ACTION_DOWN else if (i == pts.size) android.view.MotionEvent.ACTION_UP else android.view.MotionEvent.ACTION_MOVE, 1, arrayOf(who), arrayOf(android.view.MotionEvent.PointerCoords().apply { x = q.x; y = q.y; pressure = .6f }), 0, if (button in 0..i && i < pts.size) android.view.MotionEvent.BUTTON_STYLUS_PRIMARY else 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
                c.activity.window.decorView.dispatchTouchEvent(e); e.recycle() } }; settle() }
    private fun penAll(k: String) {
        open(); val phone = k == "p"; if (phone) shot("v-p-read"); tap("펜"); shot("v-$k-strip"); if (phone) { c.onNodeWithContentDescription("형광펜").assertDoesNotExist(); tap("펜 더 보기"); shot("v-p-stripall"); tap("펜 줄 접기"); tap("넣기"); shot("v-p-stripadd"); tap("도형"); shot("v-p-shape"); tap("내 펜 2 만년필") }
        for (t in if (phone) listOf("올가미", "지우개", "넣기", "펜 더 보기") else listOf("올가미", "도형", "스마트선")) c.onAllNodesWithContentDescription(t).onFirst().assertExists()
        fun strokes() = saved("book")!!.sheets[1].strokes.size
        val n = strokes(); pen(40 to 78, 110 to 84); waitFor { strokes() == n + 1 }
        // 둘러서 고르고 묻지 않고 지운 뒤 되돌린다
        c.onAllNodesWithContentDescription("올가미").onFirst().let { if (!phone) it.performScrollTo(); it.press() }; settle(); shot("v-$k-lasso")
        pen(25 to 60, 80 to 60, 130 to 62, 132 to 100, 80 to 102, 25 to 100, 25 to 62); shot("v-$k-lassoed")
        c.onAllNodesWithText("지우기").onLast().performClick(); waitFor { strokes() == n }; shot("v-$k-gone"); c.onAllNodesWithText("되돌리기").onFirst().performClick(); waitFor { strokes() == n + 1 }
        // 펜을 다시 누르면 줄이 접힌다
        tap(if (phone) "펜 놓기" else "펜"); c.onAllNodesWithContentDescription("스마트선").assertCountEquals(0); c.onAllNodesWithContentDescription("펜 더 보기").assertCountEquals(0)
        if (phone) { tap("펜"); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); c.onNodeWithContentDescription("형광펜").assertExists(); assertTrue(notes.reader.isOpen); tap("펜") }
        // 지우개를 두 번 누르면 노트와 같은 설정과 비우기가 나온다
        tap("지우개"); tap("지우개"); shot("v-$k-eraser"); if (phone) { c.onNodeWithContentDescription("펜 더 보기").assertExists(); tap("지우개 자세히"); shot("v-p-erasermore"); tap("지우개 자세히 접기") }; c.onNodeWithContentDescription("이 쪽 비우기").performScrollTo().press(); waitFor { strokes() == 0 }
    }
    @Test fun `무엇을 쥐었든 S펜 단추로 지운다`() {
        open(); fun strokes() = saved("book")!!.sheets[1].strokes.size
        val n = strokes(); val old = marks().map { it.id }.toSet()
        for (tool in listOf("형광펜", "이동", "발췌", "펜")) for (button in listOf(0, 1)) {
            // 자유롭게 그은 획과, 글에 맞춰 칠한 형광펜
            tap("펜"); pen(40 to 140, 110 to 146); waitFor { strokes() == n + 1 }; tap("펜 놓기")
            tap("형광펜"); pen(30 to 97, 140 to 97); waitFor { marks().size == old.size + 1 }
            if (tool != "형광펜") tap("이동"); if (tool == "발췌" || tool == "펜") tap(tool)
            if (tool == "형광펜" && button == 0) shot("v-button-before")
            pen(75 to 132, 75 to 154, button = button); pen(80 to 90, 80 to 106, button = button)
            waitFor { strokes() == n && marks().size == old.size }; assertEquals("$tool $button", old, marks().map { it.id }.toSet()); c.onAllNodesWithText("복사").assertCountEquals(0)
            // 단추를 떼면 쥐고 있던 도구 그대로다
            if (tool == "형광펜" && button == 0) shot("v-button-erased")
            when (tool) { "펜" -> tap("펜 놓기"); "이동" -> {}; else -> tap("이동") }
        }
    }
    @Test fun `올가미는 그리는 동안 펜이 지나간 자리만 긋는다`() {
        open(); tap("발췌"); text("올가미"); pen(180 to 112, 330 to 150, 180 to 190, up = false); shot("v-cut-live")
        val n = c.onNodeWithTag("book-1").fetchSemanticsNode(); val z = n.size.width / 360f; val o = n.positionInRoot; val v = c.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); c.runOnIdle { v.draw(android.graphics.Canvas(b)) }
        // 시작점과 펜 끝을 잇는 곧은 선(x = 180)도, 안을 칠한 색도 없다
        fun at(x: Float, y: Float) = b.getPixel((o.x + x * z).toInt(), (o.y + y * z).toInt())
        assertEquals(at(100f, 150f), at(180f, 150f)); assertEquals(at(100f, 150f), at(230f, 150f))
    }
    @Test fun `올가미로 발췌하면 두른 안쪽만 가져간다`() {
        val s = open(); tap("발췌"); shot("v-cut-bar"); text("올가미")
        fun loop() = pen(180 to 112, 330 to 150, 180 to 190, 30 to 150, 180 to 112)
        loop(); shot("v-cut-loop"); val area = tying(s).area!!; assertEquals(1, kr.ocrnote.core.note.decodeArea(area).size); assertTrue(kr.ocrnote.core.note.decodeLoop(area).size > 3)
        // 고른 모양은 다음에도 그대로다
        tap("발췌"); loop(); text("노트에"); text("전기 공부"); waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }
        val e = saved("study")!!.sheets.flatMap { it.elements }.single { it.link != null }
        val b = notes.store.image(e.imagePath!!).let { android.graphics.BitmapFactory.decodeFile(it.path) }
        assertEquals(0, android.graphics.Color.alpha(b.getPixel(3, 3))); assertEquals(255, android.graphics.Color.alpha(b.getPixel(b.width / 2, b.height / 2)))
        text("보기"); waitFor { s.tab == 2 && notes.editingBook && !notes.busy }; settle(); shot("v-cut-loop-note")
        // 이은 자리의 그림도 두른 안쪽만 남는다
        val x = Tie("p", "book", "book-1", 1, "소방설비기사 문서", true, 9, eventId = "d", area = area); val f = x.picture(c.activity); c.runOnIdle { s.links = s.links + x; c.activity.onBackPressedDispatcher.onBackPressed(); s.tab = 0 }; waitFor { f.exists() }
        assertEquals(-1, android.graphics.BitmapFactory.decodeFile(f.path).getPixel(3, 3))
    }
    @Test fun `오리지 않고 본문을 누르면 발췌 상자가 닫힌다`() {
        val s = open(); tap("발췌"); c.onNodeWithText("이 쪽 통째로").assertExists()
        c.onNodeWithTag("book-1").performTouchInput { click(Offset(width * .5f, height * .6f)) }; settle(); c.onNodeWithText("이 쪽 통째로").assertDoesNotExist(); assertFalse(notes.reader.full)
        // 끌면 전처럼 오린다
        tap("발췌"); c.onNodeWithTag("book-1").performTouchInput { swipe(Offset(width * .2f, height * .3f), Offset(width * .8f, height * .5f), 200) }; settle(); c.onNodeWithText("노트에").assertExists()
    }
    @Test fun `보고 있는 쪽을 통째로 가져간다`() {
        val s = open(); tap("발췌"); text("이 쪽 통째로"); shot("v-cut-page"); tying(s).let { assertEquals("book-1", it.pageId); assertEquals(null, it.area) }
        tap("발췌"); text("이 쪽 통째로"); text("노트에"); text("전기 공부"); waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }
        val l = saved("study")!!.sheets.flatMap { it.elements }.single { it.link != null }.link!!; assertEquals(0f, l.left); assertEquals(1f, l.bottom); shot("v-cut-page-done")
    }
    @Test @Config(qualifiers = "ko-rKR-w412dp-h600dp-420dpi") fun `발췌하다 화면 끝에 닿으면 쪽 끝까지 따라간다`() = rollDown()
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서도 쪽 끝까지 따라간다`() = rollDown()
    /** 고른 곳을 잇는 창에 담긴 것 */
    private fun tying(s: CalState): Tie { c.onNodeWithText("잇기").performClick(); settle(); return (s.sheet as Sheet.PlaceBook).options.single().also { c.runOnIdle { s.sheet = null }; settle() } }
    private fun rollDown() {
        val s = open("book", "book-0"); tap("발췌"); val page = saved("book")!!.sheets[0].page; val y = top("book-0")
        val node = c.onNodeWithTag("book-0"); val h = c.onNodeWithTag("reader").fetchSemanticsNode().boundsInRoot.bottom
        val w = node.fetchSemanticsNode().size.width; val from = Offset(w * .2f, w * .3f)
        node.performTouchInput { down(from); for (i in 1..8) { advanceEventTime(16); moveTo(Offset(width * .8f, from.y + (h - 4 - y - from.y) * i / 8)) } }
        // 손은 그대로 두고 기다린다
        repeat(150) { c.mainClock.advanceTimeByFrame() }; c.waitForIdle(); assertTrue("${top("book-0")} $y", top("book-0") < y); shot(if (w > 1200) "vt-cut-roll" else "v-cut-roll"); val stopped = top("book-0")
        repeat(60) { c.mainClock.advanceTimeByFrame() }; c.waitForIdle(); assertEquals(stopped, top("book-0"), 1f)
        node.performTouchInput { up() }; settle(); val b = kr.ocrnote.core.note.decodeArea(tying(s).area!!).single(); assertEquals(page.height, b.y + b.h, 1f)
    }
    @Test fun `여러 쪽을 골라 비운다`() {
        open(); tap("목차와 쪽 보기"); text("쪽"); text("여러 쪽 비우기"); text("쓴 쪽 모두"); shot("v-pages-empty"); text("쓴 것 비우기"); waitFor { saved("book")!!.sheets.all { it.strokes.isEmpty() && it.marks.isEmpty() } }
        c.onAllNodesWithText("되돌리기").onFirst().performClick(); waitFor { marks().size == 2 }
    }
    @Test fun `스티커메모는 손글씨로 길게 쓴다`() {
        open(); hold(30, 97, 140, 97); text("스티커"); val long = "회로 시험 전에 다시 보기. ".repeat(20).trim(); c.onNodeWithContentDescription("이 부분에 남길 말").performTextInput(long); shot("v-sticker"); text("저장"); waitFor { marks().any { it.memo == long } }
    }
    private fun look(): android.graphics.Bitmap { c.waitForIdle(); val v = c.activity.window.decorView; return android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { b -> c.runOnUiThread { v.draw(android.graphics.Canvas(b)) } } }
    /** 색을 고르는 창이 닫힌 채로 형광펜을 쥔다 */
    private fun mouse(x: Int, y: Int, x2: Int, y2: Int, up: Boolean = true) {
        c.onNodeWithTag("book-1").performMouseInput { moveTo(at(x, y)); press(); for (i in 1..10) moveTo(at(x + (x2 - x) * i / 10, y + (y2 - y) * i / 10), 16) }; c.waitForIdle(); if (up) lift()
    }
    private fun MouseInjectionScope.at(x: Int, y: Int) = Offset(x * width / 360f, y * width / 360f)
    private fun lift() { c.onNodeWithTag("book-1").performMouseInput { release() }; settle() }
    @Test fun `형광펜은 긋는 모습 그대로 남는다`() {
        open(); tap("형광펜"); settle()
        val before = saved("book")!!.sheets[1].strokes.size
        mouse(345, 60, 338, 250, up = false); shot("v-free-live"); val live = look(); lift()
        waitFor { saved("book")!!.sheets[1].strokes.size == before + 1 }; settle(); val left = look(); shot("v-free-left")
        var far = 0; for (y in live.height / 8 until live.height * 3 / 4 step 3) for (x in 0 until live.width * 93 / 100 step 3) if (kotlin.math.abs(android.graphics.Color.red(live.getPixel(x, y)) - android.graphics.Color.red(left.getPixel(x, y))) > 24) far++
        assertTrue("달라진 점 $far", far < 12)
        // 같은 색으로 겹쳐 그어도 어두워지지 않는다
        mouse(325, 215, 345, 90); waitFor { saved("book")!!.sheets[1].strokes.size == before + 2 }; shot("v-free-twice"); val twice = look(); 
        fun tone(b: android.graphics.Bitmap) = (live.height / 4 until live.height * 45 / 100 step 3).minOf { android.graphics.Color.blue(b.getPixel(live.width * 91 / 100, it)) }
        assertEquals(tone(left), tone(twice))
    }
    @Test fun `글을 칠하는 동안 손잡이 없이 칠해질 모습이 보인다`() {
        open(); tap("형광펜"); settle(); val n = marks().size
        mouse(30, 97, 140, 97, up = false); settle(); val live = look(); shot("v-brush-live"); assertEquals(n, marks().size); lift()
        waitFor { marks().size == n + 1 }; settle(); shot("v-brush-left"); val left = look()
        var far = 0; for (y in live.height / 8 until live.height * 3 / 4 step 3) for (x in 0 until live.width * 93 / 100 step 3) if (kotlin.math.abs(android.graphics.Color.red(live.getPixel(x, y)) - android.graphics.Color.red(left.getPixel(x, y))) > 24) far++
        assertTrue("달라진 점 $far", far < 12); assertEquals("이 관계를 옴의 법칙이라고", marks().last().quote)
    }
    @Test fun `줄 앞의 빈 곳에서 옆으로 그어도 그 줄을 칠한다`() {
        open(); tap("형광펜"); settle(); val n = marks().size
        mouse(18, 97, 140, 97); waitFor { marks().size == n + 1 }; assertEquals("이 관계를 옴의 법칙이라고", marks().last().quote)
    }
    /** 고른 글의 끝 손잡이에서 [dx]만큼 끈다 */
    private fun grip(right: Float, bottom: Float, dx: Int) = drag(right.toInt(), bottom.toInt(), right.toInt() + dx, bottom.toInt())
    @Test fun `꾹 누르면 낱말 하나만 골라지고 문장과 문단으로 늘린다`() {
        open(); NoLens.shown = 0; val n = marks().size; hold(30, 97, 30, 97); assertEquals(n, marks().size); assertTrue(NoLens.shown > 0); shot("v-word")
        c.onNodeWithText("단어").assertIsSelected(); text("문장"); shot("v-sentence"); c.onNodeWithText("문장").assertIsSelected(); text("문단"); shot("v-paragraph"); text("단어"); tap("형광펜 초록")
        waitFor { marks().size == n + 1 }; assertEquals("이", marks().last().quote)
    }
    @Test fun `형광펜을 쥐고 꾹 누르면 바로 칠해지고 손잡이로 글자까지 고친다`() {
        open(); tap("형광펜"); settle(); val n = marks().size
        hold(30, 97, 60, 97); waitFor { marks().size == n + 1 }; settle(); shot("v-hold-paint")
        val m = marks().last(); assertEquals("이 관계를", m.quote); val b = m.boxes.last(); val one = b.w / 5
        grip(b.x + b.w, b.y + b.h, -one.toInt()); waitFor { marks().last().quote != m.quote }; settle(); shot("v-grip")
        assertEquals("이 관계", marks().last().quote); assertEquals(m.id, marks().last().id); assertEquals(n + 1, marks().size)
        // 되돌리면 길이만 돌아온다. 칠한 곳을 다시 누르면 손잡이가 돌아온다
        tap("되돌리기"); waitFor { marks().last().quote == m.quote }
    }
    @Test fun `이미 칠한 곳을 누르면 손잡이가 다시 나온다`() {
        open(); hold(30, 97, 60, 97); tap("형광펜 노랑"); waitFor { marks().size == 3 }; settle(); val m = marks().last(); val b = m.boxes.last()
        c.onNodeWithTag("book-1").performTouchInput { click(at((b.x + 6).toInt(), (b.y + b.h / 2).toInt())) }; settle(); shot("v-again"); c.onNodeWithText("지우기").assertExists(); c.onNodeWithText("문장").assertExists()
        grip(b.x + b.w, b.y + b.h, 60); waitFor { marks().last().quote.length > m.quote.length }; assertEquals(m.id, marks().last().id)
    }
    private fun strip(from: Float, to: Float = from, wait: Long = 0, up: Boolean = true) {
        val n = c.onNodeWithContentDescription("쪽 위치"); n.performTouchInput { down(Offset(width * .3f, height * from)) }; if (wait > 0) { c.mainClock.advanceTimeBy(wait); c.waitForIdle() }
        if (to != from) n.performTouchInput { for (i in 1..6) { advanceEventTime(20); moveTo(Offset(width * .3f, height * (from + (to - from) * i / 6))) } }; settle(); if (up) { n.performTouchInput { up() }; settle() }
    }
    @Test fun `표시 띠를 누르면 가까운 표시로 가고 끌면 목록에서 고른다`() {
        open(); val d = saved("book")!!; val all = d.sheets.flatMapIndexed { i, s -> s.marks.map { (i + it.boxes[0].y / s.page.height) / d.sheets.size } }.sorted()
        c.onNodeWithContentDescription("쪽 위치").assertWidthIsAtLeast(androidx.compose.ui.unit.Dp(44f))
        // 책갈피 하나가 앞에 있어서 첫 형광펜은 두 번째다
        strip(all[0] + .01f); shot("v-stop"); c.onNodeWithText("표시 2 / 4").assertExists(); tap("다음 표시"); c.onNodeWithText("표시 3 / 4").assertExists(); tap("다음 표시"); assertEquals(2, notes.reader.book(c)); tap("보던 곳으로 돌아가기"); assertEquals(1, notes.reader.book(c)); c.onNodeWithText("표시 ", substring = true).assertDoesNotExist()
        strip(all[0], wait = 400, up = false); shot("v-stops"); c.onNodeWithContentDescription("쪽 위치").performTouchInput { moveTo(Offset(width * .3f, height * all[0] + 30f * density)) }; settle(); shot("v-stops2"); c.onNodeWithContentDescription("쪽 위치").performTouchInput { up() }; settle()
        c.onNodeWithText("표시 3 / 4").assertExists(); tap("표시 넘겨 보기 끝내기"); c.onNodeWithText("표시 3 / 4").assertDoesNotExist(); c.onNodeWithContentDescription("목차와 쪽 보기").assertExists()
    }
    @Test fun `메모를 남긴다`() {
        open(); hold(30, 97, 60, 97); text("스티커"); c.onNodeWithContentDescription("이 부분에 남길 말").performTextInput("외울 것"); shot("v-memo"); text("저장")
        waitFor { marks().any { it.memo == "외울 것" } }; shot("v-memo-on")
    }
    @Test fun `교재에서 찾는다`() {
        open(); tap("목차와 쪽 보기"); c.onNodeWithContentDescription("이 문서에서 찾기").performTextInput("전체 저항")
        waitFor { c.onAllNodesWithText("3곳").fetchSemanticsNodes().isNotEmpty() }; shot("v-find")
        // 고르면 찾기 칸이 뜨고 화살표로 넘어간다
        c.onAllNodesWithContentDescription("3쪽, 나란히", substring = true).onLast().performClick(); settle(); c.onNodeWithText("3 / 3").assertExists(); shot("v-found")
        tap("다음 결과"); c.onNodeWithText("1 / 3").assertExists(); tap("찾기 닫기"); assertEquals("", notes.reader.query())
    }
    private fun kr.ocrnote.ui.note.Reader.query() = javaClass.methods.first { it.name.startsWith("getQuery$") }.invoke(this) as String
    @Test fun `목차와 칠한 곳에서도 찾는다`() {
        open(); tap("글자 찾기"); c.onNodeWithContentDescription("찾을 말").performTextInput("옴의 법칙"); waitFor { c.onAllNodesWithText("찾는 중").fetchSemanticsNodes().isEmpty() }; settle(); shot("v-findbar")
        tap("찾은 곳 모두 보기"); c.onNodeWithText("목차와 책갈피").assertExists(); c.onNodeWithText("본문").assertExists(); shot("v-findlist")
    }
    @Test fun `스캔한 문서의 글자를 읽고 찾는다`() {
        val s = open(null); BookSample.scan(c.activity, notes, listOf(kr.ocrnote.core.note.PaperBox(28f, 67f, 240f, 17f) to "전류는 전압에 비례하고 저항에 반비례한다."))
        c.runOnIdle { s.tab = 3; notes.reader.open("scan", null) }; ready(); waitFor { c.onAllNodesWithText("할게요").fetchSemanticsNodes().isNotEmpty() }; shot("v-ask")
        text("할게요"); waitFor { (0..3).count { BookSample.scanned(c.activity, it) } == 4 }; settle()
        tap("글자 찾기"); c.onNodeWithContentDescription("찾을 말").performTextInput("저항에 반비례"); waitFor { c.onAllNodesWithText("4곳").fetchSemanticsNodes().isNotEmpty() }
        tap("찾은 곳 모두 보기"); shot("v-scanlist"); c.onNodeWithContentDescription("2쪽, 전류는", substring = true).performClick(); settle(); shot("v-scanhit")
        tap("찾기 닫기"); c.runOnIdle { trail.restart() }; tap("뒤로"); tap("찾기"); c.onNodeWithContentDescription("찾을 말").performTextInput("반비례"); waitFor { c.onAllNodesWithContentDescription("3곳 더 보기").fetchSemanticsNodes().isNotEmpty() }; tap("3곳 더 보기"); shot("vh-words")
        c.onNodeWithText("문서 2쪽: 전류는", substring = true).performClick(); ready(); assertEquals("반비례", notes.reader.query())
    }
    @Test fun `몰입 보기와 더보기`() {
        open(); tap("더보기"); shot("v-more"); text("미색"); text("밀어서"); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; shot("v-sepia")
        tap("크게 보기"); assertTrue(notes.reader.full); shot("v-full")
        c.onNodeWithTag("book-1").performTouchInput { click() }; settle(); assertFalse(notes.reader.full)
    }
    @Test fun `교재가 없으면 고르게 한다`() { val s = open(null); c.runOnIdle { s.tab = 3 }; settle(); shot("v-empty"); text("펌프 매뉴얼"); ready(); assertEquals("pump", notes.reader.bookId) }
    @Test fun `양식을 일정용으로 쓴다`() {
        val s = open("form", null); shot("v-form"); text("일정용으로 쓰기"); shot("v-uses")
        c.onAllNodesWithText("오늘 날짜에").onLast().performClick(); waitFor { notes.reader.bookId != "form" && notes.reader.isOpen && !notes.reader.busy }; settle(); shot("v-copy")
        val id = notes.reader.bookId!!; assertEquals("form", saved(id)!!.note.formId); assertEquals(id, s.links.last().noteId); assertEquals(s.today, s.links.last().day)
        c.runOnIdle { s.notice!!.undo!!() }; waitFor { notes.reader.bookId == "form" }; assertTrue(s.links.none { it.noteId == id })
    }

    private val trail = kr.itda.ui.Trail()
    private fun back() { c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun top(page: String) = c.onNodeWithTag(page).fetchSemanticsNode().boundsInRoot.top

    @Test fun `첫 화면에서 고르고 돌아온다`() {
        val s = open(null); c.runOnIdle { s.links = s.links + Tie("t2", "pump", "pump-0", 0, "펌프 매뉴얼", true, 2, day = s.today); s.tab = 3 }; settle(); settle(); shot("vh-first")
        c.onNodeWithText("오늘 쓸 문서").assertExists(); c.onNodeWithContentDescription("보기 방식, 지금은 표지").assertExists(); c.onNodeWithText("이어 읽기").assertDoesNotExist()
        c.onNodeWithText("오늘 날짜에 이음").performClick(); ready(); assertEquals("pump", notes.reader.bookId); assertFalse(notes.reader.home)
        // 다른 탭에 다녀와도 보던 쪽 그대로다
        c.runOnIdle { s.tab = 1 }; settle(); c.runOnIdle { s.tab = 3 }; ready(); assertFalse(notes.reader.home)
        c.runOnIdle { trail.restart() }; tap("뒤로"); assertTrue(notes.reader.home); c.onNodeWithText("이어 읽기").assertExists()
        tap("찾기"); c.onNodeWithContentDescription("찾을 말").performTextInput("소방"); waitFor { c.onAllNodesWithContentDescription("문서 1개").fetchSemanticsNodes().isNotEmpty() }; shot("vh-find"); text("소방설비기사 문서"); ready(); assertEquals("book", notes.reader.bookId)
        back(); assertTrue(notes.reader.home); assertEquals(3, s.find); back(); assertNull(s.find); shot("vh-more"); c.onNodeWithText("오늘 날짜에 이음").assertExists()
        tap("보기 방식, 지금은 표지"); text("목록"); shot("vh-list"); tap("보기 방식, 지금은 목록"); text("표지"); text("거르기"); shot("vh-filter"); text("안 읽음"); settle(); shot("vh-new")
        c.onNodeWithText("이어 읽기").assertDoesNotExist(); back(); c.onNodeWithText("이어 읽기").assertExists(); tap("정렬, 최근 읽은 순"); text("이름순"); shot("vh-order"); c.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss); settle()
        // 일정에서 열면 일정으로 돌아간다
        c.runOnIdle { s.tab = 0 }; settle(); c.runOnIdle { s.tab = 3; notes.reader.open("book") }; ready(); c.onNodeWithText("소방설비기사 문서").performClick(); settle(); shot("vh-recent"); text("전체 문서"); assertTrue(notes.reader.home)
    }
    /** S펜으로 [from]에서 [to]까지. [wait]만큼 멈췄다가 움직인다 */
    private fun stylus(page: String, from: Offset, to: Offset, wait: Long = 0) {
        val start = c.onNodeWithTag(page).fetchSemanticsNode().positionInRoot; val host = c.activity.window.decorView
        val time = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, at: Offset, after: Long) = c.runOnUiThread {
            val e = android.view.MotionEvent.obtain(time, time + after, action, 1, arrayOf(android.view.MotionEvent.PointerProperties().apply { id = 0; toolType = android.view.MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(android.view.MotionEvent.PointerCoords().apply { x = at.x + start.x; y = at.y + start.y; pressure = .6f }), 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
            host.dispatchTouchEvent(e); e.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN, from, 0); if (wait > 0) { c.mainClock.advanceTimeBy(wait); c.waitForIdle() }
        for (i in 1..8) send(android.view.MotionEvent.ACTION_MOVE, from + (to - from) * (i / 8f), wait + i * 40)
        send(android.view.MotionEvent.ACTION_UP, to, wait + 400); settle()
    }
    @Test fun `S펜으로 밀면 넘어가고 꾹 누르면 글을 고른다`() {
        open("book", "book-0"); val y = top("book-0"); val w = c.onNodeWithTag("book-0").fetchSemanticsNode().size.width.toFloat()
        stylus("book-0", Offset(w * .5f, w * .9f), Offset(w * .5f, w * .4f))
        assertTrue("${top("book-0")} $y", top("book-0") < y); c.onAllNodesWithText("복사").assertCountEquals(0)
    }
    @Test fun `S펜을 꾹 누르면 글을 고른다`() {
        open(); val y = top("book-1"); val k = c.onNodeWithTag("book-1").fetchSemanticsNode().size.width / 360f
        stylus("book-1", Offset(30 * k, 97 * k), Offset(140 * k, 97 * k), 600)
        assertEquals(y, top("book-1"), 1f); c.onAllNodesWithText("복사").onFirst().assertExists()
    }
    @Test fun `읽어 내려가도 메뉴는 그대로다`() {
        open("book", "book-0"); val y = top("book-0")
        c.onNodeWithTag("reader").performTouchInput { val x = width * .5f; swipe(Offset(x, height * .8f), Offset(x, height * .6f), 3000) }; settle()
        assertFalse(notes.reader.full); shot("v-scrolled"); assertTrue(top("book-0") < y)
        // 쪽 가운데를 눌러도 치우지 않는다. 크게 보기에서는 누르면 돌아온다
        c.onNodeWithTag("book-0").performTouchInput { click(Offset(width * .5f, height * .8f)) }; settle(); assertFalse(notes.reader.full); val moved = top("book-0")
        tap("크게 보기"); assertTrue(notes.reader.full); assertEquals(moved, top("book-0"), 1f)
        back(); assertFalse(notes.reader.full); assertFalse(notes.reader.home)
    }
    @Test fun `책장을 넘긴다`() {
        open("book", "book-0"); tap("더보기"); text("책처럼"); back(); shot("v-curl")
        val r = c.onNodeWithTag("reader")
        r.performTouchInput { down(Offset(width * .85f, height * .75f)); repeat(8) { advanceEventTime(16); moveBy(Offset(-width * .05f, -height * .012f)) } }; shot("v-curl-mid")
        r.performTouchInput { repeat(5) { advanceEventTime(16); moveBy(Offset(-width * .05f, 0f)) }; up() }; settle(); shot("v-curl-end"); waitFor { notes.reader.book(c) == 1 }; shot("v-curl-next")
        // 양옆을 눌러도 넘어간다
        r.performTouchInput { click(Offset(width * .95f, height * .5f)) }; settle(); waitFor { notes.reader.book(c) == 2 }
        r.performTouchInput { click(Offset(width * .05f, height * .5f)) }; settle(); waitFor { notes.reader.book(c) == 1 }
        // 살짝 스치면 제자리로 온다
        r.performTouchInput { down(Offset(width * .8f, height * .6f)); repeat(3) { advanceEventTime(120); moveBy(Offset(-width * .04f, 0f)) }; advanceEventTime(200); moveBy(Offset(-.1f, 0f)); up() }; settle(); assertEquals(1, notes.reader.book(c))
        tap("더보기"); text("쪽 고정"); back(); r.performTouchInput { swipeLeft() }; settle(); assertEquals(1, notes.reader.book(c)); shot("v-pinned"); tap("쪽 고정 풀기")
    }
    @Test fun `쪽 손잡이로 훑고 돌아간다`() {
        open("book", "book-0"); val s = c.onNodeWithContentDescription("쪽 위치")
        s.performTouchInput { down(Offset(width * .8f, height * .1f)); repeat(8) { advanceEventTime(16); moveTo(Offset(width * .8f, height * (.12f + .1f * it))) } }; c.mainClock.advanceTimeBy(200); settle(); settle(); shot("v-scrub"); assertEquals(0, notes.reader.book(c))
        s.performTouchInput { up() }; settle(); waitFor { notes.reader.book(c) == 3 }; shot("v-back"); c.onNodeWithText("1쪽으로 돌아가기").performClick(); settle(); waitFor { notes.reader.book(c) == 0 }
    }
    @Test fun `두 단을 한 단씩 읽는다`() {
        val s = open(null); BookSample.columns(c.activity, notes); c.runOnIdle { s.tab = 3; notes.reader.open("two") }; ready(); shot("v-two")
        tap("더보기"); shot("v-ways"); text("단 따라 읽기"); back(); settle(); assertTrue(c.onAllNodesWithTag("two-0").fetchSemanticsNodes().size > 1); shot("v-column")
    }
    /** 지금 보는 쪽 */
    private fun kr.ocrnote.ui.note.Reader.book(x: Any): Int { val b = javaClass.methods.first { it.name.startsWith("getBook$") }.invoke(this) as NotesModel; return b.current }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 읽는다`() {
        open(); shot("vt-read"); text("표시"); shot("vt-marks"); tap("노트 작은 창"); waitFor { notes.editingBook && !notes.busy }; shot("vt-window")
        tap("나란히 보기"); shot("vt-both")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 발췌를 끌어다 놓는다`() {
        val s = open(); text("나란히"); waitFor { notes.editingBook && !notes.busy }; settle()
        tap("발췌"); drag(26, 118, 334, 184); shot("vt-pick")
        c.onNodeWithTag("book-1").performTouchInput { down(at(180, 150)); for (i in 1..6) { advanceEventTime(16); moveBy(Offset(150f, 10f)) }; up() }; waitFor { s.notice?.text == "전기 공부 노트에 붙였어요" }
        shot("vt-dropped")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `두 쪽 펼침`() {
        open(); tap("더보기"); text("책처럼"); back(); shot("vt-spread"); val r = c.onNodeWithTag("reader")
        r.performTouchInput { down(Offset(width * .6f, height * .8f)); repeat(8) { advanceEventTime(16); moveBy(Offset(-width * .035f, -height * .01f)) } }; shot("vt-spread-mid"); r.performTouchInput { up() }; settle(); shot("vt-spread-next")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 첫 화면`() { val s = open(null); c.runOnIdle { s.tab = 3 }; settle(); settle(); shot("vt-home") }

    @Test fun `단추로 넘겼다가 돌아오면 보던 자리다`() {
        open(page = null); val book = notes.reader.javaClass.methods.first { it.name.startsWith("getBook") && it.returnType == NotesModel::class.java }.invoke(notes.reader) as NotesModel
        c.runOnIdle { book.zoom = 2.5f }; settle()
        fun top(i: Int) = c.onNodeWithTag("book-$i").fetchSemanticsNode().positionInRoot.y
        val first = book.current; assertEquals(0, first)
        val head = top(0); c.onNodeWithTag("reader").performTouchInput { swipe(Offset(200f, height * .7f), Offset(200f, height * .5f), 1500) }; settle(); val seen = top(0); assertTrue("$head $seen", seen < head - 50)
        tap("다음 쪽"); assertEquals(1, book.current); val there = top(1)
        tap("이전 쪽"); assertEquals(0, book.current); assertEquals("맨 위 $head, 떠난 자리 $seen, 다음 쪽 $there", seen, top(0), 3f)
    }
}
