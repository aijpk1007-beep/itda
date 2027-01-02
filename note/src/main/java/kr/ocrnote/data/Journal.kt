package kr.ocrnote.data

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/** 바뀐 것 하나. [kind]와 [id]가 무엇인지, [at]이 마지막으로 바뀐 때, [gone]이면 지운 것이다 */
data class Change(val kind: String, val id: String, val at: Long, val gone: Boolean)

/**
 * 무엇이 언제 바뀌고 지워졌는지 이 기기 안에 적는다. 동기화를 켰을 때 무엇을 보낼지 여기서 안다. 켜지 않으면 어디로도 보내지 않는다.
 *
 * 저장하는 곳마다 적으면 빠뜨리기 쉬우므로 데이터베이스가 스스로 적게 한다. 한 항목에 한 줄만 두고, 쪽 안의 획과 글과 표시는 그 쪽으로 적는다.
 * 내용이 같은데 다시 저장한 것도 적히므로, 보낼 때는 내용을 견주어 거른다. 적히기 전부터 있던 것은 줄이 없다.
 */
class Journal(private val watches: List<Watch>) : RoomDatabase.Callback() {
    /** [table]이 바뀌면 [kind]의 [id]로 적는다. id의 '@'는 바뀐 줄이다. [home]이 있으면 그 표에 id가 남아 있을 때만 적는다 */
    class Watch(val table: String, val kind: String, val id: String = "@.id", val home: String? = null)

    override fun onOpen(db: SupportSQLiteDatabase) {
        // 옛 앱으로 돌아가도 열리도록 Room이 아는 표에 넣지 않는다
        db.execSQL("CREATE TABLE IF NOT EXISTS journal (kind TEXT NOT NULL, id TEXT NOT NULL, at INTEGER NOT NULL, gone INTEGER NOT NULL, PRIMARY KEY(kind, id)) WITHOUT ROWID")
        db.execSQL("CREATE INDEX IF NOT EXISTS journal_at ON journal(at)")
        for (w in watches) for ((event, row) in listOf("INSERT" to "NEW", "UPDATE" to "NEW", "DELETE" to "OLD")) {
            val id = w.id.replace("@", row); val gone = if (event == "DELETE" && w.home == null) 1 else 0
            val real = if (w.home == null) "x.id IS NOT NULL" else "EXISTS (SELECT 1 FROM ${w.home} h WHERE h.id = x.id)"
            // 바깥 문장의 충돌 규칙이 안쪽까지 미치므로 REPLACE를 쓰지 않고 지운 뒤에 넣는다
            db.execSQL("""CREATE TRIGGER IF NOT EXISTS journal1_${w.table}_${event.lowercase()} AFTER $event ON `${w.table}` BEGIN
                DELETE FROM journal WHERE kind = '${w.kind}' AND id = $id AND EXISTS (SELECT 1 FROM (SELECT $id AS id) x WHERE $real);
                INSERT INTO journal SELECT '${w.kind}', x.id, $NOW, $gone FROM (SELECT $id AS id) x WHERE $real; END""")
        }
    }

    companion object {
        private const val NOW = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"
        private const val LAYER = "(SELECT pageId FROM Layer WHERE id = @.layerId)"
        val notes = Journal(listOf(Watch("Folder", "folder"), Watch("Note", "note"), Watch("Page", "page"),
            Watch("Layer", "page", "@.pageId", "Page"), Watch("Highlight", "page", "@.pageId", "Page"), Watch("Shortcut", "page", "@.pageId", "Page"),
            Watch("Element", "page", LAYER, "Page"), Watch("Stroke", "page", LAYER, "Page"),
            Watch("TableForm", "table"), Watch("Recording", "recording"), Watch("Review", "review"), Watch("Tag", "tag"), Watch("Excerpt", "excerpt"), Watch("ExcerptTag", "excerpt", "@.excerptId", "Excerpt"),
            Watch("StudyBundle", "bundle", "@.bookId"), Watch("Member", "member", "@.bookId || '|' || @.noteId")))
        val calendar = Journal(listOf("event", "memo", "tie", "todo", "ieum", "sight", "trip", "link").map { Watch(it, it) } + Watch("work_record", "record") + Watch("board", "board", "@.eventId"))
    }
}

/** [after] 뒤에 바뀐 것. 먼저 바뀐 것부터 준다 */
fun RoomDatabase.changes(after: Long = 0): List<Change> = openHelper.readableDatabase.query("SELECT kind, id, at, gone FROM journal WHERE at > ? ORDER BY at, kind, id", arrayOf<Any>(after)).use { c ->
    buildList { while (c.moveToNext()) add(Change(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3) == 1)) }
}
