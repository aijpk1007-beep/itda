package kr.itda

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.semantics.SemanticsActions
import android.app.Application
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import kr.itda.core.Todo
import kr.itda.data.Store
import kr.itda.data.row
import kr.itda.widget.SmallActivity
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 위젯과 알림에서 뜨는 작은 창 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h800dp-port-420dpi")
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SmallTest {
    /** 자료를 읽은 뒤쪽 스레드에서 시험 도구가 화면을 그리지 않게 줄을 세운다 */
    @get:Rule val c = createEmptyComposeRule(kotlinx.coroutines.test.StandardTestDispatcher())
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @Before fun allow() = shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    @After fun close() { Store.get(app).close(); Store::class.java.getDeclaredField("one").run { isAccessible = true; set(null, null) } }
    private fun todos(): List<Todo> { var l = emptyList<Todo>(); Thread { l = Store.get(app).events().todoList("2000-01-01T00:00").map { it.todo() } }.run { start(); join() }; return l }
    private fun open(what: String, id: String, f: () -> Unit) = ActivityScenario.launch<SmallActivity>(SmallActivity.intent(app, what, id)).use { f() }
    private fun see(t: String) = c.waitUntil(8000) { c.onAllNodes(hasText(t)).fetchSemanticsNodes().isNotEmpty() }
    private fun saved(ok: (List<Todo>) -> Boolean) { repeat(100) { if (ok(todos())) return; Thread.sleep(30) }; assertTrue("${todos()}", ok(todos())) }
    private fun put() = runBlocking(kotlinx.coroutines.Dispatchers.IO) { Store.get(app).events().change(emptyList(), emptyList(), todos = listOf(Todo("a", "출근 준비", LocalDate.now(), 430, loud = true).row())) }

    @Test fun `위젯에서 할 일을 적는다`() = open("add", "") {
        see("넣기"); c.onNode(hasSetTextAction()).performTextInput("내일 9시 세차"); c.onNodeWithText("넣기").performClick()
        saved { l -> l.singleOrNull()?.let { it.name == "세차" && it.day == LocalDate.now().plusDays(1) && it.time == 540 } == true }
    }
    @Test fun `위젯에서 날짜를 누르면 하루 카드가 뜬다`() { put(); open("day", "0 ${LocalDate.now()}") {
        see("출근 준비"); c.onNodeWithText("앱에서 보기").assertExists()
        c.onNodeWithContentDescription("출근 준비 완료").performClick(); saved { it.single { t -> t.id == "a" }.done != null }
        c.waitUntil(8000) { c.onAllNodes(hasContentDescription("출근 준비 완료 취소")).fetchSemanticsNodes().isNotEmpty() }
        c.onNode(hasSetTextAction()).performTextInput("3시 필터 주문"); c.waitForIdle(); c.onNodeWithText("오전").assertExists(); c.onNodeWithText("오후").assertExists()
        c.onNodeWithContentDescription("넣기").performClick(); saved { l -> l.any { it.name == "필터 주문" && it.time == 900 && it.day == LocalDate.now() } }; see("필터 주문")
        c.onNode(hasSetTextAction()).performTextInput("장보기"); c.waitForIdle(); c.onNodeWithContentDescription("넣기").performClick(); saved { l -> l.any { it.name == "장보기" && it.time == null && it.day == LocalDate.now() } }
    } }
    @Test fun `알림을 다른 시간으로 미룬다`() { put(); open("later", "a") { see("30분 뒤"); c.onNodeWithText("30분 뒤").performClick(); saved { l -> l.single().again?.let { it > LocalDateTime.now().plusMinutes(28) } == true } } }
    @Test fun `다시 알릴 시각을 휠로 고른다`() { put(); open("later", "a") { see("직접"); c.onNodeWithText("직접").performClick(); c.waitForIdle(); c.onNodeWithContentDescription("시각 시").assertExists(); c.onNodeWithContentDescription("시각 분").performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }; c.waitForIdle(); c.onNodeWithContentDescription("시각 분").assert(hasStateDescription("35")); c.onNode(hasContentDescription(":35", substring = true)).assertExists() } }
    @Test fun `크게 울린 알림을 큰 단추로 끝낸다`() { put(); open("loud", "a") { see("출근 준비"); c.onNodeWithText("완료").performClick(); saved { it.single().done != null }; assertNotNull(todos().single().done) } }
}
