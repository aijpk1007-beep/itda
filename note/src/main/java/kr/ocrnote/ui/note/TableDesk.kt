package kr.ocrnote.ui.note

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.pdf.*
import java.util.UUID
import kotlin.math.roundToInt

/** 표와 그 안에 쓴 획. 획은 여느 획과 같이 저장하고, 어느 칸의 것인지만 [Stroke.cell]에 적는다 */
internal class CellInk(val cells: Map<String, List<Stroke>>, val whole: List<Stroke>) { val all get() = cells.values.flatten() + whole }

private fun Stroke.bounds() = inkBounds(points.samples, width / 2)
private fun PaperBox.touches(o: PaperBox) = x < o.x + o.w && x + w > o.x && y < o.y + o.h && y + h > o.y
/** 칸보다 훨씬 크게 그은 획은 한 칸의 것이 아니라 표 전체에 딸린 것으로 본다 */
private fun PaperBox.fits(cell: PaperBox) = w <= cell.w * 1.3f && h <= cell.h * 1.8f + 8

internal fun Sheet.inkIn(e: Element, g: Grid): CellInk {
    val cells = LinkedHashMap<String, MutableList<Stroke>>(); val whole = mutableListOf<Stroke>(); val sign = g.key + "/"
    for (s in strokes) {
        if (s.points.samples.isEmpty()) continue
        val b = s.bounds()
        val mine = s.cell?.takeIf { it.startsWith(sign) }?.substring(sign.length)?.let(g::find)?.takeIf { g.box(it.row, it.col).let { c -> b.touches(PaperBox(c.x + e.x, c.y + e.y, c.w, c.h)) } }
        val at = mine ?: g.cell(b.x + b.w / 2 - e.x, b.y + b.h / 2 - e.y) ?: continue
        if (mine != null || b.fits(g.box(at.row, at.col))) cells.getOrPut(g.name(at.row, at.col)) { mutableListOf() }.add(s) else whole.add(s)
    }
    return CellInk(cells, whole)
}

/** 표가 바뀐 만큼 칸의 획을 옮긴다. 없어진 칸의 획은 함께 없어진다 */
internal class Regrid(val before: Picked, val after: Picked, val carry: Map<String, Offset>)
internal fun Sheet.regrid(e: Element, next: Grid, x: Float = e.x, y: Float = e.y): Regrid {
    val g = e.table ?: return Regrid(Picked(), Picked(), emptyMap())
    val ink = inkIn(e, g); val carry = HashMap<String, Offset>(); val after = mutableListOf<Stroke>()
    fun put(s: Stroke, by: Offset, cell: String?) { carry[s.id] = by; after.add(if (by == Offset.Zero && s.cell == cell) s else s.copy(points = SelectionTransform(by.x, by.y).apply(s.points), cell = cell)) }
    for ((name, list) in ink.cells) {
        val a = g.find(name) ?: continue; val b = next.find(name) ?: continue
        val by = Offset(x + next.left(b.col) - e.x - g.left(a.col), y + next.top(b.row) - e.y - g.top(a.row))
        for (s in list) put(s, by, "${next.key}/$name")
    }
    for (s in ink.whole) put(s, Offset(x - e.x, y - e.y), s.cell)
    return Regrid(Picked(ink.all, listOf(e)), Picked(after, listOf(e.with(next, x, y))), carry)
}

/** 표를 [by]배로. 칸, 글, 안에 쓴 글씨가 함께 커지고 작아진다. 왼쪽 위는 그 자리다 */
internal fun Sheet.scaled(e: Element, by: Float): Pair<Picked, Picked> {
    val g = e.table ?: return Picked() to Picked(); val ink = inkIn(e, g).all; val t = SelectionTransform(e.x * (1 - by), e.y * (1 - by), by)
    return Picked(ink, listOf(e)) to Picked(ink.map { it.copy(points = t.apply(it.points), width = it.width * by) }, listOf(e.copy(textScale = e.textScale * by).with(g.scale(by))))
}

