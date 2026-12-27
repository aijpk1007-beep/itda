package kr.ocrnote.ui.note

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.core.note.Nib
import kr.ocrnote.core.note.PageScale
import kr.ocrnote.core.note.contours
import kr.ocrnote.core.note.decodeInk
import kr.ocrnote.core.note.encodeInk
import kr.ocrnote.core.note.inkBounds
import kr.ocrnote.core.note.panelPosition
import kr.ocrnote.data.Document
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Note
import kr.ocrnote.data.Page
import kr.ocrnote.data.Paper
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Stroke
import kr.ocrnote.ui.softCard

/**
 * 이음판에서 쓰는 노트의 펜. 노트의 필기 엔진을 그대로 써서 펜, 스마트선, 올가미, 레이저, 지우개가 노트와 똑같다.
 * 판에는 끝이 없어서 아주 넓은 쪽 하나로 보고, 획은 노트가 아니라 이음에 저장한다.
 */
class BoardPen internal constructor(internal val model: NotesModel) {
    /**
     * 획 하나. ([x], [y])는 첫 점의 자리이고 [data]는 첫 점을 (0, 0)으로 본 획이다. 옮겨도 [data]는 그대로다.
     * [box]는 굵기까지 담는 자리(왼쪽, 위, 오른쪽, 아래), [path]는 작은 그림에 쓸 간단한 줄이다.
     */
    class Line(val id: String, val x: Float, val y: Float, val data: String, val box: FloatArray, val path: List<Float>, val color: Int)

    /** 판에서 사라진 획과 새로 생기거나 바뀐 획. 바뀐 획은 번호가 같다 */
    var wrote: (gone: Set<String>, added: List<Line>) -> Unit = { _, _ -> }
    var replay: (undo: Boolean) -> Unit = {}
    var can: (undo: Boolean) -> Boolean = { false }
    /** 지우개가 지나간 자리. 이은 선과 묶음을 지우는 데 쓴다 */
    var rubbed: (x: Float, y: Float) -> Unit = { _, _ -> }
    /** 에어 커맨드에서 펜을 골랐다 */
    var chosen: () -> Unit = {}
    /** 손을 골라서 펜이 쓰지 않는다 */
    var idle by mutableStateOf(true)
    /** 손으로 옮기는 중인 획과 옮긴 거리(판의 치수) */
    internal var carried by mutableStateOf(emptyMap<String, Offset>())
    fun carry(ids: Collection<String>, x: Float, y: Float) { carried = if (ids.isEmpty()) emptyMap() else Offset(x, y).let { o -> ids.associateWith { o } } }
    /** 올가미로 고른 획이 있다 */
    val picking get() = model.picked != null
    val erasing get() = model.ink.erasing
    internal fun rub(p: InkPoint) = rubbed(p.x - FAR, p.y - FAR)

    private val page = Page(noteId = "board", position = 0, paper = Paper.BLANK, width = FAR * 2, height = FAR * 2)
    private var blank = Sheet(page)
    private class Kept(val line: Line, val stroke: Stroke)
    private var kept = HashMap<String, Kept>()
    private var shown: List<Line>? = null
    init { model.board = this; model.document = Document(Note(id = "board"), listOf(blank)) }

    /** 판의 획을 보인다. 그대로인 획은 다시 만들지 않는다 */
    fun show(lines: List<Line>) {
        if (lines === shown) return; shown = lines
        val next = HashMap<String, Kept>(lines.size * 2)
        val strokes = lines.mapIndexedNotNull { i, l ->
            val was = kept[l.id]?.takeIf { it.line.data == l.data }
            val k = if (was != null && abs(was.line.x - l.x) < .02f && abs(was.line.y - l.y) < .02f) was
                else if (was != null) Kept(l, was.stroke.let { s -> s.copy(points = s.points.shift(l.x - was.line.x, l.y - was.line.y)) })
                else runCatching { Kept(l, l.stroke(blank.activeId, i)) }.getOrNull()
            k?.also { next[l.id] = it }?.stroke
        }
        kept = next
        val doc = model.document ?: return; if (doc.sheets[0].strokes == strokes) return
        model.document = doc.copy(sheets = listOf(blank.copy(strokes = strokes)))
        model.picked?.let { p -> val now = strokes.associateBy { it.id }; if (p.items.strokes.any { now[it.id] != it }) model.picked = null }
    }
    internal fun wrote(was: Document, next: Document) {
        val a = was.sheets[0].strokes; val b = next.sheets[0].strokes; val old = a.associateBy { it.id }; val now = b.associateBy { it.id }
        val gone = a.mapNotNullTo(HashSet()) { s -> s.id.takeIf { it !in now } }
        val added = b.filter { old[it.id] !== it && old[it.id] != it }.map { s -> s.line().also { kept[s.id] = Kept(it, s) } }
        gone.forEach(kept::remove); if (gone.isNotEmpty() || added.isNotEmpty()) wrote(gone, added)
    }

