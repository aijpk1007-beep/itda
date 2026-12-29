package kr.itda.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** 공휴일이 아니지만 달력에 작게 적는 날. 공휴일은 [Holidays]가 늘 보이고, 이것은 갈래마다 켜고 끈다 */
enum class Almanac(val label: String, val hint: String) {
    TERMS("24절기", "입춘, 하지, 동지"), DAYS("법정기념일", "식목일, 어버이날, 국군의 날"), FOLK("세시풍속", "정월대보름, 단오, 초복");
    companion object {
        /** 처음에는 24절기만 켠다 */
        val first = setOf(TERMS)
        /** 그날의 이름. [on]에 켠 갈래만 */
        fun of(day: LocalDate, on: Set<Almanac>): List<String> = if (on.isEmpty()) emptyList() else buildList {
            if (TERMS in on) Terms.nameOf(day)?.let(::add); if (DAYS in on) addAll(Anniversaries.of(day)); if (FOLK in on) addAll(Folk.of(day))
        }
        fun write(x: Set<Almanac>) = x.joinToString(",") { it.name }
        fun read(x: String?): Set<Almanac> = if (x == null) first else x.split(',').mapNotNullTo(LinkedHashSet()) { n -> entries.firstOrNull { it.name == n } }
    }
}

/** 24절기. 우리나라 시각으로 미리 셈한 표이고 2024년부터 2049년까지다. 공휴일의 음력 표와 끝이 같다 */
object Terms {
    val names = "소한 대한 입춘 우수 경칩 춘분 청명 곡우 입하 소만 망종 하지 소서 대서 입추 처서 백로 추분 한로 상강 입동 소설 대설 동지".split(' ')
    /** 절기마다 가장 이른 날. 표에는 여기에 며칠을 더하는지 적었다 */
    private val base = intArrayOf(5, 20, 3, 18, 5, 20, 4, 19, 5, 20, 5, 21, 6, 22, 7, 22, 7, 22, 7, 23, 7, 22, 6, 21)
    private val table = arrayOf(
        "101100000000000000100010", "000000010100100101100011", "001100110110110101100011",
        "001111111110111111111011", "101100000000000000100000", "000000010100100101100010",
        "001000110100110101100011", "001111111110111111101011", "101100000000000000100000",
        "000000010100100101100010", "001000110100110101100011", "001111111110111111100011",
        "101100000000000000100000", "000000010100100101100010", "001000110100110101100011",
        "001111111110111111100011", "101100000000000000100000", "000000010100100101100010",
        "001000110100110101100011", "001111110110110111100011", "101100000000000000100000",
        "000000010000100100100010", "001000010100110101100011", "001111110110110111100011",
        "101100000000000000000000", "000000010000100100100010"
    )
    fun day(year: Int, term: Int): LocalDate? = table.getOrNull(year - 2024)?.let { LocalDate.of(year, term / 2 + 1, base[term] + (it[term] - '0')) }
    fun nameOf(d: LocalDate): String? { val k = d.monthValue * 2 - 2; return (k..k + 1).firstOrNull { day(d.year, it) == d }?.let(names::get) }
}

data class LunarDay(val month: Int, val day: Int, /** 윤달 */ val leap: Boolean)

/** 음력. 해마다 설날, 달의 길이(0은 29일, 1은 30일), 윤달이 놓인 차례를 적은 표다 */
object Lunar {
    private class Year(val first: LocalDate, val months: String, val leap: Int)
    private val years = listOf(
        "2023-01-22 0101010110101 2", "2024-02-10 010010110110 0", "2025-01-29 1010010101110 6",
        "2026-02-17 101001010111 0", "2027-02-07 010100100111 0", "2028-01-27 0110100100110 5",
        "2029-02-13 110110010011 0", "2030-02-03 010110101010 0", "2031-01-23 1010101101010 3",
        "2032-02-11 100101101101 0", "2033-01-31 0100101011101 11", "2034-02-19 010010101110 0",
        "2035-02-08 101001001101 0", "2036-01-28 1101001001101 6", "2037-02-15 110100100101 0",
        "2038-02-04 110101010010 0", "2039-01-24 1101101010100 5", "2040-02-12 101101101010 0",
        "2041-02-01 100101101101 0", "2042-01-22 0100101011011 2", "2043-02-10 010010011011 0",
        "2044-01-30 1010010010111 7", "2045-02-17 101001001011 0", "2046-02-06 101100100101 0",
        "2047-01-26 1011010100101 5", "2048-02-14 011011010100 0", "2049-02-02 101011011010 0"
    ).map { val (a, b, c) = it.split(' '); Year(LocalDate.parse(a), b, c.toInt()) }
    private val first = years.first().first.year

