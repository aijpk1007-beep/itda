package kr.itda

import org.junit.Assert.assertEquals
import androidx.compose.ui.test.click
import kr.itda.ui.ieum.Hand
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.core.*
import kr.itda.data.TieWay
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.SetTab
import kr.itda.ui.cal.Sheet
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.Source
import kr.itda.ui.ieum.shared
import kr.itda.ui.ieum.lookup
import kr.itda.ui.ieum.webBox
import kr.itda.ui.ieum.webHome
import androidx.compose.ui.test.performTextClearance
import kr.itda.ui.ieum.webAddress
import kr.itda.ui.ieum.webAllowed
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 이음 탭. 자료는 모두 예시다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class IeumScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var ie: IeumState
    private lateinit var notes: NotesModel
    private fun open(tab: Int = 4, dark: Boolean = false, fill: Boolean = true): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        s.todos = listOf(Todo("t1", "점검표 가져오기", s.today, 840), Todo("t2", "절연저항계 빌리기", s.today, null))
        ie = IeumState(s); ie.show(if (fill) listOf(board(), Ieum("i2", "전기 공부 정리", made = 1, touched = 1).with(Thing.of(ThingKind.EVENT, "g")).pan(0) { it.copy(spots = mapOf("event:g" to Pt(40f, 40f))) }, box()) else emptyList()); s.tab = tab
        c.setContent { ItdaTheme(dark) { App(s, notes, ie = ie, time = { s.now }) } }; settle(); return s
    }
    private fun box() = listOf(Thing.of(ThingKind.MEMO, "n3"), Thing.web("w9", "https://example.com/pump", "펌프 점검 순서", "example.com"), Thing("x9", ThingKind.TEXT, "예비 부품 확인")).fold(Ieum(Ieum.BOX, "모은 것")) { b, t -> b.with(t) }
    private fun board(): Ieum {
        val l = listOf(Thing.of(ThingKind.EVENT, "d"), Thing.of(ThingKind.TODO, "t1"), Thing.of(ThingKind.TODO, "t2"), Thing.of(ThingKind.MEMO, "n2"), Thing("p", ThingKind.PAGE, "", "study", null, 0, false, null, "전기 공부"), Thing("q", ThingKind.QUOTE, "절연저항은 1MΩ보다 커야 한다", "study", null, 0, false, "0,0,1,1", "전기 공부"),
            Thing.web("w", "https://example.com/safe", "작업 전 안전 확인", "example.com"), Thing("g1", ThingKind.GROUP, "챙길 것"), Thing("x", ThingKind.TEXT, "11시까지 끝내기"))
        val pan = Pan("판 1", mapOf("event:d" to Pt(300f, 60f), "todo:t1" to Pt(40f, 260f), "todo:t2" to Pt(40f, 340f), "memo:n2" to Pt(330f, 230f), "p" to Pt(620f, 40f), "q" to Pt(610f, 300f), "w" to Pt(330f, 420f), "x" to Pt(40f, 60f)),
            listOf("event:d" to "g1", "event:d" to "memo:n2", "event:d" to "p", "p" to "q", "memo:n2" to "w"), mapOf("g1" to listOf("todo:t1", "todo:t2")))
        return l.fold(Ieum("i1", "전기설비 점검 준비", made = 2, touched = 5)) { a, t -> a.with(t) }.pan(0) { pan }
    }
    private fun settle() { repeat(12) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun hit(t: String) { c.onAllNodesWithText(t).onFirst().performClick(); settle() }
    private fun label(t: String) { c.onAllNodesWithContentDescription(t).onFirst().performClick(); settle() }

    @Test fun `새 판은 비어 열리고 그대로 나가면 사라진다`() {
        open(); val had = ie.live.size; c.runOnIdle { ie.start() }; settle(); assertNull(ie.panel); assertEquals(had + 1, ie.live.size); shot("ie-p-bare")
        c.runOnIdle { ie.back() }; settle(); assertNull(ie.id); assertEquals(had, ie.live.size)
        c.runOnIdle { ie.start(Source.NOTE) }; settle(); assertEquals(Source.NOTE, ie.panel); c.runOnIdle { ie.open("i1") }; settle(); assertEquals(had, ie.live.size)
        // 이름을 바꿨거나 무엇이든 놓았으면 남는다. 전부터 있던 빈 판은 건드리지 않는다
        c.runOnIdle { ie.start(); ie.rename(ie.id!!, "내일 할 것"); ie.close() }; settle(); assertEquals(had + 1, ie.live.size)
        c.runOnIdle { ie.start(); ie.place(listOf(Thing("tt", ThingKind.TEXT, "글"))); ie.close() }; settle(); assertEquals(had + 2, ie.live.size)
        val x = c.runOnIdle { ie.make("빈 것").id }; c.runOnIdle { ie.open(x); ie.close() }; settle(); assertEquals(had + 3, ie.live.size)
    }

    @Test fun `휴대폰에서 판과 마인드맵을 본다`() { walk("p") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 판과 마인드맵을 본다`() { walk("t") }
    @Test @Config(qualifiers = "ko-rKR-w800dp-h1280dp-port-320dpi") fun `세운 태블릿에서 판과 마인드맵을 본다`() { walk("u") }
    private fun walk(k: String) {
        val s = open(); shot("ie-$k-all"); c.onNodeWithText("전기설비 점검 준비").assertExists(); c.onNodeWithText("펌프 점검 순서").assertExists()
        c.runOnIdle { ie.open("i1") }; shot("ie-$k-board")
        c.runOnIdle { ie.sel = "event:d" }; shot("ie-$k-pick"); c.runOnIdle { ie.sel = null; ie.panel = Source.CAL }; shot("ie-$k-cal"); c.runOnIdle { ie.panel = Source.NOTE }; shot("ie-$k-note"); c.runOnIdle { ie.panel = Source.WRITE }; shot("ie-$k-write"); c.runOnIdle { ie.panel = Source.BOX }; shot("ie-$k-box"); c.runOnIdle { ie.panel = Source.NET }; shot("ie-$k-net")
        c.runOnIdle { ie.panel = null; ie.sketch() }; shot("ie-$k-pre"); assertNotNull(ie.pre)
        c.onAllNodes(hasText("마인드맵으로 옮기기") or hasText("마인드맵 만들기") or hasText("이대로 만들기")).let { l -> if (l.fetchSemanticsNodes().isNotEmpty()) l.onFirst().performClick() }; shot("ie-$k-map")
        assertNotNull(ie.now!!.map); assertTrue(ie.mapOn)
        c.runOnIdle { ie.sel = "g1" }; shot("ie-$k-twig"); c.runOnIdle { ie.sel = null; ie.shown = emptySet() }; shot("ie-$k-hide"); c.runOnIdle { ie.shown = null; ie.list = true }; shot("ie-$k-list"); c.runOnIdle { ie.list = false; ie.spreading = "g1" }; shot("ie-$k-spread")
        hit("새 판에"); assertEquals(2, ie.now!!.pans.size); assertFalse(ie.mapOn); shot("ie-$k-two")
        // 뒤로는 하나씩 닫고 목록으로 나온다
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertNull(ie.id); assertEquals(4, s.tab)
    }

    @Test fun `새 판을 만들어 일정을 끌어다 놓고 되돌린다`() {
        val s = open(fill = false); shot("ie-p-first"); hit("일정에서"); assertEquals(1, ie.live.size); assertEquals(Source.CAL, ie.panel); shot("ie-p-days")
        // 누르면 고르고, 고른 것을 놓는다
        val row = c.onAllNodesWithText("전기설비 점검", substring = true).filter(hasClickAction()).onFirst(); row.performClick(); settle(); assertEquals(1, ie.pick.size); shot("ie-p-picked")
        c.runOnIdle { ie.place(ie.pick) }; settle(); assertTrue("event:d" in ie.pan); val n = ie.pan.spots.size
        // 끌면 바로 놓인다
        val from = c.onAllNodesWithText("점검표 가져오기", substring = true).onLast(); from.performScrollTo(); settle(); val b = from.fetchSemanticsNode().boundsInRoot.center; val high = c.onRoot().fetchSemanticsNode().size.height
        c.onRoot().performTouchInput { down(b); advanceEventTime(700); moveBy(Offset(0f, -4f)); repeat(20) { moveTo(Offset(width * .5f, b.y + (high * .3f - b.y) * (it + 1) / 20f), 20) } }; shot("ie-p-drag"); c.onRoot().performTouchInput { up() }; settle()
        assertTrue("todo:t1" in ie.pan); assertEquals(n + 1, ie.pan.spots.size)
        c.runOnIdle { ie.undo() }; settle(); assertEquals(n, ie.pan.spots.size)
        // 메모를 고치면 원본이 바뀐다
        c.runOnIdle { ie.place(listOf(Thing.of(ThingKind.MEMO, "n3"))); ie.name("memo:n3", "드라이버와 장갑 챙기기") }; settle(); assertEquals("드라이버와 장갑 챙기기", s.memo("n3")!!.text)
    }

    @Test fun `손가락 두 개로 줄이고 카드를 옮긴다`() {
        open(); c.runOnIdle { ie.open("i1") }; settle(); val z = ie.camera().zoom; assertTrue(z >= .8f); val before = ie.pan.spots
        c.onRoot().performTouchInput { pinch(center + Offset(-60f, 0f), center + Offset(-220f, 0f), center + Offset(60f, 0f), center + Offset(220f, 0f), 300) }; settle(); assertTrue(ie.camera().zoom > z * 1.5f); assertEquals(before, ie.pan.spots)
        c.runOnIdle { ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 60f, 90f) }; settle()
        val at = c.onNodeWithContentDescription("카드 11시까지 끝내기").fetchSemanticsNode().boundsInRoot.center
        c.onRoot().performTouchInput { down(at); advanceEventTime(600); repeat(10) { moveBy(Offset(0f, 12f), 20) }; up() }; settle(); assertNotEquals(before["x"], ie.pan.spots["x"]); assertEquals(before - "x", ie.pan.spots - "x")
        c.runOnIdle { ie.undo() }; settle(); assertEquals(before, ie.pan.spots)
    }

    @Test fun `판은 읽을 수 있는 크기로 열리고 화면 밖 카드를 알려 준다`() {
        open(); c.activity.getSharedPreferences("screen", 0).edit().putBoolean("boardHint2", true).putString("boardAt i1", "todo:t1").apply(); c.runOnIdle { ie.open("i1") }; settle(); assertTrue(ie.camera().zoom >= .8f); c.onNodeWithText("책상").assertDoesNotExist(); shot("ie-p-read")
        val screen = at("이음판"); assertTrue(screen.contains(at("카드 점검표 가져오기").center))
        // 오른쪽 숫자를 누르면 그쪽 카드가 보인다
        val right = c.onNode(hasContentDescription("오른쪽 카드", substring = true)); val n = right.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first(); right.performClick(); settle(); shot("ie-p-edge")
        c.onAllNodes(hasContentDescription(n)).assertCountEquals(0); c.onNode(hasContentDescription("왼쪽 카드", substring = true)).assertExists()
        // 전체로 여는 설정
        c.runOnIdle { ie.close(); val s = ie.s; s.set(s.prefs.copy(ties = s.prefs.ties.copy(fit = true))) }; settle(); assertTrue(ie.s.prefs.ties.fit)
        hit("전기설비 점검 준비"); hit("책상으로"); assertTrue(ie.deskOn); hit("판"); assertFalse(ie.deskOn)
    }
    @Test fun `이음을 달력에서 고른 방식대로 보인다`() {
        val s = open(1); c.runOnIdle { s.openDay(s.today, true); s.open(s.event("d")!!) }; settle(); shot("ie-p-calbox"); c.onAllNodesWithText("전기설비 점검 준비").onFirst().assertExists(); c.onAllNodesWithText("점검표 가져오기").onLast().assertExists()
        c.runOnIdle { ie.goTo(Thing.of(ThingKind.TODO, "t1")) }; settle(); assertTrue(s.sheet is Sheet.TodoEdit); c.runOnIdle { s.sheet = Sheet.TieLook(kr.itda.ui.ieum.TieAt.CAL) }; shot("ie-p-look"); hit("표시만"); assertEquals(TieWay.MARK, s.prefs.ties.cal); c.runOnIdle { s.sheet = null }; shot("ie-p-calmark")
        c.onAllNodesWithContentDescription("이음 전기설비 점검 준비").onFirst().performClick(); settle(); assertTrue(s.sheet is Sheet.TieSee); c.runOnIdle { s.sheet = Sheet.TieLook(kr.itda.ui.ieum.TieAt.CAL) }; settle(); hit("숨기기"); assertEquals(TieWay.OFF, s.prefs.ties.cal)
    }

    @Test fun `예전 일정 판을 새 이음으로 보내고 쪽을 이음에 넣는다`() {
        val s = open(1); c.runOnIdle { s.openBoard("d") }; settle(); shot("ie-p-old"); label("이음 탭으로"); assertEquals(4, s.tab); assertEquals("전기설비 점검", ie.now!!.name); assertTrue("event:d" in ie.pan); assertTrue(ie.pan.lines.isNotEmpty()); shot("ie-p-from")
        c.runOnIdle { ie.close(); s.sheet = Sheet.Into(listOf(Thing.of(ThingKind.MEMO, "n3"))) }; shot("ie-p-into"); c.onAllNodesWithText("전기설비 점검 준비").onLast().performClick(); settle(); assertTrue("memo:n3" in ie.live.first { it.id == "i1" }.pans[0])
        c.runOnIdle { s.sheet = Sheet.IeumMenu("i1") }; shot("ie-p-menu"); hit("휴지통으로"); assertEquals(1, ie.gone.size); c.runOnIdle { ie.restore("i1") }; settle(); assertTrue(ie.gone.isEmpty())
    }

    @Test fun `노트 위에 이음이 보이고 눌러서 간다`() {
        val s = open(2); c.runOnIdle { notes.openBook("study") }; c.waitUntil(15000) { settle(); notes.document != null && !notes.busy }; shot("ie-p-onnote")
        c.onNode(hasContentDescription("이음 전기설비 점검 준비")).performClick(); shot("ie-p-notesee"); c.onAllNodesWithText("이음 열기").onFirst().performClick(); settle(); assertEquals(4, s.tab); assertEquals("i1", ie.id); shot("ie-p-flash")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 노트 옆에 이음이 보인다`() { open(2); c.runOnIdle { notes.openBook("study") }; c.waitUntil(15000) { settle(); notes.document != null && !notes.busy }; shot("ie-t-onnote") }

    @Test fun `설정은 탭마다 있고 찾을 수 있다`() {
        val s = open(0); shot("se-p-home0"); label("설정"); assertEquals(SetTab.ALL, s.setting); shot("se-p-all")
        for (x in SetTab.entries.drop(1)) { c.runOnIdle { s.setting = x }; shot("se-p-${x.name.lowercase()}") }
        c.onNodeWithContentDescription("설정 찾기").performTextInput("돋보기"); shot("se-p-find"); c.onNode(hasText("돋보기") and hasClickAction() and !hasSetTextAction()).performClick(); settle(); assertFalse(notes.reader.let { readGlass(it) })
        label("설정 닫기"); assertNull(s.setting)
        c.runOnIdle { s.set(s.prefs.copy(homePhone = s.prefs.homePhone.drop(kr.itda.data.HomePart.MEMO), homeWide = s.prefs.homeWide.drop(kr.itda.data.HomePart.MEMO))) }; settle(); c.onNodeWithText("메모 적기").assertDoesNotExist()
        for (t in 2..4) { c.runOnIdle { s.tab = t }; settle(); label("설정"); assertEquals(SetTab.entries[t + 1], s.setting); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertNull(s.setting); assertEquals(t, s.tab) }
    }
    private fun left(d: String) = c.onNodeWithContentDescription(d).fetchSemanticsNode().boundsInRoot.left
    @Test fun `탭의 순서를 끌어서 바꾼다`() {
        val s = open(0); c.runOnIdle { s.setting = SetTab.ALL }; settle(); shot("se-p-order0"); val step = left("Calendar 자리") - left("Home 자리")
        c.onNodeWithContentDescription("이음 자리").performTouchInput { down(center); repeat(20) { moveBy(Offset(-step * 3 / 20, 0f), 16) } }; shot("se-p-order1"); c.onNodeWithContentDescription("이음 자리").performTouchInput { up() }; settle()
        assertEquals(listOf(0, 4, 1, 2, 3), s.prefs.order); shot("se-p-order2")
        c.onNodeWithContentDescription("이음 자리").performTouchInput { down(center); repeat(20) { moveBy(Offset(step * 2 / 20, 0f), 16) }; up() }; settle(); assertEquals(listOf(0, 1, 2, 4, 3), s.prefs.order)
        c.onNodeWithContentDescription("이음 자리").performTouchInput { down(center); repeat(20) { moveBy(Offset(-step * 2 / 20, 0f), 16) }; up() }; settle(); assertEquals(listOf(0, 4, 1, 2, 3), s.prefs.order)
        label("설정 닫기"); label("Home"); shot("se-p-order3"); assertTrue(left("이음") < left("Calendar") && left("Note") < left("Viewer")); label("이음"); assertEquals(4, s.tab)
        c.runOnIdle { s.setting = SetTab.ALL }; settle(); hit("처음 순서로"); assertEquals(kr.itda.data.ViewPrefs.TABS, s.prefs.order); c.onNodeWithText("처음 순서로").assertDoesNotExist()
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿도 고른 순서로 놓인다`() {
        val s = open(1); c.runOnIdle { s.set(s.prefs.copy(order = listOf(1, 4, 2, 3, 0))) }; shot("se-t-order"); assertTrue(left("Calendar") < left("이음") && left("Viewer") < left("Home")); label("이음"); assertEquals(4, s.tab); c.runOnIdle { s.setting = SetTab.ALL }; shot("se-t-order2")
    }
    private fun readGlass(r: Any): Boolean = c.activity.getSharedPreferences("reader", 0).getBoolean("glass", true)
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 설정`() { val s = open(1); for (x in SetTab.entries) { c.runOnIdle { s.setting = x }; shot("se-t-${x.name.lowercase()}") } }
    @Test fun `어두운 화면`() { val s = open(4, true); shot("ie-d-all"); c.runOnIdle { ie.open("i1") }; shot("ie-d-board"); c.runOnIdle { s.setting = SetTab.TIE }; shot("se-d-tie") }

    @Test fun `웹 주소는 안전한 것만 열고 공유한 글을 받는다`() {
        assertEquals("https://example.com/a", webAddress("http://example.com/a")); assertEquals("https://example.com", webAddress(" example.com ")); assertTrue(webAddress("펌프 점검")!!.startsWith("https://m.search.naver.com/")); assertNull(webAddress("  "))
        assertTrue(webAddress("3.5 규격")!!.startsWith("https://m.search")); listOf("http://a.com", "intent://x", "file:///data", "javascript:1", "content://a", "market://a", null).forEach { assertFalse("$it", webAllowed(it)) }; assertTrue(webAllowed("https://a.com"))
        val w = shared("펌프 점검 순서 https://example.com/p?x=1", null, "a")!!; assertEquals(ThingKind.WEB, w.kind); assertEquals("펌프 점검 순서", w.text); assertEquals("https://example.com/p?x=1", w.ref); assertEquals("example.com", w.from)
        assertEquals(ThingKind.TEXT, shared("예비 부품", null, "b")!!.kind); assertNull(shared("  ", null, "c"))
    }
    @Test fun `인터넷은 켜기 전에는 열리지 않는다`() {
        val s = open(); c.runOnIdle { ie.open("i1"); ie.panel = Source.NET }; settle(); c.onNodeWithText("인터넷을 켤까요").assertExists(); c.onNodeWithContentDescription("찾을 말이나 주소").assertDoesNotExist(); assertFalse(s.prefs.ties.web)
        hit("켜기"); assertTrue(s.prefs.ties.web); c.onNodeWithContentDescription("찾을 말이나 주소").assertExists(); shot("ie-p-net2")
        c.onNodeWithContentDescription("찾을 말이나 주소").performTextInput("example.com/pump"); c.onNodeWithContentDescription("찾을 말이나 주소").performImeAction(); shot("ie-p-net3"); assertEquals("https://example.com/pump", ie.url)
        hit("가져오기"); shot("ie-p-net4"); label("가져오기 접기"); hit("가져오기"); hit("주소"); assertTrue(ie.pan.spots.keys.any { ie.now!![it]?.ref == "https://example.com/pump" })
    }

    /** 손잡이를 끄는 동안 창의 위 끝이 손가락을 따라오고, 놓은 자리에서 가까운 크기로 간다. 웹을 내리면 줄이 비켜난다 */
    @Test @Config(qualifiers = "ko-rKR-w390dp-h800dp-port-320dpi") fun `넣기 창은 손가락을 따라 커지고 웹을 읽으면 줄이 비켜난다`() {
        val s = open(); c.runOnIdle { s.set(s.prefs.copy(ties = s.prefs.ties.copy(web = true))); ie.open("i1"); ie.turnDesk(false); ie.url = "https://example.com/pump"; ie.panel = Source.NET }; settle()
        fun top() = c.onNodeWithContentDescription("찾을 말이나 주소").fetchSemanticsNode().positionInRoot.y
        val a = top(); val grip = c.onNodeWithContentDescription("패널 키우기"); val step = 60f
        grip.performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -40f)); repeat(4) { moveBy(androidx.compose.ui.geometry.Offset(0f, -step)); } }; settle()
        val b = top(); assertTrue("$a $b", a - b in step * 3..step * 5); assertFalse(ie.tall)
        // 창이 움직이는 동안에도 잡은 손잡이는 그대로다
        c.onNodeWithContentDescription("패널 키우기").performTouchInput { repeat(3) { moveBy(androidx.compose.ui.geometry.Offset(0f, -step)) }; advanceEventTime(400); up() }; settle(); assertTrue(ie.full); assertTrue(top() < b)
        shot("ie-p-net5"); val low = top(); c.runOnIdle { ie.away = true }; settle(); shot("ie-p-net6"); c.runOnIdle { ie.away = false }; settle(); assertEquals(low, top(), 1f)
        label("패널 줄이기"); assertFalse(ie.full); assertEquals(a, top(), 2f)
        // 전체 화면에서도 손잡이를 내리면 절반이 되고, 더 내리면 닫힌다
        fun pull(t: String, y: Float) { c.onNodeWithContentDescription(t).performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, y / 12), 30) }; advanceEventTime(400); up() }; settle() }
        pull("패널 키우기", -900f); assertTrue(ie.full); pull("패널 줄이기", 600f); assertFalse(ie.full); assertEquals(Source.NET, ie.panel); assertEquals(a, top(), 2f); pull("패널 키우기", 700f); assertNull(ie.panel)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿은 경계를 끝까지 밀면 전체 화면이 되고 되밀면 돌아온다`() {
        open(); c.runOnIdle { ie.open("i1"); ie.panel = Source.CAL }; settle(); val left = c.onNodeWithContentDescription("넣기 폭 바꾸기").fetchSemanticsNode().positionInRoot.x < 1200
        fun pull(x: Float) { c.onNodeWithContentDescription("넣기 폭 바꾸기").performTouchInput { down(center); repeat(24) { moveBy(Offset((if (left) x else -x) / 24, 0f), 30) }; advanceEventTime(400); up() }; settle() }
        pull(1500f); assertTrue(ie.full); shot("ie-t-edge-full"); pull(-900f); assertFalse(ie.full); assertEquals(Source.CAL, ie.panel); shot("ie-t-edge-back")
    }
    /** Home의 날짜 줄과 같다. 옆으로 밀면 한 주씩 넘어가고 요일은 그대로다 */
    @Test fun `넣기의 달력은 한 주씩 밀어 넘긴다`() {
        val s = open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false); ie.panel = Source.CAL; ie.day = s.today }; settle(); shot("ie-p-week")
        c.onNodeWithContentDescription("날짜 줄").performTouchInput { swipeLeft() }; settle(); assertEquals(s.today.plusWeeks(1), ie.day); shot("ie-p-week2")
        c.onNodeWithContentDescription("날짜 줄").performTouchInput { swipeRight() }; settle(); assertEquals(s.today, ie.day); assertNotNull(ie.panel)
        val d = s.today.plusDays(if (s.today.dayOfWeek.value < 7) 1 else -1); label("${d.monthValue}월 ${d.dayOfMonth}일 보기"); assertEquals(d, ie.day)
    }
    /** 꾹 누르면 모든 카드에 동그라미가 나와 여러 개를 고르는 중임을 보인다 */
    @Test fun `꾹 누르면 카드마다 고르는 동그라미가 나온다`() {
        open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false) }; settle(); c.runOnIdle { ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 40f, 40f) }; settle(); assertFalse(ie.picking)
        fun on(id: String) = ie.camera().on(IeumDesk(ie.now!!.things, ie.sizes).room(ie.pan, id)!!.mid) + ie.desk.topLeft
        val a = on("x"); c.onRoot().performTouchInput { down(a); advanceEventTime(700); up() }; settle(); assertTrue(ie.picking); shot("ie-p-picking")
        val b = on("w"); c.onRoot().performTouchInput { click(b) }; settle(); assertEquals(setOf("x", "w"), ie.chosen.toSet()); assertNull(ie.big); shot("ie-p-picking2")
        // 하나 남은 것도 다시 누르면 빠지고, 고르기가 끝난다
        c.runOnIdle { ie.press("w") }; c.runOnIdle { ie.press("x") }; settle(); assertFalse(ie.picking); assertTrue(ie.chosen.isEmpty()); assertNull(ie.big)
    }

    /** 넣기도 파일 줄과 같다. 손잡이를 누르거나 밀면 접히고, 얇은 손잡이로 보던 것을 다시 편다 */
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `넣기도 접으면 얇은 손잡이가 남는다`() {
        open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false); ie.panel = Source.NOTE }; settle()
        c.onNodeWithContentDescription("넣기 폭 바꾸기").performClick(); settle(); assertNull(ie.panel); shot("ie-t-shut")
        label("넣기 펴기"); assertEquals(Source.NOTE, ie.panel); shot("ie-t-back"); c.onNodeWithContentDescription("넣기 펴기").assertDoesNotExist()
        c.onNodeWithContentDescription("넣기 폭 바꾸기").performTouchInput { down(center); repeat(20) { moveBy(Offset(40f, 0f), 16) }; up() }; settle(); assertNull(ie.panel)
        label("넣기 펴기"); assertEquals(Source.NOTE, ie.panel)
    }
    /** 자주 쓰는 것은 판 위에 있다. 접고 펴도 카드는 제자리다 */
    @Test fun `휴대폰에서 도구 줄을 펴고 낙서장을 연다`() = shelf("p", false)
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 도구 줄로 낙서장을 연다`() = shelf("t", true)
    private fun shelf(k: String, wide: Boolean) {
        val s = open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false) }; settle()
        fun top(t: String) = c.onAllNodesWithText(t).onFirst().fetchSemanticsNode().boundsInRoot.top
        if (!wide) { c.onNodeWithText("낙서장").assertDoesNotExist(); shot("ie-$k-shelf-shut"); label("도구 줄 펴기") }
        shot("ie-$k-shelf"); val was = top("11시까지 끝내기"); label("도구 줄 접기"); assertEquals(false, s.prefs.ties.tools); assertEquals(was, top("11시까지 끝내기"), 2f)
        c.onNodeWithContentDescription("도구 줄 펴기").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, 12f), 16) }; up() }; settle(); assertEquals(true, s.prefs.ties.tools)
        fun pull(t: String) { c.onNodeWithText(t).performScrollTo().performClick(); settle() }
        pull("누르면 크게"); assertFalse(s.prefs.ties.big); pull("누르면 크게"); assertTrue(s.prefs.ties.big)
        val pans = ie.now!!.pans.size; pull("판 더하기"); assertEquals(pans + 1, ie.now!!.pans.size); c.runOnIdle { ie.turn(0) }; settle()
        pull("보기만"); assertTrue(ie.quiet); c.onNodeWithText("낙서장").assertDoesNotExist(); c.runOnIdle { ie.quiet = false }; settle()
        pull("낙서장"); assertTrue(ie.pad.open); shot("ie-$k-shelf-pad")
    }
    /** 홈을 정하면 인터넷을 펼 때 그곳이 먼저 열리고, 찾는 곳도 바뀐다 */
    @Test @Config(qualifiers = "ko-rKR-w390dp-h1400dp-port-320dpi") fun `인터넷 홈과 찾는 곳을 정한다`() {
        assertEquals("https://example.com", webHome("example.com")); assertNull(webHome("펌프 점검")); assertTrue(webAddress("펌프", kr.itda.data.Seek.GOOGLE)!!.startsWith("https://www.google.com/search?q="))
        val s = open(); c.runOnIdle { s.set(s.prefs.copy(ties = s.prefs.ties.copy(web = true))); ie.open("i1"); ie.turnDesk(false); ie.panel = Source.NET }; settle(); assertNull(ie.url); shot("ie-p-home0")
        hit("홈 화면과 찾는 곳 정하기"); hit("직접"); c.onNodeWithContentDescription("홈으로 쓸 주소").performTextInput("example.com/start"); hit("이 주소로 정하기"); assertEquals("https://example.com/start", s.prefs.ties.site); shot("ie-p-home1")
        c.runOnIdle { ie.panel = null; s.setting = null }; settle(); c.runOnIdle { ie.panel = Source.NET }; settle(); assertEquals("https://example.com/start", ie.url); shot("ie-p-home2")
        c.onNodeWithContentDescription("찾을 말이나 주소").performTextClearance(); c.onNodeWithContentDescription("찾을 말이나 주소").performTextInput("example.com/pump"); c.onNodeWithContentDescription("찾을 말이나 주소").performImeAction(); settle(); assertEquals("https://example.com/pump", ie.url)
        label("인터넷 홈"); assertEquals("https://example.com/start", ie.url)
        s.prefs.save(c.activity); val kept = kr.itda.data.ViewPrefs.load(c.activity).ties; assertEquals(s.prefs.ties.site, kept.site); assertEquals(s.prefs.ties.seek, kept.seek)
    }
    /** 웹에서 찾은 자리는 화면 안으로 자르고, 끌어 온 글은 주소와 제목으로 나눈다 */
    @Test fun `웹에서 든 것의 자리와 이름`() {
        assertEquals(androidx.compose.ui.geometry.Rect(0f, 50f, 100f, 100f), webBox(listOf(-.2f, .5f, 1.4f, 2f), 100f, 100f)); assertNull(webBox(listOf(.1f, .1f, .2f, .2f), 100f, 100f))
        assertTrue("0.25*v.width" in lookup(.25f, .5f))
        val t = shared("오늘 기사 https://example.com/a", null, "x")!!; assertEquals(ThingKind.WEB, t.kind); assertEquals("오늘 기사", t.text); assertEquals("https://example.com/a", t.ref)
    }

    /** 끄는 동안에도 그룹의 바탕과 이름이 안의 카드와 함께 간다 */
    @Test fun `그룹을 끌면 바탕과 카드가 함께 움직인다`() {
        open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false) }; settle(); c.runOnIdle { ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 30f, 90f) }; settle()
        val card = ie.pan.groups.getValue("g1").first()
        fun g() = c.onNodeWithContentDescription("그룹 챙길 것").fetchSemanticsNode().positionInRoot
        fun k() = c.onNodeWithContentDescription("카드 " + ie.title(ie.now!![card]!!)).fetchSemanticsNode().positionInRoot
        val a = g(); val b = k(); c.onRoot().performTouchInput { down(a + Offset(26f, 14f)); repeat(10) { moveBy(Offset(6f, 9f), 16) } }; settle(); shot("ie-p-haul")
        val x = g() - a; val y = k() - b; assertTrue("$x", x.y > 60f); assertEquals(x.x, y.x, 1.5f); assertEquals(x.y, y.y, 1.5f)
        c.onRoot().performTouchInput { up() }; settle(); assertEquals(x.y, (g() - a).y, 2f)
    }

    @Test fun `찾기에서 프로젝트가 나온다`() {
        val s = open(); shot("ie-p-list2"); label("찾기"); c.onNodeWithContentDescription("찾을 말").performTextInput("설비 점검"); settle(); shot("ie-p-find"); c.onNodeWithContentDescription("프로젝트 전기설비 점검 준비").performClick(); settle(); assertEquals("i1", ie.id); assertNull(s.find)
    }
    /** 넣기를 크게 폈다가 되돌리고, 크게 편 채로 놓고, 끌면 비켜나는지 본다 */
    private fun fullPanel(n: String) {
        val s = open(); c.runOnIdle { s.set(s.prefs.copy(ties = s.prefs.ties.copy(web = true))); ie.open("i1"); ie.turnDesk(false); ie.panel = Source.CAL }; settle(); shot("ie-$n-37a")
        label("넣기 크게 펴기"); assertTrue(ie.full); shot("ie-$n-37b"); hit("날짜 놓기"); assertTrue(ie.full); assertTrue("date:${s.today}" in ie.pan || ie.pan.spots.keys.any { ie.now!![it]?.kind == ThingKind.DATE })
        label("인터넷"); c.onNodeWithContentDescription("찾을 말이나 주소").performTextInput("example.com/pump"); c.onNodeWithContentDescription("찾을 말이나 주소").performImeAction(); shot("ie-$n-37c"); assertTrue(ie.full)
        c.onNodeWithContentDescription("넣기 닫기").assertDoesNotExist(); hit("오려 오기"); shot("ie-$n-37d"); hit("그만"); hit("작게"); assertFalse(ie.full); shot("ie-$n-37e"); label("노트"); label("넣기 크게 펴기"); shot("ie-$n-37f"); c.runOnIdle { s.notice = null }; settle(); c.onAllNodesWithText("전기 공부").onLast().performClick(); shot("ie-$n-37g"); label("1쪽 펼치기"); shot("ie-$n-37h"); label("쪽 고르기로")
        c.runOnIdle { ie.back() }; settle(); assertFalse(ie.full); assertEquals(Source.NOTE, ie.panel); c.runOnIdle { ie.full = true; ie.panel = null }; assertFalse(ie.full)
    }
    @Test @Config(qualifiers = "ko-rKR-w390dp-h800dp-port-320dpi") fun `휴대폰에서 넣기를 화면 가득 편다`() = fullPanel("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 넣기를 화면 가득 편다`() = fullPanel("t")

    /** 날짜를 꾹 눌러 판에 놓는다 */
    private fun dayDrag(full: Boolean) {
        val s = open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false); ie.panel = Source.CAL; ie.full = full }; settle(); val d = s.today.withDayOfMonth(if (s.today.dayOfMonth > 14) 7 else 21); val a = at("${d.monthValue}월 ${d.dayOfMonth}일 보기").center; val desk = ie.desk; val to = Offset(desk.left + desk.width * .4f, desk.top + desk.height * .7f)
        c.onRoot().performTouchInput { down(a); advanceEventTime(500); moveBy(Offset(2f, 2f)) }; c.mainClock.advanceTimeBy(500); c.waitForIdle(); c.onRoot().performTouchInput { for (k in 1..8) moveTo(a + (to - a) * (k / 8f)) }; shot("ie-t-37day$full"); c.onRoot().performTouchInput { up() }; settle()
        assertTrue(ie.pan.spots.keys.any { ie.now!![it]?.let { t -> t.kind == ThingKind.DATE && t.ref == d.toString() } == true }); assertFalse(ie.full); assertEquals(Source.CAL, ie.panel); shot("ie-t-37dayPut$full")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `날짜를 꾹 눌러 판에 놓는다`() = dayDrag(false)
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `전체 화면에서 날짜를 끌면 패널이 비켜난다`() = dayDrag(true)

    private fun onePanel(n: String) {
        open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false); ie.panel = Source.WRITE }; settle(); label("사진"); assertNull(ie.panel); c.onNodeWithContentDescription("사진 서랍 닫기").assertExists(); c.onNodeWithContentDescription("넣기 닫기").assertDoesNotExist(); shot("ie-$n-37photo")
        label("메모"); assertEquals(Source.WRITE, ie.panel); c.onNodeWithContentDescription("사진 서랍 닫기").assertDoesNotExist(); shot("ie-$n-37back")
    }
    @Test fun `휴대폰에서 사진을 누르면 앞의 패널이 닫힌다`() = onePanel("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 사진을 누르면 앞의 패널이 닫힌다`() = onePanel("t")
    @Test fun `넣기에서 새 노트를 만들고 문서를 불러온다`() {
        open(); c.runOnIdle { ie.open("i1"); ie.turnDesk(false); ie.panel = Source.VIEW }; settle(); hit("문서 불러오기"); val x = org.robolectric.Shadows.shadowOf(c.activity.application).nextStartedActivity ?: org.robolectric.Shadows.shadowOf(c.activity).nextStartedActivity; assertNotNull(x); shot("ie-p-37doc")
        val pdf = java.io.File(c.activity.cacheDir, "sample.pdf"); com.tom_roush.pdfbox.pdmodel.PDDocument().use { d -> repeat(3) { d.addPage(com.tom_roush.pdfbox.pdmodel.PDPage()) }; d.save(pdf) }
        org.robolectric.Shadows.shadowOf(c.activity).receiveResult(x, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(pdf))); settle()
        if (c.onAllNodesWithText("어느 폴더에 넣을까요?").fetchSemanticsNodes().isNotEmpty()) { c.onAllNodesWithText("어느 폴더에 넣을까요?").assertCountEquals(1); shot("ie-p-37folder"); hit("폴더 없이") }
        c.waitUntil(20000) { c.waitForIdle(); c.onAllNodesWithContentDescription("3쪽 펼치기").fetchSemanticsNodes().isNotEmpty() }; assertFalse(ie.deskOn); assertTrue(notes.reader.home); shot("ie-p-37docIn")
        c.runOnIdle { ie.panel = Source.NOTE }; settle(); shot("ie-p-37note"); hit("새 노트"); settle(); assertTrue(ie.deskOn); assertTrue(ie.noteOnly); assertTrue(ie.now!!.desk.note != null)
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `넣기 폭을 끌어서 바꾼다`() {
        val s = open(); c.runOnIdle { s.set(s.prefs.copy(ties = s.prefs.ties.copy(web = true))); ie.open("i1"); ie.panel = Source.NET }; settle(); val a = at("넣기 폭 바꾸기"); val d = ie.camera().density; val way = if (s.prefs.ties.left) 1 else -1
        drag(a.center, a.center + Offset(200 * d * way, 0f)); assertEquals(568f, s.prefs.ties.room.toFloat(), 20f); shot("ie-t-roomy")
    }

    private fun at(t: String) = c.onNodeWithContentDescription(t).fetchSemanticsNode().boundsInRoot
    private fun drag(a: Offset, b: Offset) { c.onRoot().performTouchInput { down(a); repeat(12) { moveTo(a + (b - a) * ((it + 1) / 12f), 16) }; advanceEventTime(300); up() }; settle() }
    private fun wide(ie: IeumState, x: String) = IeumDesk(ie.now!!.things, ie.sizes).size(ie.pan, x)

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `판이 손끝을 따라오고 크기를 바꾸고 점으로 잇는다`() {
        open(); c.runOnIdle { ie.open("i1") }; settle(); val d = ie.camera().density
        // 빈 곳을 밀면 1:1로 따라온다
        val x0 = ie.camera().x; val r = at("이음판"); drag(Offset(r.right - 60 * d, r.top + 500 * d), Offset(r.right - 260 * d, r.top + 500 * d)); assertEquals(-200 * d, ie.camera().x - x0, 26 * d)
        c.runOnIdle { ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 60f, 90f, 1f); ie.sel = "w" }; settle(); shot("ie-t-grips"); val u = ie.camera().unit
        val (w, h) = wide(ie, "w"); var b = at("카드 작업 전 안전 확인")
        // 모서리는 같은 비율, 옆은 가로만
        drag(b.bottomRight, b.bottomRight + Offset(w * u * .5f, h * u * .5f)); wide(ie, "w").let { (a, z) -> assertEquals(w * 1.5f, a, 4f); assertEquals(w / h, a / z, .05f) }; shot("ie-t-big"); assertEquals("원래 크기로", ie.natural("w"))
        b = at("카드 작업 전 안전 확인"); drag(Offset(b.right, b.center.y), Offset(b.right + 80 * u, b.center.y)); wide(ie, "w").let { (a, z) -> assertEquals(w * 1.5f + 80, a, 4f); assertEquals(h * 1.5f, z, 2f) }; assertEquals("원래 비율로", ie.natural("w")); hit("원래 비율로"); wide(ie, "w").let { (a, z) -> assertEquals(w / h, a / z, .05f) }
        c.runOnIdle { ie.undo(); ie.undo(); ie.undo() }; settle(); assertEquals(w, wide(ie, "w").first, .1f); assertTrue(ie.canRedo); c.runOnIdle { ie.redo() }; settle(); assertEquals(w * 1.5f, wide(ie, "w").first, 4f); c.runOnIdle { ie.undo() }; settle()
        // 이음 점을 다른 카드까지 끈다
        c.runOnIdle { ie.sel = "x" }; settle(); b = at("카드 11시까지 끝내기"); val n = ie.pan.lines.size; val to = at("카드 작업 전 안전 확인").center; drag(Offset(b.right + 30 * d, b.center.y), to); assertEquals(n + 1, ie.pan.lines.size); assertTrue("x" to "w" in ie.pan.lines)
        // 선을 눌러 푼다
        val desk = IeumDesk(ie.now!!.things, ie.sizes); val p = desk.wires(ie.pan).first { it.first == "event:d" to "p" }.second.at(.5f); val o = ie.camera().on(p) + at("이음판").topLeft; c.runOnIdle { ie.sel = null; ie.cord = null }; settle(); c.onRoot().performTouchInput { click(o) }; settle(); assertNotNull(ie.cord); shot("ie-t-cord"); hit("이음 풀기"); assertEquals(n, ie.pan.lines.size)
        // 그룹을 키우면 든 것이 함께 커진다
        c.runOnIdle { ie.sel = "g1" }; settle(); b = at("그룹 챙길 것"); val t1 = wide(ie, "todo:t1").first; drag(b.bottomRight, b.bottomRight + Offset(b.width * .5f, b.height * .5f)); assertEquals(t1 * 1.5f, wide(ie, "todo:t1").first, t1 * .08f); shot("ie-t-group"); c.runOnIdle { ie.sel = "g1"; ie.coloring = "g1" }; shot("ie-t-color")
    }

    @Test fun `넣기에서 올가미로 오려 판에 놓는다`() = cut("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 넣기에서 올가미로 오려 판에 놓는다`() = cut("t")
    private fun cut(k: String) {
        open(); c.runOnIdle { ie.open("i1"); ie.panel = Source.NOTE }; settle(); c.onAllNodesWithText("업무 회의").onLast().performClick(); settle(); label("1쪽 펼치기"); c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithContentDescription("오려 올 쪽").fetchSemanticsNodes().isNotEmpty() }
        c.onNodeWithText("이 쪽 통째로").assertExists(); c.onAllNodesWithText("올가미").onLast().performClick(); settle(); assertEquals(kr.itda.ui.ieum.Hand.MOVE, ie.hand); val had = ie.pan.spots.keys.toSet()
        // 쪽이 다 보이지 않아도 끝까지 끌면 따라 내려간다
        val n = c.onNodeWithContentDescription("오려 올 쪽"); val b = n.fetchSemanticsNode().let { it.boundsInRoot to it.size }; val far = b.first.height < b.second.height - 2
        n.performTouchInput { down(Offset(width * .5f, 20f)); for (i in 1..10) moveTo(Offset(width * (.5f + .04f * i), 20f + (b.first.height - 24f) * i / 10), 16) }; repeat(200) { c.mainClock.advanceTimeByFrame() }; c.waitForIdle(); shot("ie-$k-cutting")
        n.performTouchInput { moveTo(Offset(width * .1f, height * .5f), 16); up() }; settle(); shot("ie-$k-cut"); hit("조각 놓기")
        val t = ie.now!!.things.getValue((ie.pan.spots.keys - had).single()); assertTrue(kr.ocrnote.core.note.decodeLoop(t.area!!).size > 3); shot("ie-$k-cut-put")
        if (far) kr.ocrnote.core.note.decodeArea(t.area!!).single().let { assertTrue("${it.y + it.h}", it.y + it.h > 480f) }
    }
    @Test fun `날짜에 묶으면 달력에도 보이고 메모는 판에만 있다`() {
        val s = open(); c.runOnIdle { ie.open("i1"); ie.sel = "p" }; settle(); hit("날짜에 묶기"); assertEquals("p", ie.tying); shot("ie-p-tying"); hit("이날에 묶기"); val iso = "date:${s.today}"; assertTrue(iso in ie.pan); assertTrue(ie.pan.lines.any { it == "p" to iso || it == iso to "p" }); shot("ie-p-tied"); assertEquals(1, ie.ofDate(s.today).size)
        c.runOnIdle { s.tab = 1; s.openDay(s.today, true) }; settle(); shot("ie-p-datecal"); c.onAllNodesWithText("전기설비 점검 준비").onFirst().assertExists()
        // 새 메모는 이 판에만 있고 비우면 사라진다
        val memos = s.memos.size; c.runOnIdle { s.dayOpen = false; s.tab = 4; ie.panel = Source.WRITE }; settle(); shot("ie-p-memos"); hit("＋ 새 메모"); val id = ie.naming!!; c.onNodeWithContentDescription("이름").performTextInput("절연장갑 확인"); hit("저장"); assertEquals("절연장갑 확인", ie.now!![id]!!.text); assertTrue(ie.now!![id]!!.own); assertEquals(memos, s.memos.size); assertEquals(id, Ieum.read("i1", "", ie.now!!.body()).things[id]!!.id)
        c.runOnIdle { ie.sel = id }; settle(); shot("ie-p-memo"); c.onNodeWithText("Home에도").performScrollTo().performClick(); settle(); assertEquals(memos + 1, s.memos.size); assertFalse(id in ie.pan); val t = ie.now!!.things.values.first { ie.title(it) == "절연장갑 확인" }; assertTrue(ie.loose(t)); c.runOnIdle { ie.memoHome(t.id) }; settle(); assertEquals(memos, s.memos.size)
        val n = ie.pan.spots.size; c.runOnIdle { ie.newMemo() }; settle(); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertEquals(n, ie.pan.spots.size)
    }

    @Test fun `휴대폰에서 노트의 펜으로 쓴다`() = ink("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 노트의 펜으로 쓴다`() = ink("t")
    private fun ink(k: String) {
        open(); c.runOnIdle { ie.open("i2") }; settle(); hit("펜"); assertEquals(Hand.PEN, ie.hand); c.runOnIdle { ie.pen!!.finger = true }; shot("ie-$k-pen"); val r = at("이음판"); val d = ie.camera().density
        fun line(x: Float, y: Float) = drag(Offset(r.left + x * d, r.top + y * d), Offset(r.left + (x + 60) * d, r.top + (y + 6) * d))
        val before = ie.pan.spots.size
        line(60f, 260f); assertEquals(before + 1, ie.pan.spots.size); val t = ie.now!!.things.values.first { it.kind == ThingKind.INK }; assertEquals(1, t.lines.size); line(70f, 285f); assertEquals(before + 1, ie.pan.spots.size); assertEquals(2, ie.now!![t.id]!!.lines.size); shot("ie-$k-wrote")
        c.runOnIdle { ie.undo() }; settle(); assertEquals(1, ie.now!![t.id]!!.lines.size); c.runOnIdle { ie.redo() }; settle(); assertEquals(2, ie.now!![t.id]!!.lines.size)
        // 손으로 바꾸면 쓴 것이 한 덩어리로 움직이고 커진다
        hit("손"); val p0 = ie.pan.spots.getValue(t.id); var b = at("카드 손글씨"); drag(b.center, b.center + Offset(0f, 60 * d)); assertTrue(ie.pan.spots.getValue(t.id).y > p0.y + 20); assertEquals(2, ie.now!![t.id]!!.lines.size); c.runOnIdle { ie.sel = t.id }; settle(); shot("ie-$k-inksel"); b = at("카드 손글씨"); val w0 = wide(ie, t.id).first
        drag(b.bottomRight, b.bottomRight + Offset(b.width, b.height)); assertEquals(w0 * 2, wide(ie, t.id).first, w0 * .12f); shot("ie-$k-inkbig")
        // 다시 읽어도 그대로다
        val back = Ieum.read("i2", "", ie.now!!.body()); assertEquals(ie.now!![t.id], back[t.id])
    }

    @Test fun `판의 사진과 글씨를 돌리고 뒤집는다`() = turn("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 판의 사진과 글씨를 돌리고 뒤집는다`() = turn("t")
    private fun turn(k: String) {
        open(); val f = java.io.File(c.activity.filesDir, "photos/ex.jpg"); f.parentFile!!.mkdirs(); android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val g = android.graphics.Canvas(b); g.drawColor(0xFF9EC5D6.toInt()); val q = android.graphics.Paint().apply { color = 0xFFF2C14E.toInt() }; g.drawCircle(110f, 100f, 70f, q); q.color = 0xFF1F2530.toInt(); q.textSize = 90f; g.drawText("예시 사진", 190f, 330f, q); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
        c.runOnIdle { ie.show(listOf(Ieum("i5", "돌리기", made = 3, touched = 9))); ie.open("i5"); ie.turnDesk(false); ie.place(listOf(Thing("ph", ThingKind.PHOTO, "", "photo:ex", ratio = 1.5f)), Pt(90f, 90f)); ie.sel = null; ie.camera().zoom }; settle()
        fun room() = IeumDesk(ie.now!!.things, ie.sizes).room(ie.pan, "ph")!!
        c.runOnIdle { ie.place(listOf(Thing("tx", ThingKind.TEXT, "나란한 글")), Pt(320f, 110f)); ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 60f, 90f, 1f); ie.flash = emptySet(); ie.sel = "ph" }; settle(); shot("sp-$k-0"); val was = room()
        c.onNodeWithText("빼기").assertIsDisplayed(); hit("돌리기"); shot("sp-$k-menu"); hit("오른쪽으로"); assertEquals(90f, ie.now!!["ph"]!!.spin.angle); assertEquals(was.w, room().h, .1f); assertEquals(was.h, room().w, .1f); assertEquals(was.mid.x, room().mid.x, .1f); assertEquals(was.mid.y, room().mid.y, .1f); assertTrue(ie.pan.dims.isEmpty()); shot("sp-$k-right")
        hit("좌우 뒤집기"); assertEquals(kr.ocrnote.core.note.Spin(true, 270f), ie.now!!["ph"]!!.spin); shot("sp-$k-across"); hit("좌우 뒤집기"); hit("왼쪽으로"); assertTrue(ie.now!!["ph"]!!.spin.plain); assertEquals(was, room())
        // 눈금은 끄는 동안 모습만 바꾼다
        val n = ie.now; val d = c.onNodeWithContentDescription("각도"); d.performTouchInput { down(center); repeat(8) { moveBy(Offset(6f * density, 0f)) } }; c.waitForIdle(); assertSame(n, ie.now); assertNotNull(ie.trial); d.performTouchInput { up() }; settle(); assertNull(ie.trial); assertTrue("${ie.now!!["ph"]!!.spin}", ie.now!!["ph"]!!.spin.angle in 10f..25f); shot("sp-$k-dial"); label("앞 메뉴"); shot("sp-$k-tilted")
        c.runOnIdle { ie.goTo(ie.now!!["ph"]!!) }; settle(); shot("sp-$k-look"); c.runOnIdle { ie.big = null; ie.undo() }; settle(); assertTrue(ie.now!!["ph"]!!.spin.plain)
        // 함께 고르면 자리도 함께 돌고, 글은 바로 서 있다
        c.runOnIdle { ie.choose(listOf("ph", "tx")) }; settle(); hit("돌리기"); hit("오른쪽으로"); shot("sp-$k-both"); val a = IeumDesk(ie.now!!.things, ie.sizes); assertEquals(90f, ie.now!!["ph"]!!.spin.angle); assertTrue(a.room(ie.pan, "tx")!!.mid.y > a.room(ie.pan, "ph")!!.mid.y + 100); assertTrue(ie.now!!["tx"]!!.spin.plain)
        // 펜으로 쓴 글씨는 획이 돈다. 네 번 돌리면 처음 자리다
        val ink = Thing("ink", ThingKind.INK, ink = listOf(listOf(0f, 0f, 60f, 0f, 60f, 20f))); c.runOnIdle { ie.edit { i -> i.with(ink).pan(0) { it.copy(spots = it.spots + ("ink" to Pt(100f, 400f))) } }; ie.sel = "ink" }; settle(); fun ir() = IeumDesk(ie.now!!.things, ie.sizes).room(ie.pan, "ink")!!
        val i0 = ir()
        hit("돌리기"); hit("오른쪽으로"); assertEquals(i0.w, ir().h, .3f); assertEquals(i0.h, ir().w, .3f); assertEquals(i0.mid.x, ir().mid.x, .3f); shot("sp-$k-ink"); repeat(3) { hit("오른쪽으로") }; assertEquals(i0.x, ir().x, .5f); assertEquals(i0.y, ir().y, .5f); assertEquals(i0.w, ir().w, .5f)
    }

    @Test fun `카드를 누르면 먼저 크게 보이고 한 번 더 눌러야 고친다`() = look("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 카드를 누르면 먼저 크게 보인다`() = look("t")
    @Test @Config(qualifiers = "ko-rKR-w800dp-h390dp-land-420dpi") fun `눕힌 휴대폰에서 카드를 누르면 먼저 크게 보인다`() = look("l")
    private fun look(k: String) {
        val s = open(); val f = java.io.File(c.activity.filesDir, "photos/ex.jpg"); f.parentFile!!.mkdirs(); android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val g = android.graphics.Canvas(b); g.drawColor(0xFF9EC5D6.toInt()); g.drawCircle(300f, 200f, 120f, android.graphics.Paint().apply { color = 0xFFF2C14E.toInt() }); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
        c.runOnIdle { ie.open("i1"); ie.place(listOf(Thing("ph", ThingKind.PHOTO, "분전함 앞", "photo:ex", ratio = 1.5f)), Pt(40f, 420f)) }; settle(); assertTrue(ie.now!!["ph"] != null)
        fun big() = c.onAllNodesWithContentDescription("크게 보기").fetchSemanticsNodes().size
        fun press(id: String) { val o = ie.camera().on(IeumDesk(ie.now!!.things, ie.sizes).room(ie.pan, id)!!.mid) + ie.desk.topLeft; assertTrue("$id $o ${ie.desk}", ie.desk.contains(o)); c.onRoot().performTouchInput { down(o); advanceEventTime(60); up() }; settle() }
        fun fit() { c.runOnIdle { ie.sel = null; ie.flash = emptySet(); ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 40f, 90f, 1f) }; settle() }
        // 메모. 닫으면 고른 채로 남아 크기를 바꾸거나 이을 수 있다
        fit(); press("memo:n2"); assertEquals(1, big()); assertNull(s.sheet); assertNull(ie.naming); shot("lk-$k-memo"); label("크게 보기 닫기"); assertEquals(0, big()); assertEquals("memo:n2", ie.sel)
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertNull(ie.sel); press("memo:n2"); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertEquals(0, big()); assertEquals("i1", ie.id); fit(); press("q"); c.onRoot().performTouchInput { click(Offset(width * .5f, height * .97f)) }; settle(); assertEquals(0, big()); assertEquals("q", ie.sel)
        // 글을 한 번 더 누르거나 고치기를 눌러야 고친다
        fit(); press("x"); assertEquals(1, big()); hit("고치기"); assertEquals("x", ie.naming); assertEquals(0, big()); c.onNodeWithContentDescription("이름").performTextReplacement("12시까지 끝내기"); hit("저장"); assertEquals("12시까지 끝내기", ie.now!!["x"]!!.text)
        fit(); press("x"); c.onAllNodesWithText("12시까지 끝내기").onLast().performClick(); settle(); assertEquals("x", ie.naming); c.runOnIdle { ie.unname() }; settle()
        fit(); press("memo:n2"); hit("고치기"); assertEquals("n2", (s.sheet as kr.itda.ui.cal.Sheet.MemoEdit).id); shot("lk-$k-edit"); c.runOnIdle { s.sheet = null }; settle()
        for (x in listOf("event:d", "todo:t1", "p", "q", "w", "ph")) { fit(); press(x); assertEquals(x, 1, big()); assertNull(x, s.sheet); assertNull(ie.panel); shot("lk-$k-${x.substringBefore(':')}"); c.runOnIdle { ie.big = null }; settle() }
        // 사진은 두 번 톡톡 치면 더 커진다
        press("ph"); c.onNodeWithContentDescription("큰 그림").performTouchInput { doubleClick(Offset(width * .3f, height * .3f)) }; settle(); assertEquals("250%", c.onNodeWithContentDescription("큰 그림").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription]); shot("lk-$k-zoom"); hit("설명 고치기"); assertEquals("ph", ie.naming); c.runOnIdle { ie.unname() }; settle()
        // 꾹 누르면 고르기만 하고, 그룹도 고르기만 한다
        fit(); val o = ie.camera().on(IeumDesk(ie.now!!.things, ie.sizes).room(ie.pan, "x")!!.mid) + ie.desk.topLeft; c.onRoot().performTouchInput { down(o); advanceEventTime(700); up() }; settle(); assertEquals("x", ie.sel); assertEquals(0, big())
        c.runOnIdle { ie.sel = null }; settle(); c.onNodeWithContentDescription("그룹 챙길 것").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle(); assertEquals("g1", ie.sel); assertEquals(0, big())
        // 도구 줄에서 '누르면 크게'를 끄면 처음에는 고르기만 하고, 한 번 더 눌러야 크게 보인다
        c.runOnIdle { ie.sel = null }; settle(); if (c.onAllNodesWithContentDescription("도구 줄 펴기").fetchSemanticsNodes().isNotEmpty()) label("도구 줄 펴기")
        c.onNodeWithText("누르면 크게").performScrollTo().performClick(); settle(); assertFalse(s.prefs.ties.big); shot("lk-$k-pickset")
        fit(); press("x"); assertEquals("x", ie.sel); assertEquals(0, big()); shot("lk-$k-pick"); c.runOnIdle { ie.press("x") }; settle(); assertEquals(1, big()); c.runOnIdle { ie.big = null; ie.sel = null; s.set(s.prefs.copy(ties = s.prefs.ties.copy(big = true))) }; settle()
        // 마인드맵에서는 고른 가지를 한 번 더 누르면 크게 보인다
        c.runOnIdle { ie.sketch(); ie.adopt() }; settle(); assertTrue(ie.mapOn); fun leaf() = c.onAllNodes(hasContentDescription("가지 펌프 소음", substring = true)).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        leaf(); settle(); assertEquals("memo:n2", ie.sel); assertEquals(0, big()); leaf(); settle(); assertEquals(1, big()); shot("lk-$k-map")
    }

    // ---- 여러 개 고르기와 그룹
    private fun longOn(name: String) { val b = at(name).center; c.onRoot().performTouchInput { down(b); advanceEventTime(700) }; c.mainClock.advanceTimeBy(700); c.waitForIdle(); c.onRoot().performTouchInput { up() }; settle() }
    private fun press(name: String) { val b = at(name).center; c.onRoot().performTouchInput { down(b); up() }; settle() }
    /** 카드들을 둥글게 두른다 */
    private fun rope(vararg names: String, live: String? = null) {
        val l = names.map(::at); val x0 = l.minOf { it.left } - 14; val y0 = l.minOf { it.top } - 14; val x1 = l.maxOf { it.right } + 14; val y1 = l.maxOf { it.bottom } + 14
        val p = listOf(Offset(x0, y0), Offset(x1, y0), Offset(x1, y1), Offset(x0, y1), Offset(x0, y0 + 9))
        c.onRoot().performTouchInput { down(p[0]); p.zipWithNext().take(2).forEach { (a, b) -> for (i in 1..8) moveTo(a + (b - a) * (i / 8f), 16) } }; if (live != null) shot(live)
        c.onRoot().performTouchInput { p.zipWithNext().drop(2).forEach { (a, b) -> for (i in 1..8) moveTo(a + (b - a) * (i / 8f), 16) }; up() }; settle()
    }
    @Test fun `휴대폰에서 올가미로 골라 그룹으로 만든다`() = group("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 올가미로 골라 그룹으로 만든다`() = group("t")
    private fun group(k: String) {
        open(); c.runOnIdle { ie.open("i1") }; settle(); c.runOnIdle { ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 60f, 150f) }; settle()
        // 올가미로 메모와 웹을 두른다
        val memo = "카드 " + ie.title(ie.now!!["memo:n2"]!!); val web = "카드 작업 전 안전 확인"; hit("올가미"); assertEquals(kr.itda.ui.ieum.Hand.LASSO, ie.hand); shot("ie-$k-lasso"); rope(memo, web, live = "ie-$k-roping"); assertEquals(setOf("memo:n2", "w"), ie.many.toSet()); assertEquals(kr.itda.ui.ieum.Hand.MOVE, ie.hand); shot("ie-$k-many")
        // 다른 카드를 누르면 더해지고 또 누르면 빠진다
        press("카드 11시까지 끝내기"); assertEquals(3, ie.many.size); press("카드 11시까지 끝내기"); assertEquals(2, ie.many.size); assertNull(ie.big)
        hit("정렬"); c.onNodeWithText("정렬 · 고른 2장").assertExists(); hit("줄 맞춤"); shot("ie-$k-tidy"); hit("왼쪽"); assertEquals(ie.pan.spots.getValue("memo:n2").x, ie.pan.spots.getValue("w").x); label("창 닫기"); assertEquals(2, ie.many.size); hit("크기"); hit("폭 맞추기"); ie.pan.let { q -> val d = IeumDesk(ie.now!!.things, ie.sizes); assertEquals(d.size(q, "memo:n2").first, d.size(q, "w").first, .1f) }; shot("ie-$k-size"); label("앞 메뉴")
        hit("그룹"); assertNotNull(ie.naming); c.onNodeWithContentDescription("이름").performTextInput("살펴볼 것"); hit("저장"); val g = ie.pan.groups.entries.first { it.key != "g1" }; assertEquals(setOf("memo:n2", "w"), g.value.toSet()); assertEquals("살펴볼 것", ie.now!!.things.getValue(g.key).text); assertEquals(g.key, ie.sel); shot("ie-$k-grouped")
        // 접으면 카드가 숨고 펼치면 돌아온다
        hit("접기"); assertTrue(g.key in ie.pan.shut); c.onAllNodesWithContentDescription(web).assertCountEquals(0); shot("ie-$k-shut"); hit("펼치기"); c.onAllNodesWithContentDescription(web).assertCountEquals(1)
        c.onNodeWithText("줄 서기").performScrollTo(); hit("줄 서기"); assertTrue(g.key in ie.pan.rows); shot("ie-$k-rows"); c.runOnIdle { ie.sel = null }; settle()
        // 줄 서는 그룹에 끌어다 넣으면 줄이 맞는다
        val to = at("그룹 살펴볼 것").let { Offset(it.center.x, it.bottom - 14) }; val from = at("카드 11시까지 끝내기").center; c.onRoot().performTouchInput { down(from); for (i in 1..12) moveTo(from + (to - from) * (i / 12f), 20); up() }; settle()
        assertTrue("x" in ie.pan.groups.getValue(g.key)); assertEquals(1, ie.pan.groups.getValue(g.key).map { ie.pan.spots.getValue(it).x }.toSet().size); shot("ie-$k-ranked")
        assertEquals(ie.now, Ieum.read("i1", ie.now!!.name, ie.now!!.body(), ie.now!!.pinned, null, ie.now!!.made, ie.now!!.touched))
        // 끝낸 뒤에는 누르면 예전처럼 크게 보인다
        c.runOnIdle { ie.sel = null }; settle(); press("카드 점검표 가져오기"); assertNotNull(ie.big)
    }
    @Test fun `휴대폰에서 한꺼번에 잇고 선을 꾸민다`() = wires("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 한꺼번에 잇고 선을 꾸민다`() = wires("t")
    private fun wires(k: String) {
        open(); c.runOnIdle { ie.open("i1") }; settle(); c.runOnIdle { ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 60f, 150f) }; settle()
        val n = ie.pan.lines.size; longOn("카드 11시까지 끝내기"); assertEquals("x", ie.sel); press("카드 작업 전 안전 확인"); press("카드 절연저항은 1MΩ보다 커야 한다"); assertEquals(3, ie.many.size); hit("잇기"); shot("ie-$k-link"); hit("하나에 모두"); shot("ie-$k-star"); press("카드 작업 전 안전 확인"); assertEquals(n + 2, ie.pan.lines.size); assertTrue(ie.pan.lines.containsAll(listOf("w" to "x", "w" to "q")))
        hit("잇기"); c.onNodeWithText("서로 이은 것 풀기").performScrollTo(); hit("서로 이은 것 풀기"); assertEquals(n, ie.pan.lines.size); hit("잇기"); hit("차례대로"); assertEquals(n + 2, ie.pan.lines.size); assertTrue(ie.pan.lines.takeLast(2).all { ie.pan.look(it).arrow }); c.runOnIdle { ie.sel = null }; settle()
        // 선을 눌러 고친다
        val w = IeumDesk(ie.now!!.things, ie.sizes).wires(ie.pan).first { it.first == "event:d" to "p" }; val o = at("이음판").topLeft + ie.camera().on(w.second.at(.5f)); c.onRoot().performTouchInput { down(o); up() }; settle(); assertEquals(w.first, ie.cord); shot("ie-$k-wire")
        hit("굵기 2"); assertEquals(3, ie.pan.look(w.first).w); hit("실선"); hit("화살표"); assertTrue(ie.pan.look(w.first).let { it.dash && it.arrow }); hit("색"); shot("ie-$k-wirecolor"); label("분홍"); assertNotNull(ie.pan.look(w.first).color); label("앞 메뉴"); c.onNodeWithText("이름").performScrollTo(); hit("이름"); shot("ie-$k-wirename"); hit("근거"); assertEquals("근거", ie.pan.look(w.first).name); shot("ie-$k-dressed")
        // 꾹 누르면 같은 쪽 선이 함께 골라진다
        c.runOnIdle { ie.cord = null }; settle(); c.onRoot().performTouchInput { down(o); advanceEventTime(700) }; c.mainClock.advanceTimeBy(700); c.waitForIdle(); c.onRoot().performTouchInput { up() }; settle(); assertTrue("${ie.cords}", ie.cords.size > 1); shot("ie-$k-kin"); val had = ie.pan.lines.size; val m = ie.cords.size
        c.onNodeWithText("이음 풀기").performScrollTo(); hit("이음 풀기"); assertEquals(had - m, ie.pan.lines.size); assertTrue(ie.pan.looks.keys.all { it in ie.pan.lines }); c.runOnIdle { ie.undo() }; settle(); assertEquals(had, ie.pan.lines.size); assertEquals("근거", ie.pan.look(w.first).name)
        // 그룹 둘을 골라 선 하나로
        c.runOnIdle { ie.choose(listOf("q", "w")); ie.bunch(); ie.unname(); ie.choose(listOf("q", "w", "todo:t1", "todo:t2")) }; settle(); hit("잇기"); val z = ie.pan.lines.size; hit("그룹끼리"); assertEquals(z + 1, ie.pan.lines.size); shot("ie-$k-bridge")
    }
    @Test fun `휴대폰에서 겹친 카드를 펼치고 모은다`() = spread("p")
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿에서 겹친 카드를 펼치고 모은다`() = spread("t")
    private fun spread(k: String) {
        open(); c.runOnIdle { ie.open("i1"); ie.edit { i -> i.pan(0) { p -> p.copy(groups = emptyMap(), lines = emptyList(), spots = p.spots.keys.mapIndexed { n, x -> x to Pt(60f + n * 37 % 130, 40f + n * 46) }.toMap()) } }; ie.camera().fit(IeumDesk(ie.now!!.things, ie.sizes).whole(ie.pan), 60f, 150f) }; settle(); val was = ie.pan.spots
        c.onNodeWithText("펼치기").assertDoesNotExist(); hit("올가미"); shot("ie-$k-pile"); hit("펼치기"); val d = IeumDesk(ie.now!!.things, ie.sizes); val r = ie.pan.spots.keys.map { d.room(ie.pan, it)!! }; for (i in r.indices) for (j in 0 until i) assertFalse(r[i].near(r[j], 20f)); shot("ie-$k-open")
        rope("카드 11시까지 끝내기"); assertEquals("x", ie.sel); c.runOnIdle { ie.choose(listOf("x", "q", "w")) }; settle(); hit("그룹"); c.onNodeWithContentDescription("이름").performTextInput("기준"); hit("저장"); assertEquals(kr.itda.ui.ieum.Hand.LASSO, ie.hand); assertNull(ie.sel); shot("ie-$k-again")
        hit("모으기"); assertTrue(ie.pan.home.isEmpty()); assertEquals(1, ie.pan.groups.size); assertEquals(kr.itda.ui.ieum.Hand.MOVE, ie.hand); shot("ie-$k-gathered"); repeat(4) { c.runOnIdle { ie.undo() } }; settle(); assertEquals(was, ie.pan.spots)
    }
}