/** SIZE는 표 전체를 같은 비율로, WIDE와 TALL은 글 크기를 두고 너비나 높이만 바꾼다 */
internal enum class TableGrip { MOVE, SIZE, WIDE, TALL, ROWS, COLS, COL, ROW }

/** 표를 만들고 고치는 일. 화면은 손짓만 넘긴다 */
internal class TableDesk(internal val model: NotesModel) {
    data class Spot(val pageId: String, val id: String)
    class Draft(val pageId: String, val grid: Grid, val element: Element, val carry: Map<String, Offset>, /** 크기가 바뀐 글씨 */ val ink: List<Stroke> = emptyList())
    class Offer(val pageId: String, val found: DrawnTable, val ids: Set<String>)
    class Typing(val spot: Spot, val name: String, val start: Sheet, val from: Element)
    internal class Held(val sheet: Sheet, val e: Element, val g: Grid) { val page get() = sheet.page }

    var on by mutableStateOf<Spot?>(null); private set
    /** 고른 칸들. 없으면 표 전체다 */
    var area by mutableStateOf<Grid.Area?>(null)
    /** 줄로 골랐으면 참, 칸으로 골랐으면 거짓, 칸 몇 개면 null이다 */
    var line by mutableStateOf<Boolean?>(null); private set
    /** 펜으로 칸에 써서 고른 표다. 쓰는 동안에는 펜 줄을 그대로 둔다 */
    var inked by mutableStateOf(false); private set
    var draft by mutableStateOf<Draft?>(null); private set
    var offer by mutableStateOf<Offer?>(null)
    var typing by mutableStateOf<Typing?>(null); private set
    var said by mutableStateOf<String?>(null)
    /** 새로 놓은 표. 화면 밖이면 그 자리로 간다 */
    var bring by mutableStateOf<Flash?>(null)
    private var held: Pair<Held, CellNeed>? = null
    private class Last(val spot: Spot, val name: String, val at: Long)
    private var last: Last? = null
    private var later: Job? = null

    private val app get() = model.getApplication<android.app.Application>()
    fun find(spot: Spot? = on): Held? {
        val sheet = model.document?.sheets?.find { it.page.id == spot?.pageId } ?: return null
        val e = sheet.elements.find { it.id == spot?.id } ?: return null
        return Held(sheet, e, e.table ?: return null)
    }
    private fun unit(page: Page) = minOf(page.unit, 1.28f)
    private fun Held.room(x: Float = e.x) = page.width - x - EDGE * unit(page)
    private fun Held.tall(y: Float = e.y) = page.height - y - 8 * unit(page)
    fun type(e: Element) = CellType(app, e.textScale)
    private fun Held.need(): CellNeed {
        val ends = sheet.inkIn(e, g).cells.mapNotNull { (name, list) ->
            val at = g.find(name) ?: return@mapNotNull null
            val b = list.filter { it.tool != InkTool.HIGHLIGHTER && it.tool != InkTool.TAPE }.map { it.bounds() }.ifEmpty { return@mapNotNull null }
            name to (b.maxOf { it.x + it.w } - e.x - g.left(at.col) to b.maxOf { it.y + it.h } - e.y - g.top(at.row))
        }.toMap()
        val type = type(e)
        return CellNeed(e.textScale, ends, { t, w -> type.lines(t, w).size }, type::word)
    }
    private fun free(h: Held) = !model.busy && model.importing == null && (h.page.retryFrom == null || h.e.layerId == h.sheet.activeId)
    private fun commit(h: Held, next: Grid, x: Float = h.e.x, y: Float = h.e.y, record: Boolean = true, join: Boolean = false): Boolean {
        if (next.rows.size == h.g.rows.size && next.cols.size == h.g.cols.size && next.width != h.g.width || next.height != h.g.height && next.texts == h.g.texts && next.rows.size == h.g.rows.size) kept.edit().putFloat("w", next.width / next.cols.size / h.e.textScale).putFloat("h", next.height / next.rows.size / h.e.textScale).apply()
        if (!free(h) || next == h.g && x == h.e.x && y == h.e.y) return false
        val r = h.sheet.regrid(h.e, next, x, y)
        if (next.spans.size < h.g.spans.size && record) said = "합친 칸은 풀었어요"
        return model.swap(h.page.id, h.e.layerId, r.before, r.after, record, join)
    }
    private fun Held.grown(next: Grid, need: CellNeed) = next.grow(need, maxOf(g.height, tall())).also { if (it.height >= tall() - 1 && it.height > g.height) said = FULL }

