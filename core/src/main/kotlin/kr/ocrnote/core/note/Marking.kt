package kr.ocrnote.core.note

import kotlin.math.*

enum class LineStyle { SOLID, DOT, DASH, WAVE, DOUBLE }
enum class MarkerMode { FIT, FREE, STRAIGHT, UNDERLINE, BOX }

// 형광펜이 칠하는 높이: 글자 전체, 아래 절반, 아래 1/3(밑줄 느낌).
enum class MarkerReach(val label: String, val fraction: Float) {
    FULL("전체", 1f), HALF("아래 절반", .5f), THIRD("아래 1/3", 1f / 3);
}

data class Mark(val points: InkPoints, val width: Float)

// Clip the actual pen segment to the cell, including sparse samples between rows.
private fun PdfBox.hit(a: InkPoint, b: InkPoint): Boolean {
    var start = 0f
    var end = 1f
    fun clip(x: Float, delta: Float, low: Float, high: Float): Boolean {
        if (delta == 0f) return x in low..high
        val u = (low - x) / delta
        val v = (high - x) / delta
        start = max(start, min(u, v))
        end = min(end, max(u, v))
        return start <= end
    }
    return clip(a.x, b.x-a.x, left, right) && clip(a.y, b.y-a.y, top, bottom)
}

/** 끄는 쪽으로 곧은 선의 끝. 가로나 세로에서 10도 안쪽이면 딱 맞춘다 */
fun straightEnd(from: InkPoint, to: InkPoint): InkPoint {
    val dx = abs(to.x - from.x); val dy = abs(to.y - from.y); val near = tan(Math.toRadians(10.0)).toFloat()
    return if (dy <= dx * near) to.copy(y = from.y) else if (dx <= dy * near) to.copy(x = from.x) else to
}

fun marks(ink: InkPoints, width: Float, mode: MarkerMode, rows: List<List<PdfBox>>,
    reach: MarkerReach = MarkerReach.FULL): List<Mark> {
    val p = ink.samples
    if (p.isEmpty()) return emptyList()
    // 손으로 긋는 선은 굵기만 줄이고, 글자 맞춤은 줄의 아래쪽만 칠한다.
    val drawn = if (mode == MarkerMode.UNDERLINE) width else width * reach.fraction
    if (mode == MarkerMode.FREE) return listOf(Mark(ink, drawn))
    fun line(x: Float, end: Float, y: Float, size: Float, band: Boolean = false) =
        Mark(InkPoints(listOf(InkPoint(x,y), InkPoint(end,y)), 0, ink.style, band, cover = ink.cover), size)
    // 네모 가리개는 끈 만큼의 높이를 갖는다. 띠와 똑같이 저장한다
    if (mode == MarkerMode.BOX) return listOf(line(p.first().x, p.last().x, (p.first().y+p.last().y)/2, max(8f, abs(p.last().y-p.first().y))))
    if (mode == MarkerMode.STRAIGHT) {
        val a = p.first(); val b = straightEnd(a, p.last())
        return listOf(Mark(InkPoints(listOf(InkPoint(a.x, a.y), InkPoint(b.x, b.y)), 0, ink.style, cover = ink.cover), drawn))
    } else {
        val matches = rows.mapNotNull { row ->
            val cells = row.filter { cell ->
                cell.right > cell.left && cell.bottom > cell.top && cell.text.isNotBlank() &&
                    ink.near(InkPoint(cell.left, cell.top), InkPoint(cell.right, cell.bottom), 0f) &&
                    p.indices.any { cell.hit(p[max(0,it-1)], p[it]) }
            }
            if (cells.isEmpty()) return@mapNotNull null
            val left = cells.minOf { it.left }
            val right = cells.maxOf { it.right }
            val top = row.minOf { it.top }
            val bottom = row.maxOf { it.bottom }
            val height = (bottom - top) * reach.fraction
            val center = bottom - height / 2
            if (mode == MarkerMode.UNDERLINE) {
                line(left, right, bottom + width * 1.5f, width)
            } else if (ink.style == LineStyle.SOLID) {
                line(left, right, center, height, true)
            } else {
                // Leave room for both round caps and the vertical offset of the pattern.
                val offset = ink.style == LineStyle.WAVE || ink.style == LineStyle.DOUBLE
                val thickness = min(right - left, if (offset) height / 3 else height)
                line(left + thickness / 2, right - thickness / 2, center, thickness)
            }
        }
        if (matches.isNotEmpty()) return matches
    }
    return listOf(line(p.first().x, p.last().x, (p.first().y+p.last().y)/2, drawn))
}

