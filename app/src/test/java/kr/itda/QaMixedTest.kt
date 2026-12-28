package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.core.*
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.move2
import kr.itda.ui.ieum.spread
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.both
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 프로젝트의 책상. 자료는 모두 예시다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi")
class QaMixedTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var ie: IeumState
    private lateinit var notes: NotesModel

    @Test fun mixed() {
        val s=Sample.state()
        notes=ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes);BookSample.drawWithBox(notes);BookSample.fill(c.activity,notes)
        ie=IeumState(s)
        val ids=List(1000){"m"+it}
        val pan=Pan("QA",ids.mapIndexed{i,id->id to Pt((i%32)*230f,(i/32)*150f)}.toMap(),ids.zipWithNext())
        ie.show(listOf(Ieum("qa","QA",ids.associateWith{Thing(it,ThingKind.MEMO,"QA "+it)},listOf(pan))))
        c.setContent{ItdaTheme(false){App(s,notes,ie=ie,time={s.now})}}
        fun settle() {repeat(10){Thread.sleep(45);c.waitForIdle()}}
        fun shot(id:String){settle();c.onAllNodes(isRoot()).let {it[it.fetchSemanticsNodes().lastIndex]}.captureRoboImage("build/outputs/roborazzi/mix-"+id+".png")}
        fun ready(ok:()->Boolean){c.waitUntil(30000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));c.waitForIdle();ok()}}
        c.runOnIdle{s.tab=3;notes.reader.open("book","book-1")}
        ready{notes.reader.isOpen && !notes.reader.busy}
        shot("viewer")
        val page=notes.reader.shownSheet?.page?.id
        c.runOnIdle{s.tab=2;notes.openBook("study")}
        ready{notes.document?.note?.id=="study" && !notes.busy}
        settle()
        val line=c.runOnIdle{kr.ocrnote.ui.note.MixedInk.add(notes,0).also{notes.flush()}}
        shot("note")
        c.runOnIdle{s.tab=4;ie.open("qa")}
        shot("board")
        val ev=s.events.first()
        c.runOnIdle{s.tab=1;s.change("QA",ev.copy(name="QA-NEW"))}
        shot("calendar")
        c.runOnIdle{s.tab=3}
        shot("return")
        val saved=kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO){notes.store.load("study")}
        val data=listOf("pdf" to (page!=null && notes.reader.shownSheet?.page?.id==page),"ink" to (saved?.sheets?.first()?.strokes?.contains(line)==true),"board" to (ie.pan.spots.size==1000),"event" to s.events.any{it.id==ev.id && it.name=="QA-NEW"})
        java.io.File("build/outputs/roborazzi/mix.txt").writeText(data.joinToString("\n"))
    }
}
