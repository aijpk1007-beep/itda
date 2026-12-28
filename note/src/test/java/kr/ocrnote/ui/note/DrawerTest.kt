package kr.ocrnote.ui.note

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import com.github.takahirom.roborazzi.captureRoboImage
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.Tilt
import kr.ocrnote.data.*
import kr.ocrnote.ui.theme.OcrNoteTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class DrawerTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private lateinit var page: String
    private lateinit var db: NoteDatabase
    private val shelf = SampleShelf()
    private val drawer = kr.ocrnote.ui.photo.PhotoDrawer(shelf)
    private val models = ViewModelStore()
    @org.junit.After fun close() { models.clear(); c.waitUntil(10000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); notes.cleanup.isCompleted } }

    @org.junit.Before fun warm() { android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 90, java.io.ByteArrayOutputStream()); android.graphics.ImageDecoder.createSource(java.io.File("x")) }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private val sheet get() = notes.document!!.sheets.first { it.page.id == page }
    private val picture get() = sheet.elements.first { it.type == BlockType.IMAGE }

    /** 그림 한 장이 놓인 노트를 연다 */
    private fun open(x: Float = 180f, y: Float = 150f, w: Float = 240f, h: Float = 160f) {
        val app = RuntimeEnvironment.getApplication(); db = Room.databaseBuilder(app, NoteDatabase::class.java, "drawer-${java.util.UUID.randomUUID()}.db").build()
        notes = ViewModelProvider(models, viewModelFactory { initializer { NotesModel(app, SavedStateHandle(), db) } })[NotesModel::class.java]; notes.ink.openWith(WriteFirst.PEN); notes.views.edit().putFloat("big", 1f).commit()
        val art = Art.photo(0)
        val bytes = java.io.ByteArrayOutputStream().also { art.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val note = Note(id = "pic", title = "사진 노트", cover = "stripe", updatedAt = System.currentTimeMillis(), paper = Paper.LINED)
            val base = Sheet(Page(noteId = note.id, position = 0, paper = Paper.LINED)); page = base.page.id
            val path = notes.store.copyImage(bytes.inputStream())
            notes.store.save(Document(note, listOf(base.copy(elements = if (w == 0f) emptyList() else listOf(Element(id = "e", layerId = base.activeId, z = 1, type = BlockType.IMAGE, x = x, y = y, w = w, h = h, imagePath = path))))))
        }
        c.setContent { OcrNoteTheme(false) { CompositionLocalProvider(LocalFrontBuffer provides false) { Surface { kr.ocrnote.ui.photo.DrawerHost(drawer) { NotesScreen(notes) } } } } }
        c.runOnIdle { notes.open("pic") }
        c.waitUntil(15000) { c.waitForIdle(); notes.document != null && !notes.busy }
        settle()
    }
    /** 쪽의 좌표를 화면의 좌표로 */
    private fun TouchInjectionScope.at(x: Float, y: Float) = Offset(x * width / sheet.page.width, y * width / sheet.page.width)
    private fun paper() = c.onNodeWithTag(page)

    @Test fun `그림을 돌리고 키우고 되돌린다`() {
        open(); paper().performTouchInput { click(at(300f, 230f)) }; settle(); assertEquals("e", notes.selected); shot("r-picked")
        // 아래 손잡이는 가운데(300, 230)에서 곧장 아래에 있다
        val gap = 34f * c.density.density / (c.activity.resources.displayMetrics.widthPixels / 595f)
        paper().performTouchInput { down(at(300f, 310f + gap)); for (a in 1..10) { val r = Math.toRadians(90.0 + 4.3 * a); val d = 80 + gap; moveTo(at((300 + d * Math.cos(r)).toFloat(), (230 + d * Math.sin(r)).toFloat())) } }
        c.waitForIdle(); shot("r-turning"); paper().performTouchInput { up() }; settle()
        assertEquals(45f, picture.angle); assertEquals(240f, picture.w, .1f); shot("r-45")
        // 모서리를 바깥으로 끌면 맞은편을 붙든 채 커진다
        val t = Tilt(PaperBox(picture.x, picture.y, picture.w, picture.h), picture.angle); val from = t.corners()[2]; val hold = t.corners()[0]
        paper().performTouchInput { down(at(from.x, from.y)); repeat(5) { moveBy(Offset((from.x - hold.x), (from.y - hold.y)) * (.05f * width / 595f)) }; up() }; settle()
        assertTrue("${picture.w}", picture.w in 290f..310f); assertEquals(45f, picture.angle)
        c.runOnIdle { notes.replay(true) }; settle(); assertEquals(240f, picture.w, .1f); c.runOnIdle { notes.replay(true) }; settle(); assertEquals(0f, picture.angle)
    }

    @Test fun `두 손가락으로 돌리고 벌리면 쪽은 그대로다`() {
        open(); paper().performTouchInput { click(at(300f, 230f)) }; settle(); val zoom = notes.zoom
        paper().performTouchInput {
            down(0, at(260f, 230f)); down(1, at(340f, 230f))
            for (i in 1..12) { val r = Math.toRadians(7.4 * i); val d = 40 + 2f * i; val dx = (d * Math.cos(r)).toFloat(); val dy = (d * Math.sin(r)).toFloat(); updatePointerTo(0, at(300 - dx, 230 - dy)); updatePointerTo(1, at(300 + dx, 230 + dy)); move() }
        }
        c.waitForIdle(); shot("r-twist"); paper().performTouchInput { up(0); up(1) }; settle()
        assertEquals(90f, picture.angle); assertEquals(384f, picture.w, 12f); assertEquals(zoom, notes.zoom); assertEquals("e", notes.selected); shot("r-90")
        // 고르지 않았으면 두 손가락은 쪽을 키운다
        c.runOnIdle { notes.selected = null }; settle(); val was = picture
        paper().performTouchInput { pinch(at(260f, 230f), at(180f, 230f), at(340f, 230f), at(420f, 230f)) }; settle()
        assertEquals(was, picture); assertTrue(notes.zoom > zoom)
    }

    @Test fun `돌린 그림을 다시 열어도 그대로이고 손잡이를 누르면 바로 선다`() {
        open(); c.runOnIdle { notes.replaceElement(page, picture, picture.copy(angle = 90f)) }; settle(); c.runOnIdle { notes.close() }; c.waitUntil(15000) { c.waitForIdle(); notes.document == null }
        c.runOnIdle { notes.open("pic") }; c.waitUntil(15000) { c.waitForIdle(); notes.document != null && !notes.busy }; settle(); assertEquals(90f, picture.angle)
        // 돌리기 전 자리의 왼쪽 끝은 이제 빈 종이다
        paper().performTouchInput { click(at(190f, 230f)) }; settle(); assertNull(notes.selected)
        paper().performTouchInput { click(at(300f, 120f)) }; settle(); assertEquals("e", notes.selected)
        val gap = 34f * c.density.density / (c.activity.resources.displayMetrics.widthPixels / 595f)
        paper().performTouchInput { click(at(220f - gap, 230f)) }; settle(); assertEquals(0f, picture.angle)
    }

    @Test fun `단추로 돌리고 뒤집고 눈금으로 비스듬히 돌린다`() {
        open(); paper().performTouchInput { click(at(300f, 230f)) }; settle(); text("돌리기"); shot("s-note"); val was = picture
        text("오른쪽으로"); assertEquals(90f, picture.angle); assertEquals(was.w, picture.w); text("왼쪽으로"); assertEquals(0f, picture.angle); assertEquals(was, picture)
        fun again() { c.runOnIdle { notes.replay(true) }; settle(); paper().performTouchInput { click(at(300f, 230f)) }; settle(); text("돌리기") }
        fun side(): Boolean { val b = readPhoto(notes.store.image(picture.imagePath!!)); val o = readPhoto(notes.store.image(was.imagePath!!)); fun near(x: Int, y: Int) = kotlin.math.abs(android.graphics.Color.red(b.getPixel(b.width - 1 - x, y)) - android.graphics.Color.red(o.getPixel(x, y))) < 24
            return listOf(.1f, .3f, .7f, .9f).all { near((o.width * it).toInt(), o.height / 3) } }
        text("좌우 뒤집기"); c.waitUntil(15000) { c.waitForIdle(); picture.imagePath != was.imagePath }; settle(); assertEquals(0f, picture.angle); assertTrue(side()); shot("s-note-across")
        again(); assertEquals(was, picture)
        text("상하 뒤집기"); c.waitUntil(15000) { c.waitForIdle(); picture.imagePath != was.imagePath }; settle(); assertEquals(180f, picture.angle); again()
        // 눈금을 끄는 동안에는 모습만 바뀌고 놓으면 한 번에 저장된다
        val d = c.onNodeWithContentDescription("각도"); d.performTouchInput { down(center); repeat(10) { moveBy(Offset(8f * density, 0f)) } }; c.waitForIdle(); assertEquals(0f, picture.angle); assertNotNull(notes.spinning); shot("s-note-dial")
        d.performTouchInput { up() }; settle(); assertNull(notes.spinning); assertTrue("${picture.angle}", picture.angle in 20f..34f); val a = picture.angle; c.runOnIdle { notes.replay(true) }; settle(); assertEquals(0f, picture.angle); c.runOnIdle { notes.replay(false) }; settle(); assertEquals(a, picture.angle); c.runOnIdle { notes.selected = "e" }; settle(); text("돌리기"); text("${a.toInt()}°"); assertEquals(0f, picture.angle)
    }

    @Test fun `사진 서랍에서 돌린 다음 오려 넣는다`() {
        open(w = 0f); openDrawer(); tap("예시 1"); c.waitUntil(10000) { c.waitForIdle(); drawer.big != null }; settle(); shot("s-big"); val x = drawer.big!!; val b = c.onNodeWithContentDescription("크게 본 예시 1").fetchSemanticsNode().boundsInRoot
        tap("오른쪽으로"); shot("s-big-right"); text("통째로"); c.waitUntil(10000) { c.waitForIdle(); images.size == 1 }; settle(); val made = readPhoto(notes.store.image(images[0].imagePath!!)); val old = runBlockingFull(x); assertEquals(old.width.toFloat() / old.height, made.height.toFloat() / made.width, .02f); assertEquals(made.width.toFloat() / made.height, images[0].w / images[0].h, .02f)
        // 왼쪽 아래에 있던 것이 왼쪽 위로 온다
        val p = old.getPixel(old.width / 10, old.height * 9 / 10); val q = made.getPixel(made.width / 10, made.height / 10); assertEquals(android.graphics.Color.red(p).toFloat(), android.graphics.Color.red(q).toFloat(), 30f)
        text("네모"); pen(listOf(b.center - Offset(60f, 40f), b.center + Offset(40f, 60f))); assertNotNull(drawer.cut); shot("s-big-cut"); tap("좌우 뒤집기"); assertNull(drawer.cut)
    }
    private fun runBlockingFull(x: kr.ocrnote.ui.photo.ShelfPhoto) = kotlinx.coroutines.runBlocking { shelf.full(x, 3000)!! }

    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun openDrawer() { tap("넣기"); text("사진"); c.waitUntil(10000) { c.waitForIdle(); drawer.photos != null }; settle() }
    private val images get() = sheet.elements.filter { it.type == BlockType.IMAGE }
    private fun cell(n: Int) = c.onNode(hasContentDescription("예시 $n") or hasContentDescription("예시 $n, 넣음")).fetchSemanticsNode().boundsInRoot
    /** 펜은 화면에 바로 보낸다 */
    private fun pen(path: List<Offset>) {
        val view = c.activity.window.decorView; val from = android.os.SystemClock.uptimeMillis(); var at = from
        fun send(action: Int, p: Offset) { val e = android.view.MotionEvent.obtain(from, at, action, 1, arrayOf(android.view.MotionEvent.PointerProperties().apply { id = 0; toolType = android.view.MotionEvent.TOOL_TYPE_STYLUS }), arrayOf(android.view.MotionEvent.PointerCoords().apply { x = p.x; y = p.y; pressure = .5f }), 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0); c.runOnUiThread { view.dispatchTouchEvent(e) }; c.waitForIdle(); at += 16 }
        send(android.view.MotionEvent.ACTION_DOWN, path[0])
        for (i in 1 until path.size) for (k in 1..6) send(android.view.MotionEvent.ACTION_MOVE, path[i - 1] + (path[i] - path[i - 1]) * (k / 6f))
        send(android.view.MotionEvent.ACTION_UP, path.last()); settle()
    }

    @Test fun `권한이 없으면 까닭을 말하고 닫힌다`() {
        shelf.can = kr.ocrnote.ui.photo.Access.NONE; drawer.access = shelf.access(); open(w = 0f); openDrawer(); shot("d-ask")
        c.onNodeWithText("사진첩을 보여 줄까요?").assertIsDisplayed(); c.onNodeWithText("휴대폰 사진 창 쓰기").assertIsDisplayed()
        tap("사진 서랍 닫기"); assertFalse(drawer.open)
        shelf.can = kr.ocrnote.ui.photo.Access.SOME; openDrawer(); c.onNodeWithText("고른 사진만 보입니다").assertIsDisplayed(); c.onNodeWithText("더 고르기").assertIsDisplayed()
    }

    @Test fun `끌어다 놓고 되돌리면 넣음이 사라진다`() {
        open(w = 0f); openDrawer(); shot("d-open"); val b = drawer.bounds; assertEquals(drawer.host.center.y, b.top, 8f)
        val from = cell(3).center; val to = paper().fetchSemanticsNode().boundsInRoot.let { Offset(it.left + it.width * .5f, it.top + it.width * .4f) }
        c.onRoot().performTouchInput { down(from); advanceEventTime(600); moveBy(Offset(1f, 1f)) }; c.mainClock.advanceTimeBy(600); c.waitForIdle(); assertNotNull(drawer.carry)
        c.onRoot().performTouchInput { for (i in 1..8) moveTo(from + (to - from) * (i / 8f)) }; settle(); assertTrue(drawer.low); c.onNodeWithContentDescription("놓일 자리 1곳").assertExists(); shot("d-carry")
        c.onRoot().performTouchInput { up() }; c.waitUntil(10000) { c.waitForIdle(); images.size == 1 }; settle(); shot("d-dropped")
        assertTrue(drawer.open); assertFalse(drawer.low); val e = images[0]; assertEquals(e.id, notes.selected); assertEquals(297f, e.x + e.w / 2, 6f)
        c.onNodeWithContentDescription("예시 3, 넣음").assertExists(); c.onNodeWithContentDescription("예시 2").assertExists()
        // 서랍 위에서 놓으면 아무 일도 없다
        c.onRoot().performTouchInput { down(from); advanceEventTime(600); moveBy(Offset(1f, 1f)) }; c.mainClock.advanceTimeBy(600); c.onRoot().performTouchInput { moveBy(Offset(60f, 60f)); up() }; settle(); assertEquals(1, images.size)
        c.runOnIdle { notes.replay(true) }; settle(); assertEquals(0, images.size); c.onNodeWithContentDescription("예시 3").assertExists()
    }

    @Test fun `여러 장을 골라 한꺼번에 넣는다`() {
        open(w = 0f); openDrawer(); text("여러 장"); for (n in listOf(1, 2, 5, 6)) tap("예시 $n"); c.onNodeWithText("4장 엮음").assertIsDisplayed(); shot("d-many")
        text("한꺼번에 넣기"); c.waitUntil(10000) { c.waitForIdle(); images.size == 4 }; settle(); shot("d-many-in")
        assertEquals(images[0].y, images[1].y); assertEquals(images[0].h, images[1].h, .1f); assertTrue(images[2].y > images[0].y); assertTrue(drawer.picks.isEmpty()); assertNull(notes.selected)
        // 한 번에 되돌려진다
        c.runOnIdle { notes.replay(true) }; settle(); assertEquals(0, images.size)
    }

    @Test fun `펜으로 둘러 엮고 하나를 끌면 모두 따라온다`() {
        open(w = 0f); openDrawer(); val a = cell(1); val z = cell(5)
        val g = 6f; pen(listOf(a.topLeft - Offset(g, g), Offset(z.right + g, a.top - g), z.bottomRight + Offset(g, g), Offset(a.left - g, z.bottom + g), a.topLeft - Offset(g, g)))
        assertEquals(4, drawer.picks.size); assertNull(drawer.carry); shot("d-rope")
        val to = paper().fetchSemanticsNode().boundsInRoot.let { Offset(it.center.x, it.top + it.width * .4f) }
        pen(listOf(cell(2).center, to)); c.waitUntil(10000) { c.waitForIdle(); images.size == 4 }
        // 펜으로 톡 누르면 커진다
        pen(listOf(cell(3).center)); assertNotNull(drawer.big)
    }

    @Test fun `두른 만큼 오려서 넣는다`() {
        open(w = 0f); openDrawer(); tap("예시 1"); c.waitUntil(10000) { c.waitForIdle(); drawer.big != null }; shot("d-big")
        val b = c.onNodeWithContentDescription("크게 본 예시 1").fetchSemanticsNode().boundsInRoot; val m = b.center; val r = b.height * .22f
        pen(List(25) { val t = Math.toRadians(it * 15.0); Offset(m.x + r * Math.cos(t).toFloat(), m.y + r * Math.sin(t).toFloat()) }); assertNotNull(drawer.cut); shot("d-cut")
        text("넣기"); c.waitUntil(10000) { c.waitForIdle(); images.size == 1 }; settle(); shot("d-cut-in"); val e = images[0]; assertEquals(1f, e.w / e.h, .08f)
        val made = android.graphics.BitmapFactory.decodeFile(notes.store.image(e.imagePath!!).path); assertEquals(0, android.graphics.Color.alpha(made.getPixel(1, 1))); assertEquals(255, android.graphics.Color.alpha(made.getPixel(made.width / 2, made.height / 2)))
        // 목록으로 돌아가 같은 사진을 또 넣는다
        tap("사진 목록으로"); c.onNodeWithContentDescription("예시 1, 넣음").assertExists()
        // 네모로 오리고 끌어 놓는다
        tap("예시 1, 넣음"); text("네모"); val n = c.onNodeWithContentDescription("크게 본 예시 1").fetchSemanticsNode().boundsInRoot.center; pen(listOf(n - Offset(r, r), n + Offset(r, r))); assertEquals(4, drawer.cut!!.size)
        pen(listOf(n, paper().fetchSemanticsNode().boundsInRoot.let { Offset(it.center.x, it.top + it.width * .36f) })); shot("d-second"); c.waitUntil(10000) { c.waitForIdle(); images.size == 2 }
    }

    @Test fun `잡아 내리면 닫히고 올리면 커진다`() {
        open(w = 0f); openDrawer(); val top = drawer.bounds.top; val x = drawer.bounds.center.x
        c.onRoot().performTouchInput { down(Offset(x, top + 20)); repeat(10) { advanceEventTime(30); moveBy(Offset(0f, -60f)) }; advanceEventTime(300); up() }; settle(); assertEquals(.86f, drawer.tall); shot("d-tall")
        tap("서랍 크기"); assertEquals(.5f, drawer.tall)
        // 손가락으로 천천히 밀어도 목록이 넘어가고, 펜은 옆 막대로 넘긴다
        val list = c.onNodeWithContentDescription("사진 목록"); val first = cell(1).top
        list.performTouchInput { down(center); repeat(40) { advanceEventTime(16); moveBy(Offset(0f, -6f)) }; advanceEventTime(200); up() }; settle(); assertTrue(cell(1).bottom < first + cell(5).height); assertTrue(drawer.picks.isEmpty()); assertNull(drawer.big)
        val bar = c.onNodeWithContentDescription("목록 넘기기").fetchSemanticsNode().boundsInRoot.center; pen(listOf(bar, bar + Offset(0f, 2000f))); c.onNodeWithContentDescription("예시 34").assertIsDisplayed(); shot("d-bottom"); pen(listOf(c.onNodeWithContentDescription("목록 넘기기").fetchSemanticsNode().boundsInRoot.center.let { it }, bar - Offset(0f, 2000f)))
        // 노트를 끝까지 밀 수 있다
        c.onRoot().performTouchInput { repeat(3) { swipe(Offset(width * .5f, top - 40), Offset(width * .5f, top - 40 - height * .25f), 200) } }; settle()
        assertTrue("${paper().fetchSemanticsNode().positionInRoot.y + paper().fetchSemanticsNode().size.height} $top", paper().fetchSemanticsNode().let { it.positionInRoot.y + it.size.height } <= drawer.bounds.top + 2); shot("d-end")
        // 머리줄을 잡고 내린다
        c.onNodeWithText("여러 장").performTouchInput { swipe(center, center + Offset(0f, 700f), 300) }; settle(); shot("d-head"); assertFalse("${drawer.tall} ${drawer.bounds} ${drawer.many} ${drawer.host}", drawer.open)
    }

    @Test @Config(qualifiers = "ko-rKR-sw800dp-w1280dp-h800dp-land-xhdpi") fun `태블릿에서는 옆에 붙는다`() {
        open(w = 0f); val was = paper().fetchSemanticsNode().boundsInRoot; openDrawer(); shot("dt-open"); assertEquals(drawer.host.right, drawer.bounds.right, 1f); assertTrue(paper().fetchSemanticsNode().boundsInRoot.right <= drawer.bounds.left + 1); assertTrue(was.width > 0)
        val from = cell(4).center; val to = paper().fetchSemanticsNode().boundsInRoot.let { Offset(it.center.x, 700f) }; pen(listOf(from, from)); if (drawer.big != null) tap("사진 목록으로")
        c.onRoot().performTouchInput { down(from); advanceEventTime(600); moveBy(Offset(1f, 1f)) }; c.mainClock.advanceTimeBy(600); c.onRoot().performTouchInput { for (i in 1..8) moveTo(from + (to - from) * (i / 8f)) }; settle(); shot("dt-carry"); c.onRoot().performTouchInput { up() }
        c.waitUntil(10000) { c.waitForIdle(); images.size == 1 }; assertTrue(drawer.open); shot("dt-in")
        // 손잡이를 왼쪽으로 멀리 끌면 옮겨 간다
        val grip = c.onNodeWithContentDescription("서랍 옮기기"); grip.performTouchInput { down(center); repeat(10) { advanceEventTime(30); moveBy(Offset(-140f, 0f)) }; advanceEventTime(300); up() }; settle(); assertEquals(drawer.host.left, drawer.bounds.left, 1f); shot("dt-left")
        c.onNodeWithContentDescription("서랍 옮기기").performTouchInput { down(center); repeat(5) { advanceEventTime(30); moveBy(Offset(-50f, 0f)) }; advanceEventTime(300); up() }; settle(); assertFalse(drawer.open)
    }
}

