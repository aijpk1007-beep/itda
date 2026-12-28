package kr.ocrnote.core.note

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// startSize/endSize are the width factors at the two ends; the lengths are in brush sizes.
enum class Nib(val label: String, val scale: Float, private val gain: Float, private val exponent: Float,
    val taper: Float = 1f, val startSize: Float = taper, val startLength: Float = 1.2f,
    val endLength: Float = 2f, val alpha: Int = 255) {
    // Hairline when light, broad when pressed (about five times at 70%), and a thinning exit.
    FOUNTAIN("만년필", 1.25f, 1f, .8f, .4f, startSize = 1f, endLength = 2f),
    // A flat nib swept along the points; see [Chisel].
    CALLIGRAPHY("서예펜", 2.2f, .25f, 1f),
    // Always the same width.
    BALL("볼펜", 1f, 0f, 1f),
    // A felt tip: even and blunt, darker where two strokes cross.
    SIGN("싸인펜", 1.9f, .08f, .85f, alpha = 200),
    // Pointed at both ends with the strongest swell.
    BRUSH("붓펜", 2.2f, 1.25f, 1.2f, .15f, startSize = .5f, startLength = 1.5f, endLength = 4f),
    // A big translucent brush for drawing: pressure and speed change the width.
    PAINT("브러시", 2.8f, 1.2f, 1.1f, .4f, startSize = .6f, startLength = .6f, endLength = 1.2f, alpha = 130),
    // Grainy and darker when pressed; see [Chisel.Stream.tones].
    PENCIL("연필", 1f, .6f, 1f),
    // A wide, square felt edge. 0.1.43부터 고르는 곳에는 없다. 전에 쓴 획을 그대로 그리려고 남긴다
    MARKER("마커", 2.4f, .05f, 1f),
    HIGHLIGHT("형광펜", 1f, .1f, 1f);

    /** Drawn from our own outline ([Chisel.Stream]) instead of an Ink brush. */
    val outlined get() = this == CALLIGRAPHY || this == PENCIL

    companion object {
        private const val LIMIT = .693f // ln 2
        const val MIN_DIRECTION = 1.5f
        /** 고를 수 있는 종류. 형광펜까지 */
        val choices = entries.filterNot { it == MARKER }
        val pens = choices.filterNot { it == HIGHLIGHT }
    }

    fun response(pressure: Float, sensitivity: Int): Float {
        val p = pressure.coerceIn(0f, 1f)
        // Ratios, not sums: light strokes keep thinning without vanishing.
        val strength = gain * sqrt(sensitivity.coerceIn(0, 100) / 50f)
        // Ink stops growing at twice the size, so a full press lands there instead of being cut flat.
        return exp(strength * (2 * p.pow(exponent) - 1) - maxOf(0f, strength - LIMIT))
            .coerceIn(.08f, 2f)
    }

    /**
     * Extra width factor (0..1] for the segment a→b: direction for the calligraphy nib,
     * speed for the brush. Short segments carry no direction, so they return [fallback].
     */
    fun dynamics(a: InkPoint, b: InkPoint, fallback: Float = 1f, angleDegrees: Float = Chisel.DEFAULT_ANGLE.toFloat()): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val distance = hypot(dx, dy)
        return when (this) {
            CALLIGRAPHY -> if (distance < MIN_DIRECTION) fallback else {
                val turn = atan2(dy, dx) - angleDegrees * PI.toFloat() / 180f
                maxOf(Chisel.THICKNESS, abs(sin(turn)))
            }
            PAINT -> if (b.dt <= 0 || distance < .01f) fallback else
                (1.1f - .45f * (distance / b.dt / 3f).coerceIn(0f, 1f))
            else -> 1f
        }
    }

    /** Stroke diameter in paper units for the segment a→b (used by the vector renderer and eraser). */
    fun diameter(width: Float, sensitivity: Int, a: InkPoint, b: InkPoint,
        angle: Int = Chisel.DEFAULT_ANGLE): Float {
        val pressure = (a.pressure + b.pressure) / 2
        val factor = if (this == CALLIGRAPHY) Chisel.pressureScale(pressure, sensitivity)
            else response(pressure, sensitivity)
        return width * scale * factor * spread((a.tilt + b.tilt) / 2) *
            dynamics(a, b, angleDegrees = angle.toFloat())
    }

    fun normalized(p: InkPoint, sensitivity: Int, time: Long, dynamics: Float = 1f): Float {
        val pressure = response(p.pressure, sensitivity)
        // The first point is tapered at both ends until the pen moves.
        val size = if (time == 1L && taper < 1f) maxOf(.86f, pressure) else pressure
        return (size * spread(p.tilt) * dynamics.coerceIn(0f, 1.1f) / 2.5f).coerceIn(0f, 1f)
    }

    fun spread(tilt: Float) = if (this == PENCIL) 1f + tilt.coerceIn(0f, 1.5f) else 1f
}

// A short, bounded extrapolation is used only for the transient front buffer.
fun InkPoint.predictFrom(previous: InkPoint): InkPoint? {
    if (dt !in 1..24) return null
    val dx = x - previous.x
    val dy = y - previous.y
    val distance = hypot(dx, dy)
    if (distance < .15f) return null
    val factor = minOf(6f / dt, 3f / distance, 1.5f)
    return copy(x = x + dx * factor, y = y + dy * factor, dt = 6)
}
