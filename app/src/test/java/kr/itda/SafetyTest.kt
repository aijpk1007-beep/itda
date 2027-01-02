package kr.itda

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kr.itda.core.*
import kr.itda.core.Spot
import kr.itda.ui.cal.Target
import kr.itda.data.CalendarBackup
import kr.itda.data.Saver
import kr.itda.data.Store
import kr.itda.data.ViewPrefs
import kr.itda.data.row
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 백업과 저장. 자료를 잃지 않는지 본다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafetyTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val notes = Room.inMemoryDatabaseBuilder(app, NoteDatabase::class.java).allowMainThreadQueries().build()
    private val dao get() = Store.get(app).events()
    private val day = LocalDate.of(2026, 12, 22)
    @After fun close() { notes.close(); Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) } }

    private val events = Sample.events
    private val memos = Sample.memos
    private val tie = Tie("t1", "book", "p", 3, "점검 지침", true, 5, events[0].id, null, "1,2,3,4", Place("other", "q", 1, "공책", false, null))
    private val photo = Tie("t2", Tie.PHOTO + "abc", null, 0, "", false, 6, null, day)
    private val board = Board(events[0].id, mapOf("t1" to Spot(1f, 2f, 3f)), listOf("t1" to "flow"))
    private val todo = Todo("d1", "보고서 \"초안\"\n둘째 줄", day, 540, LocalDateTime.of(2026, 12, 22, 9, 0), 30, null, true, TodoRepeat.NONE, 1, null)
    private val link = kr.itda.core.Link("l", "시외버스 노선조회", "https://bus.example.com/route", "여행", true, 5)
    private val record = WorkRecord("r1", RecordKind.LEAVE, day, day.plusDays(1), "연가", null, null, null, null, 0, "메모")
    private val prefs = ViewPrefs(lines = 3, plans = listOf(threeTwo(day)), cuts = mapOf("ㅈㄱ" to "점검"), pastel = true, linkTags = listOf("교통", "여행"))

    private fun <T> io(f: suspend () -> T): T { var r: Result<T>? = null; Thread { r = runCatching { runBlocking { f() } } }.apply { start(); join() }; return r!!.getOrThrow() }
    private fun fill() { io { dao.change(events.map { it.row() }, emptyList(), memos.map { it.row() }, ties = listOf(tie, photo).map { it.row() }, boards = listOf(board.row()), todos = listOf(todo.row()), records = listOf(record.row()), urls = listOf(link.row())); dao.changeIeums(listOf(ieum.row()), emptyList()); dao.changeSights(sights, emptyList()); dao.changeTrips(listOf(trip), emptyList()) }; own().apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(7)) }; clip().apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(4, 5)) }; prefs.save(app); picture().apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) } }
    private val ieum = Ieum("i", "점검 준비", made = 3).with(Thing.of(ThingKind.EVENT, events[0].id)).with(Thing("clip", ThingKind.CLIP, ratio = 1.5f)).pan(0) { it.copy(spots = mapOf("event:${events[0].id}" to Pt(1f, 2f), "clip" to Pt(300f, 2f))) }
    private fun clip() = File(app.filesDir, "ieum/clip.jpg")
    private val sights = listOf(kr.itda.data.SightRow("gwangan", true, 20000, quiet = true, days = "20000:3:500:620"), kr.itda.data.SightRow("own", want = true, name = "산책길", lat = 35.2, lon = 129.0, file = "own.jpg", line = .5, made = 1))
    private val trip = kr.itda.data.TripRow("t", "제주 여행", 20000, 20002, "j_seongsan", 7)
    private fun own() = File(app.filesDir, "sights/own.jpg")
    private fun picture() = File(app.filesDir, "photos/abc.jpg")
    private fun wipe() { io { dao.change(emptyList(), events.map { it.id }, memosGone = memos.map { it.id }, tiesGone = listOf("t1", "t2"), todosGone = listOf("d1"), recordsGone = listOf("r1")); Store.get(app).clearAllTables() }; ViewPrefs().save(app); picture().delete(); clip().delete(); own().delete() }
    private fun saved() = File(app.cacheDir, "all.ocrnote").also { f -> io { notes.backup(app.filesDir, BackupScope(), f.outputStream(), CalendarBackup(app)) } }
    private fun check() {
        val w = io { dao.whole() }
        assertEquals(events.toSet(), w.events.map { it.event() }.toSet()); assertEquals(memos.toSet(), w.memos.map { it.memo() }.toSet())
        assertEquals(setOf(tie, photo), w.ties.map { it.tie() }.toSet()); assertEquals(listOf(board), w.boards.map { it.board() })
        assertEquals(listOf(link), w.urls.map { it.link() }); assertEquals(listOf(todo), w.todos.map { it.todo() }); assertEquals(listOf(record), w.records.map { it.record() })
        assertArrayEquals(byteArrayOf(1, 2, 3), picture().readBytes()); assertEquals(listOf(ieum), io { dao.ieums().first() }.map { it.ieum() }); assertArrayEquals(byteArrayOf(4, 5), clip().readBytes()); assertEquals(sights, io { dao.sights().first() }); assertEquals(listOf(trip), io { dao.trips().first() }); assertArrayEquals(byteArrayOf(7), own().readBytes())
        ViewPrefs.load(app).let { assertEquals(prefs, it) }
    }

    @Test fun `앱을 지웠다 깔아도 백업으로 모두 되돌아온다`() {
        fill(); val f = saved(); wipe()
        ZipFile(f).use { z -> assertEquals(12, z.preview().version); assertTrue(CalendarBackup(app).describe(z).startsWith("일정 ${events.size}개, 할 일 1개")) }
        val before = CalendarBackup.restored.value
        io { notes.restore(app.filesDir, f, false, CalendarBackup(app)) }; check(); assertEquals(before + 1, CalendarBackup.restored.value)
    }

    @Test fun `이음에 놓인 사진과 조각은 치우지 않는다`() {
        val l = listOf(ieum.with(Thing("photo:abc", ThingKind.PHOTO, "", Tie.PHOTO + "abc"))); fill(); val gone = File(app.filesDir, "ieum/gone.jpg").apply { writeBytes(byteArrayOf(1)) }; listOf(picture(), clip(), gone).forEach { it.setLastModified(1000) }
        kr.itda.ui.cal.sweepPhotos(app, kr.itda.ui.ieum.usedPhotos(l)); kr.itda.ui.ieum.sweepClips(app, l); assertTrue(picture().exists() && clip().exists()); assertFalse(gone.exists())
        kr.itda.ui.cal.sweepPhotos(app, emptySet()); assertFalse(picture().exists())
    }

    @Test fun `더하면 지금 것을 남기고 바꾸면 백업만 남는다`() {
        fill(); val f = saved(); val changed = events[0].copy(name = "지금 이름"); val extra = events[0].copy(id = "new", name = "새 일정")
        io { dao.change(listOf(changed.row(), extra.row()), listOf(events[1].id)) }; ViewPrefs(lines = 1).save(app)
        io { notes.restore(app.filesDir, f, false, CalendarBackup(app)) }
        io { dao.whole() }.events.map { it.event() }.let { l -> assertEquals("지금 이름", l.first { it.id == changed.id }.name); assertTrue(extra in l && events[1] in l); assertEquals(events.size + 1, l.size) }
        assertEquals(1, ViewPrefs.load(app).lines)
        io { notes.restore(app.filesDir, f, true, CalendarBackup(app)) }; check()
    }

    @Test fun `망가진 백업은 아무것도 바꾸지 않는다`() {
        fill(); io { notes.notes().put(Note("keep")) }; val good = saved(); val bad = File(app.cacheDir, "bad.ocrnote")
        // 마지막 일정 줄을 자른 파일
        ZipFile(good).use { z -> ZipOutputStream(bad.outputStream()).use { o -> z.entries().asSequence().forEach { e -> o.part(e.name) { out -> val b = z.getInputStream(e).readBytes(); out.write(if (e.name == "itda/rows.jsonl") b.copyOf(b.size - 9) else b) } } } }
        io { notes.notes().put(Note("later")) }
        assertTrue(runCatching { io { notes.restore(app.filesDir, bad, true, CalendarBackup(app)) } }.isFailure)
        check(); assertNotNull(io { notes.notes().note("later") })
    }

    @Test fun `일정이 없는 예전 백업과 노트 한 권은 일정을 건드리지 않는다`() {
        fill(); io { notes.notes().put(Note("one")) }; val f = File(app.cacheDir, "old.ocrnote")
        io { notes.backup(app.filesDir, BackupScope("one"), f.outputStream()) }
        ZipFile(f).use { assertEquals(9, it.preview().version); assertEquals("", CalendarBackup(app).describe(it)) }
        io { notes.restore(app.filesDir, f, true, CalendarBackup(app)) }; check()
        assertTrue("자동 백업이 찾을 것이 정해져 있다", BackupExtra.installed is CalendarBackup)
    }

    @Test fun `저장하는 동안 바뀐 것은 끝난 뒤에 다시 읽는다`() = runBlocking<Unit> {
        val gate = CompletableDeferred<Unit>(); var shown = ""; var reads = 0
        val s = Saver<String>(this, failed = { fail() }, reload = { reads++; { shown = "새로 읽음" } }) { gate.await() }
        s.save("a"); s.seen { shown = "덮음" }; yield(); assertEquals("", shown); assertTrue(s.busy)
        gate.complete(Unit); repeat(20) { yield() }
        assertEquals("새로 읽음", shown); assertEquals(1, reads); assertFalse(s.busy); s.seen { shown = "바로" }; assertEquals("바로", shown)
    }

    @Test fun `저장에 실패하면 알리고 다음에 순서대로 저장한다`() = runBlocking<Unit> {
        var broken = true; var told = 0; val done = mutableListOf<String>(); var tries = 0
        val s = Saver<String>(this, listOf(1, 1), { told++ }, { {} }) { tries++; if (broken) error("가득 참"); done += it }
        s.save("a"); while (told == 0) kotlinx.coroutines.delay(2); assertEquals(3, tries); assertTrue(s.busy)
        var covered = false; s.seen { covered = true }; assertFalse("저장 못 한 것을 덮지 않는다", covered)
        broken = false; s.save("b"); while (s.busy) kotlinx.coroutines.delay(2)
        assertEquals(listOf("a", "b"), done); assertEquals(1, told)
    }

    @Test fun `메모를 떼면 남고 지우면 없어진다`() {
        val s = Sample.state(); val m = s.memos.first { it.eventId != null }; val t = Target(day = day.plusDays(9)); s.more(m, t)
        assertEquals(2, s.count(Tie.of(m))); s.untieAll(Tie.of(m))
        assertEquals(0, s.count(Tie.of(m))); assertEquals(m.text, s.memo(m.id)!!.text); assertTrue(s.notice!!.text.startsWith("2곳"))
        s.notice!!.undo!!(); assertEquals(2, s.count(Tie.of(m)))
        s.dropMemo(s.memo(m.id)!!); assertNull(s.memo(m.id)); s.notice!!.undo!!(); assertEquals(2, s.count(Tie.of(m)))
    }
}
