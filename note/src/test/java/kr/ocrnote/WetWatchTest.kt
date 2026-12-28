package kr.ocrnote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WetWatchTest {
    private val w = WetWatch()

    @Test fun `잘 넘어가면 층을 그대로 쓴다`() {
        w.resized(0); w.begin(); w.lift(100); w.handed(140, 1)
        assertFalse(w.due(10_000)); assertFalse(w.doubtful)
        w.resized(5_000); assertFalse(w.doubtful)
    }

    @Test fun `넘긴 바로 뒤에 크기가 바뀌면 멈춘 다음 새로 만든다`() {
        w.begin(); w.lift(100); w.handed(140, 1); w.resized(400); w.resized(500)
        assertTrue(w.doubtful); assertFalse(w.due(600)); assertTrue(w.due(660))
    }

    @Test fun `넘어오지 않는 획이 있으면 쓰지 않을 때 새로 만든다`() {
        w.begin(); w.lift(100)
        assertFalse(w.due(1_000)); assertTrue(w.due(1_300))
        w.begin(); assertFalse(w.due(2_000)); w.cancel(); assertTrue(w.due(2_000))
    }

    @Test fun `쉬지 않고 쓰는 중에 막혀도 획과 획 사이에 새로 만든다`() {
        for (t in 0L..4_800L step 300) { w.begin(); w.lift(t + 200); assertFalse(w.due(t + 260)) }
        w.begin(); assertFalse(w.due(5_300)); w.lift(5_300); assertTrue(w.due(5_460))
    }
}
