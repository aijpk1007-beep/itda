package kr.itda.ui.cal

import kr.itda.core.todos
import kr.itda.core.on
import kr.itda.core.WorkRecord
import kr.itda.core.WorkBook
import kr.itda.core.Todo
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
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Event
import kr.itda.core.Memo
import kr.itda.core.nextToday
import kr.itda.core.SNAP
import kr.itda.core.Tie
import kr.itda.core.eventsOn
import kr.itda.core.firstFreeStart
import kr.itda.data.ViewPrefs

/** 앱이 함께 쓰는 자료와 보고 있는 화면. 저장은 [change]로 넘긴다 */
@Stable
open class CalCore(prefs: ViewPrefs, now: LocalDateTime, private val savePrefs: (ViewPrefs) -> Unit, private val change: (Change) -> Unit) {
    var now by mutableStateOf(now)
    val today: LocalDate by derivedStateOf { this.now.toLocalDate() }
    val minute: Int get() = now.hour * 60 + now.minute
    var events by mutableStateOf(emptyList<Event>())
    var memos by mutableStateOf(emptyList<Memo>())
    var links by mutableStateOf(emptyList<Tie>())
    var boards by mutableStateOf(emptyList<Board>())
    var todos by mutableStateOf(emptyList<Todo>())
    /** 모아 둔 링크 */
    var urls by mutableStateOf(emptyList<kr.itda.core.Link>())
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
    var prefs by mutableStateOf(prefs); protected set
    var tab by mutableStateOf(0)
    /** Home의 스크롤. 다른 화면에 다녀와도 보던 자리다 */
    val homeScroll = androidx.compose.foundation.ScrollState(0)
    /** Home 꾸미기 */ var homeEdit by mutableStateOf(false)
    val homeSide = androidx.compose.foundation.ScrollState(0)
    /** Home에서 보는 날 */
    var home: LocalDate by mutableStateOf(now.toLocalDate())
    /** 하루 목록에서 펼친 일정. 고르지 않았으면 다음 일정이 펼쳐진다 */
    protected var openRow by mutableStateOf<Pair<LocalDate, String>?>(null)
    var sheet by mutableStateOf<Sheet?>(null)
    var mode by mutableStateOf(Mode.MONTH)
    var day by mutableStateOf(now.toLocalDate())
    var month: YearMonth by mutableStateOf(YearMonth.from(now))
    /** 휴대폰에서 고른 주 아래에 펼친 하루 */
    var band by mutableStateOf(true)
    var dayOpen by mutableStateOf(false)
    /** 하루 카드. 긴 창보다 먼저 뜬다 */
    var dayCard by mutableStateOf(false)
    /** 열린 설정 화면. 없으면 null이다 */
    var setting by mutableStateOf<SetTab?>(null)
    /** 달력의 설정 */
    var settingsOpen: Boolean get() = setting != null; set(v) { setting = if (v) SetTab.CAL else null }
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
    protected var asideTask: TodoDraft? = null
    protected var asideEvent: Draft? = null
    protected var asideWork: WorkDraft? = null
    var notice by mutableStateOf<Notice?>(null)
    var direction by mutableStateOf(1); protected set

    fun renewed(p: ViewPrefs) { prefs = p; notice = null; sheet = null; board = null }
    /** 다른 기기에서 바꾼 설정이 왔다. 보던 창은 그대로 둔다 */
    fun landed(p: ViewPrefs) { prefs = p }
    fun set(p: ViewPrefs) { prefs = p; savePrefs(p) }
    fun on(d: LocalDate): List<Event> { val l = events; if (daysOf !== l) { daysOf = l; days = HashMap() }; return days.getOrPut(d) { eventsOn(d, l) } }
    protected var daysOf: List<Event>? = null
    protected var days = HashMap<LocalDate, List<Event>>()
    fun past(e: Event) = e.isPast(today, minute)
    fun event(id: String?): Event? = events.firstOrNull { it.id == id }
    fun memo(id: String?): Memo? = memos.firstOrNull { it.id == id }
    fun select(d: LocalDate) { if (tab == 0) home = d; look(d) }
    /** 달력의 날만 바꾼다. Home에서 하루 카드를 넘겨도 Home은 보던 날 그대로다 */
    fun look(d: LocalDate) {
        day = d
        val m = YearMonth.from(d)
        if (m != month) { direction = if (m > month) 1 else -1; month = m }
    }
    fun dropDraft() { draft = null; work = null; task = null; asideEvent = null; asideWork = null; asideTask = null }
    fun create(d: LocalDate = if (tab == 0) home else day, start: Int? = null, length: Int = 60) {
        val s = (start ?: firstFreeStart(d, events, today, minute)).coerceIn(0, DAY_MINUTES - SNAP); dropDraft()
        draft = Draft(Event(UUID.randomUUID().toString(), "", d, s, (s + length).coerceAtMost(DAY_MINUTES)), true, field = if (start != null) Field.START else Field.DAY, timed = start != null)
    }
    fun openId(d: LocalDate): String? = openRow?.takeIf { it.first == d }?.second ?: if (d == today) nextToday(events, today, minute)?.id else null
    /** Home에서 눌러 펼친 일정. 고르지 않았으면 모두 한 줄이다 */
    fun opened(d: LocalDate): String? = openRow?.takeIf { it.first == d }?.second?.ifEmpty { null }
    fun fold(d: LocalDate, id: String) { openRow = d to if (opened(d) == id) "" else id }
    fun open(e: Event) { openRow = e.day to e.id }
    /** 번호나 이음에 적힌 "todo:번호"로 찾는다 */
    fun todo(id: String?): Todo? = id?.removePrefix("todo:")?.let { k -> todos.firstOrNull { it.id == k } }

