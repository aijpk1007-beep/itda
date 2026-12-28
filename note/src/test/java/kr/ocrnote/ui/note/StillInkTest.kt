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

    @Test fun `자리 잡은 획은 새로 쓰거나 지워도 그대로 둔다`() {
        val a = List(10) { line(it) }; val rest = Rest(a)
        assertSame(a, rest.split(a, 0).first)
        val one = rest.split(a + line(10), 0); val two = rest.split(a + line(10) + line(11), 0)
        // 막 쓴 것만 따로 그리고, 앞의 것은 같은 목록이라 다시 그리지 않는다
        assertSame(one.first, two.first); assertEquals(listOf("s10", "s11"), two.second.map { it.id })
        // 지우는 동안에는 닿은 획만 빠져나온다
        val piece = a[3].copy(id = "p"); val cut = a.filter { it !== a[3] } + piece
        val gone = rest.split(cut, 0); assertEquals(9, gone.first.size); assertSame(piece, gone.second.single())
        assertSame(gone.first, rest.split(a.filter { it !== a[3] } + a[3].copy(id = "q"), 0).first)
        rest.settle(cut); assertEquals(1, rest.round); assertEquals(cut to emptyList<Stroke>(), rest.split(cut, 1))
        // 되돌리면 원래 획이 돌아온다
        val back = rest.split(a, 1); assertEquals(a.toSet(), (back.first + back.second).toSet())
    }

    @Test fun `아직 젖은 층에 있는 획은 따로 그려서 넘겨받는다`() {
        val a = List(3) { line(it) }; val rest = Rest(a.filterNot { it.id == "s2" })
        assertEquals(listOf("s2"), rest.split(a, 0).second.map { it.id })
        rest.settle(a); assertTrue(rest.split(a, 1).second.isEmpty())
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
