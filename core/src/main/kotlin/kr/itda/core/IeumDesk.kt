package kr.itda.core

/** 판의 카드 자리와 마인드맵의 모양을 셈한다. 카드의 크기는 화면에서 받는다 */
class IeumDesk(private val things: Map<String, Thing>, private val size: Sizes) {
    internal fun kind(id: String) = things[id]?.kind
    fun size(id: String): Pair<Float, Float> = things[id]?.let(size) ?: (0f to 0f)
    /** 손으로 바꾼 크기가 있으면 그것 */
    fun size(p: Pan, id: String): Pair<Float, Float> = p.dims[id]?.takeIf { kind(id) != ThingKind.INK }?.let { it.w to maxOf(it.h, tall(id, it.w, it.k)) } ?: size(id)
    private fun tall(id: String, w: Float, k: Float) = (size as? Folds)?.let { f -> things[id]?.let { f.tall(it, w / k) * k } } ?: 0f

    // ---- 크기와 줄 맞추기
    /** 카드의 크기를 바꾼다. [w]와 [h]는 새 크기이고, [whole]이면 안의 글과 그림까지 같은 배수로 커진다 */
    fun resized(p: Pan, id: String, w: Float, h: Float, whole: Boolean): Pan {
        if (id !in p.spots || kind(id) == ThingKind.INK) return p; val (w0, h0) = size(p, id); val was = p.dims[id]?.k ?: 1f
        if (whole) { val s = maxOf(w / w0, h / h0); val k = (was * s).coerceIn(.35f, 5f); val m = k / was; return p.copy(dims = p.dims + (id to Dim(w0 * m, h0 * m, k))) }
        val nw = w.coerceIn(60f * was, 1600f); return p.copy(dims = p.dims + (id to Dim(nw, maxOf(h.coerceAtMost(2400f), tall(id, nw, was), 30f * was), was)))
    }
    /** 묶음의 크기를 [k]배로 바꾼다. 든 카드와 그 사이가 함께 커지고 왼쪽 위는 그대로다. 글씨의 크기는 앱이 따로 바꾼다 */
    fun grown(p: Pan, g: String, k: Float): Pan {
        val l = p.groups[g].orEmpty().filter { it in p.spots }; if (l.isEmpty()) return p; val s = k.coerceIn(.35f, 4f)
        val x = l.minOf { p.spots.getValue(it).x }; val y = l.minOf { p.spots.getValue(it).y }
        return p.copy(spots = p.spots.mapValues { (i, v) -> if (i in l) Pt(x + (v.x - x) * s, y + (v.y - y) * s) else v }, dims = p.dims + l.filter { kind(it) != ThingKind.INK }.associateWith { i -> val (w, h) = size(p, i); Dim(w * s, h * s, (p.dims[i]?.k ?: 1f) * s) })
    }
    /** 옮기던 것이 다른 카드와 줄이 맞는 자리. [x]와 [y]는 그때 그을 안내선이다 */
    class Snap(val dx: Float, val dy: Float, val x: Float? = null, val y: Float? = null)
    fun snap(p: Pan, ids: Set<String>, dx: Float, dy: Float, reach: Float): Snap {
        val l = ids.mapNotNull { room(p, it) }; if (l.isEmpty()) return Snap(dx, dy)
        val x0 = l.minOf { it.x }; val x1 = l.maxOf { it.right }; val y0 = l.minOf { it.y }; val y1 = l.maxOf { it.bottom }
        val near = p.seen.filter { it !in ids && kind(it) != ThingKind.INK }.mapNotNull { room(p, it) }
        fun best(mine: List<Float>, theirs: List<List<Float>>): Pair<Float, Float>? { var b: Pair<Float, Float>? = null; for (t in theirs) for (i in mine.indices) { val d = t[i] - mine[i]; if (kotlin.math.abs(d) <= reach && (b == null || kotlin.math.abs(d) < kotlin.math.abs(b!!.first))) b = d to t[i] }; return b }
        val sx = best(listOf(x0 + dx, (x0 + x1) / 2 + dx, x1 + dx), near.map { listOf(it.x, it.mid.x, it.right) }); val sy = best(listOf(y0 + dy, (y0 + y1) / 2 + dy, y1 + dy), near.map { listOf(it.y, it.mid.y, it.bottom) })
        return Snap(dx + (sx?.first ?: 0f), dy + (sy?.first ?: 0f), sx?.second, sy?.second)
    }
    internal fun labels(p: Pan) = p.groups.keys.mapNotNull { g -> things[g]?.label?.takeIf { it in p.spots }?.let { g to it } }.toMap()
    /** 카드나 묶음의 둘레 */
    fun room(p: Pan, id: String): Room? {
        p.spots[id]?.let { s -> val (w, h) = size(p, id); return Room(s.x, s.y, w, h) }
        val l = p.groups[id].orEmpty().mapNotNull { m -> p.spots[m]?.let { s -> val (w, h) = size(p, m); Room(s.x, s.y, w, h) } }; if (l.isEmpty()) return null
        var x = l.minOf { it.x } - 18; var y = l.minOf { it.y } - 50; var r = l.maxOf { it.right } + 18; var b = l.maxOf { it.bottom } + 18
        if (id in p.shut) { r = x + maxOf(120f, size(id).first + 92); b = y + 50 }
        val name = things[id]?.label?.let { n -> p.spots[n]?.let { s -> val (w, h) = size(p, n); Room(s.x, s.y, w, h) } }
        if (name != null) { x = minOf(x, name.x - 16); y = minOf(y, name.y - 8); r = maxOf(r, name.right + 14); b = maxOf(b, name.bottom + 12) } else r = maxOf(r, x + size(id).first + if (id in p.rows) 96 else 40)
        return Room(x, y, r - x, b - y)
    }
    /** 묶음까지 모두 담는 둘레 */
    fun whole(p: Pan): Room? { val l = (p.seen + p.groups.keys).mapNotNull { room(p, it) }; if (l.isEmpty()) return null; val x = l.minOf { it.x }; val y = l.minOf { it.y }; return Room(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y) }
    /** 이 자리에 있는 것. 카드가 묶음보다 먼저다 */
    fun hit(p: Pan, at: Pt): String? = p.seen.reversed().firstOrNull { room(p, it)?.has(at) == true } ?: p.groups.keys.reversed().firstOrNull { room(p, it)?.has(at) == true }

