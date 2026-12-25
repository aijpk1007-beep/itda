package kr.ocrnote.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import kr.ocrnote.core.note.*

@Entity
data class Folder(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val color: Int = 0xFF28559B.toInt(),
    val position: Int,
    val createdAt: Long = System.currentTimeMillis(),
    /** 이 폴더가 든 폴더. 없으면 맨 바깥이다 */
    val parentId: String? = null,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    /** Viewer의 폴더. Note의 폴더와 섞이지 않는다 */
    @ColumnInfo(defaultValue = "0") val viewer: Boolean = false,
)

@Entity(foreignKeys = [ForeignKey(Folder::class, ["id"], ["folderId"], onDelete = ForeignKey.SET_NULL),
    ForeignKey(Folder::class, ["id"], ["shelfId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("folderId"), Index("shelfId")])
data class Note(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    @ColumnInfo(defaultValue = "'plain'") val cover: String = "plain",
    @ColumnInfo(defaultValue = "'BLANK'") val paper: Paper = Paper.BLANK,
    val folderId: String? = null,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "0") val trashed: Boolean = false,
    @ColumnInfo(defaultValue = "''") val tagNames: String = "",
    @ColumnInfo(defaultValue = "'한국어'") val language: String = "한국어",
    /** 매번 새로 채우는 양식 */
    @ColumnInfo(defaultValue = "0") val asForm: Boolean = false,
    /** 이 공책이 사본이면 그 양식. 서재에 늘어놓지 않는다 */
    val formId: String? = null,
    /** Viewer에서 든 폴더. folderId는 Note에서 든 폴더다 */
    val shelfId: String? = null,
)

enum class BlockType { TEXT, IMAGE, TABLE }
enum class Paper {
    BLANK, LINED, BOLD, GRID, DOT, SES, CORNELL, WIDE, TOP, ERRORS, WORDS, STUDY, DAY, WEEK, TODO, WRITING, MUSIC, SET;
    private val template get() = Stationery.valueOf(name)
    val label get() = template.label
    val category get() = template.category
    fun draw(w: Float, h: Float, line: (Float, Float, Float, Float) -> Unit) = template.draw(w, h, line)
}

object LibraryMigration : androidx.room.migration.Migration(12, 13) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Note ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Note ADD COLUMN trashed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Note ADD COLUMN tagNames TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Note ADD COLUMN language TEXT NOT NULL DEFAULT '한국어'")
        db.execSQL("ALTER TABLE Page ADD COLUMN paperColor INTEGER NOT NULL DEFAULT -1")
    }
}

@Entity(foreignKeys = [ForeignKey(Note::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId", "position")])
data class Page(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val noteId: String, val position: Int, val paper: Paper,
    val width: Float = kr.ocrnote.core.note.PAGE_WIDTH,
    val height: Float = kr.ocrnote.core.note.PAGE_HEIGHT,
    val pdfId: String? = null, val pdfPage: Int? = null,
    val outline: String? = null, val bookmark: String? = null,
    @ColumnInfo(defaultValue = "0") val rightMargin: Float = 0f,
    @ColumnInfo(defaultValue = "0") val bottomMargin: Float = 0f,
    val retryFrom: String? = null,
    @ColumnInfo(defaultValue = "-1") val paperColor: Int = -1,
    // 공책 세트(세이에스 코넬·리걸 패드·플래너)의 쪽 종류와 날짜. 그림은 이 정보로 그때그때 계산한다.
    val paperData: String? = null,
) {
    val spec get() = PageSpec.parse(paperData)
}

/** 사용자가 만든 쪽 안 바로가기. 대상은 쪽 id라서 쪽을 더하거나 지우거나 옮겨도 유지된다. */
@Entity(foreignKeys = [ForeignKey(Page::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId")])
data class Shortcut(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val targetPageId: String,
    @ColumnInfo(defaultValue = "''") val label: String = "",
)

/** 교재에 남긴 표시. 색은 네 가지 가운데 몇째인지, 자리는 쪽 좌표의 네모들이다 */
enum class MarkStyle { FILL, LINE, BOX }

@Entity(foreignKeys = [ForeignKey(Page::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId")])
data class Highlight(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val pageId: String, val style: MarkStyle, val tint: Int, val area: String,
    @ColumnInfo(defaultValue = "''") val quote: String = "",
    @ColumnInfo(defaultValue = "''") val memo: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    @androidx.room.Ignore val boxes: List<kr.ocrnote.core.note.PaperBox> = kr.ocrnote.core.note.decodeArea(area)
}

object HighlightMigration : androidx.room.migration.Migration(14, 15) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE Highlight (id TEXT NOT NULL PRIMARY KEY, pageId TEXT NOT NULL,
            style TEXT NOT NULL, tint INTEGER NOT NULL, area TEXT NOT NULL,
            quote TEXT NOT NULL DEFAULT '', memo TEXT NOT NULL DEFAULT '', createdAt INTEGER NOT NULL,
            FOREIGN KEY(pageId) REFERENCES Page(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_Highlight_pageId ON Highlight(pageId)")
        db.execSQL("ALTER TABLE Note ADD COLUMN asForm INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Note ADD COLUMN formId TEXT")
    }
}

object TiltMigration : androidx.room.migration.Migration(15, 16) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Element ADD COLUMN angle REAL NOT NULL DEFAULT 0")
    }
}

object SetMigration : androidx.room.migration.Migration(13, 14) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Page ADD COLUMN paperData TEXT")
        db.execSQL("""CREATE TABLE Shortcut (id TEXT NOT NULL PRIMARY KEY, pageId TEXT NOT NULL,
            x REAL NOT NULL, y REAL NOT NULL, w REAL NOT NULL, h REAL NOT NULL, targetPageId TEXT NOT NULL,
            label TEXT NOT NULL DEFAULT '',
            FOREIGN KEY(pageId) REFERENCES Page(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_Shortcut_pageId ON Shortcut(pageId)")
    }
}

@Entity(foreignKeys = [ForeignKey(Page::class, ["id"], ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("pageId", "position")])
data class Layer(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val pageId: String, val position: Int = 0, val name: String = "기본", val visible: Boolean = true,
    @ColumnInfo(defaultValue = "0") val hiddenForRetry: Boolean = false,
)

@Entity(foreignKeys = [ForeignKey(Layer::class, ["id"], ["layerId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("layerId", "z")])
data class Element(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val layerId: String, val z: Int, val type: BlockType,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val text: String = "", val imagePath: String? = null,
    @ColumnInfo(defaultValue = "1.0") val textScale: Float = 1f,
    @Embedded(prefix = "src_") val link: SourceLink? = null,
    val recordingId: String? = null,
    @ColumnInfo(defaultValue = "0") val recordingMs: Long = 0,
    val formatting: String? = null,
    /** 그림을 돌린 각도(시계 방향 도). x, y, w, h는 돌리기 전 자리다 */
    @ColumnInfo(defaultValue = "0") val angle: Float = 0f,
    /** 표의 줄과 칸, 모양, 칸에 친 글. text에는 찾기에 쓸 글만 둔다 */
    val grid: String? = null,
)

internal val Element.tilt get() = kr.ocrnote.core.note.Tilt(kr.ocrnote.core.note.PaperBox(x, y, w, h), angle)
internal fun Element.with(t: kr.ocrnote.core.note.Tilt) = copy(x = t.box.x, y = t.box.y, w = t.box.w, h = t.box.h, angle = t.angle)
/** 돌린 그림을 감싸는 자리 */
internal val Element.frame get() = tilt.frame

enum class InkTool { PEN, HIGHLIGHTER, SHAPE, TAPE }

class InkConverter {
    @TypeConverter fun encode(value: InkPoints) = encodeInk(value)
    @TypeConverter fun decode(bytes: ByteArray) = decodeInk(bytes)
}

@Entity(foreignKeys = [ForeignKey(Layer::class, ["id"], ["layerId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("layerId", "z")])
data class Stroke(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val layerId: String, val z: Int, val tool: InkTool, val color: Int, val width: Float,
    val points: InkPoints, val createdAt: Long = System.currentTimeMillis(),
    val recordingId: String? = null,
    @ColumnInfo(defaultValue = "0") val recordingMs: Long = 0,
    /** 표의 칸에 쓴 획이면 그 칸 */
    val cell: String? = null,
)

/** 저장해 두고 다시 꺼내 쓰는 표 */
@Entity
data class TableForm(@PrimaryKey val id: String = UUID.randomUUID().toString(), val name: String, val grid: String, val createdAt: Long = System.currentTimeMillis())

// 녹음 파일은 filesDir/recordings/<id>.m4a. 획·글상자의 recordingId에는 외래 키를 걸지 않는다
// (쪽 저장 때 획을 지우고 다시 넣기 때문). 녹음을 지울 때 시점만 지운다.
@Entity(foreignKeys = [ForeignKey(Note::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId")])
data class Recording(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val noteId: String, val startedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val durationMs: Long = 0,
)

object FormattingMigration : androidx.room.migration.Migration(11, 12) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Element ADD COLUMN formatting TEXT")
    }
}

object RecordingMigration : androidx.room.migration.Migration(10, 11) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE Recording (id TEXT NOT NULL PRIMARY KEY, noteId TEXT NOT NULL,
            startedAt INTEGER NOT NULL, durationMs INTEGER NOT NULL DEFAULT 0,
            FOREIGN KEY(noteId) REFERENCES Note(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_Recording_noteId ON Recording(noteId)")
        for (table in listOf("Stroke", "Element")) {
            db.execSQL("ALTER TABLE $table ADD COLUMN recordingId TEXT")
            db.execSQL("ALTER TABLE $table ADD COLUMN recordingMs INTEGER NOT NULL DEFAULT 0")
        }
    }
}

data class Summary(@Embedded val note: Note, val preview: String?, val picture: String?)

@Dao
interface NoteDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun create(bundle: StudyBundle)
    @Upsert fun put(member: Member)
    @Delete fun remove(member: Member)
    @Query("SELECT * FROM StudyBundle") fun bundles(): Flow<List<StudyBundle>>
    @Query("""SELECT m.*, n.title, (SELECT count(*) FROM Element e JOIN Layer l ON e.layerId=l.id
        JOIN Page p ON p.id=l.pageId WHERE p.noteId=m.noteId AND e.src_bookId=m.bookId) AS total
        FROM Member m JOIN Note n ON n.id=m.noteId ORDER BY m.position""")
    fun tabs(): Flow<List<TabInfo>>
    @Query("""SELECT e.id, p.noteId, p.id AS destination, e.x, e.y, e.h, substr(e.text,1,80) AS preview,
        e.src_bookId, e.src_pageId, e.src_number, e.src_left, e.src_top, e.src_right, e.src_bottom,
        e.src_label, e.src_createdAt FROM Element e JOIN Layer l ON l.id=e.layerId
        JOIN Page p ON p.id=l.pageId JOIN Member m ON m.noteId=p.noteId AND m.bookId=e.src_bookId
        WHERE m.bookId=:book ORDER BY m.position,p.position,e.y""")
    fun backlinks(book: String): Flow<List<Backlink>>
    /** 이 교재에서 가져간 조각 모두. 묶지 않은 공책에 붙은 것도 넣는다 */
    @Query("""SELECT e.id, p.noteId, n.title, p.id AS destination, e.src_bookId, e.src_pageId, e.src_number, e.src_left, e.src_top,
        e.src_right, e.src_bottom, e.src_label, e.src_createdAt FROM Element e JOIN Layer l ON l.id=e.layerId
        JOIN Page p ON p.id=l.pageId JOIN Note n ON n.id=p.noteId
        WHERE e.src_bookId=:book AND n.trashed=0 AND n.id NOT IN (SELECT snapshotId FROM Excerpt) ORDER BY e.src_createdAt""")
    fun clips(book: String): Flow<List<ClipRow>>
    @Query("""SELECT p.noteId, p.id, p.position FROM Page p JOIN StudyBundle b ON b.bookId=p.noteId
        ORDER BY p.position""")
    fun studyPages(): Flow<List<StudyPage>>
    @Query("SELECT noteId, COUNT(*) AS count FROM Page GROUP BY noteId")
    fun pageCounts(): Flow<List<PageCount>>
    @Query("""SELECT DISTINCT e.src_pageId FROM Element e JOIN Layer l ON l.id=e.layerId
        JOIN Page p ON p.id=l.pageId JOIN Member m ON m.noteId=p.noteId AND m.bookId=e.src_bookId
        WHERE e.src_pageId IS NOT NULL""")
    fun linkedPages(): Flow<List<String>>
    @Query("SELECT * FROM Page WHERE id=:id") fun page(id: String): Page?
    @Query("SELECT EXISTS(SELECT 1 FROM Member WHERE noteId=:id)") fun isMember(id: String): Boolean
    @Query("SELECT DISTINCT pdfId FROM Page WHERE noteId=:id AND pdfId IS NOT NULL") fun sources(id: String): List<String>
    @Query("SELECT EXISTS(SELECT 1 FROM Page WHERE pdfId=:id)") fun referencesPdf(id: String): Boolean
    @Query("SELECT * FROM Folder ORDER BY position, createdAt") fun folders(): Flow<List<Folder>>
    /** 이모지를 붙인 이름도 찾도록 끝이 같은 것을 모두 준다 */
    @Query("SELECT id, title FROM Note WHERE title LIKE '%' || :title AND NOT trashed AND id NOT IN (SELECT snapshotId FROM Excerpt) ORDER BY updatedAt DESC") fun endingWith(title: String): List<Named>
    /** 이름 없는 노트에 대신 보일 첫 글 */
    @Query("""SELECT n.id AS id, (SELECT substr(s.text,1,60) FROM SearchEntry s JOIN Page p ON p.id=s.pageId WHERE s.noteId=n.id AND s.kind IN ('TEXT','PAGE','OCR') ORDER BY p.position, s.y, s.id LIMIT 1) AS title
        FROM Note n WHERE length(n.title)<12 AND n.id NOT IN (SELECT snapshotId FROM Excerpt)""") fun firstWords(): Flow<List<FirstWords>>
    @Update fun update(folder: Folder)
    @Query("SELECT DISTINCT noteId FROM Page WHERE pdfId IS NOT NULL") fun textbooks(): Flow<List<String>>
    @Query("SELECT * FROM Note WHERE id NOT IN (SELECT snapshotId FROM Excerpt) ORDER BY updatedAt DESC") fun books(): Flow<List<Note>>
    @Insert fun insert(folder: Folder)
    @Upsert fun put(folder: Folder)
    @Query("SELECT * FROM Folder") fun allFolders(): List<Folder>
    @Query("SELECT * FROM Folder WHERE id=:id") fun folder(id: String): Folder?
    @Query("SELECT id FROM Note WHERE folderId=:id") fun inFolder(id: String): List<String>
    @Query("SELECT id FROM Note WHERE shelfId=:id") fun onShelf(id: String): List<String>
    @Query("UPDATE Note SET folderId=:folder WHERE id=:id") fun place(id: String, folder: String?)
    @Query("UPDATE Note SET shelfId=:folder WHERE id=:id") fun shelve(id: String, folder: String?)
    @Query("SELECT * FROM TableForm ORDER BY createdAt DESC") fun tableForms(): Flow<List<TableForm>>
    @Upsert fun put(form: TableForm)
    @Query("DELETE FROM TableForm WHERE id=:id") fun dropTableForm(id: String)
    @Query("DELETE FROM Folder WHERE id=:id") fun dropFolder(id: String)
    @Query("UPDATE Folder SET name=:name WHERE id=:id") fun nameFolder(id: String, name: String)
    @Update fun update(note: Note)

    @Query("""
        SELECT Note.*,
        (SELECT substr(e.text,1,60) FROM Layer l JOIN Element e ON l.id=e.layerId
         WHERE l.pageId=p.id AND l.visible=1 AND e.type='TEXT' ORDER BY e.y,e.x LIMIT 1) AS preview,
        (SELECT e.imagePath FROM Layer l JOIN Element e ON l.id=e.layerId
         WHERE l.pageId=p.id AND l.visible=1 AND e.type='IMAGE' ORDER BY e.y,e.x LIMIT 1) AS picture
        FROM Note LEFT JOIN Page p ON p.noteId=Note.id AND p.position=0
        WHERE Note.trashed=0 AND Note.id NOT IN (SELECT snapshotId FROM Excerpt) ORDER BY updatedAt DESC
    """)
    fun summaries(): Flow<List<Summary>>

    @Query("SELECT * FROM Note WHERE id=:id") fun note(id: String): Note?
    @Query("SELECT EXISTS(SELECT 1 FROM Note WHERE cover='photo:' || :path OR instr(cover, 'photo:' || :path || '|')=1)") fun coverUsed(path: String): Boolean
    @Query("SELECT * FROM Page WHERE noteId=:id ORDER BY position LIMIT 1") fun firstPage(id: String): Page?
    @Query("SELECT * FROM Page WHERE noteId=:id ORDER BY position") fun pages(id: String): List<Page>
    @Query("SELECT * FROM Layer WHERE pageId=:id ORDER BY position") fun layers(id: String): List<Layer>
    @Query("SELECT * FROM Element WHERE layerId=:id ORDER BY z") fun elements(id: String): List<Element>
    @Query("""SELECT imagePath FROM Element e JOIN Layer l ON l.id=e.layerId
        JOIN Page p ON p.id=l.pageId WHERE p.noteId=:id AND imagePath IS NOT NULL""")
    fun paths(id: String): List<String>
    @Query("SELECT EXISTS(SELECT 1 FROM Element WHERE imagePath=:path)") fun used(path: String): Boolean
    @Upsert fun put(note: Note)
    @Insert fun insertPages(pages: List<Page>)
    @Insert fun insertLayers(layers: List<Layer>)
    @Insert fun insertHighlights(marks: List<Highlight>)
    @Query("DELETE FROM Highlight WHERE pageId=:page") fun clearHighlights(page: String)
    @Query("SELECT * FROM Highlight WHERE pageId=:id ORDER BY createdAt") fun highlights(id: String): List<Highlight>
    @Query("SELECT h.* FROM Highlight h JOIN Page p ON p.id=h.pageId WHERE p.noteId=:id ORDER BY h.createdAt")
    fun bookHighlights(id: String): List<Highlight>
    @Insert fun insertShortcuts(shortcuts: List<Shortcut>)
    @Query("SELECT * FROM Shortcut WHERE pageId=:id") fun shortcuts(id: String): List<Shortcut>
    @Query("SELECT s.* FROM Shortcut s JOIN Page p ON p.id=s.pageId WHERE p.noteId=:id")
    fun bookShortcuts(id: String): List<Shortcut>
    @Query("SELECT l.* FROM Layer l JOIN Page p ON p.id=l.pageId WHERE p.noteId=:id ORDER BY l.position")
    fun bookLayers(id: String): List<Layer>
    @Query("""SELECT e.* FROM Element e JOIN Layer l ON l.id=e.layerId
        JOIN Page p ON p.id=l.pageId WHERE p.noteId=:id ORDER BY e.z""")
    fun bookElements(id: String): List<Element>
    @Query("""SELECT s.* FROM Stroke s JOIN Layer l ON l.id=s.layerId
        JOIN Page p ON p.id=l.pageId WHERE p.noteId=:id ORDER BY s.z, s.rowid""")
    fun bookStrokes(id: String): List<Stroke>
    @Insert fun insert(page: Page)
    @Insert fun insert(layer: Layer)
    @Insert fun insert(elements: List<Element>)
    @Insert fun insertStrokes(strokes: List<Stroke>)
    @Query("SELECT * FROM Stroke WHERE layerId=:id ORDER BY z, rowid") fun strokes(id: String): List<Stroke>
    @Query("DELETE FROM Stroke WHERE id=:id") fun deleteStroke(id: String)
    @Query("DELETE FROM Page WHERE noteId=:id") fun clear(id: String)
    @Query("DELETE FROM Note WHERE id=:id") fun delete(id: String)
    @Query("SELECT * FROM Recording WHERE noteId=:id ORDER BY startedAt") fun recordings(id: String): List<Recording>
    @Query("SELECT * FROM Recording WHERE id=:id") fun recording(id: String): Recording?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun put(recording: Recording)
    @Query("UPDATE Recording SET durationMs=:ms WHERE id=:id") fun setDuration(id: String, ms: Long)
    @Query("DELETE FROM Recording WHERE id=:id") fun deleteRecording(id: String)
    @Query("UPDATE Stroke SET recordingId=NULL, recordingMs=0 WHERE recordingId=:id") fun forgetStrokes(id: String)
    @Query("UPDATE Element SET recordingId=NULL, recordingMs=0 WHERE recordingId=:id") fun forgetElements(id: String)
}

@TypeConverters(InkConverter::class)
@Database(entities = [Folder::class, Note::class, Page::class, Layer::class, Element::class, Stroke::class, StudyBundle::class, Member::class,
    SearchEntry::class, Tag::class, Excerpt::class, ExcerptTag::class, Review::class, ReviewLog::class, Recording::class, Shortcut::class, Highlight::class, TableForm::class], version = 17, exportSchema = true)
abstract class NoteDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun search(): SearchDao
    abstract fun reviews(): ReviewDao
}

@Entity(foreignKeys = [ForeignKey(Note::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)])
data class StudyBundle(@PrimaryKey val bookId: String, val createdAt: Long = System.currentTimeMillis())

@Entity(primaryKeys = ["bookId", "noteId"], indices = [Index("noteId")], foreignKeys = [
    ForeignKey(StudyBundle::class, ["bookId"], ["bookId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(Note::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)])
data class Member(val bookId: String, val noteId: String, val color: Int, val position: Int)

data class SourceLink(
    val bookId: String, val pageId: String, val number: Int,
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val label: String, val createdAt: Long = System.currentTimeMillis(),
)

data class TabInfo(@Embedded val member: Member, val title: String, val total: Int)

data class Named(val id: String, val title: String)
data class FirstWords(val id: String, val title: String?)
data class PageCount(val noteId: String, val count: Int)
data class StudyPage(val noteId: String, val id: String, val position: Int)
data class ClipRow(val id: String, val noteId: String, val title: String, val destination: String, @Embedded(prefix = "src_") val link: SourceLink)
data class Backlink(val id: String, val noteId: String, val destination: String,
    val x: Float, val y: Float, val h: Float, val preview: String,
    @Embedded(prefix = "src_") val link: SourceLink)
