package kr.itda.core

/**
 * 어느 기기가 어디까지 고친 것인지. 기기마다 마지막으로 고친 때를 "기기:때"로 잇는다.
 * 한쪽이 다른 쪽을 모두 품으면 품은 쪽이 새 것이고, 서로 품지 못하면 두 기기에서 따로 고친 것이다.
 */
@JvmInline
value class Trace(val text: String) {
    val map: Map<String, Long> get() = if (text.isEmpty()) emptyMap() else text.split(',').associate { it.substringBefore(':') to it.substringAfter(':').toLong() }
    /** 마지막으로 고친 때와 그 기기 */
    val last: Pair<Long, String> get() = map.entries.maxWithOrNull(compareBy({ it.value }, { it.key }))?.let { it.value to it.key } ?: (0L to "")
    fun covers(o: Trace): Boolean { if (text == o.text) return true; val m = map; return o.map.all { (d, t) -> (m[d] ?: 0) >= t } }
    operator fun plus(o: Trace): Trace { if (text == o.text) return this; val m = map.toMutableMap(); o.map.forEach { (d, t) -> m[d] = maxOf(m[d] ?: 0, t) }; return of(m) }
    /** [dev]가 [at]에 고쳤다. 시계가 뒤로 가도 앞의 것보다 뒤로 적는다 */
    fun by(dev: String, at: Long): Trace = of(map + (dev to maxOf(at, last.first + 1)))
    /** [o]보다 나중인지. 때가 같으면 기기 이름으로 정해 어느 기기에서나 같은 답이 나온다 */
    fun later(o: Trace): Boolean { val a = last; val b = o.last; return if (a.first != b.first) a.first > b.first else a.second > b.second }

    companion object { fun of(m: Map<String, Long>) = Trace(m.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }) }
}

/** 따로 고친 두 가지를 칸마다 합친 것. [lost]는 양쪽이 다르게 고쳐서 한쪽을 버린 칸이다 */
class Blended(val row: Map<String, Any?>, val lost: Set<String>)

/** 한쪽만 고친 칸은 고친 쪽을 따르고, 양쪽이 고친 칸은 [late](나중 것)를 따른다. [units]의 칸들은 함께 움직인다 */
fun blend(base: Map<String, Any?>, early: Map<String, Any?>, late: Map<String, Any?>, units: List<Set<String>> = emptyList()): Blended {
    val out = LinkedHashMap<String, Any?>(); val lost = LinkedHashSet<String>(); val keys = early.keys + late.keys
    for (unit in units.map { it intersect keys } + (keys - units.flatten().toSet()).map(::setOf)) {
        fun Map<String, Any?>.part() = unit.associateWith { this[it] }
        val e = early.part(); val l = late.part(); val b = base.part()
        out += if (l == b) e else l
        if (l != b && e != b && e != l) lost += unit
    }
    return Blended(out, lost)
}

private fun <K, V> Map<K, V>.joined(early: Map<K, V>, late: Map<K, V>): Map<K, V> {
    val out = LinkedHashMap<K, V>()
    for (k in late.keys + early.keys) { val b = this[k]; val e = early[k]; val l = late[k]; val v = if (l == b) e else if (e == b) l else l ?: e; if (v != null) out[k] = v }
    return out
}
private fun <T> List<T>.joined(early: List<T>, late: List<T>): List<T> { val b = toSet(); val e = early.toSet(); val l = late.toSet(); return (late + early).distinct().filter { if (it in b) it in e && it in l else true } }
private fun <T> one(base: T?, early: T, late: T): T = if (late == base) early else late

/**
 * 두 기기에서 따로 고친 이음을 합친다. 놓은 카드, 획, 선, 그룹마다 견주므로 양쪽에서 넣은 것이 모두 남는다.
 * [base]는 갈라지기 전의 것이다. 없으면 어느 쪽에서 지웠는지 알 수 없어 둘 다 남긴다.
 */
fun joinIeum(base: Ieum?, early: Ieum, late: Ieum): Ieum {
    val b = base ?: Ieum(late.id, late.name, pans = emptyList())
    val things = b.things.joined(early.things, late.things).mapValues { (k, t) ->
        // 같은 카드에 양쪽에서 쓴 획은 모두 남긴다
        val e = early.things[k]; val l = late.things[k]
        if (e != null && l != null && e.lines != l.lines) t.copy(lines = b.things[k]?.lines.orEmpty().associateBy { it.id }.joined(e.lines.associateBy { it.id }, l.lines.associateBy { it.id }).values.toList()) else t
    }
    val n = if (base != null && late.pans.size == base.pans.size) early.pans.size else if (base != null && early.pans.size == base.pans.size) late.pans.size else maxOf(early.pans.size, late.pans.size)
    val pans = (0 until n).mapNotNull { i ->
        val e = early.pans.getOrNull(i); val l = late.pans.getOrNull(i); if (e == null || l == null) return@mapNotNull l ?: e
        val o = b.pans.getOrNull(i) ?: Pan(l.name)
        val spots = o.spots.joined(e.spots, l.spots).filterKeys { it in things || it in e.groups || it in l.groups }
        val groups = o.groups.joined(e.groups, l.groups).mapValues { (k, v) -> val x = e.groups[k]; val y = l.groups[k]; if (x != null && y != null) o.groups[k].orEmpty().joined(x, y) else v }
        val here = spots.keys + groups.keys
        val lines = o.lines.joined(e.lines, l.lines).filter { it.first in here && it.second in here }
        l.copy(one(o.name, e.name, l.name), spots, lines, groups, o.mids.joined(e.mids, l.mids).filter { it in here }, o.dims.joined(e.dims, l.dims).filterKeys { it in here }, o.looks.joined(e.looks, l.looks).filterKeys { it in lines },
            o.shut.toList().joined(e.shut.toList(), l.shut.toList()).filter { it in groups }.toSet(), o.rows.toList().joined(e.rows.toList(), l.rows.toList()).filter { it in groups }.toSet(), one(o.home, e.home, l.home))
    }
    val d = b.desk; val x = early.desk; val y = late.desk
    val desk = y.copy(folders = d.folders.associateBy { it.id }.joined(x.folders.associateBy { it.id }, y.folders.associateBy { it.id }).values.toList(), items = d.items.associateBy { it.ref }.joined(x.items.associateBy { it.ref }, y.items.associateBy { it.ref }).values.toList(),
        put = d.put.joined(x.put, y.put), log = (x.log + y.log).distinct().sortedBy { it.at }.takeLast(DeskOf.MAX_LOG))
    return late.copy(name = one(base?.name, early.name, late.name), things = things, pans = pans.ifEmpty { late.pans }, map = one(b.map, early.map, late.map), pinned = one(base?.pinned, early.pinned, late.pinned),
        trashed = one(base?.trashed, early.trashed, late.trashed), touched = maxOf(early.touched, late.touched), desk = desk)
}
