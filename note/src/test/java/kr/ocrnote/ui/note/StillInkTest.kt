package kr.ocrnote.ui.note

import androidx.test.core.app.ApplicationProvider
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StillInkTest {
    private fun line(i: Int, nib: Nib = Nib.FOUNTAIN, n: Int = 20) = Stroke(id = "s$i", layerId = "l", z = i, tool = InkTool.PEN, color = 0xff202632.toInt(), width = 1.6f,
        points = InkPoints(List(n) { InkPoint(20f + i % 20 * 25 + it * .4f, 30f + i / 20 * 30 + 6 * kotlin.math.sin(it * .3f), .5f, 8, .4f) }, 30, nib = nib, smoothing = 30))

    private fun Bundles.all(l: List<Stroke>) = of(l).also { b -> assertEquals(l.map { it.id }, b.flatMap { it.lines }.map { it.id }) }

    @Test fun `지우개가 닿은 묶음만 다시 그린다`() {
        var now = List(300) { line(it) }; val b = Bundles(); var was = b.all(now); assertEquals(19, was.size)
        var drawn = 0
        for (step in 0 until 60) {
            // 한 획을 두 조각으로 자른다. 조각은 원래 획의 차례에 그대로 끼어든다
            val at = 40 + step * 2; val old = now[at]
            now = now.subList(0, at) + listOf(old.copy(id = "a$step"), old.copy(id = "b$step")) + now.subList(at + 1, now.size)
            val next = b.all(now); val fresh = next.filter { n -> was.none { it === n } }
            assertTrue("$step ${fresh.size}", fresh.size <= 4); drawn += fresh.sumOf { it.lines.size }; was = next
        }
        println("REDRAW 지우기 한 번에 다시 그리는 획 ${drawn / 60} / 전에는 ${now.size}")
        assertTrue("${drawn / 60}", drawn / 60 < 40)
        // 통째로 지우고 되돌려도 차례가 맞다
        val gone = now.filterIndexed { i, _ -> i % 3 != 0 }; b.all(gone); b.all(now); b.all(emptyList()); b.all(now)
        // 맨 뒤에 있던 획이 앞으로 오는 것처럼 차례가 섞여도 그대로 따른다
        b.all(listOf(now.last()) + now.dropLast(1)); b.all(now.reversed()); b.all(now)
    }

    @Test fun `가리개는 한 장씩 따로 둔다`() {
        val tapes = List(18) { Stroke(id = "t$it", layerId = "l", z = it, tool = InkTool.TAPE, color = 0xffecb8ac.toInt(), width = 20f, points = InkPoints(listOf(InkPoint(20f, 30f * it), InkPoint(200f, 30f * it)))) }
        val b = Bundles(); val was = b.all(tapes); assertEquals(18, was.size); assertTrue(was.all { it.heavy })
        val next = b.all(tapes.filterIndexed { i, _ -> i != 7 }); assertEquals(17, next.size); assertTrue(next.all { n -> was.any { it === n } })
    }

    @Test fun `새로 쓴 획은 마지막 묶음에만 든다`() {
        val b = Bundles(); var now = emptyList<Stroke>()
        repeat(100) { i -> val was = b.of(now); now = now + line(i); val next = b.all(now); assertTrue(next.count { n -> was.none { it === n } } == 1) }
        assertTrue(b.of(now).all { it.lines.size <= Bundles.SIZE }); assertSame(b.of(now), b.of(now))
    }

    @Test fun `화면을 벗어난 쪽의 획 모양을 다시 만들지 않는다`() {
        ApplicationProvider.getApplicationContext<android.app.Application>()
        val shelf = TraceShelf(); val lines = List(200) { line(it, listOf(Nib.PENCIL, Nib.CALLIGRAPHY, Nib.FOUNTAIN)[it % 3], 120) }
        shelf.of("a").warm(lines) { true }
        val made = lines.map { shelf.of("a").get(it) }
        assertTrue(lines.indices.all { shelf.of("a").get(lines[it]) === made[it] })
        for (i in 0..6) shelf.of("x$i"); assertNotNull(shelf.peek("a")); shelf.of("a"); shelf.of("y"); assertNotNull(shelf.peek("a")); assertNull(shelf.peek("x0"))
    }
}
