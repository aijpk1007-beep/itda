package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal fun three(anchor: LocalDate) = WorkBook(listOf(threeTwo(anchor)))

class WorkTest {
    private fun d(day: Int, month: Int = 3) = LocalDate.of(2026, month, day)
    private val book = three(d(1))

    @Test fun `조를 나누는 형태는 날마다 낮과 밤이 한 조씩 있다`() {
        for ((form, teams) in listOf(WorkForm.THREE_TWO to 3, WorkForm.THREE_TWO_PAIR to 3, WorkForm.FOUR_TWO to 4, WorkForm.FOUR_THREE to 4, WorkForm.FIRE_NINE to 3, WorkForm.FIRE_THREE_WEEKS to 3)) {
            val step = form.order.size / teams
            for (x in form.order.indices) {
                val on = List(teams) { form.shifts[form.order[(x + it * step) % form.order.size]].tone }.filter { it != Tone.OFF }
                val full = listOf(Tone.FULL) == on; val day = listOf(Tone.DAY, Tone.NIGHT) == on.sorted(); val three = listOf(Tone.DAY, Tone.EVENING, Tone.NIGHT) == on.sorted()
                assertTrue(full || day || three, "${form.label} $x $on")
            }
        }
    }
    @Test fun `일반근무는 주말과 공휴일에 쉰다`() {
        val w = WorkBook(listOf(WorkPlan(ALWAYS, WorkForm.OFFICE)))
        assertEquals(listOf(true, false, false, false), listOf(d(25, 12).minusDays(1), d(25, 12), d(26, 12), d(27, 12)).map { w.on(it).works })
    }
    @Test fun `언제부터를 정하면 그 전은 예전 근무다`() {
        val w = WorkBook(book.plans + WorkPlan(d(10), WorkForm.ALTERNATE) + WorkPlan(d(20), null))
        assertEquals("비번", w.base(d(9))!!.label); assertEquals("당직", w.base(d(10))!!.label); assertNull(w.base(d(20)))
        assertNull(WorkBook(listOf(WorkPlan(d(10), WorkForm.ALTERNATE))).base(d(9)))
    }
    @Test fun `근무표를 글자로 담고 되돌린다`() {
        val p = WorkPlan(d(3), WorkForm.CUSTOM, "가", listOf(Shift.DAY.copy(label = "일근|이상/한;이름", start = 450), Shift.OFF), listOf(0, 0, 1), d(5))
        val back = WorkPlan.decode(p.encode())!!
        assertEquals(p.copy(shifts = back.shifts), back); assertEquals("일근 이상 한 이름", back.shifts[0].label); assertEquals(450, back.shifts[0].start)
        val t = DutyTurn(d(2), 3, alarm = 60, swaps = listOf(d(11) to d(12))); assertEquals(t, DutyTurn.decode(t.encode()))
        assertNull(WorkPlan.decode("깨진 글")); assertEquals(WorkPlan(d(1), null), WorkPlan.decode(WorkPlan(d(1), null).encode()))
    }

    @Test fun `당번은 야간 세 번마다 돌아온다`() {
        val w = book.copy(turn = DutyTurn(d(2)))
        assertEquals(listOf(d(2), d(11), d(20), d(29)), w.duties(d(1), 4)); assertFalse(w.isDuty(d(5)))
        // 여러 해가 지나도 같다
        val far = d(2).plusDays(9L * 200); assertTrue(w.isDuty(far)); assertFalse(w.isDuty(far.plusDays(3)))
    }
    @Test fun `당번은 휴가를 써도 밀리지 않고 바꾼 날만 옮긴다`() {
        val w = book.copy(turn = DutyTurn(d(2), swaps = listOf(d(11) to d(12))), records = listOf(WorkRecord("a", RecordKind.LEAVE, d(5), name = "연가")))
        assertEquals(listOf(d(2), d(12), d(20)), w.duties(d(1), 3))
    }
    @Test fun `근무 형태가 바뀌어도 당번을 이어서 센다`() {
        val w = WorkBook(book.plans + WorkPlan(d(9), WorkForm.FOUR_TWO), DutyTurn(d(2)))
        // 2, 5, 8일이 예전 야간이고 새 근무의 야간은 10, 14, 18일이다
        assertEquals(listOf(d(2), d(10), d(22)), w.duties(d(1), 3))
    }

