package kr.itda

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.core.ThingKind
import kr.itda.core.Tie
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.sharedPhotos
import kr.itda.ui.ieum.IeumState
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** 갤러리에서 공유한 사진 받기 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h844dp-port-420dpi", application = Application::class)
class ShareTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026, 12, 21); private lateinit var s: CalState; private lateinit var notes: NotesModel; private lateinit var ie: IeumState
    private val pics = (1..3).map { Uri.parse("content://gallery/pic/$it") }
    private fun start() { val b = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4F8A6B.toInt()) }; val bytes = java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray(); pics.forEach { u -> shadowOf(c.activity.contentResolver).registerInputStreamSupplier(u) { bytes.inputStream() } }
        s = Sample.state(); s.tick(today.atTime(9, 41)); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); ie = IeumState(s).also { it.show(emptyList()) }; c.setContent { ItdaTheme(false) { App(s, notes, ie = ie) { s.now } } }; still() }
    private fun still() = repeat(6) { Thread.sleep(40); shadowOf(android.os.Looper.getMainLooper()).idle(); c.waitForIdle() }
    private fun wait(what: () -> Boolean) = c.waitUntil(9000) { shadowOf(android.os.Looper.getMainLooper()).idle(); what() }
    private fun hit(t: String) { c.onAllNodes(SemanticsMatcher(t) { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.replace("\u2060", "") == t } }).onLast().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; still() }
    private fun shot(n: String) { still(); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun share(n: Int) { s.sheet = Sheet.Share(pics.take(n)); still() }

    @Test fun `이음판과 노트와 오늘에 넣고 나중으로 미룬다`() { start(); val had = ie.live.size; share(2); shot("sh-first"); c.onAllNodes(hasContentDescription("공유한 사진")).fetchSemanticsNodes().let { assertEquals(2, it.size) }
        hit("이음판"); hit("새 이음"); wait { s.sheet == null }; still(); assertEquals(had + 1, ie.live.size); val x = ie.live.first { it.name == "12월 21일 사진" }; assertEquals(2, x.things.values.count { it.kind == ThingKind.PHOTO }); assertEquals("새 이음판에 사진 2장을 넣었어요", ShadowToast.getTextOfLatestToast()); assertEquals(60f / 40, x.things.values.first().ratio, .01f)
        share(1); hit("나중에 정하기"); wait { s.sheet == null }; still(); assertEquals(1, ie.waiting.count { it.kind == ThingKind.PHOTO })
        share(3); hit("오늘 일정이나 메모"); shot("sh-day"); c.onNodeWithContentDescription("함께 남길 메모").performTextInput("점심에 찍음"); hit("오늘 날짜에"); wait { s.sheet == null }; still(); assertEquals(3, s.links.count { it.photo && it.day == today }); assertTrue(s.memos.any { it.text == "점심에 찍음" && it.day == today }); assertTrue(s.links.filter { it.photo }.all { java.io.File(c.activity.filesDir, "photos/${it.noteId.removePrefix(Tie.PHOTO)}.jpg").length() > 100 })
        val e = s.on(today).first(); share(1); hit("오늘 일정이나 메모"); hit(listOfNotNull(e.start?.let { kr.itda.core.clock(it) }, e.name).joinToString(" ")); wait { s.sheet == null }; still(); assertEquals(1, s.links.count { it.photo && it.eventId == e.id })
        share(3); hit("노트"); shot("sh-note"); hit("새 노트"); wait { s.sheet == null }; still(); assertEquals("12월 21일 사진 노트에 사진 3장을 넣었어요", ShadowToast.getTextOfLatestToast()) }

    @Test fun `사진만 받고 우리 앱의 파일은 받지 않는다`() { fun i(a: String, t: String, vararg u: String) = Intent(a).setType(t).apply { val l = u.map(Uri::parse); if (a == Intent.ACTION_SEND) putExtra(Intent.EXTRA_STREAM, l.first()) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l)) }
        assertEquals(1, sharedPhotos(i(Intent.ACTION_SEND, "image/jpeg", "content://media/external/images/media/3"), "kr.itda").size); assertEquals(2, sharedPhotos(i(Intent.ACTION_SEND_MULTIPLE, "image/*", "content://a/1", "content://a/2", "content://a/2"), "kr.itda").size)
        assertTrue(sharedPhotos(i(Intent.ACTION_SEND, "image/png", "file:///data/data/kr.itda/databases/x"), "kr.itda").isEmpty()); assertTrue(sharedPhotos(i(Intent.ACTION_SEND, "image/png", "content://kr.itda.backup/x"), "kr.itda").isEmpty()); assertTrue(sharedPhotos(i(Intent.ACTION_SEND, "text/plain", "content://a/1"), "kr.itda").isEmpty()) }
}
