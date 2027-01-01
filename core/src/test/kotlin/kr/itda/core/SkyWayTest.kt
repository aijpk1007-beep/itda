package kr.itda.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SkyWayTest {
    private val w = 180; private val h = 60
    private fun land(on: (Float, Float) -> Boolean) = FloatArray(w * h) { if (on((it % w + .5f) / w, (it / w + .5f) / h)) 1f else 0f }

    @Test fun `가려지지 않으면 원래 길로 다닌다`() {
        assertEquals(SkyWay(), skyWay(land { _, y -> y > .6f }, w, h, .6f))
        // 낮은 산 뒤로 뜨고 지는 것은 그대로다
        assertEquals(SkyWay(), skyWay(land { x, y -> y > .6f || y > .5f && x in .45f..1f }, w, h, .6f))
    }
    @Test fun `나무와 건물에 가려지면 가까운 빈 하늘로 옮긴다`() {
        val s = skyWay(land { x, y -> y > .6f || x in .4f..0.72f }, w, h, .6f); assertTrue((s.from + s.to) / 2 > .7f && s.to <= .96f, s.toString())
        // 날짜 글자가 있는 왼쪽만 비었으면 가지 않는다
        assertTrue(skyWay(land { x, y -> y > .6f || x > .42f }, w, h, .6f).from >= .44f)
    }
    @Test fun `하늘이 없는 숲에서는 그대로 둔다`() = assertEquals(SkyWay(), skyWay(land { _, _ -> true }, w, h, .6f))
}
