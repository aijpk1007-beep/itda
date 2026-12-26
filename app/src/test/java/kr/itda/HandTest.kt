package kr.itda

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.data.*
import kr.ocrnote.scan.HandEar
import kr.ocrnote.ui.note.HandWork
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 손글씨 읽기. 구글의 읽는 부분은 흉내 내고, 그 둘레를 시험한다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi")
class HandTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private val hover = kr.ocrnote.ui.note.HoverButton()
    private class Fake : HandEar { var had = false; var fetched = 0; var broken = false; var reads = 0; var said: (Float) -> List<String> = { y -> if (y < 110) listOf("설비 정검", "설비 점검") else listOf("내일 회의", "내일 희의") }
        override suspend fun have() = had
        override suspend fun fetch() { fetched++; if (broken) throw java.io.IOException(); had = true }
        override suspend fun read(ink: List<List<InkPoint>>, width: Float, height: Float): List<String> { reads++; return said(ink.flatten().minOf { it.y }) } }
    private val ear = Fake()
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun wait(what: () -> Boolean) { c.waitUntil(15000) { c.waitForIdle(); c.mainClock.advanceTimeBy(200); org.robolectric.shadows.ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(20); what() }; settle() }

    /** 가 비슷한 글자들. 줄은 24 높이다 */
    private fun word(l: String, name: String, n: Int, x0: Float, y: Float) = (0 until n).flatMap { i -> val x = x0 + i * 24 + if (i >= 2) 12 else 0; val d = if (i == 1) 3f else 0f
        listOf(listOf(x to y + 2 + d, x + 9 to y + 2 + d, x + 7 to y + 14 + d), listOf(x + 13 to y + d, x + 13 to y + 20 + d), listOf(x + 13 to y + 9 + d, x + 18 to y + 9 + d)).mapIndexed { k, s ->
            Stroke(id = "$name$i$k", layerId = l, z = 10 + i * 3 + k, tool = InkTool.PEN, color = 0xff2f62c4.toInt(), width = 2f, points = InkPoints(s.map { InkPoint(it.first, it.second, dt = 10) })) } }
    private fun open(): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]; notes.hand.ear = ear; NoteSample.fill(notes)
        val note = Note(id = "hand", title = "손글씨", updatedAt = NoteSample.study.updatedAt + 1000, paper = Paper.LINED)
        val base = Sheet(Page(noteId = note.id, position = 0, paper = Paper.LINED)); val l = base.activeId
        runBlocking(Dispatchers.IO) { notes.store.save(Document(note, listOf(base.copy(strokes = word(l, "a", 4, 60f, 88f) + word(l, "b", 4, 60f, 144f) + Stroke(id = "draw", layerId = l, z = 90, tool = InkTool.PEN, color = 0xff222222.toInt(), width = 2f, points = InkPoints(listOf(InkPoint(300f, 90f), InkPoint(420f, 230f), InkPoint(300f, 230f), InkPoint(300f, 90f)))))))) }
        c.setContent { ItdaTheme { androidx.compose.runtime.CompositionLocalProvider(kr.ocrnote.ui.note.LocalHover provides hover) { App(s, notes) { s.now } } } }
        settle(); c.runOnIdle { s.tab = 2; notes.openBook("hand") }; c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy }; settle(); return s
    }
    private fun pen(at: List<Offset>) { c.runOnIdle {
        val t = SystemClock.uptimeMillis(); val who = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        for (i in 0..at.size) { val p = at[minOf(i, at.lastIndex)]
            val e = MotionEvent.obtain(t, t + i * 8L, if (i == 0) MotionEvent.ACTION_DOWN else if (i == at.size) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE, 1, arrayOf(who), arrayOf(MotionEvent.PointerCoords().apply { x = p.x; y = p.y; pressure = .6f }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            c.activity.window.decorView.dispatchTouchEvent(e); e.recycle() }
    } }
    private fun paper(): (Float, Float) -> Offset { val b = c.onNodeWithTag(sheet().page.id).fetchSemanticsNode().boundsInRoot; val o = c.onNodeWithTag(sheet().page.id).fetchSemanticsNode().positionInRoot; val k = c.onNodeWithTag(sheet().page.id).fetchSemanticsNode().size.width / sheet().page.width; assertTrue(b.width > 0); return { x, y -> o + Offset(x, y) * k } }
    private fun sheet() = notes.document!!.sheets[0]
    private fun lasso() { val at = paper(); c.onNodeWithContentDescription("올가미").performClick(); settle(); pen(listOf(at(40f, 76f), at(440f, 76f), at(440f, 250f), at(40f, 250f), at(40f, 76f))); settle() }
    private fun ready() { c.runOnIdle { notes.hand.agree() }; wait { notes.hand.pack == HandWork.Pack.READY } }

    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-420dpi") fun `묻고 나서만 자료를 받고 전에 쓴 손글씨를 찾는다`() {
        val s = open(); assertEquals(0, ear.fetched); assertEquals(HandWork.Pack.ASK, notes.hand.pack); assertEquals(0, ear.reads)
        c.runOnIdle { s.finding.word = "점검"; s.find = 2 }; settle(); shot("hand-ask"); assertEquals(0, ear.fetched)
        ear.broken = true; c.onAllNodesWithText("받기").onFirst().performClick(); wait { notes.hand.pack == HandWork.Pack.FAILED }; shot("hand-fail")
        ear.broken = false; c.onAllNodesWithText("다시 받기").onFirst().performClick(); wait { notes.hand.pack == HandWork.Pack.READY && notes.hand.left == 0 && notes.hand.turn > 0 }
        // 두 번째 후보에만 있는 말도 찾는다
        wait { c.onAllNodesWithText("설비 점검", substring = true).fetchSemanticsNodes().isNotEmpty() }; shot("hand-found")
        c.onAllNodesWithText("설비 점검", substring = true).onFirst().performClick(); wait { notes.editingBook && !notes.busy }; shot("hand-open")
        // 다 읽은 뒤에는 다시 읽지 않는다
        val n = ear.reads; c.runOnIdle { notes.flush() }; settle(); assertEquals(n, ear.reads)
    }

    @Test fun `노트에서 찾으면 손글씨에 표시가 난다`() {
        open(); ready(); wait { notes.hand.turn > 0 }; c.onAllNodesWithContentDescription("더보기").onFirst().performClick(); settle(); c.onNodeWithText("찾기").performClick(); settle()
        c.onAllNodes(hasSetTextAction()).onLast().performTextInput("회의"); wait { c.onAllNodesWithText("1/1").fetchSemanticsNodes().isNotEmpty() }; shot("hand-notefind")
    }

    @Test fun `고른 손글씨를 후보에서 골라 글자로 바꾸고 되돌린다`() {
        open(); lasso(); assertEquals(25, notes.pickedCount.second); shot("hand-lasso"); c.onNodeWithText("더보기").performClick(); settle(); shot("hand-more"); c.onNodeWithText("글자로 바꾸기").performClick(); settle(); shot("hand-text-ask")
        c.onNodeWithText("받기").performClick(); wait { c.onAllNodesWithContentDescription("후보 설비 점검").fetchSemanticsNodes().isNotEmpty() }; shot("hand-text")
        c.onNodeWithContentDescription("후보 설비 점검").performClick(); settle(); c.onNodeWithText("바꾸기").performClick(); settle(); shot("hand-text-done")
        assertEquals(listOf("draw"), sheet().strokes.map { it.id }); val e = sheet().elements.single(); assertEquals("설비 점검\n내일 회의", e.text); assertEquals(60f, e.x, 2f); assertTrue("${e.textScale}", e.textScale in .7f..1.4f)
        c.onNodeWithContentDescription("실행 취소").performClick(); settle(); assertEquals(25, sheet().strokes.size); assertTrue(sheet().elements.isEmpty())
    }

    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-420dpi") fun `휴대폰에서도 글자로 바꾸고 글씨를 정리한다`() {
        open(); c.onNodeWithContentDescription("펜으로 쓰기").performClick(); settle(); c.onNodeWithContentDescription("전체 너비로").performClick(); repeat(3) { settle() }; val at = paper(); c.onNodeWithContentDescription("올가미").performClick(); settle(); pen(listOf(at(45f, 76f), at(190f, 76f), at(190f, 176f), at(45f, 176f), at(45f, 76f))); settle(); shot("hand-p-lasso")
        c.onNodeWithText("더보기").performClick(); settle(); c.onNodeWithText("글씨 정리").performClick(); settle(); shot("hand-p-tidy"); val was = sheet().strokes.associateBy { it.id }
        fun low(name: String) = sheet().strokes.first { it.id == name }.points.samples.maxOf { it.y }
        assertEquals(3f, low("a11") - low("a01"), .1f); c.onNodeWithText("크기도 고르게").performClick(); settle(); shot("hand-p-tidied")
        assertNotEquals(was, sheet().strokes.associateBy { it.id }); assertEquals(24, sheet().strokes.count { it.id != "draw" })
        assertTrue("${low("a01")} ${low("b01")}", listOf("a01", "b01").all { low(it) % 28f in 18f..28f })
        c.onNodeWithContentDescription("실행 취소").performClick(); settle(); assertEquals(was, sheet().strokes.associateBy { it.id })
    }

    @Test fun `글로 쓸 때 S펜으로 쓰면 글자로 들어간다`() {
        open(); val at = paper(); c.onNodeWithContentDescription("글로 쓰기").performClick(); settle(); shot("hand-type-off"); c.onNodeWithContentDescription("S펜으로 글자 쓰기").performClick(); settle(); shot("hand-type-ask")
        c.onNodeWithText("받기").performClick(); wait { notes.hand.pack == HandWork.Pack.READY }; c.onNodeWithText("시작").performClick(); settle()
        val ink = sheet().strokes.size; ear.said = { listOf("오늘", "오눌") }
        fun write(x: Float, y: Float) { for (s in word("", "w", 2, x, y)) pen(s.points.samples.map { at(it.x, it.y) }) }
        write(60f, 300f); shot("hand-type-ink"); wait { sheet().elements.any { it.text == "오늘" } }; shot("hand-type"); assertEquals(ink, sheet().strokes.size); assertTrue(notes.writing)
        c.onNodeWithContentDescription("후보 오눌").performClick(); settle(); assertEquals("오눌", sheet().elements.single().text)
        // 바로 붙여 쓰면 붙고, 떨어져 쓰면 띄운다
        ear.said = { listOf("은") }; write(112f, 300f); wait { sheet().elements.single().text.endsWith("은") }; assertEquals("오눌은", sheet().elements.single().text)
        ear.said = { listOf("비번") }; write(230f, 300f); wait { sheet().elements.single().text.endsWith("비번") }; assertEquals("오눌은 비번", sheet().elements.single().text)
        // 끄면 예전처럼 펜으로 바뀐다
        c.onNodeWithContentDescription("S펜으로 글자 쓰기").performClick(); settle(); write(60f, 400f); settle(); assertFalse(notes.writing); assertTrue(sheet().strokes.size > ink)
    }
}