    // ---- 놓기
    class Put(val pan: Pan, /** 새로 놓인 것 */ val placed: List<String>, /** 이어진 카드 */ val tied: String?)
    /**
     * 새 카드를 판에 놓는다. [at]이 카드 위면 그 카드에 이으면서 옆 빈자리에, 묶음 위면 묶음에, 아니면 그 자리에 놓는다.
     * [at]이 없으면 [view](지금 보이는 곳)의 빈자리에 놓는다. [group]이 있으면 그 묶음으로 묶는다.
     */
    fun put(p: Pan, ids: List<String>, at: Pt?, view: Room, group: String? = null): Put {
        val new = ids.distinct().filter { it !in p.spots }; if (new.isEmpty()) return Put(p, emptyList(), null)
        val g = group?.takeIf { new.size > 1 }; val hit = at?.let { hit(p, it) }; val tie = hit?.takeIf { it in p.spots }; val into = hit?.takeIf { it in p.groups }
        val n = if (new.size > 3 && view.w > 460) 2 else 1; val tall = FloatArray(n); val wide = FloatArray(n)
        val cell = new.map { id -> val (w, h) = size(p, id); val c = tall.indices.minBy { tall[it] }; val y = tall[c]; tall[c] += h + 16; wide[c] = maxOf(wide[c], w); c to y }
        val px = if (g != null) 18f else 0f; val py = if (g != null) 54f else 0f
        val w = wide.sum() + 16 * (n - 1) + px * 2; val h = tall.max() - 16 + py + if (g != null) 18f else 0f
        val taken = (p.seen + p.groups.keys).mapNotNull { room(p, it) }
        fun free(x: Float, y: Float) = Room(x, y, w, h).let { r -> taken.none { it.near(r, 12f) } }
        val spot = when {
            tie != null -> {
                val v = room(p, p.groupOf(tie) ?: tie)!!; val ty = p.spots.getValue(tie).y; val l = ArrayList<Pair<Pt, Float>>()
                for (k in 0 until 30) { val s = k * 24f; l += Pt(v.right + 50, ty + s) to s; l += Pt(v.right + 50, ty - s) to s + 8; l += Pt(v.x + s, v.bottom + 40) to s + 60; l += Pt(v.x + s, v.y - h - 40) to s + 66; l += Pt(v.x - w - 50, ty + s) to s + 90 }
                l.sortedBy { (o, c) -> c + if (o.x + w > view.right) 300 else 0 }.firstOrNull { (o, _) -> free(o.x, o.y) }?.first ?: Pt(v.right + 50, ty)
            }
            at != null -> Pt(at.x - minOf(w / 2, 110f), at.y - 26)
            p.empty -> Pt(view.x + maxOf(16f, (view.w - w) / 2), view.y + 70)
            else -> {
                var found: Pt? = null; var y = view.y + 40
                while (found == null && y < view.y + 4000) { var x = view.x + 20; while (x <= view.x + maxOf(21f, view.w - w - 12)) { if (free(x, y)) { found = Pt(x, y); break }; x += 26 }; y += 26 }
                found ?: Pt(view.x + 20, (taken.maxOfOrNull { it.bottom } ?: 0f) + 40)
            }
        }
        val left = FloatArray(n) { c -> (0 until c).sumOf { wide[it] + 16.0 }.toFloat() }
        val spots = p.spots + new.zip(cell).associate { (id, c) -> id to Pt(spot.x + px + left[c.first], spot.y + py + c.second) }
        val groups = if (g != null) p.groups + (g to new) else if (into != null) p.groups + (into to p.groups.getValue(into) + new) else p.groups
        val lines = if (tie == null) p.lines else p.lines + (if (g != null) listOf(g) else new).map { tie to it }
        return Put(p.copy(spots = spots, groups = groups, lines = lines), new, tie)
    }

