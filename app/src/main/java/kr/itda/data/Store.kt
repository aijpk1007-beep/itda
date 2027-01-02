package kr.itda.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kr.itda.core.Board
import kr.itda.core.Event
import kr.itda.core.EventColor
import kr.itda.core.Memo
import kr.itda.core.Past
import kr.itda.core.Place
import kr.itda.core.Reminder
import kr.itda.core.DutyTurn
import kr.itda.core.Later
import kr.itda.core.RecordKind
import kr.itda.core.Shift
import kr.itda.core.Tints
import kr.itda.core.Todo
import kr.itda.core.TodoRepeat
import kr.itda.core.WorkBook
import kr.itda.core.WorkPlan
import kr.itda.core.WorkRecord
import kr.itda.core.threeTwo
import java.time.LocalDateTime
import kr.itda.core.Show
import kr.itda.core.Tie

/** 날짜는 1970-01-01부터 센 날 수, 시각은 그날 0시부터 센 분으로 저장한다 */
@Entity(tableName = "event", indices = [Index("day"), Index("series")])
data class EventRow(
    @PrimaryKey val id: String,
    val name: String,
    val day: Long,
    val lastDay: Long,
    val start: Int,
    val end: Int,
    val allDay: Boolean,
    val color: String,
    val reminder: String,
    val dday: Boolean,
    val series: String?,
    @ColumnInfo(defaultValue = "") val note: String,
    /** flow. 한 줄에 하나씩 [kr.itda.core.Flow.encode]로 적는다 */
    @ColumnInfo(defaultValue = "") val steps: String,
) {
    fun event() = Event(
        id, name, LocalDate.ofEpochDay(day), start, end, allDay, LocalDate.ofEpochDay(lastDay),
        EventColor.of(color) ?: EventColor.HOME,
        Reminder.entries.firstOrNull { it.name == reminder } ?: Reminder.NONE, dday, series, false, note, kr.itda.core.Flow.decode(steps),
    )
}

@Entity(tableName = "memo")
data class MemoRow(@PrimaryKey val id: String, val text: String, val written: Long, val order: Long, val eventId: String?, val day: Long?) {
    fun memo() = Memo(id, text, LocalDate.ofEpochDay(written), order, eventId, day?.let(LocalDate::ofEpochDay))
}
fun Memo.row() = MemoRow(id, text, written.toEpochDay(), order, eventId, day?.toEpochDay())

/** 공책, 교재 이음 */
@Entity(tableName = "tie", indices = [Index("eventId"), Index("day"), Index("noteId")])
data class TieRow(@PrimaryKey val id: String, val noteId: String, val pageId: String?, val page: Int, val name: String, val textbook: Boolean, val order: Long, val eventId: String?, val day: Long?, val area: String? = null,
    /** 다른 문서나 노트에 이었으면 그 자리 */
    val toNote: String? = null, val toPageId: String? = null, @ColumnInfo(defaultValue = "0") val toPage: Int = 0, val toName: String? = null, @ColumnInfo(defaultValue = "0") val toTextbook: Boolean = false, val toArea: String? = null) {
    fun tie() = Tie(id, noteId, pageId, page, name, textbook, order, eventId, day?.let(LocalDate::ofEpochDay), area, toNote?.let { Place(it, toPageId, toPage, toName.orEmpty(), toTextbook, toArea) })
}
fun Tie.row() = TieRow(id, noteId, pageId, page, name, textbook, order, eventId, day?.toEpochDay(), area, to?.noteId, to?.pageId, to?.page ?: 0, to?.name, to?.textbook ?: false, to?.area)

/** 이음 판에서 카드와 선의 자리 */
@Entity(tableName = "board")
data class BoardRow(@PrimaryKey val eventId: String, val spots: String, val lines: String) {
    fun board(): Board = Board.read(eventId, spots, lines)
}
fun Board.row() = BoardRow(eventId, spotText(), lineText())

