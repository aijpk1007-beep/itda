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

/** 글자마다의 자리를 알 때 [line] 줄에서 찾은 말의 진짜 자리들. 띄어쓰기는 가리지 않고 초성으로도 찾는다. 그 줄이 없거나 말이 없으면 비어 있다 */
fun wordBoxes(rows: List<List<PdfBox>>, line: PaperBox, query: String): List<PaperBox> {
    val want = searchKey(query); val first = isInitialQuery(query); val mid = line.y + line.h / 2
    val row = rows.filter { r -> r.isNotEmpty() && mid in r.minOf { it.top }..r.maxOf { it.bottom } }.minByOrNull { r -> kotlin.math.abs(r.minOf { it.left } - line.x) + kotlin.math.abs(r.minOf { it.top } - line.y) }?.sortedBy { it.left } ?: return emptyList()
    val chars = StringBuilder(); val at = ArrayList<Int>()
    row.forEachIndexed { i, c -> for (ch in if (first) searchInitials(c.text) else searchKey(c.text)) { chars.append(ch); at += i } }
    val out = ArrayList<PaperBox>(); var i = if (want.isEmpty()) -1 else chars.indexOf(want)
    while (i >= 0) { val l = row[at[i]].left; out += PaperBox(l, line.y, row[at[i + want.length - 1]].right - l, line.h); i = chars.indexOf(want, i + want.length) }
    return out
}

/** 손글씨를 읽은 후보들. 한 줄에 하나씩이고 맨 앞이 가장 그럴듯하다. 찾을 때는 후보끼리 이어 붙지 않게 줄마다 따로 정리한다 */
fun handKey(heard: String) = heard.lines().joinToString("\n", transform = ::searchKey)
fun handInitials(heard: String) = heard.lines().joinToString("\n", transform = ::searchInitials)
/** 후보 가운데 [query]가 든 것. 없으면 맨 앞 */
fun handLine(heard: String, query: String) = heard.lines().let { l -> l.firstOrNull { findMatch(it, query) != null } ?: l.first() }