    /** 다른 화면으로 가거나 손으로 바꿀 때 고르던 것을 접는다 */
    fun rest() { was?.let { model.ink.text = it; was = null }; model.clearSelection(); model.ink.exitSpecial(); model.ink.erasing = false; model.ink.closePanel() }
    /** 펜을 쥔다. 노트에서 글로 쓰던 중이어도 판에서는 펜이다 */
    fun take() { if (was == null) was = model.ink.text; model.ink.text = false; model.ink.erasing = false }
    /** 노트에서 글로 쓰던 중이었는지. 판을 떠나면 되돌려 놓는다 */
    private var was: Boolean? = null
    /** 모양을 그리는 중이다. 카드를 둘러도 묶지 않는다 */
    val shaping get() = model.ink.shapes
    /** 손가락으로도 쓰는지. 노트의 설정과 같다 */
    var finger: Boolean get() = model.ink.finger; set(v) { model.ink.useFinger(v) }
    /** 지우개에서 고른 종류의 획을 모두 지운다. 고른 것이 없으면 false */
    fun empty(): Boolean = model.emptyPages(listOf(page.id)) > 0

    /** 판의 (x, y)가 화면의 (px * unit + ox)에 놓인다 */
    private fun scale(unit: Float, ox: Float, oy: Float) = PageScale(unit, ox - FAR * unit, oy - FAR * unit)
    private val ink = PageInk()
    @Composable fun input(modifier: Modifier, unit: Float, ox: Float, oy: Float): Modifier = with(ink) { modifier.inkInput(page.id, scale(unit, ox, oy), model) }
    @Composable
    fun Strokes(unit: Float, ox: Float, oy: Float, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
        val sheet = model.document?.sheets?.firstOrNull() ?: return@Box
        ink.Content(this, model, sheet, scale(unit, ox, oy), model.picked?.items, true) {}
    }

    /** 고른 획과 도형, 가리개의 메뉴 */
    @Composable
    fun Menus(unit: Float, ox: Float, oy: Float) {
        val sheet = model.document?.sheets?.firstOrNull() ?: return; val s = scale(unit, ox, oy); val set = model.ink
        val selection = model.picked.takeIf { set.lasso }; val shape = set.shapeId.takeIf { set.shapes && set.shapeMenu && !set.shapePanel }?.let { id -> sheet.strokes.find { it.id == id } }
        val tape = model.tapeMenu?.let { (_, id) -> model.tapeShown?.takeIf { it.id == id } ?: sheet.strokes.find { it.id == id } }
        Box(Modifier.fillMaxSize()) {
            if (set.lasso && selection == null) return@Box SelectionTools(model, Modifier.align(Alignment.TopCenter).padding(top = 6.dp, start = 8.dp, end = 8.dp).softCard())
            val b = tape?.let { it.points.let { p -> inkBounds(p.samples) } } ?: shape?.let { inkBounds(it.points.samples) } ?: selection?.items?.bounds ?: return@Box
            val bubble = Modifier.layout { m, limits ->
                val menu = m.measure(limits.copy(minWidth = 0, minHeight = 0)); val gap = 18.dp.roundToPx() + if (shape != null) 32.dp.roundToPx() else 0
                layout(limits.maxWidth, limits.maxHeight) {
                    val above = s.sy(b.y).roundToInt() - menu.height - gap; val y = if (above >= 0) above else s.sy(b.y + b.h).roundToInt() + gap
                    menu.place(((s.sx(b.x) + s.sx(b.x + b.w)) / 2 - menu.width / 2).roundToInt().coerceIn(0, maxOf(0, limits.maxWidth - menu.width)), y.coerceIn(0, maxOf(0, limits.maxHeight - menu.height)))
                }
            }.widthIn(max = 344.dp).softCard()
            if (tape != null) TapeTools(model, sheet, tape, bubble) else if (shape != null) ShapeMenu(model, sheet, bubble) else SelectionTools(model, bubble)
        }
    }

