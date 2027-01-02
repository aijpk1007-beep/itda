package kr.ocrnote.ui.note

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.authoring.InProgressStrokesView
import kr.ocrnote.markerAlpha
import kr.ocrnote.data.flatMark
import kr.ocrnote.core.note.eraseOutside
import kotlin.math.roundToInt
import androidx.compose.ui.draw.drawWithContent
import kr.ocrnote.LivePen
import kr.ocrnote.Lead
import kr.ocrnote.PenSurface
import kr.ocrnote.ChiselPen
import kr.ocrnote.ChiselSurface
import kr.ocrnote.WetPen
import android.view.SurfaceView
import android.os.Build
import kr.ocrnote.chiselOutline
import kr.ocrnote.inkStrokes
import android.graphics.Matrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke as InkStroke
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.data.Element
import kr.ocrnote.ui.PaperColors
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.graphics.PathEffect
import kotlin.math.hypot
import kr.ocrnote.core.note.DIM_ALPHA

// 획을 누를 때 손가락 굵기를 감안한 여유(쪽 좌표).
private const val TAP_SLOP = 14f

// A single fill keeps a marker translucent even where its round segments overlap.
internal class Trace(val width: Float, val sensitivity: Int, tool: InkTool, private val color: Int) {
    var interior: Pair<Path, Paint>? = null
    var meshes = emptyList<InkStroke>()
    var tape: PaperTape? = null
    var sheets = emptyList<Pair<Path, Paint>>()
    fun draw(canvas: android.graphics.Canvas, renderer: CanvasStrokeRenderer, matrix: Matrix) {
        tape?.let { return it.draw(canvas) }
        interior?.let { (area, brush) -> canvas.drawPath(area, brush) }
        if (sheets.isNotEmpty()) for ((area, ink) in sheets) canvas.drawPath(area, ink)
        else if (meshes.isEmpty()) canvas.drawPath(path, paint)
        else for (mesh in meshes) renderer.draw(canvas, mesh, matrix)
    }

    val path = Path()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // 그냥 color라고 쓰면 붓 자신의 색(검정)이 된다
        this.color = this@Trace.color
        if (tool == InkTool.HIGHLIGHTER) alpha = markerAlpha(this@Trace.color)
    }

    /** 자유롭게 긋는 형광펜. 굵은 선 한 줄이라 어느 쪽으로 꺾어도 굵기가 같고, 제 획과 겹쳐도 진해지지 않는다 */
    fun ribbon(points: InkPoints) {
        paint.style = Paint.Style.STROKE; paint.strokeWidth = width; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        paint.alpha = markerAlpha(color)
        for (list in points.markerLines(width)) list.flow(points.figure != null, path::moveTo, path::lineTo, path::quadTo)
    }

    fun outline(corners: List<InkPoint>) {
        path.rewind()
        corners.forEachIndexed { i, point ->
            if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
    }

    fun append(a: InkPoint, b: InkPoint) {
        val r = segmentWidth(width, sensitivity, a, b) / 2
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = hypot(dx, dy)
        path.addCircle(a.x, a.y, r, Path.Direction.CW)
        if (length == 0f) return
        val x = dy * r / length
        val y = -dx * r / length
        path.moveTo(a.x + x, a.y + y)
        path.lineTo(b.x + x, b.y + y)
        path.lineTo(b.x - x, b.y - y)
        path.lineTo(a.x - x, a.y - y)
        path.close()
        path.addCircle(b.x, b.y, r, Path.Direction.CW)
    }
}

internal class TraceCache {
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Pair<Stroke, Trace>>()
    /** 부분 지우개로 잘린 획의 겉모습 */
    val carved = Carved()

    fun retain(ids: Set<String>) { entries.keys.retainAll(ids) }

    fun get(line: Stroke, finished: InkStroke? = null): Trace {
        val old = entries[line.id]
        if (old != null && old.first == line) return old.second
        return line.trace(finished).also { entries[line.id] = line to it }
    }

    /** 화면에 나오기 전에 뒤에서 미리 만든다. 그사이 화면이 만든 것은 덮지 않는다 */
    fun warm(lines: List<Stroke>, go: () -> Boolean) {
        for (line in lines) {
            if (!go()) return
            if (line.tool != InkTool.TAPE && !entries.containsKey(line.id)) runCatching { line.trace() }.onSuccess { entries.putIfAbsent(line.id, line to it) }
        }
    }
}

/** 최근에 본 쪽들의 획 모양. 쪽이 화면을 벗어났다 돌아올 때마다 다시 만들지 않는다 */
internal class TraceShelf {
    private val pages = object : LinkedHashMap<String, TraceCache>(12, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TraceCache>?) = size > 8
    }
    fun of(page: String) = pages.getOrPut(page) { TraceCache() }
    /** 작은 그림은 있는 것만 빌려 쓴다. 쪽 목록을 넘긴다고 읽던 쪽이 밀려나지 않게 한다 */
    fun peek(page: String) = pages[page]
}

/** 쪽을 넘기는 중인가. 그동안에는 무거운 것을 새로 만들지 않는다 */
internal val LocalFlowing = staticCompositionLocalOf<() -> Boolean> { { false } }

/** 보는 쪽과 앞뒤 쪽의 획 모양을 미리 만든다 */
@Composable
internal fun WarmPages(model: NotesModel) {
    val at = model.current; val note = model.document?.note?.id
    LaunchedEffect(at, note) {
        delay(60)
        for (i in listOf(0, 1, -1, 2, -2)) {
            val sheet = model.document?.sheets?.getOrNull(at + i) ?: continue
            val cache = model.traces.of(sheet.page.id)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { cache.warm(cache.carved.resolve(sheet.strokes, false)) { coroutineContext[kotlinx.coroutines.Job]?.isActive != false } }
        }
    }
}

internal fun Stroke.trace(finished: InkStroke? = null) = Trace(width, points.sensitivity, tool, color).apply {
    if (flatMark) { paint.color = kr.ocrnote.data.flatColor(this@trace.color); paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DARKEN) }
    points.interior(color)?.let { (polygon, argb) ->
        outline(polygon)
        interior = Path(path) to Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = argb }
        path.rewind()
    }
    if (tool == InkTool.TAPE) { outline(points.tornTape(width)); tape = PaperTape(this@trace, path) }
    else if (points.nib?.outlined == true) {
        sheets = Lead.sheets(points.nib!!, color, chiselOutline())
        sheets.firstOrNull()?.let { path.set(it.first) }
    }
    else if (points.nib == Nib.HIGHLIGHT) ribbon(points)
    else if (points.nib != null) meshes = inkStrokes(finished)
    else if (points.band && points.style == LineStyle.SOLID) outline(points.bandOutline(width))
    else for (list in points.paths(width)) {
        for (i in list.indices) append(list[maxOf(0, i - 1)], list[i])
    }
}

