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
import kr.itda.core.TodoText
import kr.itda.core.Todo
import kr.itda.core.RecordKind
import kr.itda.core.DutyTurn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID
import kr.itda.core.Board
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.MAX_STEPS
import kr.itda.core.Memo
import kr.itda.core.MemoGuess
import kr.itda.core.Step
import kr.itda.core.nearDay
import kr.itda.core.Repeat
import kr.itda.core.Tie
import kr.itda.core.Place
import kr.itda.core.TodoRepeat
import kr.itda.core.clock
import kr.itda.core.keeps
import kr.itda.core.repeatDays
import kr.itda.data.ViewPrefs
import kr.ocrnote.core.note.timeLines
import kr.ocrnote.ui.note.PageText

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
    val field: TodoField = TodoField.DAY, val problem: String? = null, /** 열리면 바로 글을 쓴다 */ val quick: Boolean = false, /** 오전 오후를 적지 않은 시각에 고른 것 */ val late: Boolean? = null) {
    val touched get() = text.isNotBlank() || day != null || time != null || repeat != null || before != 0 || loud
}
class Notice(val text: String, /** 바로 가는 단추 */ val go: Pair<String, () -> Unit>? = null, val undo: (() -> Unit)? = null)

/** 저장할 것. 되돌리기도 이것 하나로 한다 */
class Change(val put: List<Event> = emptyList(), val remove: List<String> = emptyList(), val memos: List<Memo> = emptyList(), val memosGone: List<String> = emptyList(),
    val ties: List<Tie> = emptyList(), val tiesGone: List<String> = emptyList(), val boards: List<Board> = emptyList(),
    val todos: List<Todo> = emptyList(), val todosGone: List<String> = emptyList(), val records: List<WorkRecord> = emptyList(), val recordsGone: List<String> = emptyList(),
    val urls: List<kr.itda.core.Link> = emptyList(), val urlsGone: List<String> = emptyList())

/** 이음이 걸리는 곳. 일정이거나 날짜 자체다. 할 일은 "todo:번호", 휴가 종류는 "leave:이름"으로 적는다 */
data class Target(val eventId: String? = null, val day: LocalDate? = null)

