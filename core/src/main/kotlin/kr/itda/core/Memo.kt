package kr.itda.core

import java.time.DayOfWeek
import java.time.LocalDate

/** 일정이나 날짜에 걸리는 것. 메모이거나 공책, 교재 쪽, 사진이다 */
sealed interface Tied {
    val id: String; val order: Long; val eventId: String?; val day: LocalDate?
    val title: String
}

/**
 * 공책이나 교재를 가리키는 이음. 자료를 복사하지 않고 고유 번호로만 가리켜서 이름이나 폴더가 바뀌어도 그대로다.
 * [pageId]가 없으면 공책 한 권, 있으면 그 쪽이다. [name]은 원본이 없어졌을 때 보일 이름이다.
 */
data class Tie(override val id: String, val noteId: String, val pageId: String?, val page: Int, val name: String, val textbook: Boolean, override val order: Long, override val eventId: String? = null, override val day: LocalDate? = null,
    /** 쪽의 한 부분만 이었으면 그 자리 */ val area: String? = null,
    /** 일정이나 날이 아니라 다른 문서나 노트의 자리에 이었으면 그곳. 이때 [eventId]와 [day]는 비어 있다 */ val to: Place? = null) : Tied {
    /** 공책이 아니라 사진 한 장을 이었는지 */
    val photo: Boolean get() = noteId.startsWith(PHOTO)
    /** 메모를 한 곳 더 이은 것이면 그 메모의 번호 */
    val memoId: String? get() = noteId.takeIf { it.startsWith(MEMO) }?.removePrefix(MEMO)
    /** 모아 둔 링크를 이은 것이면 그 링크의 번호 */
    val linkId: String? get() = noteId.takeIf { it.startsWith(LINK) }?.removePrefix(LINK)
    override val title: String get() = if (pageId == null) name else "$name ${page + 1}쪽" + if (area != null) " 일부" else ""
    fun same(o: Tie) = noteId == o.noteId && pageId == o.pageId && area == o.area
    val place: Place get() = Place(noteId, pageId, page, name, textbook, area)
    /** 이은 곳에서 거꾸로 본 이음. 번호는 같다 */
    fun flip(): Tie? = to?.let { Tie(id, it.noteId, it.pageId, it.page, it.name, it.textbook, order, area = it.area, to = place) }

    companion object {
        /** 사진은 [noteId]를 이것으로 시작하고 뒤에 사진 번호를 붙인다 */
        const val PHOTO = "photo:"
        /** 메모를 두 곳 넘게 이을 때 [noteId] 앞에 붙인다 */
        const val MEMO = "memo:"
        /** 모아 둔 링크를 이을 때 [noteId] 앞에 붙인다 */
        const val LINK = "link:"
        fun of(x: Link) = Tie("", LINK + x.id, null, 0, x.name.take(80), false, 0)
        fun of(m: Memo) = Tie("", MEMO + m.id, null, 0, m.title.take(40), false, m.order)
    }
}

/** 문서나 노트의 한 자리. [pageId]가 없으면 한 권이다 */
data class Place(val noteId: String, val pageId: String?, val page: Int, val name: String, val textbook: Boolean, val area: String? = null) {
    fun tie(id: String = "", order: Long = 0) = Tie(id, noteId, pageId, page, name, textbook, order, area = area)
    val title: String get() = tie().title
    /** 이 쪽을 볼 때 함께 보일 자리인가. 한 권을 이은 것은 어느 쪽에서나 보인다 */
    fun on(note: String, seen: String?) = noteId == note && (seen == null || pageId == null || pageId == seen)
}

/** 메모. 쓴 날은 저절로 남고, 이은 일정([eventId])이나 둔 날([day])은 따로 둔다 */
data class Memo(override val id: String, val text: String, val written: LocalDate, override val order: Long, override val eventId: String? = null, override val day: LocalDate? = null) : Tied {
    override val title: String get() = MemoText.lines(text).firstOrNull { it.text.isNotBlank() }?.text?.trim().orEmpty()
}

enum class LineKind { PLAIN, NUMBER, DOT, CHECK, DONE, TITLE }
data class Line(val kind: LineKind, val text: String)

/**
 * 메모 글과 자동 서식. 저장은 `1. `, `- `, `[ ] `, `[x] `, `# `로 하고,
 * 화면에서는 점과 네모 글자로 보여 준다.
 */
object MemoText {
    private val number = Regex("^(\\d{1,2})[.)] (.*)$")
    fun lines(s: String): List<Line> = s.split('\n').map { x ->
        val n = number.find(x)
        when {
            n != null -> Line(LineKind.NUMBER, n.groupValues[2])
            x.startsWith("- ") -> Line(LineKind.DOT, x.drop(2))
            x.startsWith("[ ] ") -> Line(LineKind.CHECK, x.drop(4))
            x.startsWith("[x] ") -> Line(LineKind.DONE, x.drop(4))
            x.startsWith("# ") -> Line(LineKind.TITLE, x.drop(2))
            else -> Line(LineKind.PLAIN, x)
        }
    }

