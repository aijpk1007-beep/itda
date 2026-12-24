package kr.ocrnote.ui.note

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollSpeedTest {
    private fun at(angle: Double, r: Double = 100.0) = Math.toRadians(angle).let { rollSpeed(Offset((r * Math.sin(it)).toFloat(), (-r * Math.cos(it)).toFloat())) }
    @Test fun `가운데서는 멈추고 끝으로 갈수록 빠르다`() {
        assertEquals(0f, at(0.0)); assertEquals(0f, at(30.0)); assertEquals(0f, at(60.0, 20.0)); assertEquals(0f, at(150.0))
        assertTrue(at(40.0) in 1.5f..4f); assertTrue(at(68.0) > at(50.0)); assertEquals(-at(60.0), at(-60.0), .01f)
    }
}
