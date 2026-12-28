package kr.ocrnote

import android.graphics.Matrix
import androidx.compose.runtime.mutableStateOf
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.strokes.Stroke as InkStroke
import androidx.compose.ui.unit.IntOffset
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.*
import androidx.ink.brush.BrushBehavior.Source
import androidx.ink.brush.BrushBehavior.Target
import androidx.ink.geometry.MutableVec
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import kr.ocrnote.core.note.*
import kr.ocrnote.data.Stroke

internal const val HIGHLIGHT_ALPHA = 105
/** 형광펜의 진하기는 색의 투명도 자리에 적는다. 전에 칠한 것은 255라서 처음 진하기로 보인다 */
internal fun markerAlpha(color: Int) = (color ushr 24).let { if (it == 255 || it == 0) HIGHLIGHT_ALPHA else it }
private const val PRESSURE_BLEND = .5f

internal fun Nib.inkColor(color: Int) =
    when (this) {
        Nib.SIGN, Nib.PAINT -> (color and 0xffffff) or (alpha shl 24)
        // 형광펜은 불투명으로 그린 뒤 한 획 단위로 한 번만 반투명 처리한다(HIGHLIGHT_ALPHA).
        Nib.HIGHLIGHT -> color or (255 shl 24)
        else -> color
    }

// Ink 1.0.0 exposes custom tips only as an experimental library-group API.
// Keep the version pinned and verify the sample sheet before upgrades.
@Suppress("RestrictedApi")
@OptIn(ExperimentalInkCustomBrushApi::class)
private fun Nib.family(smoothing: Int): BrushFamily {
    val effects = buildList {
        fun size(source: Source, end: Float, from: Float, to: Float) {
            add(BrushBehavior(source, Target.SIZE_MULTIPLIER, 0f, end, from, to))
        }
        size(Source.NORMALIZED_PRESSURE, 1f, 0f, 2.5f)
        if (startSize != 1f) size(Source.DISTANCE_TRAVELED_IN_MULTIPLES_OF_BRUSH_SIZE, startLength, startSize, 1f)
        if (taper < 1f) size(Source.DISTANCE_REMAINING_IN_MULTIPLES_OF_BRUSH_SIZE, endLength, taper, 1f)
    }
    val tip = when (this) {
        Nib.FOUNTAIN -> BrushTip(scaleY = .55f, rotationDegrees = -35f, cornerRounding = .65f, behaviors = effects)
        Nib.HIGHLIGHT -> BrushTip(scaleX = .58f, cornerRounding = .5f, behaviors = effects)
        Nib.MARKER -> BrushTip(scaleX = .38f, cornerRounding = .1f, rotationDegrees = 25f, behaviors = effects)
        Nib.SIGN -> BrushTip(cornerRounding = .6f, behaviors = effects)
        else -> BrushTip(behaviors = effects)
    }
    // Ink 1.0.0 uses the outline renderer for DISCARD on both live and finished ink.
    // Avoid packed GPU mesh precision artifacts, and never darken where one stroke covers itself.
    // The highlighter is instead merged into one translucent layer per stroke (Trace.draw).
    val overlap = if (this == Nib.HIGHLIGHT) SelfOverlap.ANY else SelfOverlap.DISCARD
    return BrushFamily(tip, paint = BrushPaint(selfOverlap = overlap),
        inputModel = BrushFamily.SlidingWindowModel(5L + smoothing / 3, 240))
}

private val families = android.util.LruCache<Pair<Nib, Int>, BrushFamily>(32)

private fun Nib.pen(width: Float, color: Int, smoothing: Int): Brush {
    val key = this to smoothing
    val family = families.get(key) ?: family(smoothing).also { families.put(key, it) }
    return Brush.createWithColorIntArgb(family, inkColor(color), width * scale, minOf(.04f, width * .04f))
}

