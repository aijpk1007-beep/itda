package kr.ocrnote.core.note

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** 가리개 무늬. 무늬를 고르기 전에 붙인 가리개는 빗금이다 */
enum class Washi(val label: String) { PLAIN("민무늬"), STRIPE("빗금"), DOT("물방울"), CHECK("체크"), WAVE("물결"), FLOWER("꽃") }

/** 무늬 한 겹. 다각형을 한 번에 칠한다. dark면 테이프 색을 어둡게 한 색, 아니면 흰색 */
class WashiInk(val shapes: List<List<InkPoint>>, val alpha: Float, val dark: Boolean = false)

/** 가로로 눕혀 본 가리개의 자리. 기울었으면 [tapeTurn]만큼 가운데를 중심으로 돌려 그린다 */
fun InkPoints.tapeBox(width: Float): PaperBox {
    val corners = flatTape().tapeOutline(width)
    return PaperBox(corners[0].x, corners[0].y, corners[2].x - corners[0].x, corners[2].y - corners[0].y)
}

/** 기울어진 채로 다 들어가는 자리 */
fun InkPoints.tapeAround(width: Float): PaperBox {
    val c = tapeOutline(width); val x = c.minOf { it.x }; val y = c.minOf { it.y }
    return PaperBox(x, y, c.maxOf { it.x } - x, c.maxOf { it.y } - y)
}
fun InkPoints.tapeHolds(width: Float, p: InkPoint) = tapeBox(width).containsPoint(p.around(tapeCentre(), -tapeTurn()))

/** 양 끝을 톱니로 뜯은 종이테이프 모양. 가로로 눕힌 모양이다. 톱니는 자리 안쪽으로만 들어간다 */
fun InkPoints.tornTape(width: Float): List<InkPoint> {
    val b = tapeBox(width)
    val teeth = max(3, (b.h / 3.4f).roundToInt())
    val step = b.h / teeth
    val depth = min(1.7f, b.w / 4)
    val right = b.x + b.w
    val bottom = b.y + b.h
    return buildList {
        add(InkPoint(b.x, b.y)); add(InkPoint(right, b.y))
        for (i in 0 until teeth) {
            add(InkPoint(right - depth, b.y + step * (i + .5f)))
            add(InkPoint(right, b.y + step * (i + 1)))
        }
        add(InkPoint(b.x, bottom))
        for (i in 0 until teeth) {
            add(InkPoint(b.x + depth, bottom - step * (i + .5f)))
            if (i < teeth - 1) add(InkPoint(b.x, bottom - step * (i + 1)))
        }
    }
}

private fun oval(x: Float, y: Float, rx: Float, ry: Float, turn: Double = 0.0, count: Int = 14) = List(count) { i ->
    val a = 2 * PI * i / count
    val u = rx * cos(a); val v = ry * sin(a)
    InkPoint((x + u * cos(turn) - v * sin(turn)).toFloat(), (y + u * sin(turn) + v * cos(turn)).toFloat())
}
private fun rect(x: Float, y: Float, w: Float, h: Float) =
    listOf(InkPoint(x, y), InkPoint(x + w, y), InkPoint(x + w, y + h), InkPoint(x, y + h))

/**
 * 무늬. 왼쪽 가운데를 기준으로 되풀이해서 띠의 높이가 달라도 위아래가 고르게 잘린다.
 * 자리 밖으로 나가는 부분은 그리는 쪽에서 [tornTape]로 자른다
 */
