package kr.itda.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 받침에 맞는 조사 */
fun String.josa(with: String, without: String): String {
    val c = lastOrNull() ?: return this
    val has = if (c in '가'..'힣') (c - '가') % 28 != 0 else c in "013678lmnrLMNR"
    return this + if (has) with else without
}

/** 가깝게 부르는 날짜 */
fun nearDay(d: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, d)) {
    0L -> "오늘"; 1L -> "내일"; else -> if (d.month == today.month && d.year == today.year) "${d.dayOfMonth}일" else "${d.monthValue}월 ${d.dayOfMonth}일"
}
fun howFar(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d)) { 0L -> "오늘"; 1L -> "내일"; 2L -> "모레"; else -> "${n}일 뒤" }

/** 오늘 다음에 할 일정. 지금 하는 일정도 센다 */
fun nextToday(all: List<Event>, today: LocalDate, now: Int): Event? = eventsOn(today, all).firstOrNull { !it.allDay && it.end > now }

/** 글 한 토막. [strong]은 색으로 두드러진다 */
data class Said(val text: String, val strong: Boolean = false)

/** 지금 가장 알아야 할 한 문장 */
fun sayToday(all: List<Event>, work: WorkBook, today: LocalDate, now: Int): List<Said> = buildList {
    val next = nextToday(all, today, now)
    val duty = work.nowOn(today, now); val spans = work.spans(today).filter { it.record?.whole != true }
    // 어제 시작한 밤 근무가 이어지는 새벽. 달력의 오늘은 비번이어도 아직 근무 중이다
    if (duty?.carried == true) { add(Said("${duty.shift.title} 중", true)); add(Said(", ${clock(duty.end)}까지 ${duration(duty.left)} 남았어요. ")) }
    val away = spans.firstOrNull { it.off && now in it.start until it.end }
    if (next == null && duty?.carried == true) add(Said(if (eventsOn(today, all).any { !it.holiday }) "오늘 일정은 끝났어요." else "오늘은 적어 둔 일정이 없어요."))
    else if (next == null) {
        add(Said(if (eventsOn(today, all).any { !it.holiday }) "오늘 일정은 끝났어요." else "오늘은 적어 둔 일정이 없어요."))
        val t = today.plusDays(1); val first = eventsOn(t, all).firstOrNull { !it.allDay }
        val tomorrow = work.on(t); val shift = tomorrow.away?.title ?: tomorrow.main?.title
        if (shift != null || first != null) {
            add(Said(" 내일은 "))
            if (shift != null) { add(Said(shift, true)); if (first != null) add(Said(", ")) }
            if (first != null) { add(Said("첫 일정이 ")); add(Said("${clock(first.start)} ${first.name}", true)) }
            add(Said((first?.name ?: shift!!).let { it.josa("이에요.", "예요.").drop(it.length) }))
        }
    } else if (next.start > now) { add(Said("${duration(next.start - now)} 뒤", true)); add(Said(" ${next.name.josa("이", "가")} 있어요.")) }
    else { add(Said("지금은 ")); add(Said(next.name, true)); add(Said(", ${duration(next.end - now)} 남았어요.")) }
    if (duty?.carried == true) return@buildList
    val start = spans.firstOrNull { !it.off && it.start > now }
    val leave = spans.firstOrNull { it.off && it.start > now }
    if (duty != null && leave != null && spans.none { !it.off && it.start >= leave.end }) { add(Said(" ${clock(leave.start)}에 ")); add(Said(leave.record!!.name.ifBlank { "휴가" }, true)); add(Said((leave.record.name.ifBlank { "휴가" }).let { it.josa("으로", "로").drop(it.length) } + " 나가요.")) }
    else if (duty != null) { if (duty.end < DAY_MINUTES || !duty.shift.night) { add(Said(" 근무는 ")); add(Said(duration(duty.left), true)); add(Said(" 남았어요.")) } }
    else if (away != null) {
        val name = away.record!!.name.ifBlank { "휴가" }
        add(Said(" 지금은 ")); add(Said(name, true)); add(Said(if (start?.start == away.end) ", ${clock(away.end)}에 다시 근무예요." else if (name.endsWith("시간")) "이에요." else " 시간이에요."))
    }
    else if (start != null) { add(Said(" 근무는 ")); add(Said(clock(start.start), true)); add(Said("에 시작해요.")) }
}

/** 다가오는 것 하나. 이어진 연휴는 [until]까지 한 줄이다 */
data class Coming(val event: Event, val until: LocalDate? = null)

/** 다가오는 일정. 내 일정이 먼저고, 공휴일은 이어진 쉬는 날끼리 묶어 뒤에 하나 둔다. 시작하는 날에 한 번만 센다 */
fun upcoming(all: List<Event>, today: LocalDate, max: Int = 4): List<Coming> {
    val own = all.filter { it.day > today }.sortedWith(compareBy({ it.day }, { !it.allDay }, { it.start })).take(max)
    fun rest(d: LocalDate) = d.dayOfWeek.value > 5 || holidayEvent(d) != null
    val first = (1L..60L).map { today.plusDays(it) }.firstOrNull { holidayEvent(it) != null } ?: return own.map { Coming(it) }
    var a = first; while (a.minusDays(1) > today && rest(a.minusDays(1))) a = a.minusDays(1)
    var b = first; while (rest(b.plusDays(1))) b = b.plusDays(1)
    val h = holidayEvent(first)!!; val long = ChronoUnit.DAYS.between(a, b) >= 2
    return own.map { Coming(it) } + if (long) Coming(h.copy(name = h.name.removeSuffix(" 연휴") + " 연휴", day = a), b) else Coming(h)
}
