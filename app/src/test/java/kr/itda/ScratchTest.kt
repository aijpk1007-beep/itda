package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.*
import kr.itda.data.BoardTool
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.ieum.Aid
import kr.itda.ui.ieum.IeumState
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TABLET = "ko-rKR-w1280dp-h800dp-land-320dpi"

/** 낙서장, 정렬 창, 고르기, 도구 줄. 자료는 모두 예시다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class ScratchTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var ie: IeumState
    private lateinit var notes: NotesModel
    private fun open(tab: Int = 4, board: Boolean = true, dark: Boolean = false): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        s.set(s.prefs.copy(ties = s.prefs.ties.copy(tools = true)))
        ie = IeumState(s); ie.show(listOf(board())); s.tab = tab; if (board) { ie.open("i1"); ie.turnDesk(false) }
        c.setContent { ItdaTheme(dark) { App(s, notes, ie = ie, time = { s.now }) } }; settle(); return s
    }
    private fun board(): Ieum {
        val l = listOf(Thing.of(ThingKind.EVENT, "d"), Thing.of(ThingKind.MEMO, "n2"), Thing("q", ThingKind.QUOTE, "절연저항은 1MΩ보다 커야 한다"), Thing("a", ThingKind.TEXT, "차단기 내리기"), Thing("b", ThingKind.TEXT, "접지선 확인"), Thing("x", ThingKind.TEXT, "11시까지 끝내기"))
        val pan = Pan("판 1", mapOf("event:d" to Pt(300f, 60f), "memo:n2" to Pt(330f, 330f), "q" to Pt(610f, 300f), "a" to Pt(40f, 260f), "b" to Pt(40f, 380f), "x" to Pt(40f, 60f)), listOf("event:d" to "q", "a" to "b"))
        return l.fold(Ieum("i1", "전기설비 점검 준비", made = 2, touched = 5)) { a, t -> a.with(t) }.pan(0) { pan }
    }
    private fun settle() { repeat(10) { Thread.sleep(25); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun hit(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun label(t: String) { c.onAllNodesWithContentDescription(t).onFirst().performClick(); settle() }
    private fun drag(t: String, x: Float, y: Float) { c.onAllNodesWithContentDescription(t).onFirst().performTouchInput { down(center); repeat(12) { moveBy(Offset(x / 12, y / 12), 16) }; up() }; settle() }
    private fun type(t: String) { c.onNodeWithContentDescription("낙서장에 적기").let { n -> t.forEach { n.performTextInput(it.toString()) } }; settle() }
    /** 노트의 펜으로 낙서장에 한 줄 쓴다 */
    private fun ink() {
        c.runOnIdle { ie.pad.writing = true; notes.scratchPen.finger = true }; settle(); val r = c.onNodeWithContentDescription("낙서장에 적기").fetchSemanticsNode().boundsInRoot; val n = ie.pad.lines.size
        c.onRoot().performTouchInput { down(Offset(r.left + r.width * .2f, r.top + r.height * .3f + 40)); repeat(14) { moveBy(Offset(r.width * .04f, if (it % 2 == 0) 14f else -14f), 16) }; up() }; settle(); settle(); assertEquals(n + 1, ie.pad.lines.size)
        c.runOnIdle { ie.pad.writing = false }; settle(); assertEquals(n + 1, ie.pad.lines.size)
    }

    @Test fun `휴대폰 낙서장에 적고 접고 닫아도 남는다`() = pad("p", 2.625f)
    @Test @Config(qualifiers = TABLET) fun `태블릿 낙서장에 적고 접고 닫아도 남는다`() = pad("t", 2f)
    private fun pad(k: String, d: Float) {
        val s = open(); assertFalse(ie.pad.open); label2("낙서장"); assertTrue(ie.pad.open); shot("sc-$k-empty")
        type("펌프 압력 0.4\n[] 필터 주문\n차단기 확인"); assertEquals("펌프 압력 0.4\n[ ] 필터 주문\n[ ] 차단기 확인", ie.pad.text); ink(); shot("sc-$k-write")
        val at = ie.pad.at; val w = ie.pad.wide; val h = ie.pad.high; drag("낙서장", -10f * d, 60f * d); if (k == "t") drag2(-120f * d, 40f * d)
        drag("낙서장 크기 바꾸기", -40f * d, 70f * d); assertTrue(ie.pad.wide < w); assertTrue(ie.pad.high > h); shot("sc-$k-size"); if (k == "t") assertTrue(ie.pad.at.x < at.x)
        c.runOnIdle { s.tab = 0 }; settle(); c.onNodeWithContentDescription("낙서장에 적기").assertExists(); shot("sc-$k-home")
        label("낙서장 작게 접기"); assertTrue(ie.pad.mini); c.onNodeWithContentDescription("낙서장에 적기").assertDoesNotExist(); shot("sc-$k-mini"); hit("낙서장"); assertTrue(ie.pad.open)
        label("낙서장 닫기"); assertFalse(ie.pad.open); assertEquals("적은 것은 낙서장에 남아 있어요", s.notice?.text); c.runOnIdle { ie.pad.toggle() }; settle(); c.onNodeWithText("펌프 압력 0.4", substring = true).assertExists()
        label("손글씨"); assertTrue(ie.pad.writing); shot("sc-$k-pen"); c.runOnIdle { ie.pad.step(true) }; settle(); assertTrue(ie.pad.lines.isEmpty()); c.runOnIdle { ie.pad.step(false) }; settle(); assertEquals(1, ie.pad.lines.size)
        // 이음 목록에는 나오지 않고, 함께 저장한 것으로 되돌아온다
        assertTrue(ie.all.none { it.id == Ieum.SCRATCH })
    }
    private fun label2(t: String) = hit(t)
    private fun drag2(x: Float, y: Float) { c.onRoot().performTouchInput { val o = Offset((ie.pad.at.x + 60) * 2f, (ie.pad.at.y + 22) * 2f + topInset()); down(o); repeat(12) { moveBy(Offset(x / 12, y / 12), 16) }; up() }; settle() }
    private fun topInset() = 0f

    @Test fun `낙서장을 카드 메모 flow 노트로 보낸다`() {
        val s = open(); hit("낙서장"); type("점검 전 확인\n차단기 내리기"); ink(); label("보내기"); shot("sc-p-send")
        val n = ie.now!!.things.size; hit("판 카드로"); assertEquals(n + 3, ie.now!!.things.size); assertTrue(ie.now!!.things.values.any { it.kind == ThingKind.INK }); shot("sc-p-sent"); hit("그대로 두기"); assertFalse(ie.pad.empty)
        val m = s.memos.size; label("보내기"); hit("메모로"); assertEquals(m + 1, s.memos.size); c.onNodeWithText("글만 비우기").assertExists(); hit("글만 비우기"); assertEquals("", ie.pad.text); assertEquals(1, ie.pad.lines.size)
        type("드라이버 챙기기\n장갑 챙기기"); label("보내기"); hit("flow로"); shot("sc-p-flow"); hit("전기설비 점검"); assertTrue(s.events.single { it.id == "d" }.steps.map { it.text }.containsAll(listOf("드라이버 챙기기", "장갑 챙기기")))
        c.runOnIdle { ie.pad.ask = null; s.back() }; settle()
        if (!ie.pad.open) c.runOnIdle { ie.pad.toggle() }; settle(); label("보내기"); hit("노트로"); c.waitUntil(15000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); ie.pad.ask is kr.itda.ui.ieum.Sending.Done }; settle(); shot("sc-p-note")
        hit("낙서장 비우기"); assertTrue(ie.pad.empty)
    }
    @Test fun `도구 줄에서 고르고 여러 모양으로 정렬한다`() = sort("p")
    @Test @Config(qualifiers = TABLET) fun `태블릿에서 고르고 여러 모양으로 정렬한다`() = sort("t")
    private fun sort(k: String) {
        open(); val was = ie.now!!.pans[0]; hit("고르기"); assertTrue(ie.asking); assertTrue(ie.picking); c.onNodeWithText("0개 고름").assertExists(); shot("so-$k-pick")
        c.runOnIdle { ie.press("a") }; c.runOnIdle { ie.press("b") }; settle(); assertEquals(setOf("a", "b"), ie.chosen.toSet()); shot("so-$k-pick2")
        label("고르기 끝내기"); assertFalse(ie.asking); assertTrue(ie.chosen.isEmpty())
        hit("정렬"); assertEquals(Aid.SORT, ie.aid); c.onNodeWithText("정렬 · 판 전체 6장").assertExists(); shot("so-$k-open")
        for ((n, t) in listOf("바둑판", "옆으로 한 줄", "아래로 한 줄", "둥글게", "나누어 세우기").withIndex()) { hit(t); shot("so-$k-$n"); val desk = IeumDesk(ie.now!!.things, ie.sizes); val l = ie.pan.seen.map { desk.room(ie.pan, it)!! }; for (a in l.indices) for (b in a + 1 until l.size) assertFalse("$t 겹침", l[a].let { m -> l[b].let { n -> m.x < n.x + n.w && n.x < m.x + m.w && m.y < n.y + n.h && n.y < m.y + m.h } }) }
        hit("종류별"); hit("바둑판"); label("한 칸 늘리기"); assertEquals(4, ie.cols); shot("so-$k-kind")
        hit("줄 맞춤"); hit("왼쪽"); assertEquals(1, ie.pan.spots.values.map { it.x }.distinct().size); shot("so-$k-line")
        while (ie.now!!.pans[0] != was && ie.canUndo) { label("정렬 되돌리기") }; assertEquals(was.spots, ie.now!!.pans[0].spots); label("창 닫기"); assertNull(ie.aid)
    }
    @Test fun `도구 줄의 차례를 바꾸고 끈다`() {
        val s = open(); label("도구 줄 고치기"); shot("kt-p"); drag("정렬 옮기기", 0f, -340f); shot("kt-p-moved"); assertEquals(BoardTool.SORT, s.prefs.ties.kit[0].first)
        label("마인드맵 보이기"); assertFalse(s.prefs.ties.kit.single { it.first == BoardTool.MAP }.second); assertEquals(1, c.onAllNodesWithText("마인드맵").fetchSemanticsNodes().size); shot("kt-p-off")
        hit("처음 순서로"); assertEquals(BoardTool.first, s.prefs.ties.kit); label("창 닫기"); c.onNodeWithText("도구 줄 고치기").assertDoesNotExist()
    }
    @Test fun `판에서 카드를 찾아 그리로 간다`() {
        open(); hit("카드 찾기"); c.onNodeWithContentDescription("판에서 찾을 말").performTextInput("접지"); settle(); shot("fi-p"); hit("접지선 확인"); shot("fi-p-go"); assertTrue("b" in ie.flash)
    }
    @Test @Config(qualifiers = TABLET) fun `태블릿의 도구 줄 고치기와 찾기`() { open(); label("도구 줄 고치기"); shot("kt-t"); label("창 닫기"); hit("카드 찾기"); c.onNodeWithContentDescription("판에서 찾을 말").performTextInput("차단"); settle(); shot("fi-t") }
    @Test fun `낙서장은 쓰다 멈추면 저장하고 저장된 것이 쓰던 글을 덮지 않는다`() {
        val kept = ArrayList<Ieum>(); val i = IeumState(Sample.state()) { l, _ -> kept += l }; val k = i.pad; k.write("가"); k.write("가나"); assertTrue(kept.isEmpty()); i.show(emptyList()); assertEquals("가나", k.text)
        k.flush(); k.flush(); assertEquals(1, kept.size); assertEquals(Ieum.SCRATCH, kept[0].id); val x = kept[0]; val back = Ieum.read(x.id, x.name, x.body()); val o = IeumState(Sample.state()); o.show(listOf(back)); assertEquals("가나", o.pad.text); assertTrue(o.all.isEmpty())
        k.clear(); assertTrue(k.empty); assertEquals(2, kept.size)
    }
    @Test fun `어두운 화면의 낙서장과 정렬`() { open(dark = true); hit("낙서장"); type("펌프 압력 0.4\n[]필터 주문"); ink(); label("손글씨"); shot("sc-d-pen"); label("낙서장 닫기"); hit("정렬"); shot("so-d-open") }
    @Test @Config(qualifiers = "ko-rKR-w800dp-h390dp-land-420dpi") fun `눕힌 휴대폰에서도 낙서장과 정렬이 화면 안에 있다`() { open(); hit("낙서장"); type("펌프"); shot("sc-l"); c.onNodeWithContentDescription("낙서장 크기 바꾸기").assertIsDisplayed(); label("낙서장 닫기"); c.runOnIdle { ie.sorting(true) }; settle(); shot("so-l"); c.onNodeWithText("둥글게").performScrollTo().assertIsDisplayed() }
    @Test fun `도구 줄은 모르는 이름을 버리고 새것을 뒤에 둔다`() {
        assertEquals(BoardTool.first, BoardTool.read(null)); val l = BoardTool.read("SORT,-PAD,NOPE,SORT"); assertEquals(listOf(BoardTool.SORT to true, BoardTool.PAD to false), l.take(2)); assertEquals(BoardTool.entries.size, l.size); assertEquals(l, BoardTool.read(BoardTool.write(l)))
    }
}