private class Session(val sheet: Sheet, settings: InkSettings, val erase: Boolean, val selection: Picked?, val handle: Int?,
    view: PenSurface?, origin: IntOffset, chisel: ChiselSurface? = null) {
    val selecting = settings.lasso && !erase
    private val square = settings.lassoBox
    private val loose = settings.lassoLoose
    val shape = settings.shape.takeIf { settings.shapes && !erase }
    private val vertices = settings.vertices
    private var target: Stroke? = null
    private var wasSelected = false
    private var grip = -1
    private var tolerance = 0f
    private var moved = false

    fun selectShape(at: InkPoint, settings: InkSettings, radius: Float) {
        if (shape == null) return
        tolerance = radius / 3
        val lines = sheet.strokes.filter { it.tool == InkTool.SHAPE && it.layerId == sheet.activeId && it.points.samples.isNotEmpty() }
        val selected = lines.find { it.id == settings.shapeId }
        grip = selected?.points?.editable()?.shapeHandle(at, radius) ?: -1
        target = if (grip >= 0) selected else lines.filter {
            it.points.editable().hitsShape(at, radius*.6f + it.width/2)
        }.maxByOrNull { it.z }
        wasSelected = selected != null && selected == target
        settings.shapeId = target?.id
    }

    private val fixed = settings.fixed
    val recognize = !erase && !selecting && shape == null && settings.brush.tool == InkTool.PEN && settings.straighten
    var anchor by mutableStateOf<InkPoint?>(null)
    var preview by mutableStateOf<Picked?>(null)
    private var snapped by mutableStateOf<InkPoints?>(null)
    val loop = Path()
    private val previewStroke by lazy {
        Stroke(layerId = sheet.activeId, z = 0, tool = brush.tool, color = brush.shade,
            width = brush.width, points = InkPoints(emptyList()))
    }

    private fun points() = snapped ?: InkPoints(samples, brush.sensitivity, nib = brush.activeNib.takeUnless { brush.tool == InkTool.TAPE },
        smoothing = brush.smoothing, angle = brush.angle, cover = brush.cover)

    // 형광펜 글자 맞춤·직선·밑줄은 칠하는 동안에도 최종 결과(줄마다 한 칸)만 보여 준다.
    // 임시 자유 획을 따로 그리면 맞춤 결과와 겹쳐 진하게 보인다.
    val fitting = !erase && !selecting && shape == null && settings.brush.tool == InkTool.HIGHLIGHTER &&
        settings.brush.mode != MarkerMode.FREE
    var rows: () -> List<List<PdfBox>> = { emptyList() }
    private val reach get() = if (brush.tool == InkTool.HIGHLIGHTER) brush.reach else MarkerReach.FULL
    /** 글자 크기에 맞출 때 긋기 시작한 곳의 글 높이. 친 글과 문서의 글이 먼저고, 없으면 손글씨를 본다. 한번 정하면 그 획이 끝날 때까지 같다 */
    private var letter: Float? = null
    private var looked = 0
    private val hand by lazy { val a = samples.first(); sheet.strokes.filter { s -> s.tool == InkTool.PEN && s.points.samples.firstOrNull()?.let { kotlin.math.abs(it.x - a.x) < 200 && kotlin.math.abs(it.y - a.y) < 90 } == true }.takeLast(400).written(sheet.page).map { it.box } }
    private val thick: Float get() {
        if (!brush.sizes) return brush.width
        if (letter == null && looked < samples.size) { val typed = rows().mapNotNull { it.around() }
            while (letter == null && looked < samples.size) { val p = samples[looked++]; letter = lineHeight(typed, p) ?: lineHeight(hand, p) } }
        return letter ?: brush.width
    }
    private var cachedTraces: List<Trace> = emptyList()
    private var cachedCount = -1

    val traces: List<Trace> get() {
        if (!fitting || snapped != null) return listOf(trace)
        if (cachedCount != samples.size) {
            cachedCount = samples.size
            val ink = InkPoints(samples.toList(), brush.sensitivity, smoothing = brush.smoothing).copy(style = brush.style)
            val underline = brush.mode == MarkerMode.UNDERLINE
            cachedTraces = marks(ink, if (underline) brush.width / 8 else thick, brush.mode, rows(), reach).map { mark ->
                previewStroke.copy(tool = if (underline) InkTool.PEN else InkTool.HIGHLIGHTER,
                    width = mark.width, points = mark.points).trace()
            }
        }
        return cachedTraces
    }

    // 네모 가리개는 끄는 동안에도 끈 만큼의 높이로 보인다
    private val boxed get() = brush.tool == InkTool.TAPE && brush.mode == MarkerMode.BOX && samples.isNotEmpty()
    // 가리개 띠는 끄는 동안에도 붙인 뒤와 같은 방향으로 놓인다
    private fun shaped() = points().copy(style = brush.style).let { p ->
        if (brush.tool == InkTool.TAPE && snapped == null && samples.isNotEmpty()) marks(p, brush.width, if (brush.mode == MarkerMode.STRAIGHT) MarkerMode.STRAIGHT else MarkerMode.BOX, emptyList()).single().points else p
    }
    val trace get() = previewStroke.copy(points = shaped(),
        width = if (boxed) maxOf(8f, kotlin.math.abs(samples.last().y - samples.first().y)) else if (brush.sizes) thick * brush.reach.fraction else brush.drawWidth,
        tool = if (snapped == null) brush.tool else InkTool.SHAPE).trace()

    private var pen: WetPen? = run {
        val brush = settings.brush
        val wet = !erase && !selecting && shape == null && brush.tool != InkTool.TAPE && brush.style == LineStyle.SOLID &&
            !(brush.tool == InkTool.HIGHLIGHTER && brush.mode != MarkerMode.FREE)
        when {
            // 형광펜은 앞 버퍼 대신 일반 그리기로 보여 줘서 젖은 획도 저장된 획과 똑같이 그린다.
            !wet || brush.activeNib == Nib.HIGHLIGHT -> null
            // 서예펜과 연필은 Ink 붓이 아니라 윤곽선을 앞 버퍼에 그린다(안드로이드 10 이상).
            brush.activeNib.outlined -> if (Build.VERSION.SDK_INT >= 29)
                chisel?.takeIf { it.ready }?.let { ChiselPen(it, brush.sensitivity, brush.angle, origin, brush.activeNib) } else null
            else -> view?.takeIf { it.ready }?.let { LivePen(it, brush.activeNib, brush.sensitivity, origin) }
        }
    }
    val frontBuffered get() = pen != null && snapped == null
    val editingShape get() = target != null
    fun clear() = pen?.clear()

    fun straighten() {
        snapped = recognizeShape(samples)
    }

    fun previewDrawn() {
        if (snapped == null) return
        pen?.handoff(emptyList(), samples)
        pen = null
    }

    val brush = settings.brush
    val radius = settings.radius
    val whole = settings.whole
    private val erases = settings.erases
    /** 덮여 있는 가리개의 처음 자리. 이 획으로 가리개를 뜯어도 덮였던 답은 남는다 */
    var covers: List<TapeCover> = emptyList()
    var opened: Set<String> = emptySet()
    val samples = ArrayList<InkPoint>()
    var changed by mutableStateOf<List<Stroke>?>(null)
    var tip by mutableStateOf<InkPoint?>(null)
    // 지나온 자리. 펜 버튼 신호가 늦게 오면 처음부터 다시 지우는 데 쓴다.
    private val path = ArrayList<InkPoint>()
    private var lastTime = Long.MIN_VALUE

    fun add(scale: PageScale, pos: Offset, pressure: Float, time: Long, tilt: Float = 0f, ending: Boolean = false) {
        if (time < lastTime || !pos.x.isFinite() || !pos.y.isFinite()) return
        val dt = if (lastTime == Long.MIN_VALUE) 0 else (time - lastTime).toInt()
        lastTime = time
        val raw = InkPoint(scale.x(pos.x), scale.y(pos.y), pressure, dt, tilt.coerceIn(0f, 1.5707963f))
        val previous = tip
        path.add(raw)
        if (selecting) {
            if (samples.isEmpty()) samples.add(raw)
            val start = samples.first()
            if (selection != null && handle != null) {
                val change = selection.bounds.drag(handle, raw.x - start.x, raw.y - start.y, sheet.page.width, sheet.page.height)
                preview = selection.transform(change)
            } else if (previous == null) loop.moveTo(raw.x, raw.y)
            else if (square) {
                samples.clear(); samples += listOf(start, raw.copy(y = start.y), raw, raw.copy(x = start.x))
                loop.rewind(); loop.addRect(minOf(start.x, raw.x), minOf(start.y, raw.y), maxOf(start.x, raw.x), maxOf(start.y, raw.y), Path.Direction.CW)
            } else {
                samples.add(raw)
                loop.lineTo(raw.x, raw.y)
            }
            tip = raw
        } else if (shape != null) {
            if (samples.isEmpty()) samples.add(raw)
            val start = samples.first()
            val old = target
            if (old != null) {
                if (hypot(raw.x-start.x,raw.y-start.y) > tolerance) moved = true
                if (moved) {
                    val next = old.points.editable().dragShape(grip,start,raw,sheet.page.width,sheet.page.height)
                    changed = sheet.strokes.map { if (it.id == old.id) old.copy(points = next) else it }
                }
            } else snapped = if (shape == ShapeKind.ARROW) arrow(start,raw)
                else shapePoints(shape,start,raw,fixed,vertices).let {
                    if (it.figure == null) it.copy(figure = Figure(shape)) else it
                }
            tip = raw
        } else if (erase) {
            rub(raw)
        } else {
            if (recognize) {
                val last = anchor
                if (last == null || hypot(last.x - raw.x, last.y - raw.y) > 3f) {
                    anchor = raw
                    snapped = null
                } else if (snapped != null) return
            }
            val point = if (brush.tool == InkTool.TAPE) stabilize(previous, raw, brush.smoothing) else raw
            samples.add(point)
            if (!ending) pen?.append(samples, previous, brush.drawWidth, brush.color, brush.smoothing, scale.pixelsPerPoint)
            tip = point
        }
    }

    /**
     * 부분 지우기는 지우는 동안 획을 다시 그리지 않는다. 글씨 위에 얹은 [plate]에서 지나간 자리만 비운다.
     * 도형과 형광펜, 가리개는 모습이 달라지므로 그때그때 자른 것을 그린다.
     * 글씨를 진짜로 자르는 셈은 화면과 상관없으므로 [Carver]가 뒤에서 하고, 손을 떼면 모아서 저장한다.
     * [roots]는 조각이 나온 처음 획이다
     */
    private var roots = HashMap<String, Stroke>()
    private var drawn: List<Stroke> = emptyList()
    private var carved: Carved? = null
    private var plate: Plate? = null
    private var clip: Path? = null
    private var carver: Carver? = null
    /** 화면에서 바로 자르는 것들: 형광펜, 도형, 가리개. 처음 획마다 남은 조각 */
    private val rest = LinkedHashMap<String, List<Stroke>>()
    private val areas = HashMap<String, PaperBox>()
    /** 획째 지워 조각을 따로 그려야 하는 처음 획 */
    private val broken = HashSet<String>()
    /** 지우는 동안 화면에 그릴 획. 새로 그릴 것이 있을 때만 바뀐다 */
    var shown by mutableStateOf<List<Stroke>?>(null)
        private set
    /** 뜯고 있는 가리개들 */
    var torn by mutableStateOf<List<Stroke>?>(null)
        private set
    private fun show(lines: List<Stroke>) {
        if (roots.isEmpty()) { shown = lines; return }
        val next = ArrayList<Stroke>(lines.size); var last: Stroke? = null
        for (l in lines) { val root = roots[l.id]?.takeIf { it.id !in broken }; if (root == null) next += l else if (root !== last) next += root; last = root }
        shown = next
    }
    /** 지금 남은 획들. 글씨 조각은 [cuts]로 받는다 */
    private fun left(cuts: Map<String, List<Stroke>> = emptyMap()) = if (rest.isEmpty() && cuts.isEmpty()) sheet.strokes else sheet.strokes.flatMap { rest[it.id] ?: cuts[it.id] ?: listOf(it) }

    var rubbed: ((InkPoint) -> Unit)? = null
    private fun rub(raw: InkPoint) {
        rubbed?.invoke(raw)
        val previous = tip
        val from = previous ?: raw
        val left = minOf(from.x, raw.x) - radius; val right = maxOf(from.x, raw.x) + radius
        val top = minOf(from.y, raw.y) - radius; val bottom = maxOf(from.y, raw.y) + radius
        val above = if (covers.isEmpty()) covers else covers.filter { it.within(left - 60, top - 60, right + 60, bottom + 60) }
        plate?.add(from, raw); carver?.cut(from, raw, above)
        var swaps: HashMap<String, List<Stroke>>? = null
        var tore = false
        for (stroke in sheet.strokes) {
            val kind = Erase.of(stroke.tool)
            if (stroke.layerId != sheet.activeId || kind !in erases || carver != null && stroke.carves) continue
            // 쪽의 획은 거의 다 멀리 있다. 점을 하나하나 보기 전에 네모로 먼저 거른다
            val area = areas.getOrPut(stroke.id) { stroke.reach() }
            if (kind != Erase.TAPE && (area.x > right || area.x + area.w < left || area.y > bottom || area.y + area.h < top)) continue
            val now = rest[stroke.id] ?: listOf(stroke); var next: ArrayList<Stroke>? = null
            for ((i, line) in now.withIndex()) {
                val pieces = when {
                    // 걷어 둔 가리개는 비켜 있는 것으로 본다. 가리개만 지울 때는 걷어 둔 것도 지운다
                    kind == Erase.TAPE -> if (line.id in opened && erases.size > 1) null else line.points.tearTape(line.width, from, raw, radius, whole)
                    !whole -> line.points.eraseOutside(above, line.width, from, raw, radius)
                    above.isNotEmpty() && !line.points.touchedOutside(above, line.width, from, raw, radius) -> null
                    else -> eraseInk(line.points, line.width, from, raw, radius, whole)
                }
                if (pieces == null) { next?.add(line); continue }
                if (next == null) next = ArrayList(now.subList(0, i))
                // 뜯고 남은 가리개는 복습 기록이 이어지도록 가장 긴 조각이 번호를 지닌다
                val keep = if (kind == Erase.TAPE) pieces.maxByOrNull { it.tapeBox(line.width).w } else null
                if (kind == Erase.TAPE) tore = true
                if (whole) roots[line.id]?.let { broken += it.id }
                val parts = pieces.map { part -> line.copy(id = if (part === keep) line.id else UUID.randomUUID().toString(), points = part) }
                (swaps ?: HashMap<String, List<Stroke>>().also { swaps = it })[line.id] = parts
                next.addAll(parts)
            }
            if (next != null) rest[stroke.id] = next
        }
        swaps?.let { new ->
            if (tore) torn = sheet.copy(strokes = left()).tapes()
            if (whole) show(left()) else shown = (shown ?: drawn).flatMap { new[it.id] ?: listOf(it) }
        }
        tip = raw
    }

    fun shield(sheet: Sheet, model: NotesModel, page: Plate?) {
        if (!erase) return
        val tapes = sheet.tapes().filter { it.points.samples.isNotEmpty() }
        opened = tapes.filter { model.openedTapes[it.id] == true }.mapTo(hashSetOf()) { it.id }
        val shut = tapes.filter { it.id !in opened }
        covers = shut.map { TapeCover(it.points, it.width) }
        val looks = model.traces.of(sheet.page.id).carved; carved = looks
        drawn = looks.resolve(sheet.strokes, false); roots = HashMap(looks.roots(sheet.strokes, drawn))
        if (whole || Erase.PEN !in erases) return
        clip = if (shut.isEmpty()) null else Path().apply { for (t in shut) { val b = t.points.tapeBox(t.width); val o = t.points.tapeCentre()
            addPath(Path().apply { addRect(b.x, b.y, b.x + b.w, b.y + b.h, Path.Direction.CW); transform(Matrix().apply { setRotate(t.points.tapeTurn(), o.x, o.y) }) }) } }
        carver = Carver(sheet.strokes.filter { it.carves && it.layerId == sheet.activeId }, drawn.filter { it.carves && it.layerId == sheet.activeId }, roots, clip, radius)
        plate = page?.also { it.begin(clip, radius * 2); it.before = sheet.strokes }
    }

    /** Erases along everything [other] has drawn so far. */
    fun takeOver(other: Session) {
        for (raw in other.path) {
            path.add(raw)
            rub(raw)
        }
        lastTime = other.lastTime
    }

    fun finish(model: NotesModel, rows: List<List<PdfBox>>) {
        if (selecting) {
            if (handle == null) model.picked = sheet.pick(samples, loose)
            else preview?.let { model.replaceSelection(it) }
        } else if (!erase) {
            target?.let { old ->
                if (!moved) model.ink.shapeMenu = !wasSelected || !model.ink.shapeMenu
                else changed?.find { it.id == old.id }?.let {
                    model.commitInk(sheet.page.id,sheet.activeId,listOf(old),listOf(it))
                }
                return
            }
            if (shape != null && (samples.first().let { it.x == tip?.x && it.y == tip?.y } ||
                    snapped?.samples?.distinct()?.size == 1)) return
            // 네모로 끌지 않고 콕 찍기만 하면 붙이지 않는다
            if (boxed && kotlin.math.abs(samples.last().x - samples.first().x) < 4f) return
            val stroke = Stroke(layerId = sheet.activeId, z = sheet.nextZ(),
                tool = if (snapped != null) InkTool.SHAPE else brush.tool,
                color = brush.shade, width = brush.width, points = points())
            val ink = stroke.points.copy(style = brush.style)
            val underline = stroke.tool == InkTool.HIGHLIGHTER && brush.mode == MarkerMode.UNDERLINE
            val parts = if (stroke.tool == InkTool.HIGHLIGHTER || stroke.tool == InkTool.TAPE)
                marks(ink, if (underline) brush.width / 8 else thick, brush.mode, rows,
                    if (stroke.tool == InkTool.HIGHLIGHTER) brush.reach else MarkerReach.FULL)
            else listOf(Mark(ink, stroke.width))
            if (model.ink.scrub && brush.tool == InkTool.PEN && shape == null && snapped == null && isScrub(samples)) {
                val gone = sheet.strokes.filter { it.layerId == sheet.activeId && it.tool != InkTool.TAPE && it.points.underScrub(samples) }
                if (gone.isNotEmpty()) {
                    pen?.handoff(emptyList(), samples)
                    return model.commitInk(sheet.page.id, sheet.activeId, gone, emptyList())
                }
            }
            val stamp = model.stamp(samples.map { it.dt })
            val added = parts.mapIndexed { index, mark ->
                Stroke(layerId = stroke.layerId, z = stroke.z + index, color = stroke.color,
                    tool = if (underline) InkTool.PEN else stroke.tool, width = mark.width, points = mark.points,
                    recordingId = stamp?.recordingId, recordingMs = stamp?.ms ?: 0)
            }
            val placed = model.tables.place(sheet, added)
            model.commitInk(sheet.page.id, sheet.activeId, emptyList(), placed); model.penCount++
            pen?.handoff(placed, samples)
            model.tables.wrote(sheet.page.id, placed)
            if (shape == null && placed.last().cell == null) model.penUp = PenUp(sheet.page.id, samples.last().x, samples.last().y)
            // 칸 안의 글씨는 줄에 맞춰 옮기지 않는다
            if (brush.tool == InkTool.PEN && shape == null && snapped == null && placed.last().cell == null) model.wrote = Wrote(sheet.page.id, added.last().id)
        } else {
            val cuts = carver?.finish().orEmpty()
            if (rest.isEmpty() && cuts.isEmpty()) return
            val after = left(cuts)
            carver?.let { c -> if (c.passes.isNotEmpty()) { val by = after.groupBy { roots[it.id]?.id ?: it.id }; for ((root, rubbed) in c.passes.values) carved?.end(root, rubbed, by[root.id].orEmpty()) } }
            plate?.let { it.lines = shown ?: drawn; it.done = true }
            val now = after.associateBy { it.id }
            val original = sheet.strokes.associateBy { it.id }
            model.commitInk(sheet.page.id, sheet.activeId,
                sheet.strokes.filter { now[it.id] !== it }, after.filter { original[it.id] !== it })
            if (model.ink.backToPen) model.ink.erasing = false
        }
    }
}

