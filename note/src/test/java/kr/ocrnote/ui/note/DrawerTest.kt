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
        notes = ViewModelProvider(models, viewModelFactory { initializer { NotesModel(app, SavedStateHandle(), db) } })[NotesModel::class.java]; notes.ink.openWith(WriteFirst.PEN)
        val art = Art.photo(0)
        val bytes = java.io.ByteArrayOutputStream().also { art.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val note = Note(id = "pic", title = "사진 노트", cover = "stripe", updatedAt = System.currentTimeMillis(), paper = Paper.LINED)
            val base = Sheet(Page(noteId = note.id, position = 0, paper = Paper.LINED)); page = base.page.id
            val path = notes.store.copyImage(bytes.inputStream())
            notes.store.save(Document(note, listOf(base.copy(elements = if (w == 0f) emptyList() else listOf(Element(id = "e", layerId = base.activeId, z = 1, type = BlockType.IMAGE, x = x, y = y, w = w, h = h, imagePath = path))))))
        }
        c.setContent { OcrNoteTheme(false) { CompositionLocalProvider(LocalFrontBuffer provides false) { Surface { NotesScreen(notes) } } } }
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