    // ---- 고르기

    private fun Sheet.tableAt(at: InkPoint) = layers.asReversed().filter { it.visible }.firstNotNullOfOrNull { l -> elements.filter { it.layerId == l.id && it.type == BlockType.TABLE && it.box.containsPoint(at) && it.table != null }.maxByOrNull { it.z } }
    fun holds(pageId: String, at: InkPoint) = on?.pageId == pageId && find()?.e?.box?.containsPoint(at) == true
    /** 손가락으로 톡 눌렀다. 고르지 않은 표는 고르고, 고른 표는 그 칸에 글을 친다 */
    fun tap(pageId: String, at: InkPoint, write: Boolean = false): Boolean {
        val sheet = model.document?.sheets?.find { it.page.id == pageId } ?: return false
        val e = sheet.tableAt(at)
        if (e == null) { val was = on != null; clear(); return was && !write }
        val spot = Spot(pageId, e.id); val again = on == spot && !inked
        choose(spot)
        val g = e.table ?: return true; val c = g.cell(at.x - e.x, at.y - e.y) ?: return true; val one = g.area(c.row, c.col)
        if (write || again && area == one && line == null) type(g.name(c.row, c.col)) else { area = one; line = null }
        return true
    }
    fun choose(spot: Spot) { stopTyping(); inked = false; if (on != spot) { on = spot; area = null; line = null } }
    /** 지금 표에서 고른 자리. 되돌려서 없어진 줄이나 칸은 고른 것이 아니다 */
    fun picked(g: Grid) = area?.takeIf { it.r1 < g.rows.size && it.c1 < g.cols.size }?.let(g::spread)
    fun pick(row: Boolean, at: Int, to: Int = at, toggle: Boolean = true) {
        stopTyping(); inked = false; val g = find()?.g ?: return; val a = minOf(at, to); val b = maxOf(at, to)
        val next = if (row) Grid.Area(a, 0, b, g.cols.lastIndex) else Grid.Area(0, a, g.rows.lastIndex, b)
        if (toggle && area == next && line == row) { area = null; line = null } else { area = next; line = row }
    }
    /** 고른 표의 칸들을 손가락으로 훑는다 */
    fun sweep(from: InkPoint, to: InkPoint) {
        val h = find() ?: return; val g = h.g; inked = false
        fun at(p: InkPoint) = g.cell((p.x - h.e.x).coerceIn(0f, g.width - .1f), (p.y - h.e.y).coerceIn(0f, g.height - .1f))
        val a = at(from) ?: return; val b = at(to) ?: return
        area = g.spread(g.area(a.row, a.col) + g.area(b.row, b.col)); line = null
    }
    fun clear() { stopTyping(); drop(false); on = null; area = null; line = null; inked = false }

    // ---- 끌기