fun Washi.inks(box: PaperBox): List<WashiInk> {
    val right = box.x + box.w
    val bottom = box.y + box.h
    val mid = box.y + box.h / 2
    fun <T> tiles(size: Float, make: (Float, Float) -> List<T>): List<T> = buildList {
        for (row in floor((box.y - mid) / size).toInt() until ceil((bottom - mid) / size).toInt())
            for (col in 0 until ceil(box.w / size).toInt()) addAll(make(box.x + col * size, mid + row * size))
    }
    return when (this) {
        Washi.PLAIN -> listOf(WashiInk(tiles(26f) { x, y ->
            listOf(rect(x + 3, y + 6, 5f, .5f), rect(x + 15, y + 3, 4f, .5f), rect(x + 20, y + 14, 3f, .5f),
                rect(x + 6, y + 18, 6f, .5f), rect(x + 14, y + 22, 5f, .5f), rect(x + 1, y + 13, 3f, .5f))
        }, .5f))
        Washi.STRIPE -> {
            val turn = Math.toRadians(38.0)
            val slope = -kotlin.math.tan(turn).toFloat() * (box.h / 2)
            val step = (6 / cos(turn)).toFloat()
            val thick = (1.5f / cos(turn)).toFloat()
            val first = floor(-kotlin.math.abs(slope) / step).toInt() - 1
            WashiInk((first..ceil((box.w - slope) / step).toInt()).map { k ->
                val x = box.x + k * step
                listOf(InkPoint(x - slope, box.y), InkPoint(x - slope + thick, box.y),
                    InkPoint(x + slope + thick, bottom), InkPoint(x + slope, bottom))
            }, .55f).let(::listOf)
        }
        Washi.DOT -> listOf(WashiInk(tiles(9f) { x, y ->
            listOf(oval(x + 2.25f, y + 2.25f, 1.25f, 1.25f), oval(x + 6.75f, y + 6.75f, 1.25f, 1.25f))
        }, .85f))
        Washi.CHECK -> listOf(WashiInk(
            (0..(box.w / 9).toInt()).map { rect(box.x + it * 9, box.y, 4.5f, box.h) } +
                (floor((box.y - mid) / 9).toInt()..((bottom - mid) / 9).toInt()).map { rect(box.x, mid + it * 9, box.w, 4.5f) }, .38f))
        Washi.WAVE -> listOf(WashiInk((floor((box.y - mid) / 6).toInt()..((bottom - mid) / 6).toInt()).map { row ->
            val y = mid + row * 6 + 3
            val xs = List(ceil(box.w / 1.5f).toInt() + 1) { it * 1.5f }
            fun edge(x: Float, d: Float) = InkPoint(box.x + x, y - 1.75f * sin(x * PI / 6).toFloat() + d)
            xs.map { edge(it, -.6f) } + xs.asReversed().map { edge(it, .6f) }
        }, .8f))
        Washi.FLOWER -> {
            val spots = listOf(4.5f to 4.5f, 13.5f to 13.5f)
            listOf(WashiInk(tiles(18f) { x, y -> spots.flatMap { (a, b) -> (0..4).map {
                val t = 2 * PI * it / 5
                oval((x + a + 1.9 * sin(t)).toFloat(), (y + b - 1.9 * cos(t)).toFloat(), 1.15f, 1.7f, t, 12)
            } } }, .92f), WashiInk(tiles(18f) { x, y -> spots.map { (a, b) -> oval(x + a, y + b, .95f, .95f, count = 10) } }, 1f, true),
                WashiInk(tiles(18f) { x, y -> spots.map { (a, b) -> oval(x + 18 - a, y + b, .7f, .7f, count = 8) } }, .5f, true))
        }
    }.map { layer ->
        // 한참 밖에 있는 조각은 그리지 않는다
        WashiInk(layer.shapes.filter { s -> s.any { it.x >= box.x - 3 } && s.any { it.x <= right + 3 } }, layer.alpha, layer.dark)
    }
}

/**
 * 지우개로 문지른 만큼 가리개를 뜯는다. 남은 조각의 끝은 [tornTape]가 톱니로 그린다.
 * null이면 닿지 않은 것이고, 빈 목록이면 다 뜯긴 것이다
 */