/** 할 일. 때는 '2026-12-24T14:00'처럼 적는다 */
@Entity(tableName = "todo", indices = [Index("day"), Index("done")])
data class TodoRow(@PrimaryKey val id: String, val name: String, val day: Long?, val time: Int?, val done: String?, val before: Int?, val again: String?, val loud: Boolean, val repeat: String, val order: Long, val source: String?) {
    fun todo() = Todo(id, name, day?.let(LocalDate::ofEpochDay), time, done?.let(LocalDateTime::parse), before, again?.let(LocalDateTime::parse), loud, TodoRepeat.entries.firstOrNull { it.name == repeat } ?: TodoRepeat.NONE, order, source)
}
fun Todo.row() = TodoRow(id, name, day?.toEpochDay(), time, done?.toString(), before, again?.toString(), loud, repeat.name, order, from)

/** 휴가, 대직, 출장처럼 근무표에 얹는 기록 */
@Entity(tableName = "work_record", indices = [Index("day")])
data class RecordRow(@PrimaryKey val id: String, val kind: String, val day: Long, val lastDay: Long, val name: String, val shift: String?, val other: Long?, val start: Int?, val end: Int?, val minutes: Int, val note: String) {
    fun record(): WorkRecord? = RecordKind.entries.firstOrNull { it.name == kind }?.let { WorkRecord(id, it, LocalDate.ofEpochDay(day), LocalDate.ofEpochDay(lastDay), name, shift?.let(Shift::decode), other?.let(LocalDate::ofEpochDay), start, end, minutes, note) }
}
fun WorkRecord.row() = RecordRow(id, kind.name, day.toEpochDay(), lastDay.toEpochDay(), name, shift?.encode(), other?.toEpochDay(), start, end, minutes, note)

fun Event.row() = EventRow(id, name, day.toEpochDay(), lastDay.toEpochDay(), start, end, allDay, color.name, reminder.name, dday, series, note, kr.itda.core.Flow.encode(steps))

/** 이음 하나. 판과 마인드맵은 [body]에 [kr.itda.core.Ieum.body]로 적는다. id가 "box"인 줄은 아직 판에 놓지 않고 모은 것이다 */
@Entity(tableName = "ieum")
data class IeumRow(@PrimaryKey val id: String, val name: String, val pinned: Boolean, val trashed: Long?, val made: Long, val touched: Long, val body: String) {
    fun ieum() = kr.itda.core.Ieum.read(id, name, body, pinned, trashed, made, touched)
}
fun kr.itda.core.Ieum.row() = IeumRow(id, name, pinned, trashed, made, touched, body())

/** 풍경첩의 한 곳. 앱에 든 명소는 [id]가 그림의 이름이고 가본 곳과 가고 싶은 곳만 적는다. 내가 넣은 명소는 [file]과 이름, 자리도 적는다 */
@Entity(tableName = "sight")
data class SightRow(@PrimaryKey val id: String, val been: Boolean = false, /** 가본 날. 적지 않았으면 비어 있다 */ val day: Long? = null, val want: Boolean = false, /** 왔다고 한 번 물었다 */ val asked: Boolean = false,
    val name: String? = null, val area: String? = null, val lat: Double? = null, val lon: Double? = null, /** 근처에 가면 이 그림을 보인다 */ val near: Boolean = false, val file: String? = null, /** 땅이 시작하는 높이 */ val line: Double? = null, val made: Long = 0, /** 우리 집처럼 늘 있는 곳. 왔는지 묻지 않고 가본 곳으로 세지 않는다 */ @ColumnInfo(defaultValue = "0") val quiet: Boolean = false, /** 사진으로 찾은 다녀온 날들. [kr.itda.core.readVisits] */ val days: String? = null,
    /** 대표 그림의 이름. 비면 정하지 않았다 */ val face: String? = null, /** 더 넣은 그림들. 앱의 명소는 내가 넣은 그림이 여기에만 든다. [kr.itda.data.Shelf] */ val pics: String? = null, /** 내 명소의 밤 그림 */ val dark: String? = null, /** 이 명소로 볼 둘레(km). 정하지 않았으면 비어 있다 */ val round: Double? = null,
    /** 앱에 든 명소를 내 명소에 담았다 */ @ColumnInfo(defaultValue = "0") val kept: Boolean = false, /** 한 줄 메모 */ val memo: String? = null, /** 뺀 그림의 이름. 한 줄에 하나다 */ val hid: String? = null)

/** 여행 하나. 들른 곳과 사진은 적지 않고 그날의 것을 보인다 */
@Entity(tableName = "trip")
data class TripRow(@PrimaryKey val id: String, val name: String, val day: Long, val lastDay: Long, val cover: String?, val made: Long, val region: String? = null) { fun trip() = kr.itda.core.Trip(id, name, day, lastDay, cover, made, region) }
fun kr.itda.core.Trip.row() = TripRow(id, name, day, lastDay, cover, made, region)

