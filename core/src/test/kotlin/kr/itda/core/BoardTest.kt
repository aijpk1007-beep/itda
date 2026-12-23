package kr.itda.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoardTest {
    private val size = { id: String -> if (id == Board.FLOW) 230f to 300f else 230f to 190f }
    private fun apart(b: Board) = b.spots.entries.toList().let { l -> l.indices.all { i -> l.indices.all { j ->
        val (a, s) = l[i]; val (c, t) = l[j]
        i == j || s.x + s.w <= t.x || t.x + t.w <= s.x || s.y + size(a).second <= t.y || t.y + size(c).second <= s.y
    } } }

    @Test fun `가지런히 놓으면 겹치지 않는다`() {
        for (n in 1..9) { val b = Board("e").sorted(List(n) { "t$it" } + Board.FLOW, size); assertEquals(n + 1, b.spots.size); assertTrue(apart(b)); assertTrue(b.spots.values.all { it.x + it.w < Board.WIDTH }) }
    }
    @Test fun `새 카드는 빈자리에 놓인다`() {
        var b = Board("e").sorted(List(5) { "t$it" }, size)
        repeat(6) { n -> b = b.put("n$n", b.free(210f, 190f, b.spots.map { (k, s) -> floatArrayOf(s.x, s.y, s.w, size(k).second) })) }
        assertTrue(apart(b))
    }
    @Test fun `선은 한 번 더 고르면 지워지고 저장했다 읽어도 같다`() {
        val b = Board("e").sorted(listOf("a", "b"), size).line("a", "b")
        assertEquals(1, b.lines.size); assertEquals(b, Board.read("e", b.spotText(), b.lineText()))
        assertTrue(b.line("b", "a").lines.isEmpty()); assertEquals(b, b.line("a", "a"))
        assertEquals(Board("e"), Board.read("e", "", ""))
    }
}
