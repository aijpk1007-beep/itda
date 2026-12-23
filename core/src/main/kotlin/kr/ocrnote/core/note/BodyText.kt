package kr.ocrnote.core.note

import kr.itda.core.MemoText

/** 글에 적은 "10:00 - 11:30 할 일". [from]부터 [to] 앞까지가 시각 글자다 */
data class TimeLine(val start: Int, val end: Int, val name: String, val from: Int, val to: Int)

private val timed = Regex("""^(\s*(?:[•☐☑] |\d{1,2}\. )?)(\d{1,2})(?::(\d{2})|시(?:\s*(\d{1,2})분)?)\s*[-~–]\s*(\d{1,2})(?::(\d{2})|시(?:\s*(\d{1,2})분)?)\s+(\S.*)$""")

/** 시간을 쓴 줄을 찾는다. 끝이 시작보다 늦고 24시를 넘지 않아야 한다 */
fun timeLines(text: String): List<TimeLine> {
    val out = mutableListOf<TimeLine>(); var at = 0
    for (line in text.split('\n')) {
        timed.find(line)?.let { m ->
            fun n(i: Int) = m.groupValues[i].toIntOrNull() ?: 0
            val a = n(2) * 60 + n(3) + n(4); val b = n(5) * 60 + n(6) + n(7)
            val minutes = listOf(n(3), n(4), n(6), n(7)).all { it < 60 }
            if (minutes && b > a && b <= 24 * 60) out += TimeLine(a, b, m.groupValues[8].trim().take(40), at + m.groups[2]!!.range.first, at + m.groups[8]!!.range.first)
        }
        at += line.length + 1
    }
    return out
}

/** 제목 글자. 줄 높이는 보통 줄과 같아서 줄 친 종이에서도 어긋나지 않는다 */
val TITLE = Letter(size = 28, bold = true, spacing = 100)

data class Typed(val text: String, val format: Formatting, val cursor: Int, /** 이어서 칠 글자 모양. null이면 앞 글자를 따른다 */ val typing: Letter?)

/**
 * 본문에 한 번 친 결과. 번호, 점, 체크 목록은 메모와 같은 규칙이고 `# `은 제목이 된다.
 * 제목에서 줄을 바꾸면 보통 글로 돌아온다.
 */
fun typeBody(old: String, format: Formatting, new: String, cursor: Int, typing: Letter?): Typed {
    val from = minOf(cursor, old.commonPrefixWith(new).length)
    val typed = format.edited(old, new, from, typing)
    val line = new.lastIndexOf('\n', cursor - 1) + 1
    val one = new.length == old.length + 1 && cursor > 0
    if (one && new.substring(line, cursor) == "# ") {
        val text = new.removeRange(line, cursor)
        val end = text.indexOf('\n', line).let { if (it < 0) text.length else it }
        return Typed(text, typed.replace(line, cursor, 0, Letter()).apply(line, end) { TITLE }, line, TITLE)
    }
    if (one && new[cursor - 1] == '\n' && typed.at(maxOf(0, cursor - 2)).let { it.size == TITLE.size && it.bold } && cursor > 1)
        return Typed(new, typed.apply(cursor - 1, cursor) { Letter() }, cursor, Letter())
    val (text, at) = MemoText.typed(old, new, cursor)
    if (text == new) return Typed(new, typed, cursor, typing)
    val same = text.commonPrefixWith(new).length; val tail = minOf(text.length, new.length).minus(same).coerceAtMost(text.commonSuffixWith(new).length)
    return Typed(text, typed.replace(same, new.length - tail, text.length - tail - same, typed.at(maxOf(0, same - 1))), at, typing)
}

/** 커서가 있는 줄을 제목, 번호, 점, 체크로 바꾸거나 되돌린다. [mark]는 "# ", "1. ", "• ", "☐ " */
fun markBody(text: String, format: Formatting, cursor: Int, mark: String): Typed {
    val a = text.lastIndexOf('\n', cursor - 1) + 1
    val b = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
    if (mark == "# ") {
        val on = a < b && format.at(a).let { it.size == TITLE.size && it.bold }
        val style = if (on) Letter() else TITLE
        return Typed(text, format.apply(a, b) { style }, cursor, style)
    }
    val (next, at) = MemoText.mark(text, cursor, mark)
    val same = next.commonPrefixWith(text).length; val tail = minOf(next.length, text.length).minus(same).coerceAtMost(next.commonSuffixWith(text).length)
    return Typed(next, format.replace(same, text.length - tail, next.length - tail - same, Letter()), at, null)
}

/** [a]부터 [b] 앞까지의 모양 */
fun Formatting.slice(a: Int, b: Int): Formatting = Formatting(runs.mapNotNull { r ->
    val x = maxOf(a, r.start); val y = minOf(b, r.end)
    if (x < y) StyledRange(x - a, y - a, r.style) else null
}, fill, border)

/** 쪽을 넘친 글을 [at]에서 나눠 다음 쪽 글 앞에 붙인다. 줄바꿈이 넘어가는 자리면 그 줄바꿈은 없앤다 */
class Spill(val here: String, val hereFormat: Formatting, val next: String, val nextFormat: Formatting)
fun spillBody(text: String, format: Formatting, at: Int, next: String, nextFormat: Formatting): Spill {
    val end = if (at > 0 && text[at - 1] == '\n') at - 1 else at
    val moved = text.substring(at); val gap = if (next.isEmpty() || moved.endsWith('\n')) "" else "\n"
    val shift = moved.length + gap.length
    return Spill(text.substring(0, end), format.slice(0, end), moved + gap + next,
        Formatting(format.slice(at, text.length).runs + nextFormat.runs.map { StyledRange(it.start + shift, it.end + shift, it.style) }, nextFormat.fill, nextFormat.border))
}

/** 커서가 있는 목록. 목록 밖이면 마지막 번호나 체크 목록이다. flow로 보낼 때 쓴다 */
fun listAt(text: String, cursor: Int): String {
    val lines = text.split('\n'); val listed = Regex("^(?:[•☐☑] |\\d{1,2}\\. )\\S")
    fun kind(i: Int) = lines.getOrNull(i)?.takeIf { listed.containsMatchIn(it) }?.first()?.let { if (it.isDigit()) '1' else if (it == '☑') '☐' else it }
    val here = text.take(cursor.coerceIn(0, text.length)).count { it == '\n' }
    val i = if (kind(here) != null) here else lines.indices.lastOrNull { kind(it).let { k -> k == '1' || k == '☐' } } ?: return ""
    var a = i; var b = i; val k = kind(i)
    while (kind(a - 1) == k) a--; while (kind(b + 1) == k) b++
    return MemoText.toStore(lines.subList(a, b + 1).joinToString("\n"))
}
