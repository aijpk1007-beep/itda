package kr.itda.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** 그 날이 든 주의 첫날 */
fun weekStart(day: LocalDate, mondayFirst: Boolean): LocalDate =
    day.minusDays((if (mondayFirst) day.dayOfWeek.value - 1 else day.dayOfWeek.value % 7).toLong())

/** 달력에 보일 주. 다른 달 날짜로 앞뒤를 채운다 */
fun monthWeeks(month: YearMonth, mondayFirst: Boolean): List<List<LocalDate>> =
    generateSequence(weekStart(month.atDay(1), mondayFirst)) { it.plusWeeks(1) }.takeWhile { it <= month.atEndOfMonth() }
        .map { w -> List(7) { w.plusDays(it.toLong()) } }.toList()

/** 한 주에 걸친 여러 날 일정의 띠. [from]과 [to]는 0부터 6까지의 칸, [row]는 겹치지 않는 줄 */
data class Band(val event: Event, val from: Int, val to: Int, val row: Int)

fun bands(week: List<LocalDate>, all: List<Event>, include: (Event) -> Boolean = { it.multiDay }): List<Band> {
    val free = mutableListOf<Int>()
    return all.filter { include(it) && it.lastDay >= week.first() && it.day <= week.last() }.sortedWith(compareBy({ it.day }, { it.id })).map { e ->
        val a = ChronoUnit.DAYS.between(week.first(), e.day).toInt().coerceAtLeast(0)
        val b = ChronoUnit.DAYS.between(week.first(), e.lastDay).toInt().coerceAtMost(week.lastIndex)
        var row = free.indexOfFirst { it < a }
        if (row < 0) { row = free.size; free += b } else free[row] = b
        Band(e, a, b, row)
    }
}

/** 겹치는 일정을 나란히 놓을 자리. 이어서 겹치는 묶음은 칸 수를 함께 쓴다 */
data class Lane(val event: Event, val index: Int, val count: Int)

fun lanes(events: List<Event>): List<Lane> {
    val out = mutableListOf<Lane>()
    val group = mutableListOf<Pair<Event, Int>>()
    val ends = mutableListOf<Int>()
    fun flush() { group.mapTo(out) { (e, i) -> Lane(e, i, ends.size) }; group.clear(); ends.clear() }
    for (e in events.filter { !it.allDay }.sortedWith(compareBy({ it.start }, { -it.end }))) {
        if (ends.isNotEmpty() && ends.max() <= e.start) flush()
        var i = ends.indexOfFirst { it <= e.start }
        if (i < 0) { i = ends.size; ends += e.end } else ends[i] = e.end
        group += e to i
    }
    flush()
    return out
}

/**
 * 하루 시간표의 세로 자리. 보통은 한 시간이 [hour]이고, 짧은 일정은 그 구간만 [min]까지 늘린다.
 * flow가 있는 일정은 줄이 다 들어가게 [need]만큼 늘린다.
 */
class TimeAxis(events: List<Event>, private val hour: Float, private val min: Float, private val need: (Event) -> Float = { min }) {
    private val marks: IntArray
    private val tops: FloatArray

    init {
        val timed = events.filter { !it.allDay }
        val points = ((0..24).map { it * 60 } + timed.flatMap { listOf(it.start, it.end) }).distinct().sorted()
        val gaps = FloatArray(points.size - 1) { (points[it + 1] - points[it]) * hour / 60 }
        for (e in timed.sortedBy { it.end - it.start }) {
            val inside = gaps.indices.filter { points[it] >= e.start && points[it + 1] <= e.end }
            val h = inside.sumOf { gaps[it].toDouble() }.toFloat()
            val low = maxOf(min, need(e))
            if (h > 0 && h < low) inside.forEach { gaps[it] *= low / h }
        }
        marks = points.toIntArray()
        tops = gaps.runningFold(0f, Float::plus).toFloatArray()
    }

    val height: Float get() = tops.last()

    fun y(minute: Int): Float {
        val i = segment { marks[it + 1] >= minute }
        return tops[i] + (minute - marks[i]) / (marks[i + 1] - marks[i]).toFloat() * (tops[i + 1] - tops[i])
    }

    fun minute(y: Float): Int {
        val i = segment { tops[it + 1] >= y }
        return (marks[i] + (y - tops[i]) / (tops[i + 1] - tops[i]) * (marks[i + 1] - marks[i])).toInt().coerceIn(0, DAY_MINUTES)
    }

    private inline fun segment(found: (Int) -> Boolean): Int = (0 until marks.lastIndex).firstOrNull(found) ?: (marks.lastIndex - 1)
}

/** 끌어서 옮기기와 길이 조절. 값은 모두 [SNAP]분 단위로 맞춘다 */
object Drag {
    fun snap(minute: Int): Int = Math.floorDiv(minute + SNAP / 2, SNAP) * SNAP
    fun move(e: Event, start: Int): Event {
        val l = e.end - e.start
        val s = snap(start).coerceIn(0, DAY_MINUTES - l)
        return e.copy(start = s, end = s + l)
    }
    fun top(e: Event, start: Int): Event = e.copy(start = snap(start).coerceIn(0, e.end - SNAP))
    fun bottom(e: Event, end: Int): Event = e.copy(end = snap(end).coerceIn(e.start + SNAP, DAY_MINUTES))
}

