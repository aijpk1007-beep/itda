package kr.itda.data

import android.content.Context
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
import kr.itda.core.Event
import kr.itda.core.EventColor
import kr.itda.core.Past
import kr.itda.core.Reminder
import kr.itda.core.ShiftCycle
import kr.itda.core.Show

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
) {
    fun event() = Event(
        id, name, LocalDate.ofEpochDay(day), start, end, allDay, LocalDate.ofEpochDay(lastDay),
        EventColor.entries.firstOrNull { it.name == color } ?: EventColor.HOME,
        Reminder.entries.firstOrNull { it.name == reminder } ?: Reminder.NONE, dday, series,
    )
}

fun Event.row() = EventRow(id, name, day.toEpochDay(), lastDay.toEpochDay(), start, end, allDay, color.name, reminder.name, dday, series)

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
    suspend fun change(put: List<EventRow>, remove: List<String>) {
        remove.chunked(500).forEach { remove(it) }
        put(put)
    }
}

@Database(entities = [EventRow::class], version = 1)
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
) {
    val cycle: ShiftCycle? get() = dutyAnchor?.let(::ShiftCycle)

    companion object {
        private fun file(c: Context) = c.getSharedPreferences("view", Context.MODE_PRIVATE)
        fun load(c: Context): ViewPrefs = file(c).run {
            ViewPrefs(
                Show.entries.getOrElse(getInt("show", 0)) { Show.ALL }, getInt("lines", 2), getBoolean("solid", false),
                Past.entries.getOrElse(getInt("past", 0)) { Past.FADE }, getBoolean("dutyText", true), getBoolean("monday", false),
                if (contains("duty")) LocalDate.ofEpochDay(getLong("duty", 0)) else null, getBoolean("three", true),
            )
        }
    }

    fun save(c: Context) = file(c).edit().apply {
        putInt("show", show.ordinal); putInt("lines", lines); putBoolean("solid", solid); putInt("past", past.ordinal)
        putBoolean("dutyText", dutyText); putBoolean("monday", mondayFirst); putBoolean("three", threeDays)
        if (dutyAnchor != null) putLong("duty", dutyAnchor.toEpochDay()) else remove("duty")
    }.apply()
}
