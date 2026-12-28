package kr.ocrnote.ui.note

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.Light
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.ui.PaperColors
import kr.ocrnote.ui.softCard
import kotlin.math.abs
import kotlin.math.roundToInt

/** 쪽에 놓인 표 */
@Composable
internal fun PaperTable(e: Element, scale: PageScale, model: NotesModel) {
    val g = e.table ?: return; val context = LocalContext.current; val density = LocalDensity.current
    val type = remember(e.textScale) { CellType(context, e.textScale) }
    val skip = model.tables.typing?.takeIf { it.spot.id == e.id }?.name
    Canvas(Modifier.offset { IntOffset(scale.screen(e.x).roundToInt(), scale.screen(e.y).roundToInt()) }.size(with(density) { scale.screen(e.w).toDp() }, with(density) { scale.screen(e.h).toDp() })
        .semantics { contentDescription = "표 ${g.rows.size} × ${g.cols.size}"; if (e.text.isNotEmpty()) stateDescription = e.text }) {
        scale(scale.pixelsPerPoint, pivot = Offset.Zero) { val c = drawContext.canvas.nativeCanvas; e.copy(x = 0f, y = 0f).drawTable(g, type, PaperColors.ink.toArgb(), CanvasPen(c, CellType.face(context)), skip) }
    }
}