    fun toScreen(s: String) = s.split('\n').joinToString("\n") { x ->
        when { x.startsWith("- ") -> "• " + x.drop(2); x.startsWith("[ ] ") -> "☐ " + x.drop(4); x.startsWith("[x] ") -> "☑ " + x.drop(4); else -> x }
    }
    fun toStore(s: String) = s.split('\n').joinToString("\n") { x ->
        when { x.startsWith("• ") -> "- " + x.drop(2); x.startsWith("☐ ") -> "[ ] " + x.drop(2); x.startsWith("☑ ") -> "[x] " + x.drop(2); else -> x }
    }.trim('\n', ' ')

    /** 쪽지에 보일 글. 네 줄까지 */
    fun preview(s: String, max: Int = 4): String {
        val all = toScreen(s).split('\n').filter { it.isNotBlank() }.map { it.removePrefix("# ") }
        return all.take(max).joinToString("\n") + if (all.size > max) "\n외 ${all.size - max}줄" else ""
    }

    private val marker = Regex("^(?:(\\d{1,2})[.)]|([-*•])|(\\[ ?]))\\s*(?=\\D)")
    /** 한 줄로 적은 메모가 목록으로 시작하면 여러 줄 창에서 이어 쓴다. 목록이 아니면 null */
    fun startList(s: String): String? {
        val m = marker.find(s.trimStart()) ?: return null
        val rest = s.trimStart().drop(m.value.length)
        if (rest.isBlank()) return null
        return when { m.groupValues[1].isNotEmpty() -> "${m.groupValues[1]}. $rest"; m.groupValues[2].isNotEmpty() -> "- $rest"; else -> "[ ] $rest" }
    }

    private val head = Regex("^(?:(\\d{1,2})\\. |([•☐☑]) )")
    /** 줄 앞의 목록 표시 길이. 목록이 아니면 0 */
    fun headLength(line: String) = head.find(line)?.value?.length ?: 0

    /**
     * 화면에서 글이 [old]에서 [new]로 바뀌었을 때 자동 서식을 먹인 글과 커서.
     * 엔터는 목록을 잇고, 빈 목록 줄에서 엔터를 치거나 줄 앞에서 지우면 보통 글이 된다.
     */
    fun typed(old: String, new: String, cursor: Int): Pair<String, Int> {
        val at = new.lastIndexOf('\n', cursor - 1) + 1
        if (new.length == old.length + 1 && cursor > 0) {
            if (new[cursor - 1] == '\n') {
                val from = new.lastIndexOf('\n', cursor - 2) + 1
                val line = new.substring(from, cursor - 1)
                val m = head.find(line) ?: return new to cursor
                if (line.length == m.value.length) return renumber(new.removeRange(from, cursor), from)
                val add = m.groupValues[1].toIntOrNull()?.let { "${it + 1}. " } ?: if (m.groupValues[2] == "•") "• " else "☐ "
                return renumber(new.substring(0, cursor) + add + new.substring(cursor), cursor + add.length)
            }
            val typed = new.substring(at, cursor)
            // 네모가 된 뒤에 버릇대로 친 띄어쓰기는 넣지 않는다
            if (typed == "☐  ") return new.removeRange(cursor - 1, cursor) to cursor - 1
            val turn = when (typed) { "- ", "* " -> "• "; "[]", "[ ]" -> "☐ "; else -> null }
            if (turn != null) return new.replaceRange(at, cursor, turn) to at + turn.length
        }
        // 표시 바로 뒤에서 지우면 표시를 통째로 뺀다
        if (new.length == old.length - 1 && cursor < old.length && old[cursor] == ' ') {
            val m = head.find(old.substring(old.lastIndexOf('\n', cursor - 1) + 1))
            if (m != null && cursor - at == m.value.length - 1) return renumber(new.removeRange(at, cursor), at)
        }
        return new to cursor
    }

    /** 고른 줄을 목록으로 바꾸거나 되돌린다. [mark]는 "1. ", "• ", "☐ " */
    fun mark(s: String, cursor: Int, mark: String): Pair<String, Int> {
        val at = s.lastIndexOf('\n', cursor - 1) + 1
        val end = s.indexOf('\n', cursor).let { if (it < 0) s.length else it }
        val had = headLength(s.substring(at, end))
        val same = had > 0 && (if (mark == "1. ") s[at].isDigit() else if (mark == "☐ ") s[at] in "☐☑" else s.startsWith(mark, at))
        val put = if (same) "" else mark
        return renumber(s.replaceRange(at, at + had, put), (cursor - had + put.length).coerceAtLeast(at + put.length))
    }

