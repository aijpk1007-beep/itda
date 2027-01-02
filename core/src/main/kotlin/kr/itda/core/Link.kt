package kr.itda.core

/** 모아 둔 링크 하나. 제목과 주소만 적는다. [made]는 담은 때다 */
data class Link(val id: String, val name: String, val url: String, /** 이름표. 비면 없다 */ val tag: String = "", val star: Boolean = false, val made: Long = 0) {
    val host: String get() = Links.host(url)
    /** 줄 앞의 네모에 적을 한 글자 */
    val first: String get() = (name.ifBlank { host }).firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "·"
}

/** 글 속의 주소 */
object Links {
    /** [url]은 열 수 있는 주소다. www로 시작했으면 앞에 https를 붙인다 */
    data class Spot(val from: Int, val to: Int, val url: String)

    /** 처음에 주는 이름표. 바꾸고 더할 수 있다 */
    val TAGS = listOf("교통", "맛집", "공부", "생활")
    const val LONG = 200

    private const val LABEL = "[\\p{L}\\p{N}_-]"
    private const val TOP = "(?:xn--[a-z0-9-]{2,30}|[a-z]{2,24}|[가-힣]{2,5})"
    private const val REST = "(?::\\d{2,5})?(?:[/?#][^\\s<>\"“”「」『』]*)?"
    private val WRITTEN = Regex("(?<![a-z0-9@/._-])(?:https?://(?:(?:$LABEL+\\.)+$TOP|\\d{1,3}(?:\\.\\d{1,3}){3})|www\\.(?:$LABEL+\\.)+$TOP)$REST", RegexOption.IGNORE_CASE)
    /** 앞에 https나 www가 없는 주소. 적어서 담을 때만 알아본다 */
    private val BARE = Regex("(?<![a-z0-9@/._-])(?:[a-z0-9-]+\\.)+[a-z]{2,24}(?![a-z0-9.])$REST", RegexOption.IGNORE_CASE)
    /** 주소 바로 뒤에 붙여 쓴 조사 */
    private val TAIL = Regex("(?<=[A-Za-z0-9=&%#_-])(?:에서|에는|에도|으로|로는|까지|부터|이랑|에|로|은|는|이|가|을|를|도|와|과|랑|의)$")

    /** 글에서 https://나 www로 시작하는 주소를 모두 찾는다 */
    fun find(text: String): List<Spot> = if (!may(text)) emptyList() else WRITTEN.findAll(text).map { spot(it.range.first, it.value) }.toList()
    /** 주소가 있을 만한 글인지 빠르게 본다 */
    fun may(text: String) = text.contains("://") || text.contains("www.", true)
    fun at(text: String, offset: Int): Spot? = find(text).firstOrNull { offset >= it.from && offset < it.to }

    private fun spot(from: Int, raw: String): Spot { var t = raw
        while (true) { val was = t
            t = t.trimEnd('.', ',', ';', ':', '!', '?', '…', '·', '\'', '’', '‘', '*', '|')
            for ((a, b) in listOf('(' to ')', '[' to ']', '{' to '}')) if (t.endsWith(b) && t.count { it == b } > t.count { it == a }) t = t.dropLast(1)
            t = t.replace(TAIL, ""); if (t == was) break }
        return Spot(from, from + t.length, whole(t)) }
    private fun whole(t: String) = if (t.startsWith("http://", true)) "http://" + t.drop(7) else if (t.startsWith("https://", true)) "https://" + t.drop(8) else "https://$t"

    /** 열어도 되는 주소. 다른 앱을 여는 주소와 기기 안의 파일은 아니다 */
    fun allowed(url: String?) = url != null && (url.startsWith("https://", true) || url.startsWith("http://", true)) && url.length <= 2000
    fun host(url: String): String = url.substringAfter("://").takeWhile { it !in "/?#" }.substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.").removePrefix("m.")
    /** 같은 곳을 가리키는 주소인지. http와 https, www, 끝의 빗금은 가리지 않는다 */
    fun key(url: String): String { val t = url.substringAfter("://").removePrefix("www.").trimEnd('/'); val n = t.indexOfFirst { it in "/?#" }.let { if (it < 0) t.length else it }; return t.take(n).lowercase() + t.drop(n) }

    /** 붙여 넣거나 공유한 글을 제목과 주소로 나눈다. 주소가 없으면 null이다. [title]은 공유한 앱이 따로 준 제목이다 */
    fun split(text: String, title: String? = null): Pair<String, String>? {
        val s = find(text).firstOrNull() ?: BARE.find(text)?.let { spot(it.range.first, it.value) } ?: return null
        if (!allowed(s.url)) return null
        fun clean(t: String) = t.replace(Regex("\\s+"), " ").trim().trim('-', '–', '—', '|', '·', ':', '>', ',').trim()
        val lines = (text.take(s.from) + "\n" + text.drop(s.to)).lines().map(::clean).filter { it.isNotEmpty() && find(it).isEmpty() }
        // "[앱 이름]"만 적힌 줄은 제목이 아니다
        val name = title?.let(::clean)?.takeIf { it.isNotEmpty() && find(it).isEmpty() } ?: lines.firstOrNull { !Regex("[\\[(【].*[])】]").matches(it) } ?: lines.firstOrNull() ?: host(s.url)
        return name.take(LONG) to s.url
    }
    /** 글 속의 주소를 담을 때 쓸 제목. 같은 줄의 글이나 바로 윗줄이다 */
    fun near(text: String, s: Spot): String {
        val from = text.lastIndexOf('\n', (s.from - 1).coerceAtLeast(0)).let { if (s.from == 0) 0 else it + 1 }; val to = text.indexOf('\n', s.to).let { if (it < 0) text.length else it }
        fun clean(t: String) = t.trim().trimStart('☐', '☑', '•', '-', ' ').replace(Regex("^\\d+[.)] "), "").trim(' ', '-', '–', '|', ':', '·', ',', '(', ')').takeIf { it.isNotBlank() && find(it).isEmpty() }
        return (clean(text.substring(from, s.from)) ?: clean(text.substring(s.to, to)) ?: text.take(from).trimEnd('\n').substringAfterLast('\n').takeIf { from > 0 && it.length <= 80 }?.let(::clean) ?: host(s.url)).take(LONG)
    }

    /** 즐겨찾기가 먼저, 그다음은 새로 담은 것 */
    fun sorted(l: List<Link>) = l.sortedWith(compareByDescending<Link> { it.star }.thenByDescending { it.made })
}
