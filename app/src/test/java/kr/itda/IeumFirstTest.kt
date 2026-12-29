package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.*
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.ieum.IeumState
import androidx.compose.ui.semantics.getOrNull
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class IeumFirstTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var ie: IeumState
    private val at = 1798000000000L
    private fun open(dark: Boolean = false, fill: Boolean = true): CalState {
        val s = Sample.state(); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; if (fill) NoteSample.fill(notes)
        s.todos = listOf(Todo("t1", "점검표 가져오기", s.today, 840)); if (!fill) s.memos = emptyList()
        if (fill) s.links = listOf(Tie("k1", "study", null, 0, "전기 공부", false, at + 5, eventId = "d"), Tie("k2", "b4", null, 0, "오답 정리", false, at + 4, to = Place("study", null, 0, "전기 공부", false, null)), Tie("k3", "b3", null, 0, "전기설비 점검", false, at + 3, eventId = "d"),
            Tie("k4", "b1", null, 0, "업무 회의", false, at + 2, eventId = "g"), Tie("k5", "study", null, 0, "전기 공부", false, at + 1, eventId = "g"), Tie("k6", "b3", null, 0, "전기설비 점검", false, at, to = Place("study", null, 0, "전기 공부", false, null)))
        ie = IeumState(s); ie.show(if (fill) listOf(big(), small(), papers(), Ieum("e1", "새 이음 3", made = at, touched = at + 90), Ieum("e2", "새 프로젝트 2", made = at, touched = at + 91), Ieum("e3", "봄 나들이", made = at, touched = at + 92),
            Ieum(Ieum.BOX, "모은 것").with(Thing("x9", ThingKind.TEXT, "예비 부품 확인"))) else emptyList()); s.tab = 4
        c.setContent { ItdaTheme(dark) { App(s, notes, ie = ie, time = { s.now }) } }; settle(); return s
    }
    private fun big(): Ieum { val l = listOf(Thing.of(ThingKind.EVENT, "d"), Thing.of(ThingKind.TODO, "t1"), Thing("m", ThingKind.MEMO, "2번 차단기 헐거움"), Thing("p", ThingKind.PAGE, "", "study", null, 0, false, null, "전기 공부"), Thing("g1", ThingKind.GROUP, "챙길 것"))
        return l.fold(Ieum("i1", "전기설비 점검 준비", made = at, touched = at + 50, desk = DeskOf(log = listOf(Did(at, "카드를 놓음"))))) { a, t -> a.with(t) }.pan(0) { Pan("판 1", mapOf("event:d" to Pt(0f, 90f), "todo:t1" to Pt(300f, 60f), "m" to Pt(300f, 160f), "p" to Pt(580f, 20f)), listOf("event:d" to "todo:t1", "event:d" to "m", "todo:t1" to "p"), mapOf("g1" to listOf("todo:t1"))) } }
    private fun small() = listOf(Thing("a", ThingKind.TEXT, "부산"), Thing("b", ThingKind.TEXT, "맛집"), Thing("h", ThingKind.MEMO, "숙소")).fold(Ieum("i2", "부산 여행", made = at, touched = at + 20)) { a, t -> a.with(t) }.pan(0) { it.copy(spots = mapOf("a" to Pt(0f, 60f), "b" to Pt(300f, 0f), "h" to Pt(300f, 110f)), lines = listOf("a" to "b", "a" to "h")) }
    private fun papers() = Ieum("i3", "안전 교육 준비", made = at, touched = at + 10, desk = DeskOf(items = listOf(DeskItem("study", false, "전기 공부"), DeskItem("b4", false, "오답 정리"))))
    private fun settle() { repeat(12) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    /** 줄 나눔을 막는 글자가 섞여 있어도 찾는다 */
    private fun all(t: String) = c.onAllNodes(androidx.compose.ui.test.SemanticsMatcher(t) { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { it.text.replace("\u2060", "") == t } == true }, useUnmergedTree = true)
    private fun text(t: String) = all(t).onFirst()
    private fun hit(t: String) { text(t).performScrollTo().performClick(); settle() }
    private fun dot(t: String) = c.onNodeWithContentDescription(t)

    @Test fun `마지막에 하던 이음이 맨 위에 있고 책상이나 판으로 바로 간다`() {
        open(); shot("if-p-top"); text("이어 하기").assertExists(); all("전기설비 점검 준비").assertCountEquals(1)
        hit("판"); assertEquals("i1", ie.now!!.id); assertFalse(ie.deskOn); c.runOnIdle { ie.close() }; settle(); hit("책상"); assertTrue(ie.deskOn)
    }
    @Test fun `비어 있는 이음은 접어 두고 한꺼번에 지웠다가 되돌린다`() {
        val s = open(); all("새 이음 3").assertCountEquals(0); text("봄 나들이").assertExists()
        hit("비어 있는 이음 2개"); text("모두 휴지통으로").performScrollTo(); shot("if-p-empty"); hit("모두 휴지통으로"); assertEquals(setOf("e1", "e2"), ie.gone.map { it.id }.toSet()); all("비어 있는 이음 2개").assertCountEquals(0)
        c.runOnIdle { s.notice!!.undo!!() }; settle(); assertTrue(ie.gone.isEmpty())
    }
    @Test fun `이음 지도의 동그라미를 누르면 이어진 것이 나온다`() {
        val s = open(); text("최근에 이은 것").performScrollTo(); shot("if-p-map")
        dot("오답 정리, 노트, 이어진 것 1개").performScrollTo().performClick(); settle(); text("전기 공부").assertExists(); shot("if-p-map2")
        dot("여행 계획, 노트, 이어진 것 0개").performScrollTo().performClick(); settle(); hit("잇기"); assertTrue(s.sheet is Sheet.PlaceBook)
    }
    @Test fun `최근에 이은 것은 넷만 보이고 더 볼 수 있다`() { open(); hit("6개까지 보기"); shot("if-p-recent"); all("6개까지 보기").assertCountEquals(0) }
    @Test fun `아무것도 없으면 시작하는 단추와 안내만 보인다`() { open(fill = false); shot("if-p-none"); all("이어 하기").assertCountEquals(0); all("이음 지도").assertCountEquals(0); hit("새 프로젝트"); assertEquals(1, ie.live.size) }
    @Test fun `어두운 화면`() { open(true); shot("if-d-top"); text("최근에 이은 것").performScrollTo(); shot("if-d-map") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿은 두 칸이다`() { open(); shot("if-t"); dot("오답 정리, 노트, 이어진 것 1개").performClick(); settle(); shot("if-t2") }
    @Test @Config(qualifiers = "ko-rKR-w600dp-h960dp-port-320dpi") fun `작은 태블릿을 세우면 한 칸이다`() { open(); shot("if-m") }
}
