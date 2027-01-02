package kr.itda.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** `곧`에 나오는 것의 종류와 처음 색 */
enum class SoonKind(val label: String, /** 점의 색 */ val dot: Long, /** 카드의 바탕과 글자가 나오는 색 */ val tint: Long) { PLAN("일정", 0xE0705F, 0x2C8068), DUTY("근무", 0x4A74CD, 0x3F64A8), TODO("할 일", 0xE2A026, 0xB26830), TRIP("여행", 0x269E80, 0x1B7496) }

/** `곧`에 나오는 하나. [at]과 [end]는 오늘 0시부터 센 분이다 */
data class SoonItem(val key: String, val kind: SoonKind, val name: String, val at: Int, /** 언제인지 */ val word: String, val side: String = "", /** 오른쪽의 시각 */ val clock: String = "", /** 5분 안으로 다가왔다 */ val near: Boolean = false, val ref: String = "", val day: LocalDate, /** 사용자가 달력에서 고른 색 */ val color: EventColor? = null, val night: Boolean = false)

/** 지나간 것 하나 */
data class PastItem(val key: String, val kind: SoonKind, val name: String, val day: LocalDate, val minute: Int, val ref: String = "", val color: EventColor? = null)

object Soon {
    /** 며칠 뒤까지 보는가 */ const val AHEAD = 14L
    /** 지난 것을 며칠 두는가 */ const val BACK = 14L
    private const val NEAR = 5
    private val WEEK = "월화수목금토일"

    /** 가까운 차례로 [max]개. 되풀이하는 일정은 가장 가까운 것 하나만 나온다 */
    fun next(events: List<Event>, work: WorkBook, todos: List<Todo>, /** 오늘 복습할 것 */ review: Int, trips: List<Trip>, today: LocalDate, now: Int, chosen: Map<String, EventColor> = emptyMap(), max: Int = 7, /** 출근, 퇴근, 육아시간도 넣는다. Home에서는 날짜 아래의 근무 칸이 맡는다 */ shifts: Boolean = true): List<SoonItem> {
        val late = DAY_MINUTES - 1; val last = today.plusDays(AHEAD); val out = ArrayList<SoonItem>()
        fun far(d: LocalDate) = ChronoUnit.DAYS.between(today, d).toInt()
        fun add(key: String, kind: SoonKind, name: String, d: LocalDate, start: Int?, end: Int?, ref: String, color: EventColor?, night: Boolean = false) { val n = far(d); val move = n * DAY_MINUTES
            if (start == null) { val word = if (n <= 0) "오늘" else if (n == 1) "내일" else "${n}일 뒤"; out += SoonItem(key, kind, name, if (n <= 0) late else move, word, if (n > 1) "${d.dayOfMonth}일 ${WEEK[d.dayOfWeek.value - 1]}요일" else "", ref = ref, day = d, color = color, night = night); return }
            val at = start + move; val left = at - now; val live = left <= 0
            out += SoonItem(key, kind, name, at, if (live) "지금" else if (at < DAY_MINUTES) "${duration(left)} 뒤" else if (n == 1) "내일" else "${n}일 뒤",
                if (live) end?.let { "${clock((it + move) % DAY_MINUTES)}까지" }.orEmpty() else if (at < DAY_MINUTES) "" else if (n == 1) clock(start % DAY_MINUTES) else "${d.dayOfMonth}일 ${WEEK[d.dayOfWeek.value - 1]}요일", if (!live && at < DAY_MINUTES) clock(at) else "", left <= NEAR, ref, d, color, night) }
        // 달력에도 적어 둔 여행은 여행 하나로 나온다
        events.filter { e -> trips.none { it.name == e.name && it.day == e.day.toEpochDay() } }.filter { !it.holiday && it.lastDay >= today && it.day <= last && (it.allDay || it.lastDay > today || it.end > now) }.sortedWith(compareBy({ it.day }, { it.allDay }, { it.start })).distinctBy { e -> e.series?.let { it + e.name } ?: e.id }.forEach { e -> add("e:${e.id}:${e.day}", SoonKind.PLAN, e.name, maxOf(e.day, today), e.start.takeIf { !e.allDay && e.day >= today }, e.end, e.id, e.color.takeIf { it != EventColor.HOME }) }
        val duty = work.nowOn(today, now).takeIf { shifts }; fun tint(s: Shift) = chosen[s.label]
        if (duty != null) { val n = duty.end / DAY_MINUTES; add("o:${today.plusDays(n.toLong())}:${duty.end % DAY_MINUTES}", SoonKind.DUTY, "퇴근", today.plusDays(n.toLong()), duty.end % DAY_MINUTES, null, "", tint(duty.shift)) }
        // 오늘의 휴가와 육아시간처럼 근무 사이에 비는 때
        if (shifts) work.spans(today).filter { it.off && it.record?.whole != true && it.end > now }.forEach { z -> add("l:$today:${z.start}", SoonKind.DUTY, z.record!!.title, today, z.start, z.end, "", chosen[Tints.LEAVE]) }
        // 다음에 시작할 근무 하나
        if (shifts) (0..AHEAD).firstNotNullOfOrNull { n -> val d = today.plusDays(n); work.spans(d).filter { it.record == null && it.start == it.shift.start && (n > 0 || it.start > now) }.minByOrNull { it.start }?.let { d to it } }?.let { (d, z) -> add("w:$d:${z.start}", SoonKind.DUTY, z.shift.title, d, z.start, z.end, "", tint(z.shift), z.shift.night) }
        // 시각이 없는 오늘 할 일은 한 줄로 모은다
        val live = todos.filter { it.done == null && it.from == null && it.day != null && it.day in today..last }; val (loose, rest) = live.partition { it.day == today && it.time == null }; val color = chosen[Tints.TODO]
        if (loose.size == 1) loose[0].let { add("t:${it.id}:$today", SoonKind.TODO, it.name, today, null, null, it.id, color) }
        else if (loose.isNotEmpty()) { add("ts:$today", SoonKind.TODO, "할 일 ${loose.size}개", today, null, null, "", color); out[out.lastIndex] = out.last().copy(side = loose.minBy { it.order }.name) }
        rest.filter { it.time == null || it.day!! > today || it.time > now }.forEach { add("t:${it.id}:${it.day}", SoonKind.TODO, it.name, it.day!!, it.time, null, it.id, color) }
        if (review > 0) add("r:$today", SoonKind.TODO, "복습 ${review}개", today, null, null, REVIEW, color)
        trips.filter { it.lastDay >= today.toEpochDay() && it.day <= last.toEpochDay() }.forEach { t -> val a = LocalDate.ofEpochDay(t.day); val b = LocalDate.ofEpochDay(t.lastDay); add("g:${t.id}:${t.day}", SoonKind.TRIP, t.name, maxOf(a, today), null, null, t.id, null)
            out[out.lastIndex] = out.last().let { x -> if (a <= today) x.copy(word = "${ChronoUnit.DAYS.between(a, today) + 1}일째", side = if (b == today) "오늘까지" else "${b.monthValue}월 ${b.dayOfMonth}일까지") else x.copy(side = "${a.monthValue}월 ${a.dayOfMonth}일" + if (a == b) "" else if (a.month == b.month) " – ${b.dayOfMonth}일" else " – ${b.monthValue}월 ${b.dayOfMonth}일") } }
        val all = out.sortedWith(compareBy({ it.at }, { it.kind })); val head = all.take(max)
        // 일이 많아도 가장 가까운 여행은 빠지지 않는다. 마지막 자리를 내준다
        return if (head.any { it.kind == SoonKind.TRIP }) head else all.firstOrNull { it.kind == SoonKind.TRIP }?.let { head.dropLast(if (head.size == max) 1 else 0) + it } ?: head
    }
    /** 복습을 여는 [SoonItem.ref] */ const val REVIEW = "review"

