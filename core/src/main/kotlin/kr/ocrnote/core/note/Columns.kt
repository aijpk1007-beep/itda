package kr.ocrnote.core.note

/**
 * 두 단으로 짜인 쪽을 읽는 차례대로 나눈다. 가운데를 가로지르는 제목이나 그림 설명은 한 덩어리로 두고,
 * 그 사이는 왼쪽 단, 오른쪽 단 차례다. 단이 없으면 쪽 전체 하나를 돌려준다.
 */
fun readingParts(lines: List<PaperBox>, width: Float, height: Float): List<PaperBox> {
    val whole = listOf(PaperBox(0f, 0f, width, height))
    if (lines.size < 10) return whole
    // 가로지르는 줄이 가장 적은 세로 자리를 찾는다. 가운데에 가까운 쪽을 고른다
    val gutter = (30..70).map { it / 100f * width }.minWith(compareBy({ x -> lines.count { it.x < x && it.x + it.w > x } }, { x -> kotlin.math.abs(x - width / 2) }))
    fun side(b: PaperBox) = when { b.x + b.w <= gutter -> -1; b.x >= gutter -> 1; else -> 0 }
    val left = lines.filter { side(it) < 0 }; val right = lines.filter { side(it) > 0 }
    if (left.size < 4 || right.size < 4 || lines.size - left.size - right.size > lines.size * .35f) return whole
    // 두 단이 위아래로 겹치지 않으면 들여 쓴 것이지 단이 아니다
    val both = minOf(left.maxOf { it.y + it.h }, right.maxOf { it.y + it.h }) - maxOf(left.minOf { it.y }, right.minOf { it.y })
    if (both < height * .12f) return whole

    val runs = ArrayList<MutableList<PaperBox>>(); var last = 9
    for (b in lines.sortedBy { it.y + it.h / 2 }) { val kind = if (side(b) == 0) 0 else 1; if (kind != last) { runs += mutableListOf(b); last = kind } else runs.last() += b }
    val pad = width * .02f
    val l = (left.minOf { it.x } - pad).coerceAtLeast(0f); val r = (right.maxOf { it.x + it.w } + pad).coerceAtMost(width)
    val out = ArrayList<PaperBox>(); var top = 0f
    runs.forEachIndexed { i, run ->
        val end = if (i == runs.lastIndex) height else ((run.maxOf { it.y + it.h } + runs[i + 1].minOf { it.y }) / 2).coerceIn(top, height)
        if (end - top < 1f) return@forEachIndexed
        val sides = run.map(::side)
        if (-1 in sides && 1 in sides) { out += PaperBox(l, top, gutter - l, end - top); out += PaperBox(gutter, top, r - gutter, end - top) }
        // 가로지르는 것과 한쪽에만 있는 것은 이어 붙인다
        else if (out.isNotEmpty() && out.last().w == width) out[out.lastIndex] = out.last().let { it.copy(h = end - it.y) }
        else out += PaperBox(0f, top, width, end - top)
        top = end
    }
    return out
}