/** 획을 만드는 라이브러리와 붓을 미리 불러온다. 앱을 켜고 한 번이면 된다 */
internal fun warmPens() {
    if (!warmedPens.compareAndSet(false, true)) return
    runCatching {
        for (nib in Nib.entries) if (!nib.outlined) {
            val inputs = PenInputs(nib, 50)
            InkStroke(nib.pen(2f, 0xff000000.toInt(), 0), MutableStrokeInputBatch().apply { for (i in 0..3) add(inputs.input(InkPoint(i * 3f, 0f, .5f, 4))) })
        }
    }
}
private val warmedPens = java.util.concurrent.atomic.AtomicBoolean()

internal class PenInputs(private val nib: Nib, private val sensitivity: Int) {
    private var elapsed = 0L
    private var anchor: InkPoint? = null
    private var held = 1f
    private var pressed = -1f
    fun input(p: InkPoint, prediction: Boolean = false, out: StrokeInput = StrokeInput()): StrokeInput {
        val time = elapsed + p.dt.coerceAtLeast(1)
        if (!prediction) elapsed = time
        // Direction/speed need the previous sample; keep the last value over tiny moves.
        val from = anchor
        val dynamics = if (from == null) held else nib.dynamics(from, p.copy(dt = p.dt.coerceAtLeast(1)), held)
        if (!prediction) {
            held = dynamics
            if (from == null || kotlin.math.hypot(p.x - from.x, p.y - from.y) >= Nib.MIN_DIRECTION) anchor = p
        }
        // Blend with the previous width so one noisy sample cannot make a stripe.
        val target = nib.normalized(p, sensitivity, time, dynamics)
        val blended = if (pressed < 0) target else pressed + (target - pressed) * PRESSURE_BLEND
        if (!prediction) pressed = blended
        return out.apply {
            update(p.x, p.y, time, InputToolType.STYLUS, pressure = blended, tiltRadians = p.tilt)
        }
    }
}

// Ink may deliver several pen-ups together, even after an undo or a layer change.
internal class StrokeHandoff<T>(targets: Collection<String>, private val remove: () -> Unit) {
    private val remaining = targets.toMutableSet()
    private val result = mutableStateOf<T?>(null)
    private val finished get() = result.value
    private var removed = false

    fun finish(value: T) {
        result.value = value
        releaseIfReady()
    }

    fun draw(id: String, render: (T) -> Unit) {
        val stroke = finished ?: return
        render(stroke)
        retire(id)
    }

    fun retire(id: String) {
        if (remaining.remove(id)) releaseIfReady()
    }

    private fun releaseIfReady() {
        if (!removed && remaining.isEmpty() && finished != null) {
            removed = true
            remove()
        }
    }
}

/**
 * 젖은 획을 띄우는 층이 막혔는지 본다. Ink는 획을 넘긴 뒤 0.5초쯤 다음 넘김을 멈추는데, 그 사이 층의 크기가 바뀌면
 * 멈춤이 풀리지 않는다. 그러면 그 뒤에 쓴 글씨가 모두 층에 남아, 지워도 보이고 쪽을 밀면 종이 밖까지 따라 나온다.
 */
internal class WetWatch {
    private var open = false
    private var waiting = 0
    private var first = 0L
    private var lifted = 0L
    private var handed: Long? = null
    private var doubted: Long? = null
    /** 막혔을지 모른다. 새 층을 만들 때까지 보통 그리기로 쓴다 */
    val doubtful get() = doubted != null

    fun begin() { open = true }
    fun cancel() { open = false }
    fun lift(now: Long) { open = false; if (waiting++ == 0) first = now; lifted = now }
    fun handed(now: Long, count: Int) { waiting = maxOf(0, waiting - count); first = now; handed = now }
    fun resized(now: Long) { if (doubted != null || waiting > 0 || handed?.let { now - it < SETTLE } == true) doubted = now }
    /** 층을 새로 만들 때다. 쓰는 중에는 건드리지 않는다 */
    fun due(now: Long) = !open && (doubted?.let { now - it >= CALM } == true || waiting > 0 && (now - lifted >= STUCK || now - first >= LONG))