/** 예시 사진첩. 실제 사진이 아니다 */
class SampleShelf(private val count: Int = 34) : kr.ocrnote.ui.photo.PhotoShelf {
    var can = kr.ocrnote.ui.photo.Access.ALL
    private val made = HashMap<Int, android.graphics.Bitmap>()
    private fun art(i: Long) = synchronized(made) { made.getOrPut(((i - 1) % 15).toInt()) { Art.photo(((i - 1) % 15).toInt()) } }
    override fun access() = can
    override suspend fun list() = List(count) { i -> val b = art(i + 1L); kr.ocrnote.ui.photo.ShelfPhoto(i + 1L, android.net.Uri.parse("content://sample/${i + 1}"), "예시 ${i + 1}", b.width, b.height, listOf("카메라", "카메라", "스크린샷", "문서")[i % 4], "k${i + 1}") }
    override suspend fun thumb(p: kr.ocrnote.ui.photo.ShelfPhoto) = art(p.id)
    override suspend fun full(p: kr.ocrnote.ui.photo.ShelfPhoto, limit: Int) = art(p.id)
    override fun stream(p: kr.ocrnote.ui.photo.ShelfPhoto) = java.io.ByteArrayOutputStream().also { art(p.id).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray().inputStream()
}

/** 그려 만든 예시 사진. 실제 사진이 아니다 */
object Art {
    fun photo(i: Int): android.graphics.Bitmap = (if (i % 3 == 1) 600 to 900 else 900 to 600).let { (w, h) -> android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888) }.also { b ->
        val sky = longArrayOf(0xFFDCE9F2, 0xFFF6E3C8, 0xFFE4E0F2, 0xFFDDEEDF, 0xFFF4DCDC)[i % 5].toInt(); val hill = longArrayOf(0xFF5B9A78, 0xFFB9763B, 0xFF6F6BA8, 0xFF3F7F8C, 0xFFB45B62)[i % 5].toInt()
        android.graphics.Canvas(b).run {
            drawColor(sky); val q = android.graphics.Paint(1); fun dot(x: Float, y: Float, r: Float, k: Int) { q.color = k; drawCircle(b.width * x, b.height * y, b.width * r, q) }
            dot(.5f, 1.2f, .4f, hill); dot(.15f + .1f * (i % 4), 1.1f, .26f, androidx.core.graphics.ColorUtils.blendARGB(hill, -1, .25f)); dot(.72f - .12f * (i % 4), .28f, .08f, 0xFFF1B24A.toInt())
        }
    }
}
