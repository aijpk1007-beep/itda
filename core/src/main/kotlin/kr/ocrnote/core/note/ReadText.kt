package kr.ocrnote.core.note

/** 글자의 자리. 몇째 줄 몇째 글자인지 */
data class Spot(val row: Int, val cell: Int) : Comparable<Spot> {
    override fun compareTo(other: Spot) = compareValuesBy(this, other, Spot::row, Spot::cell)
}
/** 고른 글. 줄마다 네모 하나 */
data class TextPick(val boxes: List<PaperBox>, val text: String)

/** 교재 한 쪽의 글자. 줄은 읽는 차례대로, 글자는 왼쪽부터. [side]는 그 줄이 든 단이고 단이 아니면 -1이다 */
class ReadText private constructor(val rows: List<List<PdfBox>>, private val side: List<Int>) {
    constructor(rows: List<List<PdfBox>>) : this(rows.map { row -> row.sortedBy { it.left } }.filter { row -> row.any { it.text.isNotBlank() } }, emptyList())

    /** 두 단으로 짜인 쪽이면 줄을 단마다 나누고 왼쪽 단, 오른쪽 단 차례로 놓는다 */
    fun byColumns(width: Float, height: Float): ReadText {
        val parts = readingParts(pieces(), width, height)
        if (parts.size < 2) return this
        fun far(p: PaperBox, x: Float, y: Float) = maxOf(p.y - y, 0f, y - p.y - p.h) * 4 + maxOf(p.x - x, 0f, x - p.x - p.w)
        val cut = rows.flatMapIndexed { r, row -> val y = bounds[r].let { (it.top + it.bottom) / 2 }
            row.groupBy { c -> parts.indices.minBy { far(parts[it], (c.left + c.right) / 2, y) } }.map { (part, cells) -> part to cells } }
            .filter { (_, cells) -> cells.any { it.text.isNotBlank() } }.sortedBy { it.first }
        return ReadText(cut.map { it.second }, cut.map { (part, _) -> if (parts[part].w < width) part else -1 })
    }
    val empty get() = rows.isEmpty()
    private val bounds = this.rows.map { row -> val ink = row.filter { it.text.isNotBlank() }; PdfBox("", ink.first().left, ink.minOf { it.top }, ink.last().right, ink.maxOf { it.bottom }) }
    /** 빈칸 글자가 없는 PDF도 있어 벌어진 틈을 낱말 사이로 본다 */
    private fun gap(row: List<PdfBox>, i: Int) = i > 0 && row[i].left - row[i - 1].right > (row[i].bottom - row[i].top) * .22f
    private fun blank(row: List<PdfBox>, i: Int) = row[i].text.isBlank()

    fun on(p: Point, slack: Float = 3f) = bounds.any { p.x in it.left - slack..it.right + slack && p.y in it.top - slack..it.bottom + slack }

    /** 글줄 첫머리의 앞이나 줄 사이처럼 글에 바짝 붙은 자리 */
    fun beside(p: Point) = bounds.any { val h = it.bottom - it.top; p.x in it.left - h * 1.5f..it.right + h * .5f && p.y in it.top - h * .6f..it.bottom + h * .6f }

    /** 가장 가까운 글자. 줄을 먼저 맞춘다. [from]을 주면 그 글자가 든 단에서만 찾는다 */
    fun near(p: Point, from: Spot? = null): Spot? {
        val only = from?.let { side.getOrNull(it.row) }?.takeIf { it >= 0 }
        val row = bounds.indices.filter { only == null || side[it] == only }.minByOrNull { i -> val b = bounds[i]; maxOf(b.top - p.y, 0f, p.y - b.bottom) * 4 + maxOf(b.left - p.x, 0f, p.x - b.right) } ?: return null
        val cells = rows[row]
        return Spot(row, cells.indexOfFirst { p.x < it.right }.let { if (it < 0) cells.lastIndex else it })
    }

    /** 옆 단의 글이 한 줄로 묶여 있어도 크게 벌어진 곳에서 나눈 줄들 */
    fun pieces(): List<PaperBox> = rows.indices.flatMap { r ->
        val row = rows[r]; val out = ArrayList<PaperBox>(); var from = -1; var to = -1
        for (i in row.indices) if (row[i].text.isNotBlank()) {
            if (from >= 0 && row[i].left - row[to].right > (row[i].bottom - row[i].top) * 1.1f) { out += line(r, from, to); from = i } else if (from < 0) from = i
            to = i
        }
        if (from >= 0) out += line(r, from, to)
        out
    }

