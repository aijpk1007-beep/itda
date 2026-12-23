package kr.itda.ui.cal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Event
import kr.itda.core.EventColor
import kr.itda.core.Repeat
import kr.itda.core.SNAP
import kr.itda.core.Show
import kr.itda.core.clock
import kr.itda.core.eventsOn
import kr.itda.core.firstFreeStart
import kr.itda.core.keeps
import kr.itda.core.repeatDays
import kr.itda.data.ViewPrefs

enum class Mode(val label: String) { MONTH("월"), WEEK("주"), LIST("목록"), YEAR("한눈에") }
enum class Field(val label: String) { DAY("날짜"), START("시작"), END("끝"), REPEAT("반복") }

/** 일정 창에서 고치고 있는 내용 */
data class Draft(val event: Event, val isNew: Boolean, val repeat: Repeat = Repeat.NONE, val field: Field = Field.DAY, val problem: String? = null)
class Notice(val text: String, val undo: (() -> Unit)? = null)

/** 캘린더 화면의 상태. 저장은 [change]로 넘긴다 */
@Stable
class CalState(prefs: ViewPrefs, now: LocalDateTime, private val savePrefs: (ViewPrefs) -> Unit, private val change: (put: List<Event>, remove: List<String>) -> Unit) {
    var now by mutableStateOf(now)
    val today: LocalDate by derivedStateOf { this.now.toLocalDate() }
    val minute: Int get() = now.hour * 60 + now.minute
    var events by mutableStateOf(emptyList<Event>())
    var prefs by mutableStateOf(prefs); private set
    var mode by mutableStateOf(Mode.MONTH)
    var day by mutableStateOf(now.toLocalDate())
    var month: YearMonth by mutableStateOf(YearMonth.from(now))
    /** 휴대폰에서 고른 주 아래에 펼친 하루 */
    var band by mutableStateOf(true)
    var dayOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    var timeline by mutableStateOf(false)
    var heatDuty by mutableStateOf(false)
    var draft by mutableStateOf<Draft?>(null)
    var notice by mutableStateOf<Notice?>(null)
    var direction by mutableStateOf(1); private set

    fun set(p: ViewPrefs) { prefs = p; savePrefs(p) }
    fun on(d: LocalDate): List<Event> = eventsOn(d, events)
    fun shown(d: LocalDate): List<Event> = on(d).filter(prefs.show::keeps)
    fun past(e: Event) = e.isPast(today, minute)

    fun pick(d: LocalDate, toggle: Boolean) {
        if (toggle && d == day && band) { band = false; return }
        select(d); band = true
    }
    fun select(d: LocalDate) {
        day = d
        val m = YearMonth.from(d)
        if (m != month) { direction = if (m > month) 1 else -1; month = m }
    }
    fun openDay(d: LocalDate, sheet: Boolean) { select(d); band = true; dayOpen = sheet }
    fun go(m: YearMonth) { direction = if (m > month) 1 else -1; month = m; day = if (m == YearMonth.from(today)) today else m.atDay(1); band = false }
    fun goToday() { select(today); band = true; if (mode == Mode.YEAR) mode = Mode.MONTH }
    fun show(m: Mode) { mode = m; dayOpen = false; settingsOpen = false; month = YearMonth.from(day) }

    /** 열린 것부터 하나씩 닫는다. 닫을 것이 없으면 false */
    fun back(): Boolean {
        when {
            draft != null -> draft = null
            settingsOpen -> settingsOpen = false
            dayOpen -> dayOpen = false
            timeline -> timeline = false
            mode == Mode.YEAR -> mode = Mode.MONTH
            else -> return false
        }
        return true
    }

    fun create(d: LocalDate = day, start: Int? = null, length: Int = 60) {
        val s = (start ?: firstFreeStart(d, events, today, minute)).coerceIn(0, DAY_MINUTES - SNAP)
        draft = Draft(Event(UUID.randomUUID().toString(), "", d, s, (s + length).coerceAtMost(DAY_MINUTES)), true, field = if (start != null) Field.START else Field.DAY)
    }
    fun edit(e: Event) {
        if (e.holiday) { notice = Notice("${e.name}, 공휴일이에요"); return }
        draft = Draft(if (e.allDay) e.copy(start = 540, end = 600) else e, false)
    }
    fun change(f: (Event) -> Event) { draft = draft?.let { it.copy(event = f(it.event), problem = null) } }

    fun save(): Boolean {
        val d = draft ?: return false
        val name = d.event.name.trim()
        if (name.isEmpty()) { draft = d.copy(problem = "일정 이름을 적어 주세요"); return false }
        val e = d.event.let { it.copy(name = name, start = if (it.allDay) 0 else it.start, end = if (it.allDay) DAY_MINUTES else it.end, lastDay = if (it.allDay) maxOf(it.day, it.lastDay) else it.day) }
        val days = if (d.isNew) repeatDays(e.day, d.repeat, prefs.cycle) else listOf(e.day)
        if (days.isEmpty()) { draft = d.copy(problem = "먼저 보기 설정에서 오늘 근무를 골라 주세요"); return false }
        val series = if (days.size > 1) UUID.randomUUID().toString() else e.series
        val put = days.mapIndexed { i, x -> e.movedTo(x).copy(id = if (i == 0) e.id else UUID.randomUUID().toString(), series = series) }
        apply(put, emptyList())
        draft = null
        select(put.first().day); band = true
        if (d.isNew) notice = Notice(put.first().day.let { "${it.monthValue}월 ${it.dayOfMonth}일" } + if (put.size > 1) "부터 ${put.size}번 넣었어요" else "에 넣었어요") { apply(emptyList(), put.map { it.id }) }
        return true
    }

    fun laterInSeries(e: Event): List<Event> = if (e.series == null) listOf(e) else events.filter { it.series == e.series && it.day >= e.day }
    fun delete(gone: List<Event>) {
        apply(emptyList(), gone.map { it.id })
        draft = null
        notice = Notice(if (gone.size > 1) "일정 ${gone.size}개를 지웠어요" else "일정을 지웠어요") { apply(gone, emptyList()) }
    }

    /** 끌어서 옮기거나 길이를 바꾼 결과. 반복 일정도 그날 것만 바뀐다 */
    fun move(from: Event, to: Event) {
        if (from == to) return
        apply(listOf(to), emptyList())
        val moved = to.end - to.start == from.end - from.start
        val date = if (to.day != from.day) "${to.day.monthValue}월 ${to.day.dayOfMonth}일" else ""
        val time = if (to.allDay || to.start == from.start && to.end == from.end) "" else "${clock(to.start)} – ${clock(to.end)}"
        notice = Notice(listOf(date, time).filter { it.isNotEmpty() }.joinToString(" ") + if (moved) "로 옮겼어요" else "로 바꿨어요") { apply(listOf(from), emptyList()) }
    }

    /** 화면에 먼저 보이고 저장한다 */
    private fun apply(put: List<Event>, remove: List<String>) {
        val ids = put.mapTo(HashSet()) { it.id } + remove
        events = events.filter { it.id !in ids } + put
        change(put, remove)
    }
}
