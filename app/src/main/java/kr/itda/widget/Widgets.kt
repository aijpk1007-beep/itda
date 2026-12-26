package kr.itda.widget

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
import kotlin.concurrent.thread
import kr.itda.MainActivity
import kr.itda.R
import kr.itda.core.Event
import kr.itda.core.TODO_ORDER
import kr.itda.core.Todo
import kr.itda.core.bell
import kr.itda.core.clock
import kr.itda.core.eventsOn
import kr.itda.core.line
import kr.itda.core.monthWeeks
import kr.itda.core.on
import kr.itda.data.Quick
import kr.itda.data.Reminders
import kr.itda.ui.cal.cellText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.cal.todoWhen

class TodoWidget : Base()
class MonthWidget : Base()
class BothWidget : Base()
val WIDGETS = listOf(TodoWidget::class.java to "할 일", MonthWidget::class.java to "달력", BothWidget::class.java to "달력과 할 일을 하나로")

abstract class Base : AppWidgetProvider() {
    private fun later(c: Context, f: () -> Unit) { val wait = goAsync(); thread { try { f() } finally { wait?.finish() } } }
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = later(c) { Reminders.refresh(c) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = later(c) { Widgets.update(c) }
}

/** 첫 화면에 놓아 달라고 청한다. 안 되는 첫 화면이면 false */
fun pin(c: Context, kind: Class<*>): Boolean = AppWidgetManager.getInstance(c).let { it.isRequestPinAppWidgetSupported && it.requestPinAppWidget(ComponentName(c, kind), null, null) }

object Widgets {
    /** 끝낸 일이 줄을 그은 채 남아 있는 동안 */
    const val STAY = 1800L
    private fun ids(c: Context, kind: Class<*>) = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, kind)) ?: IntArray(0)
    fun any(c: Context) = WIDGETS.any { ids(c, it.first).isNotEmpty() }
    private fun file(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun update(c: Context) {
        if (!any(c)) return
        val m = AppWidgetManager.getInstance(c); val q = Quick(c)
        for ((kind, _) in WIDGETS) for (id in ids(c, kind)) {
            val o = m.getAppWidgetOptions(id); val upright = c.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val high = o.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 } ?: 260
            m.updateAppWidget(id, draw(c, kind, id, high, q))
        }
    }
    /** 하나로 합친 위젯에서 고른 날. 날이 바뀌면 오늘로 돌아온다 */
    fun pick(c: Context, text: String) { val (id, day) = text.split(' '); file(c).edit().putString(id, "${LocalDate.now()} $day").apply(); update(c) }
    private fun picked(c: Context, id: Int, today: LocalDate) = file(c).getString("$id", null)?.split(' ')?.takeIf { it[0] == "$today" }?.let { LocalDate.parse(it[1]) } ?: today

    fun draw(c: Context, kind: Class<*>, id: Int, high: Int, q: Quick): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.w_card); val today = q.today
        v.setOnClickPendingIntent(R.id.w_plus, Reminders.small(c, "add", ""))
        val now = LocalDateTime.now()
        // 첫 화면은 그려 둔 위젯에 덧그린다. 비우지 않으면 줄이 쌓인다
        v.removeAllViews(R.id.w_body); v.removeAllViews(R.id.w_month); v.setViewVisibility(R.id.w_month, View.GONE); v.setViewVisibility(R.id.w_more, View.GONE)
        fun fresh(t: Todo) = !t.bell && (t.done == null || t.done!! > now.minusNanos(STAY * 1_000_000))
        if (kind == TodoWidget::class.java) {
            v.setTextViewText(R.id.w_title, "할 일"); v.setOnClickPendingIntent(R.id.w_title, app(c, 0, null))
            fill(c, v, q, q.todos(now.minusSeconds(5)).filter(::fresh).sortedWith(TODO_ORDER), (high - 60) / 46, "남은 할 일이 없습니다")
            return v
        }
        val both = kind == BothWidget::class.java; val sel = if (both) picked(c, id, today) else today
        v.setTextViewText(R.id.w_title, "${sel.monthValue}월"); v.setOnClickPendingIntent(R.id.w_title, app(c, 1, today))
        val w = q.book.takeIf { it.used }?.on(sel)
        v.setTextViewText(R.id.w_sub, listOfNotNull("${sel.dayOfMonth}일 ${nameOf(sel)}", w?.text?.ifEmpty { null }).joinToString(" · "))
        if (both) {
            val lines = ((high * .4f).toInt() / 46).coerceIn(1, 5); val rows = q.todos(now.minusSeconds(5)).filter(::fresh)
            // 오늘은 지난 것과 날짜 없는 것도 함께 본다
            val todos = rows.filter { it.day == sel || sel == today && (it.day == null || it.day!! < today) }.sortedWith(TODO_ORDER)
            month(c, v, q, sel, id, high - 80 - lines * 46)
            fill(c, v, q, todos, lines, "비어 있습니다", eventsOn(sel, q.events(sel, sel)).filter { sel != today || !it.isPast(today, q.now.hour * 60 + q.now.minute) }, sel)
        } else month(c, v, q, sel, null, high - 70)
        return v
    }

    private fun app(c: Context, tab: Int, day: LocalDate?, todo: String? = null): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).setAction("widget $tab $day $todo").apply { day?.let { putExtra("day", it.toEpochDay()) }; todo?.let { putExtra("todo", it) } }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    /** 어두운 화면으로 바뀌면 첫 화면이 알아서 바꾸게 색의 이름을 넘긴다 */
    private fun RemoteViews.tint(c: Context, view: Int, color: Int) { if (Build.VERSION.SDK_INT >= 31) setColorStateList(view, "setTextColor", color) else setTextColor(view, c.getColor(color)) }
    private fun RemoteViews.hide(c: Context, view: Int) { setInt(view, "setBackgroundResource", R.drawable.w_hide); setTextColor(view, 0); setTextViewText(view, "\u2007".repeat(14)) }

    private fun fill(c: Context, v: RemoteViews, q: Quick, todos: List<Todo>, room: Int, none: String, events: List<Event> = emptyList(), day: LocalDate = q.today) {
        val total = todos.size + events.size
        val n = if (total > room) maxOf(1, room - 1) else room
        // 지난 할 일이 맨 위, 그날 것은 일정과 할 일을 시각대로 섞고, 시각이나 날짜가 없는 할 일이 마지막이다
        val rows = events.map { (if (it.allDay) -1 else it.start) to it } + todos.map { t -> (if (t.day == null) 3000 else if (t.day!! < day) -2 else t.time ?: 2000) to t }
        (if (events.isEmpty()) rows else rows.sortedBy { it.first }).take(n).forEach { (_, x) -> v.addView(R.id.w_body, if (x is Event) row(c, q, x) else row(c, q, x as Todo)) }
        val more = total - n
        if (more > 0 || total == 0) { v.setViewVisibility(R.id.w_more, View.VISIBLE); v.setTextViewText(R.id.w_more, if (total == 0) none else "${more}개 더"); v.setOnClickPendingIntent(R.id.w_more, app(c, 0, null)) }
    }
    private fun row(c: Context, q: Quick, e: Event): RemoteViews {
        val r = RemoteViews(c.packageName, R.layout.w_row)
        r.setImageViewResource(R.id.w_circle, R.drawable.w_line); r.setTextViewText(R.id.w_name, e.name); if (q.prefs.hideTitles && !e.holiday) r.hide(c, R.id.w_name)
        r.setTextViewText(R.id.w_time, if (e.allDay) "종일" else clock(e.start)); r.setOnClickPendingIntent(R.id.w_row, app(c, 1, e.day))
        return r
    }
    private fun row(c: Context, q: Quick, t: Todo): RemoteViews {
        val hide = q.prefs.hideTitles
        val r = RemoteViews(c.packageName, R.layout.w_row); val done = t.done != null
        r.setImageViewResource(R.id.w_circle, if (done) R.drawable.w_done else R.drawable.w_open)
        r.setContentDescription(R.id.w_circle, (if (hide) "할 일" else t.name) + if (done) " 완료 취소" else " 완료")
        r.setTextViewText(R.id.w_name, t.name)
        if (done) { r.setInt(R.id.w_name, "setPaintFlags", Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG); r.tint(c, R.id.w_name, R.color.w_mut) }
        if (hide) r.hide(c, R.id.w_name)
        r.setTextViewText(R.id.w_time, todoWhen(t, q.today)); if (t.late(q.now)) r.tint(c, R.id.w_time, R.color.w_sun)
        r.setOnClickPendingIntent(R.id.w_circle, Reminders.act(c, "done", t.id)); r.setOnClickPendingIntent(R.id.w_name, app(c, 0, null, t.id)); r.setOnClickPendingIntent(R.id.w_time, app(c, 0, null, t.id))
        return r
    }

    /** 이번 달. [pick]이 있으면 날을 눌러 그 자리에서 고르고, 없으면 앱의 그날이 열린다 */
    private fun month(c: Context, v: RemoteViews, q: Quick, sel: LocalDate, pick: Int?, high: Int) {
        val m = YearMonth.from(sel); val weeks = monthWeeks(m, q.prefs.mondayFirst); val hide = q.prefs.hideTitles
        val events = q.events(weeks.first().first(), weeks.last().last()); val todos = q.todos(m.atDay(1).atStartOfDay())
        v.setViewVisibility(R.id.w_month, View.VISIBLE)
        val names = RemoteViews(c.packageName, R.layout.w_names)
        weeks[0].forEach { d -> names.addView(R.id.w_week, RemoteViews(c.packageName, R.layout.w_name).apply { setTextViewText(R.id.w_text, nameOf(d)) }) }
        v.addView(R.id.w_month, names)
        val room = ((high - 18) / weeks.size - 21) / 17
        weeks.forEach { week ->
            val row = RemoteViews(c.packageName, R.layout.w_week)
            week.forEach { d ->
                val x = RemoteViews(c.packageName, R.layout.w_day)
                if (YearMonth.from(d) == m) {
                    val list = eventsOn(d, events); val w = q.book.takeIf { it.used }?.on(d)
                    x.setTextViewText(R.id.w_num, "${d.dayOfMonth}")
                    if (d == q.today) { x.setInt(R.id.w_num, "setBackgroundResource", R.drawable.w_today); x.tint(c, R.id.w_num, R.color.w_bg) } else if (d.dayOfWeek.value == 7 || list.any { it.holiday }) x.tint(c, R.id.w_num, R.color.w_sun)
                    if (pick != null && d == sel) x.setInt(R.id.w_day, "setBackgroundResource", R.drawable.w_pick)
                    if (w != null) { val t = cellText(w); x.setTextViewText(R.id.w_duty, t.take(1) + if (w.duty && t.length > 1) "★" else ""); x.tint(c, R.id.w_duty, if (w.shifts.any { it.works && !it.night }) R.color.w_day else R.color.w_night) }
                    x.setOnClickPendingIntent(R.id.w_day, if (pick != null) Reminders.act(c, "day", "$pick $d") else app(c, 1, d))
                    val names = list.map { it.name to false } + w?.records.orEmpty().filter { it.line }.map { it.title to false } + todos.on(d).filter { it.from == null }.map { "○ ${it.name}" to (it.done != null) }
                    names.take(room.coerceAtLeast(0)).forEach { (n, done) ->
                        x.addView(R.id.w_items, RemoteViews(c.packageName, R.layout.w_item).apply {
                            setTextViewText(R.id.w_text, if (hide) " " else if (done) n.drop(2) else n)
                            if (done) { setInt(R.id.w_text, "setPaintFlags", Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG); tint(c, R.id.w_text, R.color.w_mut) }
                        })
                    }
                }
                row.addView(R.id.w_week, x)
            }
            v.addView(R.id.w_month, row)
        }
    }
}
