package kr.ocrnote.ui.note

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.Lasso
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.core.note.decodeLoop
import kr.ocrnote.core.note.encodeCut
import kr.ocrnote.core.note.inkBounds

/** 오리는 모양. 어디서 오리든 같은 말을 쓴다 */
val CutShapes = listOf(false to "네모", true to "올가미")

/** 끌고 있는 손이 보이는 곳의 끝에 닿으면 얼마나 따라 움직일지. [from]에서 그쪽으로 끌었을 때만 움직인다. 끝에 가까울수록 빠르다 */
internal fun Density.edgePull(at: Float, from: Float, low: Float, high: Float, zone: Float = minOf(64.dp.toPx(), (high - low) / 5)): Float {
    val far = 24.dp.toPx(); fun speed(depth: Float) = (2 + 12 * (depth / zone).coerceIn(0f, 1f)).dp.toPx()
    return when { at > high - zone && at - from > far -> speed(at - high + zone); at < low + zone && from - at > far -> -speed(low + zone - at); else -> 0f }
}

internal fun loopPath(l: List<InkPoint>, k: Float, dx: Float = 0f, dy: Float = 0f, close: Boolean = true) = Path().apply { if (l.isEmpty()) return@apply; moveTo(l[0].x * k + dx, l[0].y * k + dy); for (p in l.drop(1)) lineTo(p.x * k + dx, p.y * k + dy); if (close) close() }

/**
 * 올가미 선. 그리는 동안([live])에는 펜이 지나간 자리만 긋는다. 처음과 끝을 잇고 안을 칠하는 것은 펜을 뗀 뒤다.
 * 도중에 이으면 곧은 선과 반원 같은 면이 펜을 따라다닌다. 어디서 두르든 같은 모습이다
 */
fun DrawScope.lassoLine(l: List<InkPoint>, k: Float, color: Color, live: Boolean, width: Float = 2.dp.toPx()) {
    if (l.size < 2) return; val path = loopPath(l, k, close = !live)
    if (!live) drawPath(path, color.copy(alpha = .1f))
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (live) null else PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx()))))
}

/** 지난번 신호 뒤로 지나온 자리 모두. 빨리 그어도 모서리가 깎이지 않는다 */
fun PointerInputChange.trail(): List<Offset> = if (!previousPressed || !pressed) listOf(position) else historical.filter { it.uptimeMillis > previousUptimeMillis && it.uptimeMillis < uptimeMillis }.map { it.position } + position

/**
 * 크게 편 한 쪽에서 가져올 곳을 네모나 올가미로 고른다. [area]는 고른 자리고 [set]으로 바꾼다.
 * 쪽이 다 보이지 않으면 끝까지 끌 때 [scroll]이 따라 움직인다
 */
