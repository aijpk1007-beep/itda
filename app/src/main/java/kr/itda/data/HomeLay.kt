package kr.itda.data

/** Home의 칸. 날짜와 날씨, 한 주, `곧`은 늘 맨 위에 있어 여기에 없다 */
enum class HomePart(val label: String, /** 작게와 크게를 고를 수 있다 */ val sized: Boolean = false) {
    MEMO("메모", true), PLAN("오늘 일정", true), TODO("할 일"), WAYS("바로 가기"), STUDY("이어 하기", true), TIES("오늘에 이은 것"), NEXT("다가오는 일정"),
    READ("읽던 문서", true), STAR("즐겨찾기"), WANT("가고 싶은 곳", true), MAP("명소 지도", true), LINK("링크")
}

/** Home에 놓은 칸의 차례. 휴대폰은 한 줄, 넓은 화면은 왼쪽과 오른쪽 두 줄이다 */
data class HomeLay(val cols: List<List<HomePart>>, val big: Set<HomePart> = emptySet()) {
    val all get() = cols.flatten()
    /** 아직 놓지 않은 칸 */ val spare get() = HomePart.entries - all.toSet()
    fun drop(x: HomePart) = HomeLay(cols.map { it - x }, big - x)
    /** 맨 아래에 놓는다. 넓은 화면은 오른쪽이다 */ fun add(x: HomePart) = if (x in all) this else copy(cols = cols.dropLast(1) + listOf(cols.last() + x))
    fun size(x: HomePart) = copy(big = if (x in big) big - x else big + x)
    /** [x]를 [col]번째 줄의 [at]번째로. [at]은 [x]를 뺀 뒤의 자리다 */
    fun move(x: HomePart, col: Int, at: Int): HomeLay { val c = col.coerceIn(cols.indices); return copy(cols = cols.mapIndexed { i, l -> (l - x).let { r -> if (i != c) r else r.toMutableList().apply { add(at.coerceIn(0, size), x) } } }) }
    fun text() = cols.joinToString("|") { l -> l.joinToString(",") { it.name + if (it in big) "+" else "" } }
    /** 이 모양과 같은 틀 */ val kind get() = HomeKind.entries.firstOrNull { it.lay(cols.size > 1) == this }

    companion object {
        /** 모르는 칸과 겹친 칸은 버린다 */
        fun read(x: String?, wide: Boolean): HomeLay? { if (x == null) return null; val had = HashSet<HomePart>(); val big = HashSet<HomePart>()
            val l = x.split('|').map { c -> c.split(',').mapNotNull { n -> HomePart.entries.firstOrNull { it.name == n.removeSuffix("+") }?.takeIf(had::add)?.also { if (n.endsWith("+") && it.sized) big += it } } }
            return if (l.size == (if (wide) 2 else 1)) HomeLay(l, big) else null }
    }
}

/** Home의 틀. 사람마다 먼저 보고 싶은 것이 다르다 */
enum class HomeKind(val label: String, private val phone: String, private val wide: String) {
    MIX("복합파", "MEMO,PLAN,TODO,WAYS,STUDY,TIES,NEXT", "MEMO,PLAN,TODO|WAYS,STUDY,TIES,NEXT"),
    PLAN("일정파", "PLAN+,TODO,MEMO,NEXT,TIES", "PLAN+,TODO,MEMO|NEXT,TIES,STUDY"),
    NOTE("노트파", "STUDY+,MEMO+,STAR,PLAN,TODO,WAYS", "MEMO+,PLAN,TODO|STUDY+,STAR,WAYS,TIES"),
    VIEW("뷰어파", "READ+,PLAN,STUDY,WAYS,TODO", "PLAN,TODO,MEMO|READ+,STUDY,STAR,WAYS"),
    TRIP("여행파", "WANT,MAP+,PLAN,WAYS,TODO,MEMO", "PLAN,TODO,MEMO|MAP+,WANT,WAYS,NEXT");
    fun lay(wide: Boolean): HomeLay = HomeLay.read(if (wide) this.wide else phone, wide)!!
}
