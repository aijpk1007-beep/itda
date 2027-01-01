package kr.itda.core

import kotlin.math.abs
import kotlin.math.atan2

/** 함께 움직이는 덩어리. 그룹이면 [id]가 그룹이고 [cards]는 든 카드(손으로 쓴 이름까지)다 */
class Clump(val id: String, val cards: List<String>)
enum class Tidy(val label: String) { LEFT("왼쪽"), CENTER("가운데"), RIGHT("오른쪽"), GAP_X("가로 간격"), TOP("위"), MIDDLE("세로 가운데"), BOTTOM("아래"), GAP_Y("세로 간격"), NEAT("가지런히") }

/** 두 상자의 가장자리를 잇는 굽은 선. 점 넷으로 정한다 */
class Wire(val from: Pt, val a: Pt, val b: Pt, val to: Pt) {
    fun at(t: Float): Pt { val s = 1 - t; fun f(p: Float, q: Float, r: Float, u: Float): Float { return s * s * s * p + 3 * s * s * t * q + 3 * s * t * t * r + t * t * t * u }; return Pt(f(from.x, a.x, b.x, to.x), f(from.y, a.y, b.y, to.y)) }
    /** 끝에 닿을 때의 방향 */
    val angle get() = atan2(to.y - b.y, to.x - b.x)
    companion object {
        fun between(u: Room, v: Room, end: Float = 0f): Wire {
            val p = u.mid; val q = v.mid; val dx = q.x - p.x; val dy = q.y - p.y
            if (abs(dx) * (u.h + v.h) > abs(dy) * (u.w + v.w)) { val s = if (dx < 0) -1f else 1f; val f = Pt(p.x + s * u.w / 2, p.y); val t = Pt(q.x - s * (v.w / 2 + end), q.y); val m = maxOf(24f, abs(t.x - f.x) / 2); return Wire(f, Pt(f.x + s * m, f.y), Pt(t.x - s * m, t.y), t) }
            val s = if (dy < 0) -1f else 1f; val f = Pt(p.x, p.y + s * u.h / 2); val t = Pt(q.x, q.y - s * (v.h / 2 + end)); val m = maxOf(24f, abs(t.y - f.y) / 2); return Wire(f, Pt(f.x, f.y + s * m), Pt(t.x, t.y - s * m), t)
        }
    }
}

// ---- 고른 것
/** 고른 카드를 덩어리로 나눈다. 그룹에 든 것을 모두 골랐으면 그룹이 한 덩어리다. 그룹 하나만 골랐으면 든 카드로 나눈다 */
fun IeumDesk.clumps(p: Pan, ids: Collection<String>): List<Clump> {
    val lab = labels(p); val left = LinkedHashSet(ids.filter { it in p.spots && it !in lab.values }); val out = ArrayList<Clump>()
    for ((g, l) in p.groups) if (l.isNotEmpty() && left.containsAll(l)) { out += Clump(g, l + listOfNotNull(lab[g])); left -= l.toSet() }
    left.forEach { out += Clump(it, listOf(it)) }
    return out.singleOrNull()?.takeIf { it.id in p.groups }?.let { g -> p.groups.getValue(g.id).map { Clump(it, listOf(it)) } } ?: out
}
/** 판의 모든 덩어리 */
fun IeumDesk.clumps(p: Pan): List<Clump> { val lab = labels(p); val inside = p.groups.values.flatMapTo(HashSet()) { it }; return p.groups.map { (g, l) -> Clump(g, l + listOfNotNull(lab[g])) } + p.spots.keys.filter { it !in inside && it !in lab.values }.map { Clump(it, listOf(it)) } }
private fun IeumDesk.set(p: Pan, c: Clump, x: Float, y: Float): Pan { val r = room(p, c.id) ?: return p; val dx = x - r.x; val dy = y - r.y; if (dx == 0f && dy == 0f) return p; val s = c.cards.toSet(); return p.copy(spots = p.spots.mapValues { (k, v) -> if (k in s) Pt(v.x + dx, v.y + dy) else v }) }
private fun around(l: List<Room>): Room { val x = l.minOf { it.x }; val y = l.minOf { it.y }; return Room(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y) }

