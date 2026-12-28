package kr.ocrnote.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kr.ocrnote.core.note.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 두 기기를 흉내 낸다. 가운데의 드라이브는 줄을 글로 바꿔 쌓아 둔 목록이다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LedgerTest {
    private val cloud = ArrayList<Pair<String, List<String>>>()
    private val all = ArrayList<Machine>()
    private inner class Machine(val name: String) {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NoteDatabase::class.java).addCallback(Journal.notes).allowMainThreadQueries().build().also { all += this }
        val store = NoteStore(db, java.io.File(ApplicationProvider.getApplicationContext<android.content.Context>().filesDir, name))
        val ledger = Ledger.notes(db); var seen = 0; var on = false
        fun push() { ledger.scan(name, !on, if (cloud.isEmpty()) 1000 else 1); on = true
            val sent = ledger.outgoing().flatten().mapNotNull { (t, i) -> ledger.line(t, i) }.toList(); if (sent.isEmpty()) return
            cloud += name to sent.map { it.json().toString() }; ledger.sent(sent.map { Triple(it.table, it.id, it.trace.text) }) }
        fun pull(): Landed { val out = Landed(); while (seen < cloud.size) { val (who, l) = cloud[seen++]; if (who != name) out += ledger.take(name, 1) { l.asSequence().map { Line.read(JSONObject(it)) } } }; on = true; return out }
        fun sync() = pull().also { push() }
        fun load(id: String = "n") = runBlocking { store.load(id) }
        fun save(d: Document) = runBlocking { store.save(d) }
        fun edit(id: String = "n", f: (Sheet) -> Sheet) { val d = load(id)!!; save(d.copy(sheets = listOf(f(d.sheets[0])) + d.sheets.drop(1))); Thread.sleep(3) }
        fun rename(t: String) { val d = load()!!; save(d.copy(note = d.note.copy(title = t))); Thread.sleep(3) }
    }
    @After fun close() { all.forEach { it.db.close() } }

    private fun ink(id: String, layer: String, z: Int = 0) = Stroke(id = id, layerId = layer, z = z, tool = InkTool.PEN, color = -1, width = 2f, points = InkPoints(listOf(InkPoint(1f, 2f, .4f), InkPoint(9f, 8.5f, .7f, 5)), nib = Nib.BALL))
    private fun book(id: String = "n", pages: Int = 2) = Document(Note(id = id, title = "노트", updatedAt = 1, createdAt = 1), List(pages) { i -> val l = Layer(id = "$id-l$i", pageId = "$id-p$i", position = 0, name = "기본"); Sheet(Page(id = "$id-p$i", noteId = id, position = i, paper = Paper.LINED), listOf(l), emptyList(), listOf(ink("$id-s$i", l.id))) })
    private fun pair(): Pair<Machine, Machine> { val a = Machine("a"); val b = Machine("b"); a.save(book()); a.sync(); b.sync(); return a to b }
    private fun settle(a: Machine, b: Machine) { repeat(3) { a.sync(); b.sync() }; same(a, b); assertEquals(0, a.ledger.pending + b.ledger.pending); val n = cloud.size; a.sync(); b.sync(); assertEquals("더 보낼 것이 없다", n, cloud.size) }
    /** 두 기기의 모든 표가 같다 */
    private fun dump(m: Machine) = Ledger.noteTables.associate { t -> t.name to m.db.openHelper.readableDatabase.query("SELECT * FROM `${t.name}`").use { c -> buildList { while (c.moveToNext()) add(Ledger.mark(c.row())) }.sorted() } }
    private fun same(a: Machine, b: Machine) = assertEquals(dump(a), dump(b))

    @Test fun `한 기기의 노트가 다른 기기에 그대로 놓인다`() { val (a, b) = pair(); settle(a, b); val d = b.load()!!; assertEquals("노트", d.note.title); assertEquals(a.load()!!.sheets.map { it.strokes }, d.sheets.map { it.strokes }) }

    @Test fun `같은 쪽에 따로 쓴 글씨가 모두 남는다`() { val (a, b) = pair()
        a.edit { it.copy(strokes = it.strokes + ink("from-a", it.activeId, 1)) }; b.edit { it.copy(strokes = it.strokes + ink("from-b", it.activeId, 1)) }
        settle(a, b); assertEquals(setOf("n-s0", "from-a", "from-b"), a.load()!!.sheets[0].strokes.map { it.id }.toSet()) }

    @Test fun `지운 획은 다른 기기에서도 지워지고 되살아나지 않는다`() { val (a, b) = pair()
        a.edit { it.copy(strokes = emptyList()) }; b.edit { it.copy(strokes = it.strokes + ink("new", it.activeId, 1)) }
        settle(a, b); assertEquals(listOf("new"), b.load()!!.sheets[0].strokes.map { it.id }) }

    @Test fun `다른 칸을 고치면 둘 다 남고 같은 칸이면 나중 것이 남고 버린 글을 보여 준다`() { val (a, b) = pair()
        a.rename("가 제목"); b.rename("나 제목"); settle(a, b); assertEquals("나 제목", a.load()!!.note.title)
        val c = b.ledger.clashes().single(); assertEquals("가 제목", c.row.getString("title"))
        assertTrue(b.ledger.swap(c)); settle(a, b); assertEquals("가 제목", a.load()!!.note.title) }

    @Test fun `먼저 고친 것을 나중에 올려도 버린 글이 남는다`() { val (a, b) = pair()
        a.rename("가 제목"); b.rename("나 제목"); b.push(); a.sync(); b.sync(); settle(a, b); assertEquals("나 제목", a.load()!!.note.title); assertEquals("가 제목", a.ledger.clashes().single().row.getString("title")) }

    @Test fun `지운 노트에 다른 기기가 쓴 것이 있으면 지우지 않는다`() { val (a, b) = pair()
        a.db.openHelper.writableDatabase.execSQL("DELETE FROM Note WHERE id = 'n'"); Thread.sleep(3); b.edit { it.copy(strokes = it.strokes + ink("late", it.activeId, 1)) }
        settle(a, b); assertTrue(a.load()!!.sheets[0].strokes.any { it.id == "late" }) }

    @Test fun `노트를 지우면 다른 기기에서도 사라진다`() { val (a, b) = pair(); a.db.openHelper.writableDatabase.execSQL("DELETE FROM Note WHERE id = 'n'"); settle(a, b); assertNull(b.load()) }

    @Test fun `양쪽에서 쪽을 더해도 차례가 이어진다`() { val (a, b) = pair()
        fun add(m: Machine, id: String) { val d = m.load()!!; val l = Layer(id = "l$id", pageId = id, position = 0, name = "기본"); m.save(d.copy(sheets = d.sheets + Sheet(Page(id = id, noteId = "n", position = 2, paper = Paper.LINED), listOf(l), emptyList(), listOf(ink("s$id", l.id))))); Thread.sleep(3) }
        add(a, "pa"); add(b, "pb"); settle(a, b); assertEquals(listOf(0, 1, 2, 3), a.load()!!.sheets.map { it.page.position }); assertEquals(setOf("n-p0", "n-p1", "pa", "pb"), b.load()!!.sheets.map { it.page.id }.toSet()) }

    @Test fun `둘 다 자료가 있던 기기를 이으면 모두 합쳐진다`() { val a = Machine("a"); val b = Machine("b"); a.save(book("x")); b.save(book("y")); settle(a, b); assertNotNull(a.load("y")); assertNotNull(b.load("x")) }

    @Test fun `어느 차례로 몇 번을 받아도 같다`() { val a = Machine("a"); val b = Machine("b"); val c = Machine("c"); a.save(book()); a.sync(); b.sync(); c.sync()
        a.edit { it.copy(strokes = it.strokes + ink("1", it.activeId, 1)) }; b.rename("나"); c.edit { it.copy(strokes = emptyList()) }; a.push(); b.push(); c.push()
        repeat(4) { listOf(c, a, b).forEach { it.sync() } }; same(a, b); same(b, c); val n = cloud.size
        val d = Machine("d"); val lines = cloud.toList().asReversed(); for ((_, l) in lines + lines) d.ledger.take("d", 1) { l.asSequence().map { Line.read(JSONObject(it)) } }
        same(a, d); d.on = true; d.push(); assertEquals(n, cloud.size) }
}
