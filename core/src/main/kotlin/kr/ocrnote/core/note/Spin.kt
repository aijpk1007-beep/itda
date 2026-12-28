package kr.ocrnote.core.note

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 돌리기와 뒤집기. 좌우로 뒤집은([flip]) 다음 시계 방향으로 [angle]도 돌린 것이다. 상하 뒤집기는 좌우로 뒤집고 180도 돌린 것과 같다 */
data class Spin(val flip: Boolean = false, val angle: Float = 0f) {
    val plain get() = !flip && angle == 0f
    /** 반듯하게 선 것. 0, 90, 180, 270도다 */
    val square get() = angle % 90f == 0f
    /** 가로와 세로가 바뀐 것 */
    val side get() = square && angle % 180f != 0f
    private val c get() = when (angle) { 0f -> 1f; 90f, 270f -> 0f; 180f -> -1f; else -> cos(Math.toRadians(angle.toDouble())).toFloat() }
    private val s get() = when (angle) { 0f, 180f -> 0f; 90f -> 1f; 270f -> -1f; else -> sin(Math.toRadians(angle.toDouble())).toFloat() }

    /** 이 모습에서 [next]를 더 한 것 */
    fun then(next: Spin) = Spin(flip != next.flip, whole(next.angle + if (next.flip) -angle else angle))
    /** ([x], [y])가 ([cx], [cy])를 축으로 가는 곳 */
    fun move(x: Float, y: Float, cx: Float, cy: Float): Pair<Float, Float> { val dx = if (flip) cx - x else x - cx; val dy = y - cy; return cx + dx * c - dy * s to cy + dx * s + dy * c }
    /** 가로 [w], 세로 [h]인 그림을 이렇게 돌리면 차지하는 네모 */
    fun around(w: Float, h: Float): Pair<Float, Float> = w * abs(c) + h * abs(s) to w * abs(s) + h * abs(c)
    /** 차지하는 네모가 [w], [h]일 때 돌리기 전 그림의 크기. 비스듬하면 그림의 비율([ratio])을 지킨 채 네모에 들어간다 */
    fun inner(w: Float, h: Float, ratio: Float): Pair<Float, Float> {
        if (square) return if (side) h to w else w to h
        val (bw, bh) = around(ratio, 1f); val k = minOf(w / bw, h / bh); return ratio * k to k
    }

    companion object {
        val LEFT = Spin(angle = 270f); val RIGHT = Spin(angle = 90f)
        /** 좌우로 뒤집기 */ val ACROSS = Spin(true)
        /** 상하로 뒤집기 */ val DOWN = Spin(true, 180f)
        /** 0도 이상 360도 미만으로. 반듯한 자리에 아주 가까우면 그 자리다 */
        fun whole(a: Float): Float { val v = ((a % 360) + 360) % 360; val r = (v * 100).roundToInt() / 100f; return if (r >= 360f) 0f else r }
    }
}