    // ---- 판에서 마인드맵으로
    private class Bud(val it: String) { val kids = mutableListOf<Bud>(); var label: String? = null; var out = false; fun twig(): Twig = Twig(it, kids.map { k -> k.twig() }, label, out); fun find(id: String): Bud? = if (it == id) this else kids.firstNotNullOfOrNull { k -> k.find(id) } }
    /** 판을 보고 지은 마인드맵. [loose]는 잇지도 묶지도 않은 것이다 */
    class Sketch(val tree: Twig, val cross: List<Pair<String, String>>, val loose: List<String>)

    /** 선과 묶음으로 가지를 정한다. 이어지지 않은 덩어리는 주제가 된다. 자리를 못 정한 것은 [Twig.LOOSE] 아래에 모은다 */
    fun sketch(p: Pan): Sketch? {
        val lab = labels(p); val cards = p.spots.keys.filter { it !in lab.values }; if (cards.isEmpty()) return null
        val home = HashMap<String, String?>(); cards.forEach { home[it] = p.groupOf(it) }
        fun y(id: String) = room(p, id)?.y ?: 0f
        val e = LinkedHashMap<String, MutableList<String>>(); fun add(a: String, b: String) { e.getOrPut(a) { mutableListOf() }.let { if (b !in it) it += b }; e.getOrPut(b) { mutableListOf() }.let { if (a !in it) it += a } }
        val mids = p.mids.filter { it in p }
        mids.forEach { m -> home[m]?.let { add(m, it); home[m] = null } }
        val lines = p.lines.filter { (a, b) -> a in p && b in p && a !in lab.values && b !in lab.values }
        lines.forEach { (u, v) -> if (home[u] != null && home[u] == home[v]) return@forEach; val a = home[u] ?: u; val b = home[v] ?: v; if (a != b) add(a, b) }
        val used = HashSet<String>()
        /** 묶음에 든 카드를 위에서부터 가지로 단다. 안에서 이은 것은 그 아래에 단다 */
        fun fill(g: String, node: Bud) {
            fun go(c: String, to: Bud) { used += c; val n = Bud(c); to.kids += n; lines.forEach { (a, b) -> val o = if (a == c) b else if (b == c) a else null; if (o != null && home[o] == g && o !in used) go(o, n) } }
            cards.filter { home[it] == g && it !in used }.sortedBy { p.spots.getValue(it).let { s -> s.y + s.x / 3 } }.forEach { if (it !in used) go(it, node) }
        }
        fun grow(top: Bud) {
            val q = ArrayDeque(listOf(top))
            while (q.isNotEmpty()) { val n = q.removeFirst()
                e[n.it].orEmpty().sortedBy(::y).forEach { v ->
                    if (!used.add(v)) return@forEach
                    val c = Bud(v); c.label = lab[v]; var under = n
                    if (n.it in p.groups) { c.out = true
                        // 묶음 안의 카드에서 나온 선이면 그 카드 아래에 단다
                        val l = lines.firstOrNull { (a, z) -> home[a] == n.it && (z == v || home[z] == v) || home[z] == n.it && (a == v || home[a] == v) }
                        if (l != null) n.find(if (home[l.first] == n.it) l.first else l.second)?.let { under = it }
                    }
                    under.kids += c; if (v in p.groups) fill(v, c); q += c
                } }
        }
        val tops = mutableListOf<Bud>(); val loose = mutableListOf<String>(); val done = HashSet<String>()
        for (n in cards.filter { home[it] == null } + p.groups.keys) {
            if (!done.add(n)) continue
            val q = mutableListOf(n); var i = 0
            while (i < q.size) { e[q[i++]].orEmpty().forEach { if (done.add(it)) q += it } }
            if (q.size < 2 && n !in p.groups) { loose += n; continue }
            fun score(c: String) = (if (c in mids) 99f else 0f) + when (kind(c)) { ThingKind.EVENT, ThingKind.WORK -> 2.5f; ThingKind.GROUP -> 1.2f; else -> 0f } + (e[c]?.size ?: 0)
            val root = q.maxBy(::score); val t = Bud(root); used += root; t.label = lab[root]; if (root in p.groups) fill(root, t); grow(t); tops += t
        }
        tops.sortBy { y(it.it) - if (mids.firstOrNull() == it.it) 1e5f else 0f }
        val spare = loose.toMutableList()
        val top = if (tops.size > 1) Bud(Twig.TOP).apply { kids += tops } else tops.firstOrNull() ?: Bud(spare.removeAt(0))
        if (spare.isNotEmpty()) top.kids += Bud(Twig.LOOSE).apply { kids += spare.map(::Bud) }
        val tree = top.twig(); val par = HashMap<String, String?>(); tree.walk { n, up, _ -> par[n.it] = up?.it }
        val cross = lines.filter { (u, v) -> u in par && v in par && par[u] != v && par[v] != u && !(home[v] != null && par[u] == home[v]) && !(home[u] != null && par[v] == home[u]) && !(home[u] != null && par[home[u]!!] == v) && !(home[v] != null && par[home[v]!!] == u) }
        return Sketch(tree, cross, spare)
    }

