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
import android.os.Build
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.thread
import kr.itda.MainActivity
import kr.itda.R
import kr.itda.core.Event
import kr.itda.core.clock
import kr.itda.core.remindAt

/** 가장 가까운 알림 하나만 예약해 두고, 울리면 다음 것을 예약한다 */
object Reminders {
    private const val CHANNEL = "event"
    private const val LAST = "last"
    private fun prefs(c: Context) = c.getSharedPreferences("reminder", Context.MODE_PRIVATE)
    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun upcoming(c: Context): List<Pair<LocalDateTime, Event>> =
        Store.get(c).events().reminders(LocalDate.now().minusDays(1).toEpochDay()).map { it.event() }
            .mapNotNull { e -> e.remindAt()?.let { it to e } }.sortedBy { it.first }

    /** 화면을 막지 않는 곳에서 부른다 */
    fun schedule(c: Context) {
        val now = LocalDateTime.now()
        val manager = c.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(c, 0, Intent(c, ReminderReceiver::class.java).setAction("remind"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val next = upcoming(c).firstOrNull { it.first > now }?.first
        if (next == null) { manager.cancel(intent); return }
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), intent)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), intent)
    }

    /** 지난번 뒤로 때가 된 알림을 띄운다. 기기가 꺼져 있던 동안의 것은 한 시간 안의 것만 */
    fun fire(c: Context) {
        val now = LocalDateTime.now()
        val floor = maxOf(prefs(c).getLong(LAST, 0), millis(now.minusHours(1)))
        upcoming(c).filter { (at, _) -> millis(at) > floor && at <= now }.forEach { show(c, it.second) }
        prefs(c).edit().putLong(LAST, millis(now)).apply()
    }

    private fun show(c: Context, e: Event) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = c.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "일정 알림", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, e.id.hashCode(), Intent(c, MainActivity::class.java).putExtra("day", e.day.toEpochDay()), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val time = if (e.allDay) "하루 종일" else "${clock(e.start)} – ${clock(e.end)}"
        manager.notify(e.id.hashCode(), Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_bell).setContentTitle(e.name)
            .setContentText("${e.day.monthValue}월 ${e.day.dayOfMonth}일 $time").setContentIntent(open).setAutoCancel(true)
            .setWhen(Instant.now().toEpochMilli()).build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        thread {
            try { Reminders.fire(context); Reminders.schedule(context) } finally { pending.finish() }
        }
    }
}
