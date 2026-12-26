package kr.itda.core

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EntryTest {
    private val d = LocalDate.of(2026, 12, 1)
    /** 주간, 야간, 비번, 휴무 */
    private val book = WorkBook(listOf(WorkPlan(d, WorkForm.FOUR_TWO)))

    @Test fun `숫자만 친 시각을 읽는다`() {
        assertEquals(listOf(540, 1080, 570, 1110, 1117, 1440, 1110), listOf("9", "18", "930", "1830", "1837", "2400", "18:30").map(::typedClock))
        listOf("", "25", "2599", "2401", "18300", "가").forEach { assertNull(typedClock(it), it) }
    }
    @Test fun `자정을 넘는 범위에서는 다음 날 시각이 된다`() { assertEquals(1500, within(60, 1080..1920)); assertEquals(1200, within(1200, 1080..1920)); assertNull(within(720, 1080..1920)) }
    @Test fun `새벽을 고르면 어제 시작한 밤 근무의 휴가다`() {
        val night = book.base(d.plusDays(1))!!; val r = book.record("a", RecordKind.LEAVE, d.plusDays(2), 120, 240)
        assertEquals(listOf<Any?>(d.plusDays(1), 120 + DAY_MINUTES, 120), listOf(r.day, r.start, r.minutes)); assertEquals(true, 120 + DAY_MINUTES < night.end)
    }
    @Test fun `휴가 길이를 바꾸면 근무 안에 머문다`() {
        val day = book.base(d)!!; val r = book.record("a", RecordKind.LEAVE, d)
        assertEquals(120, r.named("육아시간", false).minutes); assertEquals(240, r.named("반차", false).minutes); assertEquals(0, r.named("연가", false).minutes)
        assertEquals(60, r.copy(minutes = 60).named("연가", true).minutes)
        assertEquals(day.end - 240, r.copy(start = day.end - 60, minutes = 60).spend(240, day).start); assertNull(r.copy(start = 600, minutes = 60).spend(0, day).start)
    }
    @Test fun `들고 온 시간이 근무 밖이면 근무 끝에 붙인다`() {
        val day = book.base(d)!!; val out = book.record("a", RecordKind.LEAVE, d, 1320, 1380)
        assertEquals("근무 시간이 아니에요", book.problem(out)); val r = out.fitted(day)
        assertEquals(day.end - 60 to day.end, r.during(day)); assertEquals(null, book.problem(r))
        val inside = book.record("a", RecordKind.LEAVE, d, day.start + 60, day.start + 120); assertEquals(inside, inside.fitted(day))
    }
    @Test fun `초과근무는 근무 날이면 퇴근에 붙고 쉬는 날이면 시작이 있다`() { assertNull(book.record("a", RecordKind.OVERTIME, d, 480, 540).start); assertEquals(540, book.record("a", RecordKind.OVERTIME, d.plusDays(3)).start) }
    @Test fun `근무 교환은 쉬는 날을 먼저 고른다`() { val r = book.record("a", RecordKind.SWAP, d); assertEquals(null, book.problem(r)); assertEquals(false, book.base(r.other!!)!!.works); assertEquals(Shift.DAY, r.shift) }
}
