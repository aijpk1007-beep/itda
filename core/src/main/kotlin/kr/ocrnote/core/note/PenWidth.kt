package kr.ocrnote.core.note

import kotlin.math.roundToInt

/** 1pt = 0.3528mm. Stored stroke widths are in page points, so mm is only a display unit. */
const val MM_PER_POINT = 0.3528f

fun pointsToMm(points: Float): Float = points * MM_PER_POINT
fun mmToPoints(mm: Float): Float = mm / MM_PER_POINT

/** Slider step. */
const val MM_STEP = 0.05f

/** Rounds to the 0.05mm grid; a width saved in tenths of a point comes back to the value that was set. */
fun snapMm(mm: Float): Float = (mm / MM_STEP).roundToInt() * MM_STEP

/** Width in tenths of a point (the stored unit of a custom width) for a millimetre value. */
fun mmToTenths(mm: Float): Int = (mmToPoints(mm) * 10).roundToInt().coerceAtLeast(1)
fun tenthsToMm(tenths: Int): Float = snapMm(pointsToMm(tenths / 10f))

enum class WidthKind(val minMm: Float, val maxMm: Float, val defaults: List<Float>) {
    PEN(0.1f, 3f, listOf(0.2f, 0.4f, 0.8f, 1.5f, 2.5f)),
    HIGHLIGHTER(2f, 15f, listOf(4f, 6f, 8f, 10f, 14f)),
    ERASER(2f, 15f, listOf(2f, 4f, 8f));

    fun clamp(mm: Float) = snapMm(mm.coerceIn(minMm, maxMm)).coerceIn(minMm, maxMm)
    fun fraction(mm: Float) = ((mm - minMm) / (maxMm - minMm)).coerceIn(0f, 1f)
    fun fromFraction(f: Float) = clamp(minMm + f.coerceIn(0f, 1f) * (maxMm - minMm))
}

/** Quick-pick dots: a long press stores the current value in that slot. Always keeps the same count and order of slots. */
fun savePreset(presets: List<Float>, index: Int, mm: Float, kind: WidthKind): List<Float> {
    if (index !in presets.indices) return presets
    return presets.toMutableList().also { it[index] = kind.clamp(mm) }
}

fun encodePresets(presets: List<Float>) = presets.joinToString(",") { "%.2f".format(java.util.Locale.ROOT, it) }

fun decodePresets(text: String?, kind: WidthKind): List<Float> {
    val values = text.orEmpty().split(',').mapNotNull { it.toFloatOrNull() }
    return if (values.size == kind.defaults.size) values.map(kind::clamp) else kind.defaults
}

/** Centre of a round menu of [size] opened on the pen tip: only pushed inward at the screen edge. */
fun roundMenuCenter(x: Int, y: Int, size: Int, width: Int, height: Int): Pair<Int, Int> {
    fun axis(p: Int, limit: Int): Int {
        val half = size / 2
        return if (limit <= size) limit / 2 else p.coerceIn(half, limit - half)
    }
    return axis(x, width) to axis(y, height)
}
