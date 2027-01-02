package kr.itda.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kr.ocrnote.core.note.findMatch

/** 찾은 것의 종류. 화면에 놓는 차례다 */
enum class FindKind(val label: String) { EVENT("일정"), TODO("할 일"), WORK("복무"), NOTE("노트"), DOC("문서"), MEMO("메모"), LINK("링크"), SIGHT("명소") }

/** 찾은 것 하나. [day]는 왼쪽에 크게 보일 날이고, [more]는 이것 하나로 묶은 나머지다 */
data class Found(val kind: FindKind, val id: String, val day: LocalDate?, val title: String, val sub: String = "", val more: List<Found> = emptyList(), /** 노트와 문서의 쪽 */ val page: String? = null, /** 저장된 글자 줄의 번호 */ val hit: Long? = null)

/** 찾는 말. "작년 12월 점검"이면 [from]부터 [to]까지에서 [word]를 찾는다 */
data class Ask(val word: String, val from: LocalDate? = null, val to: LocalDate? = null) {
    operator fun contains(d: LocalDate?) = from == null || d != null && d in from..to!!
    fun over(first: LocalDate, last: LocalDate) = from == null || first <= to!! && last >= from
}

object Find {
    private val year = Regex("(?<!\\d)(\\d{4})년(?![가-힣\\d])|(?<![가-힣])(재작년|작년|올해|내년)(?![가-힣])")
    private val month = Regex("(?<!\\d)(1[0-2]|0?[1-9])월(?![가-힣])(?:\\s*(3[01]|[12]\\d|0?[1-9])일(?![가-힣\\d]))?")
    private val slash = Regex("(?<![\\d./-])(?:(\\d{4})[./-])?(1[0-2]|0?[1-9])[./-](3[01]|[12]\\d|0?[1-9])(?![\\d./-])")
    private val near = Regex("(?<![가-힣])(그저께|어제|오늘|내일|모레|지난\\s?달|이번\\s?달|다음\\s?달|지난\\s?주|이번\\s?주|다음\\s?주)(?![가-힣])")

    /** 말 속의 해와 달과 날을 떼어 낸다. 날을 말하지 않았으면 null이다 */
    fun ask(text: String, today: LocalDate): Ask? {
        fun rest(vararg r: IntRange) = r.sortedByDescending { it.first }.fold(text) { t, x -> t.removeRange(x) }.trim().replace(Regex("\\s+"), " ")
        near.find(text)?.let { m ->
            val (a, b) = when (m.value.filterNot { it.isWhitespace() }) {
                "그저께" -> today.minusDays(2).let { it to it }; "어제" -> today.minusDays(1).let { it to it }; "오늘" -> today to today
                "내일" -> today.plusDays(1).let { it to it }; "모레" -> today.plusDays(2).let { it to it }
                "지난달" -> YearMonth.from(today).minusMonths(1).ends(); "이번달" -> YearMonth.from(today).ends(); "다음달" -> YearMonth.from(today).plusMonths(1).ends()
                else -> { val w = today.minusDays(today.dayOfWeek.value - 1L).plusWeeks(when (m.value[0]) { '지' -> -1L; '다' -> 1L; else -> 0L }); w to w.plusDays(6) }
            }
            return Ask(rest(m.range), a, b)
        }
        slash.find(text)?.let { m ->
            val d = date(m.groupValues[1].toIntOrNull() ?: today.year, m.groupValues[2].toInt(), m.groupValues[3].toInt()) ?: return null
            return Ask(rest(m.range), d, d)
        }
        val y = year.find(text); val m = month.find(text)
        if (y == null && m == null) return null
        val of = y?.let { it.groupValues[1].toIntOrNull()?.takeIf { n -> n in 1900..2200 } ?: when (it.groupValues[2]) { "재작년" -> today.year - 2; "작년" -> today.year - 1; "올해" -> today.year; "내년" -> today.year + 1; else -> return null } } ?: today.year
        val left = rest(*listOfNotNull(y?.range, m?.range).toTypedArray())
        if (m == null) return Ask(left, LocalDate.of(of, 1, 1), LocalDate.of(of, 12, 31))
        val mo = m.groupValues[1].toInt()
        m.groupValues[2].toIntOrNull()?.let { n -> val d = date(of, mo, n) ?: return null; return Ask(left, d, d) }
        return YearMonth.of(of, mo).ends().let { Ask(left, it.first, it.second) }
    }
    private fun YearMonth.ends() = atDay(1) to atEndOfMonth()
    private fun date(y: Int, m: Int, d: Int) = runCatching { LocalDate.of(y, m, d) }.getOrNull()

