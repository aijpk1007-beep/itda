package kr.itda

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.itda.core.Place
import kr.itda.core.Tie
import kr.itda.data.Store
import kr.itda.data.row
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 한 자료를 여러 곳에 잇기 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class KnotTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(): CalState {
        val s = Sample.state()
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.drawWithBox(notes); BookSample.fill(c.activity, notes)
        c.setContent { ItdaTheme { App(s, notes) { s.now } } }; settle(); return s
    }
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(15000) { c.waitForIdle(); ok() }
    private fun read(s: CalState, page: String = "book-1") { c.runOnIdle { s.tab = 3; notes.reader.open("book", page) }; waitFor { notes.reader.isOpen && !notes.reader.busy }; settle(); settle() }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tap(label: String) { waitFor { c.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }; c.onAllNodesWithContentDescription(label).onLast().performClick(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().let { runCatching { it.performScrollTo() }; it.performClick() }; settle() }
    private fun saved(id: String) = runBlocking(Dispatchers.IO) { notes.store.load(id) }
    private val part = Tie("p", "book", "book-1", 1, "소방설비기사 문서", true, 9, area = "28,120,304,62")

    @Test fun `메모 하나를 여러 곳에 잇고 한 곳에서 고친다`() {
        val s = open(); val t = Target(day = s.today); val far = Target("h")
        c.runOnIdle { s.tie(s.memo("n2")!!, t); s.more(s.memo("n2")!!, far) }; settle()
        assertEquals(1, s.ties(t).size); assertTrue(s.ties(far).any { it.id == "n2" }); assertEquals("펌프 소음 물어보기", s.ties(far).first { it.id == "n2" }.title)
        c.runOnIdle { s.saveMemo("n2", "펌프 소음과 진동") }; assertTrue(s.ties(t).single().title == "펌프 소음과 진동" && s.ties(far).any { it.title == "펌프 소음과 진동" })
        c.runOnIdle { s.sheet = Sheet.MemoEdit("n2") }; settle(); text("이은 곳 2"); shot("k-memo"); c.onNodeWithText("이 메모를 쓰는 곳 2").assertExists()
        // 한 곳에서만 푼다
        c.runOnIdle { s.sheet = null; s.untie(s.ties(far).first { it.id == "n2" }) }; assertTrue(s.ties(far).none { it.id == "n2" }); assertEquals(1, s.ties(t).size); assertTrue(s.links.isEmpty())
        // 지우면 모든 곳에서 없어지고 되돌리면 다 돌아온다
        c.runOnIdle { s.more(s.memo("n2")!!, far); s.dropMemo(s.memo("n2")!!) }; assertTrue(s.ties(t).isEmpty() && s.links.isEmpty())
        c.runOnIdle { s.notice!!.undo!!() }; assertEquals(1, s.ties(t).size); assertTrue(s.ties(far).any { it.id == "n2" })
        // 같은 자리에는 두 번 잇지 않는다
        c.runOnIdle { s.more(s.memo("n2")!!, far) }; assertEquals("이미 이어져 있어요", s.notice!!.text); assertEquals(1, s.links.size)
        // 더 이은 자리를 옮기면 처음 자리는 그대로다
        c.runOnIdle { s.tie(s.ties(far).first { it.id == "n2" }, Target("d")) }; assertTrue(s.ties(Target("d")).any { it.id == "n2" } && s.ties(far).none { it.id == "n2" }); assertEquals(1, s.ties(t).size)
    }

    @Test fun `문서의 한 부분을 다른 노트에 세 단계로 잇고 오간다`() {
        val s = open(); read(s); c.runOnIdle { s.sheet = Sheet.PlaceBook(listOf(part.copy(id = "new"))) }; settle(); shot("k-where")
        text("문서, 노트"); shot("k-shelf"); text("전기 공부"); shot("k-pages"); tap("3쪽 고르기"); shot("k-ok"); assertTrue(s.links.isEmpty())
        // 지나온 칸을 누르면 돌아가 다시 고른다
        text("어디에"); c.onNodeWithText("어디에 이을까요").assertExists(); text("문서, 노트"); text("전기 공부"); tap("3쪽 고르기"); text("잇기")
        val x = s.links.single(); assertEquals(Place("study", saved("study")!!.sheets[2].page.id, 2, "전기 공부", false), x.to); assertNull(x.eventId); assertNull(x.day)
        assertEquals(1, s.places("book", "book-1").size); assertEquals(1, s.places("study", x.to!!.pageId).size); assertTrue(s.places("study", saved("study")!!.sheets[0].page.id).isEmpty())
        // 달력과 오늘에는 나오지 않는다
        assertTrue(s.ties(Target(day = s.today)).isEmpty() && s.booksToday().isEmpty())
        c.runOnIdle { s.tie(x.copy(id = "e2", to = null), Target("d")) }; settle(); shot("k-dot")
        c.runOnIdle { s.sheet = Sheet.Knot(x, null, x.place) }; settle(); shot("k-hub"); c.onNodeWithText("이것을 쓰는 곳 2").assertExists()
        text("전기 공부"); waitFor { s.tab == 2 && notes.editingBook && !notes.busy }; settle(); assertEquals(2, notes.current); shot("k-there")
        text("소방설비기사 문서 2쪽 일부로 돌아가기"); waitFor { s.tab == 3 && !notes.reader.busy }; assertEquals("book", notes.reader.bookId); assertNull(s.returnTo)
        tap("더보기"); text("이 문서의 이음 1개"); shot("k-list"); text("다른 곳과 같이 쓰는 것만"); c.onAllNodesWithContentDescription("2곳에 이음").onLast().performClick(); settle()
        text("이음 모두 풀기"); assertTrue(s.links.isEmpty()); c.runOnIdle { s.notice!!.undo!!() }; assertEquals(2, s.links.size)
    }

    @Test fun `노트 쪽의 고리를 누르면 이은 곳으로 간다`() {
        val s = open(); val page = saved("study")!!.sheets[0].page.id
        c.runOnIdle { s.links = listOf(Tie("a", "study", page, 0, "전기 공부", false, 1, eventId = "h", area = "36,40,200,36"), Tie("b", "study", page, 0, "전기 공부", false, 2, day = s.today, area = "36,40,200,36"), part.copy(to = Place("study", page, 0, "전기 공부", false, "36,240,220,60"))); s.tab = 2; notes.openBook("study", page) }
        waitFor { notes.editingBook && !notes.busy }; settle(); shot("k-note")
        tap("2곳에 이은 부분"); assertEquals("a", (s.sheet as Sheet.Knot).hub.id); shot("k-note-hub")
    }

    @Test fun `스티커메모를 노트로 옮기면 그 자리에 고리가 남는다`() {
        val s = open(); read(s)
        fun marks() = saved("book")!!.sheets[1].marks
        fun TouchInjectionScope.at(x: Int, y: Int) = Offset(x * width / 360f, y * width / 360f)
        c.onNodeWithTag("book-1").performTouchInput { down(at(30, 97)) }; c.mainClock.advanceTimeBy(600); c.waitForIdle()
        c.onNodeWithTag("book-1").performTouchInput { moveTo(at(45, 97)); advanceEventTime(30); moveTo(at(60, 97)); advanceEventTime(30); up() }; settle()
        text("스티커"); c.onNodeWithText("노트로 옮기기").assertDoesNotExist(); c.onNodeWithContentDescription("이 부분에 남길 말").performTextInput("외울 것"); text("저장"); waitFor { marks().any { it.memo == "외울 것" } }; settle()
        c.onNodeWithTag("book-1").performTouchInput { click(at(40, 97)) }; settle(); text("메모 고치기"); shot("k-sticker"); text("노트로 옮기기")
        waitFor { s.links.isNotEmpty() }; val back = s.notice!!.undo!!; settle(); shot("k-settled")
        val x = s.links.single(); assertEquals("book", x.to!!.noteId); assertNotNull(x.to!!.area); assertNotNull(x.area)
        waitFor { marks().none { it.memo == "외울 것" } && saved(x.noteId)!!.sheets.any { it.elements.any { e -> e.text.contains("외울 것") } } }
        assertTrue(saved(x.noteId)!!.sheets.any { it.page.id == x.pageId && it.elements.any { e -> e.text.contains("외울 것") } }); assertTrue(marks().none { it.memo == "외울 것" })
        c.runOnIdle { back() }; waitFor { s.links.isEmpty() && marks().any { it.memo == "외울 것" } }; waitFor { saved(x.noteId)!!.sheets.none { p -> p.elements.any { it.text.contains("외울 것") } } }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KnotStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @Test fun `여섯째 판의 이음이 남고 문서끼리 이은 것이 저장된다`() {
        val name = "six.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/6.json").readText()).getJSONObject("database")
        val old = Tie("t", "book", "p3", 2, "전기 기초", true, 5, null, LocalDate.of(2026, 12, 25), "1,2,3,4")
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n ->
                val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } }
                val names = t.getJSONArray("fields").let { f -> List(f.length()) { f.getJSONObject(it).getString("columnName") } }
                if ("noteId" in names && "textbook" in names) db.insertOrThrow(t.getString("tableName"), null, android.content.ContentValues().apply {
                    val r = old.row(); put("id", r.id); put("noteId", r.noteId); put("pageId", r.pageId); put("page", r.page); put("name", r.name); put("textbook", true); put("`${names.first { it.contains("order", true) }}`", 5); put("day", r.day); put("area", r.area)
                })
            } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.version = 6
        }
        val far = old.copy(id = "u", day = null, to = Place("study", "s2", 1, "전기 공부", false, "5,6,7,8")); val memo = Tie("m", Tie.MEMO + "n1", null, 0, "우유", false, 7, day = LocalDate.of(2026, 12, 26))
        repeat(2) { round ->
            Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
                val now = runBlocking { events().ties().first() }.map { it.tie() }
                if (round == 0) { assertEquals(listOf(old), now); runBlocking { events().change(emptyList(), emptyList(), ties = listOf(far.row(), memo.row())) } } else assertEquals(setOf(old, far, memo), now.toSet())
                close()
            }
        }
        // 이은 곳에서 보면 거꾸로 보인다
        val back = far.flip()!!; assertEquals("study", back.noteId); assertEquals(old.place, back.to); assertEquals(far.copy(order = back.order), back.flip())
    }
}
