package kr.ocrnote.ui.note

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material3.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kr.ocrnote.core.note.*
import kr.ocrnote.ui.*

/** 화면에만 남는 레이저 선들. 저장하지 않고 시간이 지나면 저절로 지워진다. */
internal class LaserBoard {
    private class Entry(val pageId: String, val trail: LaserTrail)
    private val entries = mutableStateListOf<Entry>()
    var tick by mutableLongStateOf(0L)
        private set
    private val live = HashMap<LaserTrail, Entry>()

    fun begin(pageId: String, settings: InkSettings): LaserTrail =
        LaserTrail(settings.laserColor, settings.laserShape, settings.laserFade).also {
            val entry = Entry(pageId, it)
            live[it] = entry
            entries.add(entry)
        }

    fun add(trail: LaserTrail, x: Float, y: Float, now: Long) {
        trail.add(x, y, now)
        tick = now
    }

    fun lift(trail: LaserTrail, now: Long) {
        trail.lift(now)
        tick = now
    }

    fun active(pageId: String) = entries.any { it.pageId == pageId }

    private val scribbles get() = entries.map { it.trail }.filter { it.shape == LaserShape.SCRIBBLE }
    fun scribble(now: Long) = scribbleAlpha(scribbles, now)
    /** 지우지 않고 두는 끄적이기만 남았으면 화면을 계속 다시 그리지 않는다 */
    val still get() = entries.all { it.trail.lifted && it.trail.shape == LaserShape.SCRIBBLE && it.trail.fade == LaserFade.KEEP }
    fun clear() { entries.clear(); live.clear() }

    fun prune(now: Long) {
        if (scribbles.isNotEmpty() && scribble(now) == 0f) entries.removeAll { it.trail.shape == LaserShape.SCRIBBLE }
        entries.removeAll { it.trail.finished(now) }
        live.keys.retainAll(entries.map { it.trail }.toSet())
    }

    fun trails(pageId: String) = entries.filter { it.pageId == pageId }.map { it.trail }
}

@Composable
internal fun BoxScope.LaserOverlay(board: LaserBoard, pageId: String, scale: PageScale) {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val running = board.active(pageId)
    val moving = running && !board.still
    LaunchedEffect(moving) {
        while (moving) {
            withFrameMillis { }
            now = SystemClock.uptimeMillis()
            board.prune(now)
        }
    }
    if (!running) return
    board.tick
    Canvas(Modifier.matchParentSize()) {
        val together = board.scribble(now)
        for (trail in board.trails(pageId)) {
            val points = trail.visible(now)
            if (points.isEmpty()) continue
            val all = trail.points
            fun at(p: LaserPoint) = Offset(scale.screen(p.x), scale.screen(p.y))
            fun color(p: LaserPoint) = Color(trail.colorAt(all.indexOf(p).coerceAtLeast(0)))
            if (trail.shape == LaserShape.DOT || points.size == 1) {
                val p = points.last()
                val c = color(p)
                val a = trail.alphaAt(p, now)
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .85f * a), c.copy(alpha = 0f)),
                    at(p), 22.dp.toPx()), 22.dp.toPx(), at(p))
                drawCircle(Color.White.copy(alpha = a), 4.dp.toPx(), at(p))
            } else for (i in 1 until points.size) {
                val a = if (trail.shape == LaserShape.SCRIBBLE) together else trail.alphaAt(points[i], now)
                val c = color(points[i])
                drawLine(c.copy(alpha = .35f * a), at(points[i - 1]), at(points[i]), 14.dp.toPx(), StrokeCap.Round)
                drawLine(c.copy(alpha = a), at(points[i - 1]), at(points[i]), 5.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White.copy(alpha = .8f * a), at(points[i - 1]), at(points[i]), 1.8.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

