package kr.itda

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kr.itda.data.Scenery
import kr.itda.data.Sights
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.LocalSights
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 풍경 묶음 넣기 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h844dp-port-420dpi", application = Application::class)
class SceneryTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private var n = 0
    private val index by lazy { c.activity.assets.open("scene/index.txt").use { it.readBytes().decodeToString() }.lines() }; private val where by lazy { c.activity.assets.open("scene/where.txt").use { it.readBytes().decodeToString() }.lines() }
    private fun row(l: List<String>, k: String) = l.first { it.startsWith("$k|") }
    /** 묶음 하나. [as_]는 새 이름으로 바꿔 넣을 명소 */
    private fun zip(keys: List<String>, head: String = "itda-scenery 1\nid test\nname 시험\nrev 72", rev: Int = 72, drop: String = "", more: Map<String, ByteArray> = emptyMap(), edit: (String) -> String = { it }): Uri { val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> fun put(p: String, b: ByteArray) { z.putNextEntry(ZipEntry(p)); z.write(b); z.closeEntry() }; put("pack.txt", head.toByteArray()); put("index.txt", (listOf("!목록|판 $rev") + keys.map { edit(row(index, it)) }).joinToString("\n").toByteArray()); put("where.txt", (listOf("!자리") + keys.map { edit(row(where, it)) }).joinToString("\n").toByteArray())
            keys.forEach { k -> listOf("", "_n", "_m", "_l").filter { it != drop || drop.isEmpty() }.forEach { t -> put(edit(k) + "$t.webp", File(PICS, "$k$t.webp").readBytes()) } }; more.forEach { (p, b) -> put(p, b) } }
        return uri(out.toByteArray()) }
    private fun uri(b: ByteArray) = Uri.parse("content://files/${n++}").also { u -> shadowOf(c.activity.contentResolver).registerInputStreamSupplier(u) { b.inputStream() } }
    private fun still() = repeat(6) { Thread.sleep(40); shadowOf(android.os.Looper.getMainLooper()).idle(); c.waitForIdle() }
    private fun add(vararg u: Uri): String { Scenery.add(c.activity, u.toList()); val by = System.currentTimeMillis() + 30_000; while (Scenery.busy) { check(System.currentTimeMillis() < by); Thread.sleep(10); shadowOf(android.os.Looper.getMainLooper()).idle() }; return Scenery.said }
    private fun shot(n: String) { still(); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$n.png") }

    @Test fun `묶음을 넣으면 그림이 들어오고 나쁜 파일은 받지 않는다`() { val a = c.activity; assertTrue(Scenery.has(a, "busan")); assertFalse(Scenery.has(a, "jagalchi")); val all = Scenery.scenes(a).size
        assertEquals("부산 풍경 2곳을 넣었어요", add(zip(listOf("jagalchi", "songdo"), more = mapOf("../bad.webp" to ByteArray(20), "사진.jpg" to ByteArray(9))))); assertTrue(Scenery.has(a, "jagalchi")); assertEquals(all, Scenery.scenes(a).size); assertFalse(File(a.filesDir, "bad.webp").exists()); assertFalse(File(a.filesDir, "scenery.new").exists())
        assertArrayEquals(File(PICS, "songdo_n.webp").readBytes(), Scenery.open(a, "songdo_n.webp").use { it.readBytes() }); val had = Scenery.dir(a).list()!!.toSet()
        for ((u, say) in listOf(uri("사진이에요".toByteArray()) to "풍경 묶음 파일이 아니에요", zip(listOf("station"), head = "itda-scenery 2\nid test") to "새 앱에서 만든 묶음이에요. 앱을 먼저 새로 받아 주세요", zip(listOf("station"), drop = "_m") to "풍경 묶음이 온전하지 않아요. 다시 받아 주세요", zip(listOf("station"), head = "itda-scenery 1\nid ../x") to "풍경 묶음 파일이 아니에요", zip(listOf("station"), more = mapOf("a.webp" to ByteArray(40))) to "풍경 묶음 파일이 아니에요")) { assertEquals(say, add(u)); assertEquals(had, Scenery.dir(a).list()!!.toSet()) }
        // 앱에 없는 명소는 묶음에 실려 온다. 판이 높으면 자리도 묶음의 것을 쓴다
        assertEquals("부산 풍경 1곳을 넣었어요. 넣지 못한 파일이 있어요. 풍경 묶음 파일이 아니에요", add(zip(listOf("station"), head = "itda-scenery 1\nid new") { it.replace("station", "z_new").replace("부산역", "새로 온 곳") }, uri(ByteArray(30)))); val s = Scenery.scenes(a); assertEquals(all + 1, s.size); assertEquals("새로 온 곳", s.last().name); assertNotNull(s.last().shape); assertTrue(Sights(a).all.any { it.name == "새로 온 곳" })
        add(zip(listOf("station"), head = "itda-scenery 1\nid fix", rev = 99) { it.replace("부산역", "고친 이름") }); assertEquals("고친 이름", Scenery.scenes(a).first { it.key == "station" }.name); assertEquals("busan", Scenery.scenes(a).first().key) }

    @Test fun `나눠 줄 묶음이 그대로 들어온다`() { val l = File(System.getenv("ITDA_PACKS") ?: return).listFiles()!!.filter { it.name.startsWith("잇다 풍경") }.sorted(); assertEquals(4, l.size); val u = l.map { f -> Uri.parse("content://files/${n++}").also { x -> shadowOf(c.activity.contentResolver).registerInputStreamSupplier(x) { f.inputStream() } } }
        val t = System.nanoTime(); println(add(*u.toTypedArray()) + " " + (System.nanoTime() - t) / 1_000_000 + "ms"); assertTrue(Scenery.scenes(c.activity).all { Scenery.has(c.activity, it.key) }) }

    @Test fun `그림이 없으면 풍경첩에서 넣으라고 한다`() { val s = Sample.state(); s.tick(LocalDate.of(2026, 12, 21).atTime(9, 41)); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); val v = Sights(c.activity).also { it.show(emptyList()) }
        c.setContent { ItdaTheme(false) { CompositionLocalProvider(LocalSights provides v) { App(s, notes) { s.now } } } }; s.sheet = Sheet.Album(); shot("sy-none"); c.onAllNodesWithText("풍경 넣기", useUnmergedTree = true).onLast().assertExists(); assertNull(v.scene("jagalchi")); s.sheet = Sheet.Album(open = "jagalchi"); shot("sy-one")
        add(zip(listOf("jagalchi"))); shot("sy-got"); assertNotNull(v.scene("jagalchi")); s.sheet = null; still(); pictures(c.activity); s.sheet = Sheet.Album(); still(); c.onAllNodes(SemanticsMatcher("넣기") { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text.replace("\u2060", "") == "풍경 묶음" } }, true).onLast().performScrollTo(); shot("sy-all") }
}
