package kr.itda

import java.time.LocalDate
import java.time.LocalDateTime
import kr.itda.core.Event
import kr.itda.core.EventColor.CAL
import kr.itda.core.EventColor.HOME
import kr.itda.core.EventColor.NOTE
import kr.itda.core.EventColor.VIEW
import kr.itda.core.EventColor
import kr.itda.data.ViewPrefs
import kr.itda.ui.cal.CalState

/** 시안과 같은 예시 일정. 실제 근무표나 일정이 아니다 */
object Sample {
    val now: LocalDateTime = LocalDateTime.of(2026, 12, 22, 9, 40)
    private fun e(id: String, d: Int, s: Double, t: Double, name: String, c: EventColor) = Event(id, name, LocalDate.of(2026, 12, 1).plusDays(d - 1L), (s * 60).toInt(), (t * 60).toInt(), color = c)
    val events = listOf(
        e("m1", 1, 10.0, 11.0, "월간 회의", HOME), e("m2", 2, 9.0, 10.0, "배전반 점검", CAL), e("m4", 4, 19.0, 20.0, "전기 공부", VIEW), e("m8", 8, 14.0, 15.0, "업무 회의", HOME), e("m8b", 8, 19.0, 20.0, "전기 공부", VIEW),
        e("m16", 16, 0.0, 24.0, "정기 보수 기간", CAL).copy(allDay = true, lastDay = LocalDate.of(2026, 12, 18)), e("m16b", 16, 10.0, 11.0, "차량 점검", CAL), e("m18", 18, 14.0, 16.0, "안전 교육", HOME), e("m18b", 18, 18.0, 20.0, "부서 회식", NOTE),
        e("c", 21, 19.0, 20.0, "전기 공부", VIEW), e("d", 22, 10.0, 12.0, "전기설비 점검", CAL), e("e", 22, 12.0, 13.0, "점심 식사", NOTE), e("f", 22, 14.0, 15.0, "업무 회의", HOME), e("g", 22, 19.0, 20.0, "전기 공부", VIEW),
        e("h", 23, 17.5, 18.5, "펌프실 순회", CAL), e("k", 23, 19.0, 19.0 + 1 / 6.0, "압력계 사진", CAL),
        e("t", 25, 0.0, 24.0, "부산 여행", VIEW).copy(allDay = true, lastDay = LocalDate.of(2026, 12, 27), dday = true), e("j", 28, 9.0, 11.0, "정기 교육", HOME), e("y", 30, 13.0, 14.0, "연말 정산 서류", HOME),
    )
    var saved = emptyList<Event>()
    var removed = emptyList<String>()
    fun state(prefs: ViewPrefs = ViewPrefs(dutyAnchor = LocalDate.of(2026, 12, 22))) = CalState(prefs, now, {}) { p, r -> saved = p; removed = r }.also { it.events = events }
}
