package kr.ocrnote.core.note

/** 표의 줄 하나, 칸 하나. [id]는 옮겨도 바뀌지 않아서 그 자리에 쓴 글씨가 따라간다 */
data class Track(val id: Int, val size: Float)

/** 표의 모양. 색과 바탕은 정해 둔 목록의 차례다. [tone]은 제목 줄의 색, [band]는 줄무늬, [open]은 세로줄이 없는 표다 */
data class GridLook(val ink: Int = 0, val weight: Float = 1f, val fill: Int = 1, val head: Boolean = true, val tone: Int = 0, val band: Boolean = false, val open: Boolean = false) {
    companion object {
        /** 바로 고르는 모양 여섯 */
        val ready = listOf("기본" to GridLook(), "줄무늬" to GridLook(band = true), "초록 제목" to GridLook(tone = 3), "선만" to GridLook(fill = 0, head = false, open = true),
            "노란 제목" to GridLook(tone = 1), "굵은 선" to GridLook(ink = 1, weight = 2.2f))
    }
}

/** 칸 하나의 모양. [fill]이 -1이면 표 모양을 따르고, [align]은 0 왼쪽, 1 가운데, 2 오른쪽이다 */
data class CellStyle(val fill: Int = -1, val bold: Boolean = false, val align: Int = 0)