    /** 펜 줄. 노트와 같은 펜, 색, 도구이고 노트에서 바꾼 것이 여기에도 그대로다 */
    @Composable
    fun Bar(modifier: Modifier = Modifier) {
        val p = LocalPalette.current; val set = model.ink; val phone = LocalConfiguration.current.screenWidthDp < 600; val strip = rememberStrip(); val hand = set.hand
        val drawing = !set.erasing && !set.shapes && !set.lasso
        fun leave() { model.clearSelection(); set.exitSpecial() }
        val parts = set.strip.filter { it != StripPart.PAGE }
        @Composable
        fun part(k: StripPart) { when (k) {
            StripPart.PENS -> { CaseTap(set, phone); Pens(model, true, drawing, false) }
            StripPart.INK -> { QuickColors(set, true); if (!set.laser) QuickWidths(set, true) }
            StripPart.EDIT -> {
                StripTap(Glyph.ERASER, "지우개", on = set.erasing) { at -> val again = set.erasing; val open = set.panel; leave(); set.anchor = at; set.erasing = true; set.panel = again && !open }
                StripTap(Glyph.LASSO, "올가미", on = set.lasso) { val on = set.lasso; leave(); set.erasing = false; set.lasso = !on }
                StripTap(Glyph.SHAPE, "도형", on = set.shapes) { at -> val open = set.shapePanel; leave(); set.drawShapes(); set.anchor = at; set.shapePanel = !open }
            }
            StripPart.HELP -> {
                val more = { at: androidx.compose.ui.geometry.Rect -> val open = set.popup != Popup.HAND; set.closePanel(); set.anchor = at; set.popup = if (open) Popup.HAND else null }
                StripTap(Glyph.SMART, "스마트선", on = hand.guide, long = more) { hand.set(guide = !hand.guide) }
                StripTap(Glyph.LINE_UP, "줄 맞춤", on = hand.align, long = more) { hand.set(align = !hand.align) }
                StripTap(Glyph.EVEN, "크기 고르게", on = hand.even != Even.OFF, long = more) { hand.flipEven() }
            }
            StripPart.PAGE -> {}
        } }
        Column(modifier.softCard(18.dp).background(p.sf, RoundedCornerShape(18.dp)).border(1.dp, p.ln, RoundedCornerShape(18.dp)).pointerInput(Unit) { detectTapGestures {} }.padding(horizontal = 6.dp, vertical = 5.dp)) {
            StripJumps(strip, parts.map { it to it.label }, high = 30.dp)
            Strip(strip, parts.map { k -> (k as Any) to @Composable { part(k) } }, Modifier.fillMaxWidth(), 58.dp, ground = p.sf)
        }
    }

