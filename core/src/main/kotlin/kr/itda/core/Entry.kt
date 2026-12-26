package kr.itda.core

import java.time.LocalDate

/** 숫자만 친 시각. 9는 09:00, 930은 09:30, 1830은 18:30이다. 시각이 아니면 null */
fun typedClock(text: String): Int? {
    val x = text.filter(Char::isDigit)
    if (x.isEmpty() || x.length > 4) return null
    val h = (if (x.length < 3) x else x.dropLast(2)).toInt(); val m = if (x.length < 3) 0 else x.takeLast(2).toInt()
    return (h * 60 + m).takeIf { m < 60 && (h < 24 || h == 24 && m == 0) }
}
/** 자정을 넘는 [range]에서 그 시각이 되는 분. 없으면 null */
fun within(clock: Int, range: IntRange): Int? = listOf(clock, clock + DAY_MINUTES).firstOrNull { it in range }

/** 처음 여는 복무. 시간표에서 고른 시간이 있으면 지킨다 */
fun WorkBook.record(id: String, kind: RecordKind, day: LocalDate, start: Int? = null, end: Int? = null, name: String = ""): WorkRecord {
    val base = base(day); val works = base?.works == true
    val real = planOn(day)?.shifts.orEmpty().filter { it.works }.ifEmpty { listOf(Shift.DAY, Shift.NIGHT) }
    val length = if (start != null && end != null) end - start else null
    return when (kind) {
        RecordKind.LEAVE -> {
            // 새벽 시간을 골랐으면 어제 시작한 밤 근무의 휴가다
            val late = start != null && base(day.minusDays(1))?.let { it.works && it.end > DAY_MINUTES + start } == true
            WorkRecord(id, kind, if (late) day.minusDays(1) else day, name = name, start = start?.let { if (late) it + DAY_MINUTES else it }, minutes = length ?: 0)
        }
        RecordKind.TRAINING -> WorkRecord(id, kind, day, name = name, start = start, end = start?.let { end ?: minOf(it + 60, DAY_MINUTES) })
        RecordKind.TRIP -> WorkRecord(id, kind, day, name = name, start = start ?: 540, end = end?.takeIf { it < DAY_MINUTES })
        RecordKind.COVER -> WorkRecord(id, kind, day, shift = real.firstOrNull { it != base } ?: real.first())
        // 쉬는 날 가운데 앞뒤 근무와 붙지 않는 날을 먼저 고른다
        RecordKind.SWAP -> WorkRecord(id, kind, day, shift = base?.takeIf { it.works } ?: real.first()).let { r ->
            val l = (1L..21L).map { r.copy(other = day.plusDays(it)) }; val free = l.filter { base(it.other!!)?.works != true }
            free.firstOrNull { problem(it) == null } ?: free.firstOrNull() ?: l.first()
        }
        RecordKind.OVERTIME -> WorkRecord(id, kind, day, start = if (works) null else start ?: 540, minutes = length ?: 60)
    }
}
/** 시간으로 쓰는 휴가가 근무 시간 안에 드는지. 근무를 모르면 따지지 않는다 */
fun WorkRecord.fits(base: Shift?): Boolean = base?.works != true || during(base)?.let { (a, b) -> a >= base.start && b <= base.end } ?: true
/** 다른 양식에서 들고 온 시간이 근무 밖이면 쓰지 않고, 길이만 지켜 근무 끝에 붙인다 */
fun WorkRecord.fitted(base: Shift?): WorkRecord = if (kind != RecordKind.LEAVE || fits(base)) this else copy(start = null, minutes = minOf(minutes, base!!.end - base.start))
/** 휴가 이름을 고른다. [keep]이면 고른 시간을 지키고 아니면 그 휴가에 맞는 길이로 바꾼다 */
fun WorkRecord.named(name: String, keep: Boolean): WorkRecord = if (keep) copy(name = name) else spend(if (name in LeaveNames.hourly) 120 else if (name == "반차") 240 else 0, null).copy(name = name)
/** 휴가의 길이. 0이면 하루 종일이다. 시작을 안 정했으면 근무 끝에 붙어 있고 정했으면 근무 안에 들게 당긴다 */
fun WorkRecord.spend(minutes: Int, base: Shift?): WorkRecord =
    if (minutes == 0) copy(minutes = 0, start = null) else copy(minutes = minutes, lastDay = day, start = start?.let { s -> if (base?.works == true) s.coerceIn(base.start, maxOf(base.start, base.end - minutes)) else s })
