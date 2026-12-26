package kr.itda.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TintsTest {
    private val d = LocalDate.of(2026, 12, 22)
    private fun book(vararg r: WorkRecord) = WorkBook(listOf(threeTwo(d)), records = r.toList())

    @Test fun `네 가지뿐이던 때의 색 이름을 그대로 읽는다`() { assertEquals(listOf("옥색", "하늘", "보라", "살구"), listOf("CAL", "HOME", "VIEW", "NOTE").map { EventColor.of(it)!!.label }); assertNull(EventColor.of("없는 색")); assertEquals(12, EventColor.entries.size) }

    @Test fun `글자가 옅은 바탕에서 읽힌다`() {
        fun l(c: Long) = listOf(16, 8, 0).map { (c shr it and 255) / 255.0 }.map { if (it <= .03928) it / 12.92 else Math.pow((it + .055) / 1.055, 2.4) }.let { .2126 * it[0] + .7152 * it[1] + .0722 * it[2] }
        fun ratio(a: Long, b: Long) = listOf(l(a), l(b)).sortedDescending().let { (it[0] + .05) / (it[1] + .05) }
        EventColor.entries.forEach { assertTrue(ratio(it.soft, it.deep) >= 4.5 && ratio(it.softDark, it.deepDark) >= 4.5 && ratio(it.soft, 0x292E36) >= 4.5 && ratio(it.softDark, 0xE8EBF0) >= 4.5, it.label) }
    }

    @Test fun `칸에 적는 근무와 색`() {
        val none = emptyMap<String, EventColor>(); fun at(n: Long, vararg r: WorkRecord) = book(*r).on(d.plusDays(n)).badge(none)!!.let { it.text to it.color.label }
        assertEquals("주간" to "하늘", at(0)); assertEquals("야간" to "분홍", at(1)); assertEquals("비번" to "연두", at(2))
        assertEquals("공가" to "보라", at(0, WorkRecord("a", RecordKind.LEAVE, d, name = "공가"))); assertEquals("출장" to "회색", at(0, WorkRecord("a", RecordKind.TRIP, d, name = "교육원", start = 600)))
        assertNull(WorkBook().on(d).badge(none))
        // 휴가 색을 바꾸면 따로 고르지 않은 휴가가 모두 따른다
        val chosen = mapOf(Tints.LEAVE to EventColor.PINK, "연가" to EventColor.SAND); assertEquals(EventColor.PINK, Tints.of("공가", chosen)); assertEquals(EventColor.SAND, Tints.of("연가", chosen))
        assertEquals(chosen, Tints.decode(Tints.encode(chosen))); assertEquals(none, Tints.decode("")); assertEquals(none, Tints.decode("야간\t없는 색"))
    }

    @Test fun `출퇴근 한마디`() {
        assertEquals("17:00 퇴근", book().on(d).hours); assertEquals("17:00 출근", book().on(d.plusDays(1)).hours); assertEquals("", book().on(d.plusDays(2)).hours)
        assertEquals("15:00 퇴근", book(WorkRecord("a", RecordKind.LEAVE, d, name = "육아시간", minutes = 120)).on(d).hours); assertEquals("", book(WorkRecord("a", RecordKind.LEAVE, d, name = "연가")).on(d).hours)
    }

    @Test fun `색을 고를 이름`() { assertEquals(listOf("주간", "야간", "비번", "휴가", "연가", "공가", "출장", "교육", "할 일", "공휴일"), Tints.keys(book(WorkRecord("a", RecordKind.LEAVE, d, name = "공가")), listOf("연가")).map { it.first }) }
}