    /** 펜 줄에서 연 창과 에어 커맨드 */
    @Composable
    fun Panels() {
        val set = model.ink; var from by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().onGloballyPositioned { from = it.positionInRoot() }) {
            if (!idle && (set.panel || set.shapePanel || set.popup == Popup.CASE || set.popup == Popup.HAND)) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { set.closePanel() } })
                val a = set.anchor.translate(-from)
                Box(Modifier.layout { m, limits ->
                    val room = maxOf(a.top.roundToInt(), limits.maxHeight - a.bottom.roundToInt()).takeIf { it >= 320.dp.roundToPx() } ?: limits.maxHeight
                    val panel = m.measure(limits.copy(minWidth = 0, minHeight = 0, maxHeight = minOf(room, limits.maxHeight)))
                    val (x, y) = panelPosition(a.center.x.roundToInt(), a.top.roundToInt(), a.bottom.roundToInt(), limits.maxWidth, limits.maxHeight, panel.width, panel.height)
                    layout(limits.maxWidth, limits.maxHeight) { panel.place(x, y) }
                }.pointerInput(Unit) { detectTapGestures {} }) {
                    when {
                        set.popup == Popup.CASE -> CasePanel(set)
                        set.popup == Popup.HAND -> ToolCard(Modifier.widthIn(max = 380.dp)) { HandHelpRows(set) }
                        set.shapePanel -> ToolCard(Modifier.widthIn(max = 380.dp)) { ShapeTools(set) }
                        else -> BrushPanel(set, Modifier, Emptying("쓴 것", if (model.canEmpty(page.id, false)) ({ set.closePanel(); empty(); Unit }) else null, null))
                    }
                }
            }
            QuickMenu(model)
        }
        // 손을 고른 채 에어 커맨드에서 펜을 고르면 바로 쓸 수 있게 펜으로 바뀐다
        LaunchedEffect(Unit) { var first = true; snapshotFlow { listOf(set.penAt, set.brush, set.laser) }.collect { if (!first && idle) chosen(); first = false } }
    }

    companion object {
        /** 판의 (0, 0)을 쪽의 한가운데에 둔다. 왼쪽과 위로도 넓게 쓸 수 있다 */
        internal const val FAR = 20000f
        private fun InkPoints.shift(x: Float, y: Float) = copy(samples = samples.map { it.copy(x = it.x + x, y = it.y + y) })
        private fun Line.stroke(layer: String, z: Int): Stroke {
            val (tool, color, width, ink) = data.split('|', limit = 4)
            return Stroke(id = id, layerId = layer, z = z, tool = InkTool.valueOf(tool), color = color.toInt(), width = width.toFloat(), points = decodeInk(Base64.decode(ink, Base64.NO_WRAP)).shift(x + FAR, y + FAR), createdAt = 0)
        }
        private fun Stroke.line(): Line {
            val o = points.samples.first(); val b = inkBounds(points.samples, width / 2)
            return Line(id, o.x - FAR, o.y - FAR, "${tool.name}|$color|$width|" + Base64.encodeToString(encodeInk(points.shift(-o.x, -o.y)), Base64.NO_WRAP), floatArrayOf(b.x - FAR, b.y - FAR, b.x + b.w - FAR, b.y + b.h - FAR), simple(), color)
        }
        /** 작은 그림에 쓸 줄. 모양을 알아볼 만큼만 남긴다 */
        private fun Stroke.simple(): List<Float> {
            val l = if (points.figure != null) points.contours().flatten() else points.samples; val out = ArrayList<Float>(); var last: InkPoint? = null
            l.forEachIndexed { i, q -> val w = last; if (w == null || abs(w.x - q.x) + abs(w.y - q.y) > 1.6f || i == l.lastIndex) { out += q.x - FAR; out += q.y - FAR; last = q } }
            if (out.size == 2) { out += out[0] + .5f; out += out[1] }
            return out
        }
        /** 저장된 획의 자리와 크기를 바꾼다. (x0, y0)을 붙박이로 두고 가로 [kx]배, 세로 [ky]배다 */
        fun resized(id: String, x: Float, y: Float, data: String, x0: Float, y0: Float, kx: Float, ky: Float): Line? = runCatching {
            val s = Line(id, 0f, 0f, data, FloatArray(0), emptyList(), 0).stroke("", 0)
            s.copy(width = s.width * kotlin.math.sqrt(kx * ky), points = s.points.copy(samples = s.points.samples.map { it.copy(x = (it.x - FAR + x - x0) * kx + x0 + FAR, y = (it.y - FAR + y - y0) * ky + y0 + FAR) })).line()
        }.getOrNull()
        /** 저장된 획을 다른 색으로 */
        fun painted(data: String, color: Int): String = data.split('|', limit = 4).let { (t, c, w, ink) -> "$t|${(c.toInt() and (255 shl 24)) or (color and 0xffffff)}|$w|$ink" }
        /** 0.1.27까지 판에 쓴 글씨. 점만 있고 압력은 없다 */
        fun old(id: String, path: List<Float>, color: Int): Line? = if (path.size < 2) null else runCatching {
            val l = path.chunked(2).filter { it.size == 2 }.map { InkPoint(it[0] + FAR, it[1] + FAR, .5f, 8) }
            Stroke(id = id, layerId = "", z = 0, tool = InkTool.PEN, color = color, width = 2.4f, points = InkPoints(if (l.size == 1) l + l[0].copy(x = l[0].x + .5f) else l, 0, nib = Nib.BALL), createdAt = 0).line()
        }.getOrNull()
    }
}
