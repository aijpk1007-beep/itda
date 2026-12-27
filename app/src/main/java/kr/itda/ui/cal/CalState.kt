package kr.itda.ui.cal

import kr.itda.core.fitted
import kr.itda.core.todos
import kr.itda.core.rolled
import kr.itda.core.on
import kr.itda.core.toggled
import kr.itda.core.LeaveNames
import kr.itda.core.WorkRecord
import kr.itda.core.record
import kr.itda.core.WorkPlan
import kr.itda.core.WorkBook
import kr.itda.core.TodoText
import kr.itda.core.Todo
import kr.itda.core.RecordKind
import kr.itda.core.DutyTurn
import kr.itda.core.DayWork
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID
import kr.itda.core.Board
import kr.itda.core.Spot
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.MAX_STEPS
import kr.itda.core.Memo
import kr.itda.core.MemoGuess
import kr.itda.core.MemoText
import kr.itda.core.Step
import kr.itda.core.nearDay
import kr.itda.core.nextToday
import kr.itda.core.Repeat
import kr.itda.core.SNAP
import kr.itda.core.Show
import kr.itda.core.Tie
import kr.itda.core.Place
import kr.itda.core.Tied
import kr.itda.core.StepKind
import kr.itda.core.TodoRepeat
import kr.itda.core.clock
import kr.itda.core.eventsOn
import kr.itda.core.firstFreeStart
import kr.itda.core.keeps
import kr.itda.core.repeatDays
import kr.itda.data.ViewPrefs
import kr.ocrnote.core.note.timeLines
import kr.ocrnote.ui.note.PageText
import kr.ocrnote.ui.note.UseFor

enum class Mode(val label: String) { MONTH("월"), WEEK("주"), LIST("목록"), YEAR("한눈에") }
enum class Field(val label: String) { DAY("날짜"), START("시작"), END("끝"), REPEAT("반복") }

/** 일정 창에서 고치고 있는 내용 */
data class Draft(val event: Event, val isNew: Boolean, val repeat: Repeat = Repeat.NONE, val field: Field = Field.DAY, val problem: String? = null,
    /** 이 메모에서 만든 일정. [tie]면 메모를 이음으로 남기고 아니면 메모가 일정이 된다 */
    val memoId: String? = null, val tie: Boolean = false, /** 새 일정에 이을 공책이나 교재 */ val material: Tie? = null, /** 처음 모습. 달라졌으면 닫기 전에 묻는다 */ val from: Event = event, /** 시간표에서 시간을 골라 열었다 */ val timed: Boolean = false)
/** 복무 창 아래 판에서 고르는 것 */
enum class WorkField(val label: String) { KIND("종류"), SHIFT("근무"), OUT("빼는 날"), IN("서는 날"), DAY("날짜"), START("시작"), END("끝"), LAST("끝나는 날") }
/** 복무 창에서 고치고 있는 내용 */
data class WorkDraft(val record: WorkRecord, val isNew: Boolean, val field: WorkField = WorkField.DAY, val problem: String? = null,
    /** 시간을 골라 두었으면 종류를 바꿔도 지킨다 */ val timed: Boolean = false, /** 휴가 이름을 직접 적는 중 */ val free: Boolean = false, val from: WorkRecord = record)
/** 일정, 할 일, 복무. 같은 창에서 위의 단추로 바꾼다 */
enum class Form(val label: String) { EVENT("일정"), TODO("할 일"), WORK("복무") }
enum class TodoField(val label: String) { DAY("날짜"), TIME("시각"), REPEAT("반복") }
/** 아래 판에서 직접 고른 값. 고르지 않았으면 글에서 알아들은 것을 쓴다 */
data class Own<T>(val value: T)
/** 넣고 있는 할 일. [base]는 창을 연 날이다 */
data class TodoDraft(val id: String, val base: LocalDate?, val text: String = "", val day: Own<LocalDate?>? = null, val time: Own<Int?>? = null, val repeat: Own<TodoRepeat>? = null, val before: Int? = 0, val loud: Boolean = false,
    val field: TodoField = TodoField.DAY, val problem: String? = null, /** 열리면 바로 글을 쓴다 */ val quick: Boolean = false) {
    val touched get() = text.isNotBlank() || day != null || time != null || repeat != null || before != 0 || loud
}
class Notice(val text: String, /** 바로 가는 단추 */ val go: Pair<String, () -> Unit>? = null, val undo: (() -> Unit)? = null)

/** 저장할 것. 되돌리기도 이것 하나로 한다 */
class Change(val put: List<Event> = emptyList(), val remove: List<String> = emptyList(), val memos: List<Memo> = emptyList(), val memosGone: List<String> = emptyList(),
    val ties: List<Tie> = emptyList(), val tiesGone: List<String> = emptyList(), val boards: List<Board> = emptyList(),
    val todos: List<Todo> = emptyList(), val todosGone: List<String> = emptyList(), val records: List<WorkRecord> = emptyList(), val recordsGone: List<String> = emptyList())

/** 이음이 걸리는 곳. 일정이거나 날짜 자체다. 할 일은 "todo:번호", 휴가 종류는 "leave:이름"으로 적는다 */
data class Target(val eventId: String? = null, val day: LocalDate? = null)

/** 아래에서 올라오는 창 */
sealed interface Sheet {
    /** null이면 일정 창에서 적고 있는 새 일정의 flow */
    data class FlowEdit(val eventId: String?) : Sheet
    data class Card(val eventId: String) : Sheet
    data class MemoEdit(val id: String, val more: Boolean = false) : Sheet
    /** 메모를 어디에 이을지 고른다 */
    data class Place(val memoId: String, /** 지금 자리를 두고 한 곳 더 */ val more: Boolean = false) : Sheet
    /** 보고 있는 공책이나 교재 쪽을 어디에 이을지 고른다 */
    data class PlaceBook(val options: List<Tie>, /** 쪽에서 한 부분을 고르러 간다 */ val cut: (() -> Unit)? = null, /** 어디에가 이미 정해졌으면 그곳 */ val to: Target? = null) : Sheet
    /** 한 자료를 쓰는 곳들. [here]는 지금 자리의 이음이고 [from]은 돌아올 자리다 */
    data class Knot(val hub: Tie, val here: String? = null, val from: kr.itda.core.Place? = null) : Sheet
    /** 문서나 노트 한 권의 이음 목록 */
    data class Knots(val noteId: String, val textbook: Boolean) : Sheet
    /** 이 자료가 이어진 곳들 */
    data class Where(val ties: List<Tie>) : Sheet
    /** 공책의 목록을 어느 일정의 flow로 보낼지 고른다 */
    data class FlowInto(val text: String, val tie: Tie) : Sheet
    /** 휴대폰에서 글로 쓴 시간 줄을 일정으로 넣는다 */
    data class Lines(val note: String) : Sheet
    data class Attach(val to: Target) : Sheet
    data class Ties(val of: Target) : Sheet
    /** 이음 판에 넣을 것을 고른다 */
    data class BoardAdd(val eventId: String) : Sheet
    /** 원본이 없어진 이음. 함께 저장해 둔 그림을 보인다 */
    data class Kept(val tie: Tie) : Sheet
    data class TodoEdit(val id: String) : Sheet
    data object TodoSettings : Sheet
    data object Cuts : Sheet
    data object Colors : Sheet
    /** 그날의 근무와 기록. [kind]가 있으면 바로 그 기록을 적는다 */
    /** 그날의 근무와 복무 종류 고르기 */ data class Work(val day: LocalDate, /** 시간표에서 고른 시간 */ val start: Int? = null, val end: Int? = null) : Sheet
    /** 쓰던 일정을 그만둘지 */
    data object Quit : Sheet
    /** 무엇을 넣을지 고른다 */
    data class Add(val day: LocalDate) : Sheet
    /** 출장을 시작했을 때 끝나는 시각을 묻는다 */
    data class TripEnd(val id: String) : Sheet
    /** 이은 사진을 크게 본다 */
    data class Photo(val tie: Tie) : Sheet
}

