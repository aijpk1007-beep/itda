package kr.itda.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.Random
import kotlinx.coroutines.runBlocking
import kr.itda.core.Ieum
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.data.EventRow
import kr.itda.data.MemoRow
import kr.itda.data.TieRow
import kr.itda.data.row
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Document
import kr.ocrnote.data.Element
import kr.ocrnote.data.Ledger
import kr.ocrnote.data.Note
import kr.ocrnote.data.row
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.flow.first
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 기기 두 대가 가운데의 드라이브만 보고 똑같아지는지 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EngineTest {
    private val base = ApplicationProvider.getApplicationContext<Context>(); private val cloud = FakeCloud(); private val all = ArrayList<Machine>()
    private val vault = Vault.make("sample-word", 1000).first
    private fun machine(n: String, heap: Int = 40) = Machine(base, n, cloud, vault, heap = heap).also { all += it }
    @After fun close() = all.forEach { it.close() }

    private fun event(id: String, name: String, note: String = "") = EventRow(id, name, 20000, 20000, 540, 600, false, "home", "NONE", false, null, note, "")
    private fun Machine.events(vararg e: EventRow) = runBlocking { db.events().change(e.toList(), emptyList()); Thread.sleep(3) }
    private fun Machine.event(id: String) = db.openHelper.readableDatabase.query("SELECT * FROM event WHERE id = ?", arrayOf(id)).use { if (it.moveToFirst()) it.row() else null }
    private fun Machine.count(t: String) = db.openHelper.readableDatabase.query("SELECT count(*) FROM $t").use { it.moveToFirst(); it.getInt(0) }
    private fun Machine.ieum(id: String) = db.openHelper.readableDatabase.query("SELECT * FROM ieum WHERE id = ?", arrayOf(id)).use { it.moveToFirst(); it.row().let { r -> Ieum.read(id, r.getString("name"), r.getString("body"), false, null, 0, 0) } }
    private fun Machine.ieum(i: Ieum) = runBlocking { db.events().changeIeums(listOf(i.row()), emptyList()); Thread.sleep(3) }
    private fun dump(m: Machine) = Rows.tables.associate { t -> t.name to m.db.openHelper.readableDatabase.query("SELECT * FROM `${t.name}`").use { c -> buildList { while (c.moveToNext()) add(Ledger.mark(c.row())) }.sorted() } } +
        Ledger.noteTables.associate { t -> "n" + t.name to m.book.openHelper.readableDatabase.query("SELECT * FROM `${t.name}`").use { c -> buildList { while (c.moveToNext()) add(Ledger.mark(c.row())) }.sorted() } }
    private fun settle(vararg m: Machine) = runBlocking { repeat(3) { m.forEach { it.sync() } }; m.forEach { assertEquals(dump(m[0]), dump(it)) }; val n = cloud.items.size; m.forEach { it.sync() }; assertEquals("더 보낼 것이 없다", n, cloud.items.size) }
    private fun picture(m: Machine, id: String, size: Int): ByteArray { val b = ByteArray(size).also(Random(7)::nextBytes); m.put("note-images/$id", b)
        runBlocking { val d = Document(Note(id = "n-$id", title = "그림 노트", updatedAt = 1, createdAt = 1)); val s = d.sheets[0]; m.store.save(d.copy(sheets = listOf(s.copy(elements = listOf(Element(id = "e-$id", layerId = s.activeId, z = 0, type = BlockType.IMAGE, x = 0f, y = 0f, w = 10f, h = 10f, imagePath = "note-images/$id")))))) }; return b }

    @Test fun `일정과 노트와 그림과 설정이 다른 기기에 그대로 놓인다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b")
        a.events(event("x", "회의")); val pic = picture(a, "pic-1", 90_000); a.view.edit().putBoolean("solid", true).putString("bright", "DARK").commit()
        a.sync(); b.sync(); assertEquals("회의", b.event("x")!!.getString("name")); assertArrayEquals(pic, b.file("note-images/pic-1").readBytes()); assertTrue(b.view.getBoolean("solid", false)); assertFalse("밝기는 기기마다 둔다", b.view.contains("bright")); settle(a, b)
    }

    @Test fun `드라이브에 올라간 것에는 내용도 파일 이름도 보이지 않는다`() = runBlocking<Unit> { val a = machine("a"); a.events(event("x", "비밀 회의")); picture(a, "pic-secret", 5000); a.sync()
        assertTrue(cloud.items.size >= 2); for (i in cloud.items) { val s = String(i.body, Charsets.ISO_8859_1) + i.blob.name; for (w in listOf("비밀 회의".toByteArray().toString(Charsets.ISO_8859_1), "pic-secret", "note-images", "event", "기기")) assertFalse(w, w in s) } }

    @Test fun `받기 전에 그림이 먼저 와서 빈 그림이 보이지 않는다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); picture(a, "pic-2", 3000); a.sync(); var there = false; b.after = { there = b.file("note-images/pic-2").exists() }; b.sync(); assertTrue(there) }

    @Test fun `와이파이가 아니면 글은 오가고 파일은 기다린다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); a.events(event("x", "회의")); picture(a, "pic-3", 3000)
        assertEquals(1, a.sync(false).waiting); assertTrue(cloud.list(Kind.FILE).isEmpty()); a.sync(); val r = b.sync(false); assertEquals("회의", b.event("x")!!.getString("name")); assertEquals(1, r.waiting); assertFalse(b.file("note-images/pic-3").exists()); assertEquals(0, b.sync().waiting); assertTrue(b.file("note-images/pic-3").exists()) }

    @Test fun `같은 일정의 다른 칸은 합치고 같은 칸은 나중 것을 두고 남긴다`() { val a = machine("a"); val b = machine("b"); a.events(event("x", "회의")); settle(a, b)
        a.events(event("x", "회의", "자료 챙기기")); b.events(event("x", "주간 회의")); settle(a, b); assertEquals("주간 회의", a.event("x")!!.getString("name")); assertEquals("자료 챙기기", a.event("x")!!.getString("note"))
        a.events(event("x", "가 회의", "자료 챙기기")); b.events(event("x", "나 회의", "자료 챙기기")); settle(a, b); assertEquals("나 회의", a.event("x")!!.getString("name"))
        val c = a.rows.ledger.clashes() + b.rows.ledger.clashes(); assertTrue(c.any { it.row.optString("name") == "가 회의" }) }

    @Test fun `이음판에 따로 놓은 카드가 모두 남는다`() { val a = machine("a"); val b = machine("b"); a.ieum(Ieum("i", "준비", mapOf("t" to Thing("t", ThingKind.TEXT, "처음")))); settle(a, b)
        a.ieum(a.ieum("i").with(Thing("ta", ThingKind.TEXT, "가"))); b.ieum(b.ieum("i").with(Thing("tb", ThingKind.TEXT, "나"))); settle(a, b); assertEquals(setOf("t", "ta", "tb"), a.ieum("i").things.keys) }

    @Test fun `둘 다 쓰던 기기를 합치면 똑같은 일정은 하나만 남는다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b")
        a.events(event("a1", "치과"), event("a2", "회의")); b.events(event("b1", "치과"), event("b2", "운동"), event("b3", "회의")); b.db.events().putMemos(listOf(MemoRow("m", "이어 둔 메모", 20000, 0, "b3", null)))
        var once = false; val e = Engine(cloud, vault, "b", "b", listOf(Side("c", b.rows.ledger) { it() }, Side("n", b.notes) { it() }), b.rows, { b.store.files() }, b.context.filesDir, java.io.File(b.context.cacheDir, "s2"), 1, joined = { if (!once) { once = true; b.rows.dedupe() } })
        a.sync(); e.round(true); a.sync(); assertNull(b.event("b1")); assertNotNull("메모를 이은 것은 두 개여도 둔다", b.event("b3")); assertEquals(4, a.count("event")); assertEquals(dump(a), dump(b)) }

    @Test fun `아무 데서나 끊겨도 이어서 하면 같아진다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); val r = Random(3)
        for (n in 0 until 25) { a.events(event("e${n % 6}", "가 $n")); b.events(event("e${n % 4}", "나 $n", "메모 $n")); if (n % 5 == 0) picture(a, "p$n", 2000)
            for (m in listOf(a, b)) { cloud.cut = r.nextInt(6); try { m.sync(); m.engine.compact() } catch (_: Refused.Later) {}; cloud.cut = Int.MAX_VALUE } }
        settle(a, b); assertTrue(b.file("note-images/p20").exists()) }

    @Test fun `묶음이 많아지면 합치고 새로 들어온 기기도 모두 받는다`() = runBlocking<Unit> { val a = machine("a", 8); val b = machine("b", 8)
        for (n in 0 until 20) { a.events(event("e${n % 5}", "가 $n")); a.sync(); b.sync(); if (n % 7 == 6) a.db.events().change(emptyList(), listOf("e${n % 5}")); a.engine.compact(); b.engine.compact() }
        assertTrue("${cloud.list(Kind.ROWS).size}", cloud.list(Kind.ROWS).size <= 10); val c = machine("c", 8); settle(a, b, c) }

    @Test fun `지운 것은 다른 기기에서도 지워지고 쓰지 않는 그림은 이레 뒤에 드라이브에서 치운다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); a.events(event("x", "회의")); picture(a, "pic-4", 3000); settle(a, b); assertEquals(1, cloud.list(Kind.FILE).size)
        a.db.events().change(emptyList(), listOf("x")); a.book.openHelper.writableDatabase.execSQL("DELETE FROM Note"); settle(a, b); assertNull(b.event("x")); assertEquals(0, b.store.files().size); assertEquals(1, cloud.list(Kind.FILE).size)
        a.now += 8 * 86_400_000L; a.sync(); assertEquals(0, cloud.list(Kind.FILE).size) }

    @Test fun `가본 곳과 내 명소가 그림까지 함께 간다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); fun Machine.sight(id: String) = runBlocking { db.events().sights().first() }.firstOrNull { it.id == id }
        val pic = ByteArray(9000) { it.toByte() }; a.put("sights/abc.jpg", pic); a.db.events().changeSights(listOf(kr.itda.data.SightRow("gwangan", true, 20000, quiet = true), kr.itda.data.SightRow("own", true, name = "산책길", area = "부산 북구", lat = 35.2, lon = 129.0, near = true, file = "abc.jpg", line = .5, made = 3)), emptyList())
        a.sync(); b.sync(); assertEquals(a.sight("own"), b.sight("own")); assertEquals(20000L, b.sight("gwangan")!!.day); assertTrue(b.sight("gwangan")!!.quiet); assertArrayEquals(pic, b.file("sights/abc.jpg").readBytes()); settle(a, b)
        a.db.events().changeSights(listOf(a.sight("gwangan")!!.copy(days = "20000:3:500:620")), emptyList()); a.db.events().changeTrips(listOf(kr.itda.data.TripRow("t", "제주 여행", 20000, 20002, "j_seongsan", 7)), emptyList()); settle(a, b); assertEquals("20000:3:500:620", b.sight("gwangan")!!.days); assertEquals("제주 여행", b.db.events().trips().first().single().name)
        a.put("sights/mine.jpg", pic); a.db.events().changeSights(listOf(a.sight("gwangan")!!.copy(kept = true, hid = "gwangan_2", pics = "mine.jpg|0.5||gwangan")), emptyList()); b.db.events().changeSights(listOf(b.sight("gwangan")!!.copy(memo = "저녁 여덟 시")), emptyList()); settle(a, b)
        for (m in listOf(a, b)) m.sight("gwangan")!!.let { assertTrue(it.kept); assertEquals("저녁 여덟 시", it.memo); assertEquals("gwangan_2", it.hid); assertEquals("20000:3:500:620", it.days) }; assertArrayEquals("앱의 명소에 넣은 그림도 함께 간다", pic, b.file("sights/mine.jpg").readBytes())
        b.db.events().changeSights(emptyList(), listOf("own")); settle(a, b); assertNull(a.sight("own")) }

    @Test fun `링크가 함께 가고 따로 고친 것은 합쳐진다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); fun Machine.link(): kr.itda.core.Link? { return runBlocking { db.events().urls().first() }.singleOrNull()?.link() }; val x = kr.itda.core.Link("l", "시외버스", "https://bus.example.com/route", "", false, 5)
        a.db.events().putUrls(listOf(x.row())); settle(a, b); assertEquals(x, b.link()); a.db.events().putUrls(listOf(x.copy(star = true).row())); b.db.events().putUrls(listOf(x.copy(tag = "교통").row())); settle(a, b)
        for (m in listOf(a, b)) assertEquals(x.copy(star = true, tag = "교통"), m.link()); b.db.events().removeUrls(listOf("l")); settle(a, b); assertNull(a.link()) }

    @Test fun `이은 부분의 그림도 함께 간다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); a.db.events().putTies(listOf(TieRow("t", "n1", "p1", 0, "문서", true, 0, null, 20000, "0.1,0.1,0.5,0.5")))
        val path = a.rows.files().single(); a.put(path, ByteArray(500) { 3 }); a.sync(); b.sync(); assertTrue(path, b.file(path).exists()) }

    @Test fun `휴대폰 달력에서 온 일정은 두 기기가 서로 덮지 않는다`() { val a = machine("a"); val b = machine("b"); a.events(event("cal:1:100", "가 치과")); b.events(event("cal:1:100", "나 운동")); a.rows.own("aaaa"); b.rows.own("bbbb"); settle(a, b); assertEquals(2, a.count("event")) }

    @Test fun `더 새 앱이 보낸 것은 받지 않고 자료를 건드리지 않는다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); a.events(event("x", "회의"))
        Engine(cloud, vault, "a", "a", listOf(Side("c", a.rows.ledger) { it() }, Side("n", a.notes) { it() }), a.rows, { emptySet() }, a.context.filesDir, java.io.File(a.context.cacheDir, "s3"), 1000, versions = 17 to 99).round(true)
        try { b.sync(); fail() } catch (_: Vault.Newer) {}; assertEquals(0, b.count("event")) }

    @Test fun `설정은 나중에 바꾼 것이 남고 이 기기에서 막 바꾼 것을 덮지 않는다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); a.view.edit().putInt("lines", 1).commit(); settle(a, b); a.now += 10; a.view.edit().putInt("lines", 2).commit(); settle(a, b); assertEquals(2, b.view.getInt("lines", 0)); b.now += 20; b.view.edit().putInt("lines", 1).commit(); settle(b, a); assertEquals(1, a.view.getInt("lines", 0)) }

    private fun Machine.pages() = context.getSharedPreferences("pageViews", 0)
    private fun Machine.read(id: String, at: Long, page: String) { pages().edit().putLong("$id.opened", at).putString("$id.page", page).commit() }
    private fun Machine.last() = pages().all.filterKeys { it.endsWith(".opened") }.maxByOrNull { it.value as Long }?.key?.removeSuffix(".opened")
    @Test fun `마지막으로 연 책과 보던 쪽이 두 기기에서 같다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b")
        a.read("x", 100, "x1"); b.read("y", 200, "y1"); settle(a, b); assertEquals("y", a.last()); assertEquals("y", b.last()); assertEquals("x1", b.pages().getString("x.page", null))
        a.now += 100_000; a.read("x", 300, "x5"); settle(a, b); assertEquals("x", b.last()); assertEquals("x5", b.pages().getString("x.page", null))
        // 먼저 연 것을 나중에 보내도 나중에 연 것이 이긴다
        a.now += 100_000; b.now += 300_000; a.read("z", 500, "z1"); a.sync(); b.read("y", 400, "y9"); settle(b, a); assertEquals("z", b.last()); assertEquals("z", a.last()); assertEquals("y9", a.pages().getString("y.page", null))
        assertFalse(a.view.contains(Recent.KEY)) }
    @Test fun `쪽만 넘기면 일 분에 한 번만 보내고 떠날 때는 바로 적는다`() = runBlocking<Unit> { val a = machine("a"); val b = machine("b"); a.read("x", 100, "x1"); settle(a, b); a.now += 100_000; a.read("x", 200, "x2"); a.sync(); val n = cloud.items.size
        a.now += 10_000; a.read("x", 300, "x3"); a.sync(); assertEquals(n, cloud.items.size); a.rows.leaving(); a.sync(); assertTrue(cloud.items.size > n); b.sync(); assertEquals("x3", b.pages().getString("x.page", null)) }
}