    @Test fun `휴가는 근무를 비우고 대직은 더한다`() {
        val w = book.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, d(1), name = "연가"), WorkRecord("b", RecordKind.COVER, d(2), shift = Shift.DAY)))
        assertEquals("주간 → 연가", w.on(d(1)).text); assertEquals("연가", w.on(d(1)).label); assertFalse(w.on(d(1)).works)
        assertEquals("야간 + 주간", w.on(d(2)).text); assertEquals("야+주", w.on(d(2)).label)
        assertEquals(listOf(480 to 1020, 1020 to 1440), w.spans(d(2)).map { it.start to it.end }.sortedBy { it.first })
    }
    @Test fun `근무를 바꾸면 두 날이 함께 바뀐다`() {
        val w = book.copy(records = listOf(WorkRecord("a", RecordKind.SWAP, d(1), other = d(3), shift = Shift.DAY)))
        assertEquals("비번", w.on(d(1)).label); assertEquals("주간", w.on(d(3)).label)
    }
    @Test fun `시간으로 쓰는 휴가는 근무를 비우지 않는다`() {
        val w = book.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, d(1), name = "육아시간", minutes = 120)))
        assertTrue(w.on(d(1)).works); assertEquals("육아시간 2시간", w.on(d(1)).records.single().title)
    }
    @Test fun `시간으로 쓴 휴가만큼 근무 줄이 비고 자정을 넘긴다`() {
        // 2일 야간 17:00-08:00에서 22:00부터 네 시간
        val r = WorkRecord("a", RecordKind.LEAVE, d(2), name = "반차", start = 1320, minutes = 240); val w = book.copy(records = listOf(r))
        fun l(x: LocalDate) = w.spans(x).map { Triple(it.start, it.end, it.off) }
        assertEquals(listOf(Triple(1020, 1320, false), Triple(1320, 1440, true)), l(d(2))); assertEquals(listOf(Triple(0, 120, true), Triple(120, 480, false)), l(d(3)))
        assertEquals(listOf(DutyMark(1320, "반차 시작")), w.marks(d(2))); assertEquals(listOf(DutyMark(120, "다시 근무"), DutyMark(480, "근무 끝")), w.marks(d(3)))
        // 남은 시간은 빠진 네 시간을 뺀다
        assertEquals(Duty(Shift.NIGHT, 1920, 600, false), w.nowOn(d(2), 1080)); assertNull(w.nowOn(d(2), 1380)); assertNull(w.nowOn(d(3), 60))
        assertEquals(Duty(Shift.NIGHT, 480, 300, true), w.nowOn(d(3), 180))
        assertEquals(listOf(Triple("반차 시작", d(2), 1320), Triple("다시 근무", d(3), 120)), r.todos(Shift.NIGHT).map { Triple(it.name, it.day, it.time) })
    }
    @Test fun `이름이 시간으로 끝나면 시간을 두 번 말하지 않는다`() {
        fun say(name: String) = book.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, d(1), name = name, start = 900, minutes = 120))).let { w -> sayToday(emptyList(), w, d(1), 960).joinToString("") { it.text } }
        assertTrue(say("육아시간").endsWith("지금은 육아시간이에요."), say("육아시간")); assertTrue(say("외출").endsWith("지금은 외출 시간이에요."), say("외출"))
    }
    @Test fun `시작을 안 적은 휴가는 퇴근을 당긴다`() {
        val r = WorkRecord("a", RecordKind.LEAVE, d(2), name = "육아시간", minutes = 120); val w = book.copy(records = listOf(r))
        assertEquals(listOf(DutyMark(360, "육아시간 2시간, 퇴근")), w.marks(d(3)).filter { it.text != "근무 끝" })
        assertEquals(360, w.nowOn(d(3), 60)!!.end); assertEquals("육아시간 2시간, 퇴근", r.todos(Shift.NIGHT).single().name)
    }
    @Test fun `하루 휴가, 출장, 초과근무, 대직이 근무 줄에 보인다`() {
        fun l(vararg r: WorkRecord) = book.copy(records = r.toList()).spans(d(1)).map { Triple(it.start, it.end, it.record?.kind) }
        assertEquals(listOf(Triple(480, 1020, RecordKind.LEAVE)), l(WorkRecord("a", RecordKind.LEAVE, d(1), name = "연가")))
        assertEquals(listOf(Triple(480, 600, null), Triple(600, 720, RecordKind.TRIP), Triple(720, 1020, null)), l(WorkRecord("a", RecordKind.TRIP, d(1), start = 600, end = 720)))
        assertEquals(listOf(Triple(480, 600, null), Triple(600, 1020, RecordKind.TRIP)), l(WorkRecord("a", RecordKind.TRIP, d(1), start = 600)))
        assertEquals(listOf(Triple(480, 1020, null), Triple(1020, 1080, RecordKind.OVERTIME)), l(WorkRecord("a", RecordKind.OVERTIME, d(1), minutes = 60)))
        assertEquals(listOf(Triple(480, 1020, null), Triple(1020, 1440, null)), l(WorkRecord("a", RecordKind.COVER, d(1), shift = Shift.NIGHT)))
        assertEquals(emptyList<DutyMark>(), book.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, d(1), name = "연가"))).marks(d(1)))
        assertEquals(listOf(DutyMark(1080, "근무 끝")), book.copy(records = listOf(WorkRecord("a", RecordKind.OVERTIME, d(1), minutes = 60))).marks(d(1)))
    }
    @Test fun `야간이 이어지는 새벽에는 근무 중이라고 한다`() {
        assertEquals("야간근무 중, 08:00까지 5시간 남았어요. 오늘은 적어 둔 일정이 없어요.", sayToday(emptyList(), book, d(3), 180).joinToString("") { it.text })
    }
    @Test fun `있을 수 없는 기록은 알려 준다`() {
        assertEquals("내 야간 근무와 시간이 겹쳐요", book.problem(WorkRecord("a", RecordKind.COVER, d(2), shift = Shift.NIGHT)))
        assertEquals("다른 근무와 바로 이어져요", book.problem(WorkRecord("a", RecordKind.COVER, d(2), shift = Shift.DAY)))
        assertEquals("이 날은 비번이에요", book.problem(WorkRecord("a", RecordKind.LEAVE, d(3), name = "연가")))
        assertNull(book.problem(WorkRecord("a", RecordKind.LEAVE, d(1), name = "연가")))
        assertNotNull(book.copy(turn = DutyTurn(d(2))).problem(WorkRecord("a", RecordKind.LEAVE, d(2), name = "연가")))
    }
    private fun WorkBook.at(day: Int, h: Int, m: Int = 0) = face(d(day), h * 60 + m)
    @Test fun `근무 칸은 출근과 퇴근까지 남은 시간을 알린다`() {
        // 1일 주간, 2일 야간, 3일 비번
        val a = book.at(1, 6, 20); assertEquals(listOf(WorkState.SOON, "08:00 출근", 0f), listOf(a.state, a.word, a.fill)); assertEquals("출근 35분 전", book.at(1, 7, 25).word)
        val b = book.at(1, 12, 30); assertEquals(listOf(WorkState.ON, "주간", "4시간 30분 남음", 1, .5f), listOf(b.state, b.name, b.word, b.tone, b.fill)); assertEquals(listOf(0, 1, 2, 3), listOf(9 to 0, 12 to 30, 14 to 45, 16 to 0).map { (h, m) -> book.at(1, h, m).tone })
        val c = book.at(1, 17); assertEquals(listOf(WorkState.DONE, "주간 끝", "내일 야간", 1f), listOf(c.state, c.title, c.word, c.fill))
        val n = book.at(2, 18); assertEquals("14시간 남음", n.word); assertEquals(d(2), n.from)
        // 밤을 넘기면 아침까지 어제의 근무다
        val m = book.at(3, 2); assertEquals(listOf(WorkState.ON, "야간", "6시간 남음", d(2), -420, 480), listOf(m.state, m.name, m.word, m.from, m.go, m.end)); assertEquals(.6f, m.fill, .001f)
        val o = book.at(3, 9); assertFalse(o.state == WorkState.ON); assertEquals("내일 주간", o.word)
    }
    @Test fun `근무 칸은 휴가를 빼고 센다`() {
        fun leave(from: Int, n: Int, name: String = "육아시간") = book.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, d(1), name = name, start = from, minutes = n)))
        val late = leave(480, 120); assertEquals("10:00 출근", late.at(1, 7, 30).word); assertEquals(600 to 480, late.at(1, 7, 30).let { it.go to it.start }); assertEquals(0f, late.at(1, 10).fill)
        val early = leave(900, 120); assertEquals("2시간 남음", early.at(1, 13).word); assertEquals(900 to 1020, early.at(1, 13).let { it.end to it.stop }); assertEquals(WorkState.DONE, early.at(1, 15).state)
        val mid = leave(780, 60); assertEquals(listOf(WorkState.ON, 1020), mid.at(1, 9).let { listOf(it.state, it.end) }); val g = mid.at(1, 13, 10); assertEquals(listOf(WorkState.SOON, true, "근무 50분 전"), listOf(g.state, g.back, g.word)); val r = mid.at(1, 15); assertEquals(WorkState.ON, r.state); assertEquals(1020, r.end)
        val off = book.copy(records = listOf(WorkRecord("a", RecordKind.LEAVE, d(1), name = "연가"))).at(1, 11); assertEquals(listOf(WorkState.OFF, "연가", "내일 야간"), listOf(off.state, off.name, off.word)); assertEquals("", WorkBook().face(d(1), 600).name)
    }
}