/** 아래에서 올라오는 창 */
sealed interface Sheet {
    /** null이면 일정 창에서 적고 있는 새 일정의 flow */
    data class FlowEdit(val eventId: String?) : Sheet
    data class Card(val eventId: String) : Sheet
    data class MemoEdit(val id: String, val more: Boolean = false, /** 글판을 바로 올린다 */ val write: Boolean = false) : Sheet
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
    /** 방금 담은 링크. [away]면 닫을 때 보던 앱으로 돌아간다 */
    data class LinkKept(val id: String, val away: Boolean = false) : Sheet
    data class LinkMenu(val id: String) : Sheet
    data class LinkName(val id: String) : Sheet
    /** 이름표를 더하고 고친다. [of]가 있으면 새 이름표를 그 링크에 붙인다 */
    data class LinkTags(val of: Sheet? = null) : Sheet
    data object LinkNew : Sheet
    data class Ties(val of: Target) : Sheet
    /** 이음 판에 넣을 것을 고른다 */
    data class BoardAdd(val eventId: String) : Sheet
    /** 원본이 없어진 이음. 함께 저장해 둔 그림을 보인다 */
    data class Kept(val tie: Tie) : Sheet
    data class TodoEdit(val id: String) : Sheet
    data object TodoSettings : Sheet
    data object Cuts : Sheet
    /** 휴대폰 달력에서 일정 베껴 오기 */ data object PhoneCal : Sheet
    data object Colors : Sheet
    /** 다른 기기와 맞추기 */ data object Sync : Sheet
    /** 날씨 자세히 */ data object Weather : Sheet
    /** 풍경첩. [open]이 있으면 그 명소부터 보인다 */ data class Album(val open: String? = null, /** 사진에서 찾기부터 */ val find: Boolean = false, /** 내 자리의 이름표. 있으면 그 자리부터 보인다 */ val nest: String? = null) : Sheet
    /** 사진 크게 넘겨 보기. 풍경첩, 여행판, 눌러서 좁히기가 함께 쓴다 */ data class Photos(val ids: List<Long>, val at: Int = 0, val name: String = "") : Sheet
    /** 여행 계획 만들기와 고치기 */ data class TripEdit(val id: String? = null, val region: String? = null, /** 만들면 첫날에 넣을 명소 */ val sight: String? = null) : Sheet
    /** 계획판의 명소에 갈 시각 */ data class SightTime(val thing: String) : Sheet
    /** 날씨 켜기와 자리 */ data object WeatherSet : Sheet
    /** 그날의 근무와 기록. [kind]가 있으면 바로 그 기록을 적는다 */
    /** 그날의 근무와 복무 종류 고르기 */ data class Work(val day: LocalDate, /** 시간표에서 고른 시간 */ val start: Int? = null, val end: Int? = null) : Sheet
    /** 쓰던 일정을 그만둘지 */
    data object Quit : Sheet
    /** 무엇을 넣을지 고른다 */
    data class Add(val day: LocalDate) : Sheet
    /** 출장을 시작했을 때 끝나는 시각을 묻는다 */
    data class TripEnd(val id: String) : Sheet
    /** 자료를 어느 이음에 넣을지 */
    data class Into(val things: List<kr.itda.core.Thing>) : Sheet
    data class IeumMenu(val id: String) : Sheet
    data class IeumName(val id: String) : Sheet
    data object IeumTrash : Sheet
    /** 처음부터 다시 쓰기. [backup]은 백업 화면을 연다 */
    class Reset(val backup: () -> Unit) : Sheet
    /** 책상: 새로 만들기, 자료 한 줄의 ⋯, 폴더의 ⋯, 이름, 꺼내 올 것 고르기 */
    data class DeskAdd(val folder: String? = null) : Sheet
    data class DeskRow(val ref: String) : Sheet
    data class DeskFolderMenu(val id: String) : Sheet
    /** [ref]가 비면 새 폴더다 */
    data class DeskName(val ref: String?, val folder: Boolean, val into: String? = null) : Sheet
    data class DeskPick(val doc: Boolean) : Sheet
    /** 이음을 보이는 방식 고르기 */
    data class TieLook(val at: kr.itda.ui.ieum.TieAt) : Sheet
    /** 표시를 눌러 이은 것을 본다. [id]는 일정이나 공책이다 */
    data class TieSee(val at: kr.itda.ui.ieum.TieAt, val id: String, val page: String? = null) : Sheet
    /** 이은 사진을 크게 본다 */
    data class Photo(val tie: Tie) : Sheet
    /** 갤러리에서 공유한 사진을 어디에 넣을지 */ data class Share(val photos: List<android.net.Uri>) : Sheet
}

/** 설정의 묶음. 전체 다음은 메인탭 차례다 */
enum class SetTab(val label: String) { ALL("전체"), HOME("Home"), CAL("Calendar"), NOTE("Note"), VIEW("Viewer"), TIE("이음") }

/** 앱 전체가 함께 쓰는 상태. 자료는 [CalCore], 이음은 [TieState]에 있다 */
@Stable
class CalState(prefs: ViewPrefs, now: LocalDateTime, savePrefs: (ViewPrefs) -> Unit, change: (Change) -> Unit) : TieState(prefs, now, savePrefs, change) {
    /** 시각이 바뀐다. 오늘을 보고 있었으면 자정이 지나 새 오늘을 본다 */
    fun tick(t: LocalDateTime) {
        val was = today
        now = t
        if (today != was) { if (home == was) home = today; if (day == was) select(today); roll() }
    }

