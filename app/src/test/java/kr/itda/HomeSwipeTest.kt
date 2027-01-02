package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home 한 화면과 날짜 넘기기. 큰 날짜는 하루, 요일 줄은 한 주 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class HomeSwipeTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026, 12, 22)
    private fun open(dark: Boolean = false): CalState {
        val s = Sample.state(); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(name: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun at(m: SemanticsMatcher): Rect = c.onAllNodes(m).onFirst().fetchSemanticsNode().boundsInRoot
    /** 화면 폭의 [k]만큼 천천히 민다 */
    private fun drag(from: Offset, k: Float, up: Boolean = true) {
        c.onRoot().performTouchInput { down(from); repeat(20) { moveBy(Offset(width * k / 20, 0f), 25) }; if (up) { advanceEventTime(200); up() } }; if (up) settle() else c.waitForIdle()
    }
    @Test fun `큰 날짜는 하루 요일 줄은 한 주만 넘긴다`() {
        val s = open(); val big = at(hasText("12월 화요일")); val week = at(hasContentDescription("날짜 줄")); val w = week.width
        drag(Offset(w * .6f, big.center.y), -.4f); assertEquals(today.plusDays(1), s.home); shot("sw-day")
        drag(Offset(w * .2f, big.center.y), .4f); assertEquals(today, s.home)
        drag(Offset(w * .6f, big.center.y), -.06f); assertEquals(today, s.home)
        drag(Offset(w * .9f, week.center.y), -.7f); assertEquals(today.plusDays(7), s.home)
        drag(Offset(w * .1f, week.center.y), .7f); assertEquals(today, s.home)
    }

    @Test fun `한 주를 넘겼다가 바로 되돌려도 오늘로 온다`() {
        val s = open(); val week = at(hasContentDescription("날짜 줄")); val y = week.center.y; val w = week.width
        for (gap in listOf(0L, 40, 120, 240, 400, 700)) {
            c.onRoot().performTouchInput { fun go(k: Float) { down(Offset(if (k < 0) w * .8f else w * .2f, y)); repeat(6) { moveBy(Offset(w * k / 6, 0f), 16) }; up() }; go(-.6f); if (gap > 0) advanceEventTime(gap); go(.6f) }
            settle(); assertEquals("$gap", today, s.home) }
        c.onRoot().performTouchInput { down(Offset(w * .8f, y)); repeat(6) { moveBy(Offset(-w * .1f, 0f), 16) }; up() }; settle(); assertEquals(today.plusDays(7), s.home)
        s.returned(9 * 60_000L); assertEquals(today.plusDays(7), s.home); s.returned(11 * 60_000L); settle(); assertEquals(today, s.home)
    }

    private fun name(t: String) = c.onNodeWithContentDescription(t)
    private fun until(ok: () -> Boolean) = c.waitUntil(15000) { c.waitForIdle(); ok() }

    @Test fun `한 화면에 차례로 있고 일정은 누른 것만 펼쳐진다`() {
        val s = open(); shot("hm-top"); c.onNodeWithText("노트에 쓰기").assertDoesNotExist(); c.onNodeWithText("작업 전 확인").assertDoesNotExist()
        c.onAllNodesWithText("전기설비 점검").onFirst().performScrollTo().performClick(); settle(); c.onNodeWithText("노트에 쓰기").assertExists(); name("작업 전 확인").performScrollTo().performClick(); settle(); shot("hm-open")
        assertTrue(s.event("d")!!.steps[0].done); c.onAllNodesWithText("업무 회의").onFirst().performScrollTo().performClick(); settle(); name("작업 전 확인, 했음").assertDoesNotExist()
        c.onNodeWithText("이어 하기").performScrollTo(); settle(); shot("hm-go"); c.onNodeWithText("즐겨찾기").assertDoesNotExist(); c.onAllNodesWithText("부산 여행").onLast().performScrollTo(); settle(); shot("hm-end")
        c.onNodeWithText("D-3").performClick(); settle(); assertTrue(s.dayCard); assertEquals(LocalDate.of(2026, 12, 25), s.day); assertEquals(today, s.home); shot("hm-card")
    }

    @Test fun `날짜는 옮겨 가고 한 번 더 누르면 하루 카드, 자세히는 달력으로 간다`() {
        val s = open(); name("12월 22일 보기").performClick(); settle(); assertTrue(s.dayCard); assertEquals(today, s.home); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        name("12월 24일 보기").performClick(); settle(); assertEquals(false, s.dayCard); assertEquals(LocalDate.of(2026, 12, 24), s.home); shot("hm-other")
        name("12월 24일 보기").performClick(); settle(); assertTrue(s.dayCard); assertEquals(LocalDate.of(2026, 12, 24), s.home); shot("hm-day")
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertEquals(false, s.dayCard); assertEquals(0, s.tab)
        name("12월 24일 보기").performClick(); settle(); c.onNodeWithText("자세히").performClick(); settle(); assertEquals(1, s.tab); assertTrue(s.dayOpen); assertEquals(LocalDate.of(2026, 12, 24), s.day)
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertEquals(0, s.tab)
    }

    private fun star(s: CalState) = c.runOnIdle { val k = kr.itda.data.HomePart.STAR; s.set(s.prefs.copy(homePhone = s.prefs.homePhone.add(k), homeWide = s.prefs.homeWide.move(k, 1, 0))); val m = ViewModelProvider(c.activity)[NotesModel::class.java]
        m.shelve(kr.ocrnote.data.ShelfPlan(put = m.allFolders().filter { it.name == "공부" }.map { it.copy(favorite = true) })); m.allNotes().filter { it.title == "여행 계획" }.forEach { m.update(it.copy(favorite = true)) } }

    @Test fun `즐겨찾기 폴더를 누르면 안이 펼쳐지고 폴더로 갈 수 있다`() {
        val s = open(); star(s); until { c.onAllNodesWithText("즐겨찾기").fetchSemanticsNodes().isNotEmpty() }
        c.onNodeWithText("즐겨찾기").performScrollTo(); c.onRoot().performTouchInput { swipe(center, Offset(centerX, height * .2f), 300) }; settle(); name("폴더 공부").performClick(); settle(); c.onNodeWithText("폴더 열기").performScrollTo().assertIsDisplayed(); shot("hm-star")
        c.onNodeWithText("폴더 열기").performClick(); settle(); assertEquals(2, s.tab); assertEquals("f1", ViewModelProvider(c.activity)[NotesModel::class.java].folder)
    }

    @Test fun `더하기에 여섯 가지가 모인다`() {
        val s = open(); name("추가").performClick(); settle(); for (t in listOf("일정", "복무", "메모", "새 노트", "자료")) c.onAllNodesWithText(t).onLast().assertExists(); shot("hm-add")
        c.onAllNodesWithText("메모").onLast().performClick(); settle(); assertTrue(s.sheet is kr.itda.ui.cal.Sheet.MemoEdit); shot("hm-memo")
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `가로 태블릿은 두 칸이다`() { star(open()); until { c.onAllNodesWithText("즐겨찾기").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("hm-tablet"); name("폴더 공부").performClick(); settle(); shot("hm-tablet-star") }
    @Test @Config(qualifiers = "ko-rKR-w800dp-h1280dp-port-320dpi") fun `세로 태블릿`() { open(); shot("hm-upright") }
    @Test fun `어두운 홈`() { open(true); shot("hm-dark") }

    @Test fun `설정 맨 아래에 앱 버전이 있다`() {
        val s = open(); c.runOnIdle { s.setting = kr.itda.ui.cal.SetTab.ALL }; settle()
        c.onNodeWithText("앱 버전").performScrollTo().assertIsDisplayed(); shot("sw-version")
        val name = c.activity.packageManager.getPackageInfo(c.activity.packageName, 0).versionName
        c.onNodeWithText(name ?: "알 수 없음").assertIsDisplayed()
    }
}
