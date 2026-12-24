package kr.itda

import java.time.LocalDate
import java.time.LocalDateTime
import kr.itda.core.Event
import kr.itda.core.EventColor.CAL
import kr.itda.core.EventColor.HOME
import kr.itda.core.EventColor.NOTE
import kr.itda.core.EventColor.VIEW
import kr.itda.core.EventColor
import kr.itda.core.Memo
import kr.itda.core.Step
import kr.itda.core.StepKind.DOT
import kr.itda.core.StepKind.NUMBER
import kr.itda.data.ViewPrefs
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Change

/** 시안과 같은 예시 일정. 실제 근무표나 일정이 아니다 */
object Sample {
    val now: LocalDateTime = LocalDateTime.of(2026, 12, 22, 9, 40)
    private fun e(id: String, d: Int, s: Double, t: Double, name: String, c: EventColor) = Event(id, name, LocalDate.of(2026, 12, 1).plusDays(d - 1L), (s * 60).toInt(), (t * 60).toInt(), color = c)
    val events = listOf(
        e("m1", 1, 10.0, 11.0, "월간 회의", HOME), e("m2", 2, 9.0, 10.0, "배전반 점검", CAL), e("m4", 4, 19.0, 20.0, "전기 공부", VIEW), e("m8", 8, 14.0, 15.0, "업무 회의", HOME), e("m8b", 8, 19.0, 20.0, "전기 공부", VIEW),
        e("m16", 16, 0.0, 24.0, "정기 보수 기간", CAL).copy(allDay = true, lastDay = LocalDate.of(2026, 12, 18)), e("m16b", 16, 10.0, 11.0, "차량 점검", CAL), e("m18", 18, 14.0, 16.0, "안전 교육", HOME), e("m18b", 18, 18.0, 20.0, "부서 회식", NOTE),
        e("c", 21, 19.0, 20.0, "전기 공부", VIEW).copy(steps = listOf(Step("직병렬 회로 읽기", done = true), Step("저항 문제 5개 풀기"), Step("오답 옮겨 적기"))),
        e("d", 22, 10.0, 12.0, "전기설비 점검", CAL).copy(note = "베어링 소리 다시 확인", steps = listOf(Step("작업 전 확인", NUMBER), Step("차단기 내리기", NUMBER), Step("절연저항 재기"), Step("0.5MΩ 넘어야 함", DOT))),
        e("e", 22, 12.0, 13.0, "점심 식사", NOTE).copy(note = "국밥"), e("f", 22, 14.0, 15.0, "업무 회의", HOME).copy(note = "안건 세 가지 뽑아 가기", steps = listOf(Step("안건 정리", done = true), Step("예산표 챙기기"))),
        e("g", 22, 19.0, 20.0, "전기 공부", VIEW).copy(note = "85쪽 병렬부터"),
        e("h", 23, 17.5, 18.5, "펌프실 순회", CAL).copy(steps = listOf("압력계 읽기", "누수 확인", "진동 확인", "소음 듣기", "기록하기").map { Step(it, NUMBER) } + Step("사진 찍기", split = true) + Step("보고하기")), e("k", 23, 19.0, 19.0 + 1 / 6.0, "압력계 사진", CAL),
        e("t", 25, 0.0, 24.0, "부산 여행", VIEW).copy(allDay = true, lastDay = LocalDate.of(2026, 12, 27), dday = true), e("j", 28, 9.0, 11.0, "정기 교육", HOME), e("y", 30, 13.0, 14.0, "연말 정산 서류", HOME),
    )
    private fun m(id: String, d: Int, t: String) = Memo(id, t, LocalDate.of(2026, 12, d), d * 100L + id.last().digitToInt())
    val memos = listOf(m("n1", 21, "우유, 건전지"), m("n2", 22, "펌프 소음 물어보기"), m("n3", 22, "드라이버 챙기기"), m("n4", 20, "지난번 점검\n- 2번 차단기 헐거움\n- 접지 다시").copy(eventId = "d"), m("n5", 19, "1. 압력 0.6 넘는지\n2. 밸브 잠금").copy(eventId = "h"))
    var saved = Change()
    fun state(prefs: ViewPrefs = ViewPrefs(plans = listOf(kr.itda.core.threeTwo(LocalDate.of(2026, 12, 22))))) = CalState(prefs, now, {}) { saved = it }.also { it.events = events; it.memos = memos }
}
