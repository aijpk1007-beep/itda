package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.math.*

class LabFilterTest {
    private val line = List(90) { InkPoint(it.toFloat(), if (it%2==0) .13f else -.13f, it/100f, 5) }

    @Test fun preserve() {
        assertSame(line,LabFilter.run(line,0))
        for (mode in 1..5) {
            for (n in 0..3) assertEquals(line.take(n),LabFilter.run(line.take(n),mode))
            val out = LabFilter.run(line,mode)
            assertEquals(line.size,out.size)
            assertEquals(line.first(),out.first())
            assertEquals(line.last(),out.last())
            assertTrue(out.sumOf { abs(it.y.toDouble()) } < line.sumOf { abs(it.y.toDouble()) })
            line.zip(out).forEach { (a,b) ->
                assertEquals(a,b.copy(x=a.x,y=a.y))
                assertTrue(hypot(b.x-a.x,b.y-a.y) < (if(mode==5) 1.7f else 1f))
            }
        }
    }
    @Test fun cornerAndPause() {
        val p = listOf(0f to 0f, 2f to 0f, 2f to 2f, 2f to 4f, 3f to 5f)
            .mapIndexed { i, (x,y) -> InkPoint(x,y,dt=if(i==3) 80 else 4) }
        for (m in 1..5) {
            val q = LabFilter.run(p,m)
            assertEquals(p[1],q[1])
            assertEquals(p[3],q[3])
        }
    }
    @Test fun strengthAndModes() {
        for(m in 1..5) assertSame(line,LabFilter.run(line,m,strength=0f))
        assertEquals(5,(1..5).map { LabFilter.run(line,it) }.distinct().size)
    }
    @Test fun pressure() {
        assertNull(LabFilter.range(List(25){line[1]}))
        val (a,b) = requireNotNull(LabFilter.range(line))
        val result = LabFilter.run(line,6,a,b)
        assertTrue(result.all { it.pressure in 0f..1f })
        assertEquals(line.map { it.x },result.map { it.x })
    }
}