@Composable
fun Modifier.cutting(key: Any?, w: Float, h: Float, free: Boolean, area: String?, color: Color, scroll: ScrollState?, set: (String?) -> Unit): Modifier {
    val now by rememberUpdatedState(area); val put by rememberUpdatedState(set); var line by remember(key) { mutableStateOf(emptyList<InkPoint>()) }; val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { spot[0] = it }.pointerInput(key, w, free) {
        awaitEachGesture {
            val down = awaitFirstDown(); val k = size.width / w; val from = down.position / k; val old = now?.let(::decodeArea)?.firstOrNull()
            // 고른 조각을 잡으면 그대로 끌어 놓는다
            if (old != null && from.x in old.x..old.x + old.w && from.y in old.y..old.y + old.h) return@awaitEachGesture
            var moved = false; val pts = arrayListOf(InkPoint(from.x.coerceIn(0f, w), from.y.coerceIn(0f, h))); val start = spot[0]?.localToRoot(down.position) ?: down.position; var hold = start
            fun show(o: Offset) {
                val t = InkPoint((o.x / k).coerceIn(0f, w), (o.y / k).coerceIn(0f, h)); val a = pts[0]
                if (free) { if (pts.last().x != t.x || pts.last().y != t.y) pts += t; line = pts.toList() }
                val b = if (free) inkBounds(pts) else PaperBox(minOf(a.x, t.x), minOf(a.y, t.y), kotlin.math.abs(t.x - a.x), kotlin.math.abs(t.y - a.y))
                put(if (b.w > 12 && b.h > 12) encodeCut(b, if (free) pts else emptyList()) else null)
            }
            fun pull(): Float { val c = spot[0]?.takeIf { it.isAttached } ?: return 0f; if (scroll == null) return 0f; val seen = c.boundsInRoot(); return edgePull(hold.y, start.y, seen.top, seen.bottom) }
            while (true) {
                val e = if (moved && pull() != 0f) withTimeoutOrNull(16) { awaitPointerEvent() } else awaitPointerEvent()
                if (e == null) { scroll?.dispatchRawDelta(pull()); spot[0]?.takeIf { it.isAttached }?.let { show(it.localPositionOf(it.root(), hold)) }; continue }
                val c = e.changes.firstOrNull { it.id == down.id } ?: break; if (!c.pressed) break
                if (!moved && (c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                if (moved) { c.consume(); hold = spot[0]?.localToRoot(c.position) ?: c.position; if (free) c.trail().forEach(::show) else show(c.position) }
            }
            line = emptyList(); if (!moved) put(null)
        }
    }.drawWithContent {
        drawContent(); val k = size.width / w; val dash = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))
        val l = line.ifEmpty { area?.let(::decodeLoop).orEmpty() }
        if (l.size > 1) lassoLine(l, k, color, line.isNotEmpty())
        else area?.let(::decodeArea)?.firstOrNull()?.let { b -> val o = Offset(b.x * k, b.y * k); val z = Size(b.w * k, b.h * k); val r = CornerRadius(5.dp.toPx()); drawRoundRect(color.copy(alpha = .1f), o, z, r); drawRoundRect(color, o, z, r, dash) }
    }
}
internal fun LayoutCoordinates.root(): LayoutCoordinates { var top = this; while (true) top = top.parentLayoutCoordinates ?: return top }

/** 한 쪽에서 오린 조각. [loop]는 조각의 가로와 세로를 1로 본 올가미 둘레다 */
internal data class CutPart(val sheet: kr.ocrnote.data.Sheet, val region: kr.ocrnote.core.note.Region, val loop: List<InkPoint>)

/** 조각들을 차례대로 위아래로 잇는다. 쪽에서 보이던 크기의 비율을 지키고, 왼쪽 끝이 비슷하면 글줄이 맞게 쪽에서의 자리도 지킨다 */
internal fun stitch(cuts: List<CutPart>, pieces: List<android.graphics.Bitmap>): android.graphics.Bitmap {
    val wide = cuts.map { (it.region.right - it.region.left) * it.sheet.page.width }; val left = cuts.map { it.region.left * it.sheet.page.width }
    val near = left.max() - left.min() < cuts[0].sheet.page.width * .15f; val from = left.map { if (near) it - left.min() else 0f }
    // 가장 또렷한 조각에 맞추되 그림이 너무 커지지 않게 한다
    val high = wide.indices.sumOf { (pieces[it].height * wide[it] / pieces[it].width).toDouble() }.toFloat(); val span = wide.indices.maxOf { from[it] + wide[it] }
    val k = minOf(wide.indices.maxOf { pieces[it].width / wide[it] }, 8000f / high, 4000f / span)
    val out = androidx.core.graphics.createBitmap((span * k).toInt().coerceAtLeast(1), (high * k).toInt().coerceAtLeast(1)); val c = android.graphics.Canvas(out); var y = 0f
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    for (i in pieces.indices) { val h = pieces[i].height * wide[i] / pieces[i].width * k; c.drawBitmap(pieces[i], null, android.graphics.RectF(from[i] * k, y, (from[i] + wide[i]) * k, y + h), paint); y += h }
    return out
}

/** 올가미 밖을 비운다. [color]가 없으면 비쳐 보이게 둔다. [l]은 그림의 가로와 세로를 1로 본 자리다 */
internal fun android.graphics.Bitmap.onlyInside(l: List<InkPoint>, color: Int? = null): android.graphics.Bitmap {
    if (l.size < 3) return this
    val out = androidx.core.graphics.createBitmap(width, height); val c = android.graphics.Canvas(out); color?.let(c::drawColor)
    val path = android.graphics.Path().apply { moveTo(l[0].x * width, l[0].y * height); for (p in l.drop(1)) lineTo(p.x * width, p.y * height); close() }
    // 둘레가 거칠지 않게 그림을 붓으로 삼아 칠한다
    c.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.BitmapShader(this@onlyInside, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP) })
    return out
}