/** 모아 둔 링크. 제목과 주소만 적는다 */
@Entity(tableName = "link")
data class LinkRow(@PrimaryKey val id: String, val name: String, val url: String, val tag: String, val star: Boolean, val made: Long) { fun link() = kr.itda.core.Link(id, name, url, tag, star, made) }
fun kr.itda.core.Link.row() = LinkRow(id, name, url, tag, star, made)

class Whole(val events: List<EventRow>, val memos: List<MemoRow>, val ties: List<TieRow>, val boards: List<BoardRow>, val todos: List<TodoRow>, val records: List<RecordRow>, val urls: List<LinkRow>)

@Dao
interface EventDao {
    @Query("SELECT * FROM event ORDER BY day, start")
    fun all(): Flow<List<EventRow>>

    /** 화면에 보이는 것을 한꺼번에 읽는다 */
    @Transaction
    suspend fun whole() = Whole(all().first(), memos().first(), ties().first(), boards().first(), todos().first(), records().first(), urls().first())

    @Query("SELECT * FROM event WHERE reminder != 'NONE' AND day >= :from")
    fun reminders(from: Long): List<EventRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rows: List<EventRow>)

    @Query("DELETE FROM event WHERE id IN (:ids)")
    suspend fun remove(ids: List<String>)

    /** 넣기와 지우기를 한 번에 한다. 한꺼번에 많이 지워도 되도록 나눠서 지운다 */
    @Transaction
    suspend fun change(put: List<EventRow>, remove: List<String>, memos: List<MemoRow> = emptyList(), memosGone: List<String> = emptyList(), ties: List<TieRow> = emptyList(), tiesGone: List<String> = emptyList(), boards: List<BoardRow> = emptyList(),
        todos: List<TodoRow> = emptyList(), todosGone: List<String> = emptyList(), records: List<RecordRow> = emptyList(), recordsGone: List<String> = emptyList(), urls: List<LinkRow> = emptyList(), urlsGone: List<String> = emptyList()) {
        remove.chunked(500).forEach { remove(it) }
        put(put)
        memosGone.chunked(500).forEach { removeMemos(it) }
        putMemos(memos)
        tiesGone.chunked(500).forEach { removeTies(it) }
        putTies(ties)
        putBoards(boards)
        todosGone.chunked(500).forEach { removeTodos(it) }
        putTodos(todos)
        recordsGone.chunked(500).forEach { removeRecords(it) }
        putRecords(records)
        urlsGone.chunked(500).forEach { removeUrls(it) }
        putUrls(urls)
    }

    @Query("SELECT * FROM link")
    fun urls(): Flow<List<LinkRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putUrls(rows: List<LinkRow>)

    @Query("DELETE FROM link WHERE id IN (:ids)")
    suspend fun removeUrls(ids: List<String>)

    @Query("SELECT * FROM todo")
    fun todos(): Flow<List<TodoRow>>

    @Query("SELECT * FROM todo WHERE done IS NULL OR done >= :since")
    fun todoList(since: String): List<TodoRow>

    @Query("SELECT * FROM event WHERE lastDay >= :from AND day <= :to")
    fun eventList(from: Long, to: Long): List<EventRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putTodos(rows: List<TodoRow>)

    @Query("DELETE FROM todo WHERE id IN (:ids)")
    suspend fun removeTodos(ids: List<String>)

    @Query("SELECT * FROM work_record")
    fun records(): Flow<List<RecordRow>>

    @Query("SELECT * FROM work_record")
    fun recordList(): List<RecordRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putRecords(rows: List<RecordRow>)

    @Query("DELETE FROM work_record WHERE id IN (:ids)")
    suspend fun removeRecords(ids: List<String>)

    @Query("SELECT * FROM memo")
    fun memos(): Flow<List<MemoRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMemos(rows: List<MemoRow>)

    @Query("DELETE FROM memo WHERE id IN (:ids)")
    suspend fun removeMemos(ids: List<String>)

    @Query("SELECT * FROM tie")
    fun ties(): Flow<List<TieRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putTies(rows: List<TieRow>)

    @Query("DELETE FROM tie WHERE id IN (:ids)")
    suspend fun removeTies(ids: List<String>)

    /** 위젯의 하루 카드가 개수만 센다 */
    @Query("SELECT * FROM memo")
    fun memoList(): List<MemoRow>
    @Query("SELECT * FROM tie")
    fun tieList(): List<TieRow>

    @Query("SELECT DISTINCT noteId FROM tie")
    fun tiedNotes(): List<String>

    @Query("SELECT * FROM ieum")
    fun ieums(): Flow<List<IeumRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putIeums(rows: List<IeumRow>)

    @Query("DELETE FROM ieum WHERE id IN (:ids)")
    suspend fun removeIeums(ids: List<String>)

    @Transaction
    suspend fun changeIeums(put: List<IeumRow>, gone: List<String>) { if (gone.isNotEmpty()) removeIeums(gone); if (put.isNotEmpty()) putIeums(put) }

    @Query("SELECT * FROM sight")
    fun sights(): Flow<List<SightRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSights(rows: List<SightRow>)

    @Query("DELETE FROM sight WHERE id IN (:ids)")
    suspend fun removeSights(ids: List<String>)

    @Transaction
    suspend fun changeSights(put: List<SightRow>, gone: List<String>) { if (gone.isNotEmpty()) removeSights(gone); if (put.isNotEmpty()) putSights(put) }

    @Query("SELECT * FROM trip")
    fun trips(): Flow<List<TripRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putTrips(rows: List<TripRow>)

    @Query("DELETE FROM trip WHERE id IN (:ids)")
    suspend fun removeTrips(ids: List<String>)

    @Transaction
    suspend fun changeTrips(put: List<TripRow>, gone: List<String>) { if (gone.isNotEmpty()) removeTrips(gone); if (put.isNotEmpty()) putTrips(put) }

    @Query("SELECT * FROM board")
    fun boards(): Flow<List<BoardRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putBoards(rows: List<BoardRow>)

    /** 지운 일정의 판을 치운다. 되돌릴 수 없게 된 뒤(앱을 새로 열 때)에만 부른다 */
    @Query("DELETE FROM board WHERE eventId NOT IN (SELECT id FROM event) AND eventId NOT LIKE 'day:%'")
    suspend fun sweepBoards()
}

