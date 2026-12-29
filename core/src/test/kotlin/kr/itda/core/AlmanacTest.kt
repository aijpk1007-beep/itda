package kr.itda.core

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class AlmanacTest {
    private fun d(x: String) = LocalDate.parse(x)
    @Test fun `음력 표가 공휴일의 설날, 부처님 오신 날, 추석과 맞는다`() {
        for (y in 2024..2049) { val l = generateSequence(LocalDate.of(y, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == y }.toList()
            fun on(m: Int, n: Int) = l.single { Lunar.of(it) == LunarDay(m, n, false) }
            for ((k, n) in listOf(on(1, 1) to "설날", on(4, 8) to "부처님 오신 날", on(8, 15) to "추석")) assertTrue(n in Holidays.nameOf(k).orEmpty(), "$y $n $k ${Holidays.nameOf(k)}")
            l.forEach { assertNotNull(Lunar.of(it), "$it") } }
        assertEquals(LunarDay(6, 1, true), Lunar.of(d("2025-07-25"))); assertEquals(LunarDay(7, 1, false), Lunar.of(d("2025-08-23")))
    }
    @Test fun `해마다 절기 스물넷이 차례대로 있다`() {
        for (y in 2024..2049) assertEquals(Terms.names, generateSequence(LocalDate.of(y, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == y }.mapNotNull(Terms::nameOf).toList())
        for ((x, n) in listOf("2024-02-04" to "입춘", "2025-02-03" to "입춘", "2025-12-22" to "동지", "2026-06-21" to "하지", "2026-12-22" to "동지")) assertEquals(n, Terms.nameOf(d(x)), x)
        assertNull(Terms.day(2050, 0)); assertNull(Terms.nameOf(d("2026-12-23")))
    }
    @Test fun `세시풍속과 삼복`() {
        for ((x, n) in listOf("2024-07-15" to "초복", "2024-07-25" to "중복", "2024-08-14" to "말복", "2025-07-20" to "초복", "2025-07-30" to "중복", "2025-08-09" to "말복", "2026-04-06" to "한식", "2026-06-19" to "단오", "2026-03-03" to "정월대보름")) assertEquals(listOf(n), Folk.of(d(x)), x)
        assertTrue(Folk.of(d("2026-08-11")).isEmpty())
    }
    @Test fun `켠 갈래만 나온다`() {
        assertEquals(listOf("청명"), Almanac.of(d("2026-04-05"), Almanac.first)); assertEquals(listOf("청명", "식목일"), Almanac.of(d("2026-04-05"), Almanac.entries.toSet())); assertTrue(Almanac.of(d("2026-04-05"), emptySet()).isEmpty())
        assertEquals(listOf("성년의 날"), Anniversaries.of(d("2026-05-18")).minus("5·18민주화운동 기념일")); assertEquals(listOf("금융의 날"), Anniversaries.of(d("2026-10-27")))
        assertEquals(Almanac.first, Almanac.read(null)); assertEquals(emptySet<Almanac>(), Almanac.read("")); assertEquals(setOf(Almanac.DAYS, Almanac.FOLK), Almanac.read(Almanac.write(setOf(Almanac.DAYS, Almanac.FOLK))))
    }
}
