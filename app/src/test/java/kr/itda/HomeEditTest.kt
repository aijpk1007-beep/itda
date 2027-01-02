package kr.itda

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.data.HomeKind
import kr.itda.data.HomeLay
import kr.itda.data.HomePart
import kr.itda.data.Sights
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.LocalSights
import kr.itda.ui.ieum.IeumState
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home을 마음대로 꾸미기 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h844dp-port-320dpi", application = Application::class)
class HomeEditTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    @org.junit.Before fun `그림을 둔다`() = pictures(c.activity)
    private lateinit var ie: IeumState
    private fun open(kind: HomeKind? = null, dark: Boolean = false): CalState { val v = Sights(c.activity.applicationContext); v.show(emptyList()); listOf("gwangan", "haeundae").forEach { v.visit(it, LocalDate.of(2026, 5, 2)) }; listOf("j_seongsan", "igidae", "b_bulguk").forEach(v::want)
        val s = Sample.state(); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); ie = IeumState(s); ie.show(emptyList()); if (kind != null) s.set(s.prefs.copy(homePhone = kind.lay(false), homeWide = kind.lay(true)))
        c.setContent { ItdaTheme(dark) { CompositionLocalProvider(LocalSights provides v) { App(s, notes, ie = ie) { s.now } } } }; still(); return s }
    private fun still() = repeat(9) { Thread.sleep(45); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); c.mainClock.advanceTimeBy(80); c.waitForIdle() }
    private fun shot(n: String) { still(); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun name(t: String) = c.onNodeWithContentDescription(t)
    private fun hit(t: String) { c.onAllNodesWithText(t).onLast().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; still() }
    private fun box(t: String) = name(t).fetchSemanticsNode().boundsInRoot
    /** [x] 칸의 손잡이를 잡고 [to]의 자리로 끈다 */
    private fun drag(x: HomePart, to: Offset, during: () -> Unit = {}) { val b = box("${x.label} 칸"); val from = Offset(b.right - 30, b.center.y); c.onRoot().performTouchInput { down(from); repeat(12) { moveTo(from + (to - from) * ((it + 1) / 12f), 30) } }; still(); during(); c.onRoot().performTouchInput { up() }; still() }

    @Test fun `꾸미기에서 옮기고 빼고 넣고 되돌린다`() { val s = open(); shot("he-home"); hit("Home 꾸미기"); assertTrue(s.homeEdit); shot("he-edit")
        name("할 일 칸").performScrollTo(); still(); val a = box("메모 칸"); drag(HomePart.TODO, Offset(a.right - 30, a.center.y - 20)) { shot("he-drag") }; assertEquals(listOf(HomePart.TODO, HomePart.MEMO, HomePart.PLAN), s.prefs.homePhone.all.take(3)); shot("he-moved")
        name("오늘 일정 빼기").performScrollTo().performClick(); still(); assertFalse(HomePart.PLAN in s.prefs.homePhone.all); shot("he-out"); hit("되돌리기"); assertTrue(HomePart.PLAN in s.prefs.homePhone.all)
        name("오늘 일정 크기, 작게").performScrollTo().performClick(); still(); assertTrue(HomePart.PLAN in s.prefs.homePhone.big); name("즐겨찾기 넣기").performScrollTo().performClick(); still(); assertEquals(HomePart.STAR, s.prefs.homePhone.all.last())
        hit("처음 모양"); assertEquals(HomeKind.MIX, s.prefs.homePhone.kind); hit("여행파"); assertEquals(HomeKind.TRIP, s.prefs.homePhone.kind); assertEquals("넓은 화면의 모양은 그대로다", HomeKind.MIX, s.prefs.homeWide.kind); hit("완료"); assertFalse(s.homeEdit); shot("he-trip") }
    @Test fun `칸을 길게 눌러도 열리고 뒤로 닫힌다`() { val s = open(); c.onNodeWithText("할 일").performScrollTo(); still(); c.onNodeWithText("할 일").performTouchInput { longClick(durationMillis = 900) }; still(); assertTrue(s.homeEdit); assertNull(s.sheet); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; still(); assertFalse(s.homeEdit); assertEquals(0, s.tab) }
    @Test fun `틀마다의 Home`() { val s = open(HomeKind.NOTE); shot("he-note"); for ((k, n) in listOf(HomeKind.VIEW to "view", HomeKind.PLAN to "plan", HomeKind.TRIP to "trip2")) { c.runOnIdle { s.set(s.prefs.copy(homePhone = k.lay(false))) }; shot("he-$n") } }
    @Test fun `바로 가기는 저마다의 곳으로 간다`() { val s = open(); fun go(t: String) { c.runOnIdle { s.tab = 0; s.sheet = null }; still(); hit(t) }; go("프로젝트"); assertEquals(4, s.tab); assertFalse(ie.going); go("여행·풍경첩"); assertEquals(4, s.tab); assertTrue(ie.going); go("낙서장"); assertEquals(0, s.tab); assertTrue(ie.pad.open) }
    @Test fun `일정 칸을 빼도 다른 날에는 그날의 일정이 보인다`() { val s = open(); c.runOnIdle { s.set(s.prefs.copy(homePhone = HomeLay(listOf(listOf(HomePart.TODO))))) }; still(); c.onNodeWithText("오늘 일정").assertDoesNotExist(); c.runOnIdle { s.select(LocalDate.of(2026, 12, 23)) }; still(); c.onNodeWithText("23일 일정").assertExists() }
    @Test fun `작은 지도를 누르면 풍경첩의 지도가 열린다`() { val s = open(HomeKind.TRIP); c.onNode(hasContentDescription("명소 지도", substring = true) and hasClickAction()).performScrollTo().performClick(); still(); assertTrue(s.sheet is Sheet.Album); assertTrue(s.prefs.charted) }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-240dpi") fun `태블릿은 두 줄 사이로 옮긴다`() { val s = open(HomeKind.TRIP); shot("he-tab"); c.runOnIdle { s.homeEdit = true }; still(); shot("he-tab-edit"); val to = box("가고 싶은 곳 칸"); drag(HomePart.PLAN, Offset(to.center.x, to.center.y)) { shot("he-tab-drag") }; assertEquals(listOf(HomePart.TODO, HomePart.MEMO), s.prefs.homeWide.cols[0]); assertTrue(HomePart.PLAN in s.prefs.homeWide.cols[1]); assertEquals(HomeKind.TRIP, s.prefs.homePhone.kind) }
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-240dpi") fun `무극`() { val s = open(); shot("he-mu"); c.runOnIdle { s.homeEdit = true }; still(); shot("he-mu-edit") }
    @Test fun `어두운 꾸미기`() { val s = open(HomeKind.NOTE, true); shot("he-dark"); c.runOnIdle { s.homeEdit = true }; shot("he-dark-edit") }
}