/** 2: 일정 옆 메모와 flow, 메모. 3: 공책과 교재 이음. 4: 교재 쪽의 한 부분. 5: 이음 판. 6: 할 일과 근무 기록. 7: 다른 문서나 노트에 이은 자리. 8: 이음 탭. 9: 풍경첩. 10: 여기는 묻지 않기. 11: 다녀온 날들과 여행. 12: 대표 그림, 내 명소의 여러 그림과 밤 그림과 둘레 */
@Database(entities = [EventRow::class, MemoRow::class, TieRow::class, BoardRow::class, TodoRow::class, RecordRow::class, IeumRow::class, SightRow::class, TripRow::class, LinkRow::class], version = 14, autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3), AutoMigration(3, 4), AutoMigration(4, 5), AutoMigration(5, 6), AutoMigration(6, 7), AutoMigration(7, 8), AutoMigration(8, 9), AutoMigration(9, 10), AutoMigration(10, 11), AutoMigration(11, 12), AutoMigration(12, 13), AutoMigration(13, 14)])
abstract class Store : RoomDatabase() {
    abstract fun events(): EventDao

    companion object {
        @Volatile private var one: Store? = null
        fun get(context: Context): Store = one ?: synchronized(this) {
            one ?: Room.databaseBuilder(context.applicationContext, Store::class.java, "itda.db").addCallback(kr.ocrnote.data.Journal.calendar).build().also { one = it }
        }
    }
}

/** 이어 둔 것을 Calendar, Note, Viewer에 보이는 방식 */
enum class TieWay { MARK, BODY, SIDE, OFF }
/** 화면 밝기 */
enum class Bright(val label: String) { AUTO("기기 따라"), LIGHT("밝게"), DARK("어둡게") }
/** 엄지 버튼의 자리. 기기마다 따로 둔다 */
enum class Thumb(val label: String) { RIGHT("오른쪽"), LEFT("왼쪽"), OFF("끄기") }

