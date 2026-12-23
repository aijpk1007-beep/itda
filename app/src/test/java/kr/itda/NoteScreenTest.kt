package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class NoteScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(dark: Boolean = false): CalState {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = true)) }
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }
        c.waitUntil(10000) { c.waitForIdle(); c.onAllNodesWithText("전기 공부").fetchSemanticsNodes().isNotEmpty() }
        settle(); return s
    }
    /** 저장소에서 읽는 동안 기다린다 */
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun ready() = c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy }

    @Test fun `홈의 노트 쪽에서 공책을 열고 돌아온다`() {
        val s = open(); shot("n-home")
        c.onAllNodesWithText("전기 공부").onFirst().performClick(); ready()
        assertEquals(2, s.tab); shot("n-edit")
        c.onNodeWithContentDescription("뒤로").performClick()
        c.waitUntil(10000) { c.waitForIdle(); !notes.editingBook && s.tab == 0 }
        c.onNodeWithText("책장").assertExists()
    }
    @Test fun `어두운 노트 쪽`() { open(true); shot("n-home-dark") }
    @Test fun `서재`() { val s = open(); c.onNodeWithText("서재 6권").performClick(); assertEquals(2, s.tab); shot("n-library") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿`() {
        open(); shot("nt-home"); c.onAllNodesWithText("이어 쓰기").onFirst().performClick(); ready(); shot("nt-edit"); assertTrue(notes.editingBook)
    }

    private fun tap(label: String) { c.onNodeWithContentDescription(label).performClick(); settle() }
    private fun edit() { open(); c.onAllNodesWithText("이어 쓰기").onFirst().performClick(); ready(); settle() }

    @Test fun `도구 창들`() {
        edit()
        tap("내 펜 1 볼펜"); shot("n-pen")
        c.onNodeWithText("더 보기").performClick(); shot("n-pen-more"); c.onNodeWithText("접기").performClick()
        tap("펜 종류 레이저"); shot("n-laser")
        tap("펜 종류 볼펜"); tap("지우개"); assertTrue(notes.editingBook); tap("지우개"); shot("n-eraser")
        tap("필통"); shot("n-case"); tap("필통")
        tap("넣기"); shot("n-add"); tap("넣기")
        tap("더보기"); shot("n-more")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 도구 창들`() {
        edit(); tap("내 펜 1 볼펜"); shot("nt-pen"); tap("필통"); shot("nt-case")
        c.onNodeWithText("왼쪽").performClick(); shot("nt-left"); tap("쪽만 크게 보기"); shot("nt-full")
    }
}
