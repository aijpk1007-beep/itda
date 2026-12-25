package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

class GridTest {
    private fun need(ink: Map<String, Pair<Float, Float>> = emptyMap()) = CellNeed(1f, ink, { t, w -> wrapCell(t, w) { 15f }.size }, { t -> t.split(' ').maxOf { it.length * 15f } })
    private val g = Grid.of("k", 3, 3, 60f, 30f).write(0, 0, "항목").write(1, 0, "역슬래시\\와\n줄").write(2, 2, "끝")

    @Test fun `저장하고 읽으면 같고 깨진 것은 읽지 않는다`() {
        assertEquals(g, Grid.decode(g.encode())); assertEquals("항목\n역슬래시\\와\n줄\n끝", g.words())
        for (bad in listOf("", "2\tk", "1\tk\t0\t1\t1\t1\n1:NaN\n1:3", "1\tk\t0\t1\t1\t1\n1:3,1:4\n1:3")) assertNull(Grid.decode(bad))
    }
    @Test fun `옮기고 넣고 지워도 글은 제 칸을 따라간다`() {
        val a = g.swap(true, 0, 2); assertEquals("항목", a.text(2, 0)); assertEquals("끝", a.text(1, 2))
        val b = g.swap(false, 2, 0); assertEquals("끝", b.text(2, 0)); assertEquals("항목", b.text(0, 1))
        val c = g.addRow(1, 36f); assertEquals("", c.text(1, 0)); assertEquals("끝", c.text(3, 2)); assertEquals(4, c.rows.map { it.id }.distinct().size)
        val d = g.drop(true, 0); assertEquals(2, d.texts.size); assertEquals(null, d.find(g.name(0, 0)))
    }
    @Test fun `밀어 넣으면 빈 줄과 칸만 없어진다`() {
        assertEquals(2, g.write(2, 2, "").rowsTo(1, 900f, need()).rows.size); assertEquals(3, g.rowsTo(1, 900f, need()).rows.size)
        assertEquals(1, g.write(2, 2, "").colsTo(1, 900f, need()).cols.size)
        val ink = need(mapOf(g.name(2, 1) to (40f to 20f))); assertEquals(2, g.write(2, 2, "").colsTo(1, 900f, ink).cols.size)
        assertEquals(5, g.rowsTo(9, 150f, need()).rows.size)
    }
    @Test fun `쪽이 차면 다른 칸을 줄이고 더 못 줄이면 넣지 않는다`() {
        val full = g.colsTo(6, 200f, need()); assertEquals(200f, full.width, 1f); assertTrue(full.cols.size in 4..6)
        for (c in full.cols.indices) assertTrue(full.cols[c].size >= minOf(60f, need().width(full, c)) - .5f)
        assertEquals(3, Grid.of("k", 1, 3, 26f, 30f).colsTo(4, 78f, need()).cols.size); assertNull(Grid.of("k", 1, 3, 26f, 30f).addCol(1, 78f, need()))
    }
    @Test fun `선을 끌면 옆 칸과 나눠 갖고 글씨보다 좁아지지 않는다`() {
        val n = need(mapOf(g.name(1, 1) to (50f to 20f)))
        g.edge(0, 40f, 400f, n).let { assertEquals(g.width, it.width, .1f); assertEquals(53f, it.cols[1].size, .1f) }
        assertEquals(64f + 14f, g.edge(0, -50f, 400f, need()).cols[0].size.coerceAtLeast(78f), 20f)
        assertEquals(400f, g.edge(2, 900f, 400f, n).width, .1f); assertEquals(500f, g.floor(0, 9000f, 500f, n).height, .1f)
    }
    @Test fun `글이 길거나 글씨가 넘치면 그 줄만 커진다`() {
        val n = need(mapOf(g.name(2, 0) to (10f to 44f))); val a = g.write(1, 1, "가나다라마바사아자차").grow(n)
        assertEquals(30f, a.rows[0].size); assertTrue(a.rows[1].size > 60f); assertEquals(48f, a.rows[2].size)
    }
    @Test fun `내 표로 두면 고른 글만 남는다`() {
        assertEquals(setOf("항목"), g.blank(true, false).texts.values.toSet()); assertEquals(2, g.blank(false, true).texts.size); assertEquals(0, g.blank(false, false).texts.size)
    }

    private val rnd = Random(7)
    private fun line(vararg p: Pair<Float, Float>, shake: Float = 2f) = p.toList().zipWithNext().flatMap { (a, b) -> (0..20).map { InkPoint(a.first + (b.first - a.first) * it / 20 + rnd.nextFloat() * shake, a.second + (b.second - a.second) * it / 20 + rnd.nextFloat() * shake) } }
    private val frame = line(50f to 50f, 290f to 53f, 288f to 170f, 52f to 168f, 50f to 52f)

    @Test fun `네모에 줄을 그으면 표로 읽는다`() {
        val t = findTable(listOf(frame, line(130f to 48f, 132f to 171f), line(210f to 50f, 208f to 168f), line(48f to 110f, 292f to 108f)), 1f)!!
        assertEquals(3, t.cols.size); assertEquals(2, t.rows.size); assertEquals(1, t.cols.distinct().size); assertEquals(4, t.used.size)
        // 네 변을 따로 그어도 된다
        val four = listOf(line(50f to 50f, 290f to 50f), line(50f to 170f, 290f to 170f), line(50f to 50f, 50f to 170f), line(290f to 50f, 290f to 170f), line(120f to 50f, 120f to 170f))
        findTable(four, 1f)!!.let { assertEquals(2, it.cols.size); assertEquals(2, it.cols.distinct().size); assertEquals(1, it.rows.size) }
        // 쪽 크기가 달라도 같은 모양이면 같다
        assertNotNull(findTable(four.map { s -> s.map { InkPoint(it.x * 1.65f, it.y * 1.65f) } }, 1.65f))
    }
    @Test fun `네모만 있거나 글씨이거나 떨어져 있으면 표가 아니다`() {
        assertNull(findTable(listOf(frame), 1f)); assertNull(findTable(listOf(line(50f to 50f, 290f to 50f), line(50f to 90f, 290f to 90f)), 1f))
        val word = line(70f to 70f, 80f to 90f, 95f to 65f, 100f to 92f); assertFalse(ruled(word, 1f)); assertNull(findTable(listOf(frame, line(130f to 48f, 132f to 171f), word), 1f))
        assertNull(findTable(listOf(frame, line(500f to 48f, 502f to 171f)), 1f)); assertNull(findTable(listOf(line(50f to 50f, 200f to 200f), line(200f to 50f, 50f to 200f)), 1f))
        assertNull(findTable(emptyList(), 1f))
        // 안에 쓴 글씨는 표를 이루는 획에 들지 않는다
        val t = findTable(listOf(frame, word, line(130f to 48f, 132f to 171f), line(48f to 110f, 292f to 108f)), 1f)!!; assertFalse(1 in t.used)
    }
}