    fun of(d: LocalDate): LunarDay? {
        val y = years.getOrNull(d.year - first)?.takeIf { it.first <= d } ?: years.getOrNull(d.year - 1 - first) ?: return null
        var left = ChronoUnit.DAYS.between(y.first, d).toInt(); if (left < 0) return null
        y.months.forEachIndexed { i, c -> val n = 29 + (c - '0'); if (left < n) return LunarDay(if (y.leap in 1..i) i else i + 1, left + 1, y.leap == i && i > 0); left -= n }
        return null
    }
}

/** 「각종 기념일 등에 관한 규정」의 기념일. 공휴일인 날은 [Holidays]에 있어 뺐다 */
object Anniversaries {
    private val fixed: Map<Int, List<String>> = """
        228 2·28민주운동 기념일|303 납세자의 날|308 3·8민주의거 기념일|315 3·15의거 기념일|403 4·3희생자 추념일|405 식목일|407 보건의 날|411 임시정부 수립 기념일|419 4·19혁명 기념일|420 장애인의 날|421 과학의 날|422 정보통신의 날|425 법의 날|428 충무공 탄신일
        508 어버이날|511 동학농민혁명 기념일|515 스승의 날|518 5·18민주화운동 기념일|519 발명의 날|520 세계인의 날|521 부부의 날|525 방재의 날|531 바다의 날|601 의병의 날|605 환경의 날|610 6·10만세운동 기념일|610 6·10민주항쟁 기념일|625 6·25전쟁일|628 철도의 날
        907 푸른 하늘의 날|1001 국군의 날|1002 노인의 날|1005 세계한인의 날|1008 재향군인의 날|1015 체육의 날|1016 부마민주항쟁 기념일|1021 경찰의 날|1024 국제연합일|1028 교정의 날|1029 지방자치의 날
        1103 학생독립운동 기념일|1109 소방의 날|1111 농업인의 날|1117 순국선열의 날|1203 소비자의 날|1205 무역의 날|1227 원자력의 날
    """.split('|', '\n').map { it.trim() }.filter { it.isNotEmpty() }.groupBy({ it.substringBefore(' ').toInt() }, { it.substringAfter(' ') })
    /** 달, 몇째, 요일. 0째는 마지막이다 */
    private val moving = listOf(Triple(3, 3, DayOfWeek.WEDNESDAY) to "상공의 날", Triple(3, 4, DayOfWeek.FRIDAY) to "서해수호의 날", Triple(4, 1, DayOfWeek.FRIDAY) to "예비군의 날", Triple(5, 3, DayOfWeek.MONDAY) to "성년의 날",
        Triple(7, 2, DayOfWeek.WEDNESDAY) to "정보보호의 날", Triple(10, 3, DayOfWeek.SATURDAY) to "문화의 날", Triple(10, 0, DayOfWeek.TUESDAY) to "금융의 날")
    fun of(d: LocalDate): List<String> = fixed[d.monthValue * 100 + d.dayOfMonth].orEmpty() + moving.filter { (k, _) -> k.first == d.monthValue && k.third == d.dayOfWeek && d == d.with(if (k.second == 0) TemporalAdjusters.lastInMonth(k.third) else TemporalAdjusters.dayOfWeekInMonth(k.second, k.third)) }.map { it.second }
}

/** 설날과 추석을 뺀 세시풍속과 삼복 */
object Folk {
    private val moon = mapOf(115 to "정월대보름", 303 to "삼짇날", 505 to "단오", 615 to "유두", 707 to "칠석", 715 to "백중", 909 to "중양절")
    /** 열흘마다 돌아오는 경일 */
    private fun hot(d: LocalDate) = Math.floorMod(d.toEpochDay() + 7, 10L) == 6L
    private fun heat(year: Int): Map<LocalDate, String> {
        val a = Terms.day(year, 11) ?: return emptyMap(); val b = Terms.day(year, 14)!!
        val first = generateSequence(a) { it.plusDays(1) }.first(::hot).plusDays(20)
        return mapOf(first to "초복", first.plusDays(10) to "중복", generateSequence(b) { it.plusDays(1) }.first(::hot) to "말복")
    }
    fun of(d: LocalDate): List<String> = buildList {
        // 한식은 동지에서 105일째다
        if (d.monthValue == 4 && Terms.day(d.year - 1, 23)?.plusDays(105) == d) add("한식")
        Lunar.of(d)?.takeIf { !it.leap }?.let { moon[it.month * 100 + it.day] }?.let(::add)
        if (d.monthValue in 7..8) heat(d.year)[d]?.let(::add)
    }
}
