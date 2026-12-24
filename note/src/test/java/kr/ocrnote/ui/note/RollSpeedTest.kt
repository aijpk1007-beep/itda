package kr.ocrnote.ui.note

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollSpeedTest {
    @Test fun `부채는 손을 따라 돌고 끝에서 멈춘다`() {
        // 오른쪽으로 돌리면 앞의 펜이 가운데로 온다
        assertEquals(4f, rollBy(5f, 24f, 10), .01f); assertEquals(6f, rollBy(5f, -24f, 10), .01f)
        assertEquals(0f, rollBy(.5f, 90f, 10), 0f); assertEquals(10f, rollBy(9.5f, -90f, 10), 0f)
    }
    @Test fun `세게 밀수록 멀리 가고 늘 펜 하나에 선다`() {
        assertEquals(5, rollStop(5.3f, 0f, 10)); assertTrue(rollStop(5f, 15f, 10) > rollStop(5f, 6f, 10)); assertEquals(10, rollStop(5f, 90f, 10)); assertEquals(0, rollStop(5f, -90f, 10))
    }
    @Test fun `빈틈을 찍어도 가까운 펜이다`() {
        assertEquals(5, nearPen(5f, 10f, 10)); assertEquals(6, nearPen(5f, 14f, 10)); assertEquals(3, nearPen(5f, -44f, 10)); assertEquals(0, nearPen(1f, -80f, 10))
    }
}
