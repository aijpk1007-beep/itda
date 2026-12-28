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
import androidx.compose.ui.layout.boundsInRoot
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

/** 펜 줄. 이음판과 Viewer가 같이 쓴다. 노트와 같은 펜, 색, 도구다. 지우개가 따로 있는 화면은 [eraser]를 끈다 */
@Composable
internal fun PenStrip(model: NotesModel, modifier: Modifier = Modifier, eraser: Boolean = true, plain: Boolean = false, /** 위의 짧은 줄에 이미 있는 펜 */ shown: List<Int>? = null) {
    val p = LocalPalette.current; val set = model.ink; val phone = LocalConfiguration.current.screenWidthDp < 600; val strip = rememberStrip(); val hand = set.hand
    val drawing = !set.erasing && !set.shapes && !set.lasso
    fun leave() { model.clearSelection(); set.exitSpecial() }
    val parts = set.strip.filter { it != StripPart.PAGE && (shown == null || it != StripPart.EDIT) }
    @Composable
    fun part(k: StripPart) { when (k) {
        StripPart.PENS -> { CaseTap(set, phone); Pens(model, true, drawing, false, shown?.let { set.pens.indices - it.toSet() }, shown == null) }
        StripPart.INK -> { QuickColors(set, true); if (!set.laser) QuickWidths(set, true) }
        StripPart.EDIT -> {
            if (eraser) StripTap(Glyph.ERASER, "지우개", on = set.erasing) { at -> val again = set.erasing; val open = set.panel; leave(); set.anchor = at; set.erasing = true; set.panel = again && !open }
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
    Column((if (plain) modifier else modifier.softCard(18.dp).background(p.sf, RoundedCornerShape(18.dp)).border(1.dp, p.ln, RoundedCornerShape(18.dp))).pointerInput(Unit) { detectTapGestures {} }.padding(horizontal = 6.dp, vertical = 5.dp)) {
        StripJumps(strip, parts.map { it to it.label }, high = 30.dp)
        Strip(strip, parts.map { k -> (k as Any) to @Composable { part(k) } }, Modifier.fillMaxWidth(), 58.dp, ground = if (plain) p.bg else p.sf)
    }
}

/** 낙서장의 펜 줄. 한 줄뿐이고 옆으로 밀면 펜 줄과 같은 도구가 다 있다 */
@Composable
internal fun ScratchStrip(model: NotesModel, modifier: Modifier) {
    val set = model.ink; val p = LocalPalette.current; fun leave() { model.clearSelection(); set.exitSpecial() }
    Strip(rememberStrip(), listOf<Pair<Any, @Composable () -> Unit>>(
        // 좁은 창에서도 지우개는 밀지 않고 보인다
        "지우개" to @Composable { BarTap(Glyph.ERASER, "지우개", on = set.erasing, box = 44.dp) { leave(); set.erasing = !set.erasing } },
        "펜" to @Composable { Pens(model, true, !set.erasing && !set.shapes && !set.lasso, false) },
        "올가미" to @Composable { BarTap(Glyph.LASSO, "올가미", on = set.lasso, box = 44.dp) { val on = set.lasso; leave(); set.erasing = false; set.lasso = !on } },
        "색" to @Composable { QuickColors(set, true); if (!set.laser) QuickWidths(set, true) },
    ), modifier, 54.dp, ground = p.bg)
}

/** 짧은 펜 줄에 보일 네 자루. 쥔 펜은 늘 보인다 */
internal fun InkSettings.front(): List<Int> {
    val room = if (penAt < 0) 3 else 4; val l = pens.indices.take(room)
    return if (penAt < 0 || penAt in l) l else l.dropLast(1) + penAt
}
/** 휴대폰에서 문서에 쓸 때의 펜 줄. 자주 쓰는 펜과 지우개, 올가미, 넣기만 한 줄에 둔다 */
@Composable
internal fun PenLine(r: Reader, modifier: Modifier) {
    val p = LocalPalette.current; val model = r.book; val set = model.ink; val rub = r.tool == ReadTool.ERASER; val front = set.front()
    fun hold() { if (r.tool != ReadTool.PEN) r.take(ReadTool.PEN) }
    fun leave() { r.panel = false; r.tabling = false; hold(); model.clearSelection(); set.exitSpecial() }
    var addAt by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    Row(modifier.height(58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Pens(model, true, !rub && !set.erasing && !set.shapes && !set.lasso, false, front) { r.panel = false; r.tabling = false; hold() }
        BarTap(if (r.allPens) Glyph.UP else Glyph.DOWN, if (r.allPens) "펜 줄 접기" else "펜 더 보기", on = r.allPens, box = 42.dp) { set.closePanel(); r.allPens = !r.allPens }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        BarTap(Glyph.ERASER, "지우개", on = rub, box = 44.dp) { set.closePanel(); r.tabling = false; r.take(ReadTool.ERASER) }
        BarTap(Glyph.LASSO, "올가미", on = !rub && set.lasso, box = 44.dp) { val on = !rub && set.lasso; leave(); set.erasing = false; set.lasso = !on }
        BarTap(Glyph.ADD, "넣기", Modifier.onGloballyPositioned { addAt = it.boundsInRoot() }, on = set.popup == Popup.ADD || !rub && set.shapes || r.tabling, box = 44.dp) { val open = set.popup != Popup.ADD; leave(); set.closePanel(); set.anchor = addAt; set.popup = if (open) Popup.ADD else null }
    }
}

/** 펜 줄에서 연 창과 에어 커맨드 */
@Composable
internal fun PenPanels(model: NotesModel, on: Boolean, empty: Emptying?, table: (() -> Unit)? = null) {
    val set = model.ink; if (set.guest.let { it != null && it !== model }) return
    var from by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { from = it.positionInRoot() }) {
        if (on && (set.panel || set.shapePanel || set.popup == Popup.CASE || set.popup == Popup.HAND || set.popup == Popup.ADD && table != null)) {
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
                    set.popup == Popup.ADD && table != null -> ToolCard(Modifier.widthIn(max = 220.dp)) { Row {
                        StripTap(Glyph.SHAPE, "도형", on = set.shapes) { val at = set.anchor; model.clearSelection(); set.popup = null; set.drawShapes(); set.anchor = at; set.shapePanel = true }
                        StripTap(Glyph.TABLE, "표") { set.popup = null; table() }
                    } }
                    set.popup == Popup.HAND -> ToolCard(Modifier.widthIn(max = 380.dp)) { HandHelpRows(set) }
                    set.shapePanel -> ToolCard(Modifier.widthIn(max = 380.dp)) { ShapeTools(set) }
                    else -> BrushPanel(set, Modifier, empty)
                }
            }
        }
    }
    // 닿음을 아래의 종이와 나누려면 종이와 같은 층에 있어야 한다. 상자로 한 번 더 싸면 펜이 종이에 닿지 않는다
    QuickMenu(model)
}

/** 노트의 도구를 다른 탭에서 쓸 때 그 탭의 색으로 보인다. [at]은 탭의 자리다 */
@Composable
internal fun Worn(at: Int, body: @Composable () -> Unit) { val p = LocalPalette.current; val q = remember(p, at) { p.worn(at) }; androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides q) { androidx.compose.material3.MaterialTheme(androidx.compose.material3.MaterialTheme.colorScheme.copy(primary = q.note, primaryContainer = q.noteB, secondary = q.note, secondaryContainer = q.noteB), content = body) } }
