package kr.ocrnote.ui.note

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kr.ocrnote.core.note.*
import kr.ocrnote.ui.softCard
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

private class BarDrag {
    var origin by mutableStateOf(Offset.Zero)
    var size = IntSize.Zero
    var pointer by mutableStateOf<Offset?>(null)
}

private val LocalDrag = staticCompositionLocalOf<BarDrag> { error("No editor") }

/** 끌면 필통 자리가 바뀐다 */
@Composable
internal fun Modifier.barHandle(settings: InkSettings): Modifier {
    val drag = LocalDrag.current
    var start by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { start = it.positionInRoot() }.pointerInput(settings) {
        detectDragGestures(
            onDragStart = { drag.pointer = start + it - drag.origin },
            onDragCancel = { drag.pointer = null },
            onDragEnd = {
                drag.pointer?.let {
                    settings.moveBar(barPosition(it.x, it.y, drag.size.width.toFloat(), drag.size.height.toFloat(), 52.dp.toPx()))
                }
                drag.pointer = null
            }
        ) { change, _ ->
            change.consume()
            drag.pointer = start + change.position - drag.origin
        }
    }
}

@Composable
internal fun DockLayout(settings: InkSettings, model: NotesModel, header: @Composable () -> Unit,
    horizontal: @Composable () -> Unit, verticalTools: @Composable () -> Unit, side: @Composable () -> Unit = {}, pill: @Composable BoxScope.() -> Unit, pages: @Composable () -> Unit) {
    val drag = remember { BarDrag() }
    val bar = settings.bar
    CompositionLocalProvider(LocalDrag provides drag) {
        Box(Modifier.fillMaxSize().onGloballyPositioned {
            drag.origin = it.positionInRoot()
            drag.size = it.size
        }) {
            Column {
                if (!model.full) Column(Modifier.fillMaxWidth().zIndex(1f).background(MaterialTheme.colorScheme.background)) { header() }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val side = 64.dp
                    val shown = !model.full
                    Row(Modifier.padding(start = if (shown && bar.dock == Dock.LEFT) side else 0.dp,
                        end = if (shown && bar.dock == Dock.RIGHT) side else 0.dp)) {
                        if (settings.pageSidebar && model.document != null) PageSidebar(model, { settings.showPageSidebar(false) })
                        Box(Modifier.weight(1f)) { pages() }
                    }
                    pill()
                    if (shown && (bar.dock == Dock.LEFT || bar.dock == Dock.RIGHT)) {
                        Column(Modifier.align(if (bar.dock == Dock.LEFT) Alignment.TopStart else Alignment.TopEnd)
                            .width(side).fillMaxHeight().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                            verticalTools()
                        }
                    }
                }
                if (!model.full) side()
                }
                if (!model.full && bar.dock == Dock.BOTTOM) Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) { horizontal() }
            }
            if (!model.full && bar.dock == Dock.FLOAT) {
                BoxWithConstraints(Modifier.matchParentSize()) {
                    val width = minOf(maxWidth, 336.dp)
                    Surface(Modifier.width(width).layout { measurable, bounds ->
                        val tools = measurable.measure(bounds)
                        layout(tools.width, tools.height) {
                            tools.place(
                                (bar.x * constraints.maxWidth - 16.dp.toPx()).roundToInt()
                                    .coerceIn(0, constraints.maxWidth - tools.width),
                                (bar.y * constraints.maxHeight - 24.dp.toPx()).roundToInt()
                                    .coerceIn(0, constraints.maxHeight - tools.height)
                            )
                        }
                    }.softCard(), shape = MaterialTheme.shapes.medium) { horizontal() }
                }
            }
            drag.pointer?.let { p ->
                Box(Modifier.offset { IntOffset(p.x.roundToInt() - 12.dp.roundToPx(), p.y.roundToInt() - 12.dp.roundToPx()) }
                    .size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }
            val ink = model.ink
            if (ink.panel || ink.shapePanel || ink.popup != null) {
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
                        ink.popup == Popup.ADD -> AddPanel(model)
                        ink.shapePanel -> ToolCard(Modifier.widthIn(max = 380.dp)) { ShapeTools(ink) }
                        else -> BrushPanel(ink, Modifier)
                    }
                }
            }
            QuickMenu(model)
        }
    }
}