    /** 마인드맵에 아직 없는 카드와 묶음 */
    fun fresh(p: Pan, m: MindMap?): List<String> = if (m == null) emptyList() else { val lab = labels(p).values; val on = m.tree.ids() + m.seen; (p.spots.keys.filter { it !in lab } + p.groups.keys).filter { it !in on } }
    /** 새 카드를 이어 둔 가지에 넣는다. 잇지 않은 것은 [Twig.LOOSE]에 모은다 */
    fun grow(p: Pan, m: MindMap): MindMap {
        val s = sketch(p) ?: return m; val new = fresh(p, m); val up = HashMap<String, String>(); val was = HashMap<String, Twig>()
        s.tree.walk { n, par, _ -> if (par != null) up[n.it] = par.it; was[n.it] = n }
        var t = m.tree
        fun leaf(c: String) = Twig(c, label = was[c]?.label, out = was[c]?.out == true)
        if (s.tree.it == Twig.TOP) { val tops = new.filter { up[it] == Twig.TOP }; if (tops.isNotEmpty()) { if (t.it != Twig.TOP) t = Twig(Twig.TOP, listOf(t)); tops.forEach { c -> t = t.add(Twig.TOP, leaf(c), t.kids.indexOfFirst { it.it == Twig.LOOSE }.let { if (it < 0) Int.MAX_VALUE else it }) } } }
        repeat(new.size.coerceAtMost(12)) { new.forEach { c -> val to = up[c]; if (to != null && to != Twig.LOOSE && t.find(c) == null && t.find(to) != null) t = t.add(to, leaf(c)) } }
        val rest = new.filter { t.find(it) == null }
        if (rest.isNotEmpty()) { if (t.find(Twig.LOOSE) == null) t = t.add(t.it, Twig(Twig.LOOSE)); rest.forEach { t = t.add(Twig.LOOSE, leaf(it)) } }
        return m.copy(tree = t)
    }

    // ---- 마인드맵에서 판으로
    /** 판에 펼친 결과. 자식이 있는 제목은 묶음이 되어서 [things]도 바뀔 수 있다 */
    class Spread(val pan: Pan, val placed: List<String>, val things: Map<String, Thing>)

