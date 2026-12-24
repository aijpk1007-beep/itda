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
    val span = work.spans(today).firstOrNull { it.end > now }
    if (next == null) {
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
    if (span != null) {
        if (now < span.start) { add(Said(" 근무는 ")); add(Said(clock(span.start), true)); add(Said("에 시작해요.")) }
        else if (span.end < DAY_MINUTES || !span.shift.night) { add(Said(" 근무는 ")); add(Said(duration(span.end - now), true)); add(Said(" 남았어요.")) }
    }
}

/** 다가오는 일정. 공휴일도 넣고 시작하는 날에 한 번만 센다 */
fun upcoming(all: List<Event>, today: LocalDate, max: Int = 4): List<Event> =
    (all.filter { it.day > today } + (1L..60L).mapNotNull { holidayEvent(today.plusDays(it)) })
        .sortedWith(compareBy({ it.day }, { !it.holiday }, { !it.allDay }, { it.start })).take(max)
