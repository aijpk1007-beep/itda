package kr.ocrnote.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kr.ocrnote.core.note.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupTest {
    /** 복습은 전체 백업에 들고, 더하기로 되돌리면 새 번호를 따라간다. 없는 것을 가리키는 복습은 버린다 */
    @Test fun reviewsFollowTheirSource() {
        val app = ApplicationProvider.getApplicationContext<Context>(); val root = File(app.cacheDir, "review-root").apply { mkdirs() }
        fun database() = Room.inMemoryDatabaseBuilder(app, NoteDatabase::class.java).allowMainThreadQueries().build()
        val none = object : BackupExtra {
            override fun save(zip: ZipOutputStream, tick: () -> Unit) = 0
            override fun load(zip: ZipFile, replace: Boolean, tick: () -> Unit) = 0
            override fun describe(zip: ZipFile) = ""
        }
        val db = database(); val copy = database(); val file = File(root, "whole"); val one = File(root, "one"); val old = File(root, "old")
        fun NoteDatabase.all(q: String) = openHelper.readableDatabase.query(q).use { buildList { while (it.moveToNext()) add((0 until it.columnCount).map(it::getString)) } }
        try {
            with(db.notes()) {
                put(Note("book")); insert(Page("p", "book", 0, Paper.GRID)); insert(Layer("l", "p"))
                insertHighlights(listOf(Highlight("h", "p", MarkStyle.FILL, 2, "1,2,3,4", "전류", "", 5)))
                insertStrokes(listOf(Stroke("s", "l", 1, InkTool.TAPE, 1, 2f, InkPoints(listOf(InkPoint(1f, 2f))))))
            }
            with(db.reviews()) { select("h", true); rate("h", 100, Recall.KNOWN); save(Review("s", true, 50, 3)); save(Review("lost", true, 1, 1)) }
            val due = db.reviews().get("h")!!
            db.backup(root, BackupScope(), file.outputStream(), none); db.backup(root, BackupScope("book"), one.outputStream()); db.backup(root, BackupScope(), old.outputStream())
            check(ZipFile(file).use { it.preview().version } == 12 && ZipFile(one).use { it.preview().version } == 9)
            check(ZipFile(one).use { z -> z.getInputStream(z.getEntry("rows.jsonl")).reader().readText() }.let { "Review" !in it })
            copy.restore(root, file, true, none)
            check(copy.reviews().get("h") == due && copy.reviews().get("s") == Review("s", true, 50, 3) && copy.reviews().get("lost") == null)
            check(copy.all("SELECT target, day, days FROM ReviewLog") == listOf(listOf("h", "100", "${due.days}")))
            // 더하기: 칠한 글의 번호가 새로 붙어도 복습이 새 것을 가리킨다
            copy.restore(root, file, false, none)
            check(copy.all("SELECT r.id FROM Review r JOIN Highlight h ON h.id=r.id WHERE r.due=${due.due}").size == 2)
            check(copy.all("SELECT r.id FROM ReviewLog l JOIN Highlight r ON r.id=l.target").size == 2)
            // 복습이 들지 않은 파일로 바꾸면 지금의 복습 날짜가 남는다
            copy.restore(root, old, true, none); check(copy.reviews().get("h") == due)
        } finally { db.close(); copy.close(); root.deleteRecursively() }
    }

    @Test fun roundTripAndRollback() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = File(app.cacheDir, "source")
        val target = File(app.cacheDir, "target")
        val picture = "note-images/test"
        File(root, picture).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2)) }
        File(root, "$picture.original").writeBytes(byteArrayOf(3, 4))
        val pdf = File(root, "sample").apply { writeText("pdf") }
        val hash = pdf.backupHash {}
        pdf.copyTo(pdfFile(root, hash))
        fun database() = Room.inMemoryDatabaseBuilder(app, NoteDatabase::class.java).allowMainThreadQueries().build()
        val db = database()
        // 펜 엔진(Ink) 획: 펜촉·보정·필압·기울기·시간 간격이 백업 후에도 그대로여야 한다.
        val ink = InkPoints(listOf(InkPoint(10f, 20f, .2f, 0, .4f), InkPoint(14f, 26f, .7f, 8, .5f),
            InkPoint(19f, 24f, .9f, 9, .6f)), 63, nib = Nib.FOUNTAIN, smoothing = 35)
        val lecture = "123e4567-e89b-12d3-a456-426614174000"
        File(root, recordingPath(lecture)).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(9, 8, 7)) }
        val pen = Stroke("pen", "l", 2, InkTool.PEN, 0xFF112233.toInt(), 1.6f, ink, recordingId = lecture, recordingMs = 4500)
        val copy = database()
        try {
            with(db.notes()) {
                insert(Folder("f", "folder", position = 0))
                put(Note("book", cover = "photo:$picture|c,0.25,0.5,2.0,ff8fb0d6", folderId = "f"))
                put(Note("member", favorite = true, language = "영어", tagNames = "강의"))
                put(Note("snap"))
                put(Note("extra"))
                insert(Page("p", "book", 0, Paper.GRID, pdfId = hash, pdfPage = 0))
                insert(Page("q", "member", 0, Paper.CORNELL, retryFrom = "l", paperColor = -100))
                insertHighlights(listOf(Highlight("h", "p", MarkStyle.FILL, 2, "1,2,3,4;5,6,7,8", "전류", "시험", 5)))
                insert(Layer("l", "q"))
                insert(listOf(Element("e", "l", 0, BlockType.IMAGE, 1f, 2f, 3f, 4f, imagePath = picture,
                    link = SourceLink("book", "p", 1, 1f, 2f, 3f, 4f, "link"))))
                insert(listOf(Element("formatted", "l", 3, BlockType.TEXT, 1f, 2f, 100f, 40f, text = "서식",
                    formatting = Formatting().apply(0, 1) { it.copy(bold = true) }.encode())))
                insertStrokes(listOf(Stroke("s", "l", 1, InkTool.TAPE, 1, 2f, InkPoints(listOf(InkPoint(1f, 2f)))), pen))
                create(StudyBundle("book"))
                put(Member("book", "member", 0, 1))
                put(Recording(lecture, "book", 10, 60_000))
            }
            with(db.search()) {
                insertTag(Tag("tag", "tag", 1))
                insertExcerpt(Excerpt("clip", "snap", "member", "q", 1f, 2f, 3f, 4f))
                insertExcerptTags(listOf(ExcerptTag("clip", "tag")))
                insertEntries(listOf(titleEntry(Note("book"))))
            }
            val file = File(root, "backup")
            db.backup(root, BackupScope(), file.outputStream())
            copy.restore(target, file, true)
            check(copy.notes().note("member")?.let { it.favorite && it.language == "영어" && it.tagNames == "강의" } == true)
            check(copy.notes().firstPage("member")?.let { it.paper == Paper.CORNELL && it.paperColor == -100 } == true)
            copy.openHelper.readableDatabase.query("SELECT tool, width, points FROM Stroke WHERE id='pen'").use {
                check(it.moveToFirst())
                check(it.getString(0) == InkTool.PEN.name && it.getFloat(1) == pen.width)
                check(decodeInk(it.getBlob(2)) == ink)
            }
            check(File(target, recordingPath(lecture)).readBytes().contentEquals(byteArrayOf(9, 8, 7)))
            copy.openHelper.readableDatabase.query("SELECT recordingId, recordingMs FROM Stroke WHERE id='pen'").use {
                check(it.moveToFirst() && it.getString(0) == lecture && it.getLong(1) == 4500L)
            }
            val again = File(root, "again")
            copy.backup(target, BackupScope(), again.outputStream())
            ZipFile(file).use { a ->
                ZipFile(again).use { b ->
                    check(a.size() == b.size())
                    a.entries().asSequence().filter { it.name != "format" }.forEach { part ->
                        check(a.getInputStream(part).readBytes().contentEquals(b.getInputStream(b.getEntry(part.name)).readBytes()))
                    }
                }
            }
            db.backup(root, BackupScope("book", true), file.outputStream())
            check(ZipFile(file).use { it.preview().count } == 2)
            copy.restore(target, file, false)
            fun count(query: String) = copy.openHelper.readableDatabase.query(query).use { it.moveToFirst(); it.getInt(0) }
            check(count("SELECT count(*) FROM Note") == 7)
            // 사진 표지는 새 사진 이름이 되어도 보일 자리와 모양이 남는다
            copy.openHelper.readableDatabase.query("SELECT cover FROM Note WHERE cover LIKE 'photo:%'").use {
                val shots = buildList { while (it.moveToNext()) add(kr.ocrnote.core.note.CoverShot.parse(it.getString(0))!!) }
                check(shots.size == 2 && shots.map { s -> s.path }.toSet().size == 2)
                for (s in shots) check(s.shape == kr.ocrnote.core.note.CoverShape.CIRCLE && s.zoom == 2f && s.x == .25f && File(target, s.path!!).isFile) { "$s" }
            }
            check(count("SELECT count(*) FROM Highlight h JOIN Page p ON p.id=h.pageId WHERE h.memo='시험' AND h.tint=2") == 2)
            // 더하기 복원은 같은 id의 녹음을 새 id로 들여오고, 새 획의 시점도 새 녹음을 가리킨다.
            check(count("SELECT count(*) FROM Recording") == 2)
            check(File(target, "recordings").list()!!.size == 2)
            check(count("SELECT count(*) FROM Stroke s JOIN Recording r ON r.id=s.recordingId") == 2)
            check(count("""SELECT count(*) FROM Member m JOIN Page p ON p.noteId=m.bookId
                JOIN Page q ON q.noteId=m.noteId JOIN Layer l ON l.id=q.retryFrom AND l.pageId=q.id
                JOIN Element e ON e.layerId=l.id AND e.src_pageId=p.id AND e.src_bookId=m.bookId
                JOIN Excerpt x ON x.noteId=m.noteId AND x.pageId=q.id JOIN ExcerptTag t ON t.excerptId=x.id""") == 2)
            val broken = File(root, "broken")
            ZipFile(file).use { a ->
                ZipOutputStream(broken.outputStream()).use { b ->
                    a.entries().asSequence().forEach { part ->
                        b.part(part.name) { if (part.name.startsWith("pdfs")) it.write(0) else a.getInputStream(part).copyTo(it) }
                    }
                }
            }
            check(runCatching { copy.restore(target, broken, true) }.isFailure)
            check(pdfFile(target, hash).backupHash {} == hash)
            pdfFile(target, hash).delete()
            val before = target.walk().filter { it.isFile }.toSet()
            check(runCatching { copy.restore(target, broken, true) }.isFailure)
            check(target.walk().filter { it.isFile }.toSet() == before)
            check(count("SELECT count(*) FROM Note") == 7)
            // 사진 표지는 새 사진 이름이 되어도 보일 자리와 모양이 남는다
            copy.openHelper.readableDatabase.query("SELECT cover FROM Note WHERE cover LIKE 'photo:%'").use {
                val shots = buildList { while (it.moveToNext()) add(kr.ocrnote.core.note.CoverShot.parse(it.getString(0))!!) }
                check(shots.size == 2 && shots.map { s -> s.path }.toSet().size == 2)
                for (s in shots) check(s.shape == kr.ocrnote.core.note.CoverShape.CIRCLE && s.zoom == 2f && s.x == .25f && File(target, s.path!!).isFile) { "$s" }
            }
            var ticks = 0
            check(runCatching { copy.restore(target, file, true) { check(++ticks < 5) } }.isFailure)
            check(count("SELECT count(*) FROM Note") == 7)
            // 사진 표지는 새 사진 이름이 되어도 보일 자리와 모양이 남는다
            copy.openHelper.readableDatabase.query("SELECT cover FROM Note WHERE cover LIKE 'photo:%'").use {
                val shots = buildList { while (it.moveToNext()) add(kr.ocrnote.core.note.CoverShot.parse(it.getString(0))!!) }
                check(shots.size == 2 && shots.map { s -> s.path }.toSet().size == 2)
                for (s in shots) check(s.shape == kr.ocrnote.core.note.CoverShape.CIRCLE && s.zoom == 2f && s.x == .25f && File(target, s.path!!).isFile) { "$s" }
            }
            db.backup(root, BackupScope("member"), file.outputStream())
            check(ZipFile(file).use { it.preview().count } == 1)
        } finally {
            db.close()
            copy.close()
            root.deleteRecursively()
            target.deleteRecursively()
        }
    }
}
