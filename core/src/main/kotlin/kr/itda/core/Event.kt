package kr.itda.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val DAY_MINUTES = 1440
/** 끌어서 옮길 때와 가장 짧은 일정의 단위 */
const val SNAP = 10

/** 파스텔 열두 가지. 저장은 이름으로 한다. CAL, HOME, VIEW, NOTE는 네 가지뿐이던 때의 이름이라 바꾸지 않는다. 순서는 위젯의 바탕 그림 번호다 */
enum class EventColor(val label: String, /** 옅은 바탕 */ val soft: Long, /** 그 바탕과 흰 종이에서 읽히는 글자 */ val deep: Long, val softDark: Long, val deepDark: Long, /** 이름 옆의 가는 막대 */ val mid: Long) {
    HOME("하늘", 0xCFDCF4, 0x3F599A, 0x2B3F66, 0xAEBFF0, 0x6F8FCD), PINK("분홍", 0xF9D5D6, 0x9C3A52, 0x5F3038, 0xF5B4C0, 0xD98A92), GREEN("연두", 0xCFE4D4, 0x34682F, 0x29492F, 0xA9D6A0, 0x5FA07C),
    VIEW("보라", 0xE2D8F3, 0x6A4196, 0x443663, 0xCBB3EC, 0x8D7FD6), NOTE("살구", 0xFBDCC6, 0x814A20, 0x5E3D26, 0xF2B48F, 0xCF8A52), YELLOW("노랑", 0xF8EBC2, 0x735600, 0x53461F, 0xE6CB74, 0xC9A63C),
    WATER("물빛", 0xC9E6EF, 0x1B5F76, 0x1F4A57, 0x93CFE4, 0x5BA3BA), CAL("옥색", 0xC9E8E0, 0x2A644D, 0x1F4C42, 0x97D2B7, 0x52A287), PLUM("자두", 0xF3D3E6, 0x8A3372, 0x5A2E4B, 0xEDB0D9, 0xC274A8),
    GRASS("풀빛", 0xE0EAC4, 0x525D10, 0x41491F, 0xC9D67F, 0x9AAC4A), SAND("모래", 0xE9E0D3, 0x66543C, 0x4A4033, 0xD8C6AB, 0xA8937A), GRAY("회색", 0xDBDFE4, 0x4A5460, 0x3D444D, 0xC2CAD3, 0x8A94A0);
    companion object { fun of(name: String?): EventColor? = entries.firstOrNull { it.name == name } }
}

/** 달력 칸에 적는 그날의 근무. [key]로 색을 찾는다 */
data class Badge(val text: String, val key: String, val picture: String, val color: EventColor)

/** 근무, 휴가, 출장, 할 일, 공휴일의 색. 사용자가 고른 것이 없으면 처음 정한 색이다 */
object Tints {
    const val TODO = "할 일"; const val RED = "공휴일"; const val LEAVE = "휴가"; const val TRIP = "출장"; const val TRAINING = "교육"
    fun of(key: String, chosen: Map<String, EventColor>, tone: Tone? = null): EventColor = chosen[key] ?: when {
        key == TODO -> EventColor.PLUM
        key == RED -> EventColor.YELLOW
        key == TRIP -> EventColor.GRAY
        key == TRAINING -> EventColor.SAND
        key == Shift.REST.label -> EventColor.GRASS
        tone == Tone.DAY -> EventColor.HOME
        tone == Tone.EVENING -> EventColor.NOTE
        tone == Tone.NIGHT || tone == Tone.FULL -> EventColor.PINK
        tone == Tone.OFF -> EventColor.GREEN
        else -> chosen[LEAVE] ?: EventColor.VIEW
    }
    /** 색을 고를 수 있는 것. 쓰는 근무, 휴가, 나머지 차례다 */
    fun keys(book: WorkBook, leaves: List<String>): List<Pair<String, Tone?>> =
        (book.plans.flatMap { p -> p.shifts.filterIndexed { i, _ -> p.form == WorkForm.OFFICE || i in p.order } }.map { it.label to it.tone } +
            (listOf(LEAVE) + leaves + book.records.filter { it.kind == RecordKind.LEAVE && it.whole }.map { it.name }).filter { it.isNotBlank() }.map { it to null } +
            listOf(TRIP, TRAINING, TODO, RED).map { it to null }).distinctBy { it.first }
    fun encode(m: Map<String, EventColor>) = m.entries.joinToString("\n") { "${it.key}\t${it.value.name}" }
    fun decode(t: String): Map<String, EventColor> = t.split('\n').mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { (k, v) -> EventColor.of(v)?.let { k to it } } }.toMap()
}

/** 그날 근무를 한 낱말로. 하루를 비운 휴가, 출장, 근무 차례로 보고 쉬는 날의 '비번'도 적는다 */
fun DayWork.badge(chosen: Map<String, EventColor>): Badge? {
    val star = if (duty) "★" else ""
    val trip = records.firstOrNull { it.kind == RecordKind.TRIP }
    val a = away
    return when {
        a != null && a.kind == RecordKind.LEAVE -> a.name.ifBlank { Tints.LEAVE }.let { Badge(it + star, it, if (it == "병가") "💊" else "🏖️", Tints.of(it, chosen)) }
        a != null -> Badge(Tints.TRAINING + star, Tints.TRAINING, "📖", Tints.of(Tints.TRAINING, chosen))
        trip != null -> Badge(Tints.TRIP + star, Tints.TRIP, "🚗", Tints.of(Tints.TRIP, chosen))
        else -> main?.let { s -> Badge(label + star, s.label, when (s.tone) { Tone.DAY -> "☀️"; Tone.EVENING -> "🌆"; Tone.OFF -> "🏠"; else -> "🌙" }, Tints.of(s.label, chosen, s.tone)) }
    }
}

/** 하루 종일 맞는 말로 적는 출퇴근. 낮 근무는 나오는 때, 밤을 넘기는 근무는 들어가는 때다 */
val DayWork.hours: String get() {
    val works = shifts.filter { it.works }; if (away != null || works.isEmpty()) return ""
    text.split(" · ").firstOrNull { it.endsWith(" 퇴근") || it.endsWith(" 출근") }?.let { return it }
    return works.maxBy { it.end }.let { if (it.end > DAY_MINUTES) "${clock(it.start)} 출근" else "${clock(it.end)} 퇴근" }
}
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
fun repeatDays(first: LocalDate, repeat: Repeat, work: WorkBook, until: LocalDate = first.plusYears(1)): List<LocalDate> {
    if (repeat == Repeat.NONE) return listOf(first)
    val all = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= until }
    return when (repeat) {
        Repeat.WEEKLY -> all.filter { it.dayOfWeek == first.dayOfWeek }
        Repeat.DAY_SHIFT -> all.filter { work.has(it, Tone.DAY) }
        else -> all.filter { work.has(it, Tone.NIGHT) }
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