/** 자유롭게 긋는 형광펜이 지나갈 줄. 손떨림을 [InkPoints.smoothing]만큼 고른다. 양 끝은 그대로 두고, 멀리 떨어진 점은 섞지 않아 모서리가 남는다 */
fun InkPoints.markerLines(width: Float): List<List<InkPoint>> {
    if (figure != null || samples.size < 4) return paths(width)
    val time = LongArray(samples.size); for (i in 1..samples.lastIndex) time[i] = time[i - 1] + samples[i].dt.coerceAtLeast(1)
    val half = 6L + smoothing.coerceIn(0, 100) * 3 / 10; val far = max(1f, width * .4f)
    fun near(a: InkPoint, b: InkPoint) = hypot(a.x - b.x, a.y - b.y) <= far
    val even = samples.mapIndexed { i, p ->
        val reach = min(half, min(time[i] - time[0], time.last() - time[i])); var x = p.x; var y = p.y; var n = 1
        // 앞뒤로 같은 수만큼만 섞어야 줄이 한쪽으로 쏠리지 않는다
        var k = 1
        while (i - k >= 0 && i + k <= samples.lastIndex) {
            val a = samples[i - k]; val b = samples[i + k]
            if (time[i] - time[i - k] > reach || time[i + k] - time[i] > reach || !near(a, p) || !near(b, p)) break
            x += a.x + b.x; y += a.y + b.y; n += 2; k++
        }
        p.copy(x = x / n, y = y / n)
    }
    return copy(samples = even).paths(width)
}

/** 점들을 지나는 부드러운 곡선. 화면과 PDF가 같은 곡선을 쓴다. 점이 하나면 그 자리에 동그란 점을 남긴다 */
inline fun List<InkPoint>.flow(sharp: Boolean, move: (Float, Float) -> Unit, line: (Float, Float) -> Unit, curve: (Float, Float, Float, Float) -> Unit) {
    if (isEmpty()) return
    move(first().x, first().y)
    if (!sharp && size > 2) for (i in 1 until lastIndex) { val p = get(i); val q = get(i + 1); curve(p.x, p.y, (p.x + q.x) / 2, (p.y + q.y) / 2) }
    else for (i in 1 until lastIndex) line(get(i).x, get(i).y)
    line(last().x, last().y)
}

/** [at]에 있거나 바로 곁에 있는 글 한 줄의 높이. 형광펜이 글자 크기에 맞춰 굵기를 정하는 데 쓴다 */
fun lineHeight(rows: List<PaperBox>, at: InkPoint): Float? {
    var best: Float? = null; var least = Float.MAX_VALUE
    for (r in rows) {
        if (r.h < 2f) continue
        val dx = max(0f, max(r.x - at.x, at.x - r.x - r.w)); val dy = max(0f, max(r.y - at.y, at.y - r.y - r.h))
        if (dx > r.h * 1.5f || dy > r.h * .7f) continue
        // 겹쳐 있으면 가운데가 가까운 줄이다
        val d = dx + dy * 2 + abs(r.y + r.h / 2 - at.y) * .1f
        if (d < least) { least = d; best = r.h }
    }
    return best
}
fun List<PdfBox>.around(): PaperBox? { val l = filter { it.text.isNotBlank() && it.right > it.left && it.bottom > it.top }.ifEmpty { return null }
    val x = l.minOf { it.left }; val y = l.minOf { it.top }; return PaperBox(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y) }