    /** 네모 안에 가운데가 든 글자들 */
    fun inside(b: PaperBox, /** 올가미로 둘렀으면 그 안만 */ loop: Lasso? = null): String = rows.indices.mapNotNull { r ->
        val on = rows[r].indices.filter { i -> val c = rows[r][i]; (c.left + c.right) / 2 in b.x..b.x + b.w && (c.top + c.bottom) / 2 in b.y..b.y + b.h && loop?.contains((c.left + c.right) / 2, (c.top + c.bottom) / 2) != false }
        if (on.isEmpty()) null else text(r, on.first(), on.last()).ifEmpty { null }
    }.joinToString(" ")

    private fun line(row: Int, from: Int, to: Int): PaperBox {
        val part = rows[row].subList(from, to + 1).let { l -> l.filter { it.text.isNotBlank() }.ifEmpty { l } }
        val b = bounds[row]
        return PaperBox(part.first().left, b.top, part.last().right - part.first().left, b.bottom - b.top)
    }
    private fun text(row: Int, from: Int, to: Int) = buildString {
        for (i in from..to) { if (i > from && gap(rows[row], i) && !blank(rows[row], i) && !blank(rows[row], i - 1)) append(' '); append(rows[row][i].text) }
    }.trim()

    /** 두 자리 사이를 낱말 단위로 넓혀 고른다 */
    fun pick(a: Spot, b: Spot): TextPick = words(a, b).let { letters(it.first, it.second) }

    /** 낱말의 첫 글자와 끝 글자까지 넓힌 두 자리 */
    fun words(a: Spot, b: Spot = a): Pair<Spot, Spot> {
        val (start, end) = if (a <= b) a to b else b to a
        var s = start.cell; var e = end.cell
        val first = rows[start.row]; val last = rows[end.row]
        while (s > 0 && !blank(first, s) && !blank(first, s - 1) && !gap(first, s)) s--
        while (e < last.lastIndex && !blank(last, e) && !blank(last, e + 1) && !gap(last, e + 1)) e++
        return Spot(start.row, s) to Spot(end.row, e)
    }

    /** 이 줄이 앞줄에서 이어지는 문단인가. 벌어졌거나, 들여 썼거나, 앞줄이 일찍 끝났으면 새 문단이다 */
    private fun follows(r: Int): Boolean {
        if (r < 1 || side.getOrNull(r) != side.getOrNull(r - 1)) return false
        val a = bounds[r - 1]; val b = bounds[r]; val h = minOf(a.bottom - a.top, b.bottom - b.top); val tall = maxOf(a.bottom - a.top, b.bottom - b.top)
        val gap = b.top - a.bottom
        return gap > -h * .5f && gap < h * 1.1f && tall < h * 1.3f && kotlin.math.abs(b.left - a.left) < h * 1.2f && a.right > b.right - h * 3
    }
    fun paragraph(a: Spot, b: Spot = a): Pair<Spot, Spot> {
        var f = minOf(a, b).row; var l = maxOf(a, b).row
        while (follows(f)) f--
        while (l < rows.lastIndex && follows(l + 1)) l++
        return Spot(f, 0) to Spot(l, rows[l].lastIndex)
    }
    /** 마침표나 물음표로 끝나는 만큼. 문단을 넘지 않는다. 소수점과 번호의 점은 끝이 아니다 */
    fun sentence(a: Spot, b: Spot = a): Pair<Spot, Spot> {
        val from = minOf(a, b); val to = maxOf(a, b); val (start, end) = paragraph(from, to)
        val all = (start.row..end.row).flatMap { r -> rows[r].indices.map { Spot(r, it) } }
        fun stop(i: Int): Boolean {
            val s = all[i]; val row = rows[s.row]; val t = row[s.cell].text.trim()
            if (t.isEmpty() || t.last() !in ".?!。") return false
            if (s.cell < row.lastIndex && !blank(row, s.cell + 1) && !gap(row, s.cell + 1)) return false
            // "1." 처럼 앞이 번호뿐이면 문장이 끝난 것이 아니다
            var k = s.cell - 1; while (k >= 0 && !blank(row, k) && !gap(row, k + 1)) k--
            val head = (k + 1 until s.cell).joinToString("") { row[it].text } + t.dropLast(1)
            return head.isEmpty() || !head.all { it.isDigit() }
        }
        var i = all.indexOf(from); var j = all.indexOf(to)
        while (i > 0 && !stop(i - 1)) i--
        while (i < j && blank(rows[all[i].row], all[i].cell)) i++
        while (j < all.lastIndex && !stop(j)) j++
        return all[i] to all[j]
    }
    /** 이미 칠한 자리에서 첫 글자와 끝 글자를 다시 찾는다. 글이 아닌 곳이면 없다 */
    fun ends(boxes: List<PaperBox>): Pair<Spot, Spot>? {
        val f = boxes.firstOrNull() ?: return null; val l = boxes.last(); val nudge = f.h * .1f
        val a = Point(f.x + nudge, f.y + f.h / 2); val b = Point(l.x + l.w - nudge, l.y + l.h / 2)
        if (!on(a) || !on(b)) return null
        return near(a)?.let { s -> near(b)?.let { e -> if (s <= e) s to e else null } }
    }