// ---- 정렬과 크기
/** 고른 것을 줄 맞춘다. 줄을 맞추다 겹치면 뒤의 것을 밀어낸다 */
fun IeumDesk.lined(p: Pan, l: List<Clump>, how: Tidy): Pan {
    val c = l.mapNotNull { u -> room(p, u.id)?.let { u to it } }; if (c.size < 2) return p; val all = around(c.map { it.second }); var q = p
    fun put(u: Clump, x: Float, y: Float) { q = set(q, u, x, y) }
    when (how) {
        Tidy.LEFT, Tidy.CENTER, Tidy.RIGHT -> { var y = -Float.MAX_VALUE; c.sortedBy { it.second.y }.forEach { (u, r) -> val at = maxOf(r.y, y); put(u, when (how) { Tidy.LEFT -> all.x; Tidy.CENTER -> all.mid.x - r.w / 2; else -> all.right - r.w }, at); y = at + r.h + 12 } }
        Tidy.TOP, Tidy.MIDDLE, Tidy.BOTTOM -> { var x = -Float.MAX_VALUE; c.sortedBy { it.second.x }.forEach { (u, r) -> val at = maxOf(r.x, x); put(u, at, when (how) { Tidy.TOP -> all.y; Tidy.MIDDLE -> all.mid.y - r.h / 2; else -> all.bottom - r.h }); x = at + r.w + 16 } }
        Tidy.GAP_X, Tidy.GAP_Y -> { val down = how == Tidy.GAP_Y; val s = c.sortedBy { if (down) it.second.y else it.second.x }; val gap = maxOf(12f, ((if (down) all.h else all.w) - s.sumOf { (if (down) it.second.h else it.second.w).toDouble() }.toFloat()) / (s.size - 1)); var at = if (down) all.y else all.x
            s.forEach { (u, r) -> if (down) put(u, r.x, at) else put(u, at, r.y); at += (if (down) r.h else r.w) + gap } }
        // 옆으로 겹치는 것끼리 한 줄이 된다
        Tidy.NEAT -> { class Col(var x: Float, var r: Float) { val l = ArrayList<Pair<Clump, Room>>() }; val cols = ArrayList<Col>()
            c.sortedBy { it.second.mid.x }.forEach { e -> val r = e.second; val k = cols.lastOrNull(); if (k != null && minOf(k.r, r.right) - maxOf(k.x, r.x) > .2f * minOf(k.r - k.x, r.w)) k.l += e else cols += Col(r.x, r.right).apply { this.l += e } }
            val big = l.any { it.id in p.groups }; var x = all.x
            cols.forEach { k -> var y = all.y; k.l.sortedBy { it.second.y }.forEach { (u, r) -> put(u, x, y); y += r.h + if (big) 28 else 14 }; x += k.l.maxOf { it.second.w } + if (big) 36 else 22 } }
    }
    return q
}
/** 세우는 모양 */
enum class Shape(val label: String) { NEAT("가지런히"), GRID("바둑판"), ROW("옆으로 한 줄"), COLUMN("아래로 한 줄"), RING("둥글게"), LANES("나누어 세우기") }
/** 세우는 순서 */
enum class Order(val label: String) { NOW("지금 자리"), DATE("날짜순"), KIND("종류별"), COLOR("색별"), LINK("이어진 순서") }
private val KINDS = listOf(ThingKind.DATE, ThingKind.SIGHT, ThingKind.EVENT, ThingKind.WORK, ThingKind.TODO, ThingKind.MEMO, ThingKind.TEXT, ThingKind.INK, ThingKind.PAGE, ThingKind.QUOTE, ThingKind.WEB, ThingKind.CLIP, ThingKind.PHOTO, ThingKind.GROUP)
/** 날짜나 색처럼 화면이 아는 값. 모르면 null이고 뒤로 간다 */
class Known(val day: (String) -> Long? = { null }, val color: (String) -> Int? = { null })
private fun IeumDesk.key(p: Pan, u: Clump, how: Order, k: Known): Long = when (how) {
    Order.DATE -> u.cards.mapNotNull(k.day).minOrNull() ?: Long.MAX_VALUE
    Order.COLOR -> (k.color(u.id) ?: u.cards.firstNotNullOfOrNull(k.color))?.toLong() ?: Long.MAX_VALUE
    else -> KINDS.indexOf(kind(u.id)).let { if (it < 0) KINDS.size else it }.toLong()
}
/** 이어진 덩어리끼리의 이웃 */
private fun near(p: Pan, l: List<Clump>): Map<String, Set<String>> {
    val home = HashMap<String, String>(); l.forEach { u -> home[u.id] = u.id; u.cards.forEach { home[it] = u.id } }; val out = l.associate { it.id to LinkedHashSet<String>() }
    for ((a, b) in p.lines) { val x = home[a]; val y = home[b]; if (x != null && y != null && x != y) { out.getValue(x) += y; out.getValue(y) += x } }; return out
}
/** 정한 순서로 늘어놓은 덩어리 */
fun IeumDesk.ordered(p: Pan, l: List<Clump>, how: Order, k: Known = Known()): List<Clump> {
    val at = l.associate { u -> u.id to (room(p, u.id) ?: Room(0f, 0f, 0f, 0f)) }; val now = l.sortedWith(compareBy({ kotlin.math.round(at.getValue(it.id).y / 90) }, { at.getValue(it.id).x }))
    if (how == Order.NOW) return now; if (how != Order.LINK) return now.sortedBy { key(p, it, how, k) }
    val e = near(p, l); val by = l.associateBy { it.id }; val done = LinkedHashSet<String>()
    fun go(x: String) { if (done.add(x)) now.filter { it.id in e.getValue(x) }.forEach { go(it.id) } }
    now.sortedByDescending { e.getValue(it.id).size }.forEach { go(it.id) }; return done.map(by::getValue)
}
/** 고른 것을 모양대로 세운다. 왼쪽 위는 그대로다. [mid]는 둥글게 놓을 때 가운데에 둘 카드, [cols]는 바둑판의 칸 수다 */
fun IeumDesk.arranged(p: Pan, l: List<Clump>, shape: Shape, order: Order = Order.NOW, cols: Int = 3, mid: String? = null, k: Known = Known()): Pan {
    if (shape == Shape.NEAT) return lined(p, l, Tidy.NEAT)
    val c = ordered(p, l.filter { room(p, it.id) != null }, order, k); if (c.size < 2) return p; val r = c.associate { it.id to room(p, it.id)!! }; val all = around(r.values.toList()); val gap = if (c.any { it.id in p.groups }) 28f else 18f; var q = p
    fun put(u: Clump, x: Float, y: Float) { q = set(q, u, x, y) }
    fun down(col: List<Clump>, x: Float): Float { var y = all.y; col.forEach { put(it, x, y); y += r.getValue(it.id).h + gap }; return col.maxOf { r.getValue(it.id).w } }
    when (shape) {
        Shape.GRID -> { val n = cols.coerceIn(1, c.size); val wide = FloatArray(n); c.forEachIndexed { i, u -> wide[i % n] = maxOf(wide[i % n], r.getValue(u.id).w) }; var y = all.y
            c.chunked(n).forEach { row -> var x = all.x; row.forEachIndexed { i, u -> put(u, x, y); x += wide[i] + gap }; y += row.maxOf { r.getValue(it.id).h } + gap } }
        Shape.ROW -> { var x = all.x; c.forEach { put(it, x, all.y); x += r.getValue(it.id).w + gap } }
        Shape.COLUMN -> down(c, all.x)
        Shape.LANES -> { var x = all.x; c.groupBy { key(p, it, order, k) }.values.forEach { col -> x += down(col, x) + gap * 2 } }
        else -> { val e = near(p, c); val m = c.firstOrNull { mid != null && (it.id == mid || mid in it.cards) } ?: c.maxBy { e.getValue(it.id).size }; val rest = c - m; val b = r.getValue(m.id); var far = 90f
            // 서로 닿지 않을 때까지 넓힌다
            while (true) { val spots = rest.mapIndexed { i, u -> val t = -Math.PI / 2 + i * 2 * Math.PI / rest.size; val z = r.getValue(u.id); u to Room(all.mid.x + (kotlin.math.cos(t) * far * 1.35).toFloat() - z.w / 2, all.mid.y + (kotlin.math.sin(t) * far).toFloat() - z.h / 2, z.w, z.h) } + (m to Room(all.mid.x - b.w / 2, all.mid.y - b.h / 2, b.w, b.h))
                if (far < 6000 && spots.indices.any { i -> (0 until i).any { spots[i].second.near(spots[it].second, 14f) } }) { far *= 1.08f; continue }
                val x = spots.minOf { it.second.x } - all.x; val y = spots.minOf { it.second.y } - all.y; spots.forEach { (u, z) -> put(u, z.x - x, z.y - y) }; break } }
    }
    return q
}
private fun picture(k: ThingKind?) = k == ThingKind.PHOTO || k == ThingKind.CLIP || k == ThingKind.PAGE
/** 가장 넓은 것에 폭을 맞춘다. 그림은 비율을 지킨다. [tall]이면 글 카드의 높이까지 맞춘다 */
fun IeumDesk.evened(p: Pan, ids: Collection<String>, tall: Boolean): Pan {
    val l = ids.filter { it in p.spots && kind(it) != ThingKind.INK }; if (l.size < 2) return p; val w = l.maxOf { size(p, it).first }; var q = p
    fun fit(h: Float) = l.forEach { id -> if (picture(kind(id))) { val (w0, h0) = size(p, id); q = resized(q, id, w, h0 * w / w0, true) } else q = resized(q, id, w, h, false) }
    fit(0f); if (tall) l.filter { !picture(kind(it)) }.maxOfOrNull { size(q, it).second }?.let { h -> q = p; fit(h) }
    return parted(q, l)
}
/** 처음 크기로 */
fun IeumDesk.plain(p: Pan, ids: Collection<String>): Pan = parted(p.copy(dims = p.dims - ids.toSet()), ids)
/** 커진 카드가 아래 카드를 덮으면 아래 것을 내린다 */
private fun IeumDesk.parted(p: Pan, ids: Collection<String>): Pan { var q = p; val s = ids.sortedBy { p.spots.getValue(it).y }; for (n in s.indices) for (m in n + 1 until s.size) { val a = room(q, s[n])!!; val b = room(q, s[m])!!; if (a.near(b, 0f) && a.bottom + 8 > b.y) q = q.copy(spots = q.spots + (s[m] to Pt(b.x, a.bottom + 12))) }; return q }