    /** 가지를 판에 펼친다. 가지는 묶음, 자료는 카드가 된다. 판에 이미 있는 것은 건드리지 않는다 */
    fun spread(p: Pan, node: Twig, x0: Float, y0: Float, whole: Boolean, apart: Boolean = true): Spread {
        val spots = LinkedHashMap(p.spots); val lines = p.lines.toMutableList(); val groups = LinkedHashMap(p.groups.mapValues { it.value.toList() }); val mids = p.mids.toMutableList(); val turned = LinkedHashMap<String, Thing>()
        val placed = ArrayList<String>()
        fun has(id: String) = id in spots || id in groups
        fun text(n: Twig) = kind(n.it) == ThingKind.GROUP || kind(n.it) == ThingKind.TEXT && n.kids.isNotEmpty()
        fun put(id: String, x: Float, y: Float) { spots[id] = Pt(x, y); placed += id }
        fun tie(a: String, b: String) { lines += a to b }
        /** 가지와 그 아래를 (x, y)부터 놓고 차지한 폭과 높이를 돌려준다 */
        fun col(g: Twig, x: Float, y: Float): Pair<Float, Float> {
            val inside = mutableListOf<Twig>(); val outs = mutableListOf<Pair<Twig, Twig>>()
            fun dig(n: Twig, up: Twig) { if (has(n.it)) return; if (n.out || text(n)) { outs += up to n; return }; inside += n; if (up !== g) tie(up.it, n.it); n.kids.forEach { dig(it, n) } }
            if (text(g) && !has(g.it)) {
                val was = lines.size; g.kids.forEach { dig(it, g) }
                if (inside.isNotEmpty()) {
                    var lw = 0f; var ty = 54f
                    g.label?.takeIf { it !in spots && it in things }?.let { l -> put(l, x + 22, y + 10); val z = size(l); lw = z.first; ty = maxOf(54f, z.second + 22) }
                    things[g.it]?.let { t -> turned[g.it] = t.copy(kind = ThingKind.GROUP, label = g.label ?: t.label) }
                    val cols = inside.size.coerceIn(1, 3); val hs = FloatArray(cols) { y + ty }; var w = lw
                    val step = inside.maxOf { size(it.it).first } + 16
                    inside.forEach { n -> val c = hs.indices.minBy { hs[it] }; val z = size(n.it); put(n.it, x + 22 + c * step, hs[c]); hs[c] += z.second + 16; w = maxOf(w, c * step + z.first) }
                    groups[g.it] = inside.map { it.it }; placed += g.it; w = maxOf(w, size(g.it).first + 22)
                    val h = maxOf(hs.max(), y + 100) - y; var oy = y
                    outs.forEach { (up, n) -> if (has(n.it)) return@forEach; val t = col(n, x + w + 100, oy); tie(up.it, n.it); oy += t.second }
                    return w + 60 to maxOf(h + 34, oy - y)
                }
                while (lines.size > was) lines.removeAt(lines.lastIndex)
            }
            // 카드 하나와 그 오른쪽에 이은 것들
            fun row(n: Twig, rx: Float, ry: Float): Float {
                if (n !== g && text(n) && !has(n.it)) return col(n, rx, ry).second
                var w = 0f; var hh = 0f; val mine = !has(n.it)
                if (mine) { val z = size(n.it); put(n.it, rx, ry); w = z.first + 52; hh = z.second }
                val from = placed.size; var yy = ry
                n.kids.forEach { q -> if (has(q.it)) return@forEach; val t = row(q, rx + w, yy); tie(n.it, q.it); yy += t + 18 }
                val kh = if (yy > ry) yy - ry - 18 else 0f
                if (mine && kh > hh) spots[n.it] = Pt(rx, ry + (kh - hh) / 2)
                else if (hh > kh && kh > 0) placed.subList(from, placed.size).forEach { k -> spots[k]?.let { s -> spots[k] = Pt(s.x, s.y + (hh - kh) / 2) } }
                return maxOf(hh, kh)
            }
            return 0f to row(g, x, y) + 26
        }
        when {
            !whole -> col(node, x0, y0)
            node.it == Twig.TOP && apart -> { var y = y0
                node.kids.forEach { t ->
                    val from = placed.size
                    if (t.it == Twig.LOOSE || text(t)) { if (!has(t.it)) col(t, x0, y) } else { val s = IeumDesk(things + turned, size).spread(Pan("", spots, lines, groups, mids), t, x0, y, true); spots.clear(); spots += s.pan.spots; lines.clear(); lines += s.pan.lines; groups.clear(); groups += s.pan.groups; mids.clear(); mids += s.pan.mids; placed += s.placed; turned += s.things.filter { (k, v) -> things[k] != v } }
                    val now = Pan("", spots, lines, groups); val mine = placed.subList(from, placed.size)
                    if (mine.isNotEmpty()) y = maxOf(y, IeumDesk(things + turned, size).let { d -> mine.mapNotNull { d.room(now, it) }.maxOf { it.bottom } }) + 64
                } }
            else -> { val mine = !has(node.it); if (node.it !in mids) mids += node.it; var y = y0
                val z = size(node.it)
                node.kids.forEach { k -> if (has(k.it)) return@forEach; val t = col(k, x0 + z.first + 80, y); tie(node.it, k.it); y += t.second }
                if (mine) put(node.it, x0, maxOf(y0, minOf(y0 + 240, (y0 + y) / 2 - 40))) }
        }
        return Spread(p.copy(spots = spots, lines = lines, groups = groups, mids = mids).tidy(), placed.distinct(), things + turned)
    }