    /** 끝난 것들. 새것부터이고, 두 주가 지난 것과 [since](0시부터가 아니라 1970년부터 센 분) 전의 것은 나오지 않는다 */
    fun past(events: List<Event>, work: WorkBook, todos: List<Todo>, trips: List<Trip>, today: LocalDate, now: Int, since: Long, gone: Set<String>, chosen: Map<String, EventColor> = emptyMap()): List<PastItem> { val out = ArrayList<PastItem>(); val first = today.minusDays(BACK)
        fun add(key: String, kind: SoonKind, name: String, d: LocalDate, minute: Int, over: Int, ref: String, color: EventColor?) { val end = d.toEpochDay() * DAY_MINUTES + over; if (end > today.toEpochDay() * DAY_MINUTES + now || end < since || d < first || key in gone) return; out += PastItem(key, kind, name, d, minute, ref, color) }
        events.filter { !it.holiday && it.lastDay >= first && it.day <= today }.forEach { e -> add("e:${e.id}:${e.day}", SoonKind.PLAN, e.name, if (e.allDay) e.lastDay else e.day, if (e.allDay) -1 else e.start, if (e.allDay) DAY_MINUTES else (ChronoUnit.DAYS.between(e.day, e.lastDay) * DAY_MINUTES).toInt() + e.end, e.id, e.color.takeIf { it != EventColor.HOME }) }
        for (n in -1..BACK) { val d = today.minusDays(n); work.spans(d).filter { !it.off && it.record == null }.let { l -> l.filter { it.start == it.shift.start }.forEach { add("w:$d:${it.start}", SoonKind.DUTY, "${it.shift.title} 시작", d, it.start, it.start, "", chosen[it.shift.label]) }; l.filter { z -> z.end < DAY_MINUTES && l.none { it.start == z.end } && work.spans(d).none { it.start == z.end } }.forEach { add("o:$d:${it.end}", SoonKind.DUTY, "퇴근", d, it.end, it.end, "", chosen[it.shift.label]) } } }
        todos.filter { it.from == null && it.day != null && it.time != null }.forEach { add("t:${it.id}:${it.day}", SoonKind.TODO, it.name, it.day!!, it.time!!, it.time, it.id, chosen[Tints.TODO]) }
        trips.forEach { t -> add("g:${t.id}:${t.day}", SoonKind.TRIP, t.name, LocalDate.ofEpochDay(t.lastDay), -1, DAY_MINUTES, t.id, null) }
        return out.sortedWith(compareByDescending<PastItem> { it.day }.thenByDescending { it.minute }) }
    /** 지난 것을 묶는 날의 이름 */
    fun dayName(d: LocalDate, today: LocalDate) = when (d) { today -> "오늘"; today.minusDays(1) -> "어제"; else -> "${d.monthValue}월 ${d.dayOfMonth}일 ${WEEK[d.dayOfWeek.value - 1]}요일" }
}
