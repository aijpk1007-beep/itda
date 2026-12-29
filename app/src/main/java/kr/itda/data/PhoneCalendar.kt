package kr.itda.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.core.Event
import kr.itda.core.PhoneCal
import kr.itda.core.PhoneEvent
import org.json.JSONObject

/** 휴대폰에 있는 달력 하나. 삼성 캘린더의 내 캘린더, 구글 계정의 달력 등이다 */
class PhoneBook(val id: Long, val name: String, val account: String, val color: Int, /** 공휴일, 기념일, 절기 달력. it:da가 스스로 적으니 처음에는 고르지 않고 전체 선택에도 넣지 않는다 */ val ready: Ready? = null)
/** it:da가 이미 갖고 있는 날의 갈래 */
enum class Ready(val say: String) { HOLIDAY("공휴일은 it:da에 이미 있어요"), DAYS("it:da 설정에서 켤 수 있어요"), TERMS("it:da 설정에서 켤 수 있어요");
    companion object {
        fun of(name: String, owner: String): Ready? { val n = name.replace(" ", ""); return when { "기념일" in n && "생일" !in n -> DAYS; "절기" in n -> TERMS; "공휴일" in n || "holiday" in n.lowercase() || "holiday" in owner.lowercase() -> HOLIDAY; else -> null } }
    }
}

/** 휴대폰 달력을 읽는다. 쓰지 않고, 읽은 것은 가져오기를 눌러야 it:da의 일정이 된다 */
class PhoneCalendar(private val context: Context) {
    private val prefs = context.getSharedPreferences("phonecal", 0)
    fun allowed() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    suspend fun books(): List<PhoneBook> = withContext(Dispatchers.IO) {
        val l = ArrayList<PhoneBook>()
        context.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.OWNER_ACCOUNT), null, null, Calendars._ID)?.use { c ->
            while (c.moveToNext()) { val name = c.getString(1).orEmpty().ifBlank { "이름 없는 달력" }; val owner = c.getString(4).orEmpty()
                l += PhoneBook(c.getLong(0), name, c.getString(2).orEmpty(), c.getInt(3), Ready.of(name, owner)) }
        }
        l
    }

    suspend fun events(books: Set<Long>, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Event> = withContext(Dispatchers.IO) {
        if (books.isEmpty()) return@withContext emptyList(); val l = ArrayList<Event>()
        val uri = Instances.CONTENT_URI.buildUpon().let { ContentUris.appendId(it, from.atStartOfDay(zone).toInstant().toEpochMilli()); ContentUris.appendId(it, to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1); it.build() }
        context.contentResolver.query(uri, arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.RRULE, Instances.RDATE, Instances.EVENT_LOCATION, Instances.CALENDAR_ID, Instances.STATUS, Instances.SELF_ATTENDEE_STATUS), null, null, Instances.BEGIN)?.use { c ->
            while (c.moveToNext()) {
                if (c.getLong(8) !in books || !c.isNull(9) && c.getInt(9) == Instances.STATUS_CANCELED || c.getInt(10) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                l += PhoneCal.event(PhoneEvent(c.getLong(0), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3), c.getInt(4) == 1, !c.getString(5).isNullOrEmpty() || !c.getString(6).isNullOrEmpty(), c.getString(7).orEmpty()), zone)
            }
        }
        // 하루 종일 일정은 표준시로 적혀 있어 앞뒤 날의 것이 섞여 나온다
        val m = mark; l.filter { it.lastDay >= from && it.day <= to }.map { e -> e.copy(id = PhoneCal.own(e.id, m), series = e.series?.let { PhoneCal.own(it, m) }) }
    }

    /** 고른 달력. 아직 고르지 않았으면 없다 */
    var chosen: Set<Long>?
        get() = prefs.getStringSet("books", null)?.mapNotNullTo(HashSet()) { it.toLongOrNull() }
        set(v) = prefs.edit().putStringSet("books", v?.mapTo(HashSet()) { it.toString() }).apply()
    /** 동기화하는 기기의 표. 동기화한 적이 없으면 비어 있다 */
    var mark: String
        get() = prefs.getString("mark", "")!!
        set(v) { check(prefs.edit().putString("mark", v).commit()) }
    /** 지난번에 가져온 모습 */
    var known: Map<String, String>
        get() = runCatching { JSONObject(prefs.getString("known", "{}")!!).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
        set(v) = prefs.edit().putString("known", JSONObject(v).toString()).apply()
}
