package kr.itda

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kr.itda.core.Step
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 휴대폰 달력 흉내. 예시 일정이고, 쓰려고 하면 시험이 실패한다 */
class FakeCalendar : ContentProvider() {
    class Row(val id: Long, val book: Long, val name: String, val a: LocalDateTime, val b: LocalDateTime, val all: Boolean = false, val rule: String? = null, val place: String = "", val canceled: Boolean = false)
    companion object { var rows = emptyList<Row>() }
    override fun onCreate() = true
    override fun query(uri: Uri, want: Array<out String>?, w: String?, a: Array<out String>?, s: String?) = MatrixCursor(want!!).also { m ->
        if (uri.path!!.startsWith("/calendars")) listOf(listOf(1L, "내 캘린더", "이 휴대폰", 0x3366cc, "me"), listOf(2L, "대한민국의 휴일", "예시 계정", 0xcc3333, "ko.south_korea#holiday@group.v.calendar.google.com"), listOf(3L, "법정기념일", "이 휴대폰", 0x999999, "me"), listOf(4L, "24절기", "이 휴대폰", 0x999999, "me"), listOf(5L, "공용", "예시 계정", 0x33aa66, "team")).forEach { m.addRow(it) }
        else { val (from, to) = uri.pathSegments.takeLast(2).map { it.toLong() }
            for (r in rows) { val z = if (r.all) ZoneOffset.UTC else ZoneId.systemDefault(); val x = r.a.atZone(z).toInstant().toEpochMilli(); val y = r.b.atZone(z).toInstant().toEpochMilli()
                if (y >= from && x <= to) m.addRow(want.map { when (it) { "event_id" -> r.id; "title" -> r.name; "begin" -> x; "end" -> y; "allDay" -> if (r.all) 1 else 0; "rrule" -> r.rule; "eventLocation" -> r.place; "calendar_id" -> r.book; "eventStatus" -> if (r.canceled) 2 else 1; "selfAttendeeStatus" -> 0; "rdate" -> null; else -> error(it) } }) } }
    }
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, v: ContentValues?) = throw AssertionError("쓰지 않는다")
    override fun delete(uri: Uri, w: String?, a: Array<out String>?) = throw AssertionError("쓰지 않는다")
    override fun update(uri: Uri, v: ContentValues?, w: String?, a: Array<out String>?) = throw AssertionError("쓰지 않는다")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class PhoneCalTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun settle() { repeat(12) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun hit(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun says(t: String) = c.waitUntil(15000) { c.waitForIdle(); c.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
    private val d = LocalDate.of(2026, 12, 24)
    private fun open(): CalState {
        Robolectric.buildContentProvider(FakeCalendar::class.java).create(CalendarContract.AUTHORITY)
        FakeCalendar.rows = listOf(FakeCalendar.Row(1, 1, "치과", d.atTime(15, 0), d.atTime(16, 0), place = "역 앞"), FakeCalendar.Row(2, 1, "가족 모임", d.atStartOfDay(), d.plusDays(2).atStartOfDay(), true),
            FakeCalendar.Row(3, 1, "운동", d.atTime(7, 0), d.atTime(8, 0), rule = "FREQ=WEEKLY"), FakeCalendar.Row(3, 1, "운동", d.plusDays(7).atTime(7, 0), d.plusDays(7).atTime(8, 0), rule = "FREQ=WEEKLY"),
            FakeCalendar.Row(4, 2, "성탄절", d.plusDays(1).atStartOfDay(), d.plusDays(2).atStartOfDay(), true), FakeCalendar.Row(5, 1, "없앤 약속", d.atTime(9, 0), d.atTime(10, 0), canceled = true))
        val s = Sample.state(); c.setContent { ItdaTheme { App(s) { s.now } } }; s.tab = 1; settle(); return s
    }
    private fun mine(s: CalState) = s.events.filter { it.id.startsWith("cal:") }.sortedBy { it.id }

    @Test fun `허용을 받고 골라서 가져온다`() {
        val s = open(); c.runOnIdle { s.sheet = Sheet.PhoneCal }; shot("pc-ask"); c.onNodeWithText("달력 읽기 허용하기").assertExists(); c.onNodeWithText("내 캘린더").assertDoesNotExist()
        c.runOnIdle { s.sheet = null }; settle(); Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.READ_CALENDAR)
        c.runOnIdle { s.sheet = Sheet.PhoneCal }; says("새 일정 4개"); shot("pc-pick")
        // 전체 선택은 공휴일과 절기 달력을 건드리지 않는다. 고른 것이 없으면 가져오기가 흐려진다
        c.onNodeWithText("5개 중 2개").assertExists(); c.onAllNodes(hasText("it:da 설정에서 켤 수 있어요")).assertCountEquals(2); hit("전체 선택"); says("가져올 달력을 골라 주세요."); c.onNodeWithText("5개 중 0개").assertExists(); c.onNode(hasText("가져오기") and !hasScrollAction()).assertIsNotEnabled(); shot("pc-none"); hit("전체 선택"); says("새 일정 4개"); hit("가져오기")
        assertEquals(listOf("cal:1", "cal:2", "cal:3:2026-12-24", "cal:3:2026-12-31"), mine(s).map { it.id }); assertEquals(d.plusDays(1), mine(s)[1].lastDay); assertEquals("역 앞", mine(s)[0].note); shot("pc-done")
        // 다시 열면 넣을 것이 없다
        c.runOnIdle { s.sheet = Sheet.PhoneCal }; says("이미 모두 들어 있어요."); c.runOnIdle { s.sheet = null }; settle()
        // 휴대폰에서 옮기고 지운 것이 따라온다. flow를 넣은 것은 남는다
        c.runOnIdle { s.change("", mine(s)[1].copy(steps = listOf(Step("선물")))) }; settle()
        FakeCalendar.rows = listOf(FakeCalendar.Row(1, 1, "치과", d.atTime(17, 0), d.atTime(18, 0), place = "역 앞"), FakeCalendar.rows[2])
        c.runOnIdle { s.sheet = Sheet.PhoneCal }; says("바뀐 일정 1개, 휴대폰에서 없어진 일정 1개"); shot("pc-again"); hit("가져오기")
        assertEquals(listOf("cal:1", "cal:2", "cal:3:2026-12-24"), mine(s).map { it.id }); assertEquals(1020, mine(s)[0].start)
        c.runOnIdle { s.notice!!.undo!!() }; settle(); assertEquals(4, mine(s).size); assertEquals(900, mine(s)[0].start)
        c.runOnIdle { s.sheet = Sheet.PhoneCal }; says("바뀐 일정 1개, 휴대폰에서 없어진 일정 1개"); hit("가져오기")
        // it:da에서 지운 것은 묻지 않고 다시 넣지 않는다
        c.runOnIdle { s.delete(mine(s).take(1)) }; settle(); c.runOnIdle { s.sheet = Sheet.PhoneCal }; says("전에 it:da에서 지운 1개는 넣지 않아요"); hit("다시 넣기"); says("새 일정 1개"); shot("pc-back")
    }
}
