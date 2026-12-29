package kr.itda.data

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kr.itda.core.Almanac
import kr.itda.core.Event
import kr.itda.core.Later
import kr.itda.core.Todo
import kr.itda.core.WorkBook
import kr.itda.core.eventsOn
import kr.itda.core.keeps
import kr.itda.core.on
import kr.itda.ui.cal.DayFace
import kr.itda.core.rolled
import kr.itda.core.toggled

/** 앱 화면 없이 읽고 고치는 곳. 위젯, 알림, 작은 창이 쓴다. 화면을 막지 않는 곳에서 부른다 */
class Quick(private val c: Context, val now: LocalDateTime = LocalDateTime.now()) {
    private val dao = Store.get(c).events()
    val today: LocalDate = now.toLocalDate()
    val prefs = ViewPrefs.load(c)
    val book by lazy { WorkBook(prefs.plans, prefs.turn, dao.recordList().mapNotNull { it.record() }) }
    /** 남은 것과 [since]부터 끝낸 것. 지나간 되풀이는 다음 차례로 넘겨 보인다 */
    fun todos(since: LocalDateTime = now): List<Todo> = dao.todoList(since.toString()).map { it.todo().rolled(today, book) }
    fun events(from: LocalDate, to: LocalDate): List<Event> = dao.eventList(from.toEpochDay(), to.toEpochDay()).map { it.event() }
    /** 하루 카드에 보일 것. 여러 날을 넘겨 볼 수 있게 [from]부터 [to]까지 한 번에 읽는다 */
    fun faces(from: LocalDate, to: LocalDate): (LocalDate) -> DayFace? {
        val all = events(from, to).filter(prefs.show::keeps); val list = dao.todoList("2000-01-01T00:00").map { it.todo().rolled(today, book) }.filter { it.from == null }
        val memos = dao.memoList(); val ties = dao.tieList().map { it.tie() }.filter { it.to == null }
        val made = HashMap<LocalDate, DayFace>()
        return { d -> if (d < from || d > to) null else made.getOrPut(d) {
            val l = eventsOn(d, all); val ids = l.mapTo(HashSet()) { it.id }; val n = d.toEpochDay()
            DayFace(d, book.takeIf { it.used }?.on(d), l, list.on(d), Almanac.of(d, prefs.almanac), l.sumOf { it.steps.size },
                ties.count { if (it.eventId != null) it.eventId in ids else it.day == d && it.memoId == null } + memos.count { it.eventId in ids }, memos.count { it.eventId == null && (it.day ?: it.written) == n })
        } }
    }
    fun todo(id: String) = todos(LocalDateTime.of(2000, 1, 1, 0, 0)).firstOrNull { it.id == id }

    /** 위젯에 보이는 것이 다음에 바뀌는 때. 오늘 일정이 끝나거나 할 일 시각이 지날 때, 없으면 자정 */
    fun turns(): LocalDateTime {
        val midnight = today.plusDays(1).atStartOfDay()
        return (events(today, today).filter { !it.allDay && it.day == today }.map { it.end } + todos().filter { it.day == today }.mapNotNull { it.time }).map { today.atStartOfDay().plusMinutes(it.toLong() + 1) }.filter { it > now && it < midnight }.minOrNull() ?: midnight
    }

    fun put(t: Todo) = runBlocking { dao.change(emptyList(), emptyList(), todos = listOf(t.row())) }
    /** 끝내거나 되돌린다. 끝나는 때를 물어야 할 출장이면 그 번호를 돌려준다 */
    fun finish(id: String): String? {
        val all = todos(LocalDateTime.of(2000, 1, 1, 0, 0)); val t = all.firstOrNull { it.id == id } ?: return null
        val (put, gone) = all.toggled(t, now, book) { UUID.randomUUID().toString() }
        runBlocking { dao.change(emptyList(), emptyList(), todos = put.map { it.row() }, todosGone = gone) }
        val trip = t.from?.takeIf { t.done == null && it.endsWith(":start") }?.removeSuffix(":start")
        return book.records.firstOrNull { it.id == trip && it.end == null }?.id
    }
    fun later(id: String, how: Later) { todo(id)?.let { put(it.copy(again = how.from(now, it))) }; prefs.copy(later = how).save(c) }
    fun at(id: String, time: LocalDateTime) { todo(id)?.let { put(it.copy(again = time)) } }
}
