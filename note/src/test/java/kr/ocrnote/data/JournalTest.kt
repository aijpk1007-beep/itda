package kr.ocrnote.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 동기화 준비: 쪽 안에서 무엇이 바뀌어도 그 쪽으로 적히고, 지운 것은 지웠다고 남는다 */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [26, 34])
class JournalTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private fun line(layer: String, id: String) = Stroke(id, layer, 0, InkTool.PEN, 1, 2f, InkPoints(listOf(InkPoint(1f, 1f), InkPoint(5f, 5f))), 1)
    @Test fun `획 하나는 그 쪽만 바꾸고 쪽을 지우면 지운 것으로 남는다`() {
        val db = Room.databaseBuilder(context, NoteDatabase::class.java, "journal").addCallback(Journal.notes).allowMainThreadQueries().build()
        try {
            val store = NoteStore(db, context.filesDir); val a = Page("a", "n", 0, Paper.GRID); val b = Page("b", "n", 1, Paper.GRID); val la = Layer("la", "a"); val lb = Layer("lb", "b")
            val doc = Document(Note("n", "공부", 1, 1), listOf(Sheet(a, listOf(la)), Sheet(b, listOf(lb)))); store.save(doc)
            assertEquals(setOf("note" to "n", "page" to "a", "page" to "b"), db.changes().map { it.kind to it.id }.toSet())
            fun since(f: () -> Unit): Set<Pair<String, Boolean>> { Thread.sleep(5); val t = db.changes().last().at; f(); return db.changes(t).filter { it.kind == "page" }.map { it.id to it.gone }.toSet() }
            val next = doc.copy(sheets = listOf(doc.sheets[0], doc.sheets[1].copy(strokes = listOf(line("lb", "s1")))))
            assertEquals(setOf("b" to false), since { store.save(next, previous = doc) })
            assertEquals(setOf("b" to false), since { db.notes().deleteStroke("s1") })
            assertEquals(setOf("a" to false), since { db.notes().insertHighlights(listOf(Highlight("h", "a", MarkStyle.FILL, 0, "0,0,1,1"))) })
            // 쪽을 지우면 함께 지워지는 층과 획 때문에 되살아나지 않는다
            db.notes().insertStrokes(listOf(line("la", "s2")))
            assertTrue("a" to true in since { store.save(next.copy(sheets = next.sheets.drop(1))) }); assertEquals(false, db.changes().single { it.id == "b" }.gone)
            Thread.sleep(5); val t = db.changes().last().at; db.notes().delete("n"); assertEquals(setOf("n" to true, "b" to true), db.changes(t).map { it.id to it.gone }.toSet())
        } finally { db.close() }
    }
    /** 한 쪽에 획이 아주 많아도 저장이 눈에 띄게 느려지지 않는다 */
    @Test @Config(sdk = [34]) fun `획 오천 개를 적는 데 걸리는 시간`() {
        fun time(on: Boolean): Long {
            val db = Room.databaseBuilder(context, NoteDatabase::class.java, "speed$on").apply { if (on) addCallback(Journal.notes) }.allowMainThreadQueries().build()
            try { val store = NoteStore(db, context.filesDir); store.save(Document(Note("n", "공부", 1, 1), listOf(Sheet(Page("a", "n", 0, Paper.GRID), listOf(Layer("la", "a")))))); val l = List(5000) { line("la", "s$it") }; val t = System.nanoTime(); db.notes().insertStrokes(l); return (System.nanoTime() - t) / 1_000_000 } finally { db.close() }
        }
        time(false); val a = time(false); val b = time(true); println("journal $a ms -> $b ms"); assertTrue("$a -> $b", b < a + 400)
    }
}