    fun drag(grip: TableGrip, i: Int, dx: Float, dy: Float) {
        val (h, need) = held ?: run { stopTyping(); val h = find() ?: return; if (!free(h)) return; (h to h.need()).also { held = it } }
        val u = unit(h.page); val g = h.g; var x = h.e.x; var y = h.e.y
        val next = when (grip) {
            TableGrip.MOVE -> { x = (x + dx).coerceIn(EDGE * u, maxOf(EDGE * u, h.page.width - g.width - EDGE * u)); y = (y + dy).coerceIn(EDGE * u, maxOf(EDGE * u, h.page.height - g.height - 8 * u)); g }
            TableGrip.SIZE -> {
                // 모서리는 대각선으로 재서 글과 글씨까지 함께 바꾼다
                val least = maxOf(.4f * u / h.e.textScale, 10f / g.cols.minOf { it.size }.coerceAtLeast(10f)).coerceAtMost(1f); val most = maxOf(1f, minOf(h.room() / g.width, h.tall() / g.height))
                val by = (1 + (dx * g.width + dy * g.height) / (g.width * g.width + g.height * g.height)).coerceIn(least, most)
                val (_, after) = h.sheet.scaled(h.e, by); val e = after.elements.single(); draft = Draft(h.page.id, e.table!!, e, emptyMap(), after.strokes); return
            }
            TableGrip.WIDE -> g.sized(g.width + dx, g.height, h.room(), h.tall(), need)
            TableGrip.TALL -> g.sized(g.width, g.height + dy, h.room(), h.tall(), need)
            TableGrip.ROWS -> g.rowsTo(g.rows.size + (dy / maxOf(26 * u, g.rows.last().size)).roundToInt(), h.tall(), need)
            TableGrip.COLS -> { val each = g.width / g.cols.size; val full = h.room() - g.width < each; val n = g.cols.size + (dx / if (full && dx > 0) 14 * u else each).roundToInt()
                g.colsTo(n, h.room(), need).also { if (it.cols.size < n) said = FULL } }
            TableGrip.COL -> g.edge(i, dx, h.room(), need)
            TableGrip.ROW -> g.floor(i, dy, h.tall(), need)
        }
        val r = h.sheet.regrid(h.e, next, x, y)
        draft = Draft(h.page.id, next, r.after.elements.single(), r.carry)
    }
    fun drop(keep: Boolean) {
        val d = draft; val h = held?.first; draft = null; held = null
        if (keep && d != null && h != null && d.element.textScale != h.e.textScale) { if (free(h)) { val (a, b) = h.sheet.scaled(h.e, d.element.textScale / h.e.textScale); model.swap(h.page.id, h.e.layerId, a, b, true, false) } }
        else if (keep && d != null && h != null) commit(h, d.grid, d.element.x, d.element.y)
    }

    // ---- 줄과 칸

    fun addRow() { stopTyping(); val h = find() ?: return; val n = h.g.rowsTo(h.g.rows.size + 1, h.tall(), h.need()); if (n.rows.size == h.g.rows.size) said = FULL else commit(h, n) }
    fun addCol() { stopTyping(); val h = find() ?: return; val need = h.need(); val n = h.g.addCol(h.g.cols.size, h.room(), need); if (n == null) said = FULL else commit(h, h.grown(n, need)) }
    private fun Grid.Area.range(row: Boolean) = if (row) r0..r1 else c0..c1
    /** 고른 줄 하나나 칸 하나를 옆으로 옮긴다 */
    fun shift(by: Int) { stopTyping(); val row = line ?: return; val h = find() ?: return; val p = picked(h.g)?.range(row) ?: return; val to = p.first + by
        if (p.first == p.last && to in (if (row) h.g.rows else h.g.cols).indices && commit(h, h.g.swap(row, p.first, to))) pick(row, to, toggle = false) }
    /** 고른 자리 다음에, 고른 것이 없으면 끝에 넣는다 */
    fun insert(row: Boolean) {
        stopTyping(); val h = find() ?: return; val need = h.need(); val u = unit(h.page); val at = (picked(h.g)?.range(row)?.last ?: (if (row) h.g.rows else h.g.cols).lastIndex) + 1
        val n = if (row) h.g.addRow(at, ROW * u).takeIf { it.height <= h.tall() } else h.g.addCol(at, h.room(), need)?.let { h.grown(it, need) }
        if (n == null) said = FULL else if (commit(h, n)) pick(row, at, toggle = false)
    }
    fun canRemove(g: Grid, row: Boolean) = picked(g)?.range(row)?.let { it.last - it.first + 1 < (if (row) g.rows else g.cols).size } == true
    fun remove(row: Boolean) { stopTyping(); val h = find() ?: return; if (canRemove(h.g, row) && commit(h, h.g.drop(row, picked(h.g)!!.range(row)))) { area = null; line = null } }
    private fun Grid.all() = Grid.Area(0, 0, rows.lastIndex, cols.lastIndex)
    /** 고른 칸들의 모양을 바꾼다. 고른 것이 없으면 표 전체다 */
    fun style(change: (CellStyle) -> CellStyle) { stopTyping(); val h = find() ?: return; commit(h, h.g.style(picked(h.g) ?: h.g.all(), change)) }
    fun merge() { stopTyping(); val h = find() ?: return; val a = picked(h.g) ?: return; val need = h.need(); if (commit(h, h.grown(h.g.merge(a), need))) { area = a; line = null } }
    fun split() { stopTyping(); val h = find() ?: return; val a = picked(h.g) ?: h.g.all(); val r = h.sheet.regrid(h.e, h.g.split(a)); model.swap(h.page.id, h.e.layerId, r.before, r.after, true, false) }
    /** 둘 이상 고르면 고른 것끼리, 아니면 표 전체를 고르게 한다 */
    fun even(row: Boolean) { stopTyping(); val h = find() ?: return; val a = picked(h.g)?.range(row)?.takeIf { it.last > it.first } ?: h.g.all().range(row); commit(h, h.g.even(row, a, h.room(), h.tall(), h.need())) }
    /** 준비한 모양. 칸마다 고른 색은 걷고 굵기와 정렬은 남긴다 */
    fun dress(look: GridLook) { stopTyping(); val h = find() ?: return; commit(h, h.g.style(h.g.all()) { it.copy(fill = -1) }.copy(look = look)) }
    fun look(change: (GridLook) -> GridLook) { val h = find() ?: return; commit(h, h.g.copy(look = change(h.g.look))) }
    fun delete() {
        stopTyping(); val h = find() ?: return; if (!free(h)) return
        if (model.swap(h.page.id, h.e.layerId, Picked(h.sheet.inkIn(h.e, h.g).all, listOf(h.e)), Picked())) { clear(); said = "표를 지웠어요" }
    }