    /** 통째로 들어 있거나, 띄어 쓴 낱말이 모두 어딘가에 들어 있으면 찾은 것이다. 띄어쓰기는 가리지 않고 첫소리로도 찾는다 */
    fun hits(word: String, vararg parts: String): Boolean {
        if (word.isBlank()) return true
        if (parts.any { findMatch(it, word) != null }) return true
        val l = word.trim().split(Regex("\\s+"))
        return l.size > 1 && l.all { w -> parts.any { findMatch(it, w) != null } }
    }

    fun far(d: LocalDate, today: LocalDate): String {
        val n = ChronoUnit.DAYS.between(today, d); val by = if (n < 0) "전" else "뒤"; val a = Math.abs(n)
        val p = if (n < 0) java.time.Period.between(d, today) else java.time.Period.between(today, d)
        return when { n == 0L -> "오늘"; n == 1L -> "내일"; n == -1L -> "어제"; a < 31 -> "${a}일 $by"; p.years > 0 -> "${p.years}년 $by"; else -> "${maxOf(1, p.months)}달 $by" }
    }

    /**
     * 일정, 할 일, 복무, 메모에서 찾는다. 다가오는 것이 가까운 차례로 먼저이고 지난 것이 뒤를 잇는다.
     * [name]은 이음의 지금 이름을 돌려준다.
     */
    fun all(text: String, today: LocalDate, events: List<Event>, memos: List<Memo>, links: List<Tie>, todos: List<Todo>, records: List<WorkRecord>, name: (Tie) -> String = { it.title }): List<Found> {
        if (text.isBlank()) return emptyList()
        // '3월 결산'처럼 날짜 같은 말이 이름에 들어 있을 수도 있어서 그대로도 찾아 본다
        val asks = listOfNotNull(Ask(text.trim()), ask(text, today)?.takeIf { it.from != null })
        val order = compareBy<Pair<LocalDate?, *>>({ it.first == null || it.first!! < today }, { it.first?.let { d -> Math.abs(ChronoUnit.DAYS.between(today, d)) } ?: Long.MAX_VALUE })
        fun <X> gather(of: (Ask) -> List<X>, key: (X) -> Any): List<X> = asks.flatMap(of).distinctBy(key)
        val memosBy = memos.filter { it.eventId != null }.groupBy { it.eventId }
        val linksBy = links.filter { it.eventId != null && it.memoId == null && !it.photo }.groupBy { it.eventId }

        /** 이름에서 찾았으면 되풀이를 묶고, 옆 메모나 할 순서에서 찾았으면 그날 것을 따로 보인다 */
        val found = gather({ a -> events.filter { a.over(it.day, it.lastDay) }.mapNotNull { e ->
            if (hits(a.word, e.name)) return@mapNotNull Triple(e, e.note, true)
            val side = e.note.takeIf { it.isNotBlank() && hits(a.word, it) } ?: e.steps.firstOrNull { hits(a.word, it.text) }?.text
                ?: memosBy[e.id]?.firstNotNullOfOrNull { m -> m.text.lines().firstOrNull { hits(a.word, it) } }?.trim() ?: linksBy[e.id]?.map(name)?.firstOrNull { hits(a.word, it) }?.let { "$it 이음" }
                ?: (e.note + e.steps.joinToString("") { " " + it.text }).trim().takeIf { hits(a.word, e.name, it) } ?: return@mapNotNull null
            Triple(e, side, false)
        } }) { it.first.id }
        fun event(t: Triple<Event, String, Boolean>): Found { val e = t.first
            val at = when { e.holiday -> "공휴일"; e.multiDay -> "${e.lastDay.monthValue}월 ${e.lastDay.dayOfMonth}일까지"; e.allDay -> "종일"; else -> clock(e.start) }
            return Found(FindKind.EVENT, e.id, e.day, e.name, "$at, ${if (today in e) "오늘" else far(e.day, today)}" + if (t.second.isBlank()) "" else ". ${t.second.lines().joinToString(" ")}") }
        val eventRows = found.groupBy { (e, _, named) -> if (named && e.series != null) "s" + e.series + e.name else e.id }.values.map { l ->
            val s = l.map { (if (today in it.first) today else it.first.day) to it }.sortedWith(order).map { it.second }
            event(s[0]).copy(more = s.drop(1).map(::event)) to (if (today in s[0].first) today else s[0].first.day)
        }.map { it.second to it.first }.sortedWith(order).map { it.second }

        val todoRows = gather({ a -> todos.filter { it.from == null && (it.day ?: it.done?.toLocalDate()) in a && hits(a.word, it.name) } }) { it.id }.map { t ->
            val d = t.day ?: t.done?.toLocalDate()
            d to Found(FindKind.TODO, t.id, d, t.name, when { t.done != null -> "끝냄, ${far(t.done.toLocalDate(), today)}"; d == null -> "언제든"; else -> listOfNotNull(t.time?.let(::clock), if (d < today) "아직 못 했어요, ${far(d, today)}" else far(d, today)).joinToString(", ") })
        }.let { l -> l.filter { it.second.sub.startsWith("끝냄").not() }.sortedWith(order) + l.filter { it.second.sub.startsWith("끝냄") }.sortedWith(order) }.map { it.second }

        val workRows = gather({ a -> records.filter { r -> (a.over(r.day, r.lastDay) || r.other in a && r.other != null) && hits(a.word, r.title, r.kind.label, r.note, r.shift?.label.orEmpty()) } }) { it.id }.map { r ->
            val time = when { r.start != null && r.kind == RecordKind.LEAVE -> r.start to r.start + r.minutes; r.start != null && r.end != null -> r.start to r.end; r.start != null && r.kind == RecordKind.OVERTIME -> r.start to r.start + r.minutes; else -> null }
            val at = when { time != null -> "${clock(time.first % DAY_MINUTES)}부터 ${clock(time.second % DAY_MINUTES)}까지"; r.lastDay > r.day -> "${r.lastDay.monthValue}월 ${r.lastDay.dayOfMonth}일까지"; else -> r.kind.label.takeIf { it != r.title } }
            r.day to Found(FindKind.WORK, r.id, r.day, r.title, listOfNotNull(at, far(r.day, today)).joinToString(", ") + if (r.note.isBlank()) "" else ". ${r.note.lines().joinToString(" ")}")
        }.sortedWith(order).map { it.second }

        val memoRows = gather({ a -> memos.filter { (it.day ?: it.written) in a && it.text.isNotBlank() && hits(a.word, it.text) } }) { it.id }.sortedByDescending { it.order }.map { m ->
            val d = m.day ?: m.written; val word = asks.last().word
            // 첫 줄이 아니라 다른 줄에서 찾았으면 그 줄을 아래에 보인다
            val line = MemoText.lines(m.text).drop(1).firstOrNull { word.isNotBlank() && findMatch(it.text, word) != null }?.text?.takeIf { it != m.title }
            Found(FindKind.MEMO, m.id, null, m.title, (if (d == today) "오늘" else if (d.year == today.year) "${d.monthValue}월 ${d.dayOfMonth}일" else "${d.year}년 ${d.monthValue}월 ${d.dayOfMonth}일") + (line?.let { ". $it" } ?: ""))
        }
        return eventRows + todoRows + workRows + memoRows
    }

    /** 큰 숫자 아래의 작은 글. 올해면 달과 요일이고 아니면 해와 달이다 */
    fun under(d: LocalDate, today: LocalDate) = when (d.year) { today.year -> "${d.monthValue}월 ${"월화수목금토일"[d.dayOfWeek.value - 1]}"; today.year - 1 -> "작년 ${d.monthValue}월"; today.year + 1 -> "내년 ${d.monthValue}월"; else -> "${d.year % 100}년 ${d.monthValue}월" }

    /** 색을 칠할 자리. 통째로 없으면 낱말마다 찾는다 */
    fun marks(text: String, query: String, today: LocalDate): List<IntRange> = listOfNotNull(query.trim(), ask(query, today)?.word).filter { it.isNotBlank() }.firstNotNullOfOrNull { w ->
        findMatch(text, w)?.let { listOf(it.start until it.end) } ?: w.split(Regex("\\s+")).takeIf { it.size > 1 }?.mapNotNull { findMatch(text, it)?.let { m -> m.start until m.end } }?.sortedBy { it.first }?.takeIf { it.isNotEmpty() }
    }.orEmpty().fold(emptyList()) { l, r -> if (l.isNotEmpty() && r.first <= l.last().last) l else l + listOf(r) }
}
