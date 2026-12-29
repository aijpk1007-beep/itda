package kr.itda.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class TieMapTest {
    private fun names(n: Int) = (0 until n).associate { "n$it" to (KnotKind.entries[it % 4] to "이름 $it") }
    private val ties = listOf(0 to 1, 0 to 2, 0 to 4, 0 to 5, 2 to 5, 2 to 3, 3 to 6, 1 to 4, 0 to 6).map { "n${it.first}" to "n${it.second}" }

    @Test fun `많이 이어진 것이 크고 안 이은 것은 가장 작다`() {
        val m = TieMap(names(10), ties); assertEquals(10, m.dots.size); assertEquals(5, m["n0"]!!.near.size); assertEquals(m.dots.maxOf { it.r }, m["n0"]!!.r); assertEquals(12f, m["n9"]!!.r); assertTrue(m["n9"]!!.near.isEmpty())
    }
    @Test fun `화면 안에 놓고 서로 겹치지 않으며 언제나 같은 자리다`() {
        val m = TieMap(names(10), ties); assertEquals(m.dots, TieMap(names(10), ties).dots)
        m.dots.forEach { assertTrue(it.x in 40f..TieMap.W - 40 && it.y in 30f..TieMap.H - 40, "$it") }
        for (a in m.dots) for (b in m.dots) if (a.id < b.id) assertTrue(abs(a.x - b.x) > 56 || abs(a.y - b.y) > 40, "${a.name} ${b.name} ${a.x},${a.y} ${b.x},${b.y}")
    }
    @Test fun `열 개까지만 보이고 안 이은 것은 셋까지 섞는다`() {
        val many = (1 until 20).map { "n0" to "n$it" }; val m = TieMap(names(30), many); assertEquals(10, m.dots.size); assertEquals(3, m.dots.count { it.near.isEmpty() }); assertEquals("n0", m.dots[0].id)
    }
    @Test fun `같은 것을 두 번 이어도 줄은 하나고 모르는 것은 뺀다`() {
        val m = TieMap(names(2), listOf("n0" to "n1", "n1" to "n0", "n0" to "x", "n0" to "n0")); assertEquals(1, m.lines.size); assertEquals(listOf("n1"), m["n0"]!!.near)
        assertTrue(TieMap(emptyMap(), ties).dots.isEmpty()); assertEquals(1, TieMap(names(1), emptyList()).dots.size)
    }
}
