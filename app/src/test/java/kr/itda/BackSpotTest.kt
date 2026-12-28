package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import kr.itda.ui.*
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi")
class BackSpotTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun settle() { repeat(8) { Thread.sleep(30); c.waitForIdle() } }
    private lateinit var notes: NotesModel
    private fun open(view: String) {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = false)) }
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        c.setContent { ItdaTheme(false) { App(s, notes) { s.now } } }; settle()
        c.runOnIdle { s.tab = 2; notes.openBook("study") }
        c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy && notes.document?.note?.id == "study" }; settle()
        val set = NotesModel::class.java.methods.first { it.name.startsWith("setPageView") }
        c.runOnIdle { notes.wholePage = false; set.invoke(notes, set.parameterTypes[0].enumConstants!!.first { (it as Enum<*>).name == view }); notes.scrollTo = 0 }; settle()
    }
    private fun page(i: Int) = notes.document!!.sheets[i].page.id
    private fun top(i: Int) = c.onNodeWithTag(page(i)).fetchSemanticsNode().positionInRoot.y
    private fun tap(t: String) { c.onNodeWithContentDescription(t).performClick(); settle() }
    /** 손가락으로 조금 내린다 */
    private fun pull(i: Int) { c.onNodeWithTag(page(i)).performTouchInput { swipe(center.copy(y = 600f), center.copy(y = 300f), 1500) }; settle() }

    @Test fun `단추로 넘겼다가 돌아오면 보던 자리다`() {
        open("CONTINUOUS"); val head = top(0); pull(0); val seen = top(0); assertTrue("$head $seen", seen < head - 100)
        assertEquals(0, notes.current)
        tap("다음 쪽"); assertEquals(1, notes.current); assertEquals("처음 가는 쪽은 맨 위", head, top(1), 2f)
        tap("이전 쪽"); assertEquals(0, notes.current); assertEquals(seen, top(0), 2f)
        c.runOnIdle { notes.scrollTo = 1 }; settle(); c.runOnIdle { notes.scrollTo = 0 }; settle(); assertEquals("쪽 목록으로 가면 맨 위", head, top(0), 2f)
    }
    @Test fun `두 쪽에서 나란한 쪽으로 가면 움직이지 않는다`() {
        open("DOUBLE"); val head = top(0); pull(0); val seen = top(0); assertTrue("$head $seen", seen < head - 50)
        tap("다음 쪽"); assertEquals(1, notes.current); assertEquals(seen, top(0), 2f)
        tap("다음 쪽"); assertEquals(2, notes.current); assertEquals(head, top(2), 2f)
        tap("이전 쪽"); assertEquals(seen, top(0), 2f)
    }
}
