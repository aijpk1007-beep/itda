package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.launch
import kr.itda.core.Board
import kr.itda.core.Tie
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Target
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.pages
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class ShelfTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    /** 그림 도구는 시험 스레드에서 먼저 불러야 한다. 뒤쪽 스레드가 먼저 부르면 시험기가 죽는다 */
    @org.junit.Before fun warm() {
        val f = java.io.File(c.activity.cacheDir, "warm.jpg"); f.outputStream().use { android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f))
    }
    private fun open(): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }; c.runOnIdle { s.tab = 2 }
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("펌프 점검표").fetchSemanticsNodes().isNotEmpty() || c.onAllNodesWithContentDescription("폴더 공부, 1권").fetchSemanticsNodes().isNotEmpty() }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun first(t: String) { c.onAllNodesWithText(t).onFirst().performClick(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }

    @Test fun `서재에서 고르고 바꾸고 잇는다`() {
        val s = open(); shot("sf-phone"); text("거르기"); text("문서"); shot("sf-filter"); dismiss(); c.onNodeWithText("전기 공부").assertDoesNotExist(); c.onAllNodesWithText("펌프 매뉴얼").onFirst().assertExists(); first("문서"); c.onNodeWithContentDescription("폴더 접기").assertIsDisplayed()
        tap("추가"); shot("sf-make"); dismiss()
        tap("책장 더보기"); shot("sf-more"); dismiss()
        tap("보기 방식, 지금은 표지"); shot("sf-view"); text("목록"); shot("sf-list"); tap("보기 방식, 지금은 목록"); text("크게"); shot("sf-big"); tap("보기 방식, 지금은 크게"); text("표지")
        tap("정렬, 최신순"); shot("sf-sort"); text("이름순"); dismiss(); shot("sf-name"); tap("정렬, 이름순"); text("최신순"); dismiss()
        tap("폴더 공부, 1권"); c.onAllNodesWithText("전기 공부").onFirst().performTouchInput { longClick() }; settle(); shot("sf-pick"); text("더보기"); shot("sf-book"); text("잇기"); settle(); assertTrue("${s.sheet}", s.sheet is kr.itda.ui.cal.Sheet.PlaceBook)
        c.runOnIdle { s.sheet = null }; settle(); tap("뒤로")
        // 휴지통으로 옮기고 되돌린다
        tap("책장 더보기"); text("여러 개 고르기"); text("펌프 점검표"); text("휴지통"); if (c.onAllNodesWithText("지우기").fetchSemanticsNodes().isNotEmpty()) { shot("sf-throw"); text("지우기") }
        c.waitUntil(15000) { c.waitForIdle(); s.notice?.text == "1개를 휴지통으로 옮겼어요" && !notes.busy }; settle(); c.onNodeWithText("펌프 점검표").assertDoesNotExist()
        c.runOnIdle { s.notice!!.undo!!.invoke() }; c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("펌프 점검표").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun dismiss() { c.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss); settle() }

    /** Home에서 마지막에 보던 문서와 쓰던 노트로 바로 간다. 연 적이 없으면 나오지 않는다 */
    @Test fun `이어서 공부`() {
        val s = open(); c.runOnIdle { s.tab = 0 }; settle(); 
        kotlinx.coroutines.runBlocking { notes.getApplication<android.app.Application>().getSharedPreferences("pageViews", 0).edit().putLong("study.opened", 5).putString("study.page", notes.pages("study", false)[1].pageId).putLong("book.opened", 6).putLong("b1.opened", 4).commit() }
        c.runOnIdle { s.tab = 1 }; settle(); c.runOnIdle { s.tab = 0 }; settle(); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("2쪽 쓰는 중").fetchSemanticsNodes().isNotEmpty() }; c.onAllNodesWithText("1쪽 보는 중").onFirst().assertExists(); shot("h-study")
        // 다른 기기에서 연 것이 들어오면 홈을 켜 둔 채로 바뀐다
        fun came(page: Int, at: Long) { kotlinx.coroutines.runBlocking { notes.getApplication<android.app.Application>().getSharedPreferences("pageViews", 0).edit().putLong("study.opened", at).putString("study.page", notes.pages("study", false)[page].pageId).commit() }; c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("${page + 1}쪽 쓰는 중").fetchSemanticsNodes().isNotEmpty() } }
        came(0, 50); came(1, 60)
        c.runOnIdle { s.set(s.prefs.copy(homePhone = s.prefs.homePhone.drop(kr.itda.data.HomePart.STUDY), homeWide = s.prefs.homeWide.drop(kr.itda.data.HomePart.STUDY))) }; settle(); c.onNodeWithText("2쪽 쓰는 중").assertDoesNotExist(); c.runOnIdle { s.set(s.prefs.copy(homePhone = kr.itda.data.HomeKind.MIX.lay(false), homeWide = kr.itda.data.HomeKind.MIX.lay(true))) }; settle(); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("2쪽 쓰는 중").fetchSemanticsNodes().isNotEmpty() }
        c.onNodeWithText("2쪽 쓰는 중").reach(c).performClick(); c.waitUntil(15000) { c.waitForIdle(); notes.editingBook }; settle(); assertEquals(2, s.tab); assertEquals(1, notes.current)
    }
    @Test fun `표지를 꾹 누르면 고르기가 시작되고 메뉴는 더보기에 있다`() {
        open(); c.onAllNodesWithText("펌프 매뉴얼").onFirst().performTouchInput { longClick() }; settle(); shot("sf-long"); c.onNodeWithText("1개 고름").assertExists(); text("더보기")
        c.onNodeWithText("고정").assertExists(); c.onNodeWithText("보내기").assertExists()
    }

    @Test fun `일정 이름에 이모지를 붙인다`() {
        val s = open(); c.runOnIdle { s.tab = 1; s.edit(s.event("e")!!) }; settle(); shot("em-event")
        tap("이모지 붙이기"); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("소화기"); settle(); c.onNodeWithText("🧯").performClick(); settle(); shot("em-event-on")
        assertEquals("🧯 점심 식사", s.draft!!.event.name); c.runOnIdle { assertTrue(s.save()) }; settle()
        assertEquals("🧯 점심 식사", s.event("e")!!.name)
    }
    @Test fun `이모지를 붙이고 떼고 폴더 색을 바꾼다`() {
        open(); fun menu() { c.onAllNodesWithText("펌프 점검표", substring = true).onFirst().performTouchInput { longClick() }; settle(); text("더보기") }
        fun title() = kotlinx.coroutines.runBlocking { notes.nameOf("form") }
        menu(); text("이모지"); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodes(hasText("🧯")).fetchSemanticsNodes().isNotEmpty() }; shot("em-pick")
        c.onNode(hasSetTextAction()).performTextInput("소화기"); settle(); shot("em-find"); text("🧯"); c.waitUntil(15000) { c.waitForIdle(); title() == "🧯 펌프 점검표" }; settle(); shot("em-shelf")
        // 이름을 바꿔도 이모지는 남고, 떼면 이름만 남는다
        menu(); text("이름"); c.onNode(hasSetTextAction()).performTextReplacement("순찰표"); text("확인"); c.waitUntil(15000) { c.waitForIdle(); title() == "🧯 순찰표" }; settle()
        c.onAllNodesWithText("순찰표", substring = true).onFirst().performTouchInput { longClick() }; settle(); text("더보기"); text("이모지"); text("떼기"); c.waitUntil(15000) { c.waitForIdle(); title() == "순찰표" }; settle()
        fun folder() = c.onNodeWithContentDescription("폴더 공부, 1권").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick).also { settle() }
        folder(); tap("폴더 색 3"); c.onNodeWithContentDescription("폴더 색 3").assertIsSelected(); text("이모지"); text("📚"); settle(); shot("em-folder"); c.onAllNodesWithText("📚").onFirst().assertExists()
        c.onNodeWithContentDescription("폴더 공부, 1권").assertExists()
    }

    @Test fun `폴더를 만들고 끌어다 넣고 이름을 바꾼다`() {
        open(); tap("추가"); text("새 폴더"); c.onNode(hasSetTextAction()).performTextInput("점검"); text("확인")
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("폴더 점검, 0권").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("sf-folder-new")
        val to = c.onNodeWithContentDescription("폴더 점검, 0권").fetchSemanticsNode().boundsInRoot.center
        val from = c.onAllNodesWithText("펌프 매뉴얼").onFirst().fetchSemanticsNode().boundsInRoot.center
        c.mainClock.autoAdvance = false
        c.onRoot().performTouchInput { down(from) }; c.mainClock.advanceTimeBy(700)
        c.onRoot().performTouchInput { for (i in 1..10) { advanceEventTime(16); moveTo(from + (to - from) * (i / 10f)) } }; c.mainClock.advanceTimeBy(100)
        c.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/sf-drag.png")
        c.onRoot().performTouchInput { up() }; c.mainClock.autoAdvance = true
        settle();
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("폴더 점검, 1권").fetchSemanticsNodes().isNotEmpty() }; settle(); shot("sf-folder")
        c.onNodeWithText("펌프 매뉴얼").assertDoesNotExist(); tap("폴더 점검, 1권"); c.onAllNodesWithText("펌프 매뉴얼").onFirst().assertExists(); shot("sf-inside"); tap("뒤로")
        c.onNodeWithContentDescription("폴더 점검, 1권").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick); settle(); shot("sf-folder-menu"); text("이름 바꾸기")
        c.onNode(hasSetTextAction()).performTextReplacement("소방 점검"); text("확인")
        c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("폴더 소방 점검, 1권").fetchSemanticsNodes().isNotEmpty() }
    }

    /** 표지 없는 노트 셋과 사진 표지 셋 */
    private fun white(): String {
        val art = android.graphics.Bitmap.createBitmap(900, 600, android.graphics.Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).run {
            drawColor(0xFFDCE9F2.toInt()); val q = android.graphics.Paint(1); fun dot(x: Float, y: Float, r: Float, c: Long) { q.color = c.toInt(); drawCircle(x, y, r, q) }
            dot(450f, 720f, 330f, 0xFF5B9A78); dot(170f, 660f, 230f, 0xFF7DB391); dot(640f, 170f, 74f, 0xFFF1B24A)
        } }
        // 그림 도구는 시험 스레드에서 먼저 불러야 한다
        val key = notes.store.copyCover(art)
        return kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { val now = System.currentTimeMillis()
        fun save(id: String, title: String, cover: String, vararg lines: String) { val n = kr.ocrnote.data.Note(id = id, title = title, cover = cover, updatedAt = now - id.hashCode().mod(1000), paper = kr.ocrnote.data.Paper.LINED); val s = kr.ocrnote.data.Sheet(kr.ocrnote.data.Page(noteId = id, position = 0, paper = n.paper))
            notes.store.save(kr.ocrnote.data.Document(n, listOf(s.copy(elements = lines.mapIndexed { i, l -> kr.ocrnote.data.Element(layerId = s.activeId, z = i, type = kr.ocrnote.data.BlockType.TEXT, x = 36f, y = 40f + 44 * i, w = 420f, h = 36f, text = l) })))) }
        save("w1", "", "none", "장보기 목록", "우유, 달걀, 두부"); save("w2", "🌿 산책 기록", "none"); save("w3", "🧯 교육 준비", "none", "소화기 쓰는 법", "안전핀을 뽑는다")
        save("c1", "여름 여행", key); save("c2", "산 이야기", "$key|s,0.6,0.4,1.4,ffe0a040"); save("c3", "🌄 노을", "$key|c,0.7,0.3,1.8,-"); key }
    }

    @Test fun `표지 없는 노트는 흰 종이이고 폴더는 접힌다`() {
        val s = open(); white(); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("여름 여행").fetchSemanticsNodes().isNotEmpty() }; settle(); c.onNodeWithContentDescription("폴더 접기").assertIsDisplayed(); shot("wh-shelf")
        // 이름이 없으면 어디서나 첫 글로 부른다
        c.onAllNodesWithText("장보기 목록").onFirst().assertExists(); c.onNodeWithText("제목 없음").assertDoesNotExist()
        val folder = c.onNodeWithContentDescription("폴더 공부, 1권").fetchSemanticsNode().boundsInRoot
        tap("폴더 접기"); c.onNodeWithContentDescription("폴더 공부, 1권").assertDoesNotExist(); shot("wh-folded"); tap("폴더 2, 펴기")
        assertEquals(folder, c.onNodeWithContentDescription("폴더 공부, 1권").fetchSemanticsNode().boundsInRoot)
        tap("보기 방식, 지금은 표지"); text("목록"); shot("wh-list"); tap("보기 방식, 지금은 목록"); text("크게"); shot("wh-big"); tap("보기 방식, 지금은 크게"); text("표지")
        c.runOnIdle { s.tab = 0 }; settle(); shot("wh-home"); c.onRoot().performTouchInput { swipeUp() }; shot("wh-home-shelf")
        c.onNodeWithText("제목 없음").assertDoesNotExist()
    }

    @Test fun `사진 표지의 자리와 모양을 다시 고른다`() {
        open(); white(); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText("여름 여행").fetchSemanticsNodes().isNotEmpty() }; settle()
        var all = emptyList<kr.ocrnote.data.Note>(); val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { notes.books.collect { all = it } }; settle()
        fun cover() = kr.ocrnote.core.note.CoverShot.parse(all.first { it.id == "c1" }.cover)!!
        val before = cover()
        c.onAllNodesWithText("여름 여행").onFirst().performTouchInput { longClick() }; settle(); text("더보기"); text("표지"); shot("wh-covers"); text("사진 고치기"); shot("wh-photo-full")
        text("동그라미"); shot("wh-photo-circle"); c.onNodeWithContentDescription("사진에서 온 색").assertIsSelected()
        c.onNodeWithContentDescription("사진 자리").performTouchInput { val m = center; down(0, m - androidx.compose.ui.geometry.Offset(20f, 0f)); down(1, m + androidx.compose.ui.geometry.Offset(20f, 0f)); repeat(10) { i -> updatePointerTo(0, m - androidx.compose.ui.geometry.Offset(20f + 8 * i, 0f)); updatePointerTo(1, m + androidx.compose.ui.geometry.Offset(20f + 8 * i, 0f)); move() }; up(0); up(1) }; settle()
        c.onNodeWithContentDescription("사진 자리").performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-14f, 6f)) }; up() }; settle(); shot("wh-photo-moved")
        tap("줄 색 3"); text("네모"); shot("wh-photo-square"); text("이 표지로")
        c.waitUntil(15000) { c.waitForIdle(); cover().shape == kr.ocrnote.core.note.CoverShape.SQUARE }; val after = cover()
        assertEquals(before.source, after.source); assertTrue("$after", after.zoom > 1.3f && after.x > .5f && after.line != null); shot("wh-photo-done"); watch.cancel()
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 서재`() {
        val s = open(); shot("sf-tablet"); text("펌프 매뉴얼"); c.waitUntil(15000) { c.waitForIdle(); s.tab == 3 && notes.reader.isOpen }
    }
}
