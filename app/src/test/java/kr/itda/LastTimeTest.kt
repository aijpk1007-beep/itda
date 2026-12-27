package kr.itda

import androidx.compose.ui.test.performScrollTo
import kr.itda.ui.cal.before
import kr.itda.ui.cal.bring
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.YearMonth
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.itda.core.Show
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w390dp-h800dp-port-420dpi"
private const val TABLET = "w1280dp-h800dp-land-320dpi"
private const val UPRIGHT = "w800dp-h1280dp-port-320dpi"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class LastTimeTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun open(s: CalState = Sample.state(), dark: Boolean = false, tab: Int = 1): CalState {
        c.setContent { ItdaTheme(dark) { App(s) { s.now } } }
        s.tab = tab; c.waitForIdle(); return s
    }
    private fun shot(name: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun tapText(t: String) { c.onNodeWithText(t).performClick(); c.waitForIdle() }
    private fun tapLabel(t: String) { c.onNodeWithContentDescription(t).performClick(); c.waitForIdle() }

    private fun past(): CalState = Sample.state().also { s -> val d = Sample.events.first { it.id == "d" }; fun at(id: String, m: Int, day: Int, note: String) = d.copy(id = id, day = LocalDate.of(2026, m, day), lastDay = LocalDate.of(2026, m, day), note = note, steps = emptyList())
        s.events = s.events.map { if (it.id == "d") it.copy(note = "") else it } + at("p1", 11, 24, "2번 차단기가 뜨거움. 다음에 꼭 다시 볼 것") + at("p2", 10, 27, "누름 단추 하나 바꿈. 남은 부품 두 개") + at("p3", 9, 22, "") + at("later", 12, 29, "아직 오지 않은 날")
        s.memos = s.memos + kr.itda.core.Memo("pm", "1번 1.2MΩ\n2번 0.8MΩ", LocalDate.of(2026, 11, 24), 1, eventId = "p1") }

    @Test fun `지난번 기록을 보고 메모를 옮긴다`() {
        val s = past(); assertEquals(listOf("p1", "p2"), s.before(s.event("d")!!).map { it.id })
        open(s); s.openDay(s.today, true); s.open(s.event("d")!!); c.waitForIdle(); shot("m33-last")
        tapText("지난번 11월 24일"); shot("m33-last-open"); tapText("10월 27일"); c.onNodeWithText("누름 단추 하나 바꿈. 남은 부품 두 개").assertExists()
        tapText("11월 24일"); c.onNodeWithText("오늘 메모로").performScrollTo(); tapText("오늘 메모로"); assertEquals("2번 차단기가 뜨거움. 다음에 꼭 다시 볼 것", s.event("d")!!.note); shot("m33-last-memo")
        s.bring(s.event("p1")!!, s.event("d")!!); assertEquals("이미 오늘 메모에 있어요", s.notice!!.text)
        s.bring(s.event("p2")!!, s.event("d")!!); assertEquals("2번 차단기가 뜨거움. 다음에 꼭 다시 볼 것 · 누름 단추 하나 바꿈. 남은 부품 두 개", s.event("d")!!.note); s.notice!!.undo!!(); assertEquals(false, "누름" in s.event("d")!!.note); assertEquals("누름 단추 하나 바꿈. 남은 부품 두 개", s.event("p2")!!.note)
        c.waitForIdle(); c.onNodeWithText("그날 보기").performScrollTo(); tapText("그날 보기"); assertEquals(LocalDate.of(2026, 11, 24), s.day); shot("m33-last-day")
    }
    @Test fun `이름이 바뀌거나 남은 것이 없으면 나오지 않는다`() {
        val s = past(); s.events = s.events.map { if (it.id == "d") it.copy(name = "다른 점검") else it }; assertEquals(0, s.before(s.event("d")!!).size); assertEquals(0, s.before(s.event("e")!!).size)
        s.events = s.events.map { if (it.id == "d" || it.id == "p2") it.copy(series = "r") else it }; assertEquals(listOf("p2"), s.before(s.event("d")!!).map { it.id })
    }
    @Test @Config(qualifiers = TABLET) fun `태블릿에서 지난번 기록`() { val s = past(); open(s); s.openDay(s.today, false); s.open(s.event("d")!!); c.waitForIdle(); tapText("지난번 11월 24일"); shot("m33t-last") }
}
