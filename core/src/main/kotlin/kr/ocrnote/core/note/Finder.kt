package kr.ocrnote.core.note

/** 글자를 읽을 차례. 지금 보는 쪽부터 가까운 쪽으로 번져 나간다 */
fun nearFirst(count: Int, at: Int): List<Int> {
    if (count <= 0) return emptyList()
    val from = at.coerceIn(0, count - 1)
    return buildList(count) { add(from); for (d in 1 until count) { if (from + d < count) add(from + d); if (from - d >= 0) add(from - d) } }
}

/** 찾은 말 둘레를 [aspect](너비÷높이) 모양으로 잘라 낼 자리. 쪽 밖으로 나가지 않는다 */
fun hitCrop(box: PaperBox, width: Float, height: Float, aspect: Float): PaperBox {
    var h = maxOf(box.h * 3.2f, height * .05f); var w = h * aspect
    // 긴 말은 다 보이게, 좁은 쪽은 쪽 너비에 맞춘다
    if (w < box.w * 1.15f) { w = box.w * 1.15f; h = w / aspect }
    if (w > width) { w = width; h = w / aspect }
    if (h > height) { h = height; w = minOf(width, h * aspect) }
    return PaperBox((box.x + box.w / 2 - w / 2).coerceIn(0f, width - w), (box.y + box.h / 2 - h / 2).coerceIn(0f, height - h), w, h)
}

/** 한 줄의 자리만 알 때 그 안에서 찾은 말이 있을 자리를 글자 수로 어림한다 */
fun wordBox(line: PaperBox, text: String, query: String): PaperBox {
    val m = findMatch(text, query) ?: return line
    if (text.isEmpty() || line.w <= 0f) return line
    return line.copy(x = line.x + line.w * m.start / text.length, w = line.w * (m.end - m.start) / text.length)
}
