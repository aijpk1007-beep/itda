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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import androidx.lifecycle.viewModelScope
import kr.itda.core.Event
import kr.itda.core.Reminder
import kr.itda.core.Show
import kr.ocrnote.data.Change
import kr.ocrnote.data.Journal
import kr.ocrnote.data.changes
import kr.itda.data.Reminders
import kr.itda.data.Store
import kr.itda.data.pictures
import kr.itda.data.shelf
import kr.itda.data.shelved
import kr.itda.data.text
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
import kr.itda.core.*
import kr.itda.data.Quick
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @After fun close() { Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) }
        // 앱을 여는 시험이 앞 시험의 앱(과 그 설정)을 물려받지 않게 한다
        androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").run { isAccessible = true; set(null, null) } }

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

    @Test fun `바뀐 때와 지운 것을 스스로 적어 둔다`() {
        val name = "journal.db"; app.deleteDatabase(name); val e = Sample.events.first().row(); val m = kr.itda.core.Memo("m1", "전화하기", java.time.LocalDate.of(2026, 12, 28), 1).row(); val t0 = System.currentTimeMillis()
        // 적기 전부터 쓰던 자료는 그대로 열리고, 그 뒤에 바뀐 것만 적힌다
        Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run { runBlocking { events().change(listOf(e, e.copy(id = "old")), emptyList()) }; close() }
        fun open() = Room.databaseBuilder(app, Store::class.java, name).addCallback(Journal.calendar).allowMainThreadQueries().build()
        open().run {
            assertEquals(emptyList<Change>(), changes())
            runBlocking { events().change(listOf(e.copy(name = "바뀜")), listOf("old"), memos = listOf(m)) }
            assertEquals(setOf(Triple("event", e.id, false), Triple("event", "old", true), Triple("memo", "m1", false)), changes().map { Triple(it.kind, it.id, it.gone) }.toSet()); assertTrue(changes().all { it.at in t0..System.currentTimeMillis() })
            close()
        }
        // 지운 것을 되살리면 지운 표시가 없어진다. 한 항목은 한 줄이다
        open().run { Thread.sleep(5); val last = changes().last().at; runBlocking { events().change(listOf(e.copy(id = "old")), emptyList(), memosGone = listOf("m1")) }; assertEquals(setOf("old" to false, "m1" to true), changes(last).map { it.id to it.gone }.toSet()); assertEquals(3, changes().size); close() }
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
        val v = ViewPrefs(Show.DUTY, 1, true, mondayFirst = true, plans = listOf(threeTwo(LocalDate.of(2026, 12, 22)), WorkPlan(LocalDate.of(2027, 1, 1), WorkForm.FOUR_TWO, "B")), threeDays = false,
            turn = DutyTurn(LocalDate.of(2026, 12, 23), 3, alarm = 60), official = true, cuts = mapOf("보올" to "보고서 올리기"), hideTitles = true, later = Later.HALF, order = listOf(1, 0, 4, 2, 3))
        v.save(app); assertEquals(v, ViewPrefs.load(app))
        v.copy(plans = emptyList(), turn = null).save(app); assertEquals(emptyList<WorkPlan>(), ViewPrefs.load(app).plans); assertNull(ViewPrefs.load(app).turn)
        for (x in listOf(null, "", "0,1,2", "0,0,1,2,3", "4,3,2,1,9", "a,b")) assertEquals(ViewPrefs.TABS, ViewPrefs.order(x))
    }
    @Test fun `예전 판에서 고른 오늘 근무가 3조 2교대로 넘어온다`() {
        app.getSharedPreferences("view", 0).edit().clear().putLong("duty", LocalDate.of(2026, 12, 22).toEpochDay()).commit()
        val b = WorkBook(ViewPrefs.load(app).plans)
        assertEquals(listOf("주간", "야간", "비번", "주간"), (22..25).map { b.base(LocalDate.of(2026, 12, it))!!.label }); assertEquals("비번", b.base(LocalDate.of(2020, 1, 1).let { d -> generateSequence(d) { it.plusDays(1) }.first { x -> b.base(x)!!.tone == Tone.OFF } })!!.label)
        app.getSharedPreferences("view", 0).edit().clear().commit()
    }

    @Test fun `다섯째 판에서 넘어와도 일정과 이음이 남고 할 일과 기록이 저장된다`() {
        val name = "five.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/5.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n ->
                val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } }
            } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO memo VALUES('m','펌프 소리',20000,1,NULL,20001)"); db.execSQL("INSERT INTO board VALUES('e','','')"); db.version = 5
        }
        val d = LocalDate.of(2026, 12, 24)
        val t = Todo("t", "점검표", d, 840, LocalDateTime.of(2026, 12, 24, 14, 3, 5), null, LocalDateTime.of(2026, 12, 24, 15, 0), true, TodoRepeat.DUTY, 7, "r:start")
        val r = WorkRecord("r", RecordKind.SWAP, d, d.plusDays(1), "교환", kr.itda.core.Shift.NIGHT, d.plusDays(3), 600, 700, 30, "적음")
        Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
            runBlocking { events().change(emptyList(), emptyList(), todos = listOf(t.row(), t.copy(id = "u").row()), records = listOf(r.row())); events().change(emptyList(), emptyList(), todosGone = listOf("u")) }
            assertEquals("펌프 소리", runBlocking { events().memos().first() }.single().text); assertEquals("e", runBlocking { events().boards().first() }.single().eventId)
            assertEquals(listOf(t), runBlocking { events().todos().first() }.map { it.todo() }); assertEquals(listOf(r), events().recordList().map { it.record() }); close()
        }
    }

    @Test fun `아홉째 판의 명소는 묻지 않기가 꺼진 채로 남는다`() {
        val name = "nine.db"; app.deleteDatabase(name); val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/9.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n -> val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } } } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, near, made) VALUES('lct',1,20000,0,1,0,5)"); db.version = 9 }
        Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run { assertEquals(listOf(kr.itda.data.SightRow("lct", true, 20000, asked = true, made = 5)), runBlocking { events().sights().first() }); close() }
    }

    /** 0.1.78까지 적은 것에 링크 자리만 더한다 */
    @Test fun `열셋째 판에 링크 자리가 생긴다`() {
        val name = "thirteen.db"; app.deleteDatabase(name); val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/13.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n -> val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } } } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, near, made, quiet) VALUES('gwangan',1,20005,0,0,0,0,0)"); db.version = 13 }
        val l = kr.itda.core.Link("a", "시외버스 노선조회", "https://bus.example.com/route", "교통", true, 5)
        repeat(2) { n -> Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run { runBlocking {
            assertEquals("gwangan", events().sights().first().single().id); assertEquals(if (n == 0) emptyList() else listOf(l), events().urls().first().map { it.link() }); if (n == 0) events().change(emptyList(), emptyList(), urls = listOf(l.row())) }; close() } }
    }

    /** 0.1.73까지 적은 것: 가본 곳, 다녀온 날들, 가고 싶은 곳, 묻지 않는 곳, 내 명소와 그림, 여행 */
    @Test fun `열두째 판의 풍경첩과 여행이 그대로 남는다`() {
        val name = "twelve.db"; app.deleteDatabase(name); val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/12.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n -> val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } } } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, near, made, quiet, days, face) VALUES('haeundae',1,20000,0,1,0,0,0,'20000:3:500:620,20100:12:600:700','haeundae_2')")
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, near, made, quiet) VALUES('gwangan',1,20005,0,0,0,0,0)"); db.execSQL("INSERT INTO sight (id, been, want, asked, near, made, quiet) VALUES('jagalchi',0,1,0,0,0,0)"); db.execSQL("INSERT INTO sight (id, been, want, asked, near, made, quiet) VALUES('lct',0,0,0,0,0,1)")
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, name, area, lat, lon, near, file, line, made, quiet, pics, dark, round, face) VALUES('own',1,20007,0,0,'산책길','부산 북구',35.2,129.0,1,'a.jpg',0.6,9,0,'b.jpg|0.5|bn.jpg','an.jpg',0.3,'b.jpg')")
            db.execSQL("INSERT INTO trip (id, name, day, lastDay, cover, made, region) VALUES('t','제주 여행',20000,20002,'j_seongsan',7,'제주')"); db.version = 12 }
        fun row(x: String) = kr.itda.data.SightRow(x)
        val want = listOf(row("haeundae").copy(been = true, day = 20000, asked = true, days = "20000:3:500:620,20100:12:600:700", face = "haeundae_2"), row("gwangan").copy(been = true, day = 20005), row("jagalchi").copy(want = true), row("lct").copy(quiet = true),
            row("own").copy(been = true, day = 20007, name = "산책길", area = "부산 북구", lat = 35.2, lon = 129.0, near = true, file = "a.jpg", line = .6, made = 9, pics = "b.jpg|0.5|bn.jpg", dark = "an.jpg", round = .3, face = "b.jpg"))
        val more = want[0].copy(kept = true, memo = "아침이 좋다", hid = "haeundae_3", pics = listOf(kr.itda.data.Shelf("c.jpg", .5, from = "haeundae")).text())
        repeat(2) { n -> Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
            val got = runBlocking { events().sights().first() }; assertEquals((if (n == 0) want else listOf(more) + want.drop(1)).toSet(), got.toSet()); assertEquals(listOf(kr.itda.core.Trip("t", "제주 여행", 20000, 20002, "j_seongsan", 7, "제주")), runBlocking { events().trips().first() }.map { it.trip() })
            assertEquals(listOf("a.jpg", "an.jpg", "b.jpg", "bn.jpg"), got.first { it.id == "own" }.pictures()); if (n == 0) runBlocking { events().changeSights(listOf(more), emptyList()) } else assertEquals(kr.itda.data.Shelf("c.jpg", .5, from = "haeundae"), got.first { it.id == "haeundae" }.shelf.single()); close() } }
    }

    @Test fun `열한째 판의 명소가 남고 대표 그림과 여러 그림이 저장된다`() {
        val name = "eleven.db"; app.deleteDatabase(name); val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/11.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n -> val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } } } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, near, made, quiet) VALUES('lct',1,20000,0,1,0,5,1)"); db.version = 11 }
        val x = kr.itda.data.SightRow("lct", true, 20000, asked = true, made = 5, quiet = true); val y = with(kr.itda.data.SightRow("own", name = "산책길", face = "b.jpg", round = .3)) { this.shelved(listOf(kr.itda.data.Shelf("a.jpg", .6, "an.jpg"), kr.itda.data.Shelf("b.jpg"))) }
        Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run { assertEquals(listOf(x), runBlocking { events().sights().first() }); runBlocking { events().changeSights(listOf(y), emptyList()) }; val got = runBlocking { events().sights().first() }.first { it.id == "own" }; assertEquals(y, got); assertEquals(listOf("a.jpg", "an.jpg", "b.jpg"), got.pictures()); assertEquals(2, got.shelf.size); close() }
    }

    @Test fun `열째 판의 명소가 남고 다녀온 날들과 여행이 저장된다`() {
        val name = "ten.db"; app.deleteDatabase(name); val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/10.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n -> val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } } } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO sight (id, been, day, want, asked, near, made, quiet) VALUES('lct',1,20000,0,1,0,5,1)"); db.version = 10 }
        val t = kr.itda.core.Trip("t", "제주 여행", 20000, 20002, "j_seongsan", 7); val x = kr.itda.data.SightRow("lct", true, 20000, asked = true, made = 5, quiet = true)
        Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run { assertEquals(listOf(x), runBlocking { events().sights().first() }); runBlocking { events().changeSights(listOf(x.copy(days = "20000:3:5:9")), emptyList()); events().changeTrips(listOf(t.row(), t.copy(id = "u").row()), emptyList()); events().changeTrips(emptyList(), listOf("u")) }
            assertEquals("20000:3:5:9", runBlocking { events().sights().first() }.single().days); assertEquals(listOf(t), runBlocking { events().trips().first() }.map { it.trip() }); close() }
    }

    @Test fun `여덟째 판에서 넘어와도 자료가 남고 풍경첩이 저장된다`() {
        val name = "eight.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/8.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n ->
                val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } }
            } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO board VALUES('e','','')"); db.version = 8
        }
        val x = kr.itda.data.SightRow("gwangan", been = true, day = 20000, quiet = true)
        repeat(2) { n -> Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
            assertEquals("e", runBlocking { events().boards().first() }.single().eventId)
            if (n == 0) runBlocking { events().changeSights(listOf(x, x.copy(id = "gone")), emptyList()); events().changeSights(emptyList(), listOf("gone")) }
            assertEquals(listOf(x), runBlocking { events().sights().first() }); close()
        } }
    }

    @Test fun `일곱째 판에서 넘어와도 자료가 남고 이음이 저장된다`() {
        val name = "seven.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/7.json").readText()).getJSONObject("database")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n ->
                val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } }
            } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.execSQL("INSERT INTO board VALUES('e','','')"); db.version = 7
        }
        val x = kr.itda.core.Ieum("i", "점검 준비", made = 3).with(kr.itda.core.Thing.of(kr.itda.core.ThingKind.EVENT, "e")).pan(0) { it.copy(spots = mapOf("event:e" to kr.itda.core.Pt(1f, 2f))) }
        repeat(2) { n -> Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
            assertEquals("e", runBlocking { events().boards().first() }.single().eventId)
            if (n == 0) runBlocking { events().changeIeums(listOf(x.row(), x.copy(id = "gone").row()), emptyList()); events().changeIeums(emptyList(), listOf("gone")) }
            assertEquals(listOf(x), runBlocking { events().ieums().first() }.map { it.ieum() }); close()
        } }
    }

    @Test fun `할 일 알림은 완료와 미루기가 되고 출장은 끝을 묻는다`() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val dao = Store.get(app).events(); val at = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(1)
        val day = at.toLocalDate(); val m = at.hour * 60 + at.minute
        val trip = WorkRecord("r", RecordKind.TRIP, day, start = m)
        runBlocking { dao.change(emptyList(), emptyList(), records = listOf(trip.row()), todos = (trip.todos(null) + Todo("a", "약 먹기", day, m, repeat = TodoRepeat.DAILY, order = 3)).map { it.row() }) }
        fun away(f: () -> Unit) = runBlocking(kotlinx.coroutines.Dispatchers.IO) { f() }
        away { Reminders.fire(app) }
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.associateBy { it.extras.getString("android.title") }
        assertEquals(setOf("출장 시작", "약 먹기"), shown.keys); assertEquals(listOf("완료", "5분 뒤", "다른 시간"), shown["약 먹기"]!!.actions.map { "${it.title}" })
        away {
            val q = Quick(app); q.later("a", Later.TEN); assertEquals(Later.TEN, ViewPrefs.load(app).later); assertEquals(q.now.plusMinutes(10), Quick(app).todo("a")!!.again)
            assertEquals("r", Quick(app).finish("r:start")); assertNull(Quick(app).finish("a"))
            val l = dao.todoList("2000-01-01T00:00").map { it.todo() }.filter { it.name == "약 먹기" }; assertEquals(2, l.size); assertEquals(day.plusDays(1), l.single { it.done == null }.day)
            // 되돌리면 다음 차례가 없어지고 반복이 돌아온다
            Quick(app).finish("a"); assertEquals(listOf("a" to TodoRepeat.DAILY), dao.todoList("2000-01-01T00:00").map { it.todo() }.filter { it.name == "약 먹기" }.map { it.id to it.repeat })
        }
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

    @Test fun `공유한 주소는 링크에 담기고 모은 것의 주소는 한 번만 옮겨 온다`() {
        val old = listOf(kr.itda.core.Thing.web("w1", "https://old.example.com/a", "전에 모은 것", "old.example.com"), kr.itda.core.Thing("x", kr.itda.core.ThingKind.TEXT, "예비 부품"))
        runBlocking { Store.get(app).events().changeIeums(listOf(old.fold(kr.itda.core.Ieum(kr.itda.core.Ieum.BOX, "모은 것")) { a, t -> a.with(t) }.row()), emptyList()) }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "시외버스 노선조회").putExtra(Intent.EXTRA_TEXT, "https://bus.example.com/route")).use { sc -> sc.onActivity { a ->
            val m = androidx.lifecycle.ViewModelProvider(a)[CalModel::class.java]; val s = m.state
            fun wait(ok: () -> Boolean) { repeat(200) { if (ok()) return; Thread.sleep(20); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60)) }; assertTrue("${s.urls.map { it.name }} ${s.sheet} ${m.ieum.waiting.map { it.id }}", ok()) }
            wait { s.urls.size == 2 && s.sheet is kr.itda.ui.cal.Sheet.LinkKept }; assertEquals(setOf("전에 모은 것", "시외버스 노선조회"), s.urls.map { it.name }.toSet()); wait { m.ieum.waiting.map { it.id } == listOf("x") }
            assertEquals("시외버스 노선조회", s.url((s.sheet as kr.itda.ui.cal.Sheet.LinkKept).id)!!.name); wait { runBlocking { Store.get(app).events().urls().first() }.size == 2 }
            val box = m.ieum.waiting.size; m.viewModelScope.launch { m.receive("주소 없는 글", null) }; wait { m.ieum.waiting.size == box + 1 }; assertEquals(4, s.tab); assertEquals(2, s.urls.size) } }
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
