package kr.ocrnote.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

/** 폴더 안의 폴더, Viewer만의 폴더, 표 */
object NestMigration : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Folder ADD COLUMN parentId TEXT")
        db.execSQL("ALTER TABLE Folder ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Folder ADD COLUMN viewer INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Note ADD COLUMN shelfId TEXT REFERENCES Folder(id) ON DELETE SET NULL")
        db.execSQL("CREATE INDEX index_Note_shelfId ON Note(shelfId)")
        db.execSQL("ALTER TABLE Element ADD COLUMN grid TEXT")
        db.execSQL("ALTER TABLE Stroke ADD COLUMN cell TEXT")
        db.execSQL("""CREATE TABLE TableForm (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL,
            grid TEXT NOT NULL, createdAt INTEGER NOT NULL)""")
        db.splitShelves()
    }
}

/** 폴더의 즐겨찾기 */
object StarMigration : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE Folder ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
}

/**
 * 0.1.18까지는 Note와 Viewer가 폴더를 함께 썼다. 문서가 든 폴더를 Viewer에도 똑같이 하나 만들어 준다.
 * Note의 폴더와 그 안의 것은 건드리지 않는다. [only]가 있으면 그 노트들만 본다(예전 백업을 더할 때)
 */
internal fun SupportSQLiteDatabase.splitShelves(only: Collection<String>? = null) {
    val books = query("SELECT id, folderId FROM Note WHERE folderId IS NOT NULL AND shelfId IS NULL AND id IN (SELECT noteId FROM Page WHERE pdfId IS NOT NULL)").use {
        buildList { while (it.moveToNext()) add(it.getString(0) to it.getString(1)) }
    }.filter { only == null || it.first in only }
    for ((folder, l) in books.groupBy({ it.second }, { it.first })) {
        val id = UUID.randomUUID().toString()
        execSQL("INSERT INTO Folder (id, name, color, position, createdAt, parentId, pinned, viewer) SELECT ?, name, color, position, createdAt, NULL, 0, 1 FROM Folder WHERE id=?", arrayOf(id, folder))
        for (n in l) execSQL("UPDATE Note SET shelfId=? WHERE id=?", arrayOf(id, n))
    }
}

/** 폴더들의 나무. 부모를 잃은 폴더는 맨 바깥에 두고, 잘못 얽혀 있어도 멈추지 않는다 */
class FolderTree(val all: List<Folder>) {
    private val ids = all.associateBy { it.id }
    private val kids = all.sortedWith(compareBy({ it.position }, { it.createdAt })).groupBy { f -> f.parentId?.takeIf { it in ids && !loops(f) } }
    private fun loops(f: Folder): Boolean { val seen = HashSet<String>(); var x: Folder? = f; while (x != null) { if (!seen.add(x.id)) return true; x = ids[x.parentId] }; return false }
    operator fun get(id: String?) = ids[id]
    operator fun contains(id: String?) = id in ids
    fun of(id: String?): List<Folder> = kids[id].orEmpty()
    /** 바깥부터 이 폴더까지 */
    fun way(id: String?): List<Folder> {
        val l = ArrayDeque<Folder>(); var x = ids[id]
        while (x != null && l.none { it.id == x!!.id }) { l.addFirst(x); x = ids[x.parentId] }
        return l
    }
    fun above(id: String?) = way(id).dropLast(1).lastOrNull()?.id
    fun path(id: String?) = way(id).joinToString(" › ") { it.name }
    /** [id]가 [top] 자신이거나 그 안에 있다 */
    fun within(id: String?, top: String) = way(id).any { it.id == top }
    /** 자신과 그 안의 모든 폴더 */
    fun under(id: String): Set<String> = LinkedHashSet<String>().also { out -> val left = ArrayDeque(listOf(id)); while (left.isNotEmpty()) { val x = left.removeFirst(); if (out.add(x)) of(x).forEach { left.add(it.id) } } }
    fun room(id: String?) = (of(id).maxOfOrNull { it.position } ?: -1) + 1
}

/** 폴더와 노트의 자리를 한꺼번에 바꾸는 일. 지운 폴더에 든 것은 그 바깥 폴더로 나온다 */
data class ShelfPlan(val put: List<Folder> = emptyList(), val place: Map<String, String?> = emptyMap(), val drop: Set<String> = emptySet(), val viewer: Boolean = false)

fun Note.shelf(viewer: Boolean) = if (viewer) shelfId else folderId
fun Note.on(viewer: Boolean, folder: String?) = if (viewer) copy(shelfId = folder) else copy(folderId = folder)

/** 바꾸고, 그대로 되돌리는 일을 돌려준다 */
fun NoteDatabase.shelve(plan: ShelfPlan): ShelfPlan = runInTransaction<ShelfPlan> {
    val dao = notes(); val before = dao.allFolders().associateBy { it.id }
    val put = LinkedHashMap<String, Folder>(); val place = LinkedHashMap<String, String?>()
    fun keep(id: String) { before[id]?.let { put.putIfAbsent(id, it) } }
    fun now(note: String) = dao.note(note)?.shelf(plan.viewer)
    fun set(note: String, to: String?) = if (plan.viewer) dao.shelve(note, to) else dao.place(note, to)
    for (f in plan.put) { keep(f.id); dao.put(f) }
    for ((n, to) in plan.place) { place[n] = now(n); set(n, to) }
    for (id in plan.drop) {
        val f = dao.folder(id) ?: continue; keep(id); val out = f.parentId?.takeIf { it !in plan.drop && dao.folder(it) != null }
        for (k in dao.allFolders()) if (k.parentId == id) { keep(k.id); dao.put(k.copy(parentId = out)) }
        for (n in if (plan.viewer) dao.onShelf(id) else dao.inFolder(id)) { place.putIfAbsent(n, id); set(n, out) }
        dao.dropFolder(id)
    }
    val tree = FolderTree(dao.allFolders())
    // 제 안으로 들어가는 폴더는 없다. 어긋나면 모두 없던 일이 된다
    for (f in plan.put) require(f.parentId == null || f.id !in plan.drop && f.parentId in tree && tree.way(f.parentId).none { it.id == f.id })
    ShelfPlan(put.values.toList(), place, plan.put.mapNotNullTo(LinkedHashSet()) { f -> f.id.takeIf { it !in before && it !in plan.drop } }, plan.viewer)
}