private class ElementGesture(
    val down: PointerInputChange, val page: Page, val target: Element?, val handle: Int?, val consume: Boolean,
    val wasSelected: Boolean, val density: Float,
) {
    var tape: Stroke? = null
    var distance = 0f
    fun track(position: Offset) {
        distance = maxOf(distance, (position - down.position).getDistance() / density)
    }
}

internal val LocalFrontBuffer = staticCompositionLocalOf { true }

internal class PageInk {
    val reading = mutableStateMapOf<String, Boolean>()
    val textRows = mutableMapOf<String, List<List<PdfBox>>>()
    private val guide = Guide()
    private var moving by mutableStateOf<Element?>(null)
    private var activeSession by mutableStateOf<Session?>(null)
    private var live: Session?
        get() = activeSession
        set(value) {
            activeSession?.clear()
            activeSession = value
        }
    /** 부분 지우개가 비운 자리. 손을 떼고 잠깐 쉴 때까지 그대로 얹어 둔다 */
    private var plate by mutableStateOf<Plate?>(null)
    private fun plateFor(s: Session) = if (!s.erase || s.whole) null else plate ?: Plate().also { plate = it }
    /** 돌리는 동안 보이는 각도 */
    private var turning by mutableStateOf<Notch?>(null)
    private class Twist(val target: Element, val a: PointerId, val b: PointerId, val from: Pair<Offset, Offset>)
    private class Pressed(val pageId: String, val tapeId: String)
    private var pressed by mutableStateOf<Pressed?>(null)
    private var bufferOrigin = IntOffset.Zero
    /** 종이의 (0, 0)에서 앞 버퍼의 왼쪽 위까지 */
    private fun origin(s: PageScale) = if (s.ox == 0f && s.oy == 0f) bufferOrigin else bufferOrigin - Offset(s.ox, s.oy).round()
    /** 막혀서 새로 만들면 획들을 다시 그려야 하므로 상태로 둔다 */
    private var surface by mutableStateOf<PenSurface?>(null)
    private var chisel: ChiselSurface? = null
    /** 펜이 이 쪽에 다가온 적이 있다 */
    private var near by mutableStateOf(false)
    // Compose owns the page-local coordinates and pointer identity. The spy supplies only
    // stylus metadata. Android pointer IDs are independent of Compose PointerIds.
    private class Axes(val time: Long, val pressure: Float, val tilt: Float)
    private class PenEvent(event: MotionEvent, index: Int) {
        val time = event.eventTime
        val id = event.getPointerId(index)
        val down = index == event.actionIndex && (event.actionMasked == MotionEvent.ACTION_DOWN ||
            event.actionMasked == MotionEvent.ACTION_POINTER_DOWN)
        val sideButton = event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
        val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, index)
        val history = if (event.actionMasked != MotionEvent.ACTION_MOVE) emptyList() else
            List(event.historySize) { h ->
                Axes(event.getHistoricalEventTime(h), event.getHistoricalPressure(index, h).coerceIn(0f, 1f),
                    event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, index, h))
            }
    }

    private var penEvent: PenEvent? = null
    private var canceledUpTime: Long? = null

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun Modifier.inkInput(pageId: String, scale: PageScale, model: NotesModel, /** 펜을 쥐지 않았다. 펜 단추와 펜 뒤쪽의 지우개만 받는다 */ rest: () -> Boolean = { model.board?.idle == true }): Modifier {
        val resting by rememberUpdatedState(rest)
        val transform by rememberUpdatedState(scale)
        val focus = LocalFocusManager.current
        val density = androidx.compose.ui.platform.LocalDensity.current.density
        val guard = remember(density) { PanelInput(48 * density, 8 * density, Long.MAX_VALUE) }
        val host = LocalView.current
        val hover = LocalHover.current
        return motionEventSpy { event ->
            guard.observe(event)
            val index = (0 until event.pointerCount).firstOrNull {
                event.getToolType(it) == MotionEvent.TOOL_TYPE_STYLUS ||
                    event.getToolType(it) == MotionEvent.TOOL_TYPE_ERASER
            }
            penEvent = index?.let { PenEvent(event, it) }
            if (index != null) {
                if (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER) { near = true; surface?.warm() }
                if (event.actionMasked == MotionEvent.ACTION_DOWN) host.requestUnbufferedDispatch(event)
            }
            canceledUpTime = event.eventTime.takeIf {
                android.os.Build.VERSION.SDK_INT >= 33 && event.actionMasked == MotionEvent.ACTION_POINTER_UP &&
                    event.flags and MotionEvent.FLAG_CANCELED != 0
            }
        }.pointerInput(pageId) {
            try {
                awaitPointerEventScope {
                    var restAt = 0L
                    var writing: PointerId? = null
                    var androidPenId: Int? = null
                    var downTime = 0L
                    /** S펜으로 글자를 쓰는 중 */
                    var spelling = false
                    var landed = Offset.Zero; var strayed = 0f
                    var gesture: ElementGesture? = null
                    var laserTrail: LaserTrail? = null
                    var twist: Twist? = null
                    var table: Pair<PointerId, Offset>? = null
                    fun feel(n: Notch) {
                        val was = turning
                        if (n.held && (was == null || !was.held || was.angle != n.angle) && was != null) host.performHapticFeedback(
                            if (n.firm) android.view.HapticFeedbackConstants.CONTEXT_CLICK else android.view.HapticFeedbackConstants.CLOCK_TICK)
                        turning = n
                    }
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val axes = penEvent
                        penEvent = null
                        val canceled = canceledUpTime
                        canceledUpTime = null
                        val pen = event.changes.firstOrNull { it.isPen() && it.pressed }
                        // 이음판의 손, Viewer의 손과 형광펜과 발췌에서는 S펜이 쓰지 않는다. 펜 단추나 펜 뒤쪽의 지우개만 받는다
                        var late = false
                        if (writing == null && resting()) {
                            val landing = pen?.changedToDownIgnoreConsumed() == true; if (landing) restAt = pen!!.uptimeMillis
                            val button = pen != null && axes?.sideButton == true && model.ink.penButton.erases
                            // 닿기가 버튼 누름보다 먼저 온 기기에서도 곧바로 눌리면 지운다
                            late = button && !landing && restAt > 0 && pen!!.uptimeMillis - restAt <= PEN_LATE_BUTTON_MS
                            if (!(pen != null && (pen.type == PointerType.Eraser || landing && button || late))) continue
                        }
                        val finger = pen == null && event.changes.none { it.isPen() }
                        // 고른 그림에 두 손가락을 대면 쪽이 아니라 그림이 벌어지고 돈다
                        val two = event.changes.filter { it.pressed }
                        val held = twist
                        if (held != null) {
                            val a = two.find { it.id == held.a }; val b = two.find { it.id == held.b }
                            if (a != null && b != null && finger && two.size == 2) {
                                val (a0, b0) = held.from; val page = model.document?.sheets?.find { it.page.id == pageId }?.page
                                if (page != null) {
                                    val span = (b0 - a0).getDistance().coerceAtLeast(1f); val shift = (a.position + b.position - a0 - b0) / 2f
                                    fun way(p: Offset, q: Offset) = bearing(InkPoint(p.x, p.y), InkPoint(q.x, q.y))
                                    val n = notch(held.target.angle + way(a.position, b.position) - way(a0, b0))
                                    feel(n)
                                    moving = held.target.with(held.target.tilt.pinch((b.position - a.position).getDistance() / span, n,
                                        transform.points(shift.x), transform.points(shift.y), page.width, page.height))
                                }
                            } else if (pen != null) moving = null
                            event.changes.forEach { it.consume() }
                            if (two.size < 2 || pen != null) {
                                moving?.let { model.replaceElement(pageId, held.target, it) }
                                moving = null; turning = null
                                if (two.isEmpty()) { twist = null; model.twisting = false }
                            }
                            if (two.isEmpty()) { twist = null; model.twisting = false }
                            continue
                        }
                        if (finger && two.size == 2 && two.any { !it.previousPressed } && two.none { it.isConsumed } && model.selected != null && !model.ink.lasso && !model.ink.shapes && !model.busy) {
                            val sheet = model.document?.sheets?.find { it.page.id == pageId }
                            val picture = sheet?.elements?.find { it.id == model.selected && it.type == BlockType.IMAGE && (sheet.page.retryFrom == null || it.layerId == sheet.activeId) }
                            val middle = (two[0].position + two[1].position) / 2f
                            if (picture != null && picture.tilt.contains(InkPoint(transform.x(middle.x), transform.y(middle.y)), transform.points(32 * density))) {
                                live = null; writing = null; moving = null; gesture = null; pressed = null
                                twist = Twist(picture, two[0].id, two[1].id, two[0].position to two[1].position)
                                model.twisting = true; turning = Notch(picture.angle, true)
                                two.forEach { it.consume() }
                                continue
                            }
                        }
                        // 고른 표를 손가락으로 훑으면 칸들을 고르고, 고른 칸을 다시 누르면 글을 친다
                        val dragged = table
                        if (dragged != null) {
                            val (id, from) = dragged
                            val c = event.changes.find { it.id == id }; val far = c != null && (c.position - from).getDistance() > viewConfiguration.touchSlop
                            if (c == null || pen != null || two.size > 1 || c.isConsumed && !c.pressed) { model.tables.drop(false); table = null }
                            else if (!c.pressed) {
                                if (model.tables.draft != null) model.tables.drop(true)
                                else if (!far) model.tables.tap(pageId, InkPoint(transform.x(c.position.x), transform.y(c.position.y)), model.ink.text)
                                table = null
                            } else if (far) model.tables.sweep(InkPoint(transform.x(from.x), transform.y(from.y)), InkPoint(transform.x(c.position.x), transform.y(c.position.y)))
                            if (pen == null && two.size < 2) { event.changes.forEach { it.consume() }; continue }
                        }
                        if (writing != null && finger && event.changes.count { it.pressed } > 1) {
                            turning = null
                            live = null
                            writing = null
                            moving = null
                            gesture = null
                            pressed = null
                            continue
                        }
                        if (model.ink.laser) {
                            // 레이저 포인터: 저장하지 않고 화면에만 잠깐 그린다.
                            val tip = pen ?: event.changes.firstOrNull { it.type == PointerType.Touch }
                            val board = model.ink.laserBoard
                            if (tip != null) {
                                val now = SystemClock.uptimeMillis()
                                if (laserTrail == null && tip.pressed) laserTrail = board.begin(pageId, model.ink)
                                laserTrail?.let { trail ->
                                    if (tip.pressed) board.add(trail, transform.x(tip.position.x),
                                        transform.y(tip.position.y), now)
                                    else { board.lift(trail, now); laserTrail = null }
                                }
                                event.changes.forEach { it.consume() }
                            } else laserTrail?.let { board.lift(it, SystemClock.uptimeMillis()); laserTrail = null }
                            continue
                        }
                        val start = pen ?: event.changes.singleOrNull()?.takeIf {
                            it.type == PointerType.Touch && !it.isConsumed &&
                                !(guard.rejectFinger && (model.selected != null || model.picked != null || model.ink.shapeMenu))
                        }
                        if (start != null && start.changedToDownIgnoreConsumed() && model.locked) {
                            // 필기 잠금: 가리개를 열고 바로가기로 가는 것만 된다
                            val sheet = model.document?.sheets?.find { it.page.id == pageId } ?: continue
                            val point = InkPoint(transform.x(start.position.x), transform.y(start.position.y))
                            writing = start.id; downTime = start.uptimeMillis; landed = start.position; strayed = 0f; live = null; moving = null; pressed = null
                            gesture = ElementGesture(start, sheet.page, null, null, false, false, density).also { g -> g.tape = sheet.tapes().lastOrNull { it.points.tapeHolds(it.width, point) } }
                            continue
                        }
                        if (start != null && start.changedToDownIgnoreConsumed() && model.tapeMenu != null) {
                            // 가리개를 고치는 중에 다른 곳을 누르면 고치기만 끝낸다
                            model.tapeMenu = null
                            start.consume()
                            writing = null; gesture = null; live = null
                            continue
                        }
                        if (start != null && (late || start.changedToDownIgnoreConsumed())) {
                            val typed = model.tables.typing != null
                            model.tables.touched()
                            if (start.type == PointerType.Touch && !(model.ink.finger && !model.player.open && !model.ink.text) && !model.ink.lasso && !model.ink.shapes && !guard.rejectFinger &&
                                model.tables.holds(pageId, InkPoint(transform.x(start.position.x), transform.y(start.position.y)))) {
                                if (typed) focus.clearFocus()
                                table = start.id to start.position; writing = null; gesture = null; live = null
                                start.consume()
                                continue
                            }
                            writing = start.id
                            val down = axes?.takeIf { start.isPen() && (it.down || late) && it.time == start.uptimeMillis }
                            androidPenId = down?.id
                            downTime = start.uptimeMillis
                            landed = start.position; strayed = 0f
                            val sideButton = down?.sideButton == true && model.ink.penButton.erases
                            live = null
                            moving = null
                            gesture = null
                            // S펜으로 글자 쓰기를 켰으면 획을 모아 글자로 넣는다
                            if (model.ink.text && start.type == PointerType.Stylus && !sideButton && model.penWords.works && !model.busy && model.importing == null) {
                                val sheet = model.document?.sheets?.find { it.page.id == pageId }
                                if (sheet != null && model.writable(sheet)) { spelling = true; model.penWords.down(sheet.page, InkPoint(transform.x(start.position.x), transform.y(start.position.y)), start.uptimeMillis) }
                                start.consume(); continue
                            }
                            // 글로 쓰다가 S펜을 대면 펜으로 바뀐다. 그 획부터 바로 써진다
                            if (model.ink.text && start.isPen()) { model.ink.text = false; model.clearSelection(); focus.clearFocus() }
                            val sheet = model.document?.sheets?.find { it.page.id == pageId }
                            if (sheet != null && !model.busy && model.importing == null) {
                                val erase = model.ink.erasing || start.type == PointerType.Eraser || sideButton
                                val point = InkPoint(transform.x(start.position.x), transform.y(start.position.y))
                                val draw = pen != null || (model.ink.finger && !model.player.open && !model.ink.text) || model.ink.lasso || model.ink.shapes
                                if (!model.ink.lasso && !model.ink.shapes && !sideButton && start.type != PointerType.Eraser) {
                                    val visible = sheet.layers.filter { it.visible && (sheet.page.retryFrom == null || it.id == sheet.activeId) }
                                    val selected = sheet.elements.find { e ->
                                        e.id == model.selected && visible.any { it.id == e.layerId }
                                    }
                                    val grip = if (model.ink.text && selected?.type != BlockType.IMAGE) null else if (selected?.type == BlockType.IMAGE) selected.tilt.grip(point, transform, density, sheet.page.width, sheet.page.height) else selected?.box?.elementHandle(point, transform, density)
                                    // Let BasicTextField handle cursor placement and long-press selection.
                                    val ticks = model.ink.text && !start.isPen() && selected?.type == BlockType.TEXT && tickAt(selected.text, textRows[selected.id].orEmpty().flatten(), point.x, point.y) != null
                                    if (!ticks && selected != null && model.editing?.id == selected.id && selected.box.containsPoint(point)) {
                                        writing = null
                                        continue
                                    }
                                    if (model.selected != null && grip == null && !model.ink.text) {
                                        model.clearSelection()
                                        focus.clearFocus()
                                        start.consume()
                                        writing = null
                                        continue
                                    }
                                    val target = if (grip != null) selected else if (erase && draw) null else
                                        visible.asReversed().firstNotNullOfOrNull { layer ->
                                            // 표는 손가락으로만 고른다. 펜은 그 위에 쓴다
                                            sheet.elements.filter { it.layerId == layer.id && it.type != BlockType.TABLE && it.tilt.contains(point) }
                                                .maxByOrNull { it.z }
                                        }
                                    gesture = ElementGesture(start, sheet.page, target, grip, draw || grip != null || ticks,
                                        selected != null, density)
                                    if (!erase) gesture.tape = sheet.tapes().lastOrNull { it.points.tapeHolds(it.width, point) }
                                    pressed = gesture.tape?.takeIf { start.isPen() || !guard.rejectFinger }?.let { Pressed(pageId, it.id) }
                                } else model.selected = null
                                if (!model.ink.text) { focus.clearFocus(); model.editing = null }
                                if (draw && gesture?.handle == null && model.writable(sheet)) {
                                    val selection = model.picked?.takeIf { model.ink.lasso && !erase &&
                                        it.pageId == sheet.page.id && it.layerId == sheet.activeId }?.items
                                    val handle = selection?.bounds?.handle(point, transform.points(16.dp.toPx()))
                                    if (handle == null) model.picked = null
                                    live = Session(sheet, model.ink, erase, selection, handle, surface, origin(transform), chisel).also {
                                        it.rows = { textRows.values.flatten() }
                                        it.shield(sheet, model, plateFor(it)); it.rubbed = model.board?.let { b -> b::rub }
                                        model.ink.barOpen = false
                                        it.selectShape(point,model.ink,transform.points(16.dp.toPx()))
                                        if (model.ink.shapeId == null) model.ink.shapeMenu = false
                                    }
                                }
                            }
                        }
                        val change = event.changes.find { it.id == writing } ?: continue
                        // Compose dispatches a consumed synthetic up on Android ACTION_CANCEL.
                        // FLAG_CANCELED applies only to the pointer going up, never to a pen
                        // still down in the same event (e.g. Android just rejected a palm).
                        strayed = maxOf(strayed, (change.position - landed).getDistance())
                        if (spelling) {
                            val words = model.penWords; event.changes.forEach { it.consume() }
                            change.forEachMoveSample { _, past -> words.move(transform.x(past.position.x), transform.y(past.position.y), past.uptimeMillis) }
                            if (change.pressed) words.move(transform.x(change.position.x), transform.y(change.position.y), change.uptimeMillis)
                            else {
                                spelling = false; writing = null
                                if (canceled == change.uptimeMillis || hover?.closing == true) words.cancel()
                                // 쓰던 중이 아닐 때 톡 찍으면 커서만 옮긴다
                                else if (words.empty && isElementTap(strayed, change.uptimeMillis - downTime)) {
                                    words.cancel(); words.put = null
                                    val at = InkPoint(transform.x(change.position.x), transform.y(change.position.y)); val body = model.document?.sheets?.find { it.page.id == pageId }?.let(model::bodyOf)
                                    model.write(pageId, body?.takeIf { it.box.containsPoint(at) }?.let { change.position - Offset(transform.screen(it.x), transform.screen(it.y)) })
                                } else words.up()
                            }
                            continue
                        }
                        // 떠 있던 메뉴를 닫으려고 톡 찍은 펜은 종이에 아무것도 남기지 않는다
                        val closed = hover?.closing == true && change.isPen() && isElementTap(strayed, change.uptimeMillis - downTime)
                        if (closed && !change.pressed) pressed = null
                        val interrupted = !change.pressed && (change.isConsumed || canceled == change.uptimeMillis || closed)
                        // 닿기가 버튼 누름보다 먼저 온 기기: 곧바로 눌리면 이 획 전체를 지우개로 바꾼다.
                        val drawn = live
                        if (drawn != null && !drawn.erase && !interrupted && model.ink.penButton.erases &&
                            change.isPen() && change.uptimeMillis - downTime <= PEN_LATE_BUTTON_MS &&
                            axes?.let { it.sideButton && it.id == androidPenId && it.time == change.uptimeMillis } == true) {
                            live = Session(drawn.sheet, model.ink, true, null, null, surface, origin(transform))
                                .also { it.shield(drawn.sheet, model, plateFor(it)); it.takeOver(drawn) }
                            gesture = null
                            model.picked = null
                        }
                        val action = gesture
                        if (action?.consume != false) event.changes.forEach { it.consume() }
                        if (action != null && !interrupted) {
                            change.forEachMoveSample { _, past -> action.track(past.position) }
                            action.track(change.position)
                            val target = action.target
                            val tape = action.tape
                            if (!change.pressed || action.distance > 8f) pressed = null
                            val sheetNow = model.document?.sheets?.find { it.page.id == pageId }
                            if (model.player.open && !change.pressed && target == null && tape == null && sheetNow != null &&
                                isElementTap(action.distance, change.uptimeMillis - action.down.uptimeMillis)) {
                                // 재생 막대가 열려 있으면 획을 눌러 그 시점부터 듣는다.
                                val point = InkPoint(transform.x(change.position.x), transform.y(change.position.y))
                                val hit = sheetNow.strokes.lastOrNull { line ->
                                    line.recordingId != null && line.tool != InkTool.TAPE &&
                                        sheetNow.layers.any { it.id == line.layerId && it.visible } &&
                                        line.points.hitsTape(point, line.width + TAP_SLOP)
                                }
                                if (hit != null) model.player.playAt(hit.recordingId, hit.recordingMs)
                            }
                            // 바로가기: 손가락 탭이나 펜 짧은 탭은 이동하고, 길게 그으면 그대로 필기가 된다.
                            if (!change.pressed && sheetNow != null && target == null && tape == null && action.handle == null &&
                                !model.ink.lasso && !model.ink.shapes && !model.ink.erasing &&
                                (change.isPen() || !guard.rejectFinger) &&
                                isElementTap(action.distance, change.uptimeMillis - action.down.uptimeMillis)) {
                                val doc = model.document
                                val hit = doc?.shortcutAt(sheetNow, transform.x(change.position.x), transform.y(change.position.y))
                                if (hit != null) {
                                    live = null
                                    model.followShortcut(sheetNow, hit)
                                }
                            }
                            // 글 속의 링크를 누르면 작은 창만 뜬다. 필기를 잠가 두어도 열린다
                            val spot = if (change.pressed || action.handle != null || tape != null || target?.type != BlockType.TEXT || !isElementTap(action.distance, change.uptimeMillis - action.down.uptimeMillis)) null else linkAt(target.text, textRows[target.id].orEmpty().flatten(), transform.x(change.position.x), transform.y(change.position.y))
                            if (spot != null) { change.consume(); model.linkAt = target!!.id to spot; live = null; writing = null; gesture = null; continue }
                            if (!model.locked && !change.pressed && target == null && tape == null && !action.consume && !change.isPen() && !guard.rejectFinger && !action.wasSelected &&
                                isElementTap(action.distance, change.uptimeMillis - action.down.uptimeMillis) &&
                                model.tables.tap(pageId, InkPoint(transform.x(change.position.x), transform.y(change.position.y)), model.ink.text)) {
                                change.consume()
                                live = null; writing = null; gesture = null
                                continue
                            }
                            if (tape != null && !change.pressed && action.distance <= 8f) {
                                live = null
                                val elapsed = change.uptimeMillis - action.down.uptimeMillis
                                if (change.isPen() || !guard.rejectFinger) {
                                    // 꾹 누른 것은 보통 손을 떼기 전에 이미 고치기를 열었다
                                    if (elapsed >= viewConfiguration.longPressTimeoutMillis && !model.locked) model.tapeMenu = pageId to tape.id
                                    else if (isElementTap(action.distance, elapsed)) {
                                        val open = model.openedTapes[tape.id] != true
                                        val group = sheetNow?.tapeGroup(tape) ?: setOf(tape.id)
                                        for (id in group) if (open) model.openedTapes[id] = true else model.openedTapes.remove(id)
                                    }
                                }
                            } else if (action.handle != null && target != null && action.distance > 8f) {
                                val page = action.page
                                val delta = change.position - action.down.position
                                val dx = transform.points(delta.x); val dy = transform.points(delta.y)
                                if (target.type == BlockType.IMAGE) {
                                    val tilt = target.tilt
                                    moving = target.with(when (action.handle) {
                                        TURN -> {
                                            fun at(p: Offset) = InkPoint(transform.x(p.x), transform.y(p.y))
                                            if (turning == null) turning = Notch(target.angle, true)
                                            val n = notch(target.angle + bearing(tilt.center, at(change.position)) - bearing(tilt.center, at(action.down.position)))
                                            feel(n); tilt.copy(angle = n.angle)
                                        }
                                        -1 -> tilt.move(dx, dy, page.width, page.height)
                                        in SIDE..SIDE + 3 -> tilt.stretch(action.handle - SIDE, dx, dy, page.width, page.height)
                                        else -> tilt.resize(action.handle, dx, dy, page.width, page.height)
                                    })
                                } else {
                                val drag = target.box.drag(action.handle, transform.points(delta.x),
                                    transform.points(delta.y), page.width, page.height)
                                moving = Picked(elements = listOf(target)).transform(drag, keepText = true).elements.single()
                                }
                                if (!change.pressed) model.replaceElement(pageId, target, moving)
                            } else if (!change.pressed && isElementTap(action.distance, change.uptimeMillis - action.down.uptimeMillis)
                                && !model.locked && (target != null || action.wasSelected || model.ink.text)) {
                                live = null
                                // 돌리는 손잡이를 톡 누르면 바로 선다
                                if (action.handle == TURN && target != null) { model.replaceElement(pageId, target, target.copy(angle = 0f)); writing = null; gesture = null; continue }
                                val box = target?.takeIf { it.type == BlockType.TEXT }?.let { e -> tickAt(e.text, textRows[e.id].orEmpty().flatten(), transform.x(change.position.x), transform.y(change.position.y)) }
                                if (box != null) {
                                    // 네모를 누르면 글자판 없이 체크만 바뀐다
                                    model.type(target.id, kr.ocrnote.core.note.Typed(box, Formatting.read(target.formatting, target.text.length), model.editing?.takeIf { it.id == target.id }?.value?.selection?.end ?: 0, null))
                                    writing = null; gesture = null
                                    continue
                                }
                                if (model.ink.text && target?.type == BlockType.IMAGE) { focus.clearFocus(); model.editing = null }
                                else if (model.ink.text) {
                                    val body = model.document?.sheets?.find { it.page.id == pageId }?.let(model::bodyOf)
                                    if (target != null && target.id != body?.id && target.type == BlockType.TEXT) { model.selected = target.id; model.editing = NotesModel.TextEdit(target.id, change.position - Offset(transform.screen(target.x), transform.screen(target.y))) }
                                    else model.write(pageId, body?.takeIf { target?.id == it.id }?.let { change.position - Offset(transform.screen(it.x), transform.screen(it.y)) })
                                    writing = null; gesture = null
                                    continue
                                }
                                if (target?.recordingId != null && model.player.open) model.player.playAt(target.recordingId, target.recordingMs)
                                model.selected = target?.id
                                if (action.handle != null && target?.type == BlockType.TEXT) {
                                    val origin = Offset(transform.screen(target.x), transform.screen(target.y))
                                    model.editing = NotesModel.TextEdit(target.id, action.down.position - origin)
                                }
                            }
                        }
                        val session = live
                        if (session != null && !interrupted) {
                            val pressure = if (change.isPen()) change.pressure.coerceIn(0f, 1f) else .5f
                            val matched = axes?.takeIf { change.isPen() && it.id == androidPenId && it.time == change.uptimeMillis }
                            val tilt = matched?.tilt ?: session.tip?.tilt ?: 0f
                            change.forEachMoveSample { index, past ->
                                val sample = matched?.history?.getOrNull(index)?.takeIf { it.time == past.uptimeMillis }
                                session.add(transform, past.position, sample?.pressure ?: pressure, past.uptimeMillis,
                                    sample?.tilt ?: tilt)
                            }
                            if (change.pressed || change.position != change.previousPosition || session.frontBuffered) {
                                val stationaryUp = !change.pressed && change.position == change.previousPosition
                                val last = session.tip?.takeIf { stationaryUp }
                                session.add(transform, change.position, last?.pressure ?: pressure, change.uptimeMillis,
                                    last?.tilt ?: tilt, ending = !change.pressed)
                            }
                            if (!change.pressed) session.finish(model,
                                if (session.brush.tool != InkTool.PEN) textRows.values.flatten() else emptyList())
                        }
                        if (!change.pressed || interrupted) {
                            live = null
                            moving = null
                            turning = null
                            gesture = null
                            writing = null
                        }
                    }
                }
            } finally {
                live = null
                pressed = null
                moving = null; turning = null; model.twisting = false
            }
        }
    }

    // At 5x zoom a page-sized front buffer can exceed the GPU texture limit.
    // Move a window-sized surface with the viewport and translate page coordinates once on down.
    @Composable
    private fun BoxScope.FrontBuffer(calligraphy: Boolean, now: Boolean) {
        val host = LocalView.current
        var offset by remember { mutableStateOf(IntOffset.Zero) }
        val modifier = Modifier.matchParentSize().zIndex(-1f)
            .onGloballyPositioned { offset = (-it.positionInRoot()).round() }
            .layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val child = measurable.measure(Constraints.fixed(
                    minOf(width, host.rootView.width.coerceAtLeast(1)), minOf(height, host.rootView.height.coerceAtLeast(1))))
                layout(width, height) {
                    bufferOrigin = IntOffset(offset.x.coerceIn(0, width - child.width),
                        offset.y.coerceIn(0, height - child.height))
                    child.place(bufferOrigin)
                }
            }
        var round by remember { mutableIntStateOf(0) }
        key(round) {
            AndroidView(modifier = modifier, factory = { context ->
                InProgressStrokesView(context).also { surface = PenSurface(it) { round++ } }
            }, onRelease = { if (surface?.view === it) { surface?.release(); surface = null } })
            // 쓰던 사람이 바로 이어 쓰므로 새 층은 펜이 다시 다가오기를 기다리지 않고 데워 둔다
            if (round > 0 || near) LaunchedEffect(Unit) { surface?.warm() }
        }
        // 붓만 미리 불러온다. 앞 버퍼까지 만들면 노트를 펴 놓은 내내 매 프레임 깨어 있어서, 그것은 펜이 가까이 올 때 만든다
        if (now) LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kr.ocrnote.warmPens() } }
        // 화면 크기 버퍼를 하나 더 쓰므로 서예펜을 고른 동안에만 만든다.
        if (calligraphy && Build.VERSION.SDK_INT >= 29) AndroidView(modifier = modifier, factory = { context ->
            SurfaceView(context).also { chisel = ChiselSurface(it) }
        }, onRelease = { view ->
            chisel?.takeIf { it.view === view }?.let { it.release(); chisel = null }
        })
    }

    @Composable
    fun Content(scope: BoxScope, model: NotesModel, original: Sheet, scale: PageScale, picked: Picked?, interactive: Boolean, review: TapeReview? = null, /** 펜 단추로 지울 수 있다 */ rubs: Boolean = interactive, element: @Composable (Element) -> Unit) = with(scope) {
        val current = live
        if (current?.recognize == true) LaunchedEffect(current) {
            snapshotFlow { current.anchor }.collectLatest { anchor ->
                delay(800)
                if (anchor == current.anchor) current.straighten()
            }
        }
        val down = interactive && current != null && !current.selecting
        if (down) DisposableEffect(Unit) { model.penDown = true; onDispose { model.penDown = false } }
        val holding = pressed
        val view = LocalView.current
        val hold = androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis
        if (holding != null) LaunchedEffect(holding) {
            delay(hold)
            live = null
            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            model.tapeMenu = holding.pageId to holding.tapeId
        }
        val preview = current?.preview
        val spun = model.spinning?.takeIf { it.pageId == original.page.id }
        val drag = moving
        val shaped = model.tapeShown
        val drafted = model.tables.draft?.takeIf { it.pageId == original.page.id }
        val carry = drafted?.carry ?: model.board?.carried?.takeIf { it.isNotEmpty() }
        val sheet = when {
            drafted != null && drafted.ink.isNotEmpty() -> { val by = drafted.ink.associateBy { it.id }; original.copy(strokes = original.strokes.map { by[it.id] ?: it }, elements = original.elements.map { if (it.id == drafted.element.id) drafted.element else it }) }
            drafted != null -> original.copy(elements = original.elements.map { if (it.id == drafted.element.id) drafted.element else it })
            drag != null -> original.copy(elements = original.elements.map { if (it.id == drag.id) drag else it })
            spun != null -> original.replacePicked(spun.before, spun.after)
            preview != null && picked != null -> original.replacePicked(picked, preview)
            shaped != null && original.strokes.any { it.id == shaped.id } -> original.copy(strokes = original.strokes.map { if (it.id == shaped.id) shaped else it })
            else -> original
        }
        val holds = interactive || rubs
        val cache = remember(original.page.id, holds) { if (holds) model.traces.of(original.page.id) else model.traces.peek(original.page.id) ?: TraceCache() }
        val rubbing = current?.erase == true
        val drawn = remember(sheet.strokes, cache, current == null) { cache.carved.resolve(sheet.strokes, current == null) }
        val strokes = if (rubbing) current?.shown ?: drawn else current?.changed ?: drawn
        val mask = plate?.takeIf { rubbing || current != null && it.done || it.fits(sheet.strokes, drawn) }
        if (current == null && mask == null) SideEffect { plate = null; cache.carved.settle() }
        if (current == null && mask != null) LaunchedEffect(mask) { delay(700); cache.carved.settle(); plate = null }
        val ids = remember(strokes) { strokes.mapTo(hashSetOf()) { it.id } }
        val visible = remember(strokes, sheet.layers) {
            val layers = sheet.layers.filter { it.visible }.mapTo(hashSetOf()) { it.id }
            strokes.filter { it.layerId in layers }.associateBy { it.id }
        }
        SideEffect {
            if (holds && current?.erase != true) cache.retain(ids)
            surface?.reconcile(visible)
            if (Build.VERSION.SDK_INT >= 29) chisel?.reconcile(visible.keys)
        }
        // 지우는 동안 잘린 조각의 모양을 뒤에서 만들어 둔다. 손을 뗄 때 한꺼번에 만들면 멈칫한다
        if (current?.erase == true && !current.whole) LaunchedEffect(current) {
            var was = emptyMap<String, Stroke>()
            while (true) {
                delay(60)
                val now = current.shown?.takeIf { it.size < 4000 } ?: continue
                was = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    // 방금 또 잘릴 수 있는 것은 두고, 그대로인 것만 만든다
                    cache.warm(now.filter { was[it.id] === it }) { true }; now.associateBy { it.id }
                }
            }
        }
        if (interactive) GuideWork(guide, model, original.page.id, current != null) { current?.takeIf { !it.erase && !it.selecting && it.brush.tool == InkTool.PEN }?.samples?.firstOrNull() }
        val dims = model.player.takeIf { it.open }?.let { player -> player::dims }
        val compare = model.comparing[sheet.page.id] == true
        if (sheet.marks.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
            onPaper(scale) { drawContext.canvas.nativeCanvas.drawMarks(sheet.page, sheet.marks) }
        }
        for (layer in sheet.layers.filter { it.visible || (compare && it.hiddenForRetry) }) key(layer.id) {
            Box(Modifier.matchParentSize().alpha(if (layer.hiddenForRetry) .42f else 1f)) {
                if (interactive && layer.id == original.activeId) GuideLines(guide, model.ink, original, scale)
                val groups = remember(sheet.elements, strokes, layer.id) { sheet.drawGroups(layer.id, strokes) }
                val hole = mask?.takeIf { layer.id == original.activeId }
                val active = current?.takeIf { it.sheet.activeId == layer.id && !it.erase && !it.selecting }
                for (group in groups) {
                    val last = if (group.picture == null) active else null
                    Vectors(group.markers, cache, surface, chisel, scale, dims, last?.takeIf { it.brush.tool == InkTool.HIGHLIGHTER }, carry = carry, carved = cache.carved)
                    val pens = group.pens
                    var cursor = 0
                    for (entry in group.texts) {
                        val from = cursor
                        while (cursor < pens.size && pens[cursor].z < entry.z) cursor++
                        Vectors(pens.subList(from, cursor), cache, surface, chisel, scale, dims, shift = guide::shift, carry = carry, carved = cache.carved, mask = hole)
                        key(entry.id) { element(entry) }
                    }
                    Vectors(pens.subList(cursor, pens.size), cache, surface, chisel, scale, dims, last?.takeIf { it.brush.tool == InkTool.PEN }, guide::shift, carry, cache.carved, hole)
                    group.picture?.let { image -> key(image.id) { element(image) } }
                }
            }
        }
        val still = remember(sheet.strokes, sheet.layers) { sheet.tapes() }; val tapes = current?.torn ?: still
        // 콕 누르면 오른쪽부터 말려 올라가고 다시 누르면 덮인다. 1이 덮인 상태다
        val shut = remember(sheet.page.id) { mutableMapOf<String, Animatable<Float, AnimationVector1D>>() }
        for (tape in tapes) key(tape.id) {
            val open = if (review == null) model.openedTapes[tape.id] == true else review.revealed && tape.id == review.id
            val roll = remember { shut.getOrPut(tape.id) { Animatable(if (open) 0f else 1f) } }
            LaunchedEffect(open) { roll.animateTo(if (open) 0f else 1f, tween(300)) }
        }
        Vectors(tapes, cache, surface, chisel, scale, dims, current?.takeIf { !it.erase && !it.selecting && it.brush.tool == InkTool.TAPE }, carry = carry) { shut[it]?.value ?: 1f }
        // 같은 쪽의 다른 가리개는 닫아 두고 이번 문제만 표시한다.
        review?.let { target -> tapes.find { it.id == target.id } }?.let { target ->
            Canvas(Modifier.matchParentSize()) {
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = PaperColors.selection.toArgb()
                    strokeWidth = scale.points(2.dp.toPx())
                }
                onPaper(scale) {
                    drawContext.canvas.nativeCanvas.drawPath(cache.get(target).tape?.edge ?: cache.get(target).path, border)
                }
            }
        }
        if (interactive && LocalFrontBuffer.current && LocalView.current.isHardwareAccelerated) {
            // 쪽이 넘어가는 중에 만들면 화면이 멈칫한다. 멈춘 뒤나 펜이 다가올 때 만든다
            val flowing = LocalFlowing.current
            var set by remember { mutableStateOf(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { !flowing() }) }
            if (!set) LaunchedEffect(Unit) { snapshotFlow { flowing() }.collectLatest { if (!it) { delay(200); set = true } } }
            // 보는 쪽이 바뀔 때 화면의 쪽이 모두 다시 짜이지 않게, 답이 달라진 쪽만 안다
            val now by remember(model, original.page.id) { derivedStateOf { model.document?.sheets?.getOrNull(model.current)?.page?.id == original.page.id } }
            if (set || near) FrontBuffer(model.ink.brush.activeNib.outlined, now)
        }
        val picture = (drag ?: spun?.after?.elements?.singleOrNull() ?: picked?.elements?.singleOrNull())?.takeIf { it.type == BlockType.IMAGE && it.id == model.selected && !model.ink.lasso }
        val one = picture != null
        val held = drag?.takeIf { it.type == BlockType.IMAGE }?.id
        DisposableEffect(held) { if (held != null) model.handling = held; onDispose { if (held != null) model.handling = null } }
        if (picture != null) TiltFrame(picture.tilt, original.page, scale, turning)
        if (picked != null || current?.selecting == true) Canvas(Modifier.matchParentSize()) {
            val color = PaperColors.selection
            val weight = scale.points(1.5.dp.toPx())
            onPaper(scale) {
                if (current?.selecting == true && current.handle == null && current.tip != null) {
                    drawContext.canvas.nativeCanvas.drawPath(current.loop, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = weight
                        this.color = color.toArgb()
                    })
                }
                if (!one) (drag?.box ?: (spun?.after ?: preview ?: picked)?.bounds)?.let { box ->
                    drawRect(color, Offset(box.x, box.y), androidx.compose.ui.geometry.Size(box.w, box.h),
                        style = Outline(weight, pathEffect = PathEffect.dashPathEffect(floatArrayOf(weight * 4, weight * 2))))
                    for (corner in box.corners()) {
                        val pos = Offset(corner.x, corner.y)
                        drawCircle(color, weight * 3.5f, pos)
                        drawCircle(PaperColors.sheet, weight * 2.3f, pos)
                    }
                }
            }
        }
        if (interactive && model.ink.shapes) strokes.find {
            it.id == model.ink.shapeId && it.layerId == sheet.activeId && it.id in visible
        }?.let { line ->
            Canvas(Modifier.matchParentSize()) {
                val points = line.points.editable()
                val handles = points.grips(scale.points(32.dp.toPx())).map { Offset(scale.sx(it.x),scale.sy(it.y)) }
                val color = PaperColors.selection
                if (handles.size == 5) {
                    for (i in 0..3) drawLine(color,handles[i],handles[(i+1)%4],1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(),4.dp.toPx())))
                    drawLine(color,(handles[0]+handles[1])/2f,handles.last(),1.dp.toPx())
                }
                for (pos in handles) {
                    drawCircle(color,7.dp.toPx(),pos)
                    drawCircle(PaperColors.sheet,4.5.dp.toPx(),pos)
                }
            }
        }
        if (interactive) LaserOverlay(model.ink.laserBoard, sheet.page.id, scale)
        // 펜 단추를 누르면 닿기 전에도 지울 자리를 보인다
        val button = LocalHover.current
        if (rubs && button != null && current == null && model.ink.penButton.erases) {
            val here = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
            Canvas(Modifier.matchParentSize().onGloballyPositioned { here[0] = it }) {
                val at = button.air?.let { p -> here[0]?.takeIf { it.isAttached }?.windowToLocal(p) } ?: return@Canvas
                if (at.x in 0f..size.width && at.y in 0f..size.height) {
                    drawCircle(PaperColors.selection.copy(alpha = .12f), scale.screen(model.ink.radius), at)
                    drawCircle(PaperColors.selection, scale.screen(model.ink.radius), at, style = Outline(1.5.dp.toPx()))
                }
            }
        }
        // 동그라미만 옮긴다. 쪽을 통째로 다시 그리지 않는다
        if (current?.erase == true) Box(Modifier.matchParentSize()) {
            val side = kotlin.math.ceil(scale.screen(current.radius) * 2).toInt() + 8
            Canvas(Modifier.layout { m, _ -> val p = m.measure(Constraints.fixed(side, side)); layout(0, 0) {
                current.tip?.let { p.placeWithLayer((scale.sx(it.x) - side / 2f).roundToInt(), (scale.sy(it.y) - side / 2f).roundToInt()) } } }) {
                drawCircle(PaperColors.selection, scale.screen(current.radius), style = Outline(1.dp.toPx()))
            }
        }
    }
}

