package kr.itda

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.core.MapAt
import kr.itda.core.Trip
import kr.itda.data.SightRow
import kr.itda.data.Sights
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.LocalSights
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.planned
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 풍경첩의 지도와 쉬는 날에 갈 곳 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h844dp-port-420dpi", application = Application::class)
class SightMapTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    @org.junit.Before fun `그림을 둔다`() = pictures(c.activity)
    private val today = LocalDate.of(2026, 12, 21); private val rows = ArrayList<SightRow>(); private val trips = ArrayList<Trip>(); private lateinit var v: Sights; private lateinit var ie: IeumState
    private fun open(dark: Boolean = false): CalState { v = Sights(c.activity.applicationContext, { p, g -> trips.removeAll { t -> t.id in g || p.any { it.id == t.id } }; trips += p }) { p, _ -> rows.removeAll { r -> p.any { it.id == r.id } }; rows += p }; v.show(emptyList())
        listOf("gwangan", "haeundae", "b_bulguk", "j_seongsan").forEach { v.visit(it, LocalDate.of(2026, 5, 2)) }; listOf("igidae", "b_hwangridan", "b_daereung", "j_hyeopjae", "j_saebyeol", "j_jusang").forEach { id -> assertTrue(id, v.all.any { it.key == id }); v.want(id) }
        val s = Sample.state(); s.tick(today.atTime(9, 41)); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); ie = IeumState(s); ie.show(emptyList()); v.me = 35.163 to 129.16
        c.setContent { ItdaTheme(dark) { CompositionLocalProvider(LocalSights provides v) { App(s, notes, ie = ie) { s.now } } } }; still(); return s }
    private fun still() = repeat(9) { Thread.sleep(45); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); c.mainClock.advanceTimeBy(80); c.waitForIdle() }
    private fun shot(n: String) { still(); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun has(t: String) = SemanticsMatcher(t) { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t in it.text.replace("\u2060", "") } }
    private fun hit(t: String) { c.onAllNodes(has(t)).onLast().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; still() }
    private fun tile(t: String) { c.onNodeWithContentDescription(t).performClick(); still() }
    private fun zoneOf(z: String) { hit("지역 고르기"); c.onNode(hasContentDescription("$z ", substring = true) and hasContentDescription("가운데", substring = true)).performScrollTo().performClick(); still() }
    /** 명소가 있는 자리를 누른다 */
    private fun press(id: String) { val x = v.all.first { it.key == id }; val a = v.looked!!; c.onNodeWithContentDescription("명소 지도").performTouchInput { val d = 2.625f; click(Offset(centerX + ((MapAt.wide(x.lon!!) - a.x) * a.s * d).toFloat(), centerY + ((-x.lat!! - a.y) * a.s * d).toFloat() - 20 * d)) }; still() }

    @Test fun `지도를 옮기고 명소를 눌러 적는다`() { val s = open(); c.runOnIdle { s.sheet = Sheet.Album() }; still(); shot("sm-list"); hit("지도"); assertTrue("마지막에 본 쪽을 적는다", s.prefs.charted); shot("sm-zone")
        val a = v.looked!!; c.onNodeWithContentDescription("명소 지도").performTouchInput { down(center); repeat(10) { moveBy(Offset(-20f, 0f), 30) }; advanceEventTime(300); up() }; still(); val b = v.looked!!; assertTrue("손을 따라 옮긴다", b.x > a.x); assertEquals(a.s, b.s, 1e-6)
        tile("크게"); assertEquals(b.s * 1.9, v.looked!!.s, 1.0); tile("작게"); zoneOf("경북"); shot("sm-gb"); zoneOf("부산"); still()
        press("haeundae"); shot("sm-card"); c.onNode(has("마린시티")).assertExists(); hit("가고 싶은 곳"); assertTrue(rows.single { it.id == "haeundae" }.want); hit("자세히"); shot("sm-one"); c.onNode(has("한 줄 메모")).assertExists(); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; still(); c.onNodeWithContentDescription("명소 지도").assertExists()
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; still(); assertNotNull("카드만 닫힌다", s.sheet); hit("목록"); c.onAllNodes(has("지도에 보이는 곳")).onFirst().assertExists(); shot("sm-seen"); assertFalse(s.prefs.charted) }
    @Test fun `멀리서는 시도의 수가 보이고 누르면 들어간다`() { val s = open(); v.looked = MapAt.nation(354f, 560f); c.runOnIdle { s.set(s.prefs.copy(charted = true)); s.sheet = Sheet.Album() }; still(); shot("sm-nation"); val a = v.looked!!; val x = v.all.filter { it.region == "강원" }
        c.onNodeWithContentDescription("명소 지도").performTouchInput { val d = 2.625f; click(Offset(centerX + ((x.map { MapAt.wide(it.lon!!) }.average() - a.x) * a.s * d).toFloat(), centerY + ((-x.map { it.lat!! }.average() - a.y) * a.s * d).toFloat())) }; still(); still(); assertTrue("강원으로 들어간다", v.looked!!.s > a.s * 1.5); shot("sm-gangwon"); assertTrue("시도 동그라미를 지나 명소가 보인다", v.looked!!.s >= 199); hit("가본 곳"); shot("sm-been"); hit("지역 고르기"); hit("전국"); still(); assertEquals("전국으로 돌아온다", a.s, v.looked!!.s, 30.0) }
    @Test fun `쉬는 날에 갈 곳을 묶어 여행을 만든다`() { val s = open(); c.runOnIdle { s.set(s.prefs.copy(charted = true, plans = emptyList())); s.sheet = Sheet.Album() }; still(); hit("쉬는 날에 갈 곳"); shot("sm-rest"); hit("1월 1일"); shot("sm-rest3"); c.onNode(has("제주 2곳")).assertDoesNotExist(); hit("제주"); shot("sm-rest4"); hit("여행으로 만들기")
        assertEquals(1, trips.size); assertEquals(LocalDate.of(2027, 1, 1).toEpochDay(), trips[0].day); assertEquals(LocalDate.of(2027, 1, 3).toEpochDay(), trips[0].lastDay); assertEquals("제주", trips[0].region); assertEquals(setOf("j_hyeopjae", "j_saebyeol", "j_jusang"), ie.planned().flatten().map { it.key }.toSet()); shot("sm-trip"); c.runOnIdle { s.notice!!.undo!!() }; still(); assertTrue(trips.isEmpty()); assertEquals("가고 싶은 곳은 그대로다", 6, rows.count { it.want }) }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿은 목록과 지도를 함께 본다`() { val s = open(); c.runOnIdle { s.set(s.prefs.copy(charted = true)); s.sheet = Sheet.Album() }; still(); shot("sm-tab"); hit("쉬는 날에 갈 곳"); shot("sm-tab-rest"); hit("지역 고르기"); shot("sm-tab-zone") }
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-320dpi") fun `무극과 어두운 화면`() { val s = open(true); c.runOnIdle { s.set(s.prefs.copy(charted = true)); s.sheet = Sheet.Album() }; still(); shot("sm-mu"); hit("쉬는 날에 갈 곳"); shot("sm-mu-rest") }
}
