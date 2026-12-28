package kr.itda

import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import android.graphics.RenderNode
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import kr.itda.ui.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.ui.note.NotesModel
import kotlinx.coroutines.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import kotlin.math.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi")
class WipeTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private fun settle() { repeat(8) { Thread.sleep(30); c.waitForIdle() } }
    private fun dense(note: Note, i: Int): Sheet { val base = Sheet(Page(noteId = note.id, position = i, paper = note.paper)); val l = base.activeId; val r = kotlin.random.Random(i + 3)
        val w = base.page.width; val h = base.page.height; var z = 0
        val pens = List(45) { k -> val y = 40 + r.nextFloat() * (h - 80); val n = 250 + r.nextInt(300)
            Stroke(layerId = l, z = z++, tool = InkTool.PEN, color = 0xffd04050.toInt(), width = 2.5f, points = InkPoints(List(n) { j -> InkPoint(40 + (w - 80) * j / n, y + 35 * sin(j * .09f + k) + 9 * sin(j * .31f), .3f + .4f * abs(sin(j * .05f)), 4) }, nib = listOf(Nib.FOUNTAIN, Nib.BALL, Nib.CALLIGRAPHY, Nib.BRUSH, Nib.PENCIL)[k % 5])) }
        val marks = List(14) { k -> val y = 30 + r.nextFloat() * (h - 60)
            Stroke(layerId = l, z = z++, tool = InkTool.HIGHLIGHTER, color = 0xffffa040.toInt(), width = 16f, points = InkPoints(List(120) { j -> InkPoint(40 + (w - 80) * j / 120, y + 6 * sin(j * .1f + k), .5f, 4) }, nib = Nib.HIGHLIGHT)) }
        val tapes = List(18) { k -> val y = 30 + r.nextFloat() * (h - 60); val x = 30 + r.nextFloat() * w * .3f
            Stroke(layerId = l, z = z++, tool = InkTool.TAPE, color = 0xffecb8ac.toInt(), width = 18f, points = InkPoints(listOf(InkPoint(x, y), InkPoint(x + w * .5f, y)))) }
        return base.copy(strokes = marks + pens + tapes) }
    private var log = StringBuilder()
    private fun profile(name: String, turns: Int, ready: (Int) -> Unit = {}, step: (Int) -> Unit) {
        val main = Thread.currentThread(); val seen = java.util.concurrent.ConcurrentHashMap<String, Int>(); var on = true; var hot = false; var n = 0
        val t = Thread { while (on) { Thread.sleep(1); if (hot) { val s = main.stackTrace; n++
            val ours = s.filter { it.className.startsWith("kr.") && "PerfTest" !in it.className }.map { it.className.substringAfterLast('.').substringBefore("\$\$") + "." + it.methodName + ":" + it.lineNumber }.distinct()
            for (o in s.filter { it.className.startsWith("kr.") && "PerfTest" !in it.className }.map { it.className.substringAfterLast(".") + "." + it.methodName }.distinct().take(14).map { "FN " + it }) seen.merge(o, 1, Int::plus)
            for (o in ours.take(9)) seen.merge(o, 1, Int::plus)
            ours.firstOrNull()?.let { seen.merge("LEAF $it", 1, Int::plus) }; seen.merge("PHASE " + (s.firstOrNull { it.methodName in setOf("recordDrawing", "measureAndLayout", "performRecompose", "recompose", "dispatchTouchEvent", "sendApplyNotifications", "performDraw", "runRecomposeAndApplyChanges", "applyChanges", "onEndApplyChanges") }?.methodName ?: "?"), 1, Int::plus)
            seen.merge("TOP " + (s.firstOrNull()?.let { it.className.substringAfterLast('.') + "." + it.methodName }) + " < " + (ours.firstOrNull() ?: s.firstOrNull { "compose" in it.className }?.let { it.className + "." + it.methodName }), 1, Int::plus) } } }.also { it.start() }
        val ms = ArrayList<Double>(); repeat(turns) { ready(it); hot = true; val a = System.nanoTime(); step(it); ms += (System.nanoTime() - a) / 1e6; hot = false }
        on = false; t.join(); val o = ms.drop(turns / 4).sorted()
        log.append("PERF $name 가운데 ${"%.1f".format(o[o.size / 2])}ms p90 ${"%.1f".format(o[o.size * 9 / 10])}ms 최대 ${"%.1f".format(o.last())}\n")
        for ((k, v) in seen.entries.sortedByDescending { it.value }.filter { "TOP" !in it.key }.take(90)) log.append("PERF    ${v * 100 / maxOf(1, n)}% $k\n")
    }
    private fun back(undo: Boolean) { val m = ViewModelProvider(c.activity)[NotesModel::class.java]; m.javaClass.methods.first { it.name.startsWith("replay") && it.parameterCount == 1 }.invoke(m, undo) }
    private fun taped(note: Note, i: Int): Sheet { val base = Sheet(Page(noteId = note.id, position = i, paper = note.paper)); val l = base.activeId; var z = 0
        val marks = List(5) { r -> Stroke(layerId = l, z = z++, tool = InkTool.HIGHLIGHTER, color = 0xfff4c0d0.toInt(), width = 14f, points = InkPoints(List(40) { j -> InkPoint(60 + 340f * j / 40, 156f + r * 30, .5f, 4) }, nib = Nib.HIGHLIGHT)) }
        // 가리개 밖까지 이어진 글씨. 밖은 지워지고 덮인 곳은 남는다
        val pens = List(10) { k -> val y = 153f + k / 2 * 30 + k % 2 * 6
            Stroke(layerId = l, z = z++, tool = InkTool.PEN, color = 0xff2050d0.toInt(), width = 2.5f, points = InkPoints(List(340) { j -> InkPoint(60f + j, y + 3 * sin(j * .3f + k), .5f, 4) }, nib = Nib.BALL)) }
        val tapes = List(5) { r -> Stroke(layerId = l, z = z++, tool = InkTool.TAPE, color = 0xffecb8ac.toInt(), width = 18f, points = InkPoints(listOf(InkPoint(70f, 156f + r * 30), InkPoint(380f, 156f + r * 30)))) }
        return base.copy(strokes = marks + pens + tapes) }
    /** 떼기 전에 보이는 것과 뗀 뒤에 남는 것이 같다. 지우는 동안에는 저장된 획을 건드리지 않는다 */
    @Test fun `부분 지우개로 지우는 동안과 뗀 뒤의 모습이 같다`() {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = false)) }
        val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        val note = Note(id = "dense", title = "빽빽", paper = Paper.LINED, updatedAt = 5, createdAt = 1)
        runBlocking(Dispatchers.IO) { notes.store.save(Document(note, List(4) { dense(note, it) })) }
        @Suppress("UNCHECKED_CAST") val front = Class.forName("kr.ocrnote.ui.note.InkCanvasKt").declaredMethods.first { it.name.startsWith("getLocalFrontBuffer") }.apply { isAccessible = true }.invoke(null) as androidx.compose.runtime.ProvidableCompositionLocal<Boolean>
        c.setContent { androidx.compose.runtime.CompositionLocalProvider(front provides false) { ItdaTheme(false) { App(s, notes) { s.now } } } }; settle()
        c.runOnIdle { s.tab = 2; notes.openBook("dense") }
        c.waitUntil(20000) { c.waitForIdle(); notes.editingBook && !notes.busy && notes.document?.note?.id == "dense" }; settle(); settle()
        val ink = NotesModel::class.java.methods.first { it.name.startsWith("getInk") }.invoke(notes)
        fun call(name: String, vararg a: Any) = ink.javaClass.methods.first { it.name.substringBefore('$').substringBefore('-') == name && it.parameterCount == a.size }.invoke(ink, *a)
        val view = c.activity.window.decorView; val node = RenderNode("shot").apply { setPosition(0, 0, view.width, view.height) }
        fun draw() { val k = node.beginRecording(); try { view.draw(k) } finally { node.endRecording() } }
        val id = notes.document!!.sheets[0].page.id; val box = c.onNodeWithTag(id).fetchSemanticsNode().boundsInRoot
        fun frame() { org.robolectric.shadows.ShadowLooper.idleMainLooper(); c.mainClock.advanceTimeByFrame(); org.robolectric.shadows.ShadowLooper.idleMainLooper(); draw() }
        var time = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) { val who = MotionEvent.PointerProperties().apply { this.id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val at = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .5f; size = 1f }
            val e = MotionEvent.obtain(time, time, action, 1, arrayOf(who), arrayOf(at), 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0); time += 8; view.dispatchTouchEvent(e); e.recycle() }
        println("PERFBOX $box ${view.width}x${view.height}")
        draw(); c.mainClock.autoAdvance = false
        c.runOnUiThread { call("eraser", false, 1); ink.javaClass.methods.first { it.name == "setErasing" }.invoke(ink, true); repeat(20) { frame() } }
        val n = 90; val left = box.left + 60; val top = max(box.top + 60, 420f)
        fun x(i: Int) = left + (box.width - 120) * abs(sin(i * .08f))
        fun y(i: Int) = top + i * 6f
        fun look(name: String): android.graphics.Bitmap { c.mainClock.autoAdvance = true; settle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png"); val b = android.graphics.BitmapFactory.decodeFile("build/outputs/roborazzi/$name.png"); c.mainClock.autoAdvance = false; return b }
        val before = notes.document!!.sheets[0].strokes; val first = look("wipe-0")
        c.runOnUiThread { send(MotionEvent.ACTION_DOWN, x(0), y(0)); frame(); for (i in 1..n) { send(MotionEvent.ACTION_MOVE, x(i), y(i)); frame() } }
        val during = look("wipe-1"); org.junit.Assert.assertSame(before, notes.document!!.sheets[0].strokes)
        c.runOnUiThread { send(MotionEvent.ACTION_UP, x(n), y(n)); repeat(3) { frame() } }
        val after = look("wipe-2"); org.junit.Assert.assertTrue(notes.document!!.sheets[0].strokes.size > before.size)
        // 지우개 동그라미가 있던 자리를 빼고 견준다
        fun gap(a: android.graphics.Bitmap, b: android.graphics.Bitmap): Int { var k = 0; for (py in top.toInt() - 40 until (y(n)).toInt() - 60 step 2) for (px in left.toInt() until (box.right - 60).toInt() step 2) { val p = a.getPixel(px, py); val q = b.getPixel(px, py); if (listOf(16, 8, 0).any { abs((p shr it and 255) - (q shr it and 255)) > 60 }) k++ }; return k }
        val wiped = gap(first, during); val off = gap(during, after); println("PERF 지운 점 $wiped 다른 점 $off")
        org.junit.Assert.assertTrue("$wiped", wiped > 500)
        org.junit.Assert.assertTrue("$off/$wiped", off < wiped / 50)
        // 되돌리면 처음 모습이고, 다시 하면 지운 모습이다. 되돌린 뒤 다른 곳을 지워도 앞에 지웠던 자리가 비지 않는다
        c.runOnUiThread { back(true) }; val undone = gap(first, look("wipe-3")); println("PERF 되돌림 다른 점 $undone 가리개 ${before.count { it.tool == InkTool.TAPE }} ${notes.document!!.sheets[0].strokes.count { it.tool == InkTool.TAPE }} 같은 획 ${before.toSet() == notes.document!!.sheets[0].strokes.toSet()}"); org.junit.Assert.assertEquals(0, undone)
        c.runOnUiThread { back(false) }; val again = gap(after, look("wipe-4")); org.junit.Assert.assertEquals(0, again)
        c.runOnUiThread { back(true); repeat(3) { frame() }; send(MotionEvent.ACTION_DOWN, x(0), y(0)); frame(); send(MotionEvent.ACTION_MOVE, x(3), y(3)); frame(); send(MotionEvent.ACTION_UP, x(3), y(3)); repeat(3) { frame() } }
        val small = gap(first, look("wipe-5")); println("PERF 조금 지운 점 $small"); org.junit.Assert.assertTrue("$small", small in 1..wiped / 4)
    }
    /** 가리개에 덮인 글씨는 지워지지 않는다. 지우는 동안에도 사라져 보이지 않고, 오래 문질러도 느려지지 않는다 */
    @Test fun `가리개와 글씨를 함께 오래 문질러도 덮인 글씨가 그대로 보이고 느려지지 않는다`() {
        val s = Sample.state().also { it.set(it.prefs.copy(homeNotes = false)) }
        val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        val note = Note(id = "dense", title = "빽빽", paper = Paper.LINED, updatedAt = 5, createdAt = 1)
        runBlocking(Dispatchers.IO) { notes.store.save(Document(note, List(2) { taped(note, it) })) }
        @Suppress("UNCHECKED_CAST") val front = Class.forName("kr.ocrnote.ui.note.InkCanvasKt").declaredMethods.first { it.name.startsWith("getLocalFrontBuffer") }.apply { isAccessible = true }.invoke(null) as androidx.compose.runtime.ProvidableCompositionLocal<Boolean>
        c.setContent { androidx.compose.runtime.CompositionLocalProvider(front provides false) { ItdaTheme(false) { App(s, notes) { s.now } } } }; settle()
        c.runOnIdle { s.tab = 2; notes.openBook("dense") }
        c.waitUntil(20000) { c.waitForIdle(); notes.editingBook && !notes.busy && notes.document?.note?.id == "dense" }; settle(); settle()
        val ink = NotesModel::class.java.methods.first { it.name.startsWith("getInk") }.invoke(notes)
        fun call(name: String, vararg a: Any) = ink.javaClass.methods.first { it.name.substringBefore('$').substringBefore('-') == name && it.parameterCount == a.size }.invoke(ink, *a)
        val view = c.activity.window.decorView; val node = RenderNode("shot").apply { setPosition(0, 0, view.width, view.height) }
        fun draw() { val k = node.beginRecording(); try { view.draw(k) } finally { node.endRecording() } }
        val id = notes.document!!.sheets[0].page.id; val box = c.onNodeWithTag(id).fetchSemanticsNode().boundsInRoot
        fun frame() { org.robolectric.shadows.ShadowLooper.idleMainLooper(); c.mainClock.advanceTimeByFrame(); org.robolectric.shadows.ShadowLooper.idleMainLooper(); draw() }
        var time = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) { val who = MotionEvent.PointerProperties().apply { this.id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val at = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .5f; size = 1f }
            val e = MotionEvent.obtain(time, time, action, 1, arrayOf(who), arrayOf(at), 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0); time += 8; view.dispatchTouchEvent(e); e.recycle() }
        println("PERFBOX $box ${view.width}x${view.height}")
        draw(); c.mainClock.autoAdvance = false
        c.runOnUiThread { call("eraser", false, 1); ink.javaClass.methods.first { it.name == "setErasing" }.invoke(ink, true); repeat(20) { frame() } }
        val sheet = notes.document!!.sheets[0]; val k = box.width / sheet.page.width
        fun x(px: Float) = box.left + px * k
        fun y(py: Float) = box.top + py * k
        fun look(name: String): android.graphics.Bitmap { c.mainClock.autoAdvance = true; settle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png"); val b = android.graphics.BitmapFactory.decodeFile("build/outputs/roborazzi/$name.png"); c.mainClock.autoAdvance = false; return b }
        // 다섯 줄을 여러 번 오가며 문지른다
        val way = ArrayList<Pair<Float, Float>>(); repeat(8) { turn -> for (row in 0 until 5) for (j in 0..24) { val t = if ((row + turn) % 2 == 0) j / 24f else 1 - j / 24f; way += 60 + 340 * t to 150f + row * 30 + turn % 3 * 4 } }
        val ms = ArrayList<Double>()
        c.runOnUiThread { send(MotionEvent.ACTION_DOWN, x(way[0].first), y(way[0].second)); frame()
            for (p in way.drop(1)) { send(MotionEvent.ACTION_MOVE, x(p.first), y(p.second)); val a = System.nanoTime(); frame(); ms += (System.nanoTime() - a) / 1e6 } }
        fun mid(l: List<Double>) = l.sorted()[l.size / 2]
        val early = mid(ms.subList(125, 250)); val late = mid(ms.takeLast(125)); println("PERF 가리개 문지르기 앞 %.1f 뒤 %.1f 최대 %.1f".format(early, late, ms.max()))
        val during = look("wipe-tape-1")
        c.runOnUiThread { send(MotionEvent.ACTION_UP, x(way.last().first), y(way.last().second)); repeat(3) { frame() } }
        val after = look("wipe-tape-2")
        // 지우개 동그라미가 멈춘 자리는 빼고 견준다
        val end = way.last(); var off = 0; var kept = 0
        for (py in y(135f).toInt()..y(290f).toInt()) for (px in x(50f).toInt()..x(410f).toInt()) { if (hypot(px - x(end.first), py - y(end.second)) < 30 * k) continue
            val p = during.getPixel(px, py); val q = after.getPixel(px, py); if ((q shr 16 and 255) < 120 && (q and 255) > 150) kept++
            if (listOf(16, 8, 0).any { abs((p shr it and 255) - (q shr it and 255)) > 60 }) off++ }
        println("PERF 남은 글씨 $kept 다른 점 $off")
        Assert.assertTrue("$kept", kept > 300); Assert.assertTrue("$off/$kept", off < kept / 100)
        Assert.assertTrue("$early $late", late < early * 1.6 + 3)
    }
}