    companion object { const val SETTLE = 1500L; const val CALM = 150L; const val STUCK = 1200L; const val LONG = 5000L }
}

internal class PenSurface(val view: InProgressStrokesView, /** 막힌 층을 버리고 새로 만든다 */ private val renew: () -> Unit = {}) : InProgressStrokesFinishedListener {
    private val waiting = mutableMapOf<InProgressStrokeId, StrokeHandoff<InkStroke>>()
    private val targets = mutableMapOf<String, Pair<Stroke, StrokeHandoff<InkStroke>>>()

    private val watch = WetWatch()
    private var gone = false
    private val now get() = android.os.SystemClock.uptimeMillis()
    private val check = Runnable { if (!gone && watch.due(now)) { gone = true; renew() } }

    init {
        view.addFinishedStrokesListener(this)
        view.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) { watch.resized(now); if (watch.doubtful) view.postDelayed(check, WetWatch.CALM + 10) }
        }
    }

    fun begin() = watch.begin()
    fun cancel() { watch.cancel(); if (watch.doubtful) view.postDelayed(check, WetWatch.CALM + 10) }
    fun release() { gone = true; view.removeCallbacks(check) }

    private var warmed = 0L
    /** 앞 버퍼를 미리 만든다. 첫 획에서 만들면 그 획의 앞부분이 늦게 보인다 */
    fun warm() {
        if (warmed != 0L || !view.isAttachedToWindow) return
        view.eagerInit()
        warmed = android.os.SystemClock.uptimeMillis()
    }
    /** 막 만들었거나 아직이면 그 획은 보통 그리기로 보인다. 그래서 첫 점부터 빠지지 않는다 */
    val ready get() = !gone && !watch.doubtful && warmed != 0L && android.os.SystemClock.uptimeMillis() - warmed > 300

    fun finish(id: InProgressStrokeId, input: StrokeInput, added: List<Stroke>) {
        val transfer = StrokeHandoff<InkStroke>(added.map { it.id }) {
            view.removeFinishedStrokes(setOf(id))
            added.forEach { targets.remove(it.id) }
        }
        waiting[id] = transfer
        added.forEach { targets[it.id] = it to transfer }
        view.finishStroke(input, id)
        watch.lift(now)
        view.postDelayed(check, WetWatch.CALM + 10)
        view.postDelayed(check, WetWatch.STUCK + 10)
    }

    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, InkStroke>) {
        watch.handed(now, strokes.size)
        strokes.forEach { (id, stroke) -> waiting.remove(id)?.finish(stroke) }
    }

    fun draw(line: Stroke, render: (InkStroke?) -> Unit) {
        val pending = targets[line.id]
        if (pending == null) render(null)
        else pending.second.draw(line.id) { render(if (pending.first == line) it else null) }
    }

    /** 아직 젖은 층에서 넘어오지 않은 획 */
    fun holds(id: String) = id in targets

    fun reconcile(visible: Map<String, Stroke>) {
        // An erased or hidden target no longer needs a visible handoff.
        for ((line, transfer) in targets.values.toList()) {
            if (line.id !in visible) transfer.retire(line.id)
        }
    }
}

// 쓰는 중인 획을 앞 버퍼에 그리는 펜. [samples]는 지금까지의 모든 점이다.
internal interface WetPen {
    fun append(samples: List<InkPoint>, previous: InkPoint?, width: Float, color: Int, smoothing: Int, zoom: Float)
    fun handoff(added: List<Stroke>, samples: List<InkPoint>)
    fun clear()
}

