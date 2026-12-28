package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PhoneCalTest {
    private val zone = ZoneId.of("Asia/Seoul"); private val day = LocalDate.of(2026, 12, 22)
    private fun at(d: LocalDate, h: Int, m: Int = 0) = LocalDateTime.of(d, java.time.LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
    private fun whole(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun x(id: Long, a: Long, b: Long, all: Boolean = false, name: String = "치과", loop: Boolean = false, place: String = "") = PhoneCal.event(PhoneEvent(id, name, a, b, all, loop, place), zone)
    private fun plan(got: List<Event>, now: List<Event>, known: Map<String, String> = emptyMap(), again: Boolean = false, tied: (Event) -> Boolean = { false }) = PhoneCal.plan(got, now, known, day.minusDays(30), day.plusDays(90), again, tied)

    @Test fun `때를 it_da의 일정으로 옮긴다`() {
        x(1, at(day, 9, 30), at(day, 10), place = " 역 앞\n2층 ").let { assertEquals(listOf(570, 600, false, day, "역 앞 2층"), listOf(it.start, it.end, it.allDay, it.lastDay, it.note)); assertEquals("cal:1", it.id); assertNull(it.series) }
        x(2, whole(day), whole(day.plusDays(1)), true).let { assertTrue(it.allDay); assertEquals(day, it.lastDay) }
        x(3, whole(day), whole(day.plusDays(3)), true).let { assertEquals(day.plusDays(2), it.lastDay) }
        x(4, at(day, 22), at(day.plusDays(1), 0)).let { assertEquals(1320 to 1440, it.start to it.end); assertEquals(day, it.lastDay) }
        x(5, at(day, 22), at(day.plusDays(1), 6)).let { assertEquals(1320 to 1440, it.start to it.end); assertEquals("다음 날 06:00까지", it.note); assertEquals(day, it.lastDay) }
        x(6, at(day, 9), at(day.plusDays(2), 18)).let { assertTrue(it.allDay); assertEquals(day.plusDays(2), it.lastDay); assertEquals("09:00부터 마지막 날 18:00까지", it.note) }
        x(7, at(day, 23, 58), at(day, 23, 58)).let { assertTrue(it.end - it.start >= SNAP && it.end <= DAY_MINUTES) }
        x(8, at(day, 9), at(day, 10), loop = true, name = " ").let { assertEquals("cal:8:$day", it.id); assertEquals("cal:8", it.series); assertEquals("제목 없음", it.name) }
    }
    @Test fun `다시 가져와도 겹치지 않고 바뀐 것만 고친다`() {
        val a = x(1, at(day, 9), at(day, 10)); val b = x(2, at(day, 13), at(day, 14), name = "회의"); val first = plan(listOf(a, b), emptyList())
        assertEquals(listOf(a, b), first.add)
        val mine = listOf(a.copy(color = EventColor.PINK, note = "보험증"), b)
        plan(listOf(a, b), mine, first.known).let { assertEquals(2, it.same); assertTrue(it.add.isEmpty() && it.change.isEmpty() && it.gone.isEmpty()) }
        // 휴대폰에서 시간을 옮기면 때만 따라가고 색과 적은 메모는 남는다
        val later = x(1, at(day, 15), at(day, 16)); val c = plan(listOf(later, b), mine, first.known).change.single(); assertEquals(listOf(900, EventColor.PINK, "보험증"), listOf(c.start, c.color, c.note))
        // it:da에서만 고친 것은 되돌려 놓지 않는다
        assertTrue(plan(listOf(a, b), listOf(a.copy(start = 0), b), first.known).change.isEmpty())
    }
    @Test fun `없어진 것은 손대지 않은 것만 빼고 지운 것은 다시 넣지 않는다`() {
        val a = x(1, at(day, 9), at(day, 10)); val b = x(2, at(day, 13), at(day, 14)); val far = x(3, at(day.plusDays(200), 9), at(day.plusDays(200), 10)); val k = plan(listOf(a, b, far), emptyList()).known
        assertEquals(listOf(a, b), plan(emptyList(), listOf(a, b, far), k).gone); assertEquals(listOf(b), plan(emptyList(), listOf(a.copy(note = "메모"), b), k).gone); assertTrue(plan(emptyList(), listOf(a, b), k) { true }.gone.isEmpty())
        plan(listOf(a, b), listOf(b), k).let { assertEquals(listOf(a), it.skipped); assertTrue(it.add.isEmpty()) }; assertEquals(listOf(a), plan(listOf(a, b), listOf(b), k, true).add)
        // 손으로 적어 둔 똑같은 일정
        assertEquals(1, plan(listOf(a), listOf(a.copy(id = "mine"))).same); assertEquals(emptyList<Event>(), plan(listOf(a), listOf(a.copy(id = "mine"))).add)
    }
}