/** 앱 전체가 함께 쓰는 상태. 저장은 [change]로 넘긴다 */
@Stable
class CalState(prefs: ViewPrefs, now: LocalDateTime, private val savePrefs: (ViewPrefs) -> Unit, private val change: (Change) -> Unit) {
    var now by mutableStateOf(now)
    val today: LocalDate by derivedStateOf { this.now.toLocalDate() }
    val minute: Int get() = now.hour * 60 + now.minute
    var events by mutableStateOf(emptyList<Event>())
    var memos by mutableStateOf(emptyList<Memo>())
    var links by mutableStateOf(emptyList<Tie>())
    var boards by mutableStateOf(emptyList<Board>())
    var todos by mutableStateOf(emptyList<Todo>())
    var records by mutableStateOf(emptyList<WorkRecord>())
    val book: WorkBook by derivedStateOf { WorkBook(this.prefs.plans, this.prefs.turn, records) }
    /** 그날의 근무. 근무를 쓰지 않으면 null */
    fun work(d: LocalDate): DayWork? = book.takeIf { it.used }?.on(d)
    /** 근무 설정 화면 */
    var workOpen by mutableStateOf(false)
    /** 찾기를 어느 탭에서 열었는지. 닫혀 있으면 null이다 */
    var find by mutableStateOf<Int?>(null)
    val finding = kr.itda.ui.Finding()
    fun startFinding(from: Int = tab) { finding.clear(); settingsOpen = false; find = from }
    /** 펼쳐 놓은 이음 판의 일정 */
    var board by mutableStateOf<String?>(null)
    /** 일정에서 연 공책 (일정, 공책). 여기에 쓰면 저절로 이어진다 */
    var watching by mutableStateOf<Pair<String, String>?>(null)
    /** 일정에서 연 교재 (일정, 교재). 일정용으로 쓸 때 이 일정이 먼저 나온다 */
    var reading by mutableStateOf<Pair<String, String>?>(null)
    var prefs by mutableStateOf(prefs); private set
    var tab by mutableStateOf(0)
    /** Home의 스크롤. 다른 화면에 다녀와도 보던 자리다 */
    val homeScroll = androidx.compose.foundation.ScrollState(0)
    val homeList = androidx.compose.foundation.lazy.LazyListState()
    /** Home에서 보는 날 */
    var home: LocalDate by mutableStateOf(now.toLocalDate())
    /** 하루 목록에서 펼친 일정. 고르지 않았으면 다음 일정이 펼쳐진다 */
    private var openRow by mutableStateOf<Pair<LocalDate, String>?>(null)
    var sheet by mutableStateOf<Sheet?>(null)
    var mode by mutableStateOf(Mode.MONTH)
    var day by mutableStateOf(now.toLocalDate())
    var month: YearMonth by mutableStateOf(YearMonth.from(now))
    /** 휴대폰에서 고른 주 아래에 펼친 하루 */
    var band by mutableStateOf(true)
    var dayOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    /** 일정을 들고 있는 동안에는 달이 넘어가지 않는다 */
    var carrying by mutableStateOf(false)
    var timeline by mutableStateOf(false)
    var heatDuty by mutableStateOf(false)
    var draft by mutableStateOf<Draft?>(null)
    var work by mutableStateOf<WorkDraft?>(null)
    var task by mutableStateOf<TodoDraft?>(null)
    /** 일정, 할 일, 복무 가운데 하나를 쓰고 있다 */
    val writing get() = draft != null || work != null || task != null
    /** 일정, 할 일, 복무를 오갈 때 두고 온 쪽. 적은 이름이 남아 있게 한다 */
    private var asideTask: TodoDraft? = null
    private var asideEvent: Draft? = null
    private var asideWork: WorkDraft? = null
    var notice by mutableStateOf<Notice?>(null)
    var direction by mutableStateOf(1); private set

    /** 시각이 바뀐다. 오늘을 보고 있었으면 자정이 지나 새 오늘을 본다 */
    fun tick(t: LocalDateTime) {
        val was = today
        now = t
        if (today != was) { if (home == was) home = today; if (day == was) select(today); roll() }
    }

    /** 백업을 되돌린 뒤. 저장한 설정을 다시 읽은 것이다 */
    fun renewed(p: ViewPrefs) { prefs = p; notice = null; sheet = null; board = null }
    fun set(p: ViewPrefs) { prefs = p; savePrefs(p) }
    /** 그날의 일정. 달력은 같은 날을 여러 번 물으니 일정이 바뀔 때까지 적어 둔다 */
    fun on(d: LocalDate): List<Event> { val l = events; if (daysOf !== l) { daysOf = l; days = HashMap() }; return days.getOrPut(d) { eventsOn(d, l) } }
    private var daysOf: List<Event>? = null
    private var days = HashMap<LocalDate, List<Event>>()
    fun shown(d: LocalDate): List<Event> = on(d).filter(prefs.show::keeps)
    fun past(e: Event) = e.isPast(today, minute)
    fun event(id: String?): Event? = events.firstOrNull { it.id == id }
    fun memo(id: String?): Memo? = memos.firstOrNull { it.id == id }

    fun pick(d: LocalDate, toggle: Boolean) {
        if (toggle && d == day && band) { band = false; return }
        select(d); band = true
    }
    fun select(d: LocalDate) {
        day = d
        if (tab == 0) home = d
        val m = YearMonth.from(d)
        if (m != month) { direction = if (m > month) 1 else -1; month = m }
    }
    fun openDay(d: LocalDate, sheet: Boolean) { select(d); band = true; dayOpen = sheet }
    fun go(m: YearMonth) { direction = if (m > month) 1 else -1; month = m; day = if (m == YearMonth.from(today)) today else m.atDay(1); band = false }
    fun goToday() { select(today); band = true; if (mode == Mode.YEAR) mode = Mode.MONTH }
    fun show(m: Mode) { mode = m; dayOpen = false; settingsOpen = false; month = YearMonth.from(day) }

    /** 쓰던 일정을 그만둔다. 고친 것이 있으면 먼저 묻는다 */
    fun closeDraft() { if (!writing) return; if (listOfNotNull(task, asideTask).any { it.touched } || listOfNotNull(draft, asideEvent).any { it.event != it.from } || listOfNotNull(work, asideWork).any { it.record != it.from }) sheet = Sheet.Quit else dropDraft() }
    fun dropDraft() { draft = null; work = null; task = null; asideEvent = null; asideWork = null; asideTask = null }
    /** 열린 것부터 하나씩 닫는다. 닫을 것이 없으면 false */
    fun back(): Boolean {
        when {
            sheet != null -> sheet = null
            finder != null -> finder = null
            writing -> closeDraft()
            find != null -> find = null
            board != null -> board = null
            timeline -> timeline = false
            workOpen -> workOpen = false
            tab != 1 -> return false
            settingsOpen -> settingsOpen = false
            dayOpen -> dayOpen = false
            mode == Mode.YEAR -> mode = Mode.MONTH
            else -> return false
        }
        return true
    }

