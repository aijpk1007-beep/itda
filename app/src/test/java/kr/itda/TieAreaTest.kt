package kr.itda

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.itda.core.Tie
import kr.itda.data.Store
import kr.itda.data.row
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TieAreaTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @Test fun `셋째 판의 이음이 남고 부분 이음이 저장된다`() {
        val name = "three.db"; app.deleteDatabase(name)
        val schema = org.json.JSONObject(java.io.File("schemas/kr.itda.data.Store/3.json").readText()).getJSONObject("database")
        val old = Tie("t", "book", "p3", 2, "전기 기초", true, 5, null, LocalDate.of(2026, 12, 25))
        app.openOrCreateDatabase(name, 0, null).use { db ->
            schema.getJSONArray("entities").let { all -> repeat(all.length()) { n ->
                val t = all.getJSONObject(n); fun sql(x: String) = db.execSQL(x.replace("\${TABLE_NAME}", t.getString("tableName")))
                sql(t.getString("createSql")); t.optJSONArray("indices")?.let { l -> repeat(l.length()) { sql(l.getJSONObject(it).getString("createSql")) } }
                if (t.getJSONArray("fields").toString().contains("\"noteId\"")) db.insertOrThrow(t.getString("tableName"), null, android.content.ContentValues().apply {
                    val r = old.row(); put("id", r.id); put("noteId", r.noteId); put("pageId", r.pageId); put("page", r.page); put("name", r.name); put("textbook", true)
                    put(t.getJSONArray("fields").let { f -> List(f.length()) { f.getJSONObject(it).getString("columnName") } }.first { it.contains("order", true) }.let { "`$it`" }, 5); put("day", r.day)
                })
            } }
            schema.getJSONArray("setupQueries").let { l -> repeat(l.length()) { db.execSQL(l.getString(it)) } }
            db.version = 3
        }
        val part = old.copy(id = "u", area = "1,2,3,4")
        repeat(2) { round ->
            Room.databaseBuilder(app, Store::class.java, name).allowMainThreadQueries().build().run {
                val board = kr.itda.core.Board("e", mapOf("t" to kr.itda.core.Spot(1f, 2f, 230f)), listOf("t" to "flow"))
                if (round == 0) runBlocking { events().change(emptyList(), emptyList(), boards = listOf(board.row())) } else { assertEquals(listOf(board), runBlocking { events().boards().first() }.map { it.board() }); runBlocking { events().sweepBoards() }; assertTrue(runBlocking { events().boards().first() }.isEmpty()) }
                if (round == 0) { assertEquals(listOf(old), runBlocking { events().ties().first() }.map { it.tie() }); runBlocking { events().change(emptyList(), emptyList(), ties = listOf(part.row())) } }
                else assertEquals(setOf(old, part), runBlocking { events().ties().first() }.map { it.tie() }.toSet())
                close()
            }
        }
        assertFalse(old.same(part))
    }
}