class TodoTest {
    /** 2026년 12월 24일은 목요일이다 */
    private val now = LocalDateTime.of(2026, 12, 24, 13, 20)
    private val today = now.toLocalDate()
    private val work = three(today)
    private fun read(t: String, cuts: Map<String, String> = emptyMap()) = TodoText.read(t, now, cuts, work)
    private fun check(text: String, name: String, day: LocalDate?, time: Int?) { val g = read(text); assertEquals(listOf<Any?>(name, day, time), listOf<Any?>(g.name, g.day, g.time), text) }

    @Test fun `적은 말에서 날짜와 시각을 뺀다`() {
        check("내일 아침 8시 퇴근", "퇴근", today.plusDays(1), 480)
        check("퇴근 내일 아침 8시", "퇴근", today.plusDays(1), 480)
        check("3시 반 회의 자료 뽑기", "회의 자료 뽑기", today, 930)
        check("8시 약 먹기", "약 먹기", today.plusDays(1), 480)
        check("밤 12시 불 끄기", "불 끄기", today.plusDays(1), 0)
        check("저녁 7시까지 보고서", "보고서", today, 1140)
        check("20일 관리비", "관리비", LocalDate.of(2027, 1, 20), null)
        check("1월 5일 14:05 병원", "병원", LocalDate.of(2027, 1, 5), 845)
        check("12/30 연말 서류", "연말 서류", LocalDate.of(2026, 12, 30), null)
        check("금요일 세차", "세차", today.plusDays(1), null)
        check("다음 주 월요일 9시 교육", "교육", LocalDate.of(2026, 12, 28), 540)
        check("30분 뒤 빨래", "빨래", today, 830)
        check("11시간 뒤 전화", "전화", today.plusDays(1), 20)
    }
    @Test fun `오전 오후를 안 적은 시각만 고르게 한다`() {
        assertEquals(listOf(true, true, true, false, false, false, false, false), listOf("11시 필터 주문", "3시 반 회의", "12시 점심", "오전 11시 회의", "14시 회의", "08:30 점검", "3시간 교육 듣기", "장보기").map { read(it).unsure })
        fun turn(t: String, late: Boolean) = TodoText.read(t, now, work = work, late = late).let { it.day to it.time }
        assertEquals(today to 1380, turn("11시 필터 주문", true)); assertEquals(today.plusDays(1) to 660, turn("11시 필터 주문", false)); assertEquals(today.plusDays(1) to 0, turn("12시 점심", false)); assertEquals(today to 840, turn("14시 회의", false))
    }
    @Test fun `이름의 일부는 빼지 않는다`() {
        check("우유 사기", "우유 사기", null, null)
        check("2시간짜리 강의 듣기", "2시간짜리 강의 듣기", null, null)
        check("야간 준비물 챙기기", "야간 준비물 챙기기", null, null)
        check("40일 챌린지", "40일 챌린지", null, null)
        check("99시 이상한 말", "99시 이상한 말", null, null)
    }
    @Test fun `줄임말은 사용자가 정한 것만 푼다`() {
        assertEquals("보고서 올리기", read("내일 9시 보올", mapOf("보올" to "보고서 올리기")).name); assertEquals("보올", read("보올").name)
    }
    @Test fun `근무마다 되풀이한다`() {
        val g = read("야간마다 저녁 5시 출근"); assertEquals(listOf("출근", TodoRepeat.NIGHT_SHIFT, today.plusDays(1), 1020), listOf(g.name, g.repeat, g.day, g.time))
        val t = Todo("a", g.name, g.day, g.time, repeat = g.repeat)
        val l = t.finish(LocalDateTime.of(2026, 12, 25, 17, 0), work) { "b" }
        assertEquals(2, l.size); assertNotNull(l[0].done); assertEquals(today.plusDays(4), l[1].day); assertNull(l[1].done)
        assertEquals(t.copy(done = null), l[0].finish(now, work) { "c" }.single().copy(repeat = t.repeat))
    }
    @Test fun `못 한 되풀이는 쌓이지 않고 다음 차례로 간다`() {
        assertEquals(today, Todo("a", "약", today.minusDays(5), 480, repeat = TodoRepeat.DAILY).rolled(today, work).day)
        assertEquals(today.minusDays(5), Todo("a", "서류", today.minusDays(5)).rolled(today, work).day)
        // 늦게 끝낸 매주 일도 요일을 지킨다
        val l = Todo("a", "청소", today.minusDays(8), repeat = TodoRepeat.WEEKLY).finish(now, work) { "b" }; assertEquals(today.plusDays(6), l[1].day)
    }
    @Test fun `알림은 미룬 때가 먼저다`() {
        val t = Todo("a", "약", today, 840, before = 10)
        assertEquals(LocalDateTime.of(2026, 12, 24, 13, 50), t.ringAt()); assertEquals(now.plusMinutes(5), t.copy(again = Later.FIVE.from(now, t)).ringAt())
        assertNull(t.copy(done = now).ringAt()); assertNull(t.copy(time = null).ringAt()); assertEquals(LocalDateTime.of(2026, 12, 25, 14, 0), Later.TOMORROW.from(now, t))
    }
    @Test fun `지난 것부터 날짜 없는 것까지 차례로 보인다`() {
        val l = listOf(Todo("없음", "a"), Todo("오늘", "b", today), Todo("어제", "c", today.minusDays(1), 600), Todo("오늘 9시", "d", today, 540), Todo("끝", "e", today, done = now))
        assertEquals(listOf("어제", "오늘 9시", "오늘", "없음"), l.open().map { it.id })
    }
}
