package kr.ocrnote.core.note

import kotlin.math.PI
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScrubTest {
    /** [turns]번 오가며 옆으로 [drift]만큼 나아간다 */
    private fun zigzag(turns: Int, width: Float, drift: Float) = List(turns * 10 + 1) { i ->
        val t = i / 10f
        val leg = t.toInt()
        val x = if (leg % 2 == 0) t - leg else 1 - (t - leg)
        InkPoint(100f + x * width, 50f + drift * t / turns)
    }

    @Test fun `여러 번 문지르면 지우기로 본다`() {
        assertTrue(isScrub(zigzag(6, 60f, 14f)))
        assertTrue(isScrub(zigzag(6, 60f, 14f).map { InkPoint(it.y, it.x) }))
    }
    @Test fun `글씨는 지우기로 보지 않는다`() {
        assertFalse(isScrub(zigzag(3, 40f, 40f)))
        // 옆으로 나아가는 www
        assertFalse(isScrub(List(80) { InkPoint(it * 1.5f, 20 + 9 * sin(it * PI / 5).toFloat()) }))
        assertFalse(isScrub(List(30) { InkPoint(it * 3f, 10f) }))
        assertFalse(isScrub(zigzag(8, 6f, 2f)))
    }
    @Test fun `문지른 자리 안의 획만 고른다`() {
        val scrub = zigzag(6, 60f, 14f)
        assertTrue(InkPoints(List(10) { InkPoint(105f + it * 4, 56f) }).underScrub(scrub))
        assertFalse(InkPoints(List(10) { InkPoint(150f + it * 14, 56f) }).underScrub(scrub))
        assertFalse(InkPoints(List(10) { InkPoint(105f + it * 4, 90f) }).underScrub(scrub))
    }
    @Test fun `끄적이기는 손을 멈춘 뒤 함께 사라진다`() {
        fun trail(at: Long, fade: LaserFade) = LaserTrail(LaserColor.RED, LaserShape.SCRIBBLE, fade).also { it.add(0f, 0f, at); it.lift(at + 100) }
        val both = listOf(trail(0, LaserFade.ONE), trail(900, LaserFade.ONE))
        assertEquals(1f, scribbleAlpha(both, 1500))
        assertEquals(0f, scribbleAlpha(both, 2001))
        assertEquals(1f, scribbleAlpha(listOf(trail(0, LaserFade.KEEP)), 9_000_000))
        val writing = LaserTrail(LaserColor.RED, LaserShape.SCRIBBLE, LaserFade.ONE).also { it.add(0f, 0f, 0) }
        assertEquals(1f, scribbleAlpha(both + writing, 60_000))
    }
}