/** 종이의 치수로 그린다 */
internal inline fun androidx.compose.ui.graphics.drawscope.DrawScope.onPaper(s: PageScale, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) =
    withTransform({ if (s.ox != 0f || s.oy != 0f) translate(s.ox, s.oy); scale(s.pixelsPerPoint, s.pixelsPerPoint, Offset.Zero) }, block)

/** 이어 쓴 획 몇 개. [id]는 획이 바뀌어도 그대로다 */
internal class Bundle(val id: Int, val lines: List<Stroke>) {
    val weight = lines.sumOf { it.load }
    /** 따로 그려 둘 만큼 무거운가. 바탕과 섞이는 형광펜은 색이 달라져서, 도형은 점 밖까지 그려져서 뺀다 */
    val heavy = weight > 150 && lines.none { it.points.samples.isEmpty() || it.tool != InkTool.TAPE && (it.flatMark || it.points.nib == null || it.points.figure != null) }
    /** 획의 굵기까지 넉넉히 담는 네모 */
    val box by lazy { lines.map { if (it.tool == InkTool.TAPE) it.points.tapeAround(it.width).let { b -> PaperBox(b.x - 12, b.y - 12, b.w + 24, b.h + 24) } else inkBounds(it.points.samples, it.width * 4 + 8) }.let { b ->
        val x = b.minOf { it.x }; val y = b.minOf { it.y }; PaperBox(x, y, b.maxOf { it.x + it.w } - x, b.maxOf { it.y + it.h } - y) } }
}
/** 그리는 데 드는 품. 가리개는 무늬와 그림자 때문에 한 장으로도 무겁다 */
private val Stroke.load get() = if (tool == InkTool.TAPE) Bundles.FULL else points.samples.size * if (points.nib?.outlined == true) 4 else 1