/** 고른 표의 손잡이, 칸에 글 치기, 표로 바꾸기 단추. 종이는 늘 밝으므로 색도 밝은 화면의 것을 쓴다 */
@Composable
internal fun BoxScope.TableLayer(model: NotesModel, sheet: Sheet, scale: PageScale, tint: Color, soft: Color) {
    val desk = model.tables; val page = sheet.page
    if (model.ink.lasso || model.ink.shapes && desk.offer == null) return
    val shown = sheet.layers.filter { it.visible && (page.retryFrom == null || it.id == sheet.activeId) }.map { it.id }
    val tables = sheet.elements.filter { it.type == BlockType.TABLE && it.layerId in shown }
    val offer = desk.offer?.takeIf { it.pageId == page.id }
    if (tables.isEmpty() && offer == null) return
    val whole = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val density = LocalDensity.current; val haptic = LocalHapticFeedback.current
    Box(Modifier.matchParentSize().onGloballyPositioned { whole[0] = it }) {
        for (saved in tables) key(saved.id) { OneTable(desk, saved, page.id, scale, tint, soft, whole) }
        if (offer != null) {
            LaunchedEffect(offer) { delay(9000); if (desk.offer === offer) desk.offer = null }
            val f = offer.found
            Row(Modifier.offset { with(density) {
                val x = scale.screen(f.x + f.cols.sum()) - 172.dp.toPx(); val y = scale.screen(f.y + f.rows.sum()) + 14.dp.toPx()
                IntOffset(x.roundToInt().coerceIn(8, maxOf(8, (scale.screen(page.width) - 180.dp.toPx()).roundToInt())), y.roundToInt().coerceAtMost((scale.screen(page.height) - 54.dp.toPx()).roundToInt()))
            } }.softCard(22.dp).clip(CircleShape).background(tint).height(44.dp).tap { if (desk.convert()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }.padding(horizontal = 16.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                Icon(Glyph.TABLE, 18.dp, Light.onAccent); T("표로 바꾸기 ${f.rows.size} × ${f.cols.size}", 15.sp, color = Light.onAccent, weight = FontWeight.Bold, lines = 1)
            }
        }
    }
}

@Composable
private fun BoxScope.OneTable(desk: TableDesk, saved: Element, pageId: String, scale: PageScale, tint: Color, soft: Color, whole: Array<LayoutCoordinates?>) {
    val density = LocalDensity.current; val d = desk.draft?.takeIf { it.element.id == saved.id }
    val e = d?.element ?: saved; val g = d?.grid ?: saved.table ?: return
    if (desk.on?.id == saved.id) TableFrame(desk, e, g, scale, tint, soft, whole)
    else Box(Modifier.offset { with(density) { IntOffset((scale.screen(e.x) - 26.dp.toPx()).roundToInt().coerceAtLeast(0), (scale.screen(e.y) - 26.dp.toPx()).roundToInt().coerceAtLeast(0)) } }.size(28.dp).tap { desk.choose(TableDesk.Spot(pageId, saved.id)) }.semantics { contentDescription = "표 고르기" }, Alignment.Center) {
        Box(Modifier.size(13.dp).background(PaperColors.ink.copy(alpha = .28f), RoundedCornerShape(4.dp)))
    }
    val typing = desk.typing?.takeIf { it.spot.id == saved.id }
    if (typing != null) g.find(typing.name)?.let { at -> key(typing) { CellField(desk, e, g, at, scale, tint) } }
}

@Composable
private fun BoxScope.TableFrame(desk: TableDesk, e: Element, g: Grid, scale: PageScale, tint: Color, soft: Color, whole: Array<LayoutCoordinates?>) {
    val density = LocalDensity.current; val now by rememberUpdatedState(e to g); val zoom by rememberUpdatedState(scale)
    fun px(v: Float) = scale.screen(v)
    val x = px(e.x); val y = px(e.y); val w = px(g.width); val h = px(g.height)
    /** 손짓 하나. 어디를 잡았는지는 닿을 때 정하고, 움직이지 않으면 누른 것으로 본다 */
    fun Modifier.grab(what: (Offset) -> Pair<TableGrip, Int>?, slide: ((Offset, Offset) -> Unit)? = null, tap: (Offset) -> Unit): Modifier {
        val mine = arrayOfNulls<LayoutCoordinates>(1)
        return onGloballyPositioned { mine[0] = it }.pointerInput(e.id) {
            fun at(o: Offset) = whole[0]!!.localPositionOf(mine[0]!!, o)
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume(); desk.touched()
                val from = at(down.position); val grip = what(from); var far = false; var ok = true
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.find { it.id == down.id } ?: run { ok = false; null } ?: break
                        if (c.isConsumed) { ok = false; break }
                        val to = at(c.position); if ((to - from).getDistance() > viewConfiguration.touchSlop) far = true
                        c.consume(); if (!c.pressed) break
                        if (far && grip != null) desk.drag(grip.first, grip.second, zoom.points(to.x - from.x), zoom.points(to.y - from.y))
                        else if (far) slide?.invoke(from, to)
                    }
                    if (ok && !far) tap(from) else desk.drop(ok)
                } finally { desk.drop(false) }
            }
        }
    }
    fun Modifier.at(l: Float, t: Float) = offset { IntOffset(l.roundToInt(), t.roundToInt()) }
    with(density) {
        val strip = 25.dp.toPx(); val reach = 32.dp.toPx(); val near = 11.dp.toPx(); val area = desk.picked(g); val line = desk.line
        // 쪽 끝에 붙은 표도 손잡이가 보이게 안쪽으로 당긴다
        val top = maxOf(0f, y - reach); val left = maxOf(0f, x - reach)
        Box(Modifier.at(x, y).size(w.toDp(), h.toDp()).drawBehind {
            // 고른 칸은 옅게 칠하고 둘레를 긋는다
            if (area != null) { val b = g.box(area); val o = Offset(px(b.x), px(b.y)); val z = Size(px(b.w), px(b.h)); drawRect(tint.copy(alpha = .16f), o, z); drawRect(tint, o, z, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())) }
        }.border(2.dp, tint))
        fun rowsIn(o: Offset) = now.let { (a, b) -> b.row((zoom.points(o.y) - a.y).coerceIn(0f, b.height - .1f)) }
        fun colsIn(o: Offset) = now.let { (a, b) -> b.col((zoom.points(o.x) - a.x).coerceIn(0f, b.width - .1f)) }
        val cols = List(g.cols.size + 1) { px(g.left(it)) }; val rows = List(g.rows.size + 1) { px(g.top(it)) }
        Box(Modifier.at(x, top).size(w.toDp() + 12.dp, reach.toDp()).grab({ o -> val (a, b) = now; val i = b.cols.indices.firstOrNull { abs(zoom.screen(a.x + b.left(it) + b.cols[it].size) - o.x) < near }; i?.let { TableGrip.COL to it } }, { a, b -> desk.pick(false, colsIn(a), colsIn(b), false) }) { o -> val (a, b) = now; b.col(zoom.points(o.x) - a.x).takeIf { it >= 0 }?.let { desk.pick(false, it) } }
            .drawBehind {
                for (i in g.cols.indices) drawRoundRect(if (line == false && area != null && i in area.c0..area.c1) tint else soft, Offset(cols[i] + 1.dp.toPx(), reach - strip), Size(cols[i + 1] - cols[i] - 2.dp.toPx(), 21.dp.toPx()), CornerRadius(6.dp.toPx()))
                for (i in g.cols.indices) drawLine(tint, Offset(cols[i + 1], reach - 20.dp.toPx()), Offset(cols[i + 1], reach - 9.dp.toPx()), 2.5.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            }) { for (i in g.cols.indices) Box(Modifier.at(cols[i], 0f).size((cols[i + 1] - cols[i]).toDp(), reach.toDp()).semantics { contentDescription = "${i + 1}째 칸 고르기"; selected = line == false && area != null && i in area.c0..area.c1; onClick { desk.pick(false, i); true } }) }
        Box(Modifier.at(left, y).size(reach.toDp(), h.toDp() + 12.dp).grab({ o -> val (a, b) = now; val i = b.rows.indices.firstOrNull { abs(zoom.screen(a.y + b.top(it) + b.rows[it].size) - o.y) < near * .82f }; i?.let { TableGrip.ROW to it } }, { a, b -> desk.pick(true, rowsIn(a), rowsIn(b), false) }) { o -> val (a, b) = now; b.row(zoom.points(o.y) - a.y).takeIf { it >= 0 }?.let { desk.pick(true, it) } }
            .drawBehind {
                for (i in g.rows.indices) drawRoundRect(if (line == true && area != null && i in area.r0..area.r1) tint else soft, Offset(reach - strip, rows[i] + 1.dp.toPx()), Size(21.dp.toPx(), rows[i + 1] - rows[i] - 2.dp.toPx()), CornerRadius(6.dp.toPx()))
                for (i in g.rows.indices) drawLine(tint, Offset(reach - 20.dp.toPx(), rows[i + 1]), Offset(reach - 9.dp.toPx(), rows[i + 1]), 2.5.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            }) { for (i in g.rows.indices) Box(Modifier.at(0f, rows[i]).size(reach.toDp(), (rows[i + 1] - rows[i]).toDp()).semantics { contentDescription = "${i + 1}째 줄 고르기"; selected = line == true && area != null && i in area.r0..area.r1; onClick { desk.pick(true, i); true } }) }
        val on = Light.onAccent
        Box(Modifier.at(left, top).size(reach.toDp()).grab({ TableGrip.MOVE to 0 }) {}.semantics { contentDescription = "표 옮기기" }) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = 3.dp).size(24.dp).background(tint, RoundedCornerShape(8.dp)).drawBehind { for (a in 0..1) for (b in 0..2) drawCircle(on, 1.5.dp.toPx(), Offset(size.width / 2 + (a * 6 - 3).dp.toPx(), size.height / 2 + (b * 5 - 5).dp.toPx())) })
        }
        @Composable
        fun more(label: String, l: Float, t: Float, wide: Dp, high: Dp, padX: Dp, padY: Dp, grip: TableGrip, add: () -> Unit) = Box(Modifier.at(l - padX.toPx(), t - padY.toPx()).size(wide + padX * 2, high + padY * 2).grab({ grip to 0 }) { add() }.semantics { contentDescription = label; role = Role.Button; onClick { add(); true } }, Alignment.Center) {
            Box(Modifier.size(wide, high).background(tint, CircleShape), Alignment.Center) { Icon(Glyph.ADD, 14.dp, on, 2.4f) }
        }
        val edge = px(1f) // 쪽 좌표 하나
        val right = minOf(x + w + 13.dp.toPx(), (whole[0]?.size?.width?.toFloat() ?: Float.MAX_VALUE) - 24.dp.toPx())
        val high = minOf(62.dp, maxOf(30.dp, h.toDp()))
        if (edge > 0) {
            more("줄 더하기", x + w / 2 - 31.dp.toPx(), y + h + 13.dp.toPx(), 62.dp, 22.dp, 8.dp, 5.dp, TableGrip.ROWS, desk::addRow)
            more("칸 더하기", right, y + h / 2 - high.toPx() / 2, 22.dp, high, 5.dp, 8.dp, TableGrip.COLS, desk::addCol)
            val wide = whole[0]?.size?.width?.toFloat() ?: Float.MAX_VALUE
            // 옆 막대는 너비만, 아래 막대는 높이만 바꾼다
            @Composable fun bar(label: String, l: Float, t: Float, tall: Boolean, grip: TableGrip) { val s = if (tall) androidx.compose.ui.unit.DpSize(9.dp, 26.dp) else androidx.compose.ui.unit.DpSize(26.dp, 9.dp)
                Box(Modifier.at(l - (if (tall) 14 else 22).dp.toPx(), t - (if (tall) 22 else 14).dp.toPx()).size(if (tall) 26.dp else 44.dp, if (tall) 44.dp else 26.dp).grab({ grip to 0 }) {}.semantics { contentDescription = label }) { Box(Modifier.at(((if (tall) 14 else 22) - s.width.value / 2).dp.toPx(), ((if (tall) 22 else 14) - s.height.value / 2).dp.toPx()).size(s).background(PaperColors.sheet, CircleShape).border(2.dp, tint, CircleShape)) } }
            bar("표 너비", minOf(x + w, wide - 14.dp.toPx()), y + h / 2, true, TableGrip.WIDE); bar("표 높이", x + w / 2, y + h, false, TableGrip.TALL)
            Box(Modifier.at(minOf(x + w - 7.dp.toPx(), wide - 40.dp.toPx()), y + h - 7.dp.toPx()).size(44.dp).grab({ TableGrip.SIZE to 0 }) {}.semantics { contentDescription = "표 크기" }) {
                Box(Modifier.padding(4.dp).size(32.dp).shadow(3.dp, CircleShape).background(tint, CircleShape), Alignment.Center) { Icon(Glyph.RESIZE, 21.dp, on, 2.2f) }
            }
        }
    }
}

