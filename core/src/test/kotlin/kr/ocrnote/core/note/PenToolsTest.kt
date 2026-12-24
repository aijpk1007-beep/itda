package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PenToolsTest {
    @Test fun docking() {
        fun drop(x: Float, y: Float) = barPosition(x, y, 100f, 200f, 10f)
        assertEquals(Dock.LEFT, drop(5f, 8f).dock)
        assertEquals(Dock.RIGHT, drop(101f, 50f).dock)
        assertEquals(Dock.TOP, drop(50f, 10f).dock)
        assertEquals(Dock.BOTTOM, drop(50f, 198f).dock)
        assertEquals(BarPosition(Dock.FLOAT, .5f, .25f), drop(50f, 50f))
    }

    @Test fun dockingUnderTheTitleRow() {
        fun drop(x: Float, y: Float) = barPosition(x, y, 100f, 200f, 10f, head = 50f).dock
        // 제목 줄과 도구 줄 위 어디든, 그리고 바로 아래까지 위에 붙는다
        assertEquals(listOf(Dock.TOP, Dock.TOP, Dock.TOP, Dock.TOP), listOf(drop(50f, 5f), drop(2f, 30f), drop(50f, 50f), drop(50f, 60f)))
        assertEquals(listOf(Dock.FLOAT, Dock.LEFT, Dock.BOTTOM), listOf(drop(50f, 61f), drop(5f, 100f), drop(50f, 195f)))
    }

    @Test fun wheel() {
        assertEquals(270f to 1f, wheelHS(0f, -2f))
        assertEquals(0f to 0f, wheelHS(0f, 0f))
        assertEquals(90f to .5f, wheelHS(0f, .5f))
    }
}