/** 인터넷에서 말을 찾는 곳 */
enum class Seek(val label: String, val home: String, val url: String) {
    NAVER("네이버", "https://m.naver.com", "https://m.search.naver.com/search.naver?query="), GOOGLE("구글", "https://www.google.com", "https://www.google.com/search?q="), DAUM("다음", "https://m.daum.net", "https://m.search.daum.net/search?q=")
}

/** 이음판 위의 도구 줄에 놓는 것 */
enum class BoardTool(val label: String) {
    PAD("낙서장"), PICK("고르기"), SORT("정렬"), FIND("카드 찾기"), WHOLE("한눈에 보기"), MAP("마인드맵"), PAN("판 더하기"), VIEW("보기만"), BIG("누르면 크게");
    companion object {
        val first = entries.map { it to true }
        fun write(l: List<Pair<BoardTool, Boolean>>) = l.joinToString(",") { (t, on) -> if (on) t.name else "-" + t.name }
        /** 모르는 이름은 버리고, 저장한 뒤에 새로 생긴 것은 뒤에 켜 둔다 */
        fun read(x: String?): List<Pair<BoardTool, Boolean>> { if (x == null) return first; val l = x.split(',').mapNotNull { n -> entries.firstOrNull { it.name == n.removePrefix("-") }?.let { it to !n.startsWith("-") } }.distinctBy { it.first }; return l + first.filter { (t, _) -> l.none { it.first == t } } }
    }
}

/** 이음 탭의 설정과, 이음을 다른 탭에 보이는 방식 */
data class TiePrefs(
    val cal: TieWay = TieWay.BODY, /** 할 일만 볼지, 이은 것을 모두 볼지 */ val calAll: Boolean = false,
    val note: TieWay = TieWay.SIDE, val noteAll: Boolean = false, val view: TieWay = TieWay.MARK, val viewAll: Boolean = false,
    val left: Boolean = false,
    /** 앱 안 브라우저. 사용자가 켜기 전에는 인터넷에 닿지 않는다 */ val web: Boolean = false,
    val mapFirst: Boolean = false, val apart: Boolean = true, /** 휴대폰에서 판을 늘 전체로 연다. 끄면 읽을 수 있는 크기로 연다 */ val fit: Boolean = false,
    /** 이음판에서 쓴 메모를 Home에도 보인다 */ val memoHome: Boolean = false,
    /** 태블릿에서 넣기 패널의 폭 */ val room: Int = 368,
    /** 이음판의 카드를 누르면 바로 크게 보인다. 끄면 고르기만 하고, 고른 카드를 한 번 더 눌러야 크게 보인다 */ val big: Boolean = true,
    /** 인터넷을 펴면 먼저 열 주소. 비면 빈 화면이다 */ val site: String = "", /** 주소가 아닌 말을 찾을 곳 */ val seek: Seek = Seek.NAVER,
    /** 이음판 위의 도구 줄을 펴 둘지. 정하기 전에는 넓은 화면에서만 편다 */ val tools: Boolean? = null,
    /** 도구 줄에 놓는 차례와 켜 둔 것 */ val kit: List<Pair<BoardTool, Boolean>> = BoardTool.first,
)

