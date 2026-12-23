package kr.itda.core

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 우리나라 공휴일. 「관공서의 공휴일에 관한 규정」의 날짜와 대체공휴일 규칙으로 계산한다.
 * 음력 날짜(설날, 부처님 오신 날, 추석)는 표로 갖고 있고 표는 2049년까지다.
 * 선거일과 임시공휴일은 규칙으로 알 수 없어 [extra]에 따로 적는다.
 */
object Holidays {
    /** 해마다 설날, 부처님 오신 날, 추석의 양력 날짜(월일) */
    private val lunar = mapOf(
        2024 to intArrayOf(210, 515, 917),
        2025 to intArrayOf(129, 505, 1006),
        2026 to intArrayOf(217, 524, 925),
        2027 to intArrayOf(207, 513, 915),
        2028 to intArrayOf(127, 502, 1003),
        2029 to intArrayOf(213, 520, 922),
        2030 to intArrayOf(203, 509, 912),
        2031 to intArrayOf(123, 528, 1001),
        2032 to intArrayOf(211, 516, 919),
        2033 to intArrayOf(131, 506, 908),
        2034 to intArrayOf(219, 525, 927),
        2035 to intArrayOf(208, 515, 916),
        2036 to intArrayOf(128, 503, 1004),
        2037 to intArrayOf(215, 522, 924),
        2038 to intArrayOf(204, 511, 913),
        2039 to intArrayOf(124, 430, 1002),
        2040 to intArrayOf(212, 518, 921),
        2041 to intArrayOf(201, 507, 910),
        2042 to intArrayOf(122, 526, 928),
        2043 to intArrayOf(210, 516, 917),
        2044 to intArrayOf(130, 505, 1005),
        2045 to intArrayOf(217, 524, 925),
        2046 to intArrayOf(206, 513, 915),
        2047 to intArrayOf(126, 502, 1004),
        2048 to intArrayOf(214, 520, 922),
        2049 to intArrayOf(202, 509, 911),
    )
    private val extra = mapOf(
        LocalDate.of(2024, 4, 10) to "국회의원 선거일",
        LocalDate.of(2024, 10, 1) to "임시공휴일",
        LocalDate.of(2025, 1, 27) to "임시공휴일",
        LocalDate.of(2025, 6, 3) to "대통령 선거일",
        LocalDate.of(2026, 6, 3) to "지방선거일",
        LocalDate.of(2028, 4, 12) to "국회의원 선거일",
    )
    private val years = java.util.concurrent.ConcurrentHashMap<Int, Map<LocalDate, String>>()

    val lastYear: Int = lunar.keys.max()

    fun nameOf(day: LocalDate): String? = ofYear(day.year)[day]
    fun isRed(day: LocalDate): Boolean = day.dayOfWeek == DayOfWeek.SUNDAY || nameOf(day) != null

    fun ofYear(year: Int): Map<LocalDate, String> = years.getOrPut(year) { build(year) }

    private fun build(year: Int): Map<LocalDate, String> {
        /** weekendBoth: 토요일과 겹쳐도 대체공휴일이 생기는 날. 설날과 추석 연휴는 일요일만 해당한다 */
        class Item(val days: List<LocalDate>, val name: String, val substitute: Boolean, val saturday: Boolean)

        fun day(month: Int, date: Int) = LocalDate.of(year, month, date)
        val items = mutableListOf(
            Item(listOf(day(1, 1)), "새해 첫날", false, false),
            Item(listOf(day(3, 1)), "삼일절", true, true),
            Item(listOf(day(5, 5)), "어린이날", true, true),
            Item(listOf(day(6, 6)), "현충일", false, false),
            Item(listOf(day(8, 15)), "광복절", true, true),
            Item(listOf(day(10, 3)), "개천절", true, true),
            Item(listOf(day(10, 9)), "한글날", true, true),
            Item(listOf(day(12, 25)), "크리스마스", true, true),
        )
        // 2026년부터 관공서 공휴일이 된 날
        if (year >= 2026) {
            items += Item(listOf(day(5, 1)), "노동절", true, true)
            items += Item(listOf(day(7, 17)), "제헌절", true, true)
        }
        lunar[year]?.let { (seol, buddha, chuseok) ->
            fun at(v: Int) = day(v / 100, v % 100)
            items += Item((-1L..1L).map { at(seol).plusDays(it) }, "설날", true, false)
            items += Item(listOf(at(buddha)), "부처님 오신 날", true, true)
            items += Item((-1L..1L).map { at(chuseok).plusDays(it) }, "추석", true, false)
        }
        items.sortBy { it.days.first() }

        val result = sortedMapOf<LocalDate, String>()
        for (item in items) item.days.forEachIndexed { i, d ->
            val name = if (item.days.size == 3 && i != 1) "${item.name} 연휴" else item.name
            result[d] = result[d]?.let { "$it, $name" } ?: name
        }
        extra.filterKeys { it.year == year }.forEach { (d, n) -> result[d] = result[d]?.let { "$it, $n" } ?: n }

        val used = mutableSetOf<LocalDate>()
        for (item in items.filter { it.substitute }) {
            val clash = item.days.any { d ->
                d.dayOfWeek == DayOfWeek.SUNDAY || item.saturday && d.dayOfWeek == DayOfWeek.SATURDAY ||
                    d !in used && items.any { it !== item && d in it.days }.also { if (it) used += d }
            }
            if (!clash) continue
            var next = item.days.last().plusDays(1)
            while (next.dayOfWeek == DayOfWeek.SUNDAY || next.dayOfWeek == DayOfWeek.SATURDAY || next in result) next = next.plusDays(1)
            result[next] = "대체공휴일"
        }
        return result
    }
}