    // ---- 칸의 글

    private fun type(name: String) { stopTyping(); val s = on ?: return; val h = find() ?: return; if (!free(h)) return; h.g.find(name)?.let { area = h.g.area(it.row, it.col); line = null }; typing = Typing(s, name, h.sheet, h.e) }
    fun typed(value: String) {
        val t = typing ?: return; val h = find(t.spot) ?: return; val at = h.g.find(t.name) ?: return
        commit(h, h.grown(h.g.write(at.row, at.col, value), h.need()), record = false)
    }
    /** 치기를 끝낸다. 치는 동안 바뀐 것은 되돌리기 한 번이다 */
    fun stopTyping() {
        val t = typing ?: return; typing = null
        find(t.spot)?.let { h -> h.g.find(t.name)?.let { at -> val v = h.g.text(at.row, at.col); if (v != v.trim()) commit(h, h.g.write(at.row, at.col, v.trim()), record = false) } }
        val h = find(t.spot) ?: return; if (h.e == t.from) return
        val ids = t.start.inkIn(t.from, t.from.table ?: return).all.mapTo(HashSet()) { it.id }
        model.note(h.page.id, h.e.layerId, Picked(t.start.strokes.filter { it.id in ids }, listOf(t.from)), Picked(h.sheet.strokes.filter { it.id in ids }, listOf(h.e)))
    }

    // ---- 쓰기