/** 그룹에 든 카드를 위에서부터 한 줄로 세운다. ([x], [y])가 첫 카드의 자리다 */
fun IeumDesk.stacked(p: Pan, g: String, x: Float, y: Float): Pan { var at = y; val spots = LinkedHashMap(p.spots); p.groups[g].orEmpty().sortedBy { room(p, it)?.mid?.y ?: 0f }.forEach { spots[it] = Pt(x, at); at += size(p, it).second + 12 }; return p.copy(spots = spots) }
/** 알아서 줄 서는 그룹을 다시 세운다. 그대로 있던 카드가 있으면 [was]의 자리에서, 모두 옮겼으면 새 자리에서 세운다 */
fun IeumDesk.ranked(p: Pan, was: Pan?): Pan {
    var q = p
    for (g in p.rows) { val l = p.groups[g].orEmpty().mapNotNull { p.spots[it] }; if (l.isEmpty()) continue
        val old = was?.groups?.get(g).orEmpty().filter { it in was!!.spots }; val still = old.any { it in p.groups.getValue(g) && was!!.spots[it] == p.spots[it] }
        val from = if (still) old.map { was!!.spots.getValue(it) } else l
        q = stacked(q, g, from.minOf { it.x }, from.minOf { it.y }) }
    return q
}

