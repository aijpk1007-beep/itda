package kr.ocrnote.data

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.ocrnote.core.note.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShelvesTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NoteDatabase::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun database() = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).allowMainThreadQueries().build()
    private fun NoteDatabase.shelves(viewer: Boolean) = FolderTree(notes().allFolders().filter { it.viewer == viewer })
    private fun NoteDatabase.where(id: String) = notes().note(id)!!.folderId

    @Test fun `쓰던 폴더와 노트가 그대로 옮겨 온다`() {
        helper.createDatabase("nest", 16).apply {
            execSQL("INSERT INTO Folder VALUES ('w','🧯 업무',-1,0,5),('b','공부',7,1,6),('e','빈 폴더',8,2,7)")
            for ((id, f) in listOf("n1" to "'w'", "n2" to "'b'", "d1" to "'b'", "d2" to "NULL", "n3" to "NULL")) execSQL("INSERT INTO Note(id,title,createdAt,updatedAt,folderId) VALUES ('$id','$id',1,2,$f)")
            execSQL("INSERT INTO Page(id,noteId,position,paper,width,height,pdfId,pdfPage) VALUES ('p1','d1',0,'BLANK',400,600,'x',0),('p2','d2',0,'BLANK',400,600,'x',0)")
            execSQL("INSERT INTO Page(id,noteId,position,paper,width,height) VALUES ('q','n1',0,'GRID',400,600)")
            execSQL("INSERT INTO Layer VALUES ('l','q',0,'필기',1,0)")
            execSQL("INSERT INTO Element(id,layerId,z,type,x,y,w,h,text) VALUES ('t','l',0,'TEXT',0,0,200,60,'글')")
            close()
        }
        helper.runMigrationsAndValidate("nest", 18, true, NestMigration, StarMigration).close()
        val db = Room.databaseBuilder(context, NoteDatabase::class.java, "nest").allowMainThreadQueries().build()
        try {
            val note = db.shelves(false); assertEquals(listOf("🧯 업무", "공부", "빈 폴더"), note.of(null).map { it.name })
            assertEquals(listOf("w", "b", "b", null, null), listOf("n1", "n2", "d1", "d2", "n3").map { db.where(it) })
            val viewer = db.shelves(true); val copy = viewer.of(null).single(); assertEquals("공부" to 7, copy.name to copy.color)
            assertEquals(listOf(null, null, copy.id, null, null), listOf("n1", "n2", "d1", "d2", "n3").map { db.notes().note(it)!!.shelfId })
            assertEquals("글", NoteStore(db, context.filesDir).load("n1")!!.sheets.single().elements.single().text)
        } finally { db.close() }
    }

    @Test fun `깊은 폴더를 옮기고 지우고 되돌린다`() {
        val db = database()
        try {
            var up: String? = null
            for (i in 0..40) { db.notes().put(Folder("f$i", "$i", position = 0, parentId = up)); up = "f$i" }
            db.notes().put(Folder("side", "옆", position = 1)); db.notes().put(Note("a", folderId = "f40")); db.notes().put(Note("b", folderId = "f20", trashed = true)); db.notes().put(Note("c"))
            assertEquals(41, db.shelves(false).way("f40").size); assertEquals("0 › 1 › 2", db.shelves(false).path("f2"))
            fun state() = db.notes().allFolders().toSet() to listOf("a", "b", "c").map { db.where(it) }
            val before = state()
            // 지우면 안의 폴더와 노트가 바깥 폴더로 나온다. 휴지통에 있는 것도 따라간다
            val undo = db.shelve(ShelfPlan(drop = setOf("f20")))
            assertEquals("f19", db.notes().folder("f21")!!.parentId); assertEquals("f19", db.where("b")); assertEquals("f40", db.where("a"))
            db.shelve(undo); assertEquals(before, state())
            // 합치기: 옮기고 지운다
            val merge = db.shelve(ShelfPlan(db.shelves(false).of("f20").map { it.copy(parentId = "side") }, mapOf("b" to "side"), setOf("f20")))
            assertEquals("side", db.where("b")); assertEquals("side", db.notes().folder("f21")!!.parentId); assertNull(db.notes().folder("f20")); db.shelve(merge); assertEquals(before, state())
            // 제 안으로는 못 들어간다. 실패하면 하나도 바뀌지 않는다
            assertTrue(runCatching { db.shelve(ShelfPlan(listOf(db.notes().folder("f3")!!.copy(parentId = "f30")), mapOf("c" to "side"))) }.isFailure); assertEquals(before, state())
            val made = db.shelve(ShelfPlan(listOf(Folder("new", "새", position = 0, parentId = "side"), Folder("in", "안", position = 0, parentId = "new")), mapOf("c" to "in")))
            assertEquals("옆 › 새 › 안", db.shelves(false).path("in")); db.shelve(made); assertEquals(before, state())
        } finally { db.close() }
    }

    @Test fun `얽힌 폴더가 있어도 멈추지 않는다`() {
        val t = FolderTree(listOf(Folder("a", "a", position = 0, parentId = "b"), Folder("b", "b", position = 1, parentId = "a"), Folder("c", "c", position = 2, parentId = "없음")))
        assertEquals(listOf("a", "b", "c"), t.of(null).map { it.id }); assertTrue(t.way("a").size <= 2); assertEquals(setOf("a"), t.under("a"))
    }

    @Test fun `열어 둔 노트를 저장해도 옮긴 폴더가 남는다`() {
        val db = database()
        try {
            val store = NoteStore(db, context.filesDir); val note = Note("n"); val doc = Document(note, listOf(Sheet(Page(noteId = "n", position = 0, paper = Paper.BLANK)))); store.save(doc)
            db.notes().put(Folder("f", "f", position = 0)); db.shelve(ShelfPlan(place = mapOf("n" to "f"))); store.save(doc.copy(note = note.copy(title = "새 이름")), previous = doc)
            assertEquals("f" to "새 이름", db.notes().note("n")!!.let { it.folderId to it.title })
        } finally { db.close() }
    }

    @Test fun `백업에 폴더의 자리와 표가 남고 예전 백업은 Viewer 폴더를 만들어 준다`() {
        val db = database(); val copy = database(); val root = File(context.cacheDir, "sh").apply { mkdirs() }; val file = File(root, "b"); val old = File(root, "old")
        try {
            val dao = db.notes()
            // 안쪽 폴더가 먼저 저장돼 있어도 된다
            dao.put(Folder("in", "안", position = 0, parentId = "out", pinned = true, favorite = true)); dao.put(Folder("out", "밖", position = 0)); dao.put(Folder("v", "문서함", position = 0, viewer = true)); dao.put(Folder("no", "상관없음", position = 3))
            dao.put(Note("n", folderId = "in", shelfId = "v")); dao.put(Note("m"))
            dao.insert(Page("p", "n", 0, Paper.GRID)); dao.insert(Layer("l", "p")); dao.insert(listOf(Element("t", "l", 0, BlockType.TABLE, 1f, 2f, 3f, 4f, grid = "표")))
            dao.insertStrokes(listOf(Stroke("s", "l", 1, InkTool.PEN, 1, 1f, InkPoints(listOf(InkPoint(1f, 1f), InkPoint(2f, 2f))), cell = "k/1/2"))); dao.put(TableForm("tf", "점검", "표"))
            db.backup(root, BackupScope("n"), file.outputStream()); copy.restore(root, file, true)
            assertEquals(setOf("in", "out", "v"), copy.notes().allFolders().map { it.id }.toSet())
            db.backup(root, BackupScope(), file.outputStream()); copy.restore(root, file, true); copy.restore(root, file, false)
            val all = copy.notes().allFolders(); assertEquals(8, all.size); val t = FolderTree(all.filter { !it.viewer })
            val again = runBlocking { copy.notes().books().first() }.single { it.id != "n" && it.folderId != null }
            assertEquals("밖 › 안", t.path(again.folderId)); assertTrue(again.folderId != "in" && t[again.folderId]!!.pinned && t[again.folderId]!!.favorite); assertEquals("문서함", all.single { it.id == again.shelfId }.name)
            val sheet = NoteStore(copy, root).load(again.id)!!.sheets.single(); assertEquals("표", sheet.elements.single().grid); assertEquals("k/1/2", sheet.strokes.single().cell)
            assertEquals(2, runBlocking { copy.notes().tableForms().first() }.size)
            // 0.1.18의 백업
            val pdf = File(root, "sample").apply { writeText("pdf") }; val hash = pdf.backupHash {}
            java.util.zip.ZipOutputStream(old.outputStream()).use { z ->
                z.header(BackupInfo(1, 1, 8)); fun row(vararg v: Pair<String, Any?>) = org.json.JSONObject(v.toMap().mapValues { it.value ?: org.json.JSONObject.NULL }).toString() + "\n"
                z.part("rows.jsonl") { o -> o.write((row("_table" to "Folder", "id" to "in", "name" to "교재", "color" to 3, "position" to 0, "createdAt" to 1) +
                    row("_table" to "Note", "id" to "d", "title" to "문서", "createdAt" to 1, "updatedAt" to 1, "cover" to "none", "paper" to "BLANK", "folderId" to "in", "favorite" to 0, "trashed" to 0, "tagNames" to "", "language" to "한국어", "asForm" to 0, "formId" to null) +
                    row("_table" to "Page", "id" to "dp", "noteId" to "d", "position" to 0, "paper" to "BLANK", "width" to 400, "height" to 600, "pdfId" to hash, "pdfPage" to 0, "outline" to null, "bookmark" to null, "rightMargin" to 0, "bottomMargin" to 0, "retryFrom" to null, "paperColor" to -1, "paperData" to null)).toByteArray()) }
                z.part(pdfFile(root, hash).relativeTo(root).path) { pdf.inputStream().use { i -> i.copyTo(it) } }
                z.part("end") { java.io.DataOutputStream(it).writeInt(1) }
            }
for (replace in listOf(true, false)) copy.restore(root, old, replace)
            val folders = copy.notes().allFolders(); assertEquals(2 to 2, folders.count { it.viewer } to folders.count { !it.viewer })
            assertTrue(folders.none { it.favorite }); for (n in runBlocking { copy.notes().books().first() }) { assertEquals("교재", folders.single { it.id == n.folderId && !it.viewer }.name); assertEquals("교재", folders.single { it.id == n.shelfId && it.viewer }.name) }
        } finally { db.close(); copy.close(); root.deleteRecursively() }
    }
}
