package kr.itda.data

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.thread
import kr.itda.MainActivity
import kr.itda.R
import kr.itda.core.Event
import kr.itda.core.Later
import kr.itda.core.Todo
import kr.itda.core.TodoRepeat
import kr.itda.core.clock
import kr.itda.core.remindAt
import kr.itda.widget.SmallActivity
import kr.itda.widget.Widgets

/** 가장 가까운 알림 하나만 예약해 두고, 울리면 다음 것을 예약한다. 일정, 할 일, 당번이 함께 쓴다 */
object Reminders {
    private const val EVENT = "event"
    private const val TODO = "todo"
    private const val LOUD = "loud"
    private const val LAST = "last"
    private const val FIXED = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private fun prefs(c: Context) = c.getSharedPreferences("reminder", Context.MODE_PRIVATE)
    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun allowed(c: Context) = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private class Ring(val at: LocalDateTime, val show: (Context) -> Unit)

    private fun rings(c: Context): List<Ring> {
        val q = Quick(c); val today = LocalDate.now()
        val events = Store.get(c).events().reminders(today.minusDays(1).toEpochDay()).map { it.event() }.mapNotNull { e -> e.remindAt()?.let { Ring(it) { c -> show(c, e) } } }
        val todos = q.todos().flatMap { t ->
            // 되풀이는 오늘 것을 못 했어도 다음 차례가 울려야 한다
            val next = if (t.repeat != TodoRepeat.NONE && t.day != null) t.repeat.after(t.day!!, q.book)?.let { t.copy(day = it, again = null) } else null
            listOfNotNull(t, next).mapNotNull { x -> x.ringAt()?.let { Ring(it) { c -> show(c, x, q.prefs.later) } } }
        }
        val duty = q.book.turn?.alarm?.let { before -> q.book.duties(today.minusDays(1), 3).mapNotNull { d ->
            val start = q.book.base(d)?.takeIf { it.works }?.start ?: return@mapNotNull null
            Ring(d.atStartOfDay().plusMinutes((start - before).toLong())) { c -> showDuty(c, d, start) }
        } }.orEmpty()
        return (events + todos + duty).sortedBy { it.at }
    }

    /** 바뀐 것을 알림과 위젯에 함께 반영한다. 화면을 막지 않는 곳에서 부른다 */
    fun refresh(c: Context) { schedule(c); Widgets.update(c) }

