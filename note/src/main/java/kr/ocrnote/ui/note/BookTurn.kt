package kr.ocrnote.ui.note

import android.graphics.Matrix
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kr.ocrnote.core.note.Fold
import kr.ocrnote.core.note.Point

/** 화면에서 한 쪽이 놓이는 자리와 크기 */
internal class Leaf(val index: Int, val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * 책처럼 넘기기. 한 번에 넘기는 단위가 '장'이다. [pair]면 펼친 두 쪽이고, 표지는 오른쪽에 혼자 놓인다.
 * 넘기는 동안 [low]장이 접혀 넘어가면서 다음 장이 드러난다. 뒤로 넘길 때는 거꾸로 돌린다.
 */
@Stable
internal class BookTurn(start: Int, val pair: Boolean, val count: Int, private val scope: CoroutineScope) {
    val rows = if (pair) count / 2 + 1 else count
    fun rowOf(index: Int) = if (pair) (index + 1) / 2 else index
    /** [side]가 0이면 왼쪽, 1이면 오른쪽 쪽 */
    fun index(row: Int, side: Int): Int? = (if (pair) row * 2 - 1 + side else row.takeIf { side == 1 } ?: -1).takeIf { it in 0 until count }
    var row by mutableIntStateOf(rowOf(start).coerceIn(0, maxOf(0, rows - 1)))
        private set
    /** 넘기는 중이면 접히는 장 */
    var low by mutableStateOf<Int?>(null)
        private set
    /** 0이면 아직, 1이면 다 넘어갔다 */
    var part by mutableFloatStateOf(0f)
        private set
    private var bottom = true
    private var lift = 0f
    private var job: Job? = null

    fun jump(to: Int) { job?.cancel(); low = null; row = to.coerceIn(0, rows - 1) }
    private fun settle() { job?.let { it.cancel(); job = null; if (low != null) { val l = low!!; low = null; row = if (part > .5f) l + 1 else l } } }

    /** [by]쪽으로 넘기기 시작한다. 더 없으면 거짓 */
    fun begin(by: Int, low: Boolean): Boolean {
        settle()
        val to = row + by
        if (to !in 0 until rows) return false
        this.low = minOf(row, to); part = if (by > 0) 0f else 1f; bottom = low; lift = 0f
        return true
    }
    fun drag(to: Float, up: Float) { part = to.coerceIn(0f, 1f); lift = up }
    fun end(turned: Boolean) {
        val l = low ?: return
        job = scope.launch {
            val from = part; val up = lift; val goal = if (turned) 1f else 0f; val a = Animatable(0f)
            a.animateTo(1f, tween((460 * abs(goal - from)).toInt().coerceAtLeast(140), easing = FastOutSlowInEasing)) { part = from + (goal - from) * value; lift = up * (1 - value) }
            low = null; row = if (turned) l + 1 else l; job = null
        }
    }
    fun turn(by: Int): Boolean { if (!begin(by, true)) return false; end(by > 0); return true }

    fun fold(w: Float, h: Float): Fold {
        // 모서리는 살짝 들렸다가 내려온다
        val rise = sin(part * PI.toFloat()) * h * .09f - lift
        return Fold(w, h, bottom, w - 2 * w * part, if (bottom) h - rise else rise)
    }
}

private fun path(l: List<Point>, dx: Float, dy: Float) = Path().apply { l.forEachIndexed { i, q -> if (i == 0) moveTo(q.x + dx, q.y + dy) else lineTo(q.x + dx, q.y + dy) }; close() }

/** 접힌 줄과 뒷면, 드러나는 쪽의 그늘 */
private fun ContentDrawScope.leaf(t: BookTurn, row: Int, side: Int, front: Leaf?, spine: Float) {
    val low = t.low
    if (low == null || front == null) { drawContent(); gutter(t, side, spine, front); return }
    val f = t.fold(front.w, front.h); val dx = front.x; val dy = front.y
    val m = Offset(f.mid.x + dx, f.mid.y + dy); val n = Offset(f.n.x, f.n.y); val deep = minOf(front.w * .22f, front.w * (t.part + .04f))
    fun back(content: () -> Unit) {
        if (f.flat) return
        val shape = path(f.part(true).map(f::mirror), dx, dy)
        // 넘어온 종이가 아래 쪽에 드리우는 그늘
        drawPath(shape, Color.Black.copy(alpha = .10f), style = androidx.compose.ui.graphics.drawscope.Stroke(front.w * .02f))
        clipPath(shape) {
            content()
            drawRect(Brush.linearGradient(0f to Color.Black.copy(alpha = .22f), .18f to Color.Black.copy(alpha = .05f), .4f to Color.White.copy(alpha = .10f), 1f to Color.Transparent, start = m, end = m - n * (front.w * .5f)))
        }
    }
    fun through(flip: Boolean) = Matrix().apply {
        fun at(x: Float, y: Float): Point { val q = f.mirror(Point((if (flip) 2 * spine - x else x) - dx, y - dy)); return Point(q.x + dx, q.y + dy) }
        val o = at(0f, 0f); val a = at(1f, 0f); val b = at(0f, 1f)
        setValues(floatArrayOf(a.x - o.x, b.x - o.x, o.x, a.y - o.y, b.y - o.y, o.y, 0f, 0f, 1f))
    }
    fun turned(m: Matrix) = drawIntoCanvas { c -> c.nativeCanvas.save(); c.nativeCanvas.concat(m); this@leaf.drawContent(); c.nativeCanvas.restore() }
    when {
        row == low && side == 1 -> {
            if (f.flat) drawContent() else {
                clipPath(path(f.part(false), dx, dy)) { this@leaf.drawContent() }
                // 한 쪽씩 볼 때의 뒷면은 비쳐 보이는 앞면이다
                if (!t.pair) back { turned(through(false)); drawRect(Color.White.copy(alpha = .86f)) }
            }
        }
        row == low + 1 && side == 1 -> { drawContent(); if (!f.flat) clipPath(path(f.part(true), dx, dy)) { drawRect(Brush.linearGradient(0f to Color.Black.copy(alpha = .30f), 1f to Color.Transparent, start = m, end = m + n * deep)) } }
        row == low + 1 && side == 0 -> back { turned(through(true)) }
        else -> drawContent()
    }
    if (row != low + 1 || side == 1) gutter(t, side, spine, front)
}
/** 책등 쪽으로 갈수록 살짝 어둡다 */
private fun ContentDrawScope.gutter(t: BookTurn, side: Int, spine: Float, l: Leaf?) {
    if (!t.pair || l == null) return
    val w = l.w * .07f; val to = if (side == 0) -w else w
    drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .13f), Color.Transparent), spine, spine + to, androidx.compose.ui.graphics.TileMode.Clamp).let { b -> b },
        Offset(minOf(spine, spine + to), l.y), androidx.compose.ui.geometry.Size(w, l.h))
}