/**
 * 쪽의 획을 차례대로 작은 묶음으로 나눈다. 쓰거나 지우면 그 획이 든 묶음만 바뀌고
 * 나머지는 같은 묶음을 돌려줘서 다시 그리지 않는다. 겹친 차례는 늘 그대로다.
 */
internal class Bundles {
    private var last: List<Stroke>? = null
    private var made = emptyList<Bundle>()
    private var count = 0
    fun of(lines: List<Stroke>): List<Bundle> {
        if (lines === last) return made
        val home = HashMap<String, Int>(); made.forEachIndexed { i, b -> for (l in b.lines) home[l.id] = i }
        val next = List(made.size) { ArrayList<Stroke>() }.toMutableList()
        var at = 0
        for (line in lines) {
            val was = home[line.id]
            if (was != null) at = maxOf(at, was)
            else if (next.isEmpty() || at == next.lastIndex && next[at].let { it.size >= SIZE || it.sumOf { l -> l.load } + line.load > FULL }) { next += ArrayList<Stroke>(); at = next.lastIndex }
            next[at] += line
        }
        made = next.flatMapIndexed { i, list ->
            val old = made.getOrNull(i)
            when {
                list.isEmpty() -> emptyList()
                old != null && old.lines.size == list.size && list.indices.all { old.lines[it] === list[it] } -> listOf(old)
                list.size > 1 && (list.size > SIZE * 2 || list.sumOf { it.load } > FULL * 2) -> split(list).mapIndexed { k, l -> Bundle(if (k == 0) old?.id ?: count++ else count++, l) }
                else -> listOf(Bundle(old?.id ?: count++, list))
            }
        }
        last = lines
        return made
    }
    private fun split(list: List<Stroke>): List<List<Stroke>> {
        val out = ArrayList<ArrayList<Stroke>>(); var sum = 0
        for (l in list) { if (out.isEmpty() || out.last().size >= SIZE || sum + l.load > FULL) { out += ArrayList<Stroke>(); sum = 0 }; out.last() += l; sum += l.load }
        return out
    }
    companion object { const val SIZE = 16; const val FULL = 2400 }
}