    /** 이은 것끼리 모아 줄을 맞춘다 */
    fun tidy(p: Pan): Pan {
        val s = sketch(p) ?: return p
        val all = things + listOf(Twig.TOP, Twig.LOOSE).associateWith { Thing(it, ThingKind.TEXT) }; val d = IeumDesk(all) { t -> p.dims[t.id]?.takeIf { t.kind != ThingKind.INK }?.let { it.w to it.h } ?: size(t) }
        val made = d.spread(Pan(p.name, mids = p.mids), s.tree.copy(kids = s.tree.kids.filter { it.it != Twig.LOOSE }), 40f, 40f, true).pan
        var x = 50f; var y = (d.whole(made)?.bottom ?: 0f) + 50; val spots = LinkedHashMap(made.spots); var tall = 0f
        p.spots.keys.filter { it !in spots }.forEach { c -> val (w, h) = size(p, c); if (x + w > 1100) { x = 50f; y += tall + 24; tall = 0f }; spots[c] = Pt(x, y); x += w + 24; tall = maxOf(tall, h) }
        // 선과 묶음은 사람이 정한 그대로 둔다
        return p.copy(spots = spots).tidy()
    }

    // ---- 마인드맵 그리기
    class Leaf(val twig: Twig, val id: String, val x: Float, val y: Float, val w: Float, /** 가지의 색 번호. 가운데는 -1 */ val hue: Int, val top: Boolean, val up: String?, /** 접혀서 안 보이는 가지 수 */ val hidden: Int)
    class Chart(val leaves: List<Leaf>, val w: Float, val h: Float) { val at = leaves.associateBy { it.id } }
    fun chart(m: MindMap, width: (Twig, Boolean) -> Float): Chart {
        val out = ArrayList<Leaf>(); var y = 20f; var right = 0f
        val trees = if (m.many && m.apart) m.tree.kids else listOf(m.tree)
        trees.forEachIndexed { ti, t ->
            val c = ArrayList<Float>(); val ws = HashMap<String, Float>()
            fun measure(n: Twig, d: Int) { val w = width(n, d == 0 && n.it != Twig.LOOSE); ws[n.it] = w; if (d < c.size) c[d] = maxOf(c[d], w) else c += w; if (n.it !in m.folded) n.kids.forEach { measure(it, d + 1) } }
            measure(t, 0)
            val xs = FloatArray(c.size + 1); xs[0] = 22f; for (i in c.indices) xs[i + 1] = xs[i] + c[i] + 52; right = maxOf(right, xs[c.size])
            fun put(n: Twig, d: Int, hue: Int, up: String?): Float {
                val kids = if (n.it in m.folded) emptyList() else n.kids
                val at = if (kids.isEmpty()) { val v = y; y += ROW; v } else { val ys = kids.mapIndexed { i, k -> put(k, d + 1, if (d == 0) (i + ti) % FIRST else hue, n.it) }; (ys.first() + ys.last()) / 2 }
                out += Leaf(n, n.it, xs[d], at, ws.getValue(n.it), hue, d == 0 && n.it != Twig.LOOSE, up, if (n.it in m.folded) n.all().size - 1 else 0); return at
            }
            put(t, 0, -1, null); if (trees.size > 1) y += 30
        }
        return Chart(out, right + 10, y + 10)
    }

    companion object { const val ROW = 56f; /** 앞의 다섯은 처음부터 있던 색이고 나머지는 달력과 같은 파스텔이다 */ const val HUES = 17; const val LEAF = 44f; const val FIRST = 5 }
}