    /** 펜이나 손가락이 쪽에 닿았다 */
    fun touched() { stopTyping(); later?.cancel() }
    /** 막 쓴 획에 칸을 적는다. 이어 쓰던 칸에서 조금 벗어난 획은 그 칸의 것으로 본다 */
    fun place(sheet: Sheet, added: List<Stroke>): List<Stroke> {
        val shown = sheet.layers.filter { it.visible }.mapTo(HashSet()) { it.id }
        val tables = sheet.elements.filter { it.type == BlockType.TABLE && it.layerId in shown }.mapNotNull { e -> e.table?.let { e to it } }
        if (tables.isEmpty()) return added
        val l = last?.takeIf { SystemClock.uptimeMillis() - it.at < 900 && it.spot.pageId == sheet.page.id }
        return added.map { s ->
            val b = s.bounds(); val x = b.x + b.w / 2; val y = b.y + b.h / 2
            if (l != null) tables.find { it.first.id == l.spot.id }?.let { (e, g) -> g.find(l.name)?.let { at -> val c = g.box(at.row, at.col); val u = e.textScale
                if (x - e.x > c.x && x - e.x < c.x + c.w && y - e.y > c.y - 6 * u && y - e.y < c.y + c.h + 16 * u) return@map s.copy(cell = "${g.key}/${l.name}") } }
            tables.asReversed().firstNotNullOfOrNull { (e, g) -> g.cell(x - e.x, y - e.y)?.takeIf { b.fits(g.box(it.row, it.col)) }?.let { s.copy(cell = "${g.key}/${g.name(it.row, it.col)}") } } ?: s
        }
    }
    /** 저장한 획을 보고 표를 고르거나, 줄이 표처럼 이어지면 바꾸기 단추를 띄운다 */
    fun wrote(pageId: String, added: List<Stroke>) {
        val sheet = model.document?.sheets?.find { it.page.id == pageId } ?: return
        val mark = added.lastOrNull() ?: return; val cell = mark.cell
        val e = if (cell == null) null else sheet.elements.find { it.table?.key == cell.substringBefore('/') }
        if (e != null) {
            val spot = Spot(pageId, e.id); last = Last(spot, cell!!.substringAfter('/'), SystemClock.uptimeMillis()); offer = null
            if (on != spot) { on = spot; area = null; line = null; inked = true }
            later?.cancel(); later = model.scope.launch { delay(700); find(spot)?.let { h -> commit(h, h.grown(h.g, h.need()), join = true) } }
            return
        }
        last = null; if (on != null) clear()
        if (mark.tool != InkTool.PEN && mark.tool != InkTool.SHAPE) return
        fun Stroke.path() = if (points.closedShape && tool == InkTool.SHAPE) points.samples + points.samples.first() else points.samples
        val u = sheet.page.unit; if (!ruled(mark.path(), u)) return
        val inside = sheet.elements.filter { it.type == BlockType.TABLE }.flatMap { t -> t.table?.let { sheet.inkIn(t, it).all }.orEmpty() }.mapTo(HashSet()) { it.id }
        val loose = sheet.strokes.filter { it.layerId == mark.layerId && it.id != mark.id && it.id !in inside && (it.tool == InkTool.PEN || it.tool == InkTool.SHAPE) && it.points.samples.isNotEmpty() }.takeLast(200) + mark
        offer = findTable(loose.map { it.path() }, u)?.let { f -> Offer(pageId, f, f.used.mapTo(HashSet()) { loose[it].id }) }
    }
    /** 그린 줄을 표로 바꾼다. 안에 쓴 글씨는 제 칸에 들어간다 */
    fun convert(): Boolean {
        val o = offer ?: return false; offer = null
        val sheet = model.document?.sheets?.find { it.page.id == o.pageId } ?: return false
        val used = sheet.strokes.filter { it.id in o.ids }; if (used.size != o.ids.size || !model.writable(sheet)) return false
        val u = unit(sheet.page); val f = o.found; var n = 0
        val g = Grid(UUID.randomUUID().toString().take(8), f.rows.map { Track(++n, it) }.also { n = 0 }, f.cols.map { Track(++n, it) }, look = GridLook(head = false))
        val drawn = Element(layerId = sheet.activeId, z = 0, type = BlockType.TABLE, x = f.x, y = f.y, w = g.width, h = g.height, textScale = u, grid = g.encode())
        val rest = sheet.copy(strokes = sheet.strokes.filter { it.id !in o.ids && it.layerId == sheet.activeId }); val inside = rest.inkIn(drawn, g).cells.values.flatten()
        val held = Held(rest.copy(strokes = inside), drawn, g)
        val x = maxOf(EDGE * u, f.x); val y = maxOf(EDGE * u, f.y); val room = held.room(x)
        val fit = if (g.width > room) g.copy(cols = g.cols.map { it.copy(size = it.size * room / g.width) }) else g
        val r = held.sheet.regrid(drawn, fit.grow(held.need(), maxOf(fit.height, held.tall(y))), x, y)
        val table = r.after.elements.single().copy(z = (used + inside).minOf { it.z })
        if (!model.swap(sheet.page.id, sheet.activeId, Picked(used + inside), Picked(r.after.strokes, listOf(table)))) return false
        choose(Spot(sheet.page.id, table.id)); said = "표로 바꿨어요. 되돌리면 그린 선이 돌아와요"
        return true
    }

