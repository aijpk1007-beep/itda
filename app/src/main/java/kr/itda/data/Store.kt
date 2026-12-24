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
import kr.itda.core.Board
import kr.itda.core.Event
import kr.itda.core.EventColor
import kr.itda.core.Memo
import kr.itda.core.Past
import kr.itda.core.Reminder
import kr.itda.core.ShiftCycle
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
        EventColor.entries.firstOrNull { it.name == color } ?: EventColor.HOME,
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
data class TieRow(@PrimaryKey val id: String, val noteId: String, val pageId: String?, val page: Int, val name: String, val textbook: Boolean, val order: Long, val eventId: String?, val day: Long?, val area: String? = null) {
    fun tie() = Tie(id, noteId, pageId, page, name, textbook, order, eventId, day?.let(LocalDate::ofEpochDay), area)
}
fun Tie.row() = TieRow(id, noteId, pageId, page, name, textbook, order, eventId, day?.toEpochDay(), area)

/** 이음 판에서 카드와 선의 자리 */
@Entity(tableName = "board")
data class BoardRow(@PrimaryKey val eventId: String, val spots: String, val lines: String) {
    fun board(): Board = Board.read(eventId, spots, lines)
}
fun Board.row() = BoardRow(eventId, spotText(), lineText())

fun Event.row() = EventRow(id, name, day.toEpochDay(), lastDay.toEpochDay(), start, end, allDay, color.name, reminder.name, dday, series, note, kr.itda.core.Flow.encode(steps))

@Dao
interface EventDao {
    @Query("SELECT * FROM event ORDER BY day, start")
    fun all(): Flow<List<EventRow>>

    @Query("SELECT * FROM event WHERE reminder != 'NONE' AND day >= :from")
    fun reminders(from: Long): List<EventRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rows: List<EventRow>)

    @Query("DELETE FROM event WHERE id IN (:ids)")
    suspend fun remove(ids: List<String>)

    /** 넣기와 지우기를 한 번에 한다. 한꺼번에 많이 지워도 되도록 나눠서 지운다 */
    @Transaction
    suspend fun change(put: List<EventRow>, remove: List<String>, memos: List<MemoRow> = emptyList(), memosGone: List<String> = emptyList(), ties: List<TieRow> = emptyList(), tiesGone: List<String> = emptyList(), boards: List<BoardRow> = emptyList()) {
        remove.chunked(500).forEach { remove(it) }
        put(put)
        memosGone.chunked(500).forEach { removeMemos(it) }
        putMemos(memos)
        tiesGone.chunked(500).forEach { removeTies(it) }
        putTies(ties)
        putBoards(boards)
    }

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

    @Query("SELECT DISTINCT noteId FROM tie")
    fun tiedNotes(): List<String>

    @Query("SELECT * FROM board")
    fun boards(): Flow<List<BoardRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putBoards(rows: List<BoardRow>)

    /** 지운 일정의 판을 치운다. 되돌릴 수 없게 된 뒤(앱을 새로 열 때)에만 부른다 */
    @Query("DELETE FROM board WHERE eventId NOT IN (SELECT id FROM event)")
    suspend fun sweepBoards()
}

/** 2: 일정 옆 메모와 flow, 메모. 3: 공책과 교재 이음. 4: 교재 쪽의 한 부분. 5: 이음 판 */
@Database(entities = [EventRow::class, MemoRow::class, TieRow::class, BoardRow::class], version = 5, autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3), AutoMigration(3, 4), AutoMigration(4, 5)])
abstract class Store : RoomDatabase() {
    abstract fun events(): EventDao

    companion object {
        @Volatile private var one: Store? = null
        fun get(context: Context): Store = one ?: synchronized(this) {
            one ?: Room.databaseBuilder(context.applicationContext, Store::class.java, "itda.db").build().also { one = it }
        }
    }
}

/** 캘린더 보기 설정 */
data class ViewPrefs(
    val show: Show = Show.ALL,
    val lines: Int = 2,
    val solid: Boolean = false,
    val past: Past = Past.FADE,
    val dutyText: Boolean = true,
    val mondayFirst: Boolean = false,
    /** 주간근무인 날 하루. 없으면 근무를 표시하지 않는다 */
    val dutyAnchor: LocalDate? = null,
    val threeDays: Boolean = true,
    val memos: Boolean = true,
    /** Home에서 마지막에 보던 쪽 */
    val homeNotes: Boolean = false,
    /** 이음을 꾹 누르는 안내를 보인 횟수 */
    val tieHints: Int = 0,
) {
    val cycle: ShiftCycle? get() = dutyAnchor?.let(::ShiftCycle)

    companion object {
        private fun file(c: Context) = c.getSharedPreferences("view", Context.MODE_PRIVATE)
        fun load(c: Context): ViewPrefs = file(c).run {
            ViewPrefs(
                Show.entries.getOrElse(getInt("show", 0)) { Show.ALL }, getInt("lines", 2), getBoolean("solid", false),
                Past.entries.getOrElse(getInt("past", 0)) { Past.FADE }, getBoolean("dutyText", true), getBoolean("monday", false),
                if (contains("duty")) LocalDate.ofEpochDay(getLong("duty", 0)) else null, getBoolean("three", true), getBoolean("memos", true), getBoolean("homeNotes", false), getInt("tieHints", 0),
            )
        }
    }

    fun save(c: Context) = file(c).edit().apply {
        putInt("show", show.ordinal); putInt("lines", lines); putBoolean("solid", solid); putInt("past", past.ordinal)
        putBoolean("dutyText", dutyText); putBoolean("monday", mondayFirst); putBoolean("three", threeDays); putBoolean("memos", memos); putBoolean("homeNotes", homeNotes); putInt("tieHints", tieHints)
        if (dutyAnchor != null) putLong("duty", dutyAnchor.toEpochDay()) else remove("duty")
    }.apply()
}
