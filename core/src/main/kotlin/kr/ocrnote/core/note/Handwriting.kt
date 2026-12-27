package kr.ocrnote.core.note

import kotlin.math.abs

/** 획 하나가 차지하는 자리 */
data class InkBox(val id: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val w get() = right - left
    val h get() = bottom - top
}

/** 붙어 있는 획들. 대개 글자 하나다. [flat]이면 줄표나 마침표처럼 낮아서 줄을 재는 데 쓰지 않는다 */
data class Glyphs(val ids: List<String>, val left: Float, val top: Float, val right: Float, val bottom: Float, val flat: Boolean = false) {
    val h get() = bottom - top
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
}

/** 지금 쓰는 한 줄. [level]은 줄이 놓일 높이이고 [size]는 글자의 보통 높이다 */
data class WrittenRow(val glyphs: List<Glyphs>, val size: Float, val slope: Float, val base: Float, val level: Float, /** 줄 있는 종이면 그 줄 */ val rule: Float?, /** 다음 줄까지 */ val step: Float, /** 다 쓴 글자들의 맨 아래 */ val floor: Float = level) {
    val left get() = glyphs.minOf { it.left }
    val right get() = glyphs.maxOf { it.right }
    val ids get() = glyphs.flatMap { it.ids }
    /** 쓴 글씨가 실제로 지나는 높이 */
    fun at(x: Float) = base + slope * x
}

/** 한 쪽에서 찾은 글씨 한 줄. [ids]는 쓴 차례이고 [line]이 같으면 나란히 놓인 것이다. 글자가 하나뿐이면 [row]가 없다 */
data class InkRow(val ids: List<String>, val box: PaperBox, val row: WrittenRow?, val size: Float, val line: Int = 0)

/** 획을 옮기고 키우는 양. ([ax], [ay])를 두고 [scale]만큼 키운 뒤 [dy]만큼 내린다 */
data class Nudge(val dy: Float, val scale: Float = 1f, val ax: Float = 0f, val ay: Float = 0f) {
    fun move(p: InkPoint) = p.copy(x = ax + (p.x - ax) * scale, y = ay + (p.y - ay) * scale + dy)
}

/** 손으로 쓴 줄을 알아보고 고르게 놓는다. 획은 옮기거나 조금 키우기만 하고 새로 그리지 않는다 */
object Handwriting {
    private const val JOIN = 2.5f
    private const val SMALL = 7f
    private const val TALL = 72f

    /** 종이의 가로줄 높이. 줄이 없거나 문서면 비어 있다 */
    fun rules(paper: Stationery, w: Float, h: Float, gap: Float = LINE): List<Float> {
        if (paper == Stationery.MUSIC || paper == Stationery.WRITING || paper == Stationery.SET) return emptyList()
        val l = sortedSetOf<Float>(); paper.draw(w, h, gap) { x, y, r, b -> if (y == b && r - x > w * .4f) l += y }
        return l.toList().takeIf { it.size > 5 }.orEmpty()
    }

    /** [strokes]의 마지막 획이 든 줄. 그림이나 밑줄이면 null이다. [before]는 이 줄에서 이미 정한 높이다 */
    fun row(strokes: List<InkBox>, rules: List<Float> = emptyList(), before: Float? = null): WrittenRow? {
        val last = strokes.lastOrNull() ?: return null
        val all = join(strokes.filter { it.h <= TALL && !(it.w > 60 && it.w > it.h * 5) || it === last })
        val first = all.first { last.id in it.ids }
        return row(syllables(all, first), last, rules, before)
    }

