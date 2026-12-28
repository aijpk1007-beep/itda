package kr.itda.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** 휴대폰 달력(삼성 캘린더, 구글 캘린더 등)의 일정 하나. 되풀이하는 일정은 날마다 하나씩이다. 시각은 1970년부터 센 밀리초 */
data class PhoneEvent(val eventId: Long, val name: String, val begin: Long, val end: Long, val allDay: Boolean, val repeats: Boolean, val place: String = "")

/** 휴대폰 달력에서 온 일정을 it:da의 일정으로 옮기고, 다시 가져올 때 무엇이 달라졌는지 가린다. 휴대폰 달력은 읽기만 한다 */
object PhoneCal {
    private const val MARK = "cal:"
    fun from(e: Event) = e.id.startsWith(MARK)
    /** 휴대폰 달력의 번호는 기기마다 따로 매겨져 서로 겹친다. 동기화하는 기기는 [mark]를 끼워 다른 기기의 것과 가른다 */
    fun own(id: String, mark: String) = if (mark.isEmpty() || !id.startsWith(MARK) || '.' in id) id else "$MARK$mark.${id.removePrefix(MARK)}"

    fun event(x: PhoneEvent, zone: ZoneId): Event {
        // 하루 종일 일정은 세계 표준시의 0시부터 다음 날 0시까지로 적혀 있다
        val z = if (x.allDay) ZoneOffset.UTC else zone
        val a = Instant.ofEpochMilli(x.begin).atZone(z).toLocalDateTime(); val b = Instant.ofEpochMilli(maxOf(x.begin, x.end)).atZone(z).toLocalDateTime()
        val day = a.toLocalDate(); val start = a.hour * 60 + a.minute; val stop = b.hour * 60 + b.minute
        // 0시에 끝나면 앞날까지다
        val last = if (stop == 0 && b.toLocalDate() > day) b.toLocalDate().minusDays(1) else b.toLocalDate()
        val base = Event(MARK + x.eventId + if (x.repeats) ":$day" else "", x.name.replace(Regex("\\s+"), " ").trim().ifEmpty { "제목 없음" }, day, 0, DAY_MINUTES, series = if (x.repeats) MARK + x.eventId else null)
        val place = x.place.replace(Regex("\\s+"), " ").trim()
        fun say(vararg t: String) = t.filter { it.isNotEmpty() }.joinToString(", ")
        return when {
            x.allDay -> base.copy(allDay = true, lastDay = last, note = place)
            last == day -> { val end = if (stop == 0 && b.toLocalDate() > day) DAY_MINUTES else stop; val s = minOf(start, DAY_MINUTES - SNAP); base.copy(start = s, end = maxOf(end, s + SNAP), note = place) }
            // it:da의 시간 일정은 하루 안에 있다. 밤을 넘기면 그날 끝까지로 두고 끝나는 때를 적는다
            x.end - x.begin <= 24 * 3_600_000L -> base.copy(start = minOf(start, DAY_MINUTES - SNAP), end = DAY_MINUTES, note = say("다음 날 ${clock(stop)}까지", place))
            else -> base.copy(allDay = true, lastDay = last, note = say("${clock(start)}부터 마지막 날 ${clock(if (stop == 0) DAY_MINUTES else stop)}까지", place))
        }
    }

    /** 가져왔을 때의 모습. 그 뒤 어느 쪽에서 고쳤는지 이것으로 안다 */
    fun mark(e: Event) = listOf(e.name, e.day, e.lastDay, e.start, e.end, e.allDay, e.note).joinToString("\u0001")

    /** [skipped]는 전에 가져왔는데 it:da에서 지운 것, [same]은 이미 똑같이 있는 것의 수다 */
    class Plan(val add: List<Event>, val change: List<Event>, val gone: List<Event>, val skipped: List<Event>, val same: Int, /** 다음에 견줄 모습 */ val known: Map<String, String>)

    /**
     * [got]은 [from]부터 [to]까지 고른 달력에서 읽은 것, [known]은 지난번에 가져온 모습이다. [tied]면 메모나 노트가 이어져 있어 지우지 않는다.
     * 휴대폰에서 바뀐 것은 이름과 때만 고치고 색, 알림, flow, 적어 둔 메모는 그대로 둔다
     */
    fun plan(got: List<Event>, now: List<Event>, known: Map<String, String>, from: LocalDate, to: LocalDate, again: Boolean = false, tied: (Event) -> Boolean): Plan {
        val here = now.associateBy { it.id }; val next = known.toMutableMap(); var same = 0
        val add = mutableListOf<Event>(); val change = mutableListOf<Event>(); val skipped = mutableListOf<Event>()
        fun key(e: Event) = listOf(e.name, e.day, e.lastDay, e.start, e.end, e.allDay)
        // 다른 기기에서 가져온 것도 손으로 적은 것처럼 본다
        val ids = got.mapTo(HashSet()) { it.id }
        val typed = now.filterNot { from(it) && (it.id in known || it.id in ids) }.mapTo(HashSet(), ::key)
        for (g in got.distinctBy { it.id }) {
            val old = here[g.id]; val was = known[g.id]; val mark = mark(g)
            when {
                old == null && was != null && !again -> skipped += g
                // 손으로 이미 적어 둔 똑같은 일정은 두 번 넣지 않는다
                old == null && key(g) in typed -> same++
                old == null -> { add += g; next[g.id] = mark }
                was == null || was == mark -> { same++; next[g.id] = mark }
                else -> { val e = old.copy(name = g.name, day = g.day, lastDay = g.lastDay, start = g.start, end = g.end, allDay = g.allDay, note = if (old.note.isEmpty() || was.substringAfterLast('\u0001') == old.note) g.note else old.note)
                    if (e == old) same++ else change += e; next[g.id] = mark }
            }
        }
        // 휴대폰에서 없어진 것. 손대지 않은 것만 뺀다
        val gone = now.filter { from(it) && it.id !in ids && it.day in from..to && known[it.id] == mark(it) && it.steps.isEmpty() && !it.dday && !tied(it) }
        gone.forEach { next -= it.id }
        return Plan(add, change, gone, skipped, same, next)
    }
}