fun InkPoints.tearTape(width: Float, from: InkPoint, to: InkPoint, radius: Float, whole: Boolean): List<InkPoints>? {
    if (samples.isEmpty()) return null
    val turn = tapeTurn()
    if (turn != 0f) {
        val o = tapeCentre()
        return flatTape().tearTape(width, from.around(o, -turn), to.around(o, -turn), radius, whole)?.map { part -> part.copy(samples = part.samples.map { it.around(o, turn) }) }
    }
    val b = tapeBox(width)
    // 지나간 선 가운데 띠의 높이에 걸친 부분만 본다
    val top = b.y - radius
    val bottom = b.y + b.h + radius
    var start = 0f
    var end = 1f
    val dy = to.y - from.y
    if (dy == 0f) { if (from.y !in top..bottom) return null } else {
        val a = (top - from.y) / dy
        val c = (bottom - from.y) / dy
        start = max(0f, min(a, c)); end = min(1f, max(a, c))
        if (start > end) return null
    }
    val x1 = from.x + (to.x - from.x) * start
    val x2 = from.x + (to.x - from.x) * end
    val left = min(x1, x2) - radius
    val right = max(x1, x2) + radius
    if (right < b.x || left > b.x + b.w) return null
    if (whole) return emptyList()
    fun piece(x: Float, last: Float) = if (last - x < MIN_TAPE) null else spanTape(x, last, b.y + b.h / 2)
    return listOfNotNull(piece(b.x, left), piece(right, b.x + b.w))
}

/** 이보다 짧게 남은 조각은 함께 떨어진다 */
const val MIN_TAPE = 6f

/** 같은 무늬로 자리만 바꾼 가리개 */
fun InkPoints.spanTape(left: Float, right: Float, y: Float) = copy(samples = listOf(InkPoint(left, y), InkPoint(right, y)), figure = null)

/** 덮고 있는 가리개 한 장 */
class TapeCover(points: InkPoints, width: Float) {
    private val box = points.tapeBox(width); private val turn = points.tapeTurn(); private val o = points.tapeCentre()
    // 가운데에서 이보다 멀면 돌려 보지 않아도 밖이다
    private val reach = (box.w * box.w + box.h * box.h) / 4 + 1
    /** 이 네모에 걸칠 수 있는가. 기운 것은 넉넉히 본다 */
    fun within(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        val r = kotlin.math.sqrt(reach); val x = box.x + box.w / 2; val y = box.y + box.h / 2
        return x + r >= left && x - r <= right && y + r >= top && y - r <= bottom
    }
    fun holds(p: InkPoint): Boolean {
        val dx = p.x - (box.x + box.w / 2); val dy = p.y - (box.y + box.h / 2)
        return dx * dx + dy * dy <= reach && box.containsPoint(if (turn == 0f) p else p.around(o, -turn))
    }
}

/** 덮인 자리 [covers] 밖으로 보이는 부분에 지우개가 닿았는지 본다. 덮인 답은 지우지 않는다 */
fun InkPoints.touchedOutside(covers: List<TapeCover>, width: Float, from: InkPoint, to: InkPoint, radius: Float): Boolean {
    // 지우개가 움직일 때마다 모든 획에 부르는 계산이라 멀리 있는 것은 먼저 뺀다
    val margin = radius + width * 2
    if (!near(from, to, margin)) return false
    val left = min(from.x, to.x) - margin; val right = max(from.x, to.x) + margin
    val top = min(from.y, to.y) - margin; val bottom = max(from.y, to.y) + margin
    fun hidden(p: InkPoint) = covers.any { it.holds(p) }
    val paths = if (figure?.breaks?.isNotEmpty() == true) contours() else listOf(samples)
    for (path in paths) {
        var run = ArrayList<InkPoint>()
        fun hit() = run.isNotEmpty() && eraseInk(copy(samples = run, figure = null), width, from, to, radius, whole = true) != null
        var skipped = false
        for (i in path.indices) {
            val a = path[max(0, i - 1)]
            val b = path[i]
            if (max(a.x, b.x) < left || min(a.x, b.x) > right || max(a.y, b.y) < top || min(a.y, b.y) > bottom) {
                if (hit()) return true
                run = ArrayList(); skipped = true; continue
            }
            if (skipped) { skipped = false; if (!hidden(a)) run.add(a) }
            // 형광펜처럼 점이 둘뿐인 획도 가운데가 덮였는지 보도록 잘게 나눈다
            val steps = max(1, ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / 6f).toInt())
            for (s in 1..steps) {
                val k = s / steps.toFloat()
                val p = if (s == steps) b else a.copy(x = a.x + (b.x - a.x) * k, y = a.y + (b.y - a.y) * k)
                if (!hidden(p)) run.add(p) else { if (hit()) return true; run = ArrayList() }
            }
        }
        if (hit()) return true
    }
    return false
}