    /** 화면을 막지 않는 곳에서 부른다 */
    fun schedule(c: Context) {
        val now = LocalDateTime.now()
        val manager = c.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(c, 0, Intent(c, ReminderReceiver::class.java).setAction("remind"), FIXED)
        val next = rings(c).firstOrNull { it.at > now }?.at
        if (next == null) manager.cancel(intent)
        else if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), intent)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), intent)
        // 위젯을 놓았으면 자정에 날짜를 바꿔 주고, 그 전이라도 일정이 끝나거나 할 일 시각이 지나면 다음 것을 보인다
        val turn = PendingIntent.getBroadcast(c, 1, Intent(c, ReminderReceiver::class.java).setAction("midnight"), FIXED)
        if (Widgets.any(c)) manager.set(AlarmManager.RTC, millis(Quick(c, now).turns().plusSeconds(20)), turn) else manager.cancel(turn)
    }

    /** 지난번 뒤로 때가 된 알림을 띄운다. 기기가 꺼져 있던 동안의 것은 한 시간 안의 것만 */
    fun fire(c: Context) {
        val now = LocalDateTime.now()
        val floor = maxOf(prefs(c).getLong(LAST, 0), millis(now.minusHours(1)))
        if (allowed(c)) rings(c).filter { millis(it.at) > floor && it.at <= now }.forEach { it.show(c) }
        prefs(c).edit().putLong(LAST, millis(now)).apply()
    }

    private fun channel(c: Context, id: String, name: String) {
        val ch = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH)
        if (id == LOUD) {
            ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            ch.enableVibration(true); ch.vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600); ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager(c).createNotificationChannel(ch)
    }
    private fun day(d: LocalDate) = "${d.monthValue}월 ${d.dayOfMonth}일"
    private fun app(c: Context, key: String, put: Intent.() -> Unit) = PendingIntent.getActivity(c, key.hashCode(), Intent(c, MainActivity::class.java).setAction("open:$key").apply(put), FIXED)

    private fun show(c: Context, e: Event) {
        channel(c, EVENT, "일정 알림")
        val time = if (e.allDay) "하루 종일" else "${clock(e.start)} – ${clock(e.end)}"
        manager(c).notify(e.id.hashCode(), Notification.Builder(c, EVENT).setSmallIcon(R.drawable.ic_bell).setContentTitle(e.name)
            .setContentText("${day(e.day)} $time").setContentIntent(app(c, "event ${e.id}") { putExtra("day", e.day.toEpochDay()) }).setAutoCancel(true)
            .setWhen(Instant.now().toEpochMilli()).build())
    }

    private fun showDuty(c: Context, d: LocalDate, start: Int) {
        channel(c, EVENT, "일정 알림")
        manager(c).notify("duty".hashCode(), Notification.Builder(c, EVENT).setSmallIcon(R.drawable.ic_bell).setContentTitle(if (d == LocalDate.now()) "오늘 당번이에요" else "${day(d)} 당번이에요")
            .setContentText("${clock(start)} 근무 시작").setContentIntent(app(c, "duty") { putExtra("day", d.toEpochDay()) }).setAutoCancel(true).build())
    }

    fun act(c: Context, what: String, id: String): PendingIntent = PendingIntent.getBroadcast(c, 0, Intent(c, ReminderReceiver::class.java).setAction(what).setData(Uri.fromParts("itda", id, null)), FIXED)
    fun small(c: Context, what: String, id: String): PendingIntent = PendingIntent.getActivity(c, 0, SmallActivity.intent(c, what, id), FIXED)
    private fun Notification.Builder.button(name: String, to: PendingIntent) = addAction(Notification.Action.Builder(null, name, to).build())

    /** 완료, 마지막에 고른 미루기, 다른 시간 */
    private fun show(c: Context, t: Todo, last: Later) {
        channel(c, if (t.loud) LOUD else TODO, if (t.loud) "크게 울리는 할 일" else "할 일 알림")
        val at = listOfNotNull(t.day?.let(::day), t.time?.let(::clock)).joinToString(" ")
        val n = Notification.Builder(c, if (t.loud) LOUD else TODO).setSmallIcon(R.drawable.ic_bell).setContentTitle(t.name).setContentText(at)
            .setContentIntent(app(c, "todo ${t.id}") { putExtra("todo", t.id) }).setAutoCancel(true)
            .button("완료", act(c, "done", t.id)).button(last.label, act(c, "later", t.id)).button("다른 시간", small(c, "later", t.id))
        if (t.loud) n.setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(small(c, "loud", t.id), true)
        manager(c).notify(t.id.hashCode(), n.build())
    }
    /** 끝나는 때를 모르고 떠난 출장은 시작을 완료했을 때 한 번 묻는다 */
    fun askTrip(c: Context, id: String) {
        if (!allowed(c)) return
        channel(c, TODO, "할 일 알림")
        manager(c).notify("trip".hashCode(), Notification.Builder(c, TODO).setSmallIcon(R.drawable.ic_bell).setContentTitle("출장은 언제 끝나요?").setContentText("누르면 끝나는 시각에 알려요. 밀어서 지워도 돼요")
            .setContentIntent(app(c, "trip $id") { putExtra("trip", id) }).setAutoCancel(true).build())
    }
    fun clear(c: Context, id: String) = manager(c).cancel(id.hashCode())

    /** 14부터는 잠긴 화면에 띄우는 것을 따로 허용해야 할 수 있다 */
    fun fullBlocked(c: Context) = Build.VERSION.SDK_INT >= 34 && !manager(c).canUseFullScreenIntent()
    fun askFull(c: Context) { if (Build.VERSION.SDK_INT >= 34) runCatching { c.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", c.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync(); val id = intent.data?.schemeSpecificPart
        thread {
            try {
                when (intent.action) {
                    "done" -> if (id != null) {
                        val q = Quick(context); val open = q.todo(id)?.done == null
                        val trip = q.finish(id); Widgets.finished(context, id.takeIf { open }); Reminders.clear(context, id); Reminders.refresh(context)
                        if (trip != null) Reminders.askTrip(context, trip)
                        // 되돌리기를 잠깐 띄웠다가 치운다
                        if (open && Widgets.any(context)) { Thread.sleep(Widgets.STAY + 200); Widgets.update(context) }
                    }
                    "later" -> if (id != null) { val q = Quick(context); q.later(id, q.prefs.later); Reminders.clear(context, id); Reminders.refresh(context) }
                    "day" -> if (id != null) Widgets.pick(context, id)
                    "go" -> if (id != null) Widgets.go(context, id)
                    "home" -> if (id != null) Widgets.home(context, id)
                    "turn" -> if (id != null) Widgets.turn(context, id)
                    else -> { Reminders.fire(context); Reminders.refresh(context) }
                }
            } finally { pending.finish() }
        }
    }
}
