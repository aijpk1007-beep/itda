package kr.itda

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.itda.core.Event
import kr.itda.core.Reminder
import kr.itda.core.Show
import kr.itda.data.Reminders
import kr.itda.data.Store
import kr.itda.data.ViewPrefs
import kr.itda.data.row
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @After fun close() { Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) } }

    @Test fun `저장하고 다시 열어도 그대로다`() {
        fun open() = Room.databaseBuilder(app, Store::class.java, "check.db").allowMainThreadQueries().build()
        val all = Sample.events.map { it.copy(reminder = Reminder.HOUR, series = "s") }
        open().run { runBlocking { events().change(all.map { it.row() }, emptyList()) }; close() }
        open().run {
            assertEquals(all.toSet(), runBlocking { events().all().first() }.map { it.event() }.toSet())
            runBlocking { events().change(emptyList(), all.drop(1).map { it.id }) }
            assertEquals(listOf(all[0]), runBlocking { events().all().first() }.map { it.event() }); close()
        }
    }

    @Test fun `앞 판의 일정이 그대로 넘어오고 메모와 flow가 저장된다`() {
        // 앱 첫 판(1)의 표를 그대로 만든다
        val name = "old.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/1.json").readText()).getJSONObject("database")
        val table = schema.getJSONArray("entities").getJSONObject(0)
        app.openOrCreateDatabase(name, 0, null).use { db ->
            db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
            table.optJSONArray("indices")?.let { l -> repeat(l.length()) { db.execSQL(l.getJSONObject(it).getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName"))) } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            val fields = table.getJSONArray("fields").let { l -> List(l.length()) { l.getJSONObject(it) } }
            db.insertOrThrow(table.getString("tableName"), null, android.content.ContentValues().apply {
                fields.forEach { f -> val k = f.getString("columnName"); if (f.optBoolean("notNull")) if (f.getString("affinity") == "INTEGER") put(k, 1) else put(k, when (k) { "color" -> "HOME"; "reminder" -> "HOUR"; else -> "앞 판 $k" }) }
            })
            db.version = 1
        }
        Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
            val old = runBlocking { events().all().first() }.single().event()
            assertEquals("앞 판 name", old.name); assertEquals("", old.note); assertTrue(old.steps.isEmpty())
            runBlocking { events().change(listOf(old.copy(steps = Sample.events.first { it.id == "h" }.steps, note = "적음").row()), emptyList(), Sample.memos.map { it.row() }) }
            assertEquals(Sample.events.first { it.id == "h" }.steps, runBlocking { events().all().first() }.single().event().steps)
            assertEquals(Sample.memos.toSet(), runBlocking { events().memos().first() }.map { it.memo() }.toSet())
            runBlocking { events().change(emptyList(), emptyList(), memosGone = listOf("n1")) }
            assertEquals(Sample.memos.size - 1, runBlocking { events().memos().first() }.size); close()
        }
    }

    @Test fun `둘째 판에서 넘어와도 메모가 남고 이음이 저장된다`() {
        val name = "two.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/2.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n ->
                val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } }
            } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO memo VALUES('m','펌프 소리',20000,1,NULL,20001)"); db.version = 2
        }
        val x = kr.itda.core.Tie("t", "book", "p3", 2, "전기 기초", true, 5, null, LocalDate.of(2026, 12, 25))
        repeat(2) { round ->
            Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
                assertEquals("펌프 소리", runBlocking { events().memos().first() }.single().text)
                if (round == 0) runBlocking { events().change(emptyList(), emptyList(), ties = listOf(x.row(), x.copy(id = "u").row()), tiesGone = emptyList()); events().change(emptyList(), emptyList(), tiesGone = listOf("u")) }
                assertEquals(listOf(x), runBlocking { events().ties().first() }.map { it.tie() }); close()
            }
        }
    }

    @Test fun `보기 설정을 기억한다`() {
        val v = ViewPrefs(Show.DUTY, 1, true, mondayFirst = true, dutyAnchor = LocalDate.of(2026, 12, 22), threeDays = false)
        v.save(app); assertEquals(v, ViewPrefs.load(app))
        v.copy(dutyAnchor = null).save(app); assertNull(ViewPrefs.load(app).dutyAnchor)
    }

    /** 자정 근처에 돌려도 같은 날 안에 있는 시각을 고른다 */
    private fun soon(minutes: Long, id: String): Event {
        val at = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).plusMinutes(minutes + 10)
        val m = at.hour * 60 + at.minute
        return Event(id, "순회 $id", at.toLocalDate(), m, minOf(m + 10, 1440), reminder = Reminder.TEN)
    }

    @Test fun `가장 가까운 알림을 예약하고 때가 되면 한 번만 띄운다`() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val dao = Store.get(app).events()
        runBlocking { dao.change(listOf(soon(-2, "a").row(), soon(30, "b").row(), soon(90, "c").row(), soon(-200, "old").row()), emptyList()) }
        runBlocking(kotlinx.coroutines.Dispatchers.IO) { Reminders.schedule(app); Reminders.fire(app); Reminders.fire(app) }
        val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm()!!
        assertTrue(alarm.triggerAtTime - System.currentTimeMillis() in 28 * 60_000..30 * 60_000)
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(listOf("순회 a"), shown.map { it.extras.getString("android.title") })
    }

    @Test fun `앱을 열고 저장하고 알림으로 그날을 연다`() {
        val day = LocalDate.now().plusDays(3)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("day", day.toEpochDay())).use { sc ->
            sc.onActivity { a ->
                val model = androidx.lifecycle.ViewModelProvider(a)[CalModel::class.java]; val s = model.state
                assertEquals(day, s.day); assertTrue(s.dayOpen)
                s.create(day); s.change { it.copy(name = "저장 확인") }; s.save(); assertNull(s.draft)
                fun wait(ok: () -> Boolean) { repeat(100) { if (ok()) return; Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }; assertTrue(ok()) }
                wait { runBlocking { Store.get(app).events().all().first() }.any { it.name == "저장 확인" } }
                val made = s.events.single(); s.delete(listOf(made))
                wait { runBlocking { Store.get(app).events().all().first() }.isEmpty() }
                assertNotNull(s.notice?.undo); s.notice!!.undo!!()
                wait { runBlocking { Store.get(app).events().all().first() }.singleOrNull()?.event() == made }
            }
        }
    }
}
