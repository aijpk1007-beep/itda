package kr.ocrnote.ui.note

import android.util.Base64
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 낙서장의 손글씨를 새 노트의 쪽에 옮긴다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LaidTest {
    private val page = Page(noteId = "n", position = 0, paper = Paper.BLANK)
    private fun line(id: String, x: Float, y: Float, wide: Float = 60f) = BoardPen.Line(id, x, y, "PEN|-16777216|2.0|" + Base64.encodeToString(encodeInk(InkPoints(listOf(InkPoint(0f, 0f), InkPoint(wide / 2, 8f), InkPoint(wide, 0f)))), Base64.NO_WRAP), FloatArray(0), listOf(x, y), 0)
    private fun Stroke.box() = inkBounds(points.samples, 0f)

    @Test fun `글 아래에서 시작하고 사이는 그대로다`() {
        val text = Element(id = "t", layerId = Sheet(page).activeId, z = 1, type = BlockType.TEXT, x = 28f, y = 40f, w = 300f, h = 100f, text = "글"); val out = BoardPen.laid(listOf(Sheet(page).copy(elements = listOf(text))), listOf(line("a", 30f, 200f), line("b", 30f, 240f)))
        assertEquals(1, out.size); val l = out[0].strokes; assertEquals(2, l.size); assertTrue(l.all { it.box().y >= 140f }); assertEquals(40f, l[1].box().y - l[0].box().y, .5f); assertTrue(l.map { it.id }.none { it == "a" || it == "b" })
    }
    @Test fun `넓으면 줄이고 길면 다음 쪽으로 간다`() {
        val out = BoardPen.laid(listOf(Sheet(page)), listOf(line("a", 0f, 0f, page.width * 2), line("b", 0f, page.height * 1.5f), line("c", 0f, page.height * 2.6f)))
        assertTrue(out.size >= 2); assertEquals(3, out.sumOf { it.strokes.size }); out.forEach { s -> s.strokes.forEach { val b = it.box(); assertTrue(b.x >= 0 && b.x + b.w <= page.width && b.y >= 0 && b.y + b.h <= page.height) } }; assertEquals(out.indices.toList(), out.map { it.page.position })
    }
    @Test fun `읽을 수 없는 획은 건너뛴다`() = assertEquals(0, BoardPen.laid(listOf(Sheet(page)), listOf(BoardPen.Line("x", 0f, 0f, "PEN|1", FloatArray(0), listOf(0f, 0f), 0))).sumOf { it.strokes.size })

    @Test fun `둘러 고른 글씨도 함께 돌고 쪽을 벗어나지 않는다`() {
        val a = Stroke(id = "a", layerId = "l", z = 1, tool = InkTool.PEN, color = -1, width = 2f, points = InkPoints(listOf(InkPoint(10f, 20f), InkPoint(110f, 20f)))); val b = Element(id = "t", layerId = "l", z = 2, type = BlockType.TEXT, x = 10f, y = 30f, w = 40f, h = 10f, text = "글"); val p = Element(id = "p", layerId = "l", z = 3, type = BlockType.IMAGE, x = 60f, y = 30f, w = 50f, h = 20f, imagePath = "one", angle = 30f)
        val r = Picked(listOf(a), listOf(b, p)).spun(Spin.RIGHT, 595f, 842f); val s = r.strokes[0].points.samples; assertEquals(s[0].x, s[1].x, .01f); assertEquals(100f, s[1].y - s[0].y, .01f); assertEquals(40f, r.elements[0].w); assertEquals(0f, r.elements[0].angle); assertEquals(120f, r.elements[1].angle); assertTrue(r.bounds.x >= -.01f && r.bounds.y >= -.01f)
        val f = Picked(listOf(a), listOf(p)).spun(Spin.ACROSS, 595f, 842f, mapOf("one" to "two")); assertEquals("two", f.elements[0].imagePath); assertEquals(330f, f.elements[0].angle); assertTrue(f.strokes[0].points.samples.let { it[0].x > it[1].x })
        assertFalse(Picked(elements = listOf(b)).turns); assertTrue(Picked(listOf(a), listOf(b)).turns)
    }
}