/** 표. 자리는 표의 왼쪽 위를 0으로 잡는다. [texts]의 이름은 "줄/칸" 번호다. [spans]는 합친 칸의 왼쪽 위 칸과 줄 수, 칸 수다 */
data class Grid(val key: String, val rows: List<Track>, val cols: List<Track>, val texts: Map<String, String> = emptyMap(), val look: GridLook = GridLook(),
    val styles: Map<String, CellStyle> = emptyMap(), val spans: Map<String, Pair<Int, Int>> = emptyMap()) {
    /** 합친 칸들이 차지하는 자리 */
    private val joined: List<Area> = if (spans.isEmpty()) emptyList() else spans.mapNotNull { (n, s) -> find(n)?.let { Area(it.row, it.col, minOf(it.row + s.first - 1, rows.lastIndex), minOf(it.col + s.second - 1, cols.lastIndex)) } }
    val width get() = cols.total()
    val height get() = rows.total()
    fun left(c: Int) = cols.before(c)
    fun top(r: Int) = rows.before(r)
    fun name(r: Int, c: Int) = "${rows[r].id}/${cols[c].id}"
    fun text(r: Int, c: Int) = texts[name(r, c)].orEmpty()
    /** 그 칸이 든 자리. 합친 칸이면 합친 만큼이다 */
    fun area(r: Int, c: Int) = joined.firstOrNull { r in it.r0..it.r1 && c in it.c0..it.c1 } ?: Area(r, c, r, c)
    fun box(a: Area) = PaperBox(left(a.c0), top(a.r0), left(a.c1 + 1) - left(a.c0), top(a.r1 + 1) - top(a.r0))
    fun box(r: Int, c: Int) = box(area(r, c))
    fun style(r: Int, c: Int) = styles[name(r, c)] ?: CellStyle()
    /** 다른 칸에 합쳐져 보이지 않는 칸 */
    fun hidden(r: Int, c: Int) = area(r, c).let { it.r0 != r || it.c0 != c }
    fun row(y: Float) = rows.at(y)
    fun col(x: Float) = cols.at(x)
    fun cell(x: Float, y: Float): Spot? { val r = row(y); val c = col(x); return if (r < 0 || c < 0) null else area(r, c).let { Spot(it.r0, it.c0) } }
    fun find(name: String): Spot? {
        val (a, b) = name.split('/').takeIf { it.size == 2 } ?: return null
        val r = rows.indexOfFirst { it.id.toString() == a }; val c = cols.indexOfFirst { it.id.toString() == b }
        return if (r < 0 || c < 0) null else Spot(r, c)
    }
    /** 찾기에 쓸 글. 줄마다 한 줄이다 */
    fun words() = rows.indices.map { r -> cols.indices.map { text(r, it) }.filter { it.isNotBlank() }.joinToString("  ") }.filter { it.isNotEmpty() }.joinToString("\n")

    fun write(r: Int, c: Int, value: String) = copy(texts = if (value.isEmpty()) texts - name(r, c) else texts + (name(r, c) to value))
    private fun tidy() = copy(texts = texts.filterKeys { find(it) != null }, styles = styles.filterKeys { find(it) != null }, spans = spans.filterKeys { find(it) != null })
    /** [range]를 건드리는 합친 칸을 푼다. 그 방향으로 합치지 않은 것은 그대로 둔다 */
    private fun cut(row: Boolean, range: IntRange): Grid {
        val off = joined.filter { a -> val (f, l) = if (row) a.r0 to a.r1 else a.c0 to a.c1; f < l && f <= range.last && l >= range.first }
        return if (off.isEmpty()) this else copy(spans = spans - off.map { name(it.r0, it.c0) }.toSet())
    }

    /** 합친 칸이 잘리지 않게 고른 자리를 넓힌다 */
    fun spread(a: Area): Area {
        var now = a
        while (true) { val next = joined.filter { it.r0 <= now.r1 && it.r1 >= now.r0 && it.c0 <= now.c1 && it.c1 >= now.c0 }.fold(now) { x, y -> x + y }; if (next == now) return now; now = next }
    }
    /** 고른 칸들을 하나로. 글은 차례대로 이어 붙는다 */
    fun merge(at: Area): Grid {
        val a = spread(at); if (a.single) return this
        val names = (a.r0..a.r1).flatMap { r -> (a.c0..a.c1).map { name(r, it) } }; val first = names.first()
        val text = names.mapNotNull { texts[it]?.takeIf(String::isNotBlank) }.joinToString(" ")
        return copy(texts = texts - names.toSet() + (if (text.isEmpty()) emptyMap() else mapOf(first to text)), spans = spans - names.toSet() + (first to (a.r1 - a.r0 + 1 to a.c1 - a.c0 + 1)))
    }
    fun split(a: Area) = copy(spans = spans.filterKeys { k -> find(k)?.let { it.row in a.r0..a.r1 && it.col in a.c0..a.c1 } != true })
    fun style(a: Area, change: (CellStyle) -> CellStyle): Grid {
        val next = styles.toMutableMap()
        for (r in a.r0..a.r1) for (c in a.c0..a.c1) change(style(r, c)).let { if (it == CellStyle()) next.remove(name(r, c)) else next[name(r, c)] = it }
        return copy(styles = next)
    }
    /** 고른 줄이나 칸을 같은 크기로. 든 것보다 작아지지는 않는다 */
    fun even(row: Boolean, range: IntRange, room: Float, tall: Float, need: CellNeed): Grid {
        if (!row) { val v = range.map { cols[it].size }.average().toFloat(); return (copy(cols = cols.mapIndexed { i, t -> if (i in range) t.copy(size = maxOf(v, minOf(t.size, need.width(this, i)))) else t }).fit(room, need) ?: this).grow(need, tall) }
        val v = range.map { rows[it].size }.average().toFloat(); return copy(rows = rows.mapIndexed { i, t -> if (i in range) t.copy(size = v) else t }).grow(need, maxOf(tall, height))
    }
    /** 표 전체를 [w]×[h]로 키우거나 줄인다. 줄과 칸이 함께 바뀐다 */
    fun sized(w: Float, h: Float, room: Float, tall: Float, need: CellNeed): Grid {
        val k = minOf(w, room) / width; val m = minOf(h, tall) / height; val least = 26 * need.unit
        val wide = copy(cols = cols.mapIndexed { i, t -> t.copy(size = maxOf(t.size * k, minOf(t.size, need.width(this, i)))) }).fit(room, need) ?: this
        return wide.copy(rows = wide.rows.map { it.copy(size = maxOf(it.size * m, minOf(it.size, least))) }).grow(need, maxOf(tall, height))
    }
    private fun List<Track>.fresh() = (maxOfOrNull { it.id } ?: 0) + 1

    fun swap(row: Boolean, from: Int, to: Int): Grid {
        fun List<Track>.moved() = toMutableList().apply { add(to, removeAt(from)) }
        return cut(row, minOf(from, to)..maxOf(from, to)).run { if (row) copy(rows = rows.moved()) else copy(cols = cols.moved()) }
    }
    fun drop(row: Boolean, i: Int) = drop(row, i..i)
    fun drop(row: Boolean, range: IntRange) = cut(row, range).run { if (row) copy(rows = rows.filterIndexed { k, _ -> k !in range }) else copy(cols = cols.filterIndexed { k, _ -> k !in range }) }.tidy()
    /** [at] 앞에 끼어들 때 그 자리를 가로지르는 합친 칸을 푼다 */
    private fun part(row: Boolean, at: Int): Grid { val off = joined.filter { if (row) at in it.r0 + 1..it.r1 else at in it.c0 + 1..it.c1 }; return if (off.isEmpty()) this else copy(spans = spans - off.map { name(it.r0, it.c0) }.toSet()) }
    fun addRow(at: Int, size: Float) = part(true, at).copy(rows = rows.toMutableList().apply { add(at, Track(rows.fresh(), size)) })

    /** 칸을 [at]에 하나 넣는다. 쪽 너비 [room]을 넘으면 다른 칸을 줄이고, 더 줄일 수 없으면 null이다 */
    fun addCol(at: Int, room: Float, need: CellNeed): Grid? = part(false, at).copy(cols = cols.toMutableList().apply { add(at, Track(cols.fresh(), width / cols.size)) }).fit(room, need)

    /** 글과 글씨가 들어가는 만큼은 남기고 너비를 [room]에 맞춘다 */
    fun fit(room: Float, need: CellNeed): Grid? {
        var now = this
        for (k in 0 until 12) {
            val over = now.width - room; if (over <= .5f) break
            val free = now.cols.indices.map { maxOf(0f, now.cols[it].size - need.width(now, it)) }; val all = free.sum()
            if (all < over - .5f) return null
            now = now.copy(cols = now.cols.mapIndexed { i, t -> t.copy(size = t.size - free[i] * over / all) })
        }
        return now
    }

    /** 넘치는 줄을 키운다. 모자란 줄만 바뀌고, 표 높이는 [tall]을 넘지 않는다 */
    fun grow(need: CellNeed, tall: Float = Float.MAX_VALUE): Grid {
        var spare = maxOf(0f, tall - height)
        return copy(rows = rows.mapIndexed { i, t -> val more = minOf(spare, need.height(this, i) - t.size); if (more > .01f) { spare -= more; t.copy(size = t.size + more) } else t })
    }

    /** 줄 수를 [count]로 맞춘다. 늘어난 줄은 끝에 붙고, 무엇이 든 줄은 지우지 않는다. 표 높이는 [tall]을 넘지 않는다 */
    fun rowsTo(count: Int, tall: Float, need: CellNeed): Grid {
        var now = this
        while (now.rows.size > maxOf(1, count) && now.cols.indices.all { need.empty(now, now.rows.lastIndex, it) }) now = now.drop(true, now.rows.lastIndex)
        while (now.rows.size < count) {
            val size = minOf(rows.last().size, 60 * need.unit)
            if (now.height + size > tall) break
            now = now.addRow(now.rows.size, size)
        }
        return now
    }

    fun colsTo(count: Int, room: Float, need: CellNeed): Grid {
        var now = this
        while (now.cols.size > maxOf(1, count) && now.rows.indices.all { need.empty(now, it, now.cols.lastIndex) }) now = now.drop(false, now.cols.lastIndex)
        if (now.cols.size >= count) return now
        // 넣은 칸은 지금 칸들의 평균 너비다. 들어가는 데까지만 넣는다
        val size = width / cols.size
        for (n in count downTo cols.size + 1) {
            var id = cols.fresh()
            copy(cols = cols + List(n - cols.size) { Track(id++, size) }).fit(room, need)?.let { return it.grow(need) }
        }
        return this
    }

    /** [i]째 칸의 오른쪽 줄을 [by]만큼 옮긴다. 안쪽 줄은 두 칸이 나눠 갖고, 맨 끝은 표가 커진다 */
    fun edge(i: Int, by: Float, room: Float, need: CellNeed): Grid {
        val sizes = cols.map { it.size }.toMutableList(); val least = need.width(this, i)
        if (i < cols.lastIndex) {
            val low = minOf(0f, least - sizes[i]); val high = maxOf(0f, sizes[i + 1] - need.width(this, i + 1))
            val v = by.coerceIn(low, high); sizes[i] += v; sizes[i + 1] -= v
        } else sizes[i] = (sizes[i] + by).coerceIn(minOf(sizes[i], least), maxOf(sizes[i], room - width + sizes[i]))
        return copy(cols = cols.mapIndexed { k, t -> t.copy(size = sizes[k]) }).grow(need)
    }
    fun floor(i: Int, by: Float, tall: Float, need: CellNeed): Grid {
        val now = rows[i].size; val least = minOf(now, need.height(this, i))
        return copy(rows = rows.mapIndexed { k, t -> if (k == i) t.copy(size = (now + by).coerceIn(least, maxOf(now, tall - height + now))) else t })
    }
    fun scale(by: Float) = if (by == 1f) this else copy(rows = rows.map { it.copy(size = it.size * by) }, cols = cols.map { it.copy(size = it.size * by) })
    /** 내 표로 둘 것. 고른 글만 남기고 비운다 */
    fun blank(firstRow: Boolean, firstCol: Boolean) = copy(texts = texts.filterKeys { k -> find(k)?.let { firstRow && it.row == 0 || firstCol && it.col == 0 } == true })

    fun encode() = buildString {
        append("1\t").append(key).append('\t').append(look.ink).append('\t').append(look.weight).append('\t').append(look.fill).append('\t').append(if (look.head) 1 else 0)
        append('\t').append(look.tone).append('\t').append(if (look.band) 1 else 0).append('\t').append(if (look.open) 1 else 0).append('\n')
        append(rows.joinToString(",") { "${it.id}:${it.size}" }).append('\n').append(cols.joinToString(",") { "${it.id}:${it.size}" })
        for ((k, v) in texts) append('\n').append(k).append('\t').append(v.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", ""))
        // 칸 모양과 합친 칸. 예전 앱은 탭이 없는 줄을 건너뛰므로 표는 그대로 열린다
        for (k in styles.keys + spans.keys) { val s = styles[k] ?: CellStyle(); val (a, b) = spans[k] ?: (1 to 1); append("\n=$k|${s.fill}|${if (s.bold) 1 else 0}|${s.align}|$a|$b") }
    }

    data class Spot(val row: Int, val col: Int)
    /** 네모난 자리. 두 끝을 모두 든다 */
    data class Area(val r0: Int, val c0: Int, val r1: Int, val c1: Int) {
        val single get() = r0 == r1 && c0 == c1
        operator fun plus(o: Area) = Area(minOf(r0, o.r0), minOf(c0, o.c0), maxOf(r1, o.r1), maxOf(c1, o.c1))
        fun has(r: Int, c: Int) = r in r0..r1 && c in c0..c1
    }

    companion object {
        fun of(key: String, rows: Int, cols: Int, width: Float, height: Float, look: GridLook = GridLook()) = Grid(key, List(rows) { Track(it + 1, height) }, List(cols) { Track(it + 1, width) }, look = look)

        /** 읽지 못하는 것은 null이다 */
        fun decode(data: String): Grid? = runCatching {
            val lines = data.split('\n'); val head = lines[0].split('\t')
            fun tracks(s: String) = s.split(',').map { val (id, size) = it.split(':'); Track(id.toInt(), size.toFloat().also { v -> require(v.isFinite() && v > 0f) }) }.also { l -> require(l.isNotEmpty() && l.distinctBy { it.id }.size == l.size) }
            require(head[0] == "1")
            val extra = lines.drop(3).filter { it.startsWith("=") && '\t' !in it }.mapNotNull { l -> l.drop(1).split('|').takeIf { it.size == 6 }?.let { p -> p[0] to p.drop(1).map(String::toInt) } }
            Grid(head[1], tracks(lines[1]), tracks(lines[2]), lines.drop(3).filter { '\t' in it }.associate { l -> l.substringBefore('\t') to plain(l.substringAfter('\t')) },
                GridLook(head[2].toInt(), head[3].toFloat(), head[4].toInt(), head[5] == "1", head.getOrNull(6)?.toInt() ?: 0, head.getOrNull(7) == "1", head.getOrNull(8) == "1"),
                extra.associate { (k, v) -> k to CellStyle(v[0], v[1] == 1, v[2].coerceIn(0, 2)) }.filterValues { it != CellStyle() }, extra.filter { (_, v) -> v[3] > 0 && v[4] > 0 && v[3] * v[4] > 1 }.associate { (k, v) -> k to (v[3] to v[4]) })
        }.getOrNull()

        private fun plain(s: String): String { val o = StringBuilder(); var i = 0
            while (i < s.length) { val c = s[i++]; if (c != '\\' || i >= s.length) o.append(c) else when (val n = s[i++]) { 'n' -> o.append('\n'); 't' -> o.append('\t'); else -> o.append(n) } }
            return o.toString() }
        private fun List<Track>.total(): Float { var v = 0f; for (t in this) v += t.size; return v }
        private fun List<Track>.before(i: Int): Float { var v = 0f; for (k in 0 until i) v += this[k].size; return v }
        private fun List<Track>.at(p: Float): Int { var v = 0f; if (p < 0) return -1; for ((i, t) in withIndex()) { v += t.size; if (p < v) return i }; return -1 }
    }
}

/** 칸에 든 것이 차지하는 크기. [ink]는 칸 왼쪽 위에서 잰 글씨의 오른쪽 끝과 아래 끝이다 */
class CellNeed(val unit: Float, private val ink: Map<String, Pair<Float, Float>>, private val lines: (String, Float) -> Int, private val word: (String) -> Float) {
    fun empty(g: Grid, r: Int, c: Int) = g.text(r, c).isEmpty() && g.name(r, c) !in ink && g.area(r, c).single
    fun width(g: Grid, c: Int): Float {
        var w = 26 * unit
        for (r in g.rows.indices) {
            // 합친 칸은 나머지 칸이 받쳐 주는 만큼을 뺀다
            val a = g.area(r, c); if (a.r0 != r) continue
            val rest = if (a.c0 == a.c1) 0f else (a.c0..a.c1).sumOf { if (it == c) 0.0 else g.cols[it].size.toDouble() }.toFloat()
            val t = g.text(r, a.c0); if (t.isNotEmpty()) w = maxOf(w, minOf(64 * unit, word(t)) + 14 * unit - rest)
            ink[g.name(r, a.c0)]?.let { w = maxOf(w, it.first + 3 * unit - rest) }
        }
        return w
    }
    fun height(g: Grid, r: Int): Float {
        var h = 26 * unit
        for (c in g.cols.indices) {
            // 합친 칸은 맨 아랫줄이 모자란 만큼을 맡는다
            val a = g.area(r, c); if (a.c0 != c || a.r1 != r) continue
            val b = g.box(a); val rest = b.h - g.rows[r].size
            val t = g.text(a.r0, c); if (t.isNotEmpty()) h = maxOf(h, lines(t, b.w - 12 * unit) * 20 * unit + 10 * unit - rest)
            ink[g.name(a.r0, c)]?.let { h = maxOf(h, it.second + 4 * unit - rest) }
        }
        return h
    }
}

/** 글을 칸 너비에 맞춰 줄로 나눈다 */
fun wrapCell(text: String, width: Float, measure: (String) -> Float): List<String> {
    val out = mutableListOf<String>()
    for (part in text.split('\n')) {
        val line = StringBuilder(); var used = 0f; var i = 0
        while (i < part.length) {
            val n = Character.charCount(part.codePointAt(i)); val s = part.substring(i, i + n); val w = measure(s); i += n
            if (line.isNotEmpty() && used + w > width + .01f) { out.add(line.toString()); line.clear(); used = 0f }
            line.append(s); used += w
        }
        out.add(line.toString())
    }
    return out
}