/** 칸에 글을 친다. 바깥을 누르거나 완료를 누르면 끝난다 */
@Composable
private fun CellField(desk: TableDesk, e: Element, g: Grid, at: Grid.Spot, scale: PageScale, tint: Color) {
    val density = LocalDensity.current; val assets = LocalContext.current.assets; val keys = LocalSoftwareKeyboardController.current
    val family = remember { FontFamily(Font(Face.GOTHIC.asset, assets)) }; val u = e.textScale
    var value by remember { mutableStateOf(g.text(at.row, at.col).let { TextFieldValue(it, TextRange(it.length)) }) }
    val focus = remember { FocusRequester() }; var had by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus(); keys?.show() }
    DisposableEffect(Unit) { onDispose { desk.stopTyping() } }
    fun dp(v: Float) = with(density) { scale.screen(v).toDp() }
    fun sp(v: Float) = with(density) { scale.screen(v).toSp() }
    val b = g.box(at.row, at.col)
    // 치는 칸이 키보드에 가리지 않게 쪽이 따라간다
    val spot = desk.typing?.spot?.pageId
    LaunchedEffect(spot, value.text, b.x, b.y, b.h) { if (spot != null) desk.model.caret = Caret(spot, e.x + b.x + b.w / 2, e.y + b.y, e.y + b.y + b.h, value.selection.end) }
    DisposableEffect(spot) { onDispose { if (desk.model.caret?.pageId == spot) desk.model.caret = null } }
    BasicTextField(value, { value = it; desk.typed(it.text) }, Modifier.offset { IntOffset(scale.screen(e.x + b.x).roundToInt(), scale.screen(e.y + b.y).roundToInt()) }
        .width(maxOf(dp(b.w), 90.dp)).heightIn(min = maxOf(dp(b.h), 30.dp)).background(Color.White).border(2.dp, tint).padding(horizontal = dp(6 * u), vertical = dp(3 * u))
        .focusRequester(focus).onFocusChanged { if (it.isFocused) had = true else if (had) desk.stopTyping() }.semantics { contentDescription = "칸에 글 쓰기" },
        textStyle = TextStyle(PaperColors.ink, sp(CellType.SIZE * u), fontFamily = family, lineHeight = sp(CellType.STEP * u), textAlign = listOf(TextAlign.Start, TextAlign.Center, TextAlign.End)[g.style(at.row, at.col).align]), cursorBrush = SolidColor(tint),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { keys?.hide(); desk.stopTyping() }),
        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart, propagateMinConstraints = true) { inner() } })
}

