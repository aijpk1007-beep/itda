package kr.ocrnote.data

import androidx.room.*
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** HAND는 손글씨를 읽은 줄이고 READ는 그 쪽의 손글씨를 다 읽었다는 표다. 둘은 백업하지 않고 다시 읽는다 */
enum class SearchKind { TITLE, TEXT, OCR, LINK, PDF, PAGE, HAND, READ }

// 저장하거나 고칠 때 함께 갱신하는 미리 만든 색인. norm은 띄어쓰기를 없앤 소문자, cho는 초성이다.
@Entity(foreignKeys = [ForeignKey(Note::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId"), Index("pageId"), Index("kind")])
data class SearchEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: String, val pageId: String?, val kind: SearchKind,
    val text: String, val norm: String, val cho: String,
    val x: Float = 0f, val y: Float = 0f, val w: Float = 0f, val h: Float = 0f,
)

data class SearchHit(@Embedded val entry: SearchEntry, val title: String, val pageNumber: Int?)

@Entity
data class Tag(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String, val color: Int, val position: Int = 0,
)

// 발췌는 잘라 둔 내용(snapshotId 공책)과 원래 자리(noteId·pageId·영역)를 함께 기억한다.
// 원본 공책이 지워지면 noteId만 비고 발췌는 남는다.
@Entity(foreignKeys = [
    ForeignKey(Note::class, ["id"], ["snapshotId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(Note::class, ["id"], ["noteId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("snapshotId"), Index("noteId")])
data class Excerpt(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val snapshotId: String, val noteId: String?, val pageId: String?,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val text: String = "", val noteTitle: String = "", val pageNumber: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(primaryKeys = ["excerptId", "tagId"], indices = [Index("tagId")], foreignKeys = [
    ForeignKey(Excerpt::class, ["id"], ["excerptId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(Tag::class, ["id"], ["tagId"], onDelete = ForeignKey.CASCADE)])
data class ExcerptTag(val excerptId: String, val tagId: String)

// alive: 원래 쪽이 아직 있는가. bundleId: 원본이 속한 교재 묶음.
data class ExcerptRow(@Embedded val excerpt: Excerpt, val alive: Boolean, val bundleId: String?)

private const val UNREAD = """FROM Page p JOIN Note n ON n.id=p.noteId WHERE n.trashed=0 AND n.id NOT IN (SELECT snapshotId FROM Excerpt)
    AND EXISTS (SELECT 1 FROM Layer l JOIN Stroke s ON s.layerId=l.id WHERE l.pageId=p.id AND s.tool='PEN')
    AND NOT EXISTS (SELECT 1 FROM SearchEntry e WHERE e.pageId=p.id AND e.kind='READ')"""

@Dao
interface SearchDao {
    @Query("DELETE FROM SearchEntry WHERE noteId=:id") fun clearIndex(id: String)
    @Query("DELETE FROM SearchEntry WHERE noteId=:id AND kind NOT IN ('PDF','HAND','READ')") fun clearContent(id: String)
    @Query("""DELETE FROM SearchEntry WHERE noteId=:id AND kind IN ('PDF','HAND','READ')
        AND pageId NOT IN (SELECT id FROM Page WHERE noteId=:id)""") fun clearGonePdf(id: String)
    @Query("DELETE FROM SearchEntry WHERE noteId=:id AND kind='TITLE'") fun clearTitle(id: String)
    @Query("DELETE FROM SearchEntry WHERE pageId=:page AND kind IN ('HAND','READ')") fun forgetHand(page: String)
    /** 손으로 썼는데 아직 읽지 않은 쪽. 요즘 고친 노트부터 */
    @Query("SELECT p.* $UNREAD ORDER BY n.updatedAt DESC, p.position LIMIT 1") fun unreadHand(): Page?
    @Query("SELECT COUNT(*) $UNREAD") fun unreadCount(): Int
    @Insert fun insertEntries(entries: List<SearchEntry>)

    @Query("""SELECT id FROM Note WHERE id NOT IN (SELECT noteId FROM SearchEntry WHERE kind='TITLE')
        AND id NOT IN (SELECT snapshotId FROM Excerpt)""")
    fun unindexed(): List<String>

    @Query("""SELECT * FROM Page WHERE pdfId IS NOT NULL AND pdfPage IS NOT NULL
        AND noteId NOT IN (SELECT snapshotId FROM Excerpt)
        AND NOT EXISTS (SELECT 1 FROM SearchEntry s WHERE s.pageId=Page.id AND s.kind='PDF')""")
    fun unindexedPdfPages(): List<Page>
    @Query("SELECT COUNT(*) FROM SearchEntry WHERE pageId=:page AND kind='PDF'") fun pdfEntries(page: String): Int
    @Query("""SELECT * FROM Page WHERE (bookmark IS NOT NULL OR outline IS NOT NULL)
        AND noteId IN (SELECT noteId FROM SearchEntry WHERE kind='TITLE')
        AND NOT EXISTS (SELECT 1 FROM SearchEntry s WHERE s.pageId=Page.id AND s.kind='PAGE')""")
    fun unnamedPages(): List<Page>

    @Query("""SELECT s.*, n.title AS title, p.position + 1 AS pageNumber FROM SearchEntry s
        JOIN Note n ON n.id=s.noteId LEFT JOIN Page p ON p.id=s.pageId
        WHERE n.trashed=0 AND s.norm LIKE '%' || :key || '%' ESCAPE '\' AND (:note IS NULL OR s.noteId=:note)
        ORDER BY n.updatedAt DESC, s.noteId, p.position, s.y, s.id LIMIT 300""")
    fun byText(key: String, note: String?): List<SearchHit>

    @Query("""SELECT s.*, n.title AS title, p.position + 1 AS pageNumber FROM SearchEntry s
        JOIN Note n ON n.id=s.noteId LEFT JOIN Page p ON p.id=s.pageId
        WHERE n.trashed=0 AND s.cho LIKE '%' || :key || '%' ESCAPE '\' AND (:note IS NULL OR s.noteId=:note)
        ORDER BY n.updatedAt DESC, s.noteId, p.position, s.y, s.id LIMIT 300""")
    fun byInitials(key: String, note: String?): List<SearchHit>

    /** 한 문서에서 글자를 이미 적어 둔 쪽 */
    @Query("SELECT DISTINCT pageId FROM SearchEntry WHERE noteId=:note AND kind='PDF' AND pageId IS NOT NULL") fun textPages(note: String): List<String>
    /** 그 가운데 이 말이 든 쪽 */
    @Query("SELECT DISTINCT pageId FROM SearchEntry WHERE noteId=:note AND kind='PDF' AND pageId IS NOT NULL AND norm LIKE '%' || :key || '%' ESCAPE '\\'") fun textPages(note: String, key: String): List<String>
    @Query("""SELECT s.*, n.title AS title, p.position + 1 AS pageNumber FROM SearchEntry s
        JOIN Note n ON n.id=s.noteId LEFT JOIN Page p ON p.id=s.pageId
        WHERE s.noteId=:note AND s.kind='HAND' AND CASE WHEN :cho THEN s.cho ELSE s.norm END LIKE '%' || :key || '%' ESCAPE '\'
        ORDER BY p.position, s.y, s.id""")
    fun byHand(key: String, note: String, cho: Boolean): List<SearchHit>

    @Query("SELECT * FROM Tag ORDER BY position, name") fun tags(): Flow<List<Tag>>
    @Query("SELECT COUNT(*) FROM Tag WHERE id=:id") fun tagCount(id: String): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertTag(tag: Tag)
    @Query("DELETE FROM Tag WHERE id=:id") fun deleteTag(id: String)
    @Query("SELECT * FROM ExcerptTag") fun excerptTags(): Flow<List<ExcerptTag>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertExcerptTags(rows: List<ExcerptTag>)
    @Query("DELETE FROM ExcerptTag WHERE excerptId=:excerpt AND tagId=:tag") fun removeExcerptTag(excerpt: String, tag: String)
    @Insert fun insertExcerpt(excerpt: Excerpt)
    @Query("SELECT * FROM Excerpt WHERE id=:id") fun excerpt(id: String): Excerpt?

    @Query("""SELECT e.*, EXISTS(SELECT 1 FROM Page p WHERE p.id=e.pageId AND p.noteId=e.noteId) AS alive,
        COALESCE((SELECT m.bookId FROM Member m WHERE m.noteId=e.noteId LIMIT 1),
            (SELECT b.bookId FROM StudyBundle b WHERE b.bookId=e.noteId)) AS bundleId
        FROM Excerpt e ORDER BY e.createdAt DESC""")
    fun excerpts(): Flow<List<ExcerptRow>>
}