// Arc length is continuous across input events, independent of stylus sampling rate.
fun InkPoints.paths(width: Float): List<List<InkPoint>> {
    if (figure?.breaks?.isNotEmpty() == true) return contours().flatMapIndexed { index, path ->
        if (index > 0 && figure.kind == ShapeKind.ARROW) listOf(path)
        else copy(samples = path, figure = null).paths(width)
    }
    if (samples.size < 2 || style == LineStyle.SOLID || width <= 0f) return listOf(samples)
    val paths = mutableListOf<MutableList<InkPoint>>()
    val other = mutableListOf<InkPoint>()
    var distance = 0.0
    var next = 0.0
    val unit = width.toDouble().coerceAtLeast(.25)
    var drawing = false
    for (index in 1 until samples.size) {
        val a = samples[index-1]
        val b = samples[index]
        val dx = b.x-a.x
        val dy = b.y-a.y
        val len = hypot(dx,dy)
        if (len > 0f) {
            val end = distance + len
            fun at(d: Double, offset: Float = 0f): InkPoint {
                val t = ((d-distance)/len).toFloat()
                return InkPoint(a.x+t*dx-offset*dy/len, a.y+t*dy+offset*dx/len,
                    a.pressure+t*(b.pressure-a.pressure), tilt = a.tilt+t*(b.tilt-a.tilt))
            }
            when (style) {
                LineStyle.DOUBLE -> {
                    if (paths.isEmpty()) {
                        paths.add(mutableListOf(at(distance,width)))
                        other.add(at(distance,-width))
                    }
                    paths.first().add(at(end,width))
                    other.add(at(end,-width))
                }
                LineStyle.WAVE -> {
                    if (paths.isEmpty()) paths.add(mutableListOf())
                    fun wave(d: Double) = at(d, width * sin(PI*d/(3*unit)).toFloat())
                    while (next < end) {
                        paths.first().add(wave(next))
                        next += unit/2
                    }
                    paths.first().add(wave(end))
                }
                LineStyle.DOT -> while (next <= end) {
                    paths.add(mutableListOf(at(next), at(next)))
                    next += 2.5*unit
                }
                LineStyle.DASH -> {
                    while (next <= end) {
                        if (drawing) paths.last().add(at(next)) else paths.add(mutableListOf(at(next)))
                        drawing = !drawing
                        next += if (drawing) 4*unit else 3*unit
                    }
                    if (drawing) paths.last().add(b)
                }
                else -> Unit
            }
            distance = end
        }
    }
    if (other.isNotEmpty()) paths.add(other)
    return paths.ifEmpty { listOf(samples) }
}

// Rounded rectangle around the stored centre line, also after lasso rotation.
fun InkPoints.bandOutline(width: Float): List<InkPoint> {
    val a = samples.first()
    val b = samples.last()
    val angle = atan2(b.y-a.y, b.x-a.x)
    val radius = min(width*.12f, hypot(b.x-a.x,b.y-a.y)/2)
    return buildList {
        repeat(4) { corner ->
            val origin = if (corner in 1..2) b else a
            val x = if (origin === a) radius else -radius
            val y = (width/2-radius) * if (corner < 2) -1 else 1
            for (i in 0..4) {
                val theta = angle + PI*(1 + corner*.5 + i*.125)
                add(InkPoint(origin.x+x*cos(angle)-y*sin(angle)+radius*cos(theta).toFloat(),
                    origin.y+x*sin(angle)+y*cos(angle)+radius*sin(theta).toFloat()))
            }
        }
    }
}

fun PdfBox.place(x: Float, y: Float, sx: Float, sy: Float) =
    PdfBox(text, x+left*sx, y+top*sy, x+right*sx, y+bottom*sy)

// Some recognizers expose only word bounds. Approximate cells only in that case.
fun PdfBox.cells(): List<PdfBox> {
    val count = text.codePointCount(0, text.length)
    if (count <= 1) return listOf(this)
    val step = (right-left)/count
    var offset = 0
    return List(count) { i ->
        val start = offset
        offset = text.offsetByCodePoints(offset, 1)
        copy(text = text.substring(start, offset), left = left+i*step, right = left+(i+1)*step)
    }
}

// 가리개 한 조각의 자리. 같은 줄에서 서로 닿거나 거의 닿는 조각은 한 묶음으로 열고 닫는다.
data class TapeBox(val id: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

fun tapeGroup(tapes: List<TapeBox>, id: String, gap: Float = 8f): Set<String> {
    val start = tapes.find { it.id == id } ?: return setOf(id)
    fun near(a: TapeBox, b: TapeBox): Boolean {
        val overlap = min(a.bottom, b.bottom) - max(a.top, b.top)
        val sameLine = overlap > 0f && overlap >= min(a.bottom - a.top, b.bottom - b.top) / 2
        val between = max(a.left, b.left) - min(a.right, b.right)
        return sameLine && between <= gap
    }
    val group = linkedSetOf(start)
    val queue = ArrayDeque(listOf(start))
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        for (other in tapes) if (other !in group && near(current, other)) {
            group.add(other)
            queue.addLast(other)
        }
    }
    return group.mapTo(linkedSetOf()) { it.id }
}