private enum class TableSheet { LOOK, FILL, SAVE }

/** 알리는 말, 그리고 위쪽 도구 줄이 없는 곳에서는 표 줄까지 보인다. 표 줄은 [strip]일 때 아래에 뜬다 */
@Composable
internal fun TableBar(model: NotesModel, modifier: Modifier, tint: Color, soft: Color, strip: Boolean) {
    val desk = model.tables; val p = LocalPalette.current
    val said = desk.said; LaunchedEffect(said) { if (said != null) { delay(3500); if (desk.said == said) desk.said = null } }
    val held = desk.on?.takeIf { !model.ink.lasso && !model.ink.shapes }?.let { desk.find(it) }
    BackHandler(held != null) { if (desk.typing != null) desk.stopTyping() else if (desk.area != null) desk.area = null else desk.clear() }
    Column(modifier.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (said != null) Box(Modifier.softCard().clip(RoundedCornerShape(16.dp)).background(Color(0xFF292E36)).padding(horizontal = 16.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) { T(said, 14.sp, color = Color.White) }
        if (strip && held != null && desk.draft == null && !desk.inked) Box(Modifier.padding(top = 8.dp).softCard().clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(16.dp))) { TableStrip(model, tint, soft, Modifier, p.sf) }
    }
}

/** 고른 표의 도구. 펜 줄 자리에 나온다 */
@Composable
internal fun TableStrip(model: NotesModel, tint: Color, soft: Color, modifier: Modifier, ground: Color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
    val desk = model.tables; val p = LocalPalette.current; val g = desk.find()?.g ?: return
    var open by remember { mutableStateOf<TableSheet?>(null) }; var spot by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val area = desk.picked(g); val first = g.style(area?.r0 ?: 0, area?.c0 ?: 0); val many = area != null && !area.single
    val merged = area != null && g.area(area.r0, area.c0).let { !it.single && it == area }; val line = desk.line
    val what = when { area == null -> "표 전체"; line == true && area.r0 == area.r1 -> "${area.r0 + 1}째 줄"; line == false && area.c0 == area.c1 -> "${area.c0 + 1}째 칸"
        many && !merged -> "${area.r1 - area.r0 + 1}줄 ${area.c1 - area.c0 + 1}칸"; else -> "${area.r0 + 1}줄 ${area.c0 + 1}칸" }
    fun pop(s: TableSheet, at: androidx.compose.ui.geometry.Rect) { spot = at; open = if (open == s) null else s }
    @Composable
    fun item(icon: Glyph, label: String, on: Boolean? = null, enabled: Boolean = true, name: String = label, go: (androidx.compose.ui.geometry.Rect) -> Unit) = StripTap(icon, label, on = on, enabled = enabled, name = name, tint = tint, soft = soft, action = go)
    val one = area != null && (if (line == true) area.r0 == area.r1 else if (line == false) area.c0 == area.c1 else false)
    Strip(rememberStrip(), listOf<Pair<Any, @Composable () -> Unit>>(
        "what" to { Column(Modifier.widthIn(min = 72.dp).padding(horizontal = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) { T(what, 14.sp, color = tint, weight = FontWeight.Bold, lines = 1); T("고름", 11.sp, color = p.mut) }
            item(Glyph.CLOSE, "닫기") { desk.clear() } },
        "look" to { item(Glyph.TABLE_LOOK, "표 모양", open == TableSheet.LOOK) { pop(TableSheet.LOOK, it) } },
        "cell" to {
            item(Glyph.FILL, "칸 색", open == TableSheet.FILL) { pop(TableSheet.FILL, it) }
            item(Glyph.BOLD, "굵게", first.bold) { val v = !first.bold; desk.style { it.copy(bold = v) } }
            for ((i, x) in listOf(Glyph.ALIGN_LEFT to "왼쪽", Glyph.ALIGN_MID to "가운데", Glyph.ALIGN_RIGHT to "오른쪽").withIndex()) item(x.first, x.second, first.align == i) { desk.style { it.copy(align = i) } }
        },
        "size" to {
            if (merged) item(Glyph.SPLIT, "나누기") { desk.split() } else item(Glyph.MERGE, "합치기", enabled = many) { desk.merge() }
            item(Glyph.SAME_WIDE, "너비 같게") { desk.even(false) }; item(Glyph.SAME_HIGH, "높이 같게") { desk.even(true) }
        },
        "line" to {
            item(Glyph.ROW_IN, "줄 넣기") { desk.insert(true) }; item(Glyph.COL_IN, "칸 넣기") { desk.insert(false) }
            item(Glyph.ROW_OUT, "줄 지우기", enabled = desk.canRemove(g, true)) { desk.remove(true) }; item(Glyph.COL_OUT, "칸 지우기", enabled = desk.canRemove(g, false)) { desk.remove(false) }
            // 줄이나 칸 하나를 골랐을 때만 자리를 옮긴다
            if (one && line == true) { item(Glyph.UP, "위로", name = "줄 위로 옮기기", enabled = area!!.r0 > 0) { desk.shift(-1) }; item(Glyph.DOWN, "아래로", name = "줄 아래로 옮기기", enabled = area.r1 < g.rows.lastIndex) { desk.shift(1) } }
            if (one && line == false) { item(Glyph.LEFT, "앞으로", name = "칸 앞으로 옮기기", enabled = area!!.c0 > 0) { desk.shift(-1) }; item(Glyph.RIGHT, "뒤로", name = "칸 뒤로 옮기기", enabled = area.c1 < g.cols.lastIndex) { desk.shift(1) } }
        },
        "whole" to { item(Glyph.SAVE, "내 표로 저장") { open = TableSheet.SAVE }; item(Glyph.TRASH, "표 지우기") { desk.delete() } },
    ), modifier, tint = tint, ground = ground)
    if (open == TableSheet.LOOK || open == TableSheet.FILL) androidx.compose.ui.window.Popup(remember(spot) { Below(spot) }, { open = null }, androidx.compose.ui.window.PopupProperties(focusable = true)) {
        if (open == TableSheet.LOOK) LookPanel(desk, g.look, tint, soft) else ToolCard(Modifier.width(320.dp)) {
            T("칸 색: $what", 16.sp, Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp), weight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { CELL_FILL.forEachIndexed { i, c -> Swatch("칸 색 ${CELL_NAMES[i]}", if (i == 0) Color.White else Color(c), first.fill == i, tint, i == 0) { desk.style { it.copy(fill = i) } } } }
        }
    }
    if (open == TableSheet.SAVE) SaveTable(desk, tint) { open = null }
}

/** 누른 단추 아래, 자리가 없으면 위에 둔다 */
private class Below(val at: androidx.compose.ui.geometry.Rect) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
        (at.center.x - popupContentSize.width / 2).roundToInt().coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)),
        if (anchorBounds.bottom + popupContentSize.height <= windowSize.height) anchorBounds.bottom else maxOf(0, anchorBounds.top - popupContentSize.height))
}