    fun create(d: LocalDate = if (tab == 0) home else day, start: Int? = null, length: Int = 60) {
        val s = (start ?: firstFreeStart(d, events, today, minute)).coerceIn(0, DAY_MINUTES - SNAP); dropDraft()
        draft = Draft(Event(UUID.randomUUID().toString(), "", d, s, (s + length).coerceAtMost(DAY_MINUTES)), true, field = if (start != null) Field.START else Field.DAY, timed = start != null)
    }
    fun edit(e: Event) {
        if (e.holiday) { notice = Notice("${e.name}, 공휴일이에요"); return }
        draft = Draft(if (e.allDay) e.copy(start = 540, end = 600) else e, false)
    }
    fun change(f: (Event) -> Event) { draft = draft?.let { it.copy(event = f(it.event), problem = null) } }

    fun save(): Boolean {
        val d = draft ?: return false
        val name = d.event.name.trim()
        if (kr.itda.core.withoutEmoji(name).isEmpty()) { draft = d.copy(problem = "일정 이름을 적어 주세요"); return false }
        val e = d.event.let { it.copy(name = name, start = if (it.allDay) 0 else it.start, end = if (it.allDay) DAY_MINUTES else it.end, lastDay = if (it.allDay) maxOf(it.day, it.lastDay) else it.day) }
        val days = if (d.isNew) repeatDays(e.day, d.repeat, book) else listOf(e.day)
        if (days.isEmpty()) { draft = d.copy(problem = "먼저 보기 설정의 근무에서 형태를 골라 주세요"); return false }
        val series = if (days.size > 1) UUID.randomUUID().toString() else e.series
        val put = days.mapIndexed { i, x -> e.movedTo(x).copy(id = if (i == 0) e.id else UUID.randomUUID().toString(), series = series) }
        val memo = memo(d.memoId)
        val c = Change(put, memos = listOfNotNull(memo?.takeIf { d.tie }?.copy(eventId = put.first().id, day = null)), memosGone = listOfNotNull(memo?.id?.takeIf { !d.tie }), ties = listOfNotNull(d.material?.copy(eventId = put.first().id, day = null)))
        if (d.isNew) doing(short(put.first().day) + if (put.size > 1) "부터 ${put.size}번 넣었어요" else "에 넣었어요", c) else apply(c)
        dropDraft()
        select(put.first().day); band = true; open(put.first())
        return true
    }

    fun laterInSeries(e: Event): List<Event> = if (e.series == null) listOf(e) else events.filter { it.series == e.series && it.day >= e.day }
    fun delete(gone: List<Event>) {
        dropDraft()
        doing(if (gone.size > 1) "일정 ${gone.size}개를 지웠어요" else "일정을 지웠어요", Change(remove = gone.map { it.id }, tiesGone = gone.map { it.id }.toSet().let { g -> links.filter { it.eventId in g }.map { it.id } }))
    }

    /** 끌어서 옮기거나 길이를 바꾼 결과. 반복 일정도 그날 것만 바뀐다 */
    fun move(from: Event, to: Event) {
        if (from == to) return
        val moved = to.end - to.start == from.end - from.start
        val date = if (to.day != from.day) short(to.day) else ""
        val time = if (to.allDay || to.start == from.start && to.end == from.end) "" else "${clock(to.start)} – ${clock(to.end)}"
        doing(listOf(date, time).filter { it.isNotEmpty() }.joinToString(" ") + if (moved) "로 옮겼어요" else "로 바꿨어요", Change(listOf(to)))
    }

    // ---- 하루 목록
    fun openId(d: LocalDate): String? = openRow?.takeIf { it.first == d }?.second ?: if (d == today) nextToday(events, today, minute)?.id else null
    fun toggleRow(d: LocalDate, id: String) { openRow = d to if (openId(d) == id) "" else id }
    fun open(e: Event) { openRow = e.day to e.id }
    fun note(e: Event, text: String) { val t = text.trim(); if (t != e.note) apply(Change(listOf(e.copy(note = t)))) }
    fun openTimeline(d: LocalDate) { select(d); timeline = true }

    // ---- flow
    fun setSteps(id: String?, steps: List<Step>) {
        val clean = Flow.clean(steps)
        if (id == null) { change { it.copy(steps = clean) }; return }
        val e = event(id) ?: return
        if (clean == e.steps) return
        if (clean.isEmpty()) doing("flow를 지웠어요", Change(listOf(e.copy(steps = clean)))) else apply(Change(listOf(e.copy(steps = clean))))
        open(e)
    }
    fun toggleStep(e: Event, i: Int) = apply(Change(listOf(e.copy(steps = Flow.toggle(e.steps, i)))))
    fun doneLeft(l: Flow.Left) = doing("했음으로 표시했어요", Change(listOf(l.event.copy(steps = Flow.toggle(l.event.steps, l.index)))))
    /** 못 끝낸 줄을 오늘 같은 이름의 일정이나 다음 일정으로 옮긴다 */
    fun leftToToday(l: Flow.Left) {
        val rest = on(today).filter { !it.allDay && !past(it) }
        val to = rest.firstOrNull { it.name == l.event.name } ?: rest.firstOrNull()
        if (to == null) { notice = Notice("오늘 남은 일정이 없어요"); return }
        if (to.steps.size >= MAX_STEPS) { notice = Notice("한 일정에 여덟 줄까지 넣을 수 있어요"); return }
        doing("오늘 ${to.name}에 넣었어요", Change(listOf(to.copy(steps = to.steps + l.event.steps[l.index].copy(split = false)), l.event.copy(steps = Flow.without(l.event.steps, setOf(l.index))))))
        home = today; open(to)
    }

    // ---- 메모와 이음
    fun free(m: Memo) = m.eventId == null || !known(m.eventId)
    /** 이음이 걸린 곳이 아직 있는지 */
    private fun known(id: String?) = id != null && (event(id) != null || todo(id) != null || id.startsWith("leave:"))
    /** 이음이 걸린 곳의 이름 */
    fun nameOf(id: String?): String? = event(id)?.let { "${nearDay(it.day, today)} ${it.name}" } ?: todo(id)?.name ?: id?.takeIf { it.startsWith("leave:") }?.drop(6)
    /** 오늘은 아직 잇지 않은 메모 모두, 다른 날은 그날 쓴 것 */
    fun slips(d: LocalDate) = memos.filter { free(it) && it.day == null && (d == today || it.written == d) }.sortedByDescending { it.order }
    /** 더 이은 메모는 그 자리에 있는 메모로 보인다 */
    fun ties(t: Target): List<Tied> = (memos.filter { if (t.eventId != null) it.eventId == t.eventId else free(it) && it.day == t.day } + links.filter { it.at(t) }.mapNotNull { x -> if (x.memoId == null) x else memo(x.memoId)?.copy(eventId = x.eventId, day = x.day, order = x.order) }).sortedBy { it.order }.distinctBy { it.id }
    private fun Tie.at(t: Target) = to == null && if (t.eventId != null) eventId == t.eventId else to == null && eventId == null && day == t.day
    /** 메모를 더 이은 것 가운데 이 자리의 것 */
    private fun extra(m: Memo) = links.firstOrNull { it.memoId == m.id && it.to == null && it.eventId == m.eventId && it.day == m.day }
    /** 달력 칸에 모이는 메모 */
    fun memosOn(d: LocalDate) = memos.filter { free(it) && (it.day ?: it.written) == d }.sortedBy { it.order }

    /** 그날 쓰고 아직 잇지 않은 메모. 날짜에 이은 것은 '이 날'에 있다 */
    fun wrote(d: LocalDate) = memosOn(d).filter { it.day == null }