/**
 * [place]는 쪽이 놓일 자리다. 크게 보는 동안에는([zoomed]) 넘기지 않고 끌어서 움직인다.
 */
@Composable
internal fun BookPages(t: BookTurn, enabled: Boolean, zoomed: Boolean, spine: (row: Int) -> Float, place: (index: Int, side: Int) -> Leaf, pan: (Offset) -> Unit, modifier: Modifier, page: @Composable (Int) -> Unit) {
    val on by rememberUpdatedState(enabled); val big by rememberUpdatedState(zoomed); val at by rememberUpdatedState(place); val move by rememberUpdatedState(pan)
    Box(modifier.fillMaxSize().pointerInput(t) {
        awaitEachGesture {
            val down = awaitFirstDown(false)
            if (down.type != PointerType.Touch && (!down.isPen() || down.isConsumed) || !on) return@awaitEachGesture
            val speed = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            if (big) { awaitTouchSlopOrCancellation(down.id) { c, o -> c.consume(); move(o) }?.let { drag(it.id) { c -> move(c.position - c.previousPosition); c.consume() } }; return@awaitEachGesture }
            var side = false
            val first = awaitTouchSlopOrCancellation(down.id) { c, o -> if (abs(o.x) > abs(o.y)) { side = true; c.consume() } } ?: return@awaitEachGesture
            if (!side) return@awaitEachGesture
            val by = if (first.position.x < down.position.x) 1 else -1
            if (!t.begin(by, down.position.y > size.height * .4f)) return@awaitEachGesture
            val w = t.index(t.low!!, 1)?.let { at(it, 1).w } ?: (size.width / 2f)
            val start = t.part; val reach = if (t.pair) 1.7f * w else 1f * w
            fun follow(p: Offset) = t.drag(start - (p.x - down.position.x) / reach, (p.y - down.position.y) * .5f)
            follow(first.position)
            val whole = drag(first.id) { c -> speed.addPosition(c.uptimeMillis, c.position); follow(c.position); c.consume() }
            val v = speed.calculateVelocity().x; val quick = abs(v) > 450 * density && (v < 0) == (by > 0)
            // 살짝 스친 것으로는 넘어가지 않는다
            val done = if (by > 0) t.part else 1 - t.part
            val go = whole && (done > .3f || quick && done > .08f)
            t.end(if (by > 0) go else !go)
        }
    }) {
        for (row in t.row - 1..t.row + 1) if (row in 0 until t.rows) key(row) {
            for (side in 0..1) t.index(row, side)?.let { i -> key(side) {
                Box(Modifier.zIndex(if (side == 0) 1000f + row else 500f - row).drawWithContent {
                    val front = t.low?.let { l -> t.index(l, 1)?.let { at(it, 1) } } ?: at(i, side)
                    leaf(t, row, side, front, spine(row))
                }.layout { m, c ->
                    val l = at(i, side); val size = IntSize(l.w.roundToInt(), l.h.roundToInt())
                    val p = m.measure(Constraints.fixed(size.width, size.height))
                    // 보이지 않는 장은 그려 두기만 하고 자리에 놓지 않는다. 놓으면 손가락을 가로챈다
                    layout(c.maxWidth, c.maxHeight) { val low = t.low; if (row == t.row || low != null && (row == low || row == low + 1)) p.place(l.x.roundToInt(), l.y.roundToInt()) }
                }) { page(i) }
            } }
        }
    }
}