    // ---- 새 표

    /** 처음 놓는 표의 한 칸. 마지막에 쓴 크기를 기억한다 */
    private val kept by lazy { app.getSharedPreferences("table", android.content.Context.MODE_PRIVATE) }
    /** 지금 쪽에 표를 놓는다. 공책에서는 쓴 것 아래에, 자리가 없거나 PDF면 보던 곳에 놓는다 */
    fun add(rows: Int, cols: Int, middle: Float?) { val page = model.document?.sheets?.getOrNull(model.current)?.page ?: return; val u = unit(page)
        val all = page.width / u - 2 * EDGE
        // 처음에는 쪽 너비의 절반쯤이다. 그다음부터는 지난번 칸 크기로 놓는다
        val w = kept.getFloat("w", 0f).takeIf { it > 0 } ?: (all * .55f / cols).coerceIn(40f, 90f)
        put(Grid.of("", rows, cols, minOf(w, all / cols), kept.getFloat("h", 0f).takeIf { it > 0 } ?: 30f), middle) }
    fun add(form: TableForm, middle: Float?) { Grid.decode(form.grid)?.let { put(it, middle) } }
    private fun put(small: Grid, middle: Float?) {
        val sheet = model.document?.sheets?.getOrNull(model.current) ?: return; val page = sheet.page
        if (!model.writable(sheet) || page.retryFrom != null) return
        val u = unit(page); var g = small.scale(u).copy(key = UUID.randomUUID().toString().take(8)); val x = EDGE * u; val room = page.width - 2 * EDGE * u
        if (g.width > room) g = g.copy(cols = g.cols.map { it.copy(size = it.size * room / g.width) })
        val most = page.height - (EDGE + 8) * u; if (g.height > most) { said = FULL; return }
        val shown = sheet.layers.filter { it.visible }.mapTo(HashSet()) { it.id }
        val under = maxOf(sheet.elements.filter { it.layerId in shown && (it.type != BlockType.TEXT || it.text.isNotEmpty()) }.maxOfOrNull { it.frame.y + it.frame.h + if (it.type == BlockType.TABLE) 60 * u else 28 * u } ?: 0f,
            sheet.strokes.filter { it.layerId in shown && it.points.samples.isNotEmpty() }.maxOfOrNull { it.bounds().let { b -> b.y + b.h } + 40 * u } ?: 0f, 44 * u)
        val low = page.height - g.height - 8 * u
        val y = (if (page.pdfId == null && under <= low) under else (middle ?: (page.height * .4f)) - g.height / 2).coerceIn(EDGE * u, maxOf(EDGE * u, low))
        val e = Element(layerId = sheet.activeId, z = sheet.nextZ(), type = BlockType.TABLE, x = x, y = y, w = g.width, h = g.height, textScale = u).with(g)
        val h = Held(sheet, e, g); val full = e.with(g.grow(h.need(), h.tall()))
        if (!model.swap(page.id, sheet.activeId, Picked(), Picked(elements = listOf(full)))) return
        model.clearSelection(); choose(Spot(page.id, full.id)); offer = null
        bring = Flash(page.id, full.x, full.y, full.w, full.h)
    }
    val forms get() = model.tableForms
    /** 지금 표를 내용을 비워서 내 표에 넣는다. 크기는 쪽과 상관없게 줄여 둔다 */
    fun save(name: String, firstRow: Boolean, firstCol: Boolean) { stopTyping(); val h = find() ?: return
        model.keepForm(TableForm(name = name, grid = h.g.blank(firstRow, firstCol).scale(1 / h.e.textScale).copy(key = "").encode())); said = "'$name'을 내 표에 넣었어요" }

    companion object { const val EDGE = 30f; const val ROW = 36f; const val FULL = "쪽이 꽉 차서 칸을 더 못 넣어요" }
}