/**
 * 지우개로 지우되 가리개 [covers]에 덮인 곳은 남긴다. 화면에서 비우는 자리와 저장되는 자리가 같아야
 * 손을 뗄 때 글씨가 달라져 보이지 않는다. 닿지 않았으면 null이다
 */
fun InkPoints.eraseOutside(covers: List<TapeCover>, width: Float, from: InkPoint, to: InkPoint, radius: Float): List<InkPoints>? {
    if (covers.isEmpty() || figure?.breaks?.isNotEmpty() == true) return eraseInk(this, width, from, to, radius, whole = false)
    val margin = radius + width * 3
    if (samples.isEmpty() || eraseInk(this, width, from, to, radius, whole = true) == null) return null
    fun hidden(p: InkPoint) = covers.any { it.holds(p) }
    if (samples.size == 1) return if (hidden(samples[0])) null else eraseInk(this, width, from, to, radius, whole = false)
    val left = min(from.x, to.x) - margin; val right = max(from.x, to.x) + margin
    val top = min(from.y, to.y) - margin; val bottom = max(from.y, to.y) + margin
    // 덮인 토막과 보이는 토막으로 번갈아 나눈다. 이웃한 토막은 끝 점을 함께 가진다
    val runs = ArrayList<Pair<Boolean, MutableList<InkPoint>>>()
    fun put(a: InkPoint, b: InkPoint, under: Boolean) {
        val last = runs.lastOrNull()
        if (last != null && last.first == under) last.second.add(b) else runs.add(under to mutableListOf(if (last == null) a else a.copy(dt = 0), b))
    }
    for (i in 1..samples.lastIndex) {
        val a = samples[i - 1]; val b = samples[i]
        // 지우개에서 먼 곳은 어차피 남으므로 덮인 것으로 친다
        if (max(a.x, b.x) < left || min(a.x, b.x) > right || max(a.y, b.y) < top || min(a.y, b.y) > bottom) { put(a, b, true); continue }
        val steps = max(1, ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / 3f).toInt())
        fun at(k: Float) = InkPoint(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, a.pressure + (b.pressure - a.pressure) * k, 0, a.tilt + (b.tilt - a.tilt) * k)
        val under = BooleanArray(steps) { hidden(at((it + .5f) / steps)) }
        var start = 0
        while (start < steps) {
            var end = start + 1; while (end < steps && under[end] == under[start]) end++
            val p = if (start == 0) a else at(start / steps.toFloat())
            val q = (if (end == steps) b else at(end / steps.toFloat())).copy(dt = b.dt * end / steps - b.dt * start / steps)
            put(p, q, under[start]); start = end
        }
    }
    var cut = false
    val out = ArrayList<MutableList<InkPoint>>()
    for ((under, run) in runs) {
        val kept = if (under) null else eraseInk(copy(samples = run, figure = null), width, from, to, radius, whole = false)
        if (kept != null) cut = true
        for (part in kept?.map { it.samples } ?: listOf(run)) {
            val last = out.lastOrNull(); val head = part.first()
            // 잘리지 않은 이음매는 다시 붙인다
            if (last != null && head === run.first() && last.last().let { it.x == head.x && it.y == head.y }) last.addAll(part.subList(1, part.size)) else out.add(part.toMutableList())
        }
    }
    return if (cut) out.filter { it.size >= 2 }.map { copy(samples = it, figure = null) } else null
}
