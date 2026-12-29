package kr.itda.widget

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.concurrent.thread
import kr.itda.MainActivity
import kr.itda.R
import kr.itda.core.Badge
import kr.itda.core.Event
import kr.itda.core.EventColor
import kr.itda.core.TODO_ORDER
import kr.itda.core.Tints
import kr.itda.core.Todo
import kr.itda.core.badge
import kr.itda.core.bell
import kr.itda.core.clock
import kr.itda.core.eventsOn
import kr.itda.core.hours
import kr.itda.core.line
import kr.itda.core.monthWeeks
import kr.itda.core.on
import kr.itda.core.open
import kr.itda.core.weekStart
import kr.itda.data.Quick
import kr.itda.data.ReminderReceiver
import kr.itda.data.Reminders
import kr.itda.ui.cal.nameOf
import kr.itda.ui.cal.todoWhen

class TodoWidget : Base()
class MonthWidget : Base()
class BothWidget : Base()
class TodayWidget : Base()
val WIDGETS = listOf(BothWidget::class.java to "달력과 할 일", TodoWidget::class.java to "할 일", MonthWidget::class.java to "달력", TodayWidget::class.java to "오늘")

abstract class Base : AppWidgetProvider() {
    private fun later(c: Context, f: () -> Unit) { val wait = goAsync(); thread { try { f() } finally { wait?.finish() } } }
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = later(c) { Reminders.refresh(c) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = later(c) { Widgets.update(c) }
    override fun onDeleted(c: Context, ids: IntArray) = ids.forEach { Widgets.forget(c, it) }
}

/** 첫 화면에 놓아 달라고 청한다. 안 되는 첫 화면이면 false */
fun pin(c: Context, kind: Class<*>): Boolean = AppWidgetManager.getInstance(c).let { it.isRequestPinAppWidgetSupported && it.requestPinAppWidget(ComponentName(c, kind), null, null) }

/** 위젯마다 정하는 것. [solid]는 바탕 진하기(0~100) */
data class Look(val big: Boolean = false, val solid: Int = 100, val pictures: Boolean = true)

/** 위젯 목록에서 누른 줄을 받는다. 목록의 줄에는 앱을 여는 것과 끝내는 것을 따로 달 수 없어 여기서 나눈다. 화면은 보이지 않는다 */
class Tap : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); val id = intent.getStringExtra("id").orEmpty()
        when (intent.getStringExtra("what")) {
            "done" -> sendBroadcast(Intent(this, ReminderReceiver::class.java).setAction("done").setData(android.net.Uri.fromParts("itda", id, null)))
            "todo" -> startActivity(Widgets.open(this, 0, null, id))
            "day" -> startActivity(Widgets.open(this, 1, LocalDate.ofEpochDay(intent.getLongExtra("at", 0))))
        }
        finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}

