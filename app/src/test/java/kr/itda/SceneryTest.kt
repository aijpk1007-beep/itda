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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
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

    @Test fun `나눠 줄 묶음이 그대로 들어온다`() { val l = File(System.getenv("ITDA_PACKS") ?: return).listFiles()!!.filter { it.name.startsWith("잇다 풍경") }.sorted(); assertEquals(12, l.size); val u = l.map { f -> Uri.parse("content://files/${n++}").also { x -> shadowOf(c.activity.contentResolver).registerInputStreamSupplier(x) { f.inputStream() } } }
        val t = System.nanoTime(); println(add(*u.toTypedArray()) + " " + (System.nanoTime() - t) / 1_000_000 + "ms"); assertTrue(Scenery.scenes(c.activity).all { Scenery.has(c.activity, it.key) }); assertEquals(643, Scenery.scenes(c.activity).size)
        val m = Scenery.more(c.activity).values.flatten(); assertEquals(138, m.size); assertTrue(m.all { Scenery.has(c.activity, it.key) }); assertEquals(listOf("t_sac_2", "t_sac_3", "t_sac_4"), Scenery.more(c.activity)["t_sac"]!!.map { it.key }) }

    @Test fun `그림이 없으면 풍경첩에서 넣으라고 한다`() { val s = Sample.state(); s.tick(LocalDate.of(2026, 12, 21).atTime(9, 41)); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); val v = Sights(c.activity).also { it.show(emptyList()) }
        c.setContent { ItdaTheme(false) { CompositionLocalProvider(LocalSights provides v) { App(s, notes) { s.now } } } }; s.sheet = Sheet.Album(); shot("sy-none"); c.onAllNodesWithText("풍경 넣기", useUnmergedTree = true).onLast().assertExists(); assertNull(v.scene("jagalchi")); s.sheet = Sheet.Album(open = "jagalchi"); shot("sy-one")
        add(zip(listOf("jagalchi"))); shot("sy-got"); assertNotNull(v.scene("jagalchi")); s.sheet = null; still(); pictures(c.activity); s.sheet = Sheet.Album(); still(); c.onNodeWithText("+ 추가").performClick(); still(); c.onAllNodes(SemanticsMatcher("넣기") { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text.replace("\u2060", "") == "풍경 묶음" } }, true).onLast().performScrollTo(); shot("sy-all") }

    private val more by lazy { listOf("../design/scene", "design/scene").map { File(it, "more_index.txt") }.first { it.exists() }.readLines() }
    private fun others(vararg keys: String) = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z -> fun put(p: String, b: ByteArray) { z.putNextEntry(ZipEntry(p)); z.write(b); z.closeEntry() }; put("pack.txt", "itda-scenery 1\nid more1\nname 시험\nrev 72".toByteArray()); put("more.txt", (listOf(more[0]) + keys.map { row(more, it) }).joinToString("\n").toByteArray()); keys.forEach { k -> listOf("", "_n", "_m", "_l").forEach { put("$k$it.webp", File(PICS, "$k$it.webp").readBytes()) } } } }.toByteArray().let(::uri)
    @Test fun `같은 명소의 다른 그림을 넘겨 보고 대표를 정한다`() { val s = Sample.state(); s.tick(LocalDate.of(2026, 12, 21).atTime(9, 41)); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); val saved = ArrayList<kr.itda.data.SightRow>(); val v = Sights(c.activity) { put, _ -> saved += put }.also { it.show(emptyList()) }; val all = v.all.size
        assertEquals("넘겨 볼 그림 3장을 넣었어요", add(others("a_cinema_2", "a_cinema_4", "gwangan_3"))); assertEquals(all, v.all.size); val x = v.all.first { it.key == "a_cinema" }; assertEquals(listOf("a_cinema_2", "a_cinema_4"), v.looks(x).map { it.key })
        assertEquals("부산 풍경 1곳을 넣었어요", add(zip(listOf("a_cinema")))); assertEquals(listOf("a_cinema", "a_cinema_2", "a_cinema_4"), v.looks(x).map { it.key }); assertTrue(v.looks(x).all { it.name == "영화의전당" && it.lat == x.lat })
        // 대표를 정하기 전에는 바깥 그림만 날마다 돌아간다. 안에서 본 그림은 나오지 않는다
        val d = LocalDate.of(2026, 12, 21); assertEquals(setOf("a_cinema", "a_cinema_4"), (0L..5L).map { v.home(x, d.plusDays(it))!!.key }.toSet()); assertNotEquals(v.home(x, d)!!.key, v.home(x, d.plusDays(1))!!.key); assertEquals("a_cinema", v.front(x).key)
        fun page(n: Int) = c.onNode(SemanticsMatcher("쪽") { it.config.getOrNull(SemanticsProperties.StateDescription) == "그림 3장 가운데 ${n}번째" })
        c.setContent { ItdaTheme(false) { CompositionLocalProvider(LocalSights provides v) { App(s, notes) { s.now } } } }; s.sheet = Sheet.Album(open = "a_cinema"); still(); shot("sy-looks"); page(1).assertExists()
        page(1).performTouchInput { swipeLeft() }; still(); page(2).assertExists(); page(2).performTouchInput { swipeLeft() }; still(); c.onNodeWithText("대표로", useUnmergedTree = true).performClick(); still(); assertEquals("a_cinema_4", saved.last().face); assertEquals("a_cinema_4", v.front(x).key); page(3).assertExists(); shot("sy-face")
        // 마지막 다음은 처음이다
        page(3).performTouchInput { swipeLeft() }; still(); page(1).assertExists(); for (i in 0L..3L) assertEquals("a_cinema_4", v.home(x, d.plusDays(i))!!.key); v.face("a_cinema", "a_cinema_2"); assertEquals("a_cinema_2", v.home(x, d)!!.key); s.sheet = null; still(); s.sheet = Sheet.Album(open = "a_cinema"); still(); page(1).assertExists(); shot("sy-first")
        c.onNodeWithText("대표", useUnmergedTree = true).performClick(); still(); assertNull(saved.last().face); assertEquals("busan", v.home(Scenery.scenes(c.activity).first(), d)!!.key) }
}
