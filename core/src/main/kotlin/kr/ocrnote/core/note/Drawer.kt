package kr.ocrnote.core.note

import kotlin.math.abs

/** 넣을 그림 하나의 모양. [ratio]는 너비 나누기 높이, [pixels]는 너비의 픽셀 수(모르면 0) */
data class PhotoShape(val ratio: Float, val pixels: Int = 0)

/**
 * 사진을 쪽에 놓을 자리. [at]이 가운데다. 여러 장은 줄마다 높이를 맞추고, 네 장은 두 장씩 놓는다.
 * 쪽 밖으로는 나가지 않는다.
 */
fun arrange(shapes: List<PhotoShape>, at: InkPoint, width: Float, height: Float): List<PaperBox> {
    if (shapes.isEmpty()) return emptyList()
    val gap = width * .02f; val edge = width * .015f; val out = ArrayList<PaperBox>()
    fun ratio(s: PhotoShape) = s.ratio.takeIf { it.isFinite() && it > 0 }?.coerceIn(.1f, 10f) ?: 1f
    var tall: Float; val wide: Float
    if (shapes.size == 1) {
        val r = ratio(shapes[0]); var w = minOf(width * .48f, height * .32f * r)
        // 작은 그림은 흐려지지 않게 둔다. 너무 작으면 잡기 어렵다
        if (shapes[0].pixels > 0) w = minOf(w, maxOf(shapes[0].pixels * POINTS_PER_PIXEL, 60f))
        out += PaperBox(0f, 0f, w, w / r); wide = w; tall = w / r
    } else {
        val cols = if (shapes.size == 4) 2 else minOf(3, shapes.size); wide = minOf(width * .94f, width * .3f * cols); tall = 0f
        for (row in shapes.chunked(cols)) {
            val h = minOf(width * .4f, (wide - gap * (row.size - 1)) / row.sumOf { ratio(it).toDouble() }.toFloat()); var x = 0f
            for (s in row) { val w = h * ratio(s); out += PaperBox(x, tall, w, h); x += w + gap }
            tall += h + gap
        }
        tall -= gap
    }
    // 한 쪽보다 길면 통째로 줄인다
    val k = minOf(1f, (height - 2 * edge) / tall)
    val x = (at.x - wide * k / 2).coerceIn(edge, maxOf(edge, width - wide * k - edge)); val y = (at.y - tall * k / 2).coerceIn(edge, maxOf(edge, height - tall * k - edge))
    return out.map { PaperBox(x + it.x * k, y + it.y * k, it.w * k, it.h * k) }
}

fun area(loop: List<InkPoint>): Float {
    var s = 0f
    for (i in loop.indices) { val a = loop[i]; val b = loop[(i + 1) % loop.size]; s += a.x * b.y - b.x * a.y }
    return abs(s) / 2
}

fun within(p: InkPoint, loop: List<InkPoint>): Boolean {
    var inside = false; var j = loop.lastIndex
    for (i in loop.indices) {
        val a = loop[i]; val b = loop[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}

/** 펜으로 두른 칸들. 넓이의 40%가 안에 들면 고른 것이다. 한 칸 안에 작게 둘렀으면 그 칸을 고른다 */
fun roped(loop: List<InkPoint>, cells: List<PaperBox>): List<Int> {
    if (loop.size < 3) return emptyList()
    val hits = cells.indices.filter { i ->
        val c = cells[i]; var n = 0
        for (a in 0 until 5) for (b in 0 until 5) if (within(InkPoint(c.x + c.w * (a + .5f) / 5, c.y + c.h * (b + .5f) / 5), loop)) n++
        n >= 10
    }
    if (hits.isNotEmpty() || cells.isEmpty()) return hits
    val m = InkPoint(loop.map { it.x }.average().toFloat(), loop.map { it.y }.average().toFloat())
    return listOfNotNull(cells.indices.firstOrNull { i -> val c = cells[i]; m.x in c.x..c.x + c.w && m.y in c.y..c.y + c.h && area(loop) > c.w * c.h * .02f })
}
