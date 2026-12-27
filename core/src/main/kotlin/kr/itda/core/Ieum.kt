package kr.itda.core

/** 이음판에 놓는 것의 종류. 일정부터 복무까지는 원본을 가리키기만 해서 원본을 고치면 카드도 바뀐다 */
enum class ThingKind { EVENT, TODO, MEMO, WORK, PAGE, QUOTE, PHOTO, WEB, CLIP, TEXT, INK, GROUP }

/**
 * 이음에 들어 있는 것 하나. 여러 판과 마인드맵이 [id]로 함께 쓴다.
 * [ref]는 원본의 번호다. 일정, 할 일, 메모, 복무, 노트이거나 인터넷 주소다. [from]은 어디서 왔는지 보일 말이다.
 */
data class Thing(
    val id: String, val kind: ThingKind, /** 이름이나 글. 원본이 없어졌을 때도 이것을 보인다 */ val text: String = "", val ref: String? = null,
    val pageId: String? = null, val page: Int = 0, /** 문서면 true, 노트면 false */ val doc: Boolean = false, /** 쪽의 한 부분 */ val area: String? = null,
    val from: String = "", /** 그림의 가로 나누기 세로 */ val ratio: Float = 1f, /** 판에 쓴 글씨. 획마다 x, y를 번갈아 적는다 */ val ink: List<List<Float>> = emptyList(),
    /** 묶음의 색 */ val color: Int = 0, /** 묶음의 이름을 손으로 썼으면 그 글씨 */ val label: String? = null,
) {
    /** 원본이 따로 있는 것 */
    val live get() = kind == ThingKind.EVENT || kind == ThingKind.TODO || kind == ThingKind.MEMO || kind == ThingKind.WORK
    /** 인터넷에서 온 것 */
    val web get() = ref?.startsWith("http") == true
    val place: Place? get() = if (ref != null && !web && (kind == ThingKind.PAGE || kind == ThingKind.QUOTE)) Place(ref, pageId, page, from, doc, area) else null

    companion object {
        /** 같은 원본은 한 이음에 한 번만 놓인다 */
        fun of(kind: ThingKind, ref: String, text: String = "") = Thing("${kind.name.lowercase()}:$ref", kind, text, ref)
        fun page(p: Place) = Thing("page:${p.noteId}:${p.pageId}:${p.area?.hashCode() ?: ""}", ThingKind.PAGE, p.title, p.noteId, p.pageId, p.page, p.textbook, p.area, p.name)
        fun web(id: String, url: String, title: String, host: String) = Thing(id, ThingKind.WEB, title, url, from = host)
        fun quote(text: String, p: Place) = Thing("quote:${p.noteId}:${p.pageId}:${p.area.hashCode()}", ThingKind.QUOTE, text, p.noteId, p.pageId, p.page, p.textbook, p.area, p.name)
    }
}

data class Pt(val x: Float, val y: Float)
data class Room(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w; val bottom get() = y + h; val mid get() = Pt(x + w / 2, y + h / 2)
    fun has(p: Pt, more: Float = 0f) = p.x > x - more && p.x < right + more && p.y > y - more && p.y < bottom + more
    fun near(o: Room, gap: Float) = x < o.right + gap && right + gap > o.x && y < o.bottom + gap && bottom + gap > o.y
}
/** 카드의 폭과 높이. 묶음이면 이름표의 폭을 준다 */
typealias Sizes = (Thing) -> Pair<Float, Float>

