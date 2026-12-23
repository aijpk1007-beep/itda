package kr.itda.core

import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CalendarTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun e(id: String, day: String, s: Int, t: Int) = Event(id, id, d(day), s, t)

    private fun substitutes(year: Int) = Holidays.ofYear(year).filterValues { it == "대체공휴일" }.keys.map { it.toString().drop(5) }

    @Test fun `대체공휴일이 공개된 달력과 같다`() {
        assertEquals(listOf("02-12", "05-06"), substitutes(2024))
        assertEquals(listOf("03-03", "05-06", "10-08"), substitutes(2025))
        assertEquals(listOf("03-02", "05-25", "08-17", "10-05"), substitutes(2026))
        assertEquals(listOf("02-09", "05-03", "07-19", "08-16", "10-04", "10-11", "12-27"), substitutes(2027))
        assertEquals(listOf("10-05"), substitutes(2028))
        assertEquals(listOf("05-07", "05-21", "09-24"), substitutes(2029))
        assertEquals(listOf("02-05", "05-06"), substitutes(2030))
        assertEquals(listOf("03-03"), substitutes(2031))
        assertEquals(listOf("02-02", "05-02", "07-18", "10-10", "12-26"), substitutes(2033))
    }

    @Test fun `공휴일 이름`() {
        assertEquals("크리스마스", Holidays.nameOf(d("2026-12-25")))
        assertEquals("설날 연휴", Holidays.nameOf(d("2027-02-06")))
        assertEquals("설날", Holidays.nameOf(d("2027-02-07")))
        assertEquals("추석", Holidays.nameOf(d("2027-09-15")))
        assertEquals("추석, 개천절", Holidays.nameOf(d("2028-10-03")))
        assertNull(Holidays.nameOf(d("2025-07-17")))
        assertNull(Holidays.nameOf(d("2026-12-24")))
    }

    @Test fun `근무는 사흘마다 돌고 야간은 다음 날 아침까지 이어진다`() {
        val c = ShiftCycle.from(d("2026-12-23"), Shift.NIGHT)
        assertEquals(listOf(Shift.DAY, Shift.NIGHT, Shift.OFF, Shift.DAY), (22..25).map { c.on(d("2026-12-$it")) })
        assertEquals(Shift.OFF, c.on(d("2026-12-21")))
        assertEquals(listOf(ShiftSpan(Shift.NIGHT, 0, 480)), c.spans(d("2026-12-24")))
        assertEquals(listOf(ShiftSpan(Shift.NIGHT, 1020, 1440)), c.spans(d("2026-12-23")))
    }

    @Test fun `반복은 요일이나 근무를 따른다`() {
        val c = ShiftCycle(d("2026-12-22"))
        assertEquals(listOf("2026-12-22", "2026-12-29"), repeatDays(d("2026-12-22"), Repeat.WEEKLY, null, d("2027-01-04")).map { "$it" })
        assertEquals(listOf("2026-12-22", "2026-12-25"), repeatDays(d("2026-12-22"), Repeat.DAY_SHIFT, c, d("2026-12-26")).map { "$it" })
        assertEquals(listOf("2026-12-23", "2026-12-26"), repeatDays(d("2026-12-22"), Repeat.NIGHT_SHIFT, c, d("2026-12-26")).map { "$it" })
        assertEquals(emptyList<LocalDate>(), repeatDays(d("2026-12-22"), Repeat.DAY_SHIFT, null))
    }

    @Test fun `디데이는 켠 일정만, 지나면 사라진다`() {
        val x = e("시험", "2026-12-30", 540, 600).copy(dday = true)
        assertEquals("D-7", x.ddayLabel(d("2026-12-23")))
        assertEquals("D-Day", x.ddayLabel(d("2026-12-30")))
        assertNull(x.ddayLabel(d("2026-12-31")))
        assertNull(x.copy(dday = false).ddayLabel(d("2026-12-23")))
        assertEquals("D-Day", x.copy(lastDay = d("2027-01-02")).ddayLabel(d("2027-01-01")))
    }

    @Test fun `달력 칸과 여러 날 띠`() {
        val w = monthWeeks(YearMonth.of(2026, 12), false)
        assertEquals(5, w.size); assertEquals(d("2026-11-29"), w[0][0]); assertEquals(d("2027-01-02"), w[4][6])
        assertEquals(d("2026-11-30"), monthWeeks(YearMonth.of(2026, 12), true)[0][0])
        val a = e("a", "2026-12-18", 0, 1440).copy(allDay = true, lastDay = d("2026-12-21"))
        val b = a.copy(id = "b", day = d("2026-12-21"), lastDay = d("2026-12-22"))
        val c = a.copy(id = "c", day = d("2026-12-24"), lastDay = d("2026-12-30"))
        assertEquals(listOf(Band(a, 0, 1, 0), Band(b, 1, 2, 1), Band(c, 4, 6, 0)), bands(w[3], listOf(c, b, a)))
    }

    @Test fun `겹치는 일정은 칸을 나눈다`() {
        val l = lanes(listOf(e("a", "2026-12-22", 600, 720), e("b", "2026-12-22", 660, 780), e("c", "2026-12-22", 720, 800), e("z", "2026-12-22", 900, 960)))
        assertEquals(listOf("a0/2", "b1/2", "c0/2", "z0/1"), l.map { "${it.event.id}${it.index}/${it.count}" })
        assertEquals("a", overlapping(e("n", "2026-12-22", 700, 730), l.map { it.event })?.id)
        assertNull(overlapping(e("n", "2026-12-22", 800, 900), l.map { it.event }))
    }

    @Test fun `시간표는 짧은 일정만 늘리고 서로 되돌릴 수 있다`() {
        val x = TimeAxis(listOf(e("a", "2026-12-22", 600, 620)), 64f, 44f)
        assertEquals(44f, x.y(620) - x.y(600), .01f)
        assertEquals(64f, x.y(540) - x.y(480), .01f)
        assertEquals(24 * 64f - 64f / 3 + 44f, x.height, .01f)
        for (m in 0..1440 step 10) assertTrue(kotlin.math.abs(x.minute(x.y(m)) - m) <= 1, "$m")
    }

    @Test fun `끌기는 십 분씩, 하루를 넘지 않는다`() {
        val x = e("a", "2026-12-22", 600, 660)
        assertEquals(620 to 680, Drag.move(x, 617).let { it.start to it.end })
        assertEquals(1380 to 1440, Drag.move(x, 1500).let { it.start to it.end })
        assertEquals(0, Drag.move(x, -40).start)
        assertEquals(650, Drag.top(x, 900).start); assertEquals(610, Drag.bottom(x, 20).end)
        val m = x.copy(lastDay = d("2026-12-24")).movedTo(d("2026-12-30"))
        assertEquals(d("2027-01-01"), m.lastDay)
    }

    @Test fun `목록은 빈 날을 묶고 근무만 볼 때도 공휴일을 남긴다`() {
        val x = e("a", "2026-12-03", 600, 660)
        val m = YearMonth.of(2026, 12)
        assertEquals(listOf("1-2", "3", "4-24", "25", "26-31"), monthList(m, listOf(x), null, Show.ALL).map {
            when (it) { is ListItem.Day -> "${it.day.dayOfMonth}"; is ListItem.Gap -> "${it.from.dayOfMonth}-${it.to.dayOfMonth}" }
        })
        val duty = monthList(m, listOf(x), ShiftCycle(d("2026-12-22")), Show.DUTY).filterIsInstance<ListItem.Day>()
        assertTrue(duty.all { it.events.all(Event::holiday) }); assertTrue(duty.any { it.day == d("2026-12-25") })
    }

    @Test fun `글자`() {
        assertEquals("1시간 30분", duration(90)); assertEquals("20분", duration(20)); assertEquals("08:05", clock(485))
    }

    @Test fun `하루 목록에 빈 시간, 근무 끝, 지금이 순서대로 들어간다`() {
        val a = e("a", "2026-12-22", 600, 720); val b = e("b", "2026-12-22", 720, 780); val c = e("c", "2026-12-22", 1140, 1200)
        val spans = ShiftCycle(d("2026-12-22")).spans(d("2026-12-22"))
        fun rows(now: Int?) = dayRows(listOf(a, b, c), spans, now).map {
            when (it) {
                is DayRow.Item -> it.event.id + if (it.showEnd) "+" else ""
                is DayRow.Free -> "${it.from}-${it.to}"; is DayRow.DutyEnd -> "끝${it.at}"; is DayRow.Now -> "지금${it.next}"
            }
        }
        assertEquals(listOf("a", "b+", "780-1020", "끝1020", "1020-1140", "c+"), rows(null))
        assertEquals(listOf("지금600", "a", "b+", "780-1020", "끝1020", "1020-1140", "c+"), rows(580))
        assertEquals(listOf("a", "b+", "780-1020", "끝1020", "1020-1140", "c+"), rows(650))
        assertEquals(listOf("a", "b+", "끝1020", "지금1140", "c+"), rows(1050))
        assertEquals(listOf("a", "b+", "끝1020", "c+", "지금null"), rows(1300))
        assertEquals(emptyList<String>(), dayRows(emptyList(), spans, 600))
    }

    @Test fun `알림 시각`() {
        val x = e("a", "2026-12-22", 5, 60)
        assertNull(x.remindAt())
        assertEquals("2026-12-21T23:55", x.copy(reminder = Reminder.TEN).remindAt().toString())
        assertEquals("2026-12-21T09:00", x.copy(reminder = Reminder.DAY, allDay = true).remindAt().toString())
    }
}