@Composable
private fun Swatch(label: String, color: Color, on: Boolean, tint: Color, none: Boolean = false, go: () -> Unit) = Box(Modifier.size(42.dp).selectable(on, role = Role.RadioButton, onClick = go).semantics { contentDescription = label }, Alignment.Center) {
    if (on) Box(Modifier.size(34.dp).border(2.dp, tint, CircleShape))
    Box(Modifier.size(26.dp).background(color, CircleShape).border(1.dp, Color.Black.copy(alpha = .16f), CircleShape).drawBehind { if (none) drawLine(Color(0xFFC23B3B), Offset(size.width * .2f, size.height * .8f), Offset(size.width * .8f, size.height * .2f), 1.6.dp.toPx()) })
}

/** 표 모양: 준비한 여섯과 직접 고르기 */
@Composable
private fun LookPanel(desk: TableDesk, look: GridLook, tint: Color, soft: Color) {
    val p = LocalPalette.current
    ToolCard(Modifier.width(336.dp)) {
        T("표 모양", 16.sp, Modifier.padding(start = 6.dp, top = 4.dp, bottom = 6.dp), weight = FontWeight.Bold)
        for (three in GridLook.ready.chunked(3)) Row(Modifier.fillMaxWidth()) { for ((name, x) in three) Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (look == x) soft else Color.Transparent).selectable(look == x, role = Role.RadioButton) { desk.dress(x) }.padding(8.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.fillMaxWidth().height(46.dp).background(Color.White)) {
                val g = Grid.of("", 3, 3, size.width / 3, size.height / 3, x); val pen = CanvasPen(drawContext.canvas.nativeCanvas, android.graphics.Typeface.DEFAULT)
                for (r in 0..2) g.fillAt(r, 0).let { if (it != 0) pen.fill(0f, g.top(r), g.width, g.rows[r].size, it) }
                val c = TABLE_INK[x.ink]; val w = x.weight * density; for (i in 0..3) { pen.line(0f, g.top(i), g.width, g.top(i), w, c); if (!x.open) pen.line(g.left(i), 0f, g.left(i), g.height, w, c) }
            }
            T(name, 13.sp, Modifier.padding(top = 5.dp), if (look == x) tint else p.ink, if (look == x) FontWeight.Bold else FontWeight.Normal, 1)
        } }
        Line()
        @Composable
        fun line(title: String, body: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { T(title, 14.sp, Modifier.width(48.dp), p.mut); Spacer(Modifier.weight(1f)); body() }
        line("선 색") { TABLE_INK.forEachIndexed { i, c -> Swatch("선 색 ${i + 1}", Color(c), look.ink == i, tint) { desk.look { it.copy(ink = i) } } } }
        @Composable
        fun choice(t: String, on: Boolean, go: () -> Unit) = Box(Modifier.padding(start = 2.dp).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (on) soft else Color.Transparent).selectable(on, role = Role.RadioButton, onClick = go).padding(horizontal = 9.dp), Alignment.Center) { T(t, 14.sp, color = if (on) tint else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }
        line("굵기") { for ((v, t) in listOf(1f to "얇게", 1.8f to "보통", 3f to "굵게")) choice(t, look.weight == v) { desk.look { it.copy(weight = v) } } }
        line("바탕") { listOf("투명", "흰색", "노랑", "파랑", "초록").forEachIndexed { i, t -> choice(t, look.fill == i) { desk.look { it.copy(fill = i) } } } }
        Check("제목 줄", look.head, tint) { v -> desk.look { it.copy(head = v) } }
    }
}