/** 한 묶음. [spot](화면 픽셀)이 있으면 그 자리에 그린 그림을 기억해 두고 옮기기만 한다 */
@Composable
private fun BoxScope.BundleInk(bundle: Bundle, spot: androidx.compose.ui.unit.IntRect?, transform: PageScale, shift: ((String) -> Float)?,
    draw: androidx.compose.ui.graphics.drawscope.DrawScope.(List<Stroke>) -> Unit) {
    if (spot == null) return Canvas(Modifier.matchParentSize().graphicsLayer {}) { onPaper(transform) { draw(bundle.lines) } }
    Box(Modifier.matchParentSize()) {
        Canvas(Modifier.layout { m, _ -> val p = m.measure(Constraints.fixed(spot.width, spot.height)); layout(0, 0) { p.place(spot.left, spot.top) } }.graphicsLayer {
            // 미끄러지는 동안에는 네모 밖으로 나갈 수 있다
            val still = shift == null || bundle.lines.none { shift(it.id) != 0f }
            compositingStrategy = if (still) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto
        }) { onPaper(transform.copy(ox = transform.ox - spot.left, oy = transform.oy - spot.top)) { draw(bundle.lines) } }
    }
}

/** 지우개가 지나간 칸들. 새로 닿은 칸만 다시 그린다 */
@Composable
private fun BoxScope.Holes(plate: Plate, transform: PageScale) {
    for (tile in plate.tiles.values.toList()) key(tile.x, tile.y) {
        val left = kotlin.math.floor(transform.sx(tile.x)).toInt(); val top = kotlin.math.floor(transform.sy(tile.y)).toInt()
        val right = kotlin.math.floor(transform.sx(tile.x + Plate.SIDE)).toInt(); val bottom = kotlin.math.floor(transform.sy(tile.y + Plate.SIDE)).toInt()
        Box(Modifier.matchParentSize()) {
            Canvas(Modifier.layout { m, _ -> val p = m.measure(Constraints.fixed(right - left, bottom - top)); layout(0, 0) { p.place(left, top) } }.graphicsLayer { clip = true }) {
                tile.turn.intValue
                onPaper(transform.copy(ox = transform.ox - left, oy = transform.oy - top)) { for ((_, rubbed) in tile.passes) rubbed.clear(drawContext.canvas.nativeCanvas) }
            }
        }
    }
}