/** 캘린더 보기 설정 */
data class ViewPrefs(
    val show: Show = Show.ALL,
    val lines: Int = 2,
    val solid: Boolean = false,
    val past: Past = Past.FADE,
    val dutyText: Boolean = true,
    val mondayFirst: Boolean = false,
    /** 근무표. 비어 있으면 근무를 표시하지 않는다 */
    val plans: List<WorkPlan> = emptyList(),
    val turn: DutyTurn? = null,
    val threeDays: Boolean = true,
    val memos: Boolean = true,
    /** 이음을 꾹 누르는 안내를 보인 횟수 */
    val tieHints: Int = 0,
    /** 휴가 이름을 공무원 복무규정대로 고를지 */
    val official: Boolean = false,
    /** 사용자가 정한 줄임말. 처음에는 비어 있다 */
    val cuts: Map<String, String> = emptyMap(),
    /** 위젯에서 제목을 가린다 */
    val hideTitles: Boolean = false,
    /** 알림에서 마지막에 고른 미루기 */
    val later: Later = Later.FIVE,
    /** 근무 이름에 파스텔 바탕을 깔고 쉬는 날도 적는다 */
    val pastel: Boolean = false,
    /** 파스텔 바탕일 때 근무 이름 앞의 작은 그림 */
    val pictures: Boolean = false,
    /** 근무, 휴가, 할 일마다 고른 색. 앱과 위젯이 함께 쓴다 */
    val tints: Map<String, EventColor> = emptyMap(),
    val ties: TiePrefs = TiePrefs(),
    val bright: Bright = Bright.AUTO,
    val large: Boolean = false,
    /** 링크의 이름표. 차례가 색이다 */ val linkTags: List<String> = kr.itda.core.Links.TAGS,
    /** Home에 놓은 칸. 휴대폰처럼 좁을 때와 넓을 때가 따로다. 기기끼리 맞추지 않는다 */
    val homePhone: HomeLay = HomeKind.MIX.lay(false), val homeWide: HomeLay = HomeKind.MIX.lay(true),
    /** 메인탭을 놓는 차례. 숫자는 Home 0, Calendar 1, Note 2, Viewer 3, 이음 4로 바뀌지 않는다 */
    val order: List<Int> = TABS,
    /** 달력에 작게 적는 날. 공휴일은 여기에 없고 늘 보인다 */
    val almanac: Set<kr.itda.core.Almanac> = kr.itda.core.Almanac.first,
    val thumb: Thumb = Thumb.RIGHT,
    /** Home에 걸어 둔 명소. 비면 보는 동네의 풍경이다 */ val hung: String = "",
    /** 시도 고르기에서 광주와 전남을 하나로 묶는다 */ val joined: Boolean = false,
    /** 풍경첩을 지도로 본다. 마지막에 본 쪽이 먼저 열린다 */ val charted: Boolean = false, /** 그림 없는 명소도 보인다 */ val bare: Boolean = false,
) {

    companion object {
        val TABS = listOf(0, 1, 2, 3, 4)
        /** 저장된 차례. 빠지거나 겹친 것이 있으면 처음 차례로 돌아간다 */
        fun order(x: String?) = x?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.sorted() == TABS } ?: TABS
        private fun file(c: Context) = c.getSharedPreferences("view", Context.MODE_PRIVATE)
        /** 아직 꾸미지 않았으면 복합파. 0.1.77까지 설정에서 끈 칸은 빼 둔다 */
        private fun android.content.SharedPreferences.home(wide: Boolean): HomeLay = HomeLay.read(getString(if (wide) "homeWide" else "homePhone", null), wide) ?: getString("homeOff", "")!!.split(',').mapNotNull { n -> HomePart.entries.firstOrNull { it.name == n } }.fold(HomeKind.MIX.lay(wide)) { l, x -> l.drop(x) }
        /** 백업에 넣을 설정. 이 기기에서 보던 쪽과 안내 횟수는 뺀다 */
        fun dump(c: Context) = org.json.JSONObject().apply { file(c).all.filterKeys { it !in HERE }.forEach { (k, v) -> put(k, v) } }
        fun fill(c: Context, x: org.json.JSONObject) {
            val e = file(c).edit(); file(c).all.keys.filter { it !in HERE }.forEach(e::remove)
            x.keys().forEach { k -> if (k !in HERE) when (val v = x.get(k)) { is Boolean -> e.putBoolean(k, v); is Int -> if (k == "duty") e.putLong(k, v.toLong()) else e.putInt(k, v); is Long -> e.putLong(k, v); is String -> e.putString(k, v) } }
            check(e.commit())
        }
        private val HERE = setOf("homeNotes", "homeTies", "tieHints", "ieWeb", "thumb", "charted", "bare")
        fun load(c: Context): ViewPrefs = file(c).run {
            ViewPrefs(
                Show.entries.getOrElse(getInt("show", 0)) { Show.ALL }, getInt("lines", 2), getBoolean("solid", false),
                Past.entries.getOrElse(getInt("past", 0)) { Past.FADE }, getBoolean("dutyText", true), getBoolean("monday", false),
                // 0.1.9까지는 주간근무인 날 하루만 적어 두었다
                getString("plans", null)?.split('\n')?.mapNotNull(WorkPlan::decode) ?: if (contains("duty")) listOf(threeTwo(LocalDate.ofEpochDay(getLong("duty", 0)))) else emptyList(),
                getString("turn", null)?.let(DutyTurn::decode), getBoolean("three", true), getBoolean("memos", true), getInt("tieHints", 0),
                getBoolean("official", false), getString("cuts", "")!!.split('\n').mapNotNull { it.split('\t').takeIf { l -> l.size == 2 } }.associate { it[0] to it[1] }, getBoolean("hideTitles", false),
                Later.entries.getOrElse(getInt("later", 0)) { Later.FIVE },
                getBoolean("pastel", false), getBoolean("pictures", false), Tints.decode(getString("tints", "")!!),
                TiePrefs().let { d ->
                    fun way(k: String, x: TieWay) = getString(k, null)?.let { n -> TieWay.entries.firstOrNull { it.name == n } } ?: x
                    TiePrefs(way("tieCal", d.cal), getBoolean("tieCalAll", d.calAll), way("tieNote", d.note), getBoolean("tieNoteAll", d.noteAll), way("tieView", d.view), getBoolean("tieViewAll", d.viewAll),
                        getBoolean("ieLeft", d.left), getBoolean("ieWeb", d.web), getBoolean("ieMap", d.mapFirst), getBoolean("ieApart", d.apart), getBoolean("ieWhole", d.fit), getBoolean("ieMemoHome", d.memoHome), getInt("ieRoom", d.room), getBoolean("ieBig", d.big),
                        getString("ieSite", d.site)!!, Seek.entries.firstOrNull { it.name == getString("ieSeek", null) } ?: d.seek, if (contains("ieTools")) getBoolean("ieTools", true) else null, BoardTool.read(getString("ieKit", null)))
                },
                Bright.entries.firstOrNull { it.name == getString("bright", null) } ?: Bright.AUTO, getBoolean("large", false),
                getString("linkTags", null)?.split("\n")?.filter { it.isNotBlank() }?.distinct() ?: kr.itda.core.Links.TAGS,
                home(false), home(true),
                order(getString("tabs", null)), kr.itda.core.Almanac.read(getString("almanac", null)), Thumb.entries.firstOrNull { it.name == getString("thumb", null) } ?: Thumb.RIGHT, getString("hung", "")!!, getBoolean("joined", false), getBoolean("charted", false), getBoolean("bare", false),
            )
        }
    }

    fun save(c: Context) = file(c).edit().apply {
        putInt("show", show.ordinal); putInt("lines", lines); putBoolean("solid", solid); putInt("past", past.ordinal)
        putBoolean("dutyText", dutyText); putBoolean("monday", mondayFirst); putBoolean("three", threeDays); putBoolean("memos", memos); putInt("tieHints", tieHints)
        putString("plans", plans.joinToString("\n") { it.encode() }); if (turn != null) putString("turn", turn.encode()) else remove("turn")
        putBoolean("official", official); putString("cuts", cuts.entries.joinToString("\n") { "${it.key}\t${it.value}" }); putBoolean("hideTitles", hideTitles); putInt("later", later.ordinal)
        putBoolean("pastel", pastel); putBoolean("pictures", pictures); putString("tints", Tints.encode(tints))
        ties.let { t -> putString("tieCal", t.cal.name); putBoolean("tieCalAll", t.calAll); putString("tieNote", t.note.name); putBoolean("tieNoteAll", t.noteAll); putString("tieView", t.view.name); putBoolean("tieViewAll", t.viewAll)
            remove("iePanel"); putBoolean("ieLeft", t.left); putBoolean("ieWeb", t.web); putBoolean("ieMap", t.mapFirst); putBoolean("ieApart", t.apart); putBoolean("ieWhole", t.fit); putBoolean("ieMemoHome", t.memoHome); remove("ieBrowser"); putInt("ieRoom", t.room); putBoolean("ieBig", t.big); putString("ieSite", t.site); putString("ieSeek", t.seek.name); if (t.tools == null) remove("ieTools") else putBoolean("ieTools", t.tools); putString("ieKit", BoardTool.write(t.kit)) }
        putString("bright", bright.name); putBoolean("large", large); putString("linkTags", linkTags.joinToString("\n")); putString("homePhone", homePhone.text()); putString("homeWide", homeWide.text()); putString("tabs", order.joinToString(",")); putString("almanac", kr.itda.core.Almanac.write(almanac)); putString("thumb", thumb.name); putString("hung", hung); putBoolean("joined", joined); putBoolean("charted", charted); putBoolean("bare", bare)
    }.apply()
}
