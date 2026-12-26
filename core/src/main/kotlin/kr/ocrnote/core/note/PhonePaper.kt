package kr.ocrnote.core.note

import kotlin.math.abs
import kotlin.math.roundToInt

/** 휴대폰 폭의 새 종이는 줄 간격이 9mm다. 쪽에 적어 두므로 전에 만든 노트의 줄은 바뀌지 않는다 */
const val WIDE_LINE = 56f
fun gapData(gap: Float) = "gap ${gap.roundToInt()}"
fun gapOf(data: String?): Float? = data?.takeIf { it.startsWith("gap ") }?.drop(4)?.toFloatOrNull()?.takeIf { it in 10f..200f }

/** 마지막에 쓴 줄 */
data class LastRow(val left: Float, val top: Float, val bottom: Float)
fun lastRow(strokes: List<InkBox>, rule: Float): LastRow? {
    val last = strokes.lastOrNull() ?: return null; val mid = (last.top + last.bottom) / 2
    val on = strokes.filter { abs((it.top + it.bottom) / 2 - mid) < rule * .75f }
    return LastRow(on.minOf { it.left }, on.minOf { it.top }, on.maxOf { it.bottom })
}
/** 다음 줄의 글씨가 놓일 높이. [ruled]면 종이의 줄에 맞춘다. 크게 쓴 줄은 그만큼 더 내려간다 */
fun nextLine(row: LastRow, rule: Float, ruled: Boolean): Float {
    val n = maxOf(1, ((row.bottom - row.top) / rule + .15f).roundToInt())
    return (if (ruled) ((row.bottom - rule * .15f) / rule).roundToInt() * rule else row.bottom) + n * rule
}

/** 획을 뗀 뒤 종이를 얼마나 왼쪽으로 밀지. [x]는 마지막 점, [end]는 종이 오른쪽 끝, [width]는 화면 너비이고 모두 화면의 자리다 */
fun paperShift(x: Float, end: Float, width: Float, inset: Float): Float =
    if (x < width * .74f || end <= width - inset + 1) 0f else minOf(x - width * .3f, end - (width - inset))