    /** 여행에서 일정이나 메모를 열었을 때. 그 창을 닫으면 [back]으로 돌아온다 */
    var rest by mutableStateOf<Pair<Int, Sheet>?>(null)
    fun visit(to: Sheet, back: Sheet) { rest = tab to back; sheet = to }
    /** 그날의 메모를 새로 쓴다 */
    fun memoOnDay(d: LocalDate, back: Sheet) { val m = Memo(java.util.UUID.randomUUID().toString(), "", today, System.currentTimeMillis(), day = d); apply(Change(memos = listOf(m))); visit(Sheet.MemoEdit(m.id, write = true), back) }

    /** 앱을 떠난 지 10분이 넘어 돌아오면 Home은 오늘을 보인다. 쓰던 일정이 있으면 그대로 둔다 */
    fun returned(away: Long) { if (away > 10 * 60_000L && !writing) home = today }

    /** 백업을 되돌린 뒤. 저장한 설정을 다시 읽은 것이다 */
    /** 그날의 일정. 달력은 같은 날을 여러 번 물으니 일정이 바뀔 때까지 적어 둔다 */
    fun shown(d: LocalDate): List<Event> = on(d).filter(prefs.show::keeps)

    fun pick(d: LocalDate, toggle: Boolean) {
        if (toggle && d == day && band) { band = false; return }
        select(d); band = true
    }
    /** 그날의 하루 카드를 띄운다 */
    fun card(d: LocalDate) { look(d); dayCard = true }
    fun openDay(d: LocalDate, sheet: Boolean) { select(d); band = true; dayCard = false; dayOpen = sheet }
    fun go(m: YearMonth) { direction = if (m > month) 1 else -1; month = m; day = if (m == YearMonth.from(today)) today else m.atDay(1); band = false }
    fun goToday() { select(today); band = true; if (mode == Mode.YEAR) mode = Mode.MONTH }
    fun show(m: Mode) { mode = m; dayOpen = false; dayCard = false; settingsOpen = false; month = YearMonth.from(day) }

