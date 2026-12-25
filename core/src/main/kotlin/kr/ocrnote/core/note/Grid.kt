package kr.ocrnote.core.note

/** 표의 줄 하나, 칸 하나. [id]는 옮겨도 바뀌지 않아서 그 자리에 쓴 글씨가 따라간다 */
data class Track(val id: Int, val size: Float)

/** 표의 모양. 색과 바탕은 정해 둔 목록의 차례다 */
data class GridLook(val ink: Int = 0, val weight: Float = 1f, val fill: Int = 1, val head: Boolean = true)

/** 표. 자리는 표의 왼쪽 위를 0으로 잡는다. [texts]의 이름은 "줄/칸" 번호다 */
data class Grid(val key: String, val rows: List<Track>, val cols: List<Track>, val texts: Map<String, String> = emptyMap(), val look: GridLook = GridLook()) {
    val width get() = cols.total()
    val height get() = rows.total()
    fun left(c: Int) = cols.before(c)
    fun top(r: Int) = rows.before(r)
    fun name(r: Int, c: Int) = "${rows[r].id}/${cols[c].id}"
    fun text(r: Int, c: Int) = texts[name(r, c)].orEmpty()
    fun box(r: Int, c: Int) = PaperBox(left(c), top(r), cols[c].size, rows[r].size)
    fun row(y: Float) = rows.at(y)
    fun col(x: Float) = cols.at(x)
    fun cell(x: Float, y: Float): Spot? { val r = row(y); val c = col(x); return if (r < 0 || c < 0) null else Spot(r, c) }
    fun find(name: String): Spot? {
        val (a, b) = name.split('/').takeIf { it.size == 2 } ?: return null
        val r = rows.indexOfFirst { it.id.toString() == a }; val c = cols.indexOfFirst { it.id.toString() == b }
        return if (r < 0 || c < 0) null else Spot(r, c)
    }
    /** 찾기에 쓸 글. 줄마다 한 줄이다 */
    fun words() = rows.indices.map { r -> cols.indices.map { text(r, it) }.filter { it.isNotBlank() }.joinToString("  ") }.filter { it.isNotEmpty() }.joinToString("\n")

    fun write(r: Int, c: Int, value: String) = copy(texts = if (value.isEmpty()) texts - name(r, c) else texts + (name(r, c) to value))
    private fun tidy() = copy(texts = texts.filterKeys { find(it) != null })
    private fun List<Track>.fresh() = (maxOfOrNull { it.id } ?: 0) + 1

    fun swap(row: Boolean, from: Int, to: Int): Grid {
        fun List<Track>.moved() = toMutableList().apply { add(to, removeAt(from)) }
        return if (row) copy(rows = rows.moved()) else copy(cols = cols.moved())
    }
    fun drop(row: Boolean, i: Int) = (if (row) copy(rows = rows.filterIndexed { k, _ -> k != i }) else copy(cols = cols.filterIndexed { k, _ -> k != i })).tidy()
    fun addRow(at: Int, size: Float) = copy(rows = rows.toMutableList().apply { add(at, Track(rows.fresh(), size)) })

    /** 칸을 [at]에 하나 넣는다. 쪽 너비 [room]을 넘으면 다른 칸을 줄이고, 더 줄일 수 없으면 null이다 */
    fun addCol(at: Int, room: Float, need: CellNeed): Grid? = copy(cols = cols.toMutableList().apply { add(at, Track(cols.fresh(), width / cols.size)) }).fit(room, need)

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
        append("1\t").append(key).append('\t').append(look.ink).append('\t').append(look.weight).append('\t').append(look.fill).append('\t').append(if (look.head) 1 else 0).append('\n')
        append(rows.joinToString(",") { "${it.id}:${it.size}" }).append('\n').append(cols.joinToString(",") { "${it.id}:${it.size}" })
        for ((k, v) in texts) append('\n').append(k).append('\t').append(v.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", ""))
    }

    data class Spot(val row: Int, val col: Int)

    companion object {
        fun of(key: String, rows: Int, cols: Int, width: Float, height: Float, look: GridLook = GridLook()) = Grid(key, List(rows) { Track(it + 1, height) }, List(cols) { Track(it + 1, width) }, look = look)

        /** 읽지 못하는 것은 null이다 */
        fun decode(data: String): Grid? = runCatching {
            val lines = data.split('\n'); val head = lines[0].split('\t')
            fun tracks(s: String) = s.split(',').map { val (id, size) = it.split(':'); Track(id.toInt(), size.toFloat().also { v -> require(v.isFinite() && v > 0f) }) }.also { l -> require(l.isNotEmpty() && l.distinctBy { it.id }.size == l.size) }
            require(head[0] == "1")
            Grid(head[1], tracks(lines[1]), tracks(lines[2]), lines.drop(3).filter { '\t' in it }.associate { l -> l.substringBefore('\t') to plain(l.substringAfter('\t')) },
                GridLook(head[2].toInt(), head[3].toFloat(), head[4].toInt(), head[5] == "1"))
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
    fun empty(g: Grid, r: Int, c: Int) = g.text(r, c).isEmpty() && g.name(r, c) !in ink
    fun width(g: Grid, c: Int): Float {
        var w = 26 * unit
        for (r in g.rows.indices) {
            val t = g.text(r, c); if (t.isNotEmpty()) w = maxOf(w, minOf(64 * unit, word(t)) + 14 * unit)
            ink[g.name(r, c)]?.let { w = maxOf(w, it.first + 3 * unit) }
        }
        return w
    }
    fun height(g: Grid, r: Int): Float {
        var h = 26 * unit
        for (c in g.cols.indices) {
            val t = g.text(r, c); if (t.isNotEmpty()) h = maxOf(h, lines(t, g.cols[c].size - 12 * unit) * 20 * unit + 10 * unit)
            ink[g.name(r, c)]?.let { h = maxOf(h, it.second + 4 * unit) }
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
