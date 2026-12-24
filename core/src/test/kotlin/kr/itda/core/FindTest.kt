package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FindTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun e(id: String, d: LocalDate, name: String, series: String? = null, note: String = "") = Event(id, name, d, 600, 660, series = series, note = note)
    private val events = (0..11).map { e("s$it", LocalDate.of(2026, 1, 24).plusMonths(it.toLong()), "전기설비 점검", "a") } + listOf(
        e("now", today, "전기설비 점검", note = "베어링 소리"), e("trip", LocalDate.of(2026, 12, 25), "🌊 부산 여행"), e("old", LocalDate.of(2025, 12, 7), "펌프 정비"), e("mar", LocalDate.of(2026, 5, 2), "3월 결산").copy(steps = listOf(Step("영수증 모으기"))))
    private val memos = listOf(Memo("m1", "펌프 소음 물어보기\n- 베어링", LocalDate.of(2026, 12, 21), 1), Memo("m2", "우유", today, 2, eventId = "trip"))
    private val todos = listOf(Todo("t1", "저항 문제 풀기", today), Todo("t2", "열쇠 돌려주기", LocalDate.of(2026, 12, 2), done = LocalDateTime.of(2026, 12, 2, 9, 0)), Todo("t3", "언젠가 전기 요금"))
    private val records = listOf(WorkRecord("r", RecordKind.LEAVE, LocalDate.of(2026, 12, 26), name = "반차", start = 22 * 60, minutes = 240))
    private val links = listOf(Tie("x", "n", null, 0, "펌프 매뉴얼", true, 1, eventId = "trip"))
    private fun find(q: String) = Find.all(q, today, events, memos, links, todos, records)

    @Test fun `띄어쓰기와 첫소리`() {
        assertEquals("trip", find("부산여행").first().id); assertEquals("trip", find("ㅂㅅㅇㅎ").first().id); assertEquals(listOf("r"), find("ㅂㅊ").map { it.id })
        assertEquals("trip", find("여행 부산").first().id); assertTrue(find("없는 말").isEmpty()); assertTrue(find("  ").isEmpty())
    }
    @Test fun `되풀이는 하나로 묶고 가까운 것이 먼저다`() {
        val l = find("전기설비"); assertEquals(2, l.size); assertEquals("now", l[0].id); assertEquals("10:00, 오늘. 베어링 소리", l[0].sub)
        assertEquals("s11", l[1].id); assertEquals(11, l[1].more.size); assertEquals("s10", l[1].more[0].id)
    }
    @Test fun `날짜로 찾고 좁힌다`() {
        assertEquals(listOf("old"), find("작년 12월").map { it.id }); assertEquals("10:00, 1년 전", find("작년 펌프").single().sub)
        assertEquals("s10", find("11월 점검").single().id); assertEquals(setOf("trip"), find("12/25").map { it.id }.toSet()); assertEquals("trip", find("2026-12-25").single().id)
        assertEquals("mar", find("3월 결산").single().id); assertTrue(find("오늘").any { it.id == "now" } && find("오늘").any { it.id == "t1" })
        assertNull(Find.ask("13월", today)); assertNull(Find.ask("2월 30일", today)); assertNull(Find.ask("매월 점검", today)); assertEquals(LocalDate.of(2026, 12, 14), Find.ask("지난주", today)!!.from)
    }
    @Test fun `옆 메모와 할 순서와 이은 것에서도 찾는다`() {
        assertEquals("10:00, 7달 전. 영수증 모으기", find("영수증").single().sub); assertTrue(find("매뉴얼").single().sub.endsWith("펌프 매뉴얼 이음")); assertEquals(setOf("trip", "m2"), find("우유").map { it.id }.toSet())
        assertTrue(find("베어링").first { it.id == "m1" }.sub.endsWith("베어링"))
    }
    @Test fun `할 일과 복무`() {
        assertEquals("끝냄, 20일 전", find("열쇠").single().sub); assertEquals("언제든", find("요금").single().sub); assertEquals("22:00부터 02:00까지, 4일 뒤", find("반차").single().sub)
        assertEquals("작년 12월", Find.under(LocalDate.of(2025, 12, 7), today)); assertEquals("12월 화", Find.under(today, today))
    }
    @Test fun `칠할 자리`() {
        assertEquals(listOf(0..3), Find.marks("전기 설비", "전기설", today)); assertEquals(listOf(0..1, 7..7), Find.marks("전기설비 점검표", "표 전기", today))
        assertEquals(listOf(0..1), Find.marks("펌프 정비", "작년 12월 펌프", today)); assertTrue(Find.marks("가나", "12월", today).isEmpty())
    }
}
