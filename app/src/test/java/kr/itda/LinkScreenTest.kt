package kr.itda

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.*
import kr.itda.data.HomePart
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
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

/** 링크 모음과 글 속의 링크 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h844dp-port-420dpi", application = Application::class)
class LinkScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var s: CalState; private lateinit var notes: NotesModel; private lateinit var ie: IeumState
    private val at = 1797600000000L
    private val all = listOf(Link("l5", "KTX 승차권 예매", "https://rail.example.com/ticket", "교통", true, at + 5), Link("l4", "광안리 돼지국밥 다섯 곳", "https://blog.example.com/busan-gukbap", "맛집", true, at + 4),
        Link("l3", "차단기 고르는 법, 그림으로", "https://study.example.com/breaker", "공부", false, at + 3), Link("l2", "분리배출 요일표", "https://city.example.com/recycle", "생활", true, at + 2), Link("l1", "해운대 숙소 모음", "https://stay.example.com/haeundae", "", false, at + 1))
    private fun start(dark: Boolean = false, tab: Int = 4, fill: Boolean = true, before: (CalState) -> Unit = {}) { s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes); if (fill) s.urls = all; before(s)
        ie = IeumState(s).also { it.show(listOf(Ieum("i2", "부산 여행", made = at, touched = at + 20).with(Thing("a", ThingKind.TEXT, "부산")))) }; s.tab = tab; c.setContent { ItdaTheme(dark) { App(s, notes, ie = ie) { s.now } } }; still() }
    private fun still() = repeat(8) { Thread.sleep(25); shadowOf(android.os.Looper.getMainLooper()).idle(); c.waitForIdle() }
    private fun nodes(t: String) = c.onAllNodes(SemanticsMatcher(t) { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.replace("\u2060", "") == t } }, useUnmergedTree = true)
    private fun hit(t: String) { nodes(t).onLast().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; still() }
    private fun chip(t: String) { nodes(t).onFirst().performClick(); still() }
    private fun tap(d: String) { c.onAllNodesWithContentDescription(d).onLast().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; still() }
    private fun shot(n: String) { still(); c.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private fun went(): String? = shadowOf(c.activity.application).let { a -> var x: Intent? = null; while (true) { x = a.nextStartedActivity ?: break; if (x.action == Intent.ACTION_VIEW) return x.dataString }; null }

    @Test fun `이음 첫 화면에서 네 개를 보고 모두 보기에서 찾는다`() { start(); nodes("링크").onLast().performScrollTo(); shot("lk-first"); nodes("해운대 숙소 모음").assertCountEquals(0)
        tap("KTX 승차권 예매, 교통, rail.example.com, 즐겨찾기"); assertEquals("https://rail.example.com/ticket", went())
        hit("모두 보기"); assertTrue(ie.linking); shot("lk-list"); nodes("해운대 숙소 모음").assertCountEquals(1)
        chip("맛집"); nodes("KTX 승차권 예매").assertCountEquals(0); nodes("광안리 돼지국밥 다섯 곳").assertCountEquals(1); chip("즐겨찾기"); nodes("차단기 고르는 법, 그림으로").assertCountEquals(0); chip("모두")
        c.onNodeWithContentDescription("링크 찾기").performTextInput("recycle"); still(); nodes("분리배출 요일표").assertCountEquals(1); nodes("KTX 승차권 예매").assertCountEquals(0); tap("찾을 말 지우기")
        c.onNodeWithContentDescription("링크 찾기").performTextInput("없는말"); still(); nodes("맞는 링크가 없어요").assertCountEquals(1)
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; still(); assertFalse(ie.linking) }

    @Test fun `점 세 개에서 이름표와 즐겨찾기와 제목을 고치고 뺐다가 되돌린다`() { start(); c.runOnIdle { ie.linking = true }; still(); tap("해운대 숙소 모음 더 보기"); shot("lk-menu")
        hit("맛집"); assertEquals("맛집", s.url("l1")!!.tag); hit("맛집"); assertEquals("", s.url("l1")!!.tag); hit("생활"); hit("즐겨찾기"); assertTrue(s.url("l1")!!.star); assertNull(s.sheet)
        c.runOnIdle { s.sheet = Sheet.LinkMenu("l1") }; still(); hit("복사"); assertEquals("https://stay.example.com/haeundae", c.activity.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
        c.runOnIdle { s.sheet = Sheet.LinkMenu("l1") }; still(); hit("제목 고치기"); c.onNodeWithContentDescription("이름").performTextInput("해운대 숙소"); still(); hit("저장"); assertEquals("해운대 숙소", s.url("l1")!!.name)
        c.runOnIdle { s.links = listOf(Tie.of(s.url("l1")!!).copy(id = "t", eventId = "d")); s.sheet = Sheet.LinkMenu("l1") }; still(); hit("빼기"); assertNull(s.url("l1")); assertTrue(s.links.isEmpty())
        c.runOnIdle { s.notice!!.undo!!() }; still(); assertEquals("해운대 숙소", s.url("l1")!!.name); assertEquals("link:l1", s.links.single().noteId) }

    @Test fun `이름표를 더하고 바꾸고 지운다`() { start(); c.runOnIdle { s.sheet = Sheet.LinkMenu("l1") }; still(); tap("이름표 고치기"); shot("lk-tags"); c.onNodeWithContentDescription("새 이름표").performTextInput("여행"); still(); hit("더하기"); assertEquals("여행", s.url("l1")!!.tag); assertEquals(Links.TAGS + "여행", s.prefs.linkTags); assertEquals(Sheet.LinkMenu("l1"), s.sheet)
        c.runOnIdle { s.renameTag("맛집", "먹을 곳") }; assertEquals("먹을 곳", s.url("l4")!!.tag); c.runOnIdle { s.renameTag("교통", "공부") }; assertEquals("교통", s.url("l5")!!.tag)
        c.runOnIdle { s.dropTag("먹을 곳") }; assertEquals("", s.url("l4")!!.tag); c.runOnIdle { s.notice!!.undo!!() }; assertEquals("먹을 곳", s.url("l4")!!.tag); assertEquals("먹을 곳", s.prefs.linkTags[1]) }

    @Test fun `붙인 글을 나눠 담고 일정에 잇는다`() { start(fill = false); c.runOnIdle { ie.linking = true }; still(); shot("lk-none"); tap("링크 넣기"); c.onNodeWithContentDescription("이름").performTextInput("주소 없는 글"); still(); hit("담기"); assertTrue(s.urls.isEmpty()); nodes("주소가 없어요. https://로 시작하는 주소를 붙여 주세요").assertCountEquals(1); c.runOnIdle { s.sheet = null }; still(); tap("링크 넣기")
        c.onNodeWithContentDescription("이름").performTextInput(" 시외버스 노선조회 - https://bus.example.com/route"); still(); hit("담기"); val x = s.urls.single(); assertEquals("https://bus.example.com/route", x.url); shot("lk-kept")
        hit("교통"); hit("일정에 잇기"); shot("lk-tie"); assertTrue(s.sheet is Sheet.PlaceBook); nodes("문서, 노트").assertCountEquals(0)
        val e = s.on(s.today).first { !it.holiday }; c.runOnIdle { s.tie(Tie.of(x).copy(id = "t"), Target(e.id)) }; assertEquals("link:${x.id}", s.links.first { it.id == "t" }.noteId)
        c.runOnIdle { s.sheet = null; s.tab = 0 }; still(); shot("lk-home"); val on = nodes(x.name).fetchSemanticsNodes().withIndex().filter { it.value.positionInRoot.y > 900 }.minBy { it.value.positionInRoot.y }.index; nodes(x.name)[on].reach(c).performClick(); still(); assertEquals("https://bus.example.com/route", went())
        assertEquals(x.id, s.keepUrl("다른 이름", "http://www.bus.example.com/route/").id) }

    @Test fun `Home 칸과 전체 찾기에 나온다`() { start(tab = 0, before = { it.set(it.prefs.copy(homePhone = kr.itda.data.HomeLay(listOf(listOf(HomePart.LINK, HomePart.PLAN))))) }); shot("lk-module"); hit("분리배출 요일표"); assertEquals("https://city.example.com/recycle", went())
        hit("모두 보기"); assertEquals(4, s.tab); assertTrue(ie.linking); c.runOnIdle { s.tab = 1; s.startFinding() }; still(); c.onNodeWithContentDescription("찾을 말").performTextInput("맛집"); c.waitUntil(9000) { Thread.sleep(30); shadowOf(android.os.Looper.getMainLooper()).idle(); nodes("맛집, blog.example.com").fetchSemanticsNodes().isNotEmpty() }; shot("lk-find")
        hit("맛집, blog.example.com"); assertEquals("https://blog.example.com/busan-gukbap", went()) }

    @Test fun `메모의 주소를 누르면 작은 창이 뜨고 바로 담는다`() { start(fill = false, before = { it.memos = listOf(Memo("m", "시외버스 노선조회\nhttps://bus.example.com/route\n끝", it.today, 1)) }); c.runOnIdle { s.sheet = Sheet.MemoEdit("m") }; still()
        c.onNodeWithContentDescription("메모 내용").performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .3f, 31.dp() * 1.5f)); up() }; still(); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/lk-pop.png"); shot("lk-memo"); assertTrue(nodes("열기").fetchSemanticsNodes().isNotEmpty())
        hit("링크에 담기"); assertEquals("시외버스 노선조회", s.urls.single().name); assertEquals(Sheet.LinkKept(s.urls.single().id), s.sheet); assertEquals(1, s.memos.count { it.id == "m" }) }
    @Test fun `노트의 주소는 색이 다르고 누르면 작은 창이 뜬다`() { start(tab = 2); val base = kr.ocrnote.data.Sheet(kr.ocrnote.data.Page(noteId = "ln", position = 0, paper = kr.ocrnote.data.Paper.LINED)); val body = "시외버스 노선조회\nhttps://bus.example.com/route\n표는 미리 끊기"
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { notes.store.save(kr.ocrnote.data.Document(kr.ocrnote.data.Note(id = "ln", title = "여행 준비", paper = kr.ocrnote.data.Paper.LINED), listOf(base.copy(elements = listOf(kr.ocrnote.data.Element(layerId = base.activeId, z = 0, type = kr.ocrnote.data.BlockType.TEXT, x = 36f, y = 40f, w = 420f, h = 110f, text = body)))))) }
        c.runOnIdle { notes.openBook("ln") }; c.waitUntil(9000) { still(); notes.editingBook && !notes.busy }; still(); shot("lk-note"); val n = c.onAllNodes(SemanticsMatcher("글") { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == body } }, true).onLast()
        n.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .25f, height * .5f)); up() }; still(); assertTrue(nodes("링크에 담기").fetchSemanticsNodes().isNotEmpty()); c.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/lk-note-pop.png"); hit("열기"); assertEquals("https://bus.example.com/route", went()) }
    private fun Int.dp() = this * c.activity.resources.displayMetrics.density

    @Test @Config(qualifiers = "ko-rKR-w1480dp-h924dp-land-320dpi") fun `태블릿에서는 오른쪽 칸과 두 줄 목록이다`() { start(); shot("lk-t-first"); hit("모두 보기"); shot("lk-t-list"); c.runOnIdle { s.sheet = Sheet.LinkMenu("l4") }; shot("lk-t-menu") }
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-420dpi") fun `무극에서도 두 줄 목록이다`() { start(); nodes("링크").onLast().performScrollTo(); shot("lk-m-first"); hit("모두 보기"); shot("lk-m-list") }
    @Test fun `어두운 화면`() { start(true); nodes("링크").onLast().performScrollTo(); shot("lk-d-first"); c.runOnIdle { s.sheet = Sheet.LinkMenu("l5") }; shot("lk-d-menu"); c.runOnIdle { s.sheet = null; ie.linking = true }; shot("lk-d-list") }
}
