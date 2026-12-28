package kr.ocrnote.ui.note

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kr.itda.ui.LocalPalette
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.tapes
import kr.ocrnote.ui.softCard
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

private class BarDrag {
    var origin by mutableStateOf(Offset.Zero)
    var size = IntSize.Zero
    var pointer by mutableStateOf<Offset?>(null)
    /** 제목과 도구 줄의 아래쪽 */
    var head by mutableFloatStateOf(0f)
}

private val LocalDrag = staticCompositionLocalOf<BarDrag> { error("No editor") }

/** 끌면 필통 자리가 바뀐다 */
@Composable
internal fun Modifier.barHandle(settings: InkSettings): Modifier {
    val drag = LocalDrag.current
    val view = LocalView.current
    var start by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { start = it.positionInRoot() }.pointerInput(settings) {
        fun spot(at: Offset) = barPosition(at.x, at.y, drag.size.width.toFloat(), drag.size.height.toFloat(), 56.dp.toPx(), drag.head)
        fun move(at: Offset) {
            val before = drag.pointer?.let { spot(it).dock }
            drag.pointer = at
            // 붙을 자리가 바뀔 때마다 톡 알린다
            val now = spot(at).dock
            if (now != (before ?: settings.bar.dock) && now != Dock.FLOAT) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        detectDragGestures(
            onDragStart = { settings.closePanel(); move(start + it - drag.origin) },
            onDragCancel = { drag.pointer = null },
            onDragEnd = {
                drag.pointer?.let { settings.moveBar(spot(it)) }
                drag.pointer = null
            }
        ) { change, _ ->
            change.consume()
            move(start + change.position - drag.origin)
        }
    }
}

/** 끌어 옮기는 자리. 어느 방향으로 붙어 있어도 같은 모양이다 */
@Composable
internal fun BarGrip(settings: InkSettings, vertical: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(modifier.then(if (vertical) Modifier.size(48.dp, 26.dp) else Modifier.size(24.dp, 48.dp)).barHandle(settings).pointerInput(settings) { detectTapGestures(onDoubleTap = { settings.fold(!settings.folded) }) }.semantics { contentDescription = "펜 줄 옮기기" }) {
        dots(p.mut, vertical)
    }
}

private fun DrawScope.dots(color: Color, vertical: Boolean) {
    val gap = 6.dp.toPx()
    for (i in -1..1) for (j in 0..1) {
        val a = i * gap; val b = (j - .5f) * gap
        drawCircle(color, 1.7.dp.toPx(), center + if (vertical) Offset(a, b) else Offset(b, a))
    }
}

/** 끄는 동안 손을 따라오는 펜 줄 */
@Composable
private fun CarriedBar(settings: InkSettings, few: Boolean) {
    val p = LocalPalette.current
    val at = settings.penAt.coerceAtLeast(0)
    val pens = if (few) listOf(settings.pen ?: MyPen(settings.brush)) else settings.pens.drop(at.coerceAtMost(maxOf(0, settings.pens.size - 6))).take(6)
    Row(Modifier.softCard(16.dp).background(p.sf, RoundedCornerShape(16.dp)).height(48.dp).padding(end = 12.dp).clipToBounds(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(24.dp, 48.dp)) { dots(p.note, false) }
        for (pen in pens) Box(Modifier.padding(top = 8.dp)) { PenPicture(pen, pen.tint(settings), 30.dp, 45.dp) }
        if (few) Box(Modifier.size(20.dp).background(Color(settings.brush.color), CircleShape))
    }
}

@Composable
internal fun DockLayout(settings: InkSettings, model: NotesModel, root: NotesModel, header: @Composable () -> Unit,
    horizontal: @Composable () -> Unit, verticalTools: @Composable ColumnScope.() -> Unit, side: @Composable (@Composable () -> Unit) -> Unit = { it() }, pill: @Composable BoxScope.() -> Unit,
    small: @Composable () -> Unit, few: Boolean, pages: @Composable () -> Unit) {
    val drag = remember { BarDrag() }
    val bar = settings.bar
    val p = LocalPalette.current
    CompositionLocalProvider(LocalDrag provides drag) {
        Box(Modifier.fillMaxSize().onGloballyPositioned {
            drag.origin = it.positionInRoot()
            drag.size = it.size
        }) {
            Column {
                val typed = kr.itda.ui.LocalSpace.current.fold && model.editing != null
                if (!model.full) Column(Modifier.fillMaxWidth().zIndex(1f).onSizeChanged { drag.head = it.height.toFloat() }.background(MaterialTheme.colorScheme.background)) { header() }
                Box(Modifier.weight(1f).fillMaxWidth()) { side {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val side = 52.dp
                    val shown = !model.full
                    Row(Modifier.padding(start = if (shown && bar.dock == Dock.LEFT) side else 0.dp,
                        end = if (shown && bar.dock == Dock.RIGHT) side else 0.dp)) {
                        if (settings.pageSidebar && model.document != null) PageSidebar(model, { settings.showPageSidebar(false) })
                        Box(Modifier.weight(1f)) { pages() }
                    }
                    pill()
                    if (shown && (bar.dock == Dock.LEFT || bar.dock == Dock.RIGHT)) {
                        val left = bar.dock == Dock.LEFT
                        Column(Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 2.dp).width(48.dp).heightIn(max = this@BoxWithConstraints.maxHeight - 16.dp)
                            .alpha(if (drag.pointer != null) .3f else 1f).softCard(16.dp).background(p.sf, RoundedCornerShape(16.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
                            verticalTools()
                        }
                    }
                }
                } }
                if (!model.full && !typed && bar.dock == Dock.BOTTOM) Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) { horizontal() }
            }
            if (!model.full && !(kr.itda.ui.LocalSpace.current.fold && model.editing != null) && bar.dock == Dock.FLOAT) {
                BoxWithConstraints(Modifier.matchParentSize()) {
                    val closed = settings.folded
                    val width = minOf(maxWidth - 16.dp, if (few) 344.dp else 600.dp)
                    Box((if (closed) Modifier else Modifier.widthIn(max = width)).layout { measurable, bounds ->
                        val tools = measurable.measure(bounds)
                        layout(tools.width, tools.height) {
                            tools.place(
                                (bar.x * constraints.maxWidth - 16.dp.toPx()).roundToInt()
                                    .coerceIn(0, maxOf(0, constraints.maxWidth - tools.width)),
                                (bar.y * constraints.maxHeight - 24.dp.toPx()).roundToInt()
                                    .coerceIn(0, maxOf(0, constraints.maxHeight - tools.height))
                            )
                        }
                    }.alpha(if (drag.pointer != null) 0f else 1f).softCard(16.dp).background(p.sf, RoundedCornerShape(16.dp)).pointerInput(Unit) { detectTapGestures {} }) { androidx.compose.animation.AnimatedContent(closed, label = "bar") { if (it) small() else horizontal() } }
                }
            }
            drag.pointer?.let { at ->
                val edge = 56.dp
                val head = with(LocalDensity.current) { drag.head.toDp() }
                // 놓으면 붙을 자리를 옅게 칠한다
                val dock = with(LocalDensity.current) { barPosition(at.x, at.y, drag.size.width.toFloat(), drag.size.height.toFloat(), edge.toPx(), drag.head).dock }
                val zone = when (dock) {
                    Dock.TOP -> Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = maxOf(0.dp, head - edge)).height(edge)
                    Dock.BOTTOM -> Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(edge)
                    Dock.LEFT -> Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(top = head).width(edge)
                    Dock.RIGHT -> Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = head).width(edge)
                    Dock.FLOAT -> null
                }
                if (zone != null) Box(zone.padding(3.dp).background(p.note.copy(alpha = .16f), RoundedCornerShape(14.dp)).border(1.5.dp, p.note.copy(alpha = .5f), RoundedCornerShape(14.dp)))
                Box(Modifier.zIndex(3f).layout { measurable, limits ->
                    val it = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                    // 놓으면 바로 그 자리에 남도록 잡는 자리를 손끝에 맞춘다
                    layout(limits.maxWidth, limits.maxHeight) { it.place((at.x - 16.dp.toPx()).roundToInt().coerceIn(0, maxOf(0, limits.maxWidth - it.width)), (at.y - 24.dp.toPx()).roundToInt().coerceIn(0, maxOf(0, limits.maxHeight - it.height))) }
                }) { CarriedBar(settings, few || settings.folded) }
            }
            val ink = model.ink
            if (!ink.viewer && ink.guest == null && (ink.panel || ink.shapePanel || ink.popup != null)) {
                val anchor = ink.anchor.translate(-drag.origin)
                Box(Modifier.layout { measurable, limits ->
                    // 도구 줄을 덮지 않게 남은 높이 안에서 넘겨 본다. 남은 자리가 너무 좁으면 화면을 다 쓴다
                    val room = maxOf(limits.maxHeight - anchor.bottom.roundToInt(), anchor.top.roundToInt()).takeIf { it >= 420.dp.roundToPx() } ?: limits.maxHeight
                    val panel = measurable.measure(limits.copy(minWidth = 0, minHeight = 0, maxHeight = minOf(room, limits.maxHeight)))
                    val (x, y) = panelPosition(anchor.center.x.roundToInt(), anchor.top.roundToInt(),
                        anchor.bottom.roundToInt(), limits.maxWidth, limits.maxHeight, panel.width, panel.height)
                    layout(limits.maxWidth, limits.maxHeight) { panel.place(x, y) }
                }.pointerInput(Unit) { detectTapGestures {} }) {
                    when {
                        ink.popup == Popup.CASE -> CasePanel(ink)
                        ink.popup == Popup.ADD -> AddPanel(model, root)
                        ink.popup == Popup.TABLE -> TablePick(model, null) { ink.closePanel() }
                        ink.popup == Popup.HAND -> ToolCard(Modifier.widthIn(max = 380.dp)) { HandHelpRows(ink) }
                        ink.popup == Popup.ORDER -> OrderPanel(ink) { ink.closePanel(); ink.arranging = true }
                        ink.shapePanel -> ToolCard(Modifier.widthIn(max = 380.dp)) { ShapeTools(ink) }
                        else -> {
                            val sheet = model.document?.sheets?.getOrNull(model.current)
                            BrushPanel(ink, Modifier, emptying(model, sheet?.page?.id))
                        }
                    }
                }
            }
            QuickMenu(model)
        }
    }
}
