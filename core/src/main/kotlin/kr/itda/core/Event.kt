package kr.itda.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val DAY_MINUTES = 1440
/** 끌어서 옮길 때와 가장 짧은 일정의 단위 */
const val SNAP = 10

enum class EventColor { CAL, HOME, VIEW, NOTE }
enum class Reminder(val label: String, val minutes: Int?) { NONE("없음", null), TEN("10분 전", 10), HOUR("1시간 전", 60), DAY("하루 전", 1440) }
enum class Repeat(val label: String) { NONE("안 함"), WEEKLY("매주"), DAY_SHIFT("주간근무마다"), NIGHT_SHIFT("야간근무마다") }

/** 일정 하나. 시각은 그날 0시부터 센 분. [lastDay]는 여러 날 일정의 마지막 날이고 하루짜리는 [day]와 같다 */
data class Event(
    val id: String,
    val name: String,
    val day: LocalDate,
    val start: Int,
    val end: Int,
    val allDay: Boolean = false,
    val lastDay: LocalDate = day,
    val color: EventColor = EventColor.HOME,
    val reminder: Reminder = Reminder.NONE,
    val dday: Boolean = false,
    /** 함께 만든 반복 일정은 같은 번호를 쓴다 */
    val series: String? = null,
    val holiday: Boolean = false,
    /** 일정 옆 한 줄 메모 */
    val note: String = "",
    /** 할 순서(flow) */
    val steps: List<Step> = emptyList(),
) {
    val multiDay: Boolean get() = lastDay > day
    operator fun contains(d: LocalDate): Boolean = d in day..lastDay

    fun isPast(today: LocalDate, now: Int): Boolean = lastDay < today || day == today && !allDay && end <= now

    /** 날짜만 옮긴다. 여러 날 일정은 길이를 지킨다 */
    fun movedTo(d: LocalDate): Event = copy(day = d, lastDay = d.plusDays(ChronoUnit.DAYS.between(day, lastDay)))

    /** 가까운 날부터 보이는 표시. 켜지 않았거나 지난 일정은 없다 */
    fun ddayLabel(today: LocalDate): String? = when {
        !dday || lastDay < today -> null
        day > today -> "D-${ChronoUnit.DAYS.between(today, day)}"
        else -> "D-Day"
    }
}

fun holidayEvent(day: LocalDate): Event? = Holidays.nameOf(day)?.let {
    Event("holiday-$day", it, day, 0, DAY_MINUTES, allDay = true, holiday = true)
}

/** 그날 일정. 공휴일, 하루 종일, 시작 시각 순서 */
fun eventsOn(day: LocalDate, all: List<Event>): List<Event> =
    listOfNotNull(holidayEvent(day)) + all.filter { day in it }.sortedWith(compareBy({ !it.allDay }, { it.start }, { it.end }, { it.name }))

/** 시간이 겹치는 첫 일정 */
fun overlapping(draft: Event, all: List<Event>): Event? = if (draft.allDay) null else
    all.filter { !it.allDay && it.id != draft.id && it.day == draft.day && it.start < draft.end && it.end > draft.start }.minByOrNull { it.start }

/** 반복해서 넣을 날짜. 첫날을 포함해 [until]까지 */
fun repeatDays(first: LocalDate, repeat: Repeat, cycle: ShiftCycle?, until: LocalDate = first.plusYears(1)): List<LocalDate> {
    if (repeat == Repeat.NONE) return listOf(first)
    val all = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= until }
    return when (repeat) {
        Repeat.WEEKLY -> all.filter { it.dayOfWeek == first.dayOfWeek }
        Repeat.DAY_SHIFT -> all.filter { cycle?.on(it) == Shift.DAY }
        else -> all.filter { cycle?.on(it) == Shift.NIGHT }
    }.toList()
}

fun ddays(all: List<Event>, today: LocalDate): List<Event> = all.filter { it.ddayLabel(today) != null }.sortedBy { it.day }

fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
fun duration(minutes: Int): String = listOfNotNull(
    (minutes / 60).takeIf { it > 0 }?.let { "${it}시간" }, (minutes % 60).takeIf { it > 0 }?.let { "${it}분" },
).joinToString(" ").ifEmpty { "0분" }

/** 알릴 시각. 하루 종일 일정은 그날 아침 9시를 기준으로 한다 */
fun Event.remindAt(): java.time.LocalDateTime? = reminder.minutes?.let {
    day.atStartOfDay().plusMinutes((if (allDay) 9 * 60 else start).toLong()).minusMinutes(it.toLong())
}
