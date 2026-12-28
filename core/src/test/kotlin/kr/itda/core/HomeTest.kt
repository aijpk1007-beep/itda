package kr.itda.core

import java.time.LocalDate
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertFalse

class HomeTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun s(vararg t: String) = t.map { Step(it) }
    private fun e(id: String, day: LocalDate, start: Int, end: Int, name: String = id) = Event(id, name, day, start, end)
    private fun said(l: List<Said>) = l.joinToString("") { it.text }

    @Test fun `flow는 네 줄이 한 칸이고 다른 flow는 새 칸이다`() {
        val a = s("1", "2", "3", "4", "5") + Step("가", split = true) + Step("나")
        assertEquals(listOf(0 to 0, 0 to 1, 0 to 2, 0 to 3, 1 to 0, 2 to 0, 2 to 1), Flow.places(a).map { it.column to it.row })
        assertEquals(4, Flow.rows(a)); assertEquals(2, Flow.count(a)); assertEquals(0, Flow.rows(emptyList()))
    }
    @Test fun `줄을 빼도 나뉜 자리가 남고 순서를 옮겨도 자리가 그대로다`() {
        val a = s("1", "2") + Step("가", split = true) + Step("나")
        assertEquals(listOf(false, false, true), Flow.without(a, setOf(2)).map { it.split })
        assertEquals(listOf(false, false), Flow.without(a, setOf(0, 1)).map { it.split })
        val m = Flow.move(a, 0, 3)
        assertEquals(listOf("2", "가", "나", "1"), m.map { it.text }); assertEquals(a.map { it.split }, m.map { it.split })
    }
    @Test fun `번호는 flow마다 다시 세고 점은 할 일로 세지 않는다`() {
        val a = listOf(Step("a", StepKind.NUMBER, true), Step("b", StepKind.DOT), Step("c", StepKind.NUMBER), Step("d", StepKind.NUMBER, split = true))
        assertEquals(listOf(1, 1, 2, 1), a.indices.map { Flow.number(a, it) }); assertEquals(2, Flow.next(a))
        assertEquals(a, Flow.toggle(a, 1)); assertNull(Flow.next(a.map { it.copy(done = true) }))
    }
    @Test fun `저장한 flow를 그대로 읽는다`() {
        val a = listOf(Step("절연저항 재기", StepKind.NUMBER, true), Step("0.5MΩ - 확인", StepKind.DOT, split = true), Step("기록"))
        assertEquals(a, Flow.decode(Flow.encode(a))); assertEquals(emptyList<Step>(), Flow.decode(""))
        assertEquals(listOf("가"), Flow.clean(s(" 가 ", " ")).map { it.text })
    }
    @Test fun `메모 줄은 겹치지 않게 여덟 줄까지 붙는다`() {
        val r = Flow.append(s("1", "2", "3", "4", "5", "6"), s("2", "7", "8", "9"))
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8"), r.map { it.text }); assertTrue(r[6].split); assertFalse(r[7].split)
    }
    @Test fun `못 끝낸 것은 지난 이레 안에서 가까운 날부터`() {
        val l = listOf(
            e("old", today.minusDays(8), 600, 660).copy(steps = s("x")), e("a", today.minusDays(3), 600, 660).copy(steps = s("a1") + Step("a2", done = true)),
            e("b", today.minusDays(1), 600, 660).copy(steps = s("b1") + Step("b2", StepKind.DOT)), e("t", today, 60, 120).copy(steps = s("t")),
        )
        assertEquals(listOf("b" to 0, "a" to 0), Flow.leftovers(l, today).map { it.event.id to it.index })
    }

    @Test fun `엔터로 목록이 이어지고 빈 줄에서 끝난다`() {
        assertEquals("1. 가\n2. " to 8, MemoText.typed("1. 가", "1. 가\n", 5))
        assertEquals("1. 가\n" to 5, MemoText.typed("1. 가\n2. ", "1. 가\n2. \n", 9))
        assertEquals("☑ 가\n☐ " to 6, MemoText.typed("☑ 가", "☑ 가\n", 4))
        assertEquals("1. 가\n2. \n3. 나" to 8, MemoText.typed("1. 가\n2. 나", "1. 가\n\n2. 나", 5))
        assertEquals("☐ " to 2, MemoText.typed("☐ ", "☐  ", 3))
    }
    @Test fun `앞에 쓴 표시가 서식이 되고 지우면 풀린다`() {
        assertEquals("• " to 2, MemoText.typed("-", "- ", 2)); assertEquals("☐ " to 2, MemoText.typed("[", "[]", 2))
        assertEquals("가" to 0, MemoText.typed("• 가", "•가", 1)); assertEquals("가" to 0, MemoText.typed("1. 가", "1.가", 2))
        assertEquals("가 나" to 2, MemoText.typed("가  나", "가 나", 2))
        assertEquals("1. 가" to 4, MemoText.mark("가", 1, "1. ")); assertEquals("가" to 1, MemoText.mark("1. 가", 4, "1. "))
        assertEquals("☑ 가", MemoText.tapped("☐ 가", 1)); assertNull(MemoText.tapped("☐ 가", 3))
    }
    @Test fun `목록으로 시작하는 한 줄`() {
        assertEquals("1. 우유", MemoText.startList("1.우유")); assertEquals("[ ] 우유", MemoText.startList("[] 우유")); assertEquals("- 우유", MemoText.startList("- 우유"))
        assertNull(MemoText.startList("3.5V 확인")); assertNull(MemoText.startList("우유")); assertNull(MemoText.startList("- "))
    }
    @Test fun `저장 글과 화면 글이 오간다`() {
        val t = "# 장보기\n1. 우유\n- 건전지\n[ ] 빵\n[x] 물"
        assertEquals(t, MemoText.toStore(MemoText.toScreen(t))); assertEquals("장보기\n1. 우유\n• 건전지\n☐ 빵\n외 1줄", MemoText.preview(t))
        assertEquals(listOf(StepKind.NUMBER, StepKind.DOT, StepKind.CHECK, StepKind.CHECK), MemoText.steps(t).map { it.kind }); assertTrue(MemoText.steps(t)[3].done)
        assertTrue(MemoText.looksLikeFlow(t)); assertFalse(MemoText.looksLikeFlow("그냥 글\n둘째 줄")); assertFalse(MemoText.looksLikeFlow(""))
    }
    @Test fun `메모에 적힌 날짜`() {
        fun d(t: String) = MemoGuess.day(t, today)
        assertEquals(today.plusDays(1), d("내일 펌프 확인")); assertEquals(LocalDate.of(2026, 12, 25), d("25일 여행")); assertEquals(LocalDate.of(2027, 1, 3), d("3일에 전화"))
        assertEquals(LocalDate.of(2027, 1, 5), d("1월 5일 시험")); assertEquals(LocalDate.of(2026, 12, 25), d("금요일까지")); assertEquals(LocalDate.of(2026, 12, 28), d("다음 주 월요일"))
        assertEquals(today.plusDays(3), d("3일 뒤")); assertNull(d("3일 동안")); assertNull(d("압력 0.6")); assertNull(d("2월 30일"))
    }
    @Test fun `메모와 어울리는 일정`() {
        val all = listOf(e("p", today.plusDays(1), 1050, 1110, "펌프실 순회"), e("q", today.plusDays(1), 1140, 1200, "사진"), e("r", today, 60, 120, "펌프 정비"))
        assertEquals(listOf("p"), MemoGuess.of("내일 펌프 소음", all, today, 580).events.map { it.id })
        assertEquals(listOf("p"), MemoGuess.of("펌프 소음", all, today, 580).events.map { it.id })
        assertEquals(listOf("p", "q"), MemoGuess.of("내일 할 것", all, today, 580).events.map { it.id })
    }
    @Test fun `오늘 한 문장`() {
        val c = three(today); val all = listOf(e("a", today, 600, 720, "전기설비 점검"), e("b", today.plusDays(1), 1050, 1110, "펌프실 순회"))
        assertEquals("20분 뒤 전기설비 점검이 있어요. 근무는 7시간 20분 남았어요.", said(sayToday(all, c, today, 580)))
        assertEquals("지금은 전기설비 점검, 1시간 남았어요. 근무는 6시간 남았어요.", said(sayToday(all, c, today, 660)))
        assertEquals("오늘 일정은 끝났어요. 내일은 야간근무, 첫 일정이 17:30 펌프실 순회예요.", said(sayToday(all, c, today, 1100)))
        assertEquals("오늘은 적어 둔 일정이 없어요.", said(sayToday(emptyList(), WorkBook(), today, 1100)))
        assertEquals("오늘은 적어 둔 일정이 없어요. 내일은 비번이에요.", said(sayToday(emptyList(), three(today.minusDays(1)), today, 1100)))
    }
    @Test fun `다가오는 일정은 내 것이 먼저고 연휴는 한 줄이다`() {
        val all = listOf(e("a", today.plusDays(3), 600, 660), e("b", today.plusDays(1), 600, 660), e("t", today, 1200, 1260))
        assertEquals(listOf("b", "a", "크리스마스 연휴"), upcoming(all, today).map { it.event.name })
        assertEquals(today.plusDays(5), upcoming(all, today).last().until)
        // 하루짜리 공휴일은 그대로
        assertEquals(listOf("삼일절 연휴", "어린이날"), listOf(LocalDate.of(2027, 2, 20), LocalDate.of(2027, 5, 3)).map { upcoming(emptyList(), it).single().event.name })
    }
}
