package kr.ocrnote.core.note

import kotlin.math.*

enum class Dock { TOP, LEFT, RIGHT, BOTTOM, FLOAT }

data class BarPosition(val dock: Dock = Dock.TOP, val x: Float = 0f, val y: Float = 0f)

/** 펜 줄을 놓은 자리. [head]는 화면 위 제목과 도구 줄의 아래쪽으로, 그 위 어디에 놓아도 위에 붙는다 */
fun barPosition(x: Float, y: Float, width: Float, height: Float, edge: Float, head: Float = 0f): BarPosition {
    require(width > 0 && height > 0)
    val distances = listOf(y - head, x, width - x, height - y)
    val nearest = distances.min()
    val dock = if (head > 0 && y <= head) Dock.TOP else if (nearest <= edge) Dock.entries[distances.indexOf(nearest)] else Dock.FLOAT
    return BarPosition(dock, (x / width).coerceIn(0f, 1f), (y / height).coerceIn(0f, 1f))
}

fun wheelHS(x: Float, y: Float): Pair<Float, Float> =
    ((atan2(y, x) * 180f / PI.toFloat() + 360f) % 360f) to hypot(x, y).coerceAtMost(1f)

// Keep indices 0..4 stable for previously saved pens.
val penWidths = listOf(1f, 2f, 3f, 5f, 8f, 10f, 12f)
val broadWidths = listOf(8f, 12f, 18f, 24f, 32f, 36f, 40f)