internal class LivePen(private val surface: PenSurface, private val nib: Nib, sensitivity: Int,
    private val origin: IntOffset) : WetPen {
    private val view get() = surface.view
    private val stream = PenInputs(nib, sensitivity)
    private var id: InProgressStrokeId? = null

    override fun append(samples: List<InkPoint>, previous: InkPoint?, width: Float, color: Int, smoothing: Int,
        zoom: Float) {
        val point = samples.last()
        val input = stream.input(point)
        val stroke = id
        if (stroke == null) {
            surface.begin()
            id = view.startStroke(input, nib.pen(width, color, smoothing), Matrix().apply {
                setScale(zoom, zoom)
                postTranslate(-origin.x.toFloat(), -origin.y.toFloat())
            })
        } else {
            val predicted = MutableStrokeInputBatch()
            if (previous != null) point.predictFrom(previous)?.let { predicted.add(stream.input(it, true)) }
            view.addToStroke(MutableStrokeInputBatch().add(input), stroke, predicted)
        }
    }

    override fun handoff(added: List<Stroke>, samples: List<InkPoint>) {
        val stroke = id ?: return
        id = null
        // 저장할 획이 없으면(도형 맞춤) 시간만 조금 지난 끝점으로 닫는다.
        val end = if (added.isEmpty()) samples.last().copy(dt = 1) else samples.last()
        surface.finish(stroke, stream.input(end), added)
    }

    override fun clear() {
        id?.let { view.cancelStroke(it); surface.cancel() }
        id = null
    }
}

// Validate only on a cache miss. A delayed callback can describe a different path
// (e.g. a snapped highlighter), and predictions must never enter the permanent layer.
private fun InkStroke.matches(points: InkPoints, brush: Brush): Boolean {
    if (this.brush != brush || inputs.size != points.samples.size || points.style != LineStyle.SOLID) return false
    val stream = PenInputs(points.nib ?: return false, points.sensitivity)
    val actual = StrokeInput()
    val expected = StrokeInput()
    return points.samples.indices.all { i ->
        inputs.populate(i, actual) == stream.input(points.samples[i], out = expected)
    }
}

// 서예펜과 연필은 Ink 붓 대신 우리가 계산한 윤곽선으로 그린다. 젖은 획·저장된 획·PDF가 함께 쓴다.
internal fun Stroke.chiselOutline(): List<Chisel.Stream> {
    val nib = checkNotNull(points.nib)
    return points.paths(width).map { path ->
        Chisel.Stream(width * nib.scale, points.sensitivity, points.smoothing, points.angle, nib).apply { update(path) }
    }
}

internal fun Stroke.inkStrokes(finished: InkStroke? = null): List<InkStroke> {
    val nib = points.nib?.takeUnless { it.outlined } ?: return emptyList()
    val brush = nib.pen(width, color, points.smoothing)
    if (finished != null && finished.matches(points, brush)) return listOf(finished)
    return points.paths(width).mapNotNull { path ->
        if (path.isEmpty()) return@mapNotNull null
        val batch = MutableStrokeInputBatch()
        val stream = PenInputs(nib, points.sensitivity)
        for (p in path) batch.add(stream.input(p))
        InkStroke(brush, batch)
    }
}

/** [tone]보다 옅은 연필 자리는 뺀다. 연필은 진하기만큼 겹쳐 칠한다. */
internal fun Stroke.outlines(move: (Float, Float) -> Unit, line: (Float, Float) -> Unit, close: () -> Unit, tone: Int = 0) {
    if (points.nib?.outlined == true) {
        for (stream in chiselOutline()) stream.polygons.forEachIndexed { at, polygon ->
            if (stream.tones[at] >= tone) polygon.forEachIndexed { i, p -> if (i == 0) move(p.x, p.y) else line(p.x, p.y) }
            if (stream.tones[at] >= tone) close()
        }
        return
    }
    val vertex = MutableVec()
    for (stroke in inkStrokes()) {
        val mesh = stroke.shape
        repeat(mesh.getRenderGroupCount()) { group ->
            repeat(mesh.getOutlineCount(group)) { outline ->
                repeat(mesh.getOutlineVertexCount(group, outline)) { i ->
                    mesh.populateOutlinePosition(group, outline, i, vertex)
                    if (i == 0) move(vertex.x, vertex.y) else line(vertex.x, vertex.y)
                }
                close()
            }
        }
    }
}