    /** 두 자리 사이를 글자 그대로 고른다 */
    fun letters(a: Spot, b: Spot): TextPick {
        val (start, end) = if (a <= b) a to b else b to a
        val s = start.cell; val e = end.cell
        val parts = (start.row..end.row).map { r -> Triple(r, if (r == start.row) s else 0, if (r == end.row) e else rows[r].lastIndex) }
        return TextPick(parts.map { (r, f, t) -> line(r, f, t) }, parts.map { (r, f, t) -> text(r, f, t) }.filter { it.isNotEmpty() }.joinToString(" "))
    }

    /** 찾는 말이 있는 줄과 자리. 띄어쓰기와 대소문자는 가리지 않는다 */
    fun find(query: String): List<TextPick> {
        val want = query.filterNot { it.isWhitespace() }.lowercase()
        if (want.isEmpty()) return emptyList()
        return rows.indices.flatMap { r ->
            val chars = StringBuilder(); val at = ArrayList<Int>()
            rows[r].forEachIndexed { i, c -> for (ch in c.text.lowercase()) if (!ch.isWhitespace()) { chars.append(ch); at += i } }
            val found = ArrayList<TextPick>(); var i = chars.indexOf(want)
            while (i >= 0) { found += TextPick(listOf(line(r, at[i], at[i + want.length - 1])), text(r, 0, rows[r].lastIndex)); i = chars.indexOf(want, i + want.length) }
            found
        }
    }
}

/** 여러 네모를 감싸는 네모 */
fun List<PaperBox>.around(pad: Float = 0f): PaperBox {
    if (isEmpty()) return PaperBox(0f, 0f, 0f, 0f)
    val l = minOf { it.x } - pad; val t = minOf { it.y } - pad
    return PaperBox(l, t, maxOf { it.x + it.w } + pad - l, maxOf { it.y + it.h } + pad - t)
}

/** 표시의 자리를 글로 저장한다. 네모마다 "x,y,w,h"이고 ;로 잇는다 */
fun List<PaperBox>.encodeArea() = joinToString(";") { b -> listOf(b.x, b.y, b.w, b.h).joinToString(",") { ((it * 100).toInt() / 100f).toString() } }
/** 올가미로 두른 자리. 둘레 네모 뒤에 ~로 시작하는 둘레를 붙인다. [decodeArea]는 네모만 읽는다 */
fun encodeCut(box: PaperBox, loop: List<InkPoint> = emptyList()): String = listOf(box).encodeArea() + if (loop.size < 3) "" else loop.thinned().joinToString(" ", ";~") { "${(it.x * 10).toInt() / 10f} ${(it.y * 10).toInt() / 10f}" }
fun decodeLoop(value: String): List<InkPoint> = value.substringAfter(";~", "").split(' ').mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }.chunked(2).mapNotNull { if (it.size == 2) InkPoint(it[0], it[1]) else null }.takeIf { it.size > 2 }.orEmpty()
/** 모양은 그대로 두고 점을 줄인다 */
fun List<InkPoint>.thinned(most: Int = 120): List<InkPoint> {
    val step = zipWithNext { a, b -> kotlin.math.hypot(b.x - a.x, b.y - a.y) }.sum() / most; val out = ArrayList<InkPoint>()
    for (p in this) if (out.isEmpty() || out.last().let { kotlin.math.hypot(p.x - it.x, p.y - it.y) } >= step && out.last().let { it.x != p.x || it.y != p.y }) out += p
    return if (out.size < 3) this else out
}
fun decodeArea(value: String): List<PaperBox> = value.split(';').mapNotNull { one ->
    one.split(',').mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 4 && it.all(Float::isFinite) }?.let { PaperBox(it[0], it[1], it[2], it[3]) }
}