// ---- 펼치기와 모으기
/** 겹친 덩어리를 [gap]만큼 떨어질 때까지 서로 밀어낸다. 가까이 있던 것은 가까이 남는다. [wide]가 크면 옆으로 더 편다 */
fun IeumDesk.pushed(p: Pan, l: List<Clump>, gap: Float, wide: Float): Pan {
    val c = l.mapNotNull { u -> room(p, u.id)?.let { u to it } }; if (c.size < 2) return p
    val x = FloatArray(c.size) { c[it].second.x }; val y = FloatArray(c.size) { c[it].second.y }; val w = FloatArray(c.size) { c[it].second.w }; val h = FloatArray(c.size) { c[it].second.h }
    for (n in 0 until 500) { var hit = false
        for (i in x.indices) for (j in i + 1 until x.size) { val dx = x[j] + w[j] / 2 - x[i] - w[i] / 2; val dy = y[j] + h[j] / 2 - y[i] - h[i] / 2; val ox = (w[i] + w[j]) / 2 + gap - abs(dx); val oy = (h[i] + h[j]) / 2 + gap - abs(dy)
            if (ox > .5f && oy > .5f) { hit = true; if (ox < oy * wide) { val s = (if (dx < 0) -1 else 1) * ox / 2; x[i] -= s; x[j] += s } else { val s = (if (dy < 0) -1 else 1) * oy / 2; y[i] -= s; y[j] += s } } }
        if (!hit) break }
    var q = p; c.forEachIndexed { i, (u, _) -> q = set(q, u, x[i], y[i]) }; return q
}
/** 두르기 쉽게 겹친 것을 펼친다. 원래 자리를 적어 둔다 */
fun IeumDesk.opened(p: Pan, wide: Float): Pan = if (p.home.isNotEmpty()) p else pushed(p, clumps(p), 44f, wide).copy(home = p.spots + p.groups.keys.associateWith { Pt(0f, 0f) })
/** 펼친 것을 모은다. 그대로인 카드는 있던 자리 가까이로, 새로 만든 그룹은 든 카드가 있던 곳의 가운데로 간다 */
fun IeumDesk.gathered(p: Pan, wide: Float): Pan {
    if (p.home.isEmpty()) return p; var q = p.copy(spots = p.spots.mapValues { (k, v) -> p.home[k] ?: v }); val lab = labels(p)
    for ((g, l) in p.groups) if (g !in p.home) { val r = l.map { q.spots.getValue(it) }; val x = r.sumOf { it.x.toDouble() }.toFloat() / l.size; val y = r.sumOf { it.y.toDouble() }.toFloat() / l.size
        // 펼쳤을 때 세운 차례를 지킨다
        val order = l.sortedBy { p.spots.getValue(it).y }; var at = y; val s = LinkedHashMap(q.spots); order.forEach { s[it] = Pt(x, at); at += size(q, it).second + 12 }; lab[g]?.let { n -> s[n] = Pt(x + 4, y - size(q, n).second - 12) }; q = q.copy(spots = s) }
    return pushed(q, clumps(q), 18f, wide).copy(home = emptyMap())
}

