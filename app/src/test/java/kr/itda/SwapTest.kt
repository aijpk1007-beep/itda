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
class SwapTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun settle() { repeat(8) { Thread.sleep(30); c.waitForIdle() } }

    @Test fun `뒤쪽을 보다가 한 쪽짜리 새 노트로 바꿔도 끊기지 않는다`() {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = false)) }
        val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        c.setContent { ItdaTheme(false) { App(s, notes) { s.now } } }; settle()
        repeat(7) { round ->
            c.runOnIdle { s.tab = 2; notes.openBook("study") }
            c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy && notes.document?.note?.id == "study" }; settle()
            c.runOnIdle { notes.scrollTo = 2 }; settle();
            c.runOnIdle { s.tab = 0 }; settle()
            // 태블릿에서는 무거운 첫 장면을 그리는 사이에 새 노트가 다 만들어져, 자리를 잡은 바로 뒤에 바뀐다
            c.mainClock.autoAdvance = false
            var nth = 0; var did = false
            val watch = androidx.compose.runtime.snapshots.Snapshot.registerApplyObserver { set, _ ->
                // 노트의 목록이 자리를 잡았다는 알림이 나가는 바로 그때
                if (!did && set.any { it is androidx.compose.runtime.MutableState<*> && it.value is androidx.compose.foundation.lazy.LazyListLayoutInfo } && nth++ == round) {
                    did = true
                    val new = kr.ocrnote.data.Document(kr.ocrnote.data.Note()).let { d -> d.copy(sheets = d.sheets.take(1)) }
                    NotesModel::class.java.methods.first { it.name.startsWith("setCurrent") }.invoke(notes, 0)
                    NotesModel::class.java.methods.first { it.name.startsWith("setDocument") }.invoke(notes, new)
                }
            }
            c.runOnUiThread { s.tab = 2 }
            repeat(14) { c.mainClock.advanceTimeByFrame(); org.robolectric.shadows.ShadowLooper.idleMainLooper(); assertTrue(notes.current in notes.document!!.sheets.indices) }
            c.mainClock.autoAdvance = true; settle(); watch.dispose(); if (!did) { assertTrue(round > 0); return }
            assertEquals(1, notes.document!!.sheets.size); assertEquals(0, notes.current)
        }
    }
}