@Composable
private fun SaveTable(desk: TableDesk, tint: Color, close: () -> Unit) {
    val p = LocalPalette.current
    ShelfSheet("내 표로 저장", close) {
        var name by remember { mutableStateOf("") }; var row by remember { mutableStateOf(true) }; var col by remember { mutableStateOf(true) }
        val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { delay(250); runCatching { focus.requestFocus() } }
        fun save() { if (name.isBlank()) { runCatching { focus.requestFocus() }; return }; desk.save(name.trim(), row, col); close() }
        BasicTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(focus).semantics { contentDescription = "표 이름" }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(tint), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
            decorationBox = { inner -> Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp), Alignment.CenterStart) { if (name.isEmpty()) T("표 이름", 16.sp, color = p.mut); inner() } })
        Check("첫 줄의 글 남기기", row, tint) { row = it }; Check("첫 칸의 글 남기기", col, tint) { col = it }
        T("나머지 칸은 비워서 저장해요. 손글씨는 남지 않아요.", 14.sp, Modifier.padding(4.dp), p.mut)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(50.dp).clip(RoundedCornerShape(14.dp)).background(tint).tap { save() }, Alignment.Center) { T("저장", 16.sp, color = p.onAccent, weight = FontWeight.Bold) }
    }
}

@Composable
private fun Check(t: String, on: Boolean, tint: Color, set: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(54.dp).toggleable(on, role = Role.Switch, onValueChange = set).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(t, 15.sp, Modifier.weight(1f)); Box(Modifier.size(46.dp, 28.dp).background(if (on) tint else p.wd, CircleShape).padding(3.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(22.dp).background(Color.White, CircleShape)) }
    }
}

