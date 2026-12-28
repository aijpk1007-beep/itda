package kr.ocrnote.ui.note

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 열어 둔 노트에 다른 기기의 것이 들어올 때 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RebaseTest {
    private fun ink(id: String, layer: String, z: Int = 0) = Stroke(id = id, layerId = layer, z = z, tool = InkTool.PEN, color = -1, width = 2f, points = InkPoints(listOf(InkPoint(1f, 2f, .4f), InkPoint(9f, 8.5f, .7f, 5)), nib = Nib.BALL))
    private fun page(id: String, at: Int, vararg s: String) = Layer(id = "l-$id", pageId = id, position = 0, name = "기본").let { l -> Sheet(Page(id = id, noteId = "n", position = at, paper = Paper.LINED), listOf(l), emptyList(), s.mapIndexed { i, x -> ink(x, l.id, i) }, l.id) }
    private fun doc(vararg p: Sheet) = Document(Note(id = "n", title = "노트", updatedAt = 1, createdAt = 1), p.toList())
    private fun Document.edit(i: Int, f: (Sheet) -> Sheet) = copy(sheets = sheets.mapIndexed { k, s -> if (k == i) f(s) else s })
    private fun Sheet.plus(id: String) = copy(strokes = strokes + ink(id, activeId, 9)); private fun Sheet.minus(id: String) = copy(strokes = strokes.filter { it.id != id })
    private fun ids(d: Document, i: Int = 0) = d.sheets[i].strokes.map { it.id }.toSet()

    @Test fun `화면에서 고친 것과 들어온 것이 함께 남는다`() { val b = doc(page("p", 0, "a", "b"), page("q", 1, "c"))
        val now = b.edit(0) { it.plus("mine").minus("a") }; val next = b.edit(0) { it.plus("theirs").minus("b") }.edit(1) { it.plus("d") }; val r = rebase(b, now, next)
        assertEquals(setOf("mine", "theirs"), ids(r)); assertEquals(setOf("c", "d"), ids(r, 1)); assertEquals(next, rebase(b, b, next)); assertEquals(now, rebase(b, now, b)); assertSame(now.sheets[0], rebase(b, now, b).sheets[0]) }

    @Test fun `새 쪽과 지운 쪽과 바뀐 차례와 제목`() { val b = doc(page("p", 0, "a"), page("q", 1), page("r", 2))
        val now = doc(page("p", 0, "a"), page("new", 1, "x"), page("r", 2)); val next = Document(b.note.copy(title = "새 제목"), listOf(page("p", 0, "a"), page("q", 1), page("r", 2), page("s", 3)))
        val r = rebase(b, now, next); assertEquals(listOf("p", "new", "r", "s"), r.sheets.map { it.page.id }); assertEquals(listOf(0, 1, 2, 3), r.sheets.map { it.page.position }); assertEquals("새 제목", r.note.title)
        val turned = b.copy(sheets = listOf(b.sheets[2], b.sheets[0], b.sheets[1])); assertEquals(listOf("r", "p", "q"), rebase(b, turned, b).sheets.map { it.page.id }) }

    private fun until(f: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!f()) { assertTrue("끝나지 않는다", System.currentTimeMillis() < end); shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)); Thread.sleep(5) } }

    @Test fun `열어 둔 노트가 다시 열지 않아도 바뀌고 쓰던 것은 남는다`() { val app = ApplicationProvider.getApplicationContext<Application>()
        fun base() = Room.inMemoryDatabaseBuilder(app, NoteDatabase::class.java).addCallback(Journal.notes).allowMainThreadQueries().build()
        val here = base(); val there = base(); val far = NoteStore(there, java.io.File(app.filesDir, "far")); val farLedger = Ledger.notes(there); val m = NotesModel(app, SavedStateHandle(), here); val sync = NoteSync(m); val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main)
        fun go(f: suspend () -> Unit) { var done = false; var bad: Throwable? = null; scope.launch { try { f() } catch (e: Throwable) { bad = e }; done = true }; until { done }; bad?.let { throw it } }
        fun lines(l: Ledger, me: String): List<Line> { l.scan(me, l.empty, 1000); return l.outgoing().flatten().mapNotNull { (t, i) -> l.line(t, i) }.toList().also { x -> l.sent(x.map { Triple(it.table, it.id, it.trace.text) }) } }
        runBlocking { NoteStore(here, app.filesDir).save(doc(page("p", 0, "a"))) }; val first = lines(sync.ledger, "h"); farLedger.take("f", 1) { first.asSequence() }
        m.open("n"); until { m.document != null }
        runBlocking { val d = far.load("n")!!; far.save(d.edit(0) { it.plus("far") }) }; val back = lines(farLedger, "f")
        m.change(m.document!!.edit(0) { it.plus("near") })
        go { sync.land({}) { sync.ledger.take("h", 1000) { back.asSequence() } } }; assertEquals(setOf("a", "near", "far"), ids(m.document!!))
        go { sync.settle() }; assertEquals(setOf("a", "near", "far"), runBlocking { ids(NoteStore(here, app.filesDir).load("n")!!) })
        val near = lines(sync.ledger, "h"); farLedger.take("f", 1) { near.asSequence() }; there.openHelper.writableDatabase.execSQL("DELETE FROM Note"); val gone = lines(farLedger, "f"); go { sync.land({}) { sync.ledger.take("h", 1000) { gone.asSequence() } } }; assertNull("다른 기기에서 지운 노트는 닫힌다", m.document); here.close(); there.close() }
}