    fun addMemo(text: String): Memo {
        val m = Memo(UUID.randomUUID().toString(), text, today, System.currentTimeMillis(), day = home.takeIf { it > today })
        apply(Change(memos = listOf(m)))
        if (m.day != null) notice = Notice("${nearDay(home, today)} 목록의 '이 날'에 두었어요")
        return m
    }
    fun saveMemo(id: String, text: String) {
        val m = memo(id) ?: return
        if (text.isBlank()) dropMemo(m, "빈 메모를 지웠어요") else if (text != m.text) apply(Change(memos = listOf(m.copy(text = text))))
    }
    /** 메모 공책으로 옮긴 뒤 쪽지를 뗀다 */
    fun moved(m: Memo, undo: () -> Unit) { dropMemo(m, "메모 노트에 옮겼어요"); val back = notice?.undo; notice = Notice("메모 노트에 옮겼어요") { undo(); back?.invoke() } }
    fun dropMemo(m: Memo, say: String = "메모를 지웠어요") { val more = links.filter { it.memoId == m.id }; sheet = null; doing(if (more.isEmpty()) say else "$say. ${more.size + if (free(m) && m.day == null) 0 else 1}곳에서 모두 없어졌어요", Change(memosGone = listOf(m.id), tiesGone = more.map { it.id })) }
    fun tie(x: Tied, t: Target) {
        sheet = null
        val to = nameOf(t.eventId)
        when (x) {
            // 더 이은 자리를 옮기면 그 자리만 옮긴다
            is Memo -> extra(x)?.let { doing("${to ?: nearDay(t.day!!, today)}에 옮겼어요", Change(ties = listOf(it.copy(eventId = t.eventId, day = t.day)))) } ?: doing(to?.let { "${it}에 이었어요" } ?: "${nearDay(t.day!!, today)}에 두었어요", Change(memos = listOf(x.copy(eventId = t.eventId, day = t.day))))
            is Tie -> if (tied(x, t)) notice = Notice("이미 이어져 있어요") else doing("${to ?: nearDay(t.day!!, today)}에 이었어요", Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day))))
        }
        event(t.eventId)?.let(::open)
    }
    /** 고른 사진을 한꺼번에 잇는다 */
    fun tiePhotos(l: List<Tie>, t: Target) {
        val e = event(t.eventId); if (l.isEmpty() || !known(t.eventId) && t.day == null) return
        sheet = null
        doing("${nameOf(t.eventId) ?: nearDay(t.day!!, today)}에 사진 ${l.size}장을 이었어요", Change(ties = l.map { it.copy(eventId = t.eventId, day = t.day) }))
        if (e != null && board == null) open(e)
    }
    fun tied(x: Tie, t: Target) = links.any { it.at(t) && it.same(x) }
    /** 자료 고르는 창에서 누를 때마다 잇고 푼다 */
    fun toggleTie(x: Tie, t: Target) {
        val old = links.filter { it.at(t) && it.same(x) }
        apply(if (old.isEmpty()) Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day))) else Change(tiesGone = old.map { it.id }))
    }
    /** 꾹 누르기 안내. 써 본 적이 없으면 앱을 두 번 켤 때까지 보인다 */
    var tieHint by mutableStateOf(prefs.tieHints < 2); private set
    fun tiesSeen() { if (tieHint && !hinted) { hinted = true; set(prefs.copy(tieHints = prefs.tieHints + 1)) } }
    private var hinted = false
    fun knowsTies() { if (tieHint) { tieHint = false; set(prefs.copy(tieHints = 2)) } }
    /** 자료 고르는 창에서 이어 둔 것을 켜고 끈다. 창을 닫지 않는다 */
    fun toggle(x: Tied, t: Target) = when (x) {
        is Memo -> { val m = memo(x.id) ?: x; val more = extra(m.copy(eventId = t.eventId, day = t.day)); apply(if (more != null) Change(tiesGone = listOf(more.id)) else Change(memos = listOf(if (ties(t).any { it.id == x.id }) m.copy(eventId = null, day = null) else m.copy(eventId = t.eventId, day = t.day)))) }
        is Tie -> toggleTie(x, t)
    }
    fun untie(x: Tied) = when (x) {
        is Memo -> doing("이음을 풀었어요. 메모는 그대로예요", extra(x)?.let { Change(tiesGone = listOf(it.id)) } ?: Change(memos = listOf(x.copy(eventId = null, day = null))))
        is Tie -> doing(if (x.photo) "사진을 뺐어요" else "이음을 풀었어요. 자료는 그대로예요", Change(tiesGone = listOf(x.id)))
    }
    /** 이 공책이나 쪽이 이어진 곳. 지운 일정은 뺀다 */
    fun places(noteId: String, pageId: String? = null) = around(noteId, pageId).distinctBy { it.id }.sortedBy { it.day ?: event(it.eventId)?.day }
    /** 이 자리에서 본 이음. 다른 곳에서 여기로 이은 것은 뒤집어서 넣는다 */
    private fun around(noteId: String, pageId: String?) = links.filter { it.place.on(noteId, pageId) && (it.eventId == null || known(it.eventId)) } + links.mapNotNull { it.flip() }.filter { it.place.on(noteId, pageId) && (it.to!!.noteId.removePrefix(Tie.MEMO).let { m -> m == it.to!!.noteId || memo(m) != null }) }

    // ---- 한 자료를 여러 곳에 잇기
    /** 이음의 가운데. 여러 곳에 이은 자료 자신이다. [x]는 저장된 이음이다 */
    fun mates(x: Tie): List<Tie> = links.filter { it.same(x) && (it.eventId == null || known(it.eventId)) }.sortedBy { it.order }
    /** 메모가 맨 처음 놓인 곳도 센다 */
    fun home(x: Tie): Tie? = memo(x.memoId)?.takeIf { !free(it) || it.day != null }?.let { m -> Tie.of(m).copy(id = "home", eventId = m.eventId.takeIf { !free(m) }, day = m.day.takeIf { free(m) }) }
    fun spots(x: Tie): List<Tie> = listOfNotNull(home(x)) + mates(x)
    fun count(x: Tie) = spots(x).size
    /** 문서나 노트의 자리에 잇는다 */
    fun tie(x: Tie, to: Place) {
        sheet = null
        val name = to.title
        if (x.place == to || links.any { it.same(x) && it.to == to } || links.any { it.place == to && it.to == x.place }) { notice = Notice("이미 이어져 있어요"); return }
        doing("${name}에 이었어요", Change(ties = listOf(x.copy(id = x.id.takeIf { i -> i.isNotEmpty() && links.none { it.id == i } } ?: UUID.randomUUID().toString(), eventId = null, day = null, to = to, order = System.currentTimeMillis()))))
    }
    /** 옮긴 글([x])과 원래 자리를 잇고, 되돌리는 일을 돌려준다. 알림은 부르는 쪽이 띄운다 */
    fun settle(x: Tie, to: Place): () -> Unit { val t = x.copy(id = UUID.randomUUID().toString(), to = to, order = System.currentTimeMillis()); apply(Change(ties = listOf(t))); return { apply(Change(tiesGone = listOf(t.id))) } }
    /** 메모를 두고 한 곳 더 잇는다. 아직 아무 데도 없으면 그곳에 둔다 */
    fun more(m: Memo, t: Target) {
        if (free(m) && m.day == null) return tie(m, t)
        if (ties(t).any { it.id == m.id }) { sheet = null; notice = Notice("이미 이어져 있어요"); return }
        tie(Tie.of(m).copy(id = UUID.randomUUID().toString(), order = System.currentTimeMillis()), t)
    }
    /** 이미 이은 것을 다른 곳으로 옮긴다 */
    fun shift(x: Tie, t: Target) { sheet = null; if (tied(x, t)) notice = Notice("이미 이어져 있어요") else doing("${nameOf(t.eventId) ?: nearDay(t.day!!, today)}에 옮겼어요", Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day, to = null)))) }
    fun shift(x: Tie, p: Place) { sheet = null; if (x.place == p) notice = Notice("같은 자리예요") else doing("${p.title}에 옮겼어요", Change(ties = listOf(x.copy(eventId = null, day = null, to = p)))) }
    /** 이 자리에서만 푼다 */
    fun untieAt(x: Tie) { if (x.id == "home") memo(x.memoId)?.let { doing("여기서만 풀었어요. 다른 곳에는 남아 있어요", Change(memos = listOf(it.copy(eventId = null, day = null)))) } else doing(if (count(links.firstOrNull { it.id == x.id } ?: x) > 1) "여기서만 풀었어요. 다른 곳에는 남아 있어요" else "이음을 풀었어요. 자료는 그대로예요", Change(tiesGone = listOf(x.id))) }
    /** 이음을 모두 푼다. 자료는 그대로다 */
    fun untieAll(x: Tie) { val l = mates(x); val m = memo(x.memoId)?.takeIf { home(x) != null }; doing("${l.size + if (m == null) 0 else 1}곳의 이음을 풀었어요. ${if (x.memoId != null) "메모" else "자료"}는 그대로예요", Change(memos = listOfNotNull(m?.copy(eventId = null, day = null)), tiesGone = l.map { it.id })) }

    /** 쪽 위에 보일 고리 하나. [hub]는 가운데 자료이고 [here]는 이 자리로 온 이음이다. 이 자리가 가운데면 null이다 */
    class Knot(val hub: Tie, val here: Tie?, val area: String?, val page: Int, val count: Int)
    /** 이 문서나 쪽의 고리들. 같은 자료는 하나로 모은다 */
    fun knots(noteId: String, pageId: String? = null): List<Knot> {
        val own = links.filter { it.place.on(noteId, pageId) && (it.eventId == null || known(it.eventId)) }.distinctBy { Triple(it.noteId, it.pageId, it.area) }.map { Knot(it, null, it.area, it.page, count(it)) }
        val come = links.filter { x -> x.to?.on(noteId, pageId) == true && (x.memoId == null || memo(x.memoId) != null) }.map { Knot(it, it, it.to!!.area, it.to!!.page, count(it)) }
        return (own + come).sortedBy { it.page }
    }
    /** 오늘 일정과 오늘 날짜에 이어 둔 문서. 일정 차례다 */
    fun booksToday(): List<Tie> { val e = on(today).map { it.id }; return links.filter { it.textbook && !it.photo && if (it.eventId == null) it.day == today else it.eventId in e }.sortedBy { e.indexOf(it.eventId).let { i -> if (i < 0) 99 else i } }.distinctBy { it.noteId to it.pageId } }
    fun placeName(x: Tie) = x.to?.let { p -> memo(p.noteId.removePrefix(Tie.MEMO))?.title?.ifBlank { "메모" } ?: p.title } ?: nameOf(x.eventId) ?: x.day?.let { nearDay(it, today) }.orEmpty()
    /** 이어진 일정이나 날로 간다 */
    fun goTo(x: Tie) {
        x.to?.let { p -> sheet = null; memo(p.noteId.removePrefix(Tie.MEMO))?.let { sheet = Sheet.MemoEdit(it.id); return }; opening = p; return }
        todo(x.eventId)?.let { sheet = Sheet.TodoEdit(it.id); return }
        val e = event(x.eventId); val d = e?.day ?: x.day ?: return
        sheet = null; timeline = false; board = null; tab = 0; select(d); set(prefs.copy(homeNotes = false, homeTies = false)); e?.let(::open)
    }
    /** 메모의 줄을 flow에 넣고 메모는 이음으로 남긴다 */
    /** 열어 달라고 한 문서나 노트의 자리. 앱이 열고 비운다 */
    var opening by mutableStateOf<Place?>(null)
    fun intoFlow(m: Memo, e: Event) {
        val lines = MemoText.steps(m.text); val to = Flow.append(e.steps, lines); val n = to.size - e.steps.size
        if (n == 0) { notice = Notice(if (e.steps.size >= MAX_STEPS) "한 일정에 여덟 줄까지 넣을 수 있어요" else "이미 flow에 있어요"); return }
        sheet = null
        doing("${nearDay(e.day, today)} ${e.name} flow에 " + (if (n < lines.size) "${lines.size}줄 중 " else "") + "${n}줄 넣었어요", Change(listOf(e.copy(steps = to)), memos = if (ties(Target(e.id)).any { it.id == m.id }) emptyList() else listOf((memo(m.id) ?: m).copy(eventId = e.id, day = null))))
        open(e)
    }
    private fun stepsOf(x: Tied) = if (x is Memo) MemoText.steps(x.text) else listOf(Step(x.title.take(kr.itda.core.MAX_STEP_TEXT), StepKind.CHECK))
    fun intoFlow(x: Tied, e: Event) {
        if (x is Memo) return intoFlow(x, e)
        if (e.steps.size >= MAX_STEPS) { notice = Notice("한 일정에 여덟 줄까지 넣을 수 있어요"); return }
        sheet = null; doing("flow에 넣었어요", Change(listOf(e.copy(steps = Flow.append(e.steps, stepsOf(x)))))); open(e)
    }
    fun inFlow(m: Tied, e: Event) = stepsOf(m).let { l -> l.isNotEmpty() && l.all { x -> e.steps.any { it.text == x.text } } }
    fun outOfFlow(m: Tied, e: Event) {
        val names = stepsOf(m).map { it.text }
        doing("flow에서 뺐어요. 이음은 그대로예요", Change(listOf(e.copy(steps = Flow.without(e.steps, e.steps.indices.filterTo(HashSet()) { e.steps[it].text in names })))))
    }
    fun eventFrom(m: Memo, tie: Boolean, flow: Boolean = false) {
        sheet = null
        create(MemoGuess.day(m.text, today)?.takeIf { it >= today } ?: m.day ?: today)
        draft = draft?.let { it.copy(event = it.event.copy(name = m.title.take(40), steps = if (flow) Flow.append(emptyList(), MemoText.steps(m.text)) else emptyList()), memoId = m.id, tie = tie) }
    }

    fun eventFrom(x: Tie) {
        sheet = null
        create(today)
        draft = draft?.copy(material = x)
    }

    // ---- 할 일
    /** 알림에서 연 할 일. 앱이 막 떠서 아직 못 읽었어도 읽는 대로 열린다 */
    fun open(todo: String) { sheet = Sheet.TodoEdit(todo) }
    /** 번호나 이음에 적힌 "todo:번호"로 찾는다 */
    fun todo(id: String?): Todo? = id?.removePrefix("todo:")?.let { k -> todos.firstOrNull { it.id == k } }
    /** 달력에 보이는 할 일. 출장이 만든 알림은 출장 줄이 대신한다 */
    fun todosOn(d: LocalDate) = todos.on(d).filter { it.from == null }
    /** 방금 끝낸 것. 줄을 그은 채로 잠깐 남아 있다 */
    var fading by mutableStateOf(emptySet<String>())
    fun read(text: String) = TodoText.read(text, now, prefs.cuts, book)
    fun addTodo(t: Todo, say: String? = null) { sheet = null; dropDraft(); doing(say ?: ((t.day?.let { nearDay(it, today) + (t.time?.let { m -> " " + clock(m) } ?: "") + "에 " } ?: "") + "할 일을 넣었어요"), Change(todos = listOf(t))) }
    /** 할 일 창을 연다. [day]가 없으면 날짜 없이 시작한다 */
    fun newTodo(day: LocalDate? = null) { sheet = null; dropDraft(); task = TodoDraft(UUID.randomUUID().toString(), day, quick = true) }
    fun changeTodo(f: (TodoDraft) -> TodoDraft) { task = task?.let { f(it).copy(problem = null) } }
    /** 글을 고친다. 새로 알아들은 날짜와 시각은 앞서 고른 것을 대신한다 */
    fun writeTodo(text: String) { val d = task ?: return; val a = read(d.text); val b = read(text); task = d.copy(text = text, problem = null, day = d.day.takeIf { b.day == null || b.day == a.day }, time = d.time.takeIf { b.time == null || b.time == a.time }, repeat = d.repeat.takeIf { b.repeat == TodoRepeat.NONE || b.repeat == a.repeat }) }
    /** 지금 넣으면 만들어질 할 일 */
    fun made(d: TodoDraft): Todo {
        val g = read(d.text); val time = if (d.time != null) d.time.value else g.time; val repeat = if (d.repeat != null) d.repeat.value else g.repeat
        val day = (if (d.day != null) d.day.value else g.day ?: d.base) ?: today.takeIf { time != null || repeat != TodoRepeat.NONE }
        return Todo(d.id, g.name, day, time, before = d.before, loud = d.loud && d.before != null && time != null, repeat = repeat, order = System.currentTimeMillis())
    }
    /** 저장하면 true */
    fun saveTask(): Boolean { val d = task ?: return false; val t = made(d); if (t.name.isBlank()) { task = d.copy(problem = "할 일을 적어 주세요"); return false }; addTodo(t); return true }
    fun saveTodo(t: Todo) { if (todo(t.id) != t) apply(Change(todos = listOf(t))) }
    fun dropTodo(t: Todo) { sheet = null; doing("할 일을 지웠어요", Change(todosGone = listOf(t.id), tiesGone = links.filter { it.eventId == "todo:${t.id}" }.map { it.id })) }
    fun finish(t: Todo) {
        fading = if (t.done == null) fading + t.id else fading - t.id
        todos.toggled(t, now, book) { UUID.randomUUID().toString() }.let { (put, gone) -> apply(Change(todos = put, todosGone = gone)) }
        // 끝나는 때를 모르고 떠난 출장은 시작할 때 한 번 묻는다
        if (t.done == null) t.from?.takeIf { it.endsWith(":start") }?.removeSuffix(":start")?.let { id -> records.firstOrNull { it.id == id && it.end == null }?.let { sheet = Sheet.TripEnd(id) } }
    }
    fun lateToToday(l: List<Todo>) = doing("할 일 ${l.size}개를 오늘로 옮겼어요", Change(todos = l.map { it.copy(day = today, time = it.time?.takeIf { m -> m > minute }, again = null) }))
    /** 못 하고 지나간 되풀이는 다음 차례로 넘긴다 */
    fun roll() { val l = todos.mapNotNull { t -> t.rolled(today, book).takeIf { it != t } }; if (l.isNotEmpty()) apply(Change(todos = l)) }
    /** 여러 번 적은 이름 */
    fun oftenTodos() = todos.filter { it.from == null }.groupingBy { it.name }.eachCount().filter { it.value > 1 }.entries.sortedByDescending { it.value }.map { it.key }.take(6)

    // ---- 근무 기록
    /** 지금 서고 있는 근무. 새벽에는 어제 시작한 밤 근무다 */
    val duty get() = if (book.used) book.nowOn(today, minute) else null
    private fun firstField(k: RecordKind) = when (k) { RecordKind.LEAVE -> WorkField.KIND; RecordKind.COVER -> WorkField.SHIFT; RecordKind.SWAP -> WorkField.IN; RecordKind.TRAINING -> WorkField.DAY; RecordKind.TRIP -> WorkField.START; RecordKind.OVERTIME -> WorkField.END }
    /** 복무 창을 연다. [id]가 있으면 그 기록을 고친다. [kind]가 없으면 휴가로 열고, 쉬는 날이면 대직으로 연다. 종류는 창 위에서 바꾼다 */
    fun openWork(day: LocalDate, kind: RecordKind? = null, id: String? = null, start: Int? = null, end: Int? = null, name: String = "") {
        val old = records.firstOrNull { it.id == id }
        val k = kind ?: if (start == null && book.base(day)?.works == false) RecordKind.COVER else RecordKind.LEAVE
        sheet = null; dropDraft()
        work = if (old != null) WorkDraft(old, false, if (old.kind == RecordKind.LEAVE) WorkField.DAY else firstField(old.kind), timed = true, free = old.kind == RecordKind.LEAVE && old.name !in LeaveNames.all)
        else WorkDraft(book.record(UUID.randomUUID().toString(), k, day, start, end, name), true, firstField(k), timed = start != null)
    }
    fun changeWork(timed: Boolean = false, f: (WorkRecord) -> WorkRecord) { work = work?.let { it.copy(record = f(it.record), problem = null, timed = it.timed || timed) } }
    /** 종류를 바꾼다. 날짜와 골라 둔 시간은 그대로다 */
    fun workKind(k: RecordKind) {
        val w = work ?: return; if (w.record.kind == k) return
        val (day, start, end) = timeOf(w)
        val r = book.record(w.record.id, k, day, start, end).let { it.fitted(book.base(it.day)) }
        work = WorkDraft(r, true, firstField(k), timed = start != null)
    }
    /** 고른 날과 시간. 시간을 고르지 않았으면 날만 */
    private fun timeOf(w: WorkDraft): Triple<LocalDate, Int?, Int?> {
        val r = w.record; val span = if (w.timed) r.during(book.base(r.day)) else null
        if (span == null || span.second - span.first >= DAY_MINUTES) return Triple(r.day, null, null)
        val next = span.first >= DAY_MINUTES; val a = span.first % DAY_MINUTES
        return Triple(if (next) r.day.plusDays(1) else r.day, a, minOf(a + span.second - span.first, DAY_MINUTES))
    }
    /** 쓰던 날짜와 시간을 들고 일정, 할 일, 복무를 오간다 */
    fun turnTo(to: Form) {
        val e = draft; val w = work; val t = task
        // 지금 쪽의 날짜와 시간. 할 일에서 날짜를 정하지 않았으면 day가 null이다
        val day: LocalDate?; val a: Int?; val b: Int?; var whole = false; var last: LocalDate? = null; var name = ""
        when {
            e != null -> { if (to == Form.EVENT) return; day = e.event.day; last = e.event.lastDay; whole = e.event.allDay; name = e.event.name
                // 일정에 처음 적혀 있던 시각은 고른 것이 아니라서 할 일의 알림이 되지 않는다
                val own = to != Form.TODO || e.timed || e.event.start != e.from.start || e.event.end != e.from.end
                a = e.event.start.takeIf { !whole && own }; b = e.event.end.takeIf { !whole && own }; asideEvent = e }
            w != null -> { if (to == Form.WORK) return; timeOf(w).let { day = it.first; a = it.second; b = it.third }; whole = w.record.whole; last = w.record.lastDay; asideWork = w }
            t != null -> { if (to == Form.TODO) return; val m = made(t); day = m.day; a = m.time; b = a?.let { minOf(it + 60, DAY_MINUTES) }; name = m.name; asideTask = t }
            else -> return
        }
        draft = null; work = null; task = null
        when (to) {
            Form.EVENT -> {
                val back = asideEvent; asideEvent = null
                if (back == null) {
                    val w2 = asideWork; val t2 = asideTask; create(day ?: today, a, if (a != null && b != null) b - a else 60); asideWork = w2; asideTask = t2
                    if (name.isNotBlank()) draft = draft?.let { it.copy(event = it.event.copy(name = name.take(40))) }
                } else {
                    val x = back.event.movedTo(day ?: back.event.day).let { if (a != null && b != null) it.copy(allDay = false, start = a, end = if (t != null && it.start == a && !it.allDay) it.end else maxOf(b, a + 5).coerceAtMost(DAY_MINUTES), lastDay = it.day) else if (whole) it.copy(allDay = true, lastDay = maxOf(it.day, last ?: it.day)) else it }
                    draft = back.copy(event = x, problem = null, field = if (x.allDay) Field.DAY else Field.START)
                }
            }
            Form.TODO -> {
                val back = asideTask ?: TodoDraft(UUID.randomUUID().toString(), day, kr.itda.core.withoutEmoji(name)); asideTask = null; val m = made(back)
                task = back.copy(problem = null, day = if (day == null || day == (m.day ?: today)) back.day else Own(day), time = if (a == null || a == m.time) back.time else Own(a))
            }
            Form.WORK -> {
                val back = asideWork; asideWork = null; val d = day ?: today; val timed = a != null && b != null
                val kind = back?.record?.kind ?: if (!timed && book.base(d)?.works == false) RecordKind.COVER else RecordKind.LEAVE
                val made = book.record(back?.record?.id ?: UUID.randomUUID().toString(), kind, d, a, b, back?.record?.name.orEmpty()).let { it.fitted(book.base(it.day)) }
                val r = if (whole && made.whole && last != null) made.copy(lastDay = maxOf(d, last)) else made
                work = WorkDraft(r, true, firstField(kind), timed = timed, free = back?.free == true, from = if (r.name.isEmpty()) r else r.copy(name = ""))
            }
        }
    }
    /** 저장하면 true */
    fun saveWork(): Boolean {
        val w = work ?: return false; val r = w.record.copy(name = w.record.name.trim())
        if (r.kind == RecordKind.LEAVE && r.name.isEmpty()) { work = w.copy(problem = if (w.free) "휴가 이름을 적어 주세요" else "휴가 종류를 골라 주세요", field = WorkField.KIND); return false }
        putRecord(r); return true
    }
    fun putRecord(r: WorkRecord) {
        sheet = null; dropDraft()
        doing("${nearDay(r.day, today)}에 넣었어요: ${r.title}", Change(records = listOf(r), todos = recordTodos(r), todosGone = recordTodoIds(r.id) - recordTodos(r).map { it.id }.toSet()))
    }
    fun dropRecord(r: WorkRecord) { sheet = null; dropDraft(); doing("${r.title} 기록을 지웠어요", Change(recordsGone = listOf(r.id), todosGone = recordTodoIds(r.id))) }
    fun tripEnds(id: String, end: Int, day: LocalDate = today) { val r = records.firstOrNull { it.id == id } ?: return; putRecord(r.copy(end = end, lastDay = maxOf(r.day, day))) }
    private fun recordTodoIds(id: String) = todos.filter { it.from?.substringBeforeLast(':') == id }.map { it.id }
    private fun recordTodos(r: WorkRecord) = r.todos(work(r.day)?.base, todos)
    fun setWork(plans: List<WorkPlan>, turn: DutyTurn? = prefs.turn) { set(prefs.copy(plans = plans.sortedBy { it.from }, turn = turn)); roll() }

    // ---- 이음 판
    fun openBoard(id: String) { sheet = null; board = id }
    fun openBoard(t: Target) = openBoard(boardId(t))
    /** 날짜의 판은 일정 번호 대신 `day:`와 날짜를 쓴다 */
    fun boardId(t: Target) = t.eventId ?: "day:${t.day!!.toEpochDay()}"
    fun boardTarget(id: String) = if (id.startsWith("day:")) Target(day = LocalDate.ofEpochDay(id.removePrefix("day:").toLong())) else Target(id)
    /** 서랍에서 끌어 놓은 자료. 이으면서 놓은 자리도 적는다 */
    fun drop(x: Tie, t: Target, at: Spot?) {
        if (tied(x, t)) { notice = Notice("이미 판에 있어요"); return }
        val b = boardOf(boardId(t)) ?: Board(boardId(t))
        doing("${x.title}, 판에 놓았어요", Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day, to = null)), boards = if (at == null) emptyList() else listOf(b.put(x.id, at))))
    }
    /** 이은 것의 차례를 바꾼다. 일정 창과 판에서 같은 차례로 보인다 */
    fun reorder(t: Target, id: String, to: Int) {
        val old = ties(t); val from = old.indexOfFirst { it.id == id }; if (from < 0 || to !in old.indices || from == to) return
        val new = old.toMutableList().apply { add(to, removeAt(from)) }
        val slots = old.map { it.order }.let { l -> if (l.toSet().size == l.size) l else l.indices.map { l.first() + it } }
        val moved = new.zip(slots).filter { (x, o) -> x.order != o }
        apply(Change(memos = moved.mapNotNull { (x, o) -> (x as? Memo)?.takeIf { extra(it) == null }?.let { memo(it.id)!!.copy(order = o) } },
            ties = moved.mapNotNull { (x, o) -> (x as? Tie)?.copy(order = o) ?: (x as? Memo)?.let(::extra)?.copy(order = o) }))
    }
    fun boardOf(id: String) = boards.firstOrNull { it.eventId == id }
    fun saveBoard(b: Board) { if (b != boardOf(b.eventId)) apply(Change(boards = listOf(b))) }
    fun tidyBoard(b: Board) { val old = boardOf(b.eventId); saveBoard(b); if (old != null) notice = Notice("가지런히 놓았어요") { saveBoard(old) } }
    /** 판에서 바로 쓴 메모 */
    fun memoOnBoard(id: String) { val t = boardTarget(id); val m = Memo(UUID.randomUUID().toString(), "", today, System.currentTimeMillis(), eventId = t.eventId, day = t.day); apply(Change(memos = listOf(m))); sheet = Sheet.MemoEdit(m.id, true) }

    // ---- 일정용 사본
    private fun useOf(e: Event) = nearDay(e.day, today).let { d -> UseFor(e.id, e.id, e.day, e.name, "$d ${e.name}", if (e.allDay) d else "$d ${clock(e.start)}") }
    private fun useOf(d: LocalDate) = UseFor("D$d", null, d, "", nearDay(d, today), nearDay(d, today))
    /** 오늘 날짜와 아직 지나지 않은 일정 */
    fun uses(): List<UseFor> = listOf(useOf(today)) + events.filter { !it.holiday && !past(it) && it.lastDay >= today }.sortedWith(compareBy({ it.day }, { it.start })).take(14).map(::useOf)
    fun useOfCopy(id: String): UseFor? = links.filter { it.noteId == id }.firstNotNullOfOrNull { x -> event(x.eventId)?.let(::useOf) ?: x.day?.takeIf { x.eventId == null }?.let(::useOf) }
    /** 이 양식을 지금 쓴다면 어느 일정인지. 함께 연 일정, 이어 둔 일정 가운데 가장 가까운 것 */
    fun nextUse(form: String, copies: List<String>): UseFor? {
        val ids = copies + form
        event(reading?.takeIf { it.second in ids }?.first)?.let { return useOf(it) }
        return links.filter { it.noteId in ids }.mapNotNull { event(it.eventId) }.distinctBy { it.id }.filter { !past(it) && it.lastDay >= today }.minWithOrNull(compareBy({ it.day }, { it.start }))?.let(::useOf)
    }
    /** 사본을 잇고, 같은 일정에 있던 양식의 이음은 뺀다. 되돌리는 일을 돌려준다 */
    fun tieCopy(u: UseFor, form: String, copy: Tie): () -> Unit {
        val t = if (u.eventId != null) Target(u.eventId) else Target(day = u.day)
        val old = links.filter { it.at(t) && it.noteId == form }; val x = copy.copy(eventId = t.eventId, day = t.day)
        apply(Change(ties = listOf(x), tiesGone = old.map { it.id }))
        return { apply(Change(ties = old, tiesGone = listOf(x.id))) }
    }
    fun untieCopy(copy: String, form: Tie): () -> Unit {
        val old = links.filter { it.noteId == copy }
        val back = old.map { form.copy(id = UUID.randomUUID().toString(), eventId = it.eventId, day = it.day, to = it.to) }
        apply(Change(ties = back, tiesGone = old.map { it.id }))
        return { apply(Change(ties = old, tiesGone = back.map { it.id })) }
    }
    /** 이 쪽에서 자리를 정해 이은 것 */
    fun parts(noteId: String, pageId: String) = knots(noteId, pageId).filter { it.area != null }

    // ---- 공책 옆줄과 공책 속 달력
    /** 옆줄에서 넘겨 본 날 (공책, 날) */
    var side by mutableStateOf<Pair<String, LocalDate>?>(null)
    /** 공책 속 달력에서 보는 날. null이면 닫혀 있다 */
    var finder by mutableStateOf<LocalDate?>(null)
    /** 달력에서 골라 연 공책과 그날 */
    var written by mutableStateOf<Pair<String, LocalDate>?>(null)
    /** 지금 쪽의 글. 휴대폰 창이 떠 있는 동안에도 고친 글을 본다 */
    var page by mutableStateOf<PageText?>(null)

    /** 옆줄에 보일 날. 글에 적힌 날짜, 함께 연 일정, 공책을 둔 날, 오늘 차례다 */
    fun sideDay(x: PageText): LocalDate {
        val id = x.material.noteId
        side?.takeIf { it.first == id }?.let { return it.second }
        val times = timeLines(x.text).mapTo(HashSet()) { t -> x.text.take(t.from).count { it == '\n' } }
        val said = (listOf(x.material.title) + x.text.split('\n').filterIndexed { i, _ -> i !in times }).firstNotNullOfOrNull { MemoGuess.day(it, x.written) }
        // 지난달에 적은 날짜를 내년으로 보지 않는다
        return said?.let { if (it > today.plusDays(300)) it.minusYears(1) else it }
            ?: event(watching?.takeIf { it.second == id }?.first)?.day ?: links.firstOrNull { it.noteId == id && it.day != null }?.day ?: today
    }
    fun turn(x: PageText, by: Long) { side = x.material.noteId to sideDay(x).plusDays(by) }
    /** 공책을 쓴 날로 보일 날짜 */
    fun noteDay(id: String, edited: LocalDate) = event(watching?.takeIf { it.second == id }?.first)?.day ?: written?.takeIf { it.first == id }?.second ?: links.firstOrNull { it.noteId == id && it.day != null }?.day ?: edited
    /** 글에 썼지만 아직 그날 일정에 없는 것 */
    fun newLines(x: PageText, d: LocalDate = sideDay(x)): List<Event> = timeLines(x.text).distinctBy { Triple(it.start, it.end, it.name) }
        .filter { t -> on(d).none { !it.allDay && it.start == t.start && it.end == t.end && it.name == t.name } }.map { Event("new ${it.from}", it.name, d, it.start, it.end) }
    /** [link]면 넣은 일정마다 이 노트도 잇는다. 고르지 않으면 잇지 않는다 */
    fun addLines(x: PageText, d: LocalDate = sideDay(x), link: Boolean = false) {
        val put = newLines(x, d).map { n -> n.copy(id = UUID.randomUUID().toString(), color = events.lastOrNull { it.name == n.name }?.color ?: n.color) }
        if (put.isEmpty()) return
        if (sheet is Sheet.Lines) sheet = null
        doing("${nearDay(d, today)}에 일정 ${put.size}개를 넣었어요", Change(put, ties = if (link) put.map { x.material.tie().copy(eventId = it.id) } else emptyList()))
    }
    /** 공책의 목록을 flow에 넣고 그 공책을 이음으로 남긴다 */
    fun flowInto(lines: List<Step>, x: Tie, e: Event) {
        val to = Flow.append(e.steps, lines); val n = to.size - e.steps.size
        if (n == 0) { notice = Notice(if (e.steps.size >= MAX_STEPS) "한 일정에 여덟 줄까지 넣을 수 있어요" else "이미 flow에 있어요"); return }
        sheet = null
        doing("${nearDay(e.day, today)} ${e.name} flow에 " + (if (n < lines.size) "${lines.size}줄 중 " else "") + "${n}줄 넣었어요", Change(listOf(e.copy(steps = to)),
            ties = if (links.any { it.eventId == e.id && it.noteId == x.noteId }) emptyList() else listOf(x.copy(eventId = e.id, day = null))))
        open(e)
    }
    fun flowNew(lines: List<Step>, x: Tie) { eventFrom(x); draft = draft?.let { it.copy(event = it.event.copy(steps = Flow.append(emptyList(), lines))) } }

    private fun short(d: LocalDate) = "${d.monthValue}월 ${d.dayOfMonth}일"
    /** 저장하고 되돌리기를 보여 준다 */
    private fun doing(say: String, c: Change) {
        val ids = c.put.mapTo(HashSet()) { it.id } + c.remove; val mids = c.memos.mapTo(HashSet()) { it.id } + c.memosGone
        val old = events.filter { it.id in ids }; val oldM = memos.filter { it.id in mids }
        val tids = c.ties.mapTo(HashSet()) { it.id } + c.tiesGone; val oldT = links.filter { it.id in tids }
        val dids = c.todos.mapTo(HashSet()) { it.id } + c.todosGone; val oldD = todos.filter { it.id in dids }
        val rids = c.records.mapTo(HashSet()) { it.id } + c.recordsGone; val oldR = records.filter { it.id in rids }
        val back = Change(old, c.put.map { it.id } - old.mapTo(HashSet()) { it.id }, oldM, c.memos.map { it.id } - oldM.mapTo(HashSet()) { it.id }, oldT, c.ties.map { it.id } - oldT.mapTo(HashSet()) { it.id },
            todos = oldD, todosGone = c.todos.map { it.id } - oldD.mapTo(HashSet()) { it.id }, records = oldR, recordsGone = c.records.map { it.id } - oldR.mapTo(HashSet()) { it.id })
        apply(c)
        notice = Notice(say) { apply(back) }
    }

    /** 화면에 먼저 보이고 저장한다 */
    private fun apply(c: Change) {
        // 일정 창을 연 채로 바깥에서 flow가 바뀌면 적던 것에도 넣는다
        draft?.let { d -> val new = c.put.firstOrNull { it.id == d.event.id }; if (new != null && new.steps != event(new.id)?.steps) draft = d.copy(event = d.event.copy(steps = new.steps)) }
        if (c.put.isNotEmpty() || c.remove.isNotEmpty()) { val ids = c.put.mapTo(HashSet()) { it.id } + c.remove; events = events.filter { it.id !in ids } + c.put }
        if (c.memos.isNotEmpty() || c.memosGone.isNotEmpty()) { val ids = c.memos.mapTo(HashSet()) { it.id } + c.memosGone; memos = memos.filter { it.id !in ids } + c.memos }
        if (c.ties.isNotEmpty() || c.tiesGone.isNotEmpty()) { val ids = c.ties.mapTo(HashSet()) { it.id } + c.tiesGone; links = links.filter { it.id !in ids } + c.ties }
        if (c.todos.isNotEmpty() || c.todosGone.isNotEmpty()) { val ids = c.todos.mapTo(HashSet()) { it.id } + c.todosGone; todos = todos.filter { it.id !in ids } + c.todos }
        if (c.records.isNotEmpty() || c.recordsGone.isNotEmpty()) { val ids = c.records.mapTo(HashSet()) { it.id } + c.recordsGone; records = records.filter { it.id !in ids } + c.records }
        if (c.boards.isNotEmpty()) { val ids = c.boards.mapTo(HashSet()) { it.eventId }; boards = boards.filter { it.eventId !in ids } + c.boards }
        change(c)
    }
}