/** 칸 수를 끌어서 고르거나 내 표를 꺼낸다 */
@Composable
internal fun TablePick(model: NotesModel, middle: (() -> Float?)?, close: () -> Unit) {
    val p = LocalPalette.current; val desk = model.tables; val viewer = middle != null; val tint = if (viewer) p.view else p.note; val soft = if (viewer) p.viewB else p.noteB
    val forms by desk.forms.collectAsStateWithLifecycle(emptyList()); var size by remember { mutableStateOf<Pair<Int, Int>?>(null) }; var gone by remember { mutableStateOf<TableForm?>(null) }
    ToolCard(Modifier.width(288.dp)) {
        T(size?.let { "줄 ${it.first} × 칸 ${it.second}" } ?: "칸을 끌어서 고르세요", 16.sp, Modifier.padding(start = 6.dp, top = 4.dp, bottom = 8.dp), weight = FontWeight.Bold)
        Canvas(Modifier.fillMaxWidth().padding(horizontal = 4.dp).aspectRatio(1.2f).pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown(); d.consume()
                fun at(o: Offset) = (o.y / this.size.height * 8).toInt().coerceIn(0, 7) + 1 to (o.x / this.size.width * 8).toInt().coerceIn(0, 7) + 1
                size = at(d.position)
                while (true) { val c = awaitPointerEvent().changes.find { it.id == d.id }; if (c == null || c.isConsumed) { size = null; return@awaitEachGesture }; size = at(c.position); c.consume(); if (!c.pressed) break }
                size?.let { (r, c) -> close(); desk.add(r, c, middle?.invoke()) }
            }
        }.semantics { contentDescription = "표 크기 고르기, 여덟 줄 여덟 칸까지" }) {
            val w = this.size.width / 8; val h = this.size.height / 8; val gap = 2.dp.toPx(); val now = size
            for (r in 0..7) for (c in 0..7) { val on = now != null && r < now.first && c < now.second; val a = Offset(c * w + gap, r * h + gap); val z = Size(w - 2 * gap, h - 2 * gap)
                drawRoundRect(if (on) soft else p.s2, a, z, CornerRadius(5.dp.toPx())); if (on) drawRoundRect(tint, a, z, CornerRadius(5.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) }
        }
        T("내 표", 13.sp, Modifier.padding(start = 6.dp, top = 14.dp, bottom = 2.dp), p.mut)
        if (forms.isEmpty()) T("저장한 표가 없어요. 표를 고르고 '내 표로 저장'을 누르면 여기에 모여요.", 13.sp, Modifier.padding(6.dp), p.mut)
        for (f in forms) key(f.id) { FormRow(f, p.mut, { close(); desk.add(f, middle?.invoke()) }) { gone = f; model.dropForm(f.id) } }
        gone?.let { f -> Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) { T("'${f.name}'을 지웠어요", 13.sp, Modifier.weight(1f), p.mut, lines = 1)
            Box(Modifier.height(48.dp).tap { gone = null; model.keepForm(f) }.padding(horizontal = 10.dp), Alignment.Center) { T("되돌리기", 14.sp, color = tint, weight = FontWeight.Bold) } } }
    }
}

@Composable
private fun FormRow(f: TableForm, mut: Color, take: () -> Unit, drop: () -> Unit) {
    val g = remember(f.grid) { Grid.decode(f.grid) } ?: return
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 56.dp).tap(onClick = take).padding(horizontal = 6.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(46.dp, 38.dp)) {
                val k = minOf(size.width / g.width, size.height / g.height)
                for (c in 0..g.cols.size) (g.left(c) * k).let { drawLine(mut, Offset(it, 0f), Offset(it, g.height * k), 1.dp.toPx()) }
                for (r in 0..g.rows.size) (g.top(r) * k).let { drawLine(mut, Offset(0f, it), Offset(g.width * k, it), 1.dp.toPx()) }
            }
            Column { T(f.name, 15.sp, lines = 1); T("${g.rows.size} × ${g.cols.size}", 12.sp, color = mut) }
        }
        IconTap(Glyph.CLOSE, "${f.name} 내 표에서 지우기", size = 15.dp, box = 44.dp, color = mut, onClick = drop)
    }
}
