package kr.itda

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.itda.core.Memo
import kr.itda.core.Trip
import kr.itda.data.Finder
import kr.itda.data.SightRow
import kr.itda.data.Sights
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.LocalFinder
import kr.itda.ui.home.LocalSights
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.photo.Access
import kr.ocrnote.ui.photo.PhotoShelf
import kr.ocrnote.ui.photo.ShelfPhoto
import kr.ocrnote.ui.photo.Taken
import kr.ocrnote.ui.photo.takenOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h844dp-port-420dpi", application = Application::class)
class TripScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    @org.junit.Before fun `그림을 둔다`() = pictures(c.activity)
    private val today = LocalDate.of(2026, 12, 21)
    /** 만든 사진첩. 사진마다 자리와 때를 정한다 */
    private inner class Roll : PhotoShelf {
        val all = ArrayList<Pair<ShelfPhoto, Taken>>(); var may = Access.ALL; var place = true; val read: MutableList<Long> = java.util.concurrent.CopyOnWriteArrayList(); var slow = 0L
        fun put(at: Pair<Double, Double>?, t: LocalDateTime?, n: Int = 1, album: String = "카메라") = repeat(n) { i -> val id = all.size + 1L; all += ShelfPhoto(id, Uri.parse("x:$id"), "사진 $id", 900, 600, album, "$id-1700000000") to Taken(at?.first, at?.second, t?.plusMinutes(i * 7L)) }
        override fun access() = may
        override fun placed() = place
        override suspend fun list() = all.map { it.first }
        override suspend fun taken(p: ShelfPhoto): Taken { read += p.id; if (slow > 0) kotlinx.coroutines.delay(slow); return all.first { it.first.id == p.id }.second }
        override suspend fun thumb(p: ShelfPhoto) = draw(p.id, 240, 240)
        override suspend fun full(p: ShelfPhoto, limit: Int) = draw(p.id, 900, 600)
        override fun stream(p: ShelfPhoto) = null
        private fun draw(id: Long, w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val g = Canvas(b); val q = Paint(3); g.drawColor(android.graphics.Color.HSVToColor(floatArrayOf(200f + id % 5 * 6, .35f + id % 4 * .1f, .95f))); q.color = android.graphics.Color.HSVToColor(floatArrayOf(90f + id % 7 * 12, .45f, .6f)); g.drawRect(0f, h * (.5f + id % 3 * .08f), w.toFloat(), h.toFloat(), q); q.color = 0xFFFFE27A.toInt(); g.drawCircle(w * (.2f + id % 6 * .1f), h * .25f, h * .07f, q) }
    }
    private val rows = ArrayList<SightRow>(); private val trips = ArrayList<Trip>(); private val roll = Roll(); private lateinit var v: Sights; private val held = androidx.compose.runtime.mutableStateOf<Finder?>(null); private var f: Finder get() = held.value!!; set(x) { held.value = x }
    private fun of(k: String) = v.all.first { it.key == k }.let { it.lat!! to it.lon!! }
    private fun make() { v = Sights(c.activity.applicationContext, { p, g -> trips.removeAll { t -> t.id in g || p.any { it.id == t.id } }; trips += p }) { p, g -> rows.removeAll { r -> r.id in g || p.any { it.id == r.id } }; rows += p }; v.show(emptyList()); finder() }
    private fun finder() { f = Finder(c.activity.applicationContext, CoroutineScope(Dispatchers.Main), roll) }
    private fun fresh() { File(c.activity.noBackupFilesDir, "found.txt").delete(); make() }
    private fun open(dark: Boolean = false): CalState { val s = Sample.state(); s.tick(today.atTime(9, 41)); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { CompositionLocalProvider(LocalSights provides v, LocalFinder provides f) { App(s, notes) { s.now } } } }; still(); return s }
    private fun still() = repeat(6) { Thread.sleep(40); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); c.waitForIdle() }
    private fun wait(what: () -> Boolean) = c.waitUntil(9000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); what() }
    private fun shot(n: String) { still(); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$n.png") }
    /** 줄이 끊기지 않게 넣은 보이지 않는 글자는 빼고 견준다 */
    private fun say(t: String) = c.onNode(androidx.compose.ui.test.SemanticsMatcher(t) { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { t in it.text.replace("\u2060", "") } })
    private fun hit(t: String) { c.onAllNodes(androidx.compose.ui.test.SemanticsMatcher(t) { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { it.text.replace("\u2060", "") == t } }).onLast().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; still() }
    private fun label(t: String) { c.onNode(androidx.compose.ui.test.SemanticsMatcher(t) { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == t }).performClick(); still() }
    private fun back() { c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; still() }
    private fun d(m: Int, d: Int, h: Int, n: Int = 0): LocalDateTime = LocalDateTime.of(2026, m, d, h, n)

    /** 부산에 살며 제주와 경주를 다녀온 사람 */
    private fun life() { for (i in 0 until 40) roll.put(35.300 to 129.200, LocalDate.of(2026, 1, 1).plusDays(i * 5L).atTime(12, 0)); for (i in 0 until 7) roll.put(of("gwangan"), LocalDate.of(2026, 2, 3).plusDays(i * 20L).atTime(19, 0), 4)
        roll.put(of("j_yongduam"), d(10, 9, 14, 20), 8); roll.put(of("j_hyeopjae"), d(10, 9, 16, 50), 27); roll.put(of("j_seongsan"), d(10, 10, 6, 30), 30); roll.put(of("j_udo"), d(10, 10, 11), 31); roll.put(of("j_saebyeol"), d(10, 11, 10, 10), 19); roll.put(of("j_jusang"), d(10, 11, 13))
        val a = of("b_hwangridan"); val b = of("b_daereung"); roll.put((a.first + b.first) / 2 to (a.second + b.second) / 2, d(11, 1, 12), 17); roll.put(of("b_bulguk"), d(11, 1, 15), 14); roll.put(null, d(11, 1, 9), 3); roll.put(of("b_bulguk"), d(11, 1, 9), 1, "스크린샷"); roll.put(of("b_bulguk"), null, 2) }

    @Test fun `사진에서 다녀온 곳을 찾아 채우고 여행을 본다`() { fresh(); life(); val s = open(); c.runOnIdle { s.memos = s.memos + Memo("trip-memo", "바람이 많이 불었다", LocalDate.of(2026, 10, 9), 1, day = LocalDate.of(2026, 10, 9)); s.sheet = Sheet.Album() }; still(); assertTrue("누르기 전에는 읽지 않는다", roll.read.isEmpty()); shot("tr-album")
        hit("사진에서 찾기"); still(); assertTrue("시작을 누르기 전에는 읽지 않는다", roll.read.isEmpty()); say("새 사진만 찾기").assertDoesNotExist(); hit("찾기 시작"); wait { f.busy == null && f.began }; shot("tr-found"); assertFalse("스크린샷은 보지 않는다", roll.all.first { it.first.album == "스크린샷" }.first.id in roll.read)
        say("다녀오신 것 같아요").assertExists(); say("1번 다녀옴 · 사진 31장").assertExists(); say("잠깐 지나친 것 같아요 · 사진 1장").assertExists(); say("7번 다녀옴 · 사진 28장").assertExists(); say("여기는 어디였나요?").assertExists(); c.onNodeWithContentDescription("묻는 사진 1").performScrollTo().performClick(); wait { c.onAllNodes(androidx.compose.ui.test.hasContentDescription("묻는 사진")).fetchSemanticsNodes().isNotEmpty() }; shot("tr-puzzle"); label("작게 보기"); c.onNodeWithContentDescription("묻는 사진").assertDoesNotExist(); c.onAllNodesWithText("대릉원").onFirst().performClick(); still(); shot("tr-asked")
        val g = f.guess(v); assertEquals(setOf("gwangan", "j_yongduam", "j_hyeopjae", "j_seongsan", "j_udo", "j_saebyeol", "j_jusang", "b_daereung", "b_bulguk"), g.map { it.sight }.toSet()); hit("8곳 채우기"); assertEquals(8, rows.size); assertTrue(rows.none { it.sight() == "j_jusang" }); assertEquals(listOf("경주 여행", "제주 여행"), v.trips.map { it.name }); say("8곳을 채웠어요. 여행 2개도 찾았어요").assertExists()
        Thread.sleep(2000); shot("tr-filled"); c.onNodeWithText("가본 곳 5").assertExists(); hit("성산일출봉"); shot("tr-sight"); say("1번 다녀옴 · 사진 30장").assertExists(); say("2026년 10월 10일 토").assertExists()
        c.onNodeWithContentDescription("성산일출봉 사진 1").performScrollTo().performClick(); still(); shot("tr-big"); hit("갤러리에서 보기"); org.robolectric.Shadows.shadowOf(c.activity).nextStartedActivity.let { x -> assertEquals(android.content.Intent.ACTION_VIEW, x.action); assertEquals("com.sec.android.gallery3d", x.`package`); assertEquals("image/*", x.type) }; hit("여행 표지로 쓰기"); assertEquals(1, f.covers.size); hit("이 명소가 아니에요"); still(); shot("tr-move"); hit("성산일출봉에서 빼기"); assertEquals(29, v.visits("j_seongsan").single().count); c.runOnIdle { s.notice!!.undo!!() }; still(); assertEquals(30, v.visits("j_seongsan").single().count); assertEquals(30, f.of("j_seongsan", d(10, 10, 1).toLocalDate().toEpochDay()).size)
        back(); hit("여행"); shot("tr-trips"); hit("제주 여행"); shot("tr-trip"); c.onNodeWithText("성산일출봉").assertExists(); hit("바람이 많이 불었다"); assertTrue(s.sheet is Sheet.MemoEdit); c.runOnIdle { s.sheet = null }; still(); Thread.sleep(400); still(); assertEquals("닫으면 여행으로 돌아온다", Sheet.Album(trip = v.trips[1].id), s.sheet)
        c.onAllNodesWithText("+ 메모").onLast().performScrollTo(); shot("tr-trip2"); hit("+ 메모"); assertTrue(s.sheet is Sheet.MemoEdit); assertEquals(LocalDate.of(2026, 10, 11), s.memos.last().day); c.runOnIdle { s.sheet = null }; still(); Thread.sleep(400); still(); assertTrue("빈 메모는 사라진다", s.memos.none { it.text.isEmpty() }); assertTrue(s.sheet is Sheet.Album)
        c.onNodeWithContentDescription("여행 더 보기").performClick(); still(); hit("이름 바꾸기"); c.onNodeWithContentDescription("여행 이름").performTextClearance(); c.onNodeWithContentDescription("여행 이름").performTextInput("가을 제주"); hit("이름 바꾸기"); assertEquals("가을 제주", v.trips[1].name); c.onNodeWithContentDescription("여행 더 보기").performClick(); still(); hit("여행 지우기"); assertEquals(1, trips.size); c.runOnIdle { s.notice!!.undo!!() }; assertEquals(2, trips.size)
        // 새로 연 앱은 적어 둔 것을 읽고 새 사진만 본다. 끈 곳은 다시 권하지 않는다
        finder(); roll.read.clear(); roll.put(of("j_seongsan"), d(12, 1, 9), 5); f.peek(v.all); wait { f.photos.isNotEmpty() && roll.read.isNotEmpty() && f.seen.any { it.day == d(12, 1, 1).toLocalDate().toEpochDay() } }; still(); assertEquals(5, roll.read.size); assertEquals(listOf("j_seongsan"), f.guess(v, true).map { it.sight }); assertEquals(1, f.covers.size); assertTrue(f.guess(v).any { it.sight == "j_jusang" && !f.first(it) }) }
    private fun SightRow.sight() = id
    @Test fun `자리를 고치면 다시 찾고 틀린 것을 뺀다`() { fresh(); life(); roll.put(null, d(11, 1, 15, 10), 2); val s = open(); f.search(v.all) { }; wait { f.busy == null && f.began }; still(); assertFalse(f.stale(v.all)); assertEquals("앞뒤 사진으로 정한 두 장", 16, f.seen.count { it.sight == "b_bulguk" })
        // 전에는 자리가 틀려서 불국사 사진을 다른 곳에 적었다
        val key = "u_whale"; val temple = v.all.first { it.key == "b_bulguk" }; val old = v.all.map { if (it.key == "b_bulguk") it.copy(lat = 36.5, lon = 127.2, shape = null) else if (it.key == key) it.copy(lat = temple.lat, lon = temple.lon, shape = null) else it }
        f.search(old) { }; wait { f.busy == null }; still(); f.fill(v, f.guess(v), setOf(key, "j_udo")); assertTrue(v[key].been); assertTrue(f.wrong(v).isEmpty()); assertTrue(f.stale(v.all)); roll.slow = 40; s.sheet = Sheet.Album(); still(); say("명소 자리를 고쳐서 다시 보고 있어요").assertExists(); shot("tr-stale"); roll.slow = 0; wait { !f.again && !f.stale(v.all) }; still(); say("자리가 틀린 곳 1곳을 찾았어요").assertExists(); hit("사진에서 찾기"); still(); assertTrue("누르기 전에는 빼지 않는다", v[key].been)
        assertEquals(setOf(key), f.wrong(v).keys); say("전에 적은 1곳은 자리가 틀렸어요").assertExists(); assertTrue(f.guess(v).any { it.sight == "b_bulguk" }); shot("tr-wrong"); hit("풍경첩에서 빼기"); assertFalse(v[key].been); assertTrue(v["j_udo"].been); c.runOnIdle { s.notice!!.undo!!() }; assertTrue(v[key].been); assertEquals(setOf(key), f.wrong(v).keys); f.mend(v); finder(); f.peek(v.all); wait { f.photos.isNotEmpty() }; assertTrue(f.wrong(v).isEmpty()) }
    @Test fun `채운 것을 되돌린다`() { fresh(); life(); open(); f.search(v.all) { }; wait { f.busy == null && f.began }; still(); val n = f.guess(v).size; val g = f.fill(v, f.guess(v), setOf("j_seongsan", "j_udo", "j_hyeopjae")); assertEquals(1, v.trips.size); assertEquals(3, v.went.size); g.undo(); assertTrue(v.went.isEmpty()); assertTrue(trips.isEmpty()); assertEquals(n, f.guess(v).size) }
    @Test fun `찾은 기록을 비우고 다시 찾는다`() { fresh(); life(); val s = open(); v.visit("haeundae", LocalDate.of(2026, 5, 5)); v.want("j_udo"); f.search(v.all) { }; wait { f.busy == null && f.began }; still(); f.fill(v, f.guess(v), setOf("j_seongsan", "j_hyeopjae")); assertEquals(1, v.trips.size); val n = f.seen.size
        s.sheet = Sheet.Album(); still(); val before = roll.read.size; hit("사진에서 찾기"); still(); assertEquals("고르기 전에는 다시 읽지 않는다", before, roll.read.size); shot("tr-first"); hit("처음부터 다시 찾기"); shot("tr-again"); hit("비우고 다시 찾기"); wait { f.busy == null && f.began && f.seen.size == n && v.trips.isEmpty() }; still(); assertEquals(listOf("haeundae"), v.went.map { it.first.key }); assertTrue(v["j_udo"].want); assertTrue(f.guess(v).any { it.sight == "j_seongsan" }); assertTrue(trips.isEmpty())
        c.runOnIdle { s.notice!!.undo!!() }; still(); assertEquals(1, v.trips.size); assertEquals(3, v.went.size); assertEquals(n, f.seen.size)
        s.sheet = Sheet.Reset { }; still(); shot("tr-reset"); hit("풍경첩에서 사진으로 찾은 기록만"); hit("비우기"); assertNull(s.sheet); assertFalse(f.began); assertEquals(1, v.went.size) }
    @Test fun `이 근처는 명소가 아니라고 하면 둘레의 사진을 모두 빼고 다시 찾지 않는다`() { fresh(); val river = of("oncheon"); fun by(m: Double) = river.first + m / 111200 to river.second
        roll.put(by(0.0), d(4, 5, 10), 3); roll.put(by(20.0), d(4, 6, 10), 2); roll.put(null, d(4, 5, 10, 10)); val far = v.all.first { it.key == "oncheon" }.shape!!.let { g -> generateSequence(300.0) { it + 50 }.map { river.first + it / 111200 to river.second }.flatMap { p -> (-60..60).asSequence().map { p.first to p.second + it / 9000.0 } }.first { (a, b) -> g.off(a, b) < .005 && kotlin.math.hypot((a - river.first) * 111.2, (b - river.second) * 91) > .3 } }; roll.put(far, d(4, 6, 12), 2)
        val s = open(); f.search(v.all) { }; wait { f.busy == null && f.began }; still(); assertEquals(8, f.seen.count { it.sight == "oncheon" }); f.fill(v, f.guess(v), setOf("oncheon")); s.sheet = Sheet.Album(open = "oncheon"); still(); assertEquals(2, v.visits("oncheon").size)
        c.onAllNodes(androidx.compose.ui.test.hasContentDescription("온천천 사진 1")).onLast().performScrollTo().performClick(); still(); hit("이 명소가 아니에요"); still(); shot("tr-not"); hit("이 근처는 명소가 아니에요"); wait { f.spots.size == 1 }; still(); assertEquals("300m 넘게 떨어진 두 장은 남는다", 2, f.seen.count { it.sight == "oncheon" }); assertEquals(listOf(2), v.visits("oncheon").map { it.count })
        c.runOnIdle { s.notice!!.undo!!() }; still(); assertTrue(f.spots.isEmpty()); assertEquals(8, f.seen.size); assertEquals(2, v.visits("oncheon").size); runBlocking { f.notHere(v, 1) }; val t = File(c.activity.noBackupFilesDir, "found.txt"); wait { t.readText().contains("\ns ") }; assertFalse("무엇인지는 적지 않는다", t.readLines().single { it.startsWith("s ") }.contains("oncheon"))
        finder(); f.search(v.all) { }; wait { f.busy == null && f.began }; assertEquals(1, f.spots.size); f.reset(v) { }; wait { !f.began }; f.search(v.all) { }; wait { f.busy == null && f.began }; still(); assertEquals("비우고 다시 찾아도 빼 둔 자리는 찾지 않는다", 2, f.seen.size); s.sheet = Sheet.Album(); still(); hit("사진에서 찾기"); say("명소가 아니라고 한 자리 1곳").assertExists(); shot("tr-spots"); hit("모두 지우기"); assertTrue(f.spots.isEmpty()) }
    @Test fun `앱을 처음부터 다시 쓴다`() { fresh(); val s = open(); var went = false; s.sheet = Sheet.Reset { went = true }; still(); hit("앱 전체"); say("모두 지우고 처음부터").assertDoesNotExist(); hit("먼저 백업하기"); assertTrue(went); val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.app.ActivityManager::class.java)); hit("모두 지워지는 것을 알고 있어요"); shot("tr-wipe"); assertFalse(m.isApplicationUserDataCleared); hit("모두 지우고 처음부터"); assertTrue(m.isApplicationUserDataCleared) }
    @Test fun `가까운 마트는 왕릉이 아니다`() { fresh(); roll.put(35.2293 to 128.8723, d(7, 11, 14), 5); roll.put(35.2302 to 128.8716, d(6, 14, 14), 5); roll.put(35.2350 to 128.8785, d(5, 5, 14), 3); open(); assertTrue(v.all.filter { it.shape == null }.map { it.name }.toString(), v.all.all { it.shape != null }); f.search(v.all) { }; wait { f.busy == null && f.began }; still(); assertEquals(listOf("g_suro" to 3), f.guess(v).map { it.sight to it.photos }) }
    @Test fun `멈추면 본 데부터 잇고 명소가 늘면 다시 본다`() { fresh(); life(); open(); roll.slow = 60; f.search(v.all) { }; wait { (f.busy?.first ?: 0) >= 32 }; f.stop(); wait { f.busy == null }; val n = roll.read.size; assertTrue(n < roll.all.size); roll.slow = 0; roll.read.clear(); f.search(v.all) { }; wait { f.busy == null }; still(); assertTrue(roll.read.size < roll.all.size - 20); val all = f.seen.size
        roll.read.clear(); f.search(v.all) { }; wait { f.busy == null }; assertTrue("새 사진이 없으면 읽지 않는다", roll.read.isEmpty()); f.search(v.all.drop(1)) { }; wait { f.busy == null }; still(); assertTrue(roll.read.size > 200); assertTrue(f.seen.size in all - 40..all) }
    @Test fun `허락하지 않으면 읽지 않고 안내한다`() { fresh(); life(); roll.may = Access.NONE; val s = open(); s.sheet = Sheet.Album(); still(); hit("사진에서 찾기"); say("위치는 휴대폰 안에서만 읽고 보내지 않아요").assertExists(); shot("tr-ask"); assertTrue(roll.read.isEmpty()); roll.may = Access.ALL; roll.place = false; assertFalse(f.allowed) }
    @Test fun `자리가 없는 사진은 손으로 넣고 다른 기기의 사진은 수만 보인다`() { fresh(); life(); val s = open(); f.peek(v.all); wait { f.photos.isNotEmpty() }; val l = roll.all.filter { it.second.lat == null }.map { it.first }; assertEquals(3, runBlocking { f.add(v, "b_cheomseong", l) }); assertEquals(3, v.visits("b_cheomseong").single().count); assertEquals(0, runBlocking { f.add(v, "b_cheomseong", l) }); assertEquals(LocalDate.of(2026, 11, 1).toEpochDay(), v["b_cheomseong"].day)
        v.set(SightRow("b_yongmun", true, 20000, days = "20000:12:600:700")); s.sheet = Sheet.Album(open = "b_yongmun"); still(); say("사진 12장은 찍은 기기에 있어요").assertExists(); c.onNodeWithText("사진 넣기").performScrollTo().assertIsDisplayed(); shot("tr-other"); c.onNodeWithContentDescription("10월 4일 빼기").performScrollTo().performClick(); still(); assertFalse(v["b_yongmun"].been); c.runOnIdle { s.notice!!.undo!!() }; assertTrue(v["b_yongmun"].been) }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-night-240dpi") fun `태블릿의 여행`() { fresh(); life(); val s = open(true); f.search(v.all) { }; wait { f.busy == null && f.began }; still(); f.fill(v, f.guess(v), f.guess(v).filter { f.first(it) }.map { it.sight }.toSet()); s.sheet = Sheet.Album(); still(); hit("여행"); shot("tr-tab"); hit("제주 여행"); shot("tr-tab2") }
    @Test fun `사진에 적힌 자리와 때를 읽는다`() { val x = File(c.activity.cacheDir, "gps.jpg"); x.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }; assertEquals(Taken(), takenOf(ExifInterface(x.path)))
        ExifInterface(x.path).apply { setAttribute(ExifInterface.TAG_GPS_LATITUDE, "33/1,27/1,2880/100"); setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N"); setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "126/1,56/1,3120/100"); setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E"); setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:10:10 06:30:05"); saveAttributes() }
        takenOf(ExifInterface(x.path)).let { assertEquals(33.458, it.lat!!, .0005); assertEquals(126.942, it.lon!!, .0005); assertEquals(LocalDateTime.of(2026, 10, 10, 6, 30, 5), it.at) } }
}