    /** 쓰던 일정을 그만둔다. 고친 것이 있으면 먼저 묻는다 */
    fun closeDraft() { if (!writing) return; if (listOfNotNull(task, asideTask).any { it.touched } || listOfNotNull(draft, asideEvent).any { it.event != it.from } || listOfNotNull(work, asideWork).any { it.record != it.from }) sheet = Sheet.Quit else dropDraft() }
    /** 열린 것부터 하나씩 닫는다. 닫을 것이 없으면 false */
    fun back(): Boolean {
        when {
            sheet != null -> sheet = null
            setting != null -> setting = null
            finder != null -> finder = null
            writing -> closeDraft()
            find != null -> find = null
            board != null -> board = null
            timeline -> timeline = false
            workOpen -> workOpen = false
            dayCard && tab < 2 -> dayCard = false
            homeEdit && tab == 0 -> homeEdit = false
            tab != 1 -> return false
            dayOpen -> dayOpen = false
            mode == Mode.YEAR -> mode = Mode.MONTH
            else -> return false
        }
        return true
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
    fun toggleRow(d: LocalDate, id: String) { openRow = d to if (openId(d) == id) "" else id }
    fun note(e: Event, text: String) { val t = text.trim(); if (t != e.note) apply(Change(listOf(e.copy(note = t)))) }
    /** 일정을 고치고 되돌릴 수 있게 알린다 */
    fun change(say: String, e: Event) = doing(say, Change(listOf(e)))
    /** 메모나 노트, 이음이 붙어 있는 일정 */
    fun holds(e: Event) = links.any { it.eventId == e.id } || memos.any { it.eventId == e.id }
    /** 휴대폰 달력에서 읽은 것을 한 번에 넣는다. 되돌리면 가져오기 전으로 간다 */
    fun takePhone(x: kr.itda.core.PhoneCal.Plan, phone: kr.itda.data.PhoneCalendar) {
        sheet = null; val old = phone.known; phone.known = x.known
        doing(listOfNotNull("일정 ${x.add.size}개를 가져왔어요".takeIf { x.add.isNotEmpty() }, "${x.change.size}개를 고쳤어요".takeIf { x.change.isNotEmpty() }, "${x.gone.size}개를 뺐어요".takeIf { x.gone.isNotEmpty() }).joinToString(", "), Change(x.add + x.change, x.gone.map { it.id }))
        notice?.let { n -> notice = Notice(n.text, n.go) { phone.known = old; n.undo?.invoke() } }
    }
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

    // ---- 할 일
    /** 알림에서 연 할 일. 앱이 막 떠서 아직 못 읽었어도 읽는 대로 열린다 */
    fun open(todo: String) { sheet = Sheet.TodoEdit(todo) }
    /** 달력에 보이는 할 일. 출장이 만든 알림은 출장 줄이 대신한다 */
    fun todosOn(d: LocalDate) = todos.on(d).filter { it.from == null }
    /** 방금 끝낸 것. 줄을 그은 채로 잠깐 남아 있다 */
    var fading by mutableStateOf(emptySet<String>())
    /** 공휴일이 아닌 날의 작은 이름. 설정에서 켠 갈래만 */
    fun almanac(d: LocalDate) = kr.itda.core.Almanac.of(d, prefs.almanac)
    fun read(text: String, late: Boolean? = null) = TodoText.read(text, now, prefs.cuts, book, late)
    fun addTodo(t: Todo, say: String? = null) { sheet = null; dropDraft(); doing(say ?: ((t.day?.let { nearDay(it, today) + (t.time?.let { m -> " " + clock(m) } ?: "") + "에 " } ?: "") + "할 일을 넣었어요"), Change(todos = listOf(t))) }
    /** 할 일 창을 연다. [day]가 없으면 날짜 없이 시작한다 */
    fun newTodo(day: LocalDate? = null) { sheet = null; dropDraft(); task = TodoDraft(UUID.randomUUID().toString(), day, quick = true) }
    fun changeTodo(f: (TodoDraft) -> TodoDraft) { task = task?.let { f(it).copy(problem = null) } }
    /** 글을 고친다. 새로 알아들은 날짜와 시각은 앞서 고른 것을 대신한다 */
    fun writeTodo(text: String) { val d = task ?: return; val a = read(d.text); val b = read(text); task = d.copy(text = text, late = d.late.takeIf { b.time == a.time }, problem = null, day = d.day.takeIf { b.day == null || b.day == a.day }, time = d.time.takeIf { b.time == null || b.time == a.time }, repeat = d.repeat.takeIf { b.repeat == TodoRepeat.NONE || b.repeat == a.repeat }) }
    /** 지금 넣으면 만들어질 할 일 */
    fun made(d: TodoDraft): Todo {
        val g = read(d.text, d.late); val time = if (d.time != null) d.time.value else g.time; val repeat = if (d.repeat != null) d.repeat.value else g.repeat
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
    /** `곧`이 처음의 한 바퀴를 보였다 */ var greeted = false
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
    fun flowInto(lines: List<Step>, x: Tie?, e: Event): Int {
        val to = Flow.append(e.steps, lines); val n = to.size - e.steps.size
        if (n == 0) { notice = Notice(if (e.steps.size >= MAX_STEPS) "한 일정에 여덟 줄까지 넣을 수 있어요" else "이미 flow에 있어요"); return 0 }
        sheet = null
        doing("${nearDay(e.day, today)} ${e.name} flow에 " + (if (n < lines.size) "${lines.size}줄 중 " else "") + "${n}줄 넣었어요", Change(listOf(e.copy(steps = to)),
            ties = if (x == null || links.any { it.eventId == e.id && it.noteId == x.noteId }) emptyList() else listOf(x.copy(eventId = e.id, day = null))))
        open(e); return n
    }
    fun flowNew(lines: List<Step>, x: Tie?) { if (x == null) { sheet = null; create(today) } else eventFrom(x); draft = draft?.let { it.copy(event = it.event.copy(steps = Flow.append(emptyList(), lines))) } }
}