/** 보기 설정 */
enum class Show(val label: String) { ALL("전체"), DUTY("근무만"), EVENTS("일정만") }
enum class Past(val label: String) { FADE("흐리게"), KEEP("그대로"), HIDE("숨김") }

/** 근무만 볼 때도 공휴일은 남는다 */
fun Show.keeps(e: Event): Boolean = this != Show.DUTY || e.holiday

/** 목록 보기의 한 덩어리. 빈 날이 이어지면 하나로 묶는다. 자료를 이은 날은 빈 날이 아니다 */
sealed interface ListItem {
    data class Day(val day: LocalDate, val events: List<Event>, val work: DayWork?) : ListItem
    data class Gap(val from: LocalDate, val to: LocalDate) : ListItem
}

fun monthList(month: YearMonth, all: List<Event>, work: WorkBook, show: Show, tied: Set<LocalDate> = emptySet()): List<ListItem> = buildList {
    var gap: LocalDate? = null
    for (i in 1..month.lengthOfMonth()) {
        val d = month.atDay(i)
        val e = eventsOn(d, all).filter(show::keeps)
        val w = work.takeIf { it.used }?.on(d)
        if (e.isEmpty() && d !in tied && !(show == Show.DUTY && (w?.works == true || w?.records?.isNotEmpty() == true))) { if (gap == null) gap = d; continue }
        gap?.let { add(ListItem.Gap(it, d.minusDays(1))) }; gap = null
        add(ListItem.Day(d, e, w))
    }
    gap?.let { add(ListItem.Gap(it, month.atEndOfMonth())) }
}

/** 새 일정의 처음 시각. 비어 있고 아직 지나지 않은 시간을 고른다 */
fun firstFreeStart(day: LocalDate, all: List<Event>, today: LocalDate, now: Int): Int =
    listOf(10, 14, 16, 19, 21, 8).map { it * 60 }.firstOrNull { t ->
        (day != today || t > now) && all.none { !it.allDay && it.day == day && it.start < t + 60 && it.end > t }
    } ?: (9 * 60)

/** 하루 목록의 한 줄 */
sealed interface DayRow {
    data class Item(val event: Event, val showEnd: Boolean) : DayRow
    data class Free(val from: Int, val to: Int) : DayRow
    data class DutyEnd(val at: Int, val text: String = "근무 끝") : DayRow
    /** 지금 시각. [next]는 다음 일정의 시작이고 없으면 남은 일정이 없다 */
    data class Now(val at: Int, val next: Int?) : DayRow
}

/** 하루 목록. [now]는 오늘일 때만 준다. 30분보다 짧은 빈 시간은 쓰지 않는다 */
fun dayRows(events: List<Event>, spans: List<ShiftSpan>, now: Int?,
    /** 오늘 새벽이나 낮에 끝나는 근무만 적는다. 자정에 끊기는 야간은 끝난 것이 아니다 */
    marks: List<DutyMark> = spans.filter { it.end < DAY_MINUTES }.map { DutyMark(it.end, "근무 끝") }): List<DayRow> = buildList {
    val timed = events.filter { !it.allDay }
    events.filter { it.allDay }.forEach { add(DayRow.Item(it, false)) }
    var end: Int? = null
    var nowDone = now == null
    val dutyEnds = marks.toMutableList()
    fun free(a: Int, b: Int) {
        val from = if (now != null && now > a) (now + SNAP - 1) / SNAP * SNAP else a
        if (b - from >= 30) add(DayRow.Free(from, b))
    }
    timed.forEachIndexed { i, e ->
        val from = end
        if (!nowDone && now!! < e.start) {
            nowDone = true
            dutyEnds.filter { it.at <= now }.forEach { add(DayRow.DutyEnd(it.at, it.text)); dutyEnds -= it }
            add(DayRow.Now(now, e.start))
            dutyEnds.filter { it.at <= e.start }.forEach { add(DayRow.DutyEnd(it.at, it.text)); dutyEnds -= it }
        } else {
            var a = from
            dutyEnds.filter { it.at <= e.start }.sortedBy { it.at }.forEach { z ->
                if (a != null && z.at > a!!) { free(a!!, z.at); a = z.at }
                add(DayRow.DutyEnd(z.at, z.text)); dutyEnds -= z
            }
            a?.let { if (e.start > it) free(it, e.start) }
        }
        if (!nowDone && now!! < e.end) nowDone = true
        add(DayRow.Item(e, e.end - e.start >= 30 && timed.getOrNull(i + 1)?.start != e.end))
        end = maxOf(end ?: 0, e.end)
    }
    if (!nowDone && timed.isNotEmpty()) add(DayRow.Now(now!!, null))
    // 일정이 없어도 휴가나 교육으로 바뀐 근무는 적는다
    if (timed.isNotEmpty() || dutyEnds.any { it.text != "근무 끝" }) dutyEnds.sortedBy { it.at }.forEach { add(DayRow.DutyEnd(it.at, it.text)) }
}

/** 한 달에서 그날이 얼마나 바쁜지. 0부터 4까지 */
fun busy(day: LocalDate, all: List<Event>): Int = eventsOn(day, all).size.coerceAtMost(4)