    /** 아직 글자가 하나뿐인 줄. 안내선을 첫 글자부터 보이는 데만 쓰고 글씨를 맞추지는 않는다. 그림처럼 크거나 점처럼 작으면 null이다 */
    fun first(strokes: List<InkBox>, rules: List<Float> = emptyList()): WrittenRow? {
        val last = strokes.lastOrNull() ?: return null; if (last.h > TALL || last.w > TALL * 1.5f) return null
        val near = strokes.filter { it === last || it.h <= TALL && it.right > last.left - TALL && it.left < last.right + TALL && it.bottom > last.top - TALL && it.top < last.bottom + TALL }
        val all = join(near); val g = syllables(all, all.first { last.id in it.ids }).first { last.id in it.ids }
        if (maxOf(g.h, g.right - g.left) !in SMALL * 1.3f..TALL) return null
        // 'ㅡ'처럼 낮은 첫 획은 폭으로 글자 크기를 어림한다
        val size = maxOf(g.h, (g.right - g.left) * .8f); val gap = rules.zipWithNext { a, b -> b - a }.median()
        val rule = gap?.let { under(rules, g.bottom, it) }?.takeIf { size < gap * 1.3f }
        return WrittenRow(listOf(g), size, 0f, g.bottom, g.bottom, rule, if (rule != null) gap else size * 1.9f, g.bottom)
    }
    /** [y]에서 쓰는 글씨가 놓일 종이의 줄 */
    fun under(rules: List<Float>, y: Float, gap: Float): Float? = rules.firstOrNull { it >= y - gap * .2f }?.takeIf { it - y < gap }

    /** 한 쪽의 글씨를 줄로 나눈다. 그림, 밑줄, 낙서는 뺀다. 위에서 아래로, 왼쪽에서 오른쪽으로 놓는다 */
    fun rows(strokes: List<InkBox>, rules: List<Float> = emptyList()): List<InkRow> {
        val order = HashMap<String, Int>(); val box = HashMap<String, InkBox>(); val left = LinkedHashMap<String, InkBox>()
        strokes.forEachIndexed { i, s -> order[s.id] = i; box[s.id] = s; if (s.h <= TALL && !(s.w > 60 && s.w > s.h * 5)) left[s.id] = s }
        val out = mutableListOf<InkRow>()
        while (left.isNotEmpty()) {
            // 점은 글자 크기를 모르게 하니 가장 큰 획에서 시작한다
            val from = left.values.maxBy { maxOf(it.h, it.w) }; val y = (from.top + from.bottom) / 2
            val near = left.values.filter { it !== from && abs((it.top + it.bottom) / 2 - y) < TALL * 1.5f } + from
            val row = row(near, rules)
            val (ids, size) = if (row != null) row.ids to row.size else {
                val all = join(near); val one = syllables(all, all.first { from.id in it.ids }).first { from.id in it.ids }
                one.ids to if (one.h in SMALL..TALL && one.right - one.left in 2f..TALL * 1.5f) one.h else 0f
            }
            ids.forEach(left::remove); left.remove(from.id)
            if (size == 0f) continue
            val b = ids.map(box::getValue); val l = b.minOf { it.left }; val t = b.minOf { it.top }
            out += InkRow(ids.sortedBy(order::getValue), PaperBox(l, t, b.maxOf { it.right } - l, b.maxOf { it.bottom } - t), row, size)
        }
        // 나란히 놓인 것끼리 한 줄로 본다
        val lines = mutableListOf<MutableList<InkRow>>()
        for (r in out.sortedBy { it.box.y + it.box.h / 2 }) {
            val c = r.box.y + r.box.h / 2
            val same = lines.lastOrNull()?.takeIf { l -> l.any { abs(it.box.y + it.box.h / 2 - c) < minOf(it.size, r.size) * .6f } && l.none { it.box.x < r.box.x + r.box.w && r.box.x < it.box.x + it.box.w } }
            if (same != null) same += r else lines += mutableListOf(r)
        }
        return lines.flatMapIndexed { i, l -> l.sortedBy { it.box.x }.map { it.copy(line = i) } }
    }

    /** 가, 노, 각처럼 떨어져 적힌 자음과 모음을 글자 하나로 묶는다. [at] 둘레만 본다 */
    private fun syllables(all: List<Glyphs>, at: Glyphs): List<Glyphs> {
        val (near, far) = all.partition { abs(it.y - at.y) < TALL && abs(it.x - at.x) < TALL * 6 }
        // 처음에는 자모의 높이만 보인다. 묶인 글자의 높이로 다시 재어 한 번 더 묶는다
        fun tall(l: List<Glyphs>) = l.filter { it.h >= SMALL }.let { k ->
            // 자모가 낮게 떨어져 있으면 높이만으로는 글자 크기를 모르니 폭도 본다. 한글은 폭과 높이가 비슷하다
            fun most(v: List<Float>) = v.sorted().let { if (it.size < 4) it.last() else it[(it.size - 1) * 4 / 5] }
            if (k.isEmpty()) null else most(k.map { it.h }).let { h -> maxOf(h, minOf(most(k.map { it.right - it.left }), h * 1.8f)) }
        }
        val once = grown(near, tall(near) ?: return all)
        return grown(once, tall(once)!!) + far
    }

