package kr.ocrnote.core.note

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** 돌린 그림. [angle]은 시계 방향 도이고 가운데를 축으로 돈다. [box]는 돌리기 전 자리다 */
data class Tilt(val box: PaperBox, val angle: Float = 0f) {
    val center get() = InkPoint(box.x + box.w / 2, box.y + box.h / 2)

    private fun spin(p: InkPoint, by: Float): InkPoint {
        if (by == 0f) return p
        val a = Math.toRadians(by.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val dx = p.x - center.x; val dy = p.y - center.y
        return InkPoint(center.x + dx * c - dy * s, center.y + dx * s + dy * c)
    }

    /** 돌리기 전 자리의 점이 종이에서 놓이는 곳 */
    fun out(p: InkPoint) = spin(p, angle)
    /** 종이의 점을 돌리기 전 자리로 */
    fun local(p: InkPoint) = spin(p, -angle)

    fun corners() = box.corners().map(::out)
    /** 돌린 그림을 감싸는 네모 */
    val frame: PaperBox get() = if (angle == 0f) box else inkBounds(corners())

    fun contains(p: InkPoint, margin: Float = 0f) = local(p).let {
        it.x in box.x - margin..box.x + box.w + margin && it.y in box.y - margin..box.y + box.h + margin
    }

    /** 돌리는 손잡이. 아래에 두고, 쪽 밖으로 나가면 위나 그림 안으로 옮긴다 */
    fun knob(gap: Float, width: Float, height: Float): InkPoint {
        val below = out(InkPoint(center.x, box.y + box.h + gap)); val above = out(InkPoint(center.x, box.y - gap)); val m = gap / 2
        fun fits(p: InkPoint) = p.x in m..width - m && p.y in m..height - m
        return when { fits(below) -> below; fits(above) -> above; else -> out(InkPoint(center.x, box.y + box.h - gap)) }
    }

    /** 맞은편 모서리를 붙든 채 크기를 바꾼다. 쪽 밖으로는 커지지 않는다 */
    fun resize(corner: Int, dx: Float, dy: Float, width: Float, height: Float): Tilt {
        if (angle == 0f) return copy(box = box.drag(corner, dx, dy, width, height).apply(box))
        val hold = corners()[(corner + 2) % 4]; val at = corners()[corner]
        val ratio = 1f + (dx * (at.x - hold.x) + dy * (at.y - hold.y)) / (box.w * box.w + box.h * box.h).coerceAtLeast(.001f)
        fun scaled(s: Float) = scale(s, InkPoint(hold.x + (center.x - hold.x) * s, hold.y + (center.y - hold.y) * s))
        val low = minOf(1f, 8f / maxOf(box.w, box.h))
        if (ratio <= 1f) return scaled(ratio.coerceAtLeast(low))
        fun fits(t: Tilt) = t.frame.let { it.x >= -.5f && it.y >= -.5f && it.x + it.w <= width + .5f && it.y + it.h <= height + .5f }
        // 이미 쪽 밖에 걸친 그림은 너비만 막는다
        if (!fits(this)) return scaled(minOf(ratio, maxOf(1f, width / box.w)))
        if (fits(scaled(ratio))) return scaled(ratio)
        var a = 1f; var b = ratio
        repeat(16) { val m = (a + b) / 2; if (fits(scaled(m))) a = m else b = m }
        return scaled(a)
    }

    fun scale(s: Float, to: InkPoint = center) = copy(box = PaperBox(to.x - box.w * s / 2, to.y - box.h * s / 2, box.w * s, box.h * s))

    /** 똑바른 그림은 쪽 안에 두고, 돌린 그림은 가운데가 쪽 안에 있으면 된다 */
    fun move(dx: Float, dy: Float, width: Float, height: Float): Tilt {
        if (angle == 0f) return copy(box = box.move(dx, dy, width, height))
        return scale(1f, InkPoint((center.x + dx).coerceIn(0f, width), (center.y + dy).coerceIn(0f, height)))
    }

    /** 두 손가락으로 벌리고 돌리며 옮긴 것 */
    fun pinch(zoom: Float, turn: Notch, dx: Float, dy: Float, width: Float, height: Float): Tilt {
        val low = minOf(1f, 24f / maxOf(box.w, box.h)); val high = maxOf(1f, minOf(width / box.w, height / box.h))
        return scale(zoom.coerceIn(low, high), InkPoint((center.x + dx).coerceIn(0f, width), (center.y + dy).coerceIn(0f, height))).copy(angle = turn.angle)
    }

    /** 돌린 그림의 일부([part], 돌리기 전 자리)만 남긴다. 남은 부분은 있던 자리에 그대로 있다 */
    fun keep(part: PaperBox): Tilt {
        val c = out(InkPoint(part.x + part.w / 2, part.y + part.h / 2))
        return copy(box = part.copy(x = c.x - part.w / 2, y = c.y - part.h / 2))
    }
}

/** 돌린 각도. 30도와 45도마다 걸리고([held]) 90도마다 더 단단히 걸린다([firm]) */
data class Notch(val angle: Float, val held: Boolean = false, val firm: Boolean = false)

private val STOPS = (0..360 step 30).union(0..360 step 45)

fun notch(raw: Float): Notch {
    val a = ((raw % 360) + 360) % 360
    val stop = STOPS.firstOrNull { abs(a - it) <= if (it % 90 == 0) 6f else 3.5f }
    return if (stop == null) Notch((a.roundToInt() % 360).toFloat()) else Notch((stop % 360).toFloat(), true, stop % 90 == 0)
}

/** [a]에서 [b]를 보는 방향(도) */
fun bearing(a: InkPoint, b: InkPoint) = Math.toDegrees(kotlin.math.atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()

const val TURN = 4
/** 손잡이 사이의 거리(dp) */
const val KNOB_GAP = 34f

/** 고른 그림에서 잡은 곳. 모서리 0–3, 돌리기 [TURN], 안쪽 -1 */
fun Tilt.grip(point: InkPoint, scale: PageScale, density: Float, width: Float, height: Float): Int? {
    val reach = scale.points(24f * density); val knob = knob(scale.points(KNOB_GAP * density), width, height)
    val far = corners().map { hypot(it.x - point.x, it.y - point.y) }
    val near = far.indices.minBy { far[it] }
    val turn = hypot(knob.x - point.x, knob.y - point.y)
    return when {
        turn <= reach * .9f && turn < far[near] -> TURN
        far[near] <= reach -> near
        contains(point) -> -1
        else -> null
    }
}