// ---- 잇기
private fun Pan.tied(a: String, b: String) = lines.any { it == a to b || it == b to a }
/** 아직 잇지 않았으면 잇는다. 있던 선은 그대로 둔다 */
fun Pan.join(a: String, b: String, look: Look? = null): Pan = if (a == b || tied(a, b)) this else copy(lines = lines + (a to b), looks = if (look == null) looks else looks + ((a to b) to look))
/** [mid] 하나에 나머지를 모두 잇는다 */
fun IeumDesk.starred(p: Pan, l: List<Clump>, mid: String): Pan = l.filter { it.id != mid && mid !in it.cards }.fold(p) { q, u -> q.join(mid, u.id) }
/** 고른 것이 세로로 길게 놓였는가 */
fun IeumDesk.tall(p: Pan, l: List<Clump>): Boolean = l.mapNotNull { room(p, it.id) }.let { r -> r.isEmpty() || around(r).let { it.h >= it.w } }
/** 놓인 차례대로 화살표로 잇는다. 세로로 길면 위에서 아래로, 가로로 길면 왼쪽에서 오른쪽으로 */
fun IeumDesk.chained(p: Pan, l: List<Clump>): Pan { val c = l.mapNotNull { u -> room(p, u.id)?.let { u to it } }; if (c.size < 2) return p; val down = tall(p, l); return c.sortedBy { if (down) it.second.y else it.second.x }.zipWithNext().fold(p) { q, (a, b) -> q.join(a.first.id, b.first.id, Look(arrow = true)) } }
/** 그룹과 그룹을 선 하나로 잇는다 */
fun IeumDesk.bridged(p: Pan, l: List<Clump>): Pan = l.filter { it.id in p.groups }.zipWithNext().fold(p) { q, (a, b) -> q.join(a.id, b.id) }
/** 고른 것에 붙은 선. [inner]면 고른 것끼리 이은 선만 */
fun IeumDesk.wires(p: Pan, ids: Collection<String>, inner: Boolean): List<Pair<String, String>> { val s = ids.toSet(); val on = s + p.groups.filterValues { it.isNotEmpty() && s.containsAll(it) }.keys; return p.lines.filter { (a, b) -> if (inner) a in on && b in on else a in on || b in on } }
/** 이 선과 같은 카드나 그룹에 붙은 선. 양쪽 가운데 많은 쪽이다 */
fun Pan.kin(l: Pair<String, String>): List<Pair<String, String>> = listOfNotNull(l.first, l.second, groupOf(l.first), groupOf(l.second)).distinct().map { x -> lines.filter { (a, b) -> a == x || b == x || groupOf(a) == x || groupOf(b) == x } }.maxByOrNull { it.size }.orEmpty().ifEmpty { listOf(l) }
/** 선이 따라갈 그룹. 그룹에서 카드로 간 선은 그룹을, 카드에서 그룹으로 간 선도 그룹을 따른다 */
fun Pan.hueOf(l: Pair<String, String>): String? { fun g(x: String): String? { return if (x in groups) x else groupOf(x) }; val a = g(l.first); val b = g(l.second); return if (a != null && l.second !in groups) a else b ?: a }
/** 보이는 선과 그 굽은 모습. 접은 그룹에 든 카드의 선은 그룹에서 나가고, 겹치면 하나만 보인다 */
fun IeumDesk.wires(p: Pan, moved: (String) -> Pt = { Pt(0f, 0f) }): List<Pair<Pair<String, String>, Wire>> {
    val done = LinkedHashMap<Set<String>, Pair<String, String>>()
    for (l in p.lines) { val a = p.shown(l.first); val b = p.shown(l.second); if (a == b) continue; val k = setOf(a, b); if (k !in done || a == l.first && b == l.second) done[k] = l }
    return done.values.mapNotNull { l -> fun r(x: String): Room? { return p.shown(x).let { s -> room(p, s)?.let { r -> val o = moved(s); Room(r.x + o.x, r.y + o.y, r.w, r.h) } } }; val u = r(l.first); val v = r(l.second); if (u == null || v == null) null else l to Wire.between(u, v, if (p.look(l).arrow) 4f else 0f) }
}
