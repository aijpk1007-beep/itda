package kr.ocrnote.core.note

import kotlin.math.abs
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HandwritingTest {
    /** 글자마다 획 둘. 폭 14, 사이 5, 낱말 사이 16 */
    private fun line(text: String, y: Float, slope: Float = 0f, x0: Float = 40f, name: String = "a", jump: (Int) -> Float = { 0f }): List<InkBox> { var x = x0
        return text.flatMapIndexed { i, c -> if (c == ' ') { x += 11; emptyList() } else { val b = y + slope * x + jump(i); val h = if (c == '.') 2f else 18f
            listOf(InkBox("$name$i-1", x, b - h, x + 8, b - h / 3), InkBox("$name$i-2", x + 7, b - h * .9f, x + 14, b)).also { x += 19 } } }
    }
    private fun moved(l: List<InkBox>, n: Map<String, Nudge>) = l.map { b -> n[b.id]?.let { val a = it.move(InkPoint(b.left, b.top)); val c = it.move(InkPoint(b.right, b.bottom)); InkBox(b.id, a.x, a.y, c.x, c.y) } ?: b }
    private val lined = Handwriting.rules(Stationery.LINED, 595f, 842f)

    @Test fun `기울여 쓴 줄을 찾아 바로 놓는다`() {
        val l = line("오늘 점검을 했다.", 200f, .06f); val r = Handwriting.row(l)!!
        assertEquals(l.map { it.id }.toSet(), r.ids.toSet()); assertEquals(.06f, r.slope, .01f); assertEquals(3, Handwriting.words(r).size); assertNull(r.rule)
        val bottoms = moved(l, Handwriting.nudges(r)).filter { it.id.endsWith("2") }.dropLast(1).map { it.bottom }
        assertTrue(bottoms.max() - bottoms.min() < 1.2f) { "$bottoms" }; assertEquals(r.level, bottoms[0], 1f)
    }
    @Test fun `낱말 안의 높낮이는 남긴다`() {
        val l = line("가나다라 마바", 200f) { if (it == 1) -3f else if (it > 4) 6f else 0f }; val r = Handwriting.row(l)!!
        val after = moved(l, Handwriting.nudges(r)).filter { it.id.endsWith("2") }.map { it.bottom }
        assertEquals(-3f, after[1] - after[0], 2f); assertEquals(after[0], after[4], 3f)
    }
    @Test fun `위아래 줄과 밑줄과 그림은 건드리지 않는다`() {
        val up = line("윗줄에 쓴 글", 172f, name = "u"); val under = InkBox("under", 38f, 203f, 180f, 205f); val box = InkBox("draw", 300f, 120f, 420f, 230f)
        val r = Handwriting.row(up + under + box + line("아랫줄 글씨", 200f))!!
        assertTrue(r.ids.all { it.startsWith("a") }) { "${r.ids}" }
        assertNull(Handwriting.row(line("글씨", 200f) + box)); assertNull(Handwriting.row(line("글씨 옆", 200f) + under)); assertNull(Handwriting.row(emptyList())); assertNull(Handwriting.row(line("가", 200f)))
    }
    @Test fun `줄 있는 종이에서는 그 줄에 놓는다`() {
        assertEquals(28f, lined[0]); assertTrue(Handwriting.rules(Stationery.BLANK, 595f, 842f).isEmpty())
        val r = Handwriting.row(line("줄에 쓴다", 192f, .03f), lined)!!
        assertEquals(196f, r.rule); assertTrue(r.level in 187f..195f); assertEquals(28f, r.step)
        assertEquals(196f, Handwriting.row(line("줄에 쓴다", 199f), lined)!!.level, 1.01f)
        // 이미 정한 높이가 있으면 이어 쓴 글씨도 거기에 놓는다
        assertEquals(190f, Handwriting.row(line("줄에 쓴다", 192f), lined, 190f)!!.level)
    }
    @Test fun `한 번 맞춘 글씨는 다시 옮기지 않는다`() {
        val l = line("먼저 나중", 200f, .08f); val r = Handwriting.row(l)!!; val done = l.take(4).map { it.id }.toSet()
        assertTrue(Handwriting.nudges(r, done).keys.none { it in done })
    }
    @Test fun `크기를 조금만 고르게 한다`() {
        val l = line("가나다라마", 200f).map { if (it.id.startsWith("a2")) it.copy(top = 200 - (200 - it.top) * 1.5f) else it }; val r = Handwriting.row(l)!!
        val n = Handwriting.nudges(r, even = .3f, align = false); assertEquals(setOf("a2-1", "a2-2"), n.keys); val s = n["a2-1"]!!
        assertTrue(s.scale in .85f..<1f); assertEquals(0f, s.dy); assertEquals(200f, s.move(InkPoint(0f, 200f)).y, .01f)
    }
    /** 가, 노, 각: 자음과 모음이 서로 떨어져 있다. 높이 20 */
    private fun jamo(text: String, x0: Float, b: Float, name: String): List<InkBox> = text.flatMapIndexed { i, c -> val x = x0 + i * 24
        fun box(n: Int, l: Float, t: Float, r: Float, d: Float) = InkBox("$name$i-$n", x + l, b - 20 + t, x + r, b - 20 + d)
        when (c) { '가' -> listOf(box(1, 0f, 2f, 9f, 13f), box(2, 13f, 0f, 14f, 20f), box(3, 14f, 9f, 18f, 9f))
            '노' -> listOf(box(1, 2f, 0f, 14f, 8f), box(2, 8f, 11f, 8.5f, 17f), box(3, 0f, 19f, 17f, 20f))
            else -> listOf(box(1, 0f, 0f, 9f, 8f), box(2, 13f, 0f, 14f, 11f), box(3, 3f, 14f, 14f, 20f)) } }
    @Test fun `떨어진 자모를 글자로 묶고 선은 글자 아래에 있다`() {
        for (text in listOf("노가각노", "각가노가", "노노가각")) {
            val l = jamo(text, 40f, 200f, "a"); val r = Handwriting.row(jamo("가각노가", 40f, 170f, "u") + l)!!
            assertEquals(4, r.glyphs.size) { "$text ${r.glyphs}" }; assertEquals(l.map { it.id }.toSet(), r.ids.toSet()); assertEquals(200f, r.floor, .5f); assertEquals(20f, r.size, 2f)
            // 한 획씩 써 나가도 다 쓴 글자의 아래보다 위로 오지 않는다
            for (n in 3..l.size) Handwriting.row(l.take(n))?.let { assertEquals(200f, it.floor, .5f) { "$text $n" } }
        }
    }
    @Test fun `획이 많아도 빠르다`() {
        val l = (0..9).flatMap { line("오늘도 펌프를 돌려 보았다", 100f + it * 28, name = "r$it") }.takeLast(240); val t = System.nanoTime()
        repeat(50) { Handwriting.row(l) }; val ms = (System.nanoTime() - t) / 50e6; assertTrue(ms < 20) { "$ms" }; assertTrue(abs(Handwriting.row(l)!!.slope) < .01f)
    }
    @Test fun `한 쪽을 줄로 나눈다`() {
        val a = line("첫째 줄 글씨", 100f, name = "a"); val b = line("둘째 줄", 140f, name = "b"); val far = line("옆에 쓴 말", 101f, x0 = 330f, name = "c")
        val under = InkBox("under", 38f, 143f, 180f, 145f); val draw = InkBox("draw", 300f, 300f, 420f, 420f)
        val l = Handwriting.rows(b + under + a + draw + far)
        assertEquals(listOf("a", "c", "b"), l.map { it.ids[0].take(1) }); assertEquals(listOf(0, 0, 1), l.map { it.line })
        assertEquals(a.map { it.id }, l[0].ids); assertEquals(b.map { it.id }, l[2].ids)
        // 글자 하나도 읽는다. 쪽을 꽉 채워 써도 모두 한 번씩만 들어간다
        assertEquals(1, Handwriting.rows(line("가", 100f)).size)
        val full = (1..24).flatMap { line("줄 가득 쓴 글씨가 이어진다", it * 30f, name = "r$it-") }; val rows = Handwriting.rows(full, lined)
        assertEquals(24, rows.size); assertEquals(full.map { it.id }.sorted(), rows.flatMap { it.ids }.sorted())
    }
    @Test fun `후보끼리 이어 붙지 않게 찾는다`() {
        val said = "점검 완료\n정검 완료"
        assertEquals("점검완료\n정검완료", handKey(said)); assertEquals("ㅈㄱㅇㄹ\nㅈㄱㅇㄹ", handInitials(said))
        assertEquals("정검 완료", handLine(said, "정검")); assertEquals("점검 완료", handLine(said, "없는 말"))
    }
    @Test fun `첫 글자부터 안내선 자리를 안다`() {
        val a = line("가", 200f); assertNull(Handwriting.row(a)); val r = Handwriting.first(a)!!
        assertEquals(200f, r.floor, 1f); assertEquals(setOf("a0-1", "a0-2"), r.ids.toSet()); assertNull(r.rule)
        val rule = Handwriting.first(line("가", lined[4] - 3f), lined)!!.rule; assertEquals(lined[4], rule)
        // 첫 획만 있어도, 멀리 떨어진 글씨가 있어도 지금 쓰는 곳이다
        assertEquals(500f, Handwriting.first(a + InkBox("z", 300f, 486f, 312f, 500f))!!.floor)
        // 그림과 점에는 보이지 않는다
        assertNull(Handwriting.first(listOf(InkBox("d", 0f, 0f, 200f, 120f)))); assertNull(Handwriting.first(listOf(InkBox("p", 0f, 0f, 2f, 2f))))
    }
    @Test fun `펜이 닿은 곳의 줄을 고른다`() {
        val gap = lined[1] - lined[0]
        assertEquals(lined[3], Handwriting.under(lined, lined[3] - gap * .7f, gap)); assertEquals(lined[3], Handwriting.under(lined, lined[3] + gap * .1f, gap))
        assertNull(Handwriting.under(lined, lined.last() + gap, gap))
    }
}