/** 네 가지 위젯을 그린다. 높이가 줄면 눌러 담지 않고 보여 줄 것을 바꾼다 */
object Widgets {
    /** 되돌리기가 떠 있는 동안 */
    const val STAY = 7000L
    /** 새로 넣은 할 일을 짚어 주는 동안 */
    const val NEW = 4000L
    private fun ids(c: Context, kind: Class<*>) = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, kind)) ?: IntArray(0)
    fun any(c: Context) = WIDGETS.any { ids(c, it.first).isNotEmpty() }
    fun placed(c: Context): List<Pair<Int, String>> = WIDGETS.flatMap { (k, n) -> ids(c, k).map { it to n } }
    private fun file(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun look(c: Context, id: Int) = file(c).run { Look(getBoolean("$id.big", false), getInt("$id.solid", 100), getBoolean("$id.pictures", true)) }
    fun setLook(c: Context, id: Int, l: Look) = file(c).edit().putBoolean("$id.big", l.big).putInt("$id.solid", l.solid).putBoolean("$id.pictures", l.pictures).apply()
    fun forget(c: Context, id: Int) { file(c).edit().apply { listOf("$id", "$id.at", "$id.near", "$id.big", "$id.solid", "$id.pictures").forEach(::remove) }.apply() }

    @Synchronized
    fun update(c: Context) {
        if (!any(c)) return
        val m = AppWidgetManager.getInstance(c); val q = Quick(c)
        for ((kind, _) in WIDGETS) for (id in ids(c, kind)) {
            val o = m.getAppWidgetOptions(id); val upright = c.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val high = o.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 } ?: 260
            m.updateAppWidget(id, draw(c, kind, id, high, q))
        }
    }

    // ---- 위젯에서 누른 것. 날이 바뀌면 고른 날과 넘긴 달은 오늘로 돌아온다
    fun pick(c: Context, text: String, today: LocalDate = LocalDate.now()) { val (id, day) = text.split(' '); file(c).edit().putString(id, "$today $day").apply(); update(c) }
    fun go(c: Context, text: String, today: LocalDate = LocalDate.now()) { val (id, day) = text.split(' '); file(c).edit().putString("$id.at", "$today $day").apply(); update(c) }
    fun home(c: Context, id: String) { file(c).edit().remove(id).remove("$id.at").apply(); update(c) }
    fun turn(c: Context, id: String) { file(c).edit().putBoolean("$id.near", !file(c).getBoolean("$id.near", false)).apply(); update(c) }
    /** 방금 끝낸 일. 되돌리면 지운다 */
    fun finished(c: Context, todo: String?, now: LocalDateTime = LocalDateTime.now()) = file(c).edit().putString("undo", todo?.let { "$it ${stamp(now)}" }).apply()
    /** 방금 넣은 일. 목록이 그 줄로 옮겨 가 짚어 준다 */
    fun added(c: Context, todo: String, now: LocalDateTime = LocalDateTime.now()) = file(c).edit().putString("new", "$todo ${stamp(now)}").apply()
    private fun stamp(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun saved(c: Context, key: String, today: LocalDate) = file(c).getString(key, null)?.split(' ')?.takeIf { it[0] == "$today" }?.let { LocalDate.parse(it[1]) }
    private fun recent(c: Context, key: String, now: LocalDateTime, stay: Long) = file(c).getString(key, null)?.takeIf { stamp(now) - it.substringAfterLast(' ').toLong() in 0 until stay }?.substringBeforeLast(' ')

    fun open(c: Context, tab: Int, day: LocalDate?, todo: String? = null): Intent = Intent(c, MainActivity::class.java).setAction("widget $tab $day $todo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { day?.let { putExtra("day", it.toEpochDay()) }; todo?.let { putExtra("todo", it) } }
    private fun app(c: Context, tab: Int, day: LocalDate?, todo: String? = null): PendingIntent = PendingIntent.getActivity(c, 0, open(c, tab, day, todo), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** 첫 화면 위에 뜨는 하루 카드. [id]는 고른 날을 적어 둘 위젯이고 0이면 적지 않는다 */
    private fun card(c: Context, id: Int, day: LocalDate) = Reminders.small(c, "day", "$id $day")

    // ---- 색과 글
    private val BACKS = intArrayOf(R.drawable.w_p0, R.drawable.w_p1, R.drawable.w_p2, R.drawable.w_p3, R.drawable.w_p4, R.drawable.w_p5, R.drawable.w_p6, R.drawable.w_p7, R.drawable.w_p8, R.drawable.w_p9, R.drawable.w_p10, R.drawable.w_p11)
    private val BARS = intArrayOf(R.drawable.w_b0, R.drawable.w_b1, R.drawable.w_b2, R.drawable.w_b3, R.drawable.w_b4, R.drawable.w_b5, R.drawable.w_b6, R.drawable.w_b7, R.drawable.w_b8, R.drawable.w_b9, R.drawable.w_b10, R.drawable.w_b11)
    private fun RemoteViews.back(view: Int, color: EventColor?) = setInt(view, "setBackgroundResource", if (color == null) R.drawable.w_none else BACKS[color.ordinal])
    /** 어두운 화면으로 바뀌면 첫 화면이 알아서 바꾸게 색의 이름을 넘긴다 */
    private fun RemoteViews.tint(c: Context, view: Int, color: Int) { if (Build.VERSION.SDK_INT >= 31) setColorStateList(view, "setTextColor", color) else setTextColor(view, c.getColor(color)) }
    private fun RemoteViews.show(view: Int, on: Boolean) = setViewVisibility(view, if (on) View.VISIBLE else View.GONE)
    private fun word(k: Look, b: Badge) = (if (k.pictures) b.picture + "\u2009" else "") + b.text

    fun draw(c: Context, kind: Class<*>, id: Int, high: Int, q: Quick): RemoteViews {
        val k = look(c, id)
        val v = when {
            kind == TodayWidget::class.java -> today(c, q, k)
            high < 125 -> if (kind == TodoWidget::class.java) nextTodo(c, q) else line(c, q)
            kind == TodoWidget::class.java -> todos(c, id, q, k, high)
            kind == MonthWidget::class.java -> calendar(c, id, q, k, high)
            else -> both(c, id, q, k, high)
        }
        v.setInt(android.R.id.background, "setImageAlpha", k.solid * 255 / 100)
        return v
    }

    // ---- 한 칸 높이와 오늘
    private fun dayLine(q: Quick, d: LocalDate) = "${d.dayOfMonth}일 ${nameOf(d)}"
    private fun work(q: Quick, d: LocalDate) = q.book.takeIf { it.used }?.on(d)
    /** 지금부터 다음 일정이나 시각 있는 할 일 하나. 열흘 안에서 찾는다 */
    private fun next(q: Quick): String? {
        val minute = q.now.hour * 60 + q.now.minute
        val events = q.events(q.today, q.today.plusDays(10)).filter { !it.isPast(q.today, minute) }.map { e -> Triple(maxOf(e.day, q.today), if (e.allDay || e.day < q.today) -1 else e.start, e.name) }
        val todos = q.todos().open().mapNotNull { t -> val at = t.time ?: return@mapNotNull null; val d = t.day ?: return@mapNotNull null; Triple(d, at, t.name).takeIf { d == q.today && at >= minute || d > q.today && d <= q.today.plusDays(10) } }
        val (d, at, name) = (events + todos).minWithOrNull(compareBy({ it.first }, { it.second })) ?: return null
        val word = if (q.prefs.hideTitles) "일정" else name
        return listOfNotNull(if (d == q.today) null else if (d == q.today.plusDays(1)) "내일" else dayLine(q, d), if (at < 0) null else clock(at), word).joinToString(" ")
    }
    private fun line(c: Context, q: Quick): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_one); val w = work(q, q.today); val b = w?.badge(q.prefs.tints)
        v.show(R.id.w_circle, false); v.show(R.id.w_undo, false)
        v.setTextViewText(R.id.w_name, listOfNotNull(dayLine(q, q.today), b?.let { listOf(it.text, w.hours).filter { x -> x.isNotEmpty() }.joinToString(" ") }).joinToString(" · "))
        v.setTextViewText(R.id.w_time, next(q)?.let { "다음 $it" } ?: "다음 일정이 없어요")
        v.setOnClickPendingIntent(R.id.w_text, card(c, 0, q.today)); v.setOnClickPendingIntent(R.id.w_plus, Reminders.small(c, "add", ""))
        return v
    }
    private fun nextTodo(c: Context, q: Quick): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_one); val t = q.todos().open().firstOrNull()
        v.show(R.id.w_circle, t != null); undo(c, v, q)
        v.setTextViewText(R.id.w_name, if (t == null) "남은 할 일이 없어요" else if (q.prefs.hideTitles) "할 일" else t.name)
        v.setTextViewText(R.id.w_time, t?.let { todoWhen(it, q.today).ifEmpty { "날짜 없음" } } ?: "＋를 눌러 적어요")
        v.tint(c, R.id.w_time, if (t?.late(q.now) == true) R.color.w_late else R.color.w_mut)
        if (t != null) { v.setImageViewResource(R.id.w_circle, R.drawable.w_open); v.setContentDescription(R.id.w_circle, "${t.name} 완료"); v.setOnClickPendingIntent(R.id.w_circle, Reminders.act(c, "done", t.id)) }
        v.setOnClickPendingIntent(R.id.w_text, app(c, 0, null, t?.id)); v.setOnClickPendingIntent(R.id.w_plus, Reminders.small(c, "add", ""))
        return v
    }
    private fun today(c: Context, q: Quick, k: Look): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_today); val w = work(q, q.today); val b = w?.badge(q.prefs.tints)
        v.setTextViewText(R.id.w_num, "${q.today.dayOfMonth}"); v.setTextViewText(R.id.w_title, "${nameOf(q.today)}요일")
        v.tint(c, R.id.w_num, dateColor(q.today, R.color.w_ink))
        v.show(R.id.w_duty, b != null); v.back(R.id.w_duty, b?.color); v.setTextViewText(R.id.w_duty, b?.let { word(k, it) }.orEmpty()); v.setTextViewText(R.id.w_time, w?.hours.orEmpty())
        v.setTextViewText(R.id.w_name, next(q) ?: "다음 일정이 없어요")
        val tomorrow = work(q, q.today.plusDays(1))?.badge(q.prefs.tints); v.show(R.id.w_sub, tomorrow != null); v.setTextViewText(R.id.w_sub, tomorrow?.let { "내일 ${it.text}" }.orEmpty())
        v.setOnClickPendingIntent(R.id.w_text, card(c, 0, q.today))
        return v
    }

    // ---- 목록
    private sealed interface Line
    private class One(val t: Todo, val time: String, val new: Boolean) : Line
    private class Plan(val e: Event) : Line
    /** 할 일 옆에 적는 때. 오늘 것은 시각만 적는다 */
    private fun whenOf(t: Todo, today: LocalDate) = when (t.day) {
        today -> t.time?.let(::clock).orEmpty()
        today.minusDays(1) -> listOfNotNull("어제", t.time?.let(::clock)).joinToString(" ")
        else -> todoWhen(t, today)
    }

    private fun undo(c: Context, v: RemoteViews, q: Quick) {
        val id = recent(c, "undo", q.now, STAY); v.show(R.id.w_undo, id != null)
        if (id != null) v.setOnClickPendingIntent(R.id.w_undo, Reminders.act(c, "done", id))
    }
    private fun headless(v: RemoteViews) { v.show(R.id.w_go_left, false); v.show(R.id.w_go_right, false); v.show(R.id.w_now, false) }

    private fun todos(c: Context, id: Int, q: Quick, k: Look, high: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_todo); headless(v); undo(c, v, q); val near = file(c).getBoolean("$id.near", false)
        val all = q.todos(q.today.atStartOfDay()).filter { !it.bell }; val left = all.open().filter { !near || it.day != null && it.day!! <= q.today }
        val new = recent(c, "new", q.now, NEW); val done = all.filter { it.done != null }.sortedByDescending { it.done }
        v.setTextViewText(R.id.w_title, if (near) "오늘까지 ▾" else "할 일 ▾"); v.setOnClickPendingIntent(R.id.w_title, Reminders.act(c, "turn", "$id"))
        v.setTextViewText(R.id.w_sub, "${left.size}개"); v.setOnClickPendingIntent(R.id.w_sub, app(c, 0, null)); v.setOnClickPendingIntent(R.id.w_plus, Reminders.small(c, "add", ""))
        // 날짜와 시각 차례다. 날짜 없는 것은 그 뒤, 끝낸 것은 맨 아래다
        val rows = (left.sortedWith(compareBy({ it.day ?: LocalDate.MAX }, { it.time ?: 2000 })) + done).map { One(it, whenOf(it, q.today), it.id == new) }
        list(c, v, q, k, rows, "남은 할 일이 없어요", (high - 60) / if (k.big) 44 else 37)
        return v
    }

    /** 31부터는 손가락으로 미는 목록이다. 그 아래에서는 들어가는 만큼만 보인다 */
    private fun list(c: Context, v: RemoteViews, q: Quick, k: Look, rows: List<Line>, none: String, room: Int) {
        val scroll = Build.VERSION.SDK_INT >= 31
        v.show(R.id.w_none, rows.isEmpty()); v.setTextViewText(R.id.w_none, none); v.setOnClickPendingIntent(R.id.w_none, app(c, 0, null))
        v.show(R.id.w_list, scroll && rows.isNotEmpty()); v.show(R.id.w_body, !scroll && rows.isNotEmpty()); v.removeAllViews(R.id.w_body)
        if (scroll) {
            val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
            rows.take(100).forEach { l -> items.addItem(when (l) { is One -> l.t.id.hashCode() + (1L shl 40); is Plan -> l.e.id.hashCode() + (2L shl 40) }, view(c, q, k, l, false)) }
            v.setRemoteAdapter(R.id.w_list, items.build())
            v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getActivity(c, 0, Intent(c, Tap::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            rows.indexOfFirst { it is One && it.new }.takeIf { it >= 0 }?.let { v.setScrollPosition(R.id.w_list, it) }
        } else rows.take(room.coerceAtLeast(1)).forEach { v.addView(R.id.w_body, view(c, q, k, it, true)) }
    }
    private fun view(c: Context, q: Quick, k: Look, l: Line, direct: Boolean): RemoteViews {
        val r = RemoteViews(c.packageName, if (k.big) R.layout.w_row_big else R.layout.w_row); val t = (l as? One)?.t; val e = (l as? Plan)?.e; val done = t?.done != null
        val hide = q.prefs.hideTitles && e?.holiday != true; val name = t?.name ?: e!!.name
        // 목록은 줄을 돌려 쓴다. 바뀌는 것은 늘 모두 적는다
        r.setInt(R.id.w_row, "setBackgroundResource", if ((l as? One)?.new == true) R.drawable.w_new else R.drawable.w_none)
        r.show(R.id.w_circle, t != null); r.show(R.id.w_mark, e != null)
        r.setTextViewText(R.id.w_name, if (hide) "\u2007".repeat(14) else name)
        r.setInt(R.id.w_name, "setBackgroundResource", if (hide) R.drawable.w_hide else R.drawable.w_none)
        r.setInt(R.id.w_name, "setPaintFlags", if (done) Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG else Paint.ANTI_ALIAS_FLAG)
        r.tint(c, R.id.w_name, if (done) R.color.w_mut else R.color.w_ink)
        r.setTextViewText(R.id.w_time, if (l is One) l.time else if (e!!.allDay) "종일" else clock(e.start)); r.tint(c, R.id.w_time, if (t?.late(q.now) == true) R.color.w_late else R.color.w_mut)
        fun click(view: Int, to: PendingIntent, what: String, id: String, at: LocalDate? = null) {
            if (direct) r.setOnClickPendingIntent(view, to)
            else r.setOnClickFillInIntent(view, Intent().putExtra("what", what).putExtra("id", id).apply { at?.let { putExtra("at", it.toEpochDay()) } })
        }
        if (t != null) {
            r.setImageViewResource(R.id.w_circle, if (done) R.drawable.w_done else R.drawable.w_open)
            r.setContentDescription(R.id.w_circle, (if (hide) "할 일" else name) + if (done) " 완료 취소" else " 완료")
            click(R.id.w_circle, Reminders.act(c, "done", t.id), "done", t.id); click(R.id.w_text, app(c, 0, null, t.id), "todo", t.id)
        } else { r.back(R.id.w_color, color(q, e!!)); click(R.id.w_text, app(c, 1, e.day), "day", "", e.day) }
        return r
    }

    // ---- 달력
    private fun color(q: Quick, e: Event) = if (e.holiday) Tints.of(Tints.RED, q.prefs.tints) else e.color
    private fun dateColor(d: LocalDate, plain: Int) = if (kr.itda.core.Holidays.isRed(d)) R.color.w_sun else if (d.dayOfWeek.value == 6) R.color.w_sat else plain

    /** 제목 줄: ‹ 12월 ›, 오늘로, 할 일 적기. [month]면 한 달씩, 아니면 한 주씩 넘긴다 */
    private fun head(c: Context, v: RemoteViews, q: Quick, id: Int, at: LocalDate, title: LocalDate, month: Boolean, sel: LocalDate, sub: String) {
        v.show(R.id.w_go_left, true); v.show(R.id.w_go_right, true); undo(c, v, q)
        fun to(n: Long) = Reminders.act(c, "go", "$id ${if (month) at.withDayOfMonth(1).plusMonths(n) else at.plusWeeks(n)}")
        v.setOnClickPendingIntent(R.id.w_go_left, to(-1)); v.setOnClickPendingIntent(R.id.w_go_right, to(1))
        v.setContentDescription(R.id.w_go_left, if (month) "앞 달" else "앞 주"); v.setContentDescription(R.id.w_go_right, if (month) "다음 달" else "다음 주")
        v.setTextViewText(R.id.w_title, "${title.monthValue}월"); v.setOnClickPendingIntent(R.id.w_title, app(c, 1, sel))
        v.setTextViewText(R.id.w_sub, sub); v.setOnClickPendingIntent(R.id.w_sub, app(c, 1, sel))
        val away = sel != q.today || if (month) YearMonth.from(at) != YearMonth.from(q.today) else weekStart(at, q.prefs.mondayFirst) != weekStart(q.today, q.prefs.mondayFirst)
        v.show(R.id.w_now, away); v.setOnClickPendingIntent(R.id.w_now, Reminders.act(c, "home", "$id")); v.setOnClickPendingIntent(R.id.w_plus, Reminders.small(c, "add", if (sel == q.today) "" else "$sel"))
    }
    private fun weeks(q: Quick, at: LocalDate, n: Int) = weekStart(at, q.prefs.mondayFirst).let { s -> List(n) { w -> List(7) { s.plusDays(w * 7L + it) } } }

    private fun calendar(c: Context, id: Int, q: Quick, k: Look, high: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_cal); val at = saved(c, "$id.at", q.today) ?: q.today; val month = high >= 330
        val weeks = if (month) monthWeeks(YearMonth.from(at), q.prefs.mondayFirst) else weeks(q, at, if (high < 235) 1 else 3)
        val b = work(q, q.today)?.badge(q.prefs.tints)
        head(c, v, q, id, at, if (month) at else weeks[0][3], month, q.today, if (high < 235) "" else b?.let { "오늘 " + "${it.text} ${work(q, q.today)?.hours.orEmpty()}".trim() } ?: dayLine(q, q.today))
        grid(c, v, q, k, weeks, if (month) YearMonth.from(at) else null, (high - 78f) / weeks.size, R.layout.w_week, saved(c, "$id", q.today), id, true)
        return v
    }
    private fun both(c: Context, id: Int, q: Quick, k: Look, high: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_both); val at = saved(c, "$id.at", q.today) ?: q.today; val sel = saved(c, "$id", q.today) ?: q.today; val month = high >= 450
        val weeks = if (month) monthWeeks(YearMonth.from(at), q.prefs.mondayFirst) else weeks(q, at, 1); val w = work(q, sel)
        head(c, v, q, id, at, if (month) at else weeks[0][3], month, sel, listOfNotNull(dayLine(q, sel), w?.let { x -> x.badge(q.prefs.tints)?.text?.let { "$it ${x.hours}".trim() } }).joinToString(" · "))
        val low = !k.big
        grid(c, v, q, k, weeks, if (month) YearMonth.from(at) else null, 0f, if (low) R.layout.w_week_low else R.layout.w_week_mid, sel, id, false)
        val minute = q.now.hour * 60 + q.now.minute; val all = q.todos(minOf(sel, q.today).atStartOfDay()).filter { !it.bell }; val new = recent(c, "new", q.now, NEW)
        // 오늘은 지난 것과 날짜 없는 것도 함께 본다. 일정과 할 일은 시각대로 섞는다
        val events = eventsOn(sel, q.events(sel, sel)).filter { sel != q.today || !it.isPast(q.today, minute) }.map { (if (it.allDay) -1 else it.start) to Plan(it) }
        val left = all.open().filter { it.day == sel || sel == q.today && (it.day == null || it.day!! < q.today) }.map { t -> (if (t.day == null) 3000 else if (t.day!! < sel) -2 else t.time ?: 2000) to One(t, if (t.day == sel) t.time?.let(::clock).orEmpty() else whenOf(t, q.today), t.id == new) }
        val done = all.filter { it.done != null && (it.day == sel || sel == q.today && it.done!!.toLocalDate() == sel) }.map { One(it, it.time?.let(::clock).orEmpty(), false) }
        list(c, v, q, k, (events + left).sortedBy { it.first }.map { it.second } + done, "비어 있어요", (high - 70 - weeks.size * if (low) 50 else 54) / if (k.big) 44 else 37)
        return v
    }

    /** 날짜 칸들. 날을 누르면 하루 카드가 뜬다. [sel]은 테두리를 두르는 날이다. [names]면 일정 이름을 적고 아니면 몇 개인지만 적는다. [tall]은 한 주의 높이 */
    private fun grid(c: Context, v: RemoteViews, q: Quick, k: Look, weeks: List<List<LocalDate>>, month: YearMonth?, tall: Float, layout: Int, sel: LocalDate?, id: Int, names: Boolean) {
        val hide = q.prefs.hideTitles; val first = weeks.first().first(); val events = q.events(first, weeks.last().last()); val todos = q.todos(minOf(first, q.today).atStartOfDay()).filter { it.from == null }
        // 첫 화면은 그려 둔 위젯에 덧그린다. 비우지 않으면 줄이 쌓인다
        v.removeAllViews(R.id.w_month)
        v.addView(R.id.w_month, RemoteViews(c.packageName, R.layout.w_names).apply { weeks[0].forEach { d -> addView(R.id.w_week, RemoteViews(c.packageName, R.layout.w_name).apply { setTextViewText(R.id.w_text, nameOf(d)); tint(c, R.id.w_text, if (d.dayOfWeek.value == 7) R.color.w_sun else if (d.dayOfWeek.value == 6) R.color.w_sat else R.color.w_mut) }) } })
        val item = if (k.big) 18 else 15; val task = q.prefs.tints[Tints.TODO] ?: EventColor.VIEW
        weeks.forEach { week ->
            val row = RemoteViews(c.packageName, layout)
            week.forEach { d -> row.addView(R.id.w_week, RemoteViews(c.packageName, if (month != null && YearMonth.from(d) != month) R.layout.w_day_dim else R.layout.w_day).apply {
                val w = work(q, d); val b = w?.badge(q.prefs.tints)
                setTextViewText(R.id.w_num, "${d.dayOfMonth}")
                if (d == q.today) { setInt(R.id.w_num, "setBackgroundResource", R.drawable.w_today); tint(c, R.id.w_num, R.color.w_bg) } else tint(c, R.id.w_num, dateColor(d, R.color.w_ink))
                if (d == sel) setInt(R.id.w_day, "setBackgroundResource", R.drawable.w_pick)
                fun put(layout: Int, t: String, color: EventColor?) = addView(R.id.w_items, RemoteViews(c.packageName, layout).apply { setTextViewText(R.id.w_text, t); if (color != null) back(R.id.w_text, color) })
                if (b != null) put(if (k.big) R.layout.w_tag_big else R.layout.w_tag, word(k, b), b.color)
                setOnClickPendingIntent(R.id.w_day, card(c, id, d))
                // 일정과 할 일을 시각대로 섞는다. 끝낸 할 일은 줄을 긋고 남긴다
                val rows: List<Pair<Int, Any>> = eventsOn(d, events).map { (if (it.allDay) -1 else it.start) to it } + w?.records.orEmpty().filter { it.line && it.title != b?.key }.map { -1 to it } + todos.on(d).map { (it.time ?: 2000) to it }
                val all = rows.sortedBy { it.first }.map { it.second }
                setContentDescription(R.id.w_day, listOfNotNull("${d.monthValue}월 ${d.dayOfMonth}일 ${nameOf(d)}요일", b?.text, if (all.isEmpty()) null else "${all.size}개").joinToString(", "))
                if (!names) { if (all.isNotEmpty()) put(R.layout.w_more, "+${all.size}", null) } else {
                    // 다 못 적으면 마지막 줄에 남은 수를 적는다
                    val space = tall - 21 - if (b != null) item else 0; val fits = (space / item).toInt(); val n = if (all.size <= fits) all.size else ((space - 11) / item).toInt().coerceIn(0, all.size)
                    all.take(n).forEach { x -> when (x) {
                        is Event -> put(if (k.big) R.layout.w_item_big else R.layout.w_item, if (hide && !x.holiday) " " else x.name, color(q, x))
                        is kr.itda.core.WorkRecord -> put(if (k.big) R.layout.w_item_big else R.layout.w_item, if (hide) " " else x.title, Tints.of(if (x.kind == kr.itda.core.RecordKind.TRIP) Tints.TRIP else Tints.TRAINING, q.prefs.tints))
                        is Todo -> addView(R.id.w_items, RemoteViews(c.packageName, if (k.big) R.layout.w_task_big else R.layout.w_task).apply {
                            setTextViewText(R.id.w_text, if (hide) " " else x.name); setInt(R.id.w_text, "setBackgroundResource", BARS[task.ordinal])
                            if (x.done != null) { setInt(R.id.w_text, "setPaintFlags", Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG); tint(c, R.id.w_text, R.color.w_mut) }
                        })
                    } }
                    if (all.size > n && space - n * item >= 11) put(R.layout.w_more, "+${all.size - n}", null)
                }
            }) }
            v.addView(R.id.w_month, row)
        }
    }
}