@Composable
private fun BoxScope.Vectors(lines: List<Stroke>, cache: TraceCache, surface: PenSurface?, chisel: ChiselSurface?,
    transform: PageScale,
    dims: ((Stroke) -> Boolean)?, live: Session? = null, shift: ((String) -> Float)? = null, carry: Map<String, Offset>? = null, carved: Carved? = null, mask: Plate? = null, shut: (String) -> Float = { 1f }) {
    // Robolectric's recording canvas cannot compile Ink's mesh shader.
    val softwarePreview = !LocalFrontBuffer.current
    val renderer = remember(softwarePreview) {
        @Suppress("RestrictedApi")
        if (softwarePreview) CanvasStrokeRenderer.create(forcePathRendering = true)
        else CanvasStrokeRenderer.create()
    }
    val matrix = remember(transform.pixelsPerPoint) {
        Matrix().apply { setScale(transform.pixelsPerPoint, transform.pixelsPerPoint) }
    }
    val draw: androidx.compose.ui.graphics.drawscope.DrawScope.(List<Stroke>) -> Unit = { list ->
        for (line in list) {
            val canvas = drawContext.canvas.nativeCanvas
            // 재생 중에는 아직 쓰지 않은 시점의 획을 흐리게 한다.
            val faded = dims?.invoke(line) == true
            if (faded) canvas.saveLayerAlpha(null, DIM_ALPHA)
            val down = shift?.invoke(line.id) ?: 0f
            val by = carry?.get(line.id) ?: Offset.Zero; val moved = down != 0f || by != Offset.Zero
            if (moved) { canvas.save(); canvas.translate(by.x, by.y + down) }
            val covered = if (line.tool == InkTool.TAPE) shut(line.id) else 1f
            if (covered < 1f) cache.get(line).tape?.draw(canvas, covered)
            else if (carved != null) carved.draw(canvas, line) { if (surface == null) cache.get(line).draw(canvas, renderer, matrix) else surface.draw(line) { cache.get(line, it).draw(canvas, renderer, matrix) } }
            else if (surface == null) cache.get(line).draw(canvas, renderer, matrix)
            else surface.draw(line) { cache.get(line, it).draw(canvas, renderer, matrix) }
            if (Build.VERSION.SDK_INT >= 29) chisel?.drawn(line.id)
            if (moved) canvas.restore()
            if (faded) canvas.restore()
        }
    }
    val bundles = remember { Bundles() }
    val split = if (dims != null || carry != null || lines.isEmpty()) emptyList() else bundles.of(lines)
    // 비운 자리는 글씨만 비워야 하므로 글씨를 한 장으로 겹친 위에서 비운다. 화면은 달라진 칸만 다시 그리므로 그만큼만 겹친다
    Box(if (mask == null) Modifier.matchParentSize() else Modifier.matchParentSize().drawWithContent {
        val canvas = drawContext.canvas.nativeCanvas; val layer = canvas.saveLayer(null, null); drawContent(); canvas.restoreToCount(layer)
    }) {
        if (dims != null || carry != null) Canvas(Modifier.matchParentSize()) { onPaper(transform) { draw(lines) } }
        else if (lines.isNotEmpty()) {
            // 크기를 바꾸는 중에는 그림을 매번 새로 만들게 되므로 기억하지 않는다
            val first = remember { transform }
            var calm by remember(transform) { mutableStateOf(transform == first) }
            if (!calm) LaunchedEffect(transform) { delay(250); calm = true }
            // 한 쪽에서 기억해 두는 그림은 모두 합쳐 화면 넷 만큼까지다. 한 점에 4바이트다
            val screen = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics
            var room = 4f * screen.widthPixels * screen.heightPixels
            for (bundle in split) key(bundle.id) {
                val spot = if (calm && bundle.heavy) bundle.box.let { b ->
                    val x = kotlin.math.floor(transform.sx(b.x)).toInt(); val y = kotlin.math.floor(transform.sy(b.y)).toInt()
                    androidx.compose.ui.unit.IntRect(x, y, kotlin.math.ceil(transform.sx(b.x + b.w)).toInt(), kotlin.math.ceil(transform.sy(b.y + b.h)).toInt())
                }.takeIf { it.width in 1..8192 && it.height in 1..8192 && it.width.toFloat() * it.height <= room } else null
                if (spot != null) room -= spot.width.toFloat() * spot.height
                BundleInk(bundle, spot, transform, shift, draw)
            }
        }
        if (mask != null) Holes(mask, transform)
    }
    // 가리개와 형광펜은 긋는 줄의 둘레만 다시 그린다. 쪽 전체를 그리면 아래 쌓인 것까지 매번 다시 겹친다
    val near = live != null && (live.brush.tool == InkTool.TAPE || live.brush.tool == InkTool.HIGHLIGHTER)
    val strip = remember(live) { mutableStateOf(IntOffset.Zero) }
    if (live != null && !live.frontBuffered && !live.editingShape) Canvas(if (!near) Modifier.matchParentSize() else Modifier.matchParentSize().layout { m, all ->
        live.tip; val reach = live.brush.width * 2 + 80
        val top = live.samples.minOfOrNull { it.y }?.let { transform.sy(it - reach).roundToInt().coerceIn(0, all.maxHeight) } ?: 0
        val bottom = live.samples.maxOfOrNull { it.y }?.let { transform.sy(it + reach).roundToInt().coerceIn(top, all.maxHeight) } ?: all.maxHeight
        strip.value = IntOffset(0, top)
        val p = m.measure(Constraints.fixed(all.maxWidth, bottom - top)); layout(all.maxWidth, all.maxHeight) { p.place(0, top) }
    }.graphicsLayer {}) {
        if (live.tip != null) onPaper(transform.copy(oy = transform.oy - strip.value.y)) {
            for (trace in live.traces) trace.draw(drawContext.canvas.nativeCanvas, renderer, matrix)
            live.previewDrawn()
        }
    }
}

// A batched MOVE can overlap an already delivered event. Never replay the overlap
// or attach history to DOWN/UP, including when Android reuses a pointer ID.
private inline fun PointerInputChange.forEachMoveSample(block: (Int, HistoricalChange) -> Unit) {
    if (!previousPressed || !pressed) return
    var after = previousUptimeMillis
    historical.forEachIndexed { index, past ->
        if (past.uptimeMillis > after && past.uptimeMillis < uptimeMillis) {
            block(index, past)
            after = past.uptimeMillis
        }
    }
}

internal fun PointerInputChange.isPen() = type == PointerType.Stylus || type == PointerType.Eraser

internal fun android.graphics.Canvas.drawMarkers(sheet: Sheet) {
    val renderer = CanvasStrokeRenderer.create()
    val transform = Matrix()
    for (stroke in sheet.strokes) {
        if (stroke.tool != InkTool.HIGHLIGHTER || sheet.layers.none { it.id == stroke.layerId && it.visible }) continue
        stroke.trace().draw(this, renderer, transform)
    }
}
