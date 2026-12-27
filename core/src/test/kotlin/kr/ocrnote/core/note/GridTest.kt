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

    private val old = "1\tk\t3\t1.8\t2\t1\n1:40.0,2:30.0\n1:60.0,2:60.0\n1/1\t항목"
    @Test fun `예전 표를 그대로 읽고 새 모양은 예전 앱이 건너뛴다`() {
        val a = Grid.decode(old)!!; assertEquals("항목", a.text(0, 0)); assertEquals(GridLook(3, 1.8f, 2, true), a.look); assertTrue(a.styles.isEmpty() && a.spans.isEmpty())
        val b = a.style(Grid.Area(0, 0, 0, 1)) { it.copy(fill = 2, bold = true, align = 1) }.merge(Grid.Area(1, 0, 1, 1)).copy(look = a.look.copy(tone = 3, band = true, open = true))
        assertEquals(b, Grid.decode(b.encode())); assertTrue(b.encode().split('\n').drop(3).filter { it.startsWith("=") }.let { l -> l.size == 3 && l.none { '\t' in it } })
    }
    @Test fun `합치면 글이 이어지고 나누면 풀린다`() {
        val m = g.merge(Grid.Area(0, 0, 1, 1)); assertEquals("항목 역슬래시\\와\n줄", m.text(0, 0)); assertEquals("", m.text(1, 0)); assertEquals(PaperBox(0f, 0f, 120f, 60f), m.box(1, 1)); assertEquals(Grid.Spot(0, 0), m.cell(100f, 50f)); assertTrue(m.hidden(1, 1))
        assertEquals(Grid.Area(0, 0, 2, 2), m.spread(Grid.Area(1, 1, 2, 2))); assertTrue(m.split(Grid.Area(0, 0, 0, 0)).spans.isEmpty())
        // 가로지르는 곳에 넣거나 지우면 풀리고, 비켜난 곳이면 그대로다
        assertTrue(m.addRow(1, 30f).spans.isEmpty()); assertEquals(1, m.addRow(2, 30f).spans.size); assertEquals(1, m.addRow(0, 30f).spans.size); assertTrue(m.drop(false, 1).spans.isEmpty()); assertEquals(1, m.drop(false, 2).spans.size); assertTrue(m.swap(true, 1, 2).spans.isEmpty())
        assertEquals(1, g.merge(Grid.Area(0, 0, 0, 1)).swap(true, 0, 1).spans.size)
    }
    @Test fun `합친 칸의 글은 합친 너비로 줄을 바꾸고 맨 아랫줄만 커진다`() {
        val m = Grid.of("k", 3, 3, 60f, 30f).write(0, 0, "가나다라마바사아자차카타파하".repeat(2)).merge(Grid.Area(0, 0, 1, 1)).grow(need())
        assertEquals(30f, m.rows[0].size); assertEquals(need().height(m, 1), m.rows[1].size, .1f); assertTrue(m.rows[1].size > 30f); assertEquals(30f, m.rows[2].size)
    }
    @Test fun `표 전체를 끌면 줄과 칸이 함께 바뀌고 고르게 맞춘다`() {
        val a = Grid.of("k", 2, 3, 60f, 30f).copy(cols = listOf(Track(1, 40f), Track(2, 60f), Track(3, 80f)))
        a.sized(360f, 120f, 400f, 900f, need()).let { assertEquals(360f, it.width, .1f); assertEquals(120f, it.height, .1f); assertEquals(80f, it.cols[0].size, .1f) }
        a.sized(9000f, 9000f, 400f, 500f, need()).let { assertEquals(400f, it.width, .1f); assertEquals(500f, it.height, .1f) }
        a.sized(1f, 1f, 400f, 500f, need()).let { r -> assertTrue(r.cols.all { it.size >= 26f } && r.rows.all { it.size >= 26f }) }
        assertEquals(1, a.even(false, 0..2, 400f, 900f, need()).cols.map { it.size }.distinct().size); a.even(false, 0..1, 400f, 900f, need()).let { assertEquals(50f, it.cols[0].size); assertEquals(80f, it.cols[2].size) }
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