    /** 이어진 번호를 차례로 맞춘다. 첫 번호는 적은 대로 둔다 */
    private fun renumber(s: String, cursor: Int): Pair<String, Int> {
        var last = 0; var pos = 0; var c = cursor
        val out = s.split('\n').joinToString("\n") { l ->
            val n = Regex("^(\\d{1,2})\\. ").find(l)
            val r = if (n == null) { last = 0; l } else {
                val v = if (last == 0) n.groupValues[1].toInt() else last + 1
                last = v; "$v. " + l.drop(n.value.length)
            }
            if (cursor > pos + (n?.value?.length ?: 0) - 1 && n != null) c += r.length - l.length
            pos += l.length + 1
            r
        }
        return out to c.coerceIn(0, out.length)
    }

    /** 화면 글에서 [offset]이 체크 네모 위면 체크를 바꾼 글 */
    fun tapped(s: String, offset: Int): String? {
        if (s.isEmpty()) return null
        val at = s.lastIndexOf('\n', offset - 1) + 1
        if (offset - at > 1 || at >= s.length) return null
        return when (s[at]) { '☐' -> s.replaceRange(at, at + 1, "☑"); '☑' -> s.replaceRange(at, at + 1, "☐"); else -> null }
    }

    /** flow로 옮길 줄. 번호는 번호, 점은 점, 나머지는 체크가 된다 */
    fun steps(s: String): List<Step> = lines(s).filter { it.text.isNotBlank() && it.kind != LineKind.TITLE }.map {
        Step(it.text.trim().take(MAX_STEP_TEXT), when (it.kind) { LineKind.NUMBER -> StepKind.NUMBER; LineKind.DOT -> StepKind.DOT; else -> StepKind.CHECK }, it.kind == LineKind.DONE)
    }
    /** 번호나 체크 목록이 절반을 넘으면 flow가 먼저 골라진다 */
    fun looksLikeFlow(s: String): Boolean = lines(s).filter { it.text.isNotBlank() && it.kind != LineKind.TITLE }.let { a ->
        a.count { it.kind == LineKind.NUMBER || it.kind == LineKind.CHECK || it.kind == LineKind.DONE } * 2 > a.size
    }
}

/** 메모에 적힌 날짜와 일정을 알아본다. 제안에만 쓰고 마음대로 잇지 않는다 */
object MemoGuess {
    private val after = Regex("(\\d{1,3})\\s*일\\s*(뒤|후)")
    private val date = Regex("(?:(\\d{1,2})\\s*월\\s*)?(\\d{1,2})\\s*일(?!\\s*(동안|간|치|째|에 한))")
    private val slash = Regex("(?:^|\\D)(1[0-2]|[1-9])/(\\d{1,2})(?!\\d)")
    private val week = Regex("(다음\\s*주\\s*|담\\s*주\\s*)?([월화수목금토일])(요일|욜)")

    fun day(t: String, today: LocalDate): LocalDate? {
        fun of(m: Int?, d: Int): LocalDate? {
            var y = today.year; var x = m ?: today.monthValue
            if (m == null && d < today.dayOfMonth) { x++; if (x > 12) { x = 1; y++ } }
            if (m != null && m < today.monthValue) y++
            return runCatching { LocalDate.of(y, x, d) }.getOrNull()
        }
        after.find(t)?.let { return today.plusDays(it.groupValues[1].toLong()) }
        if ("글피" in t) return today.plusDays(3)
        if ("모레" in t) return today.plusDays(2)
        if ("내일" in t) return today.plusDays(1)
        date.find(t)?.let { return of(it.groupValues[1].toIntOrNull(), it.groupValues[2].toInt()) }
        slash.find(t)?.let { return of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        week.find(t)?.let { m ->
            val w = DayOfWeek.of("월화수목금토일".indexOf(m.groupValues[2]) + 1)
            val from = if (m.groupValues[1].isEmpty()) today else today.plusDays(8L - today.dayOfWeek.value)
            return generateSequence(from) { it.plusDays(1) }.first { it.dayOfWeek == w }
        }
        return if ("오늘" in t) today else null
    }

    private fun near(t: String, e: Event) = e.name.split(Regex("\\s+")).any { it.length > 1 && t.contains(it.take(2)) }

    data class Guess(val day: LocalDate?, val events: List<Event>)
    fun of(t: String, all: List<Event>, today: LocalDate, now: Int): Guess {
        val d = day(t, today)
        val list = if (d != null) eventsOn(d, all).filter { !it.holiday }.let { on -> on.filter { near(t, it) }.ifEmpty { on } }
        else all.filter { it.lastDay >= today && !it.isPast(today, now) && near(t, it) }.sortedWith(compareBy({ it.day }, { it.start }))
        return Guess(d, list.take(2))
    }
}