/** 판 한 장. 묶음은 자리를 따로 적지 않고 든 카드의 둘레로 정한다 */
data class Pan(val name: String, val spots: Map<String, Pt> = emptyMap(), val lines: List<Pair<String, String>> = emptyList(), val groups: Map<String, List<String>> = emptyMap(), /** 주제의 가운데로 정한 카드 */ val mids: List<String> = emptyList()) {
    operator fun contains(id: String) = id in spots || id in groups
    val empty get() = spots.isEmpty()
    fun groupOf(id: String) = groups.entries.firstOrNull { id in it.value }?.key
    /** 두 카드를 잇는다. 이미 이어져 있으면 푼다 */
    fun line(a: String, b: String): Pan { if (a == b) return this; val left = lines.filterNot { it == a to b || it == b to a }; return copy(lines = if (left.size < lines.size) left else lines + (a to b)) }
    /** 이 카드와 건너서라도 이어진 모든 것 */
    fun reachOf(id: String): Set<String> = reach(id)
    /** 카드가 다른 것으로 바뀌었다. 자리와 이음은 그대로다 */
    fun renamed(a: String, b: String): Pan { fun f(x: String): String { return if (x == a) b else x }; return copy(spots = spots.mapKeys { f(it.key) }, lines = lines.map { (x, y) -> f(x) to f(y) }, groups = groups.map { (g, l) -> f(g) to l.map(::f) }.toMap(), mids = mids.map(::f)).tidy() }
    fun without(id: String) = copy(spots = spots - id, groups = groups - id, lines = lines.filterNot { it.first == id || it.second == id }, mids = mids - id).let { p -> p.copy(groups = p.groups.mapValues { it.value - id }) }.tidy()
    /** 빈 묶음과 끊어진 선을 치운다 */
    fun tidy(): Pan {
        val g = groups.mapValues { (_, l) -> l.filter { it in spots } }.filterValues { it.isNotEmpty() }
        val seen = HashSet<Set<String>>()
        return copy(groups = g, lines = lines.filter { (a, b) -> a != b && (a in spots || a in g) && (b in spots || b in g) && seen.add(setOf(a, b)) }, mids = mids.filter { it in spots || it in g })
    }
}

/** 마인드맵의 가지 하나. [it]은 [Thing]의 번호다 */
data class Twig(val it: String, val kids: List<Twig> = emptyList(), /** 묶음의 이름을 손으로 썼으면 그 글씨 */ val label: String? = null, /** 묶음 밖에 이은 가지. 판에 펼칠 때 묶음 안에 넣지 않는다 */ val out: Boolean = false) {
    fun walk(f: (Twig, Twig?, Int) -> Unit) { fun go(n: Twig, p: Twig?, d: Int) { f(n, p, d); n.kids.forEach { go(it, n, d + 1) } }; go(this, null, 0) }
    fun all(): List<Twig> = buildList { walk { n, _, _ -> add(n) } }
    fun ids(): Set<String> = all().flatMapTo(LinkedHashSet()) { listOfNotNull(it.it, it.label) }
    fun find(id: String): Twig? = if (it == id) this else kids.firstNotNullOfOrNull { k -> k.find(id) }
    fun parentOf(id: String): Twig? = if (kids.any { it.it == id }) this else kids.firstNotNullOfOrNull { it.parentOf(id) }
    fun edit(id: String, f: (Twig) -> Twig): Twig = if (it == id) f(this) else copy(kids = kids.map { k -> k.edit(id, f) })
    fun without(id: String): Twig = copy(kids = kids.filter { it.it != id }.map { it.without(id) })
    fun add(to: String, n: Twig, at: Int = Int.MAX_VALUE) = edit(to) { it.copy(kids = it.kids.toMutableList().apply { add(at.coerceIn(0, size), n) }) }
    /** 가지를 다른 가지 아래로 옮긴다. 자기 아래로는 옮기지 않는다 */
    fun move(id: String, to: String): Twig { val n = find(id) ?: return this; if (id == it || n.find(to) != null || parentOf(id)?.it == to || find(to) == null) return this; return without(id).add(to, n.copy(out = false)).dropLoose() }
    private fun dropLoose() = if (find(LOOSE)?.kids?.isEmpty() == true) without(LOOSE) else this
    companion object { /** 주제가 여럿일 때 묶는 가운데 */ const val TOP = "top"; /** 어디에도 잇지 않은 것 */ const val LOOSE = "loose" }
}

/** 마인드맵. [cross]는 가지로 나타내지 못한 이음이고 점선으로 보인다 */
data class MindMap(val tree: Twig, val cross: List<Pair<String, String>> = emptyList(), /** 주제를 따로 보일지. 주제가 여럿일 때만 쓴다 */ val apart: Boolean = true,
    /** 판에 있지만 마인드맵에 넣지 않기로 한 것 */ val seen: Set<String> = emptySet(), val folded: Set<String> = emptySet(), /** 가리고 볼 때 모른다고 한 가지 */ val unsure: Set<String> = emptySet()) {
    val many get() = tree.it == Twig.TOP
    val topics: List<Twig> get() = if (many) tree.kids else listOf(tree)
    fun knows(id: String) = id in seen || id in tree.ids()
}

