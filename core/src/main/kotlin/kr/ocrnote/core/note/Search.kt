package kr.ocrnote.core.note

// 검색 색인용 글자 정리. 띄어쓰기를 없애고 소문자로 맞추며, 한글은 초성 문자열도 만든다.
private val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"

private fun Char.initial(): Char =
    if (this in '\uAC00'..'\uD7A3') INITIALS[(this - '\uAC00') / 588] else this

fun searchKey(text: String): String = buildString {
    for (c in text) if (!c.isWhitespace()) append(c.lowercaseChar())
}

fun searchInitials(text: String): String = buildString {
    for (c in text) if (!c.isWhitespace()) append(c.lowercaseChar().initial())
}

fun isInitialQuery(query: String): Boolean {
    val key = searchKey(query)
    return key.isNotEmpty() && key.all { it in INITIALS }
}

data class TextMatch(val start: Int, val end: Int)

// 원문 위치를 돌려준다. 띄어쓰기는 무시하고, 초성만 입력하면 초성끼리 비교한다.
fun findMatch(text: String, query: String): TextMatch? {
    val key = searchKey(query)
    if (key.isEmpty()) return null
    val initials = isInitialQuery(query)
    val positions = ArrayList<Int>(text.length)
    val flat = StringBuilder(text.length)
    for ((i, c) in text.withIndex()) {
        if (c.isWhitespace()) continue
        positions += i
        flat.append(if (initials) c.lowercaseChar().initial() else c.lowercaseChar())
    }
    val at = flat.indexOf(key)
    if (at < 0) return null
    return TextMatch(positions[at], positions[at + key.length - 1] + 1)
}

data class Snippet(val before: String, val match: String, val after: String)

fun snippetOf(text: String, found: TextMatch, radius: Int = 18): Snippet {
    val line = text.lineStart(found.start)
    val lineEnd = text.indexOf('\n', found.end).let { if (it < 0) text.length else it }
    val from = maxOf(line, found.start - radius)
    val to = minOf(lineEnd, found.end + radius)
    return Snippet(
        (if (from > line) "…" else "") + text.substring(from, found.start),
        text.substring(found.start, found.end),
        text.substring(found.end, to) + if (to < lineEnd) "…" else "",
    )
}

private fun String.lineStart(index: Int) = lastIndexOf('\n', index - 1).let { if (it < 0) 0 else it + 1 }

// SQL LIKE 와일드카드를 글자 그대로 찾도록 막는다. ESCAPE '\' 와 함께 쓴다.
fun likeEscape(value: String) = value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

val DEFAULT_TAGS = listOf("중요" to 0xFFE0A526.toInt())

/** 이름 차례. 숫자는 크기대로라서 "2장"이 "10장"보다 앞이다 */
val naturalNames: Comparator<String> = Comparator { a, b ->
    var i = 0; var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            val x = a.drop(i).takeWhile(Char::isDigit); val y = b.drop(j).takeWhile(Char::isDigit)
            val m = x.trimStart('0'); val n = y.trimStart('0')
            val c = compareValues(m.length, n.length).takeIf { it != 0 } ?: m.compareTo(n)
            if (c != 0) return@Comparator c
            i += x.length; j += y.length
        } else {
            val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (c != 0) return@Comparator c
            i++; j++
        }
    }
    (a.length - i).compareTo(b.length - j)
}

// 선택 영역을 발췌 카드에 담을 때 여백을 둔 쪽 크기.
const val EXCERPT_MARGIN = 12f
