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

/** 그림으로 복사하고 붙여넣기 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class CopyTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(book: String? = "book", page: String? = "book-1"): CalState {
        val s = Sample.state()
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        s.links = listOf(Tie("t1", "book", "book-1", 1, "소방설비기사 문서", true, 1, eventId = "d"))
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }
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

    /** 시험마다 앱의 자리가 새로 생기는데 파일을 건네는 쪽은 처음 자리를 기억한다. 실제 앱에는 없는 일이다 */
    @org.junit.Before fun fresh() { androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null).let { (it as MutableMap<*, *>).clear() } }
    private fun board() = c.activity.getSystemService(android.content.ClipboardManager::class.java)
    /** 다른 앱이 붙여넣을 때처럼 주소로 읽는다 */
    private fun copied(): android.graphics.Bitmap { val x = board().primaryClip!!; assertTrue(x.description.hasMimeType("image/*")); return c.activity.contentResolver.openInputStream(x.getItemAt(0).uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) } }
    private fun keep(b: android.graphics.Bitmap, name: String) = java.io.File("build/outputs/roborazzi/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    private fun news(s: CalState) = try { waitFor { s.notice?.text == kr.ocrnote.ui.note.PictureClip.DONE } } catch (e: Throwable) { throw AssertionError("알림 ${s.notice?.text}, ${board().primaryClip}", e) }

    @Test fun `네모로 고르면 그림과 글자로 복사하고 노트에 붙여넣는다`() {
        val s = open(); tap("발췌"); drag(26, 60, 334, 184); shot("cp-menu"); text("그림 복사"); news(s); shot("cp-said")
        val b = copied(); keep(b, "cp-box"); assertEquals(124f / 308f, b.height.toFloat() / b.width, .03f); assertTrue("${b.width}", b.width > 1700)
        // 칠해 둔 형광펜도 보이는 그대로 담긴다
        val mark = b.getPixel(b.width / 3, (b.height * (68.5f - 60) / 124).toInt()); assertTrue(Integer.toHexString(mark), android.graphics.Color.blue(mark) < 200)
        // 노트의 넣기에서 붙인다
        c.runOnIdle { s.tab = 2; notes.openBook("study") }; waitFor { notes.editingBook && !notes.busy }; settle(); val had = saved("study")!!.sheets.flatMap { it.elements }.size
        c.onAllNodesWithContentDescription("넣기").onFirst().press(); settle(); shot("cp-add"); c.onNodeWithText("붙여넣기").performClick(); waitFor { saved("study")!!.sheets.flatMap { it.elements }.size == had + 1 }; settle(); shot("cp-note")
        val e = saved("study")!!.sheets.flatMap { it.elements }.last { it.imagePath != null }; assertEquals(b.width.toFloat() / b.height, e.w / e.h, .05f)
        assertEquals(b.width, android.graphics.BitmapFactory.decodeFile(notes.store.image(e.imagePath!!).path).width)
    }
    @Test fun `글자 복사와 글을 고른 복사는 글자다`() {
        val s = open(); tap("발췌"); drag(26, 60, 334, 112); text("글자 복사"); waitFor { s.notice?.text == "글을 복사했어요" }; assertTrue(board().primaryClip!!.getItemAt(0).text.contains("옴의 법칙"))
        tap("이동"); hold(30, 97, 140, 97); c.onNodeWithText("그림 복사").assertDoesNotExist(); text("복사"); assertEquals("이", board().primaryClip!!.getItemAt(0).text.toString().take(1))
    }
    @Test fun `올가미 밖은 희고 이어 오린 조각은 한 장이다`() {
        val s = open("book", "book-0"); tap("발췌"); drag(26, 60, 334, 420, "book-0"); text("이어 오리기"); settle(); drag(26, 90, 334, 180); text("그림 복사"); news(s)
        val b = copied(); keep(b, "cp-two"); assertEquals((360f + 90f) / 308f, b.height.toFloat() / b.width, .06f); c.runOnIdle { s.notice = null }
        tap("발췌"); text("올가미"); c.onNodeWithTag("book-1").performTouchInput { val l = listOf(180 to 112, 330 to 150, 180 to 190, 30 to 150, 180 to 112); down(at(180, 112)); l.zipWithNext { a, b -> for (i in 1..10) { advanceEventTime(8); moveTo(at(a.first + (b.first - a.first) * i / 10, a.second + (b.second - a.second) * i / 10)) } }; up() }; settle(); text("그림 복사"); news(s)
        val l = copied(); keep(l, "cp-loop"); assertEquals(-1, l.getPixel(3, 3)); assertTrue(l.getPixel(l.width / 2, l.height * 3 / 8) != -1)
    }
    private fun desk(): Pair<CalState, kr.itda.ui.ieum.IeumState> {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        val ie = kr.itda.ui.ieum.IeumState(s); ie.show(listOf(kr.itda.core.Ieum("i1", "점검", made = 1, touched = 2))); s.tab = 4
        c.setContent { ItdaTheme { App(s, notes, ie = ie, time = { s.now }) } }; settle(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false) }; settle(); return s to ie
    }
    @Test fun `판의 사진은 파일 그대로 복사되고 빈 곳을 꾹 눌러 붙인다`() = place("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 판에서도 복사하고 붙인다`() = place("t")
    private fun place(k: String) {
        val (s, ie) = desk(); val f = java.io.File(c.activity.filesDir, "photos/ex.jpg"); f.parentFile!!.mkdirs()
        android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(0xFF88AACC.toInt()); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
        c.runOnIdle { ie.place(listOf(kr.itda.core.Thing("ph", kr.itda.core.ThingKind.PHOTO, "", "photo:ex", ratio = 1.5f)), kr.itda.core.Pt(90f, 90f)) }; settle(); c.runOnIdle { s.notice = null; ie.sel = "ph" }; settle(); shot("cp-$k-card")
        c.onNodeWithContentDescription("이음판").performTouchInput { down(Offset(width * .5f, height * .6f)); advanceEventTime(700) }; c.mainClock.advanceTimeBy(700); c.onNodeWithText("그림 붙여넣기").assertDoesNotExist(); c.onNodeWithContentDescription("이음판").performTouchInput { up() }; settle()
        c.runOnIdle { ie.sel = "ph" }; settle(); c.onAllNodesWithText("그림 복사").onFirst().performScrollTo().performClick(); news(s)
        assertArrayEquals(f.readBytes(), c.activity.contentResolver.openInputStream(board().primaryClip!!.getItemAt(0).uri)!!.use { it.readBytes() })
        c.runOnIdle { ie.sel = null; s.notice = null }; settle()
        c.onNodeWithContentDescription("이음판").performTouchInput { down(Offset(width * .5f, height * .6f)) }; c.mainClock.advanceTimeBy(700); c.waitForIdle(); c.onNodeWithContentDescription("이음판").performTouchInput { up() }; settle(); shot("cp-$k-hold")
        val had = ie.pan.spots.size; c.onNodeWithText("그림 붙여넣기").performClick(); waitFor { ie.pan.spots.size == had + 1 }; settle(); shot("cp-$k-put"); c.onNodeWithText("그림 붙여넣기").assertDoesNotExist()
        val t = ie.now!!.things.values.last(); assertEquals(1.5f, t.ratio, .01f); assertTrue(java.io.File(c.activity.filesDir, "photos/${t.ref!!.removePrefix("photo:")}.jpg").exists())
        // 넣기의 메모에서도 붙인다
        c.runOnIdle { ie.panel = kr.itda.ui.ieum.Source.WRITE }; settle(); shot("cp-$k-write"); c.onNodeWithText("복사한 그림 붙여넣기").performClick(); waitFor { ie.pan.spots.size == had + 2 }
    }
    @Test fun `넣기에서 오린 노트도 그림으로 복사한다`() {
        val (s, ie) = desk(); c.runOnIdle { ie.panel = kr.itda.ui.ieum.Source.NOTE }; settle(); c.onAllNodesWithText("업무 회의").onLast().performClick(); settle(); c.onAllNodesWithContentDescription("1쪽 펼치기").onFirst().performClick(); settle(); waitFor { c.onAllNodesWithContentDescription("오려 올 쪽").fetchSemanticsNodes().isNotEmpty() }
        c.onNodeWithContentDescription("오려 올 쪽").performTouchInput { down(Offset(width * .05f, 20f)); for (i in 1..8) moveTo(Offset(width * (.05f + .11f * i), 20f + 30f * i), 16); up() }; settle(); shot("cp-panel"); c.onNodeWithText("그림 복사").performScrollTo().performClick(); news(s); keep(copied(), "cp-paper")
    }
}