/** 이음 하나. 판 여러 장과 마인드맵 하나가 같은 자료를 함께 쓴다 */
data class Ieum(val id: String, val name: String, val things: Map<String, Thing> = emptyMap(), val pans: List<Pan> = listOf(Pan("판 1")), val map: MindMap? = null, val pinned: Boolean = false,
    /** 휴지통에 넣은 때 */ val trashed: Long? = null, val made: Long = 0, val touched: Long = made) {
    operator fun get(id: String) = things[id]
    fun with(t: Thing) = copy(things = things + (t.id to t))
    fun pan(i: Int, f: (Pan) -> Pan) = copy(pans = pans.mapIndexed { k, p -> if (k == i) f(p) else p })
    /** 판이나 마인드맵에 놓여 있는지 */
    fun holds(id: String) = pans.any { id in it } || map?.tree?.find(id) != null
    /** 판과 마인드맵 어디에도 없는 자료를 치운다. 그림 파일은 앱이 따로 치운다 */
    fun swept(): Ieum { val on = pans.flatMapTo(HashSet()) { it.spots.keys + it.groups.keys } + (map?.tree?.ids() ?: emptySet()); val labels = things.values.filter { it.id in on }.mapNotNullTo(HashSet()) { it.label }; val left = things.filterKeys { it in on || it in labels }; return if (left.size == things.size) this else copy(things = left) }

    /** [id]와 이어진 것. 바로 이은 것과, 건너 이어진 것까지 모두 */
    class Around(val near: List<String>, val all: List<String>)
    fun around(id: String): Around? {
        val near = LinkedHashSet<String>(); val all = LinkedHashSet<String>()
        fun shown(x: String) = things[x]?.kind.let { it != null && it != ThingKind.GROUP && it != ThingKind.INK }
        for (p in pans) {
            if (id !in p.spots) continue
            val e = p.edges(); val g = p.groupOf(id)
            e[id].orEmpty().forEach { n -> if (n in p.groups) near += p.groups.getValue(n) else near += n }
            // 묶음에 이은 것은 묶음에 든 것과도 바로 이은 것으로 본다
            if (g != null) p.lines.forEach { (a, b) -> if (a == g) near += b else if (b == g) near += a }
            all += p.reach(id)
        }
        near.removeAll { it == id || !shown(it) }; all.removeAll { it == id || !shown(it) }
        return if (all.isEmpty()) null else Around(near.toList(), (near + all).toList())
    }

    // 줄마다 하나씩 적는다. 칸은 탭으로 나누고 글 속의 탭과 줄바꿈은 바꿔 적는다
    fun body(): String = buildString {
        fun row(vararg v: Any?) { append(v.joinToString("\t") { x -> x?.toString().orEmpty().replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "") }); append('\n') }
        row("v", 1)
        things.values.forEach { t -> row("t", t.id, t.kind.name, t.text, t.ref, t.pageId, t.page, if (t.doc) 1 else 0, t.area, t.from, t.ratio, t.color, t.label, t.ink.joinToString(";") { s -> s.joinToString(",") }) }
        pans.forEach { p -> row("p", p.name); p.spots.forEach { (k, v) -> row("s", k, v.x, v.y) }; p.lines.forEach { (a, b) -> row("l", a, b) }; p.groups.forEach { (k, l) -> row("g", k, *l.toTypedArray()) }; p.mids.forEach { row("m", it) } }
        map?.let { m -> row("M", if (m.apart) 1 else 0); m.tree.walk { n, _, d -> row("n", d, n.it, n.label, if (n.out) 1 else 0) }; m.cross.forEach { (a, b) -> row("x", a, b) }
            m.seen.forEach { row("e", it) }; m.folded.forEach { row("f", it) }; m.unsure.forEach { row("u", it) } }
    }

    companion object {
        /** 어느 판에도 놓지 않고 모아 둔 것이 들어 있는 줄 */
        const val BOX = "box"
        private fun cells(l: String): List<String> = l.split('\t').map { s -> if ('\\' !in s) s else buildString { var i = 0; while (i < s.length) { val c = s[i++]; if (c != '\\' || i == s.length) append(c) else when (val d = s[i++]) { 't' -> append('\t'); 'n' -> append('\n'); else -> append(d) } } } }
        /** 모르는 줄은 건너뛴다. 새 판본이 적은 것을 옛 판본이 읽어도 멈추지 않는다 */
        fun read(id: String, name: String, body: String, pinned: Boolean = false, trashed: Long? = null, made: Long = 0, touched: Long = made): Ieum {
            val things = LinkedHashMap<String, Thing>(); val pans = mutableListOf<Pan>()
            class Open(val it: String, val label: String?, val out: Boolean) { val kids = mutableListOf<Open>(); fun twig(): Twig = Twig(it, kids.map { k -> k.twig() }, label, out) }
            var root: Open? = null; val path = ArrayList<Open>(); var apart = true
            val cross = mutableListOf<Pair<String, String>>(); val seen = LinkedHashSet<String>(); val folded = LinkedHashSet<String>(); val unsure = LinkedHashSet<String>()
            fun last(f: (Pan) -> Pan) { if (pans.isNotEmpty()) pans[pans.lastIndex] = f(pans.last()) }
            for (l in body.split('\n')) {
                val c = cells(l); fun at(i: Int): String { return c.getOrNull(i).orEmpty() }; fun opt(i: Int) = c.getOrNull(i)?.takeIf { it.isNotEmpty() }
                when (c[0]) {
                    "t" -> { val k = ThingKind.entries.firstOrNull { it.name == at(2) } ?: continue
                        things[at(1)] = Thing(at(1), k, at(3), opt(4), opt(5), at(6).toIntOrNull() ?: 0, at(7) == "1", opt(8), at(9), at(10).toFloatOrNull() ?: 1f, at(13).split(';').mapNotNull { s -> s.split(',').mapNotNull { it.toFloatOrNull() }.takeIf { it.size >= 2 } }, at(11).toIntOrNull() ?: 0, opt(12)) }
                    "p" -> pans += Pan(at(1))
                    "s" -> { val x = at(2).toFloatOrNull(); val y = at(3).toFloatOrNull(); if (x != null && y != null && x.isFinite() && y.isFinite()) last { it.copy(spots = it.spots + (at(1) to Pt(x, y))) } }
                    "l" -> last { it.copy(lines = it.lines + (at(1) to at(2))) }
                    "g" -> last { it.copy(groups = it.groups + (at(1) to c.drop(2))) }
                    "m" -> last { it.copy(mids = it.mids + at(1)) }
                    "M" -> apart = at(1) == "1"
                    "n" -> { val d = at(1).toIntOrNull() ?: continue; val n = Open(at(2), opt(3), at(4) == "1"); while (path.size > d) path.removeAt(path.lastIndex); if (path.isEmpty()) { if (root == null) root = n } else path.last().kids += n; path += n }
                    "x" -> cross += at(1) to at(2); "e" -> seen += at(1); "f" -> folded += at(1); "u" -> unsure += at(1)
                }
            }
            fun known(x: String) = x in things || x == Twig.TOP || x == Twig.LOOSE
            val clean = pans.map { p -> p.copy(spots = p.spots.filterKeys { it in things }, groups = p.groups.filterKeys { it in things }).tidy() }.ifEmpty { listOf(Pan("판 1")) }
            return Ieum(id, name, things, clean, root?.twig()?.takeIf { known(it.it) }?.let { MindMap(it.only(::known), cross.filter { (a, b) -> known(a) && known(b) }, apart, seen, folded, unsure) }, pinned, trashed, made, touched)
        }
        private fun Twig.only(known: (String) -> Boolean): Twig = copy(kids = kids.filter { known(it.it) }.map { it.only(known) }, label = label?.takeIf(known))
    }
}

/** 카드와 묶음이 서로 어떻게 닿아 있는지. 묶음은 든 카드와 닿아 있다 */
internal fun Pan.edges(): Map<String, List<String>> { val e = LinkedHashMap<String, MutableList<String>>(); fun add(a: String, b: String) { e.getOrPut(a) { mutableListOf() } += b; e.getOrPut(b) { mutableListOf() } += a }; lines.forEach { (a, b) -> add(a, b) }; groups.forEach { (g, l) -> l.forEach { add(g, it) } }; return e }
internal fun Pan.reach(from: String): Set<String> { val e = edges(); val q = LinkedHashSet<String>().apply { add(from) }; val l = ArrayDeque(listOf(from)); while (l.isNotEmpty()) e[l.removeFirst()].orEmpty().forEach { if (q.add(it)) l += it }; return q }