    private fun grown(near: List<Glyphs>, tall: Float): List<Glyphs> {
        val left = near.toMutableList()
        while (true) {
            var best: Triple<Int, Int, Float>? = null
            for (i in left.indices) for (j in 0 until i) {
                val a = left[i]; val b = left[j]
                val dx = maxOf(a.left, b.left) - minOf(a.right, b.right); val dy = maxOf(a.top, b.top) - minOf(a.bottom, b.bottom)
                val h = maxOf(a.bottom, b.bottom) - minOf(a.top, b.top); val w = maxOf(a.right, b.right) - minOf(a.left, b.left)
                // 위아래로 놓인 자모: 폭이 겹치고 틈이 좁다. 다 자란 글자 둘은 윗줄과 아랫줄이다
                val stacked = -dx >= minOf(a.right - a.left, b.right - b.left) * .4f && dy < tall * .32f && h <= tall * 1.9f && minOf(a.h, b.h) < tall * .75f
                // 옆으로 놓인 자모: 높이가 겹치고 거의 붙어 있다
                val beside = -dy >= minOf(a.h, b.h) * .5f && dx < tall * .22f && w <= tall * 1.25f && h <= tall * 1.5f
                if ((stacked || beside) && (best == null || maxOf(dx, dy) < best.third)) best = Triple(i, j, maxOf(dx, dy))
            }
            val (i, j) = best ?: break
            val a = left[i]; val b = left[j]; left.removeAt(i)
            left[j] = Glyphs(a.ids + b.ids, minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
        }
        return left
    }

    private fun row(all: List<Glyphs>, last: InkBox, rules: List<Float>, before: Float?): WrittenRow? {
        val start = all.first { last.id in it.ids }
        val near = all.filter { it !== start && abs(it.y - start.y) < TALL && abs(it.x - start.x) < TALL * 4 && it.h >= SMALL }
        // 글자의 높이는 가까운 것들의 가운데 값이다. 마지막 획만으로는 점인지 글자인지 모른다
        val size = (near.sortedBy { abs(it.x - start.x) + abs(it.y - start.y) * 2 }.take(8).map { it.h } + listOf(start.h).filter { it >= SMALL }).median() ?: return null
        if (start.h > size * 2.6f || start.right - start.left > maxOf(size * 9, 60f) && start.h < size * .5f) return null
        val row = mutableListOf(start)
        for (way in listOf(-1, 1)) {
            var here = start
            while (true) {
                val next = all.filter { g -> g !in row && g.h <= size * 2.2f && (if (way < 0) here.left - g.right else g.left - here.right).let { it > -size * .6f && it < size * 3 } && (g.x - here.x) * way > 0 &&
                    abs(g.y - level(row, here, size)) < size * (if (g.h < size * .45f) .75f else .6f) }.minByOrNull { abs(it.x - here.x) } ?: break
                row += next; here = next
            }
        }
        val glyphs = row.sortedBy { it.x }.map { it.copy(flat = it.h < size * .5f) }
        val solid = glyphs.filter { !it.flat }
        if (solid.size < 2) return null
        val (slope, base) = fit(solid, size)!!
        val begun = before ?: solid.take(4).map { it.bottom }.median()!!
        val gap = rules.zipWithNext { a, b -> b - a }.median()
        // 글씨 바닥 바로 아래의 줄. 줄보다 조금 내려 써도 그 줄로 본다
        val rule = gap?.let { g -> rules.filter { it >= begun - g * .3f }.minOrNull()?.takeIf { it - begun < g * .75f && size < g * 1.3f } }
        val level = if (rule == null || before != null) begun else rule - (rule - begun).coerceIn(1f, gap!! * .3f)
        // 쓰는 중인 마지막 글자는 아직 다 자라지 않았다
        val floor = (solid.dropLast(1).takeIf { last.id in solid.last().ids } ?: solid).take(4).maxOf { it.bottom }
        return WrittenRow(glyphs, size, slope, base, level, rule, if (rule != null) gap!! else size * 1.9f, floor)
    }

    /** 글자 바닥이 지나는 곧은 선의 기울기와 높이. 튀는 글자에 끌려가지 않는다 */
    private fun fit(solid: List<Glyphs>, size: Float): Pair<Float, Float>? {
        val slope = if (solid.size < 3) 0f else solid.flatMapIndexed { i, a -> solid.drop(i + 1).filter { it.x - a.x > size * .5f }.map { (it.bottom - a.bottom) / (it.x - a.x) } }.median()?.coerceIn(-.15f, .15f) ?: 0f
        return solid.map { it.bottom - slope * it.x }.median()?.let { slope to it }
    }

    /** 옆으로 가며 견줄 높이. 기울여 쓴 줄도 따라간다 */
    private fun level(row: List<Glyphs>, here: Glyphs, size: Float) = row.filter { abs(it.x - here.x) < size * 4 && it.h >= size * .5f }.map { it.y }.ifEmpty { listOf(here.y) }.average().toFloat()

    /** 닿아 있는 획을 글자로 묶는다 */
    private fun join(boxes: List<InkBox>): List<Glyphs> {
        val of = IntArray(boxes.size) { it }
        fun root(i: Int): Int { var k = i; while (of[k] != k) { of[k] = of[of[k]]; k = of[k] }; return k }
        for (i in boxes.indices) for (j in 0 until i) { val a = boxes[i]; val b = boxes[j]
            if (a.left - b.right < JOIN && b.left - a.right < JOIN && a.top - b.bottom < JOIN && b.top - a.bottom < JOIN) of[root(i)] = root(j)
        }
        return boxes.indices.groupBy(::root).values.map { l -> val b = l.map { boxes[it] }; Glyphs(b.map { it.id }, b.minOf { it.left }, b.minOf { it.top }, b.maxOf { it.right }, b.maxOf { it.bottom }) }
    }

    /** 띄어 쓴 낱말 */
    fun words(row: WrittenRow) = words(row.glyphs, row.size)
    private fun words(glyphs: List<Glyphs>, size: Float): List<List<Glyphs>> = glyphs.fold(mutableListOf<MutableList<Glyphs>>()) { l, g -> l.apply { if (this.isEmpty() || g.left - last().maxOf { it.right } > size * .55f) add(mutableListOf(g)) else last() += g } }

    /**
     * 줄에 맞추는 데 필요한 만큼. 낱말 안의 높낮이는 그대로 두고 기울기와 낱말의 높이만 고친다.
     * [skip]에 든 획이 있는 글자는 두고, [even]이 0보다 크면 글자 크기를 그만큼 고르게 한다.
     */
    fun nudges(row: WrittenRow, skip: Set<String> = emptySet(), even: Float = 0f, align: Boolean = true): Map<String, Nudge> = buildMap {
        // 이미 맞춘 글자가 섞여 있으면 새로 쓴 것만으로 기울기를 잰다
        val fresh = row.glyphs.filter { g -> g.ids.none { it in skip } }.ifEmpty { return@buildMap }
        val (slope, base) = if (fresh.size == row.glyphs.size) row.slope to row.base else fit(fresh.filter { !it.flat }, row.size) ?: return@buildMap
        for (word in words(fresh, row.size)) {
            val off = word.filter { !it.flat }.map { it.bottom - base - slope * it.x }.median() ?: 0f
            for (g in word) {
                val dy = if (align) (row.level - base - slope * g.x - off).coerceIn(-row.size, row.size) else 0f
                val scale = if (even <= 0 || g.flat || g.h / row.size !in .5f..1.9f) 1f else Math.pow((row.size / g.h).toDouble(), even.toDouble()).toFloat().coerceIn(.85f, 1.18f)
                if (abs(dy) < .4f && abs(scale - 1) < .02f) continue
                for (id in g.ids) put(id, Nudge(dy, scale, g.x, g.bottom))
            }
        }
    }

    private fun List<Float>.median(): Float? = if (isEmpty()) null else sorted().let { (it[(size - 1) / 2] + it[size / 2]) / 2 }
}
