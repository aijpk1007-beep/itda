package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SoonTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun e(id: String, d: Int, a: Int, b: Int, c: EventColor = EventColor.HOME) = Event(id, id, LocalDate.of(2026, 12, d), a, b, color = c)
    private val work = WorkBook(listOf(threeTwo(today)))
    private fun next(l: List<Event> = emptyList(), now: Int = 580, w: WorkBook = WorkBook(), t: List<Todo> = emptyList(), r: Int = 0, g: List<Trip> = emptyList(), c: Map<String, EventColor> = emptyMap()) = Soon.next(l, w, t, r, g, today, now, c)
    private fun SoonItem.say() = "$name|$word|$side|$clock"

    @Test fun `가까운 차례로 나오고 다가오면 말이 바뀐다`() { val a = e("점검", 22, 600, 660, EventColor.CAL); val b = e("회의", 23, 840, 900); val x = e("교육", 28, 540, 600)
        assertEquals(listOf("점검|20분 뒤||10:00", "회의|내일|14:00|", "교육|6일 뒤|28일 월요일|"), next(listOf(x, b, a)).map { it.say() }); assertEquals(EventColor.CAL, next(listOf(a))[0].color); assertNull(next(listOf(b))[0].color)
        assertFalse(next(listOf(a), 594)[0].near); assertTrue(next(listOf(a), 595)[0].near); assertEquals("점검|지금|11:00까지|", next(listOf(a), 600)[0].say()); assertTrue(next(listOf(a), 660).isEmpty()) }
    @Test fun `근무는 퇴근과 다음 근무가 나오고 달력의 색을 따른다`() { val l = next(w = work, c = mapOf("주간" to EventColor.PINK)); assertEquals("퇴근|7시간 20분 뒤||17:00", l[0].say()); assertEquals(EventColor.PINK, l[0].color); assertEquals(2, l.size); assertTrue("근무" in l[1].name)
        val rest = work.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, today, name = "육아시간", start = 900, minutes = 120))); val k = next(w = rest); assertTrue(k.any { it.name.startsWith("육아시간") && it.clock == "15:00" }); assertTrue(next(w = rest, now = 930).any { it.name.startsWith("육아시간") && it.word == "지금" && it.side == "17:00까지" }) }
    @Test fun `근무 칸이 있는 Home에서는 출근과 퇴근, 육아시간을 빼고 나머지는 그대로다`() { val w = work.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, today, name = "육아시간", start = 900, minutes = 120))); val l = listOf(e("점검", 22, 600, 660)); val t = listOf(Todo("a", "전화하기", today)); assertEquals(next(l, t = t).map { it.say() }, Soon.next(l, w, t, 0, emptyList(), today, 580, shifts = false).map { it.say() }) }
    @Test fun `밤 근무 중에는 새벽에도 퇴근이 나온다`() { val n = WorkBook(listOf(threeTwo(today))); val d = generateSequence(today) { it.plusDays(1) }.first { n.on(it).main?.tone == Tone.NIGHT }.plusDays(1); val l = Soon.next(emptyList(), n, emptyList(), 0, emptyList(), d, 60); val end = n.nowOn(d, 60)!!.end; assertEquals("퇴근", l[0].name); assertEquals(clock(end), l[0].clock) }
    @Test fun `할 일과 복습과 여행`() { val t = listOf(Todo("a", "전화하기", today, order = 1), Todo("b", "장보기", today, order = 2), Todo("c", "약 먹기", today, 1080), Todo("d", "끝낸 것", today, done = LocalDateTime.of(2026, 12, 22, 9, 0)), Todo("e", "아침", today, 480))
        val g = listOf(Trip("g", "부산 여행", today.plusDays(3).toEpochDay(), today.plusDays(5).toEpochDay()), Trip("h", "먼 여행", today.plusDays(30).toEpochDay(), today.plusDays(31).toEpochDay()), Trip("i", "지금 여행", today.minusDays(1).toEpochDay(), today.plusDays(1).toEpochDay()))
        assertEquals(listOf("약 먹기|8시간 20분 뒤||18:00", "할 일 2개|오늘|전화하기|", "복습 5개|오늘||", "지금 여행|2일째|12월 23일까지|", "부산 여행|3일 뒤|12월 25일 – 27일|"), next(t = t, r = 5, g = g).map { it.say() }) }
    @Test fun `일곱 개까지이고 되풀이는 하나만 나온다`() { assertEquals(7, next((23..31).map { e("일$it", it, 600, 660) }).size); next((23..31).map { e("일$it", it, 600, 660) }, g = listOf(Trip("g", "여행", today.plusDays(13).toEpochDay(), today.plusDays(14).toEpochDay()))).let { assertEquals(7, it.size); assertEquals("여행", it.last().name) }; assertEquals(1, next((23..31).map { e("공부", it, 600, 660).copy(id = "s$it", series = "s") }).size); assertTrue(next(listOf(e("a", 25, 0, 1440).copy(holiday = true))).isEmpty()) }
    @Test fun `끝난 것은 지난 알림으로 가고 지운 것과 두 주 전은 없다`() { val l = listOf(e("점검", 22, 500, 560), e("회의", 21, 840, 900), e("옛것", 1, 840, 900), e("뒤", 22, 600, 660)); fun past(since: Long = 0, gone: Set<String> = emptySet(), w: WorkBook = WorkBook()) = Soon.past(l, w, emptyList(), emptyList(), today, 580, since, gone)
        assertEquals(listOf("점검", "회의"), past().map { it.name }); assertEquals(listOf("점검"), past(gone = setOf(past()[1].key)).map { it.name }); assertEquals(listOf("점검"), past(since = today.toEpochDay() * 1440).map { it.name }); assertTrue(past(since = today.toEpochDay() * 1440 + 580).isEmpty()); assertTrue(past(w = work).any { it.name == "주간근무 시작" && it.minute == 480 })
        // 곧에 있던 것과 같은 이름표라서 지운 것이 다시 나오지 않는다
        assertEquals(next(listOf(l[3]))[0].key, Soon.past(l, WorkBook(), emptyList(), emptyList(), today, 700, today.toEpochDay() * 1440 + 600, emptySet())[0].key); assertEquals("어제", Soon.dayName(today.minusDays(1), today)); assertEquals("12월 19일 토요일", Soon.dayName(LocalDate.of(2026, 12, 19), today)) }
}