    protected fun short(d: LocalDate) = "${d.monthValue}월 ${d.dayOfMonth}일"
    /** 저장하고 되돌리기를 보여 준다 */
    protected fun doing(say: String, c: Change) {
        val ids = c.put.mapTo(HashSet()) { it.id } + c.remove; val mids = c.memos.mapTo(HashSet()) { it.id } + c.memosGone
        val old = events.filter { it.id in ids }; val oldM = memos.filter { it.id in mids }
        val tids = c.ties.mapTo(HashSet()) { it.id } + c.tiesGone; val oldT = links.filter { it.id in tids }
        val dids = c.todos.mapTo(HashSet()) { it.id } + c.todosGone; val oldD = todos.filter { it.id in dids }
        val rids = c.records.mapTo(HashSet()) { it.id } + c.recordsGone; val oldR = records.filter { it.id in rids }
        val uids = c.urls.mapTo(HashSet()) { it.id } + c.urlsGone; val oldU = urls.filter { it.id in uids }
        val back = Change(old, c.put.map { it.id } - old.mapTo(HashSet()) { it.id }, oldM, c.memos.map { it.id } - oldM.mapTo(HashSet()) { it.id }, oldT, c.ties.map { it.id } - oldT.mapTo(HashSet()) { it.id },
            todos = oldD, todosGone = c.todos.map { it.id } - oldD.mapTo(HashSet()) { it.id }, records = oldR, recordsGone = c.records.map { it.id } - oldR.mapTo(HashSet()) { it.id }, urls = oldU, urlsGone = c.urls.map { it.id } - oldU.mapTo(HashSet()) { it.id })
        apply(c)
        notice = Notice(say) { apply(back) }
    }

    /** 화면에 먼저 보이고 저장한다 */
    protected fun apply(c: Change) {
        // 일정 창을 연 채로 바깥에서 flow가 바뀌면 적던 것에도 넣는다
        draft?.let { d -> val new = c.put.firstOrNull { it.id == d.event.id }; if (new != null && new.steps != event(new.id)?.steps) draft = d.copy(event = d.event.copy(steps = new.steps)) }
        if (c.put.isNotEmpty() || c.remove.isNotEmpty()) { val ids = c.put.mapTo(HashSet()) { it.id } + c.remove; events = events.filter { it.id !in ids } + c.put }
        if (c.memos.isNotEmpty() || c.memosGone.isNotEmpty()) { val ids = c.memos.mapTo(HashSet()) { it.id } + c.memosGone; memos = memos.filter { it.id !in ids } + c.memos }
        if (c.ties.isNotEmpty() || c.tiesGone.isNotEmpty()) { val ids = c.ties.mapTo(HashSet()) { it.id } + c.tiesGone; links = links.filter { it.id !in ids } + c.ties }
        if (c.todos.isNotEmpty() || c.todosGone.isNotEmpty()) { val ids = c.todos.mapTo(HashSet()) { it.id } + c.todosGone; todos = todos.filter { it.id !in ids } + c.todos }
        if (c.records.isNotEmpty() || c.recordsGone.isNotEmpty()) { val ids = c.records.mapTo(HashSet()) { it.id } + c.recordsGone; records = records.filter { it.id !in ids } + c.records }
        if (c.urls.isNotEmpty() || c.urlsGone.isNotEmpty()) { val ids = c.urls.mapTo(HashSet()) { it.id } + c.urlsGone; urls = urls.filter { it.id !in ids } + c.urls }
        if (c.boards.isNotEmpty()) { val ids = c.boards.mapTo(HashSet()) { it.eventId }; boards = boards.filter { it.eventId !in ids } + c.boards }
        change(c)
    }
}
