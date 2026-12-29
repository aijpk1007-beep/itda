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
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.picture
import kr.itda.ui.cal.sweepPhotos
import kr.ocrnote.ui.note.savePhoto
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class PhotoTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun open(): CalState {
        val s = Sample.state(); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes)
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    /** 배전반을 찍은 것처럼 그린 예시 사진 */
    private fun sample(w: Int = 1600, h: Int = 1200, turn: Int? = null): Uri {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val k = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        k.drawColor(0xffcfd8d3.toInt()); p.color = 0xff6f7f86.toInt(); k.drawRoundRect(w * .2f, h * .1f, w * .8f, h * .92f, 30f, 30f, p)
        for (y in 0..2) for (x in 0..3) { p.color = 0xffe9ecea.toInt(); val l = w * (.25f + x * .13f); val t = h * (.2f + y * .22f); k.drawRect(l, t, l + w * .1f, t + h * .16f, p); p.color = if ((x + y) % 3 == 0) 0xffc0504d.toInt() else 0xff4f8f63.toInt(); k.drawCircle(l + w * .05f, t + h * .05f, w * .015f, p) }
        val f = File(c.activity.cacheDir, "sample-$w-$h-$turn.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (turn != null) ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "$turn"); setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,33/1,0/1"); setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N"); saveAttributes() }
        return Uri.fromFile(f)
    }
    /** 고르기 화면에서 고른 것처럼 돌려준다 */
    private fun choose(uri: Uri) {
        c.onNodeWithText("사진 고르기").performScrollTo().performClick(); settle()
        // 사진첩을 허용하지 않아도 휴대폰의 사진 창으로 넣는다
        c.onNodeWithText("휴대폰 사진 창 쓰기").performClick(); settle()
        val asked = shadowOf(c.activity).nextStartedActivityForResult
        assertNotNull(asked); c.runOnIdle { shadowOf(c.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().setData(uri)) }
    }

    @Test fun `사진을 일정에 잇고 크게 보고 뺀다`() {
        val s = open(); c.runOnIdle { s.sheet = Sheet.Attach(Target("h")) }; shot("ph-attach")
        val before = s.links.size; choose(sample())
        c.waitUntil(15000) { c.waitForIdle(); s.links.size == before + 1 }
        val x = s.links.last(); assertTrue(x.photo); assertEquals("h", x.eventId); assertTrue(x.picture(c.activity).exists()); shot("ph-tied")
        c.runOnIdle { s.sheet = Sheet.Ties(Target("h")) }; shot("ph-list")
        c.runOnIdle { s.sheet = Sheet.Photo(x) }; shot("ph-large")
        c.onNodeWithText("사진 빼기").performClick(); settle(); assertFalse(s.links.any { it.id == x.id })
        c.runOnIdle { s.notice!!.undo!!.invoke() }; settle(); assertTrue(s.links.any { it.id == x.id })
    }
    /** 파일로 둔 예시 사진첩 */
    private inner class Files : kr.ocrnote.ui.photo.PhotoShelf {
        val l = List(8) { i -> val (w, h) = if (i % 3 == 1) 600 + i to 900 else 900 + i to 600; kr.ocrnote.ui.photo.ShelfPhoto(i + 1L, sample(w, h), "예시 ${i + 1}", w, h, "카메라", "k$i") }
        private fun read(p: kr.ocrnote.ui.photo.ShelfPhoto) = android.graphics.BitmapFactory.decodeFile(p.uri.path)
        override fun access() = kr.ocrnote.ui.photo.Access.ALL
        override suspend fun list() = l
        override suspend fun thumb(p: kr.ocrnote.ui.photo.ShelfPhoto) = read(p)
        override suspend fun full(p: kr.ocrnote.ui.photo.ShelfPhoto, limit: Int) = read(p)
        override fun stream(p: kr.ocrnote.ui.photo.ShelfPhoto) = File(p.uri.path!!).inputStream()
    }
    private fun drawer(): Pair<CalState, kr.ocrnote.ui.photo.PhotoDrawer> {
        val s = Sample.state(); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); BookSample.drawWithBox(notes)
        val d = kr.ocrnote.ui.photo.PhotoDrawer(Files()); c.setContent { ItdaTheme { App(s, notes, shelfDrawer = d) { s.now } } }; settle(); return s to d
    }
    private fun tap(l: String) { c.onNodeWithContentDescription(l).press(); settle() }

    @Test fun `서랍에서 일정에 여러 장을 넣고 되돌린다`() {
        val (s, d) = drawer(); c.runOnIdle { s.sheet = Sheet.Attach(Target("h")) }; settle(); val before = s.links.size
        c.onNodeWithText("사진 고르기").performScrollTo().performClick(); settle(); assertTrue(d.open); shot("pd-open")
        c.onNodeWithText("여러 장").performClick(); settle(); tap("예시 1"); tap("예시 2"); tap("예시 3"); c.onNodeWithText("한꺼번에 넣기").performClick()
        c.waitUntil(15000) { c.waitForIdle(); s.links.size == before + 3 }; shot("pd-in"); assertTrue(d.open)
        assertTrue(s.links.takeLast(3).all { it.photo && it.eventId == "h" && it.picture(c.activity).exists() }); c.onNodeWithContentDescription("예시 2, 넣음").assertExists()
        c.runOnIdle { s.notice!!.undo!!.invoke() }; settle(); assertEquals(before, s.links.size); c.onNodeWithContentDescription("예시 2").assertExists()
        // 꾹 눌러 서랍 밖에 놓는다
        val from = c.onNodeWithContentDescription("예시 4").fetchSemanticsNode().boundsInRoot.center
        c.onRoot().performTouchInput { down(from); advanceEventTime(600); moveBy(Offset(1f, 1f)) }; c.mainClock.advanceTimeBy(600); c.onRoot().performTouchInput { repeat(8) { moveBy(Offset(0f, -110f)) } }; shot("pd-carry"); c.onRoot().performTouchInput { up() }
        c.waitUntil(15000) { c.waitForIdle(); s.links.size == before + 1 }
        // 다른 탭으로 가면 닫힌다
        c.runOnIdle { s.sheet = null; s.tab = if (s.tab == 0) 1 else 0 }; settle(); assertFalse(d.open)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서는 달력이 비켜난다`() {
        val (s, d) = drawer(); c.runOnIdle { s.tab = 1; s.sheet = Sheet.Attach(Target(day = s.today)) }; settle(); c.onNodeWithText("사진 고르기").performScrollTo().performClick(); settle(); shot("pdt-open"); assertTrue(d.open)
        tap("예시 2"); shot("pdt-big"); val before = s.links.size; c.onNodeWithText("통째로").performClick(); c.waitUntil(15000) { c.waitForIdle(); s.links.size == before + 1 }; tap("사진 목록으로"); c.onNodeWithContentDescription("예시 2, 넣음").assertExists(); shot("pdt-in")
    }
    @Test @Config(qualifiers = "ko-rKR-w390dp-h800dp-port-night-420dpi") fun `어두운 화면의 서랍`() {
        val (s, _) = drawer(); c.runOnIdle { s.sheet = Sheet.Attach(Target("h")) }; settle(); c.onNodeWithText("사진 고르기").performScrollTo().performClick(); settle()
        c.onNodeWithText("여러 장").performClick(); settle(); tap("예시 1"); tap("예시 2"); c.onNodeWithText("2장 엮음").assertIsDisplayed(); shot("pdn-many")
    }
    @Test fun `표지 사진은 서랍에서 한 장만 고른다`() {
        val (s, _) = drawer(); c.runOnIdle { s.tab = 2 }; settle(); tap("폴더 공부, 1권"); c.onAllNodesWithText("전기 공부").onFirst().performTouchInput { longClick() }; settle(); c.onAllNodesWithText("더보기").onLast().performClick(); settle(); c.onAllNodesWithText("표지").onLast().performClick(); settle()
        shot("pc-list"); c.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("사진으로")); settle(); c.onNodeWithText("사진으로").performClick(); settle(); shot("pc-open"); c.onNodeWithText("여러 장").assertDoesNotExist(); tap("예시 3"); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("이 표지로").fetchSemanticsNodes().isNotEmpty() }; shot("pc-cover")
        c.onNodeWithContentDescription("사진 목록").assertDoesNotExist()
    }
    @Test fun `읽을 수 없는 사진은 알리고 잇지 않는다`() {
        val s = open(); c.runOnIdle { s.sheet = Sheet.Attach(Target(day = s.today)) }; settle(); val before = s.links
        val bad = File(c.activity.cacheDir, "bad.jpg").apply { writeText("사진이 아님") }; choose(Uri.fromFile(bad))
        c.waitUntil(15000) { c.waitForIdle(); s.notice?.text == "사진을 넣지 못했어요" }; assertEquals(before, s.links)
        assertEquals(0, File(c.activity.filesDir, "photos").listFiles().orEmpty().size)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `판에 사진을 놓는다`() {
        val s = open(); c.runOnIdle { s.openBoard("h") }; settle(); c.onNodeWithContentDescription("판에 넣기").performClick(); shot("ph-board-add")
        val before = s.links.size; choose(sample(900, 1300)); c.waitUntil(15000) { c.waitForIdle(); s.links.size == before + 1 }; shot("ph-board-rest")
        c.onNodeWithText(s.links.last().title).performClick(); settle(); assertTrue(s.links.last().id in s.boardOf("h")!!.spots); shot("ph-board")
        c.onNodeWithContentDescription("${s.links.last().title} 카드").performClick(); settle(); assertEquals(Sheet.Photo(s.links.last()), s.sheet)
    }
    @Test fun `사진을 바로 세우고 찍은 곳을 지운다`() {
        val out = File(c.activity.filesDir, "photos/a.jpg"); val from = sample(1600, 1200, 6)
        assertTrue(runBlocking { savePhoto(c.activity, from, out, 800) })
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(out.path, o)
        assertEquals(600 to 800, o.outWidth to o.outHeight); assertNull(ExifInterface(out.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertTrue(File(from.path!!).exists())
    }
    @Test fun `이어지지 않은 오래된 사진만 치운다`() {
        val d = File(c.activity.filesDir, "photos").apply { mkdirs() }; val now = System.currentTimeMillis()
        listOf("used", "old", "new").forEach { File(d, "$it.jpg").apply { writeText("x"); setLastModified(if (it == "new") now else now - 200_000_000) } }
        sweepPhotos(c.activity, setOf(Tie.PHOTO + "used"), now); assertEquals(setOf("used.jpg", "new.jpg"), d.list()!!.toSet())
    }
}
