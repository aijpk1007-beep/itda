package kr.itda.ui.ieum

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kr.itda.core.Order
import kr.itda.core.Shape
import kr.itda.core.Tidy
import kr.itda.data.BoardTool
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap

internal val BoardTool.glyph get() = when (this) { BoardTool.PAD -> Glyph.PAD; BoardTool.PICK -> Glyph.PICK; BoardTool.SORT -> Glyph.NEAT; BoardTool.FIND -> Glyph.FIND; BoardTool.WHOLE -> Glyph.WHOLE; BoardTool.MAP -> Glyph.BRANCH; BoardTool.PAN -> Glyph.ENLARGE; BoardTool.VIEW -> Glyph.EYE; BoardTool.BIG -> Glyph.FULL }

/** 고르기를 눌렀을 때 아래에 뜨는 줄 */
@Composable
internal fun Picking(i: IeumState) { val p = LocalPalette.current; val n = i.chosen.size
    Row(Modifier.shadow(10.dp, RoundedCornerShape(19.dp)).background(p.bg).hold().height(60.dp).padding(start = 18.dp, end = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        T("${n}개 고름", 15.sp, Modifier.padding(end = 6.dp), weight = FontWeight.Bold, lines = 1); Quiet(if (n >= i.pan.seen.size) "모두 풀기" else "모두") { i.everyone() }; Quiet("정렬", g = Glyph.NEAT) { i.sorting(true) }
        IconTap(Glyph.CLOSE, "고르기 끝내기", size = 18.dp, box = 46.dp) { i.ask(false) }
    }
}

/** 판 위에 뜨는 창. 넓으면 오른쪽에, 좁으면 아래에 뜨고 판은 남은 자리에 다시 맞춘다 */
@Composable
internal fun Aids(i: IeumState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = LocalPalette.current; val aid = i.aid ?: return@BoxWithConstraints; val side = maxWidth >= 760.dp; val density = LocalDensity.current.density; var high by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { onDispose { i.aidLow = 0f; i.aidSide = 0f } }
    LaunchedEffect(aid, side, high) { i.aidLow = if (side) 0f else high / density; i.aidSide = if (side) 404f else 0f; if (aid == Aid.SORT && high > 0) i.fitAll() }
    val form = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (side) 20.dp else 0.dp, bottomEnd = if (side) 20.dp else 0.dp)
    Column((if (side) Modifier.align(Alignment.TopEnd).padding(12.dp).width(392.dp) else Modifier.align(Alignment.BottomCenter).fillMaxWidth()).heightIn(max = maxHeight * if (side) .96f else .72f).onSizeChanged { high = it.height }.shadow(14.dp, form).background(p.bg).border(1.dp, p.ln, form).hold().padding(horizontal = 12.dp).padding(top = 6.dp, bottom = 12.dp)) {
        when (aid) { Aid.SORT -> Sort(i, side); Aid.TOOLS -> Kit(i); Aid.FIND -> Seek(i) }
    }
}
@Composable
private fun Head(i: IeumState, t: String, more: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T(t, 17.sp, Modifier.weight(1f).padding(start = 6.dp), weight = FontWeight.Bold, lines = 1); more(); IconTap(Glyph.CLOSE, "창 닫기", size = 18.dp, box = 46.dp) { i.aid = null } }

/** 넓은 화면에서는 모두 보이게 줄을 바꾸고, 휴대폰에서는 판이 보이도록 한 줄을 옆으로 민다 */
@Composable
private fun Rows(wide: Boolean, gap: Int, m: Modifier, body: @Composable () -> Unit) = if (wide) FlowRow(m.fillMaxWidth(), Arrangement.spacedBy(gap.dp), Arrangement.spacedBy(gap.dp)) { body() } else Row(m.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(gap.dp)) { body() }

@Composable
private fun ColumnScope.Sort(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; val n = i.chosen.size
    Head(i, if (n > 0) "정렬 · 고른 ${n}장" else "정렬 · 판 전체 ${i.pan.seen.size}장") { IconTap(Glyph.UNDO, "정렬 되돌리기", size = 19.dp, box = 46.dp, color = if (i.canUndo) p.ink else p.mut.copy(alpha = .4f)) { if (i.canUndo) i.unsort() } }
    // 낮은 화면에서는 안에서 민다
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) { Shapes(i, wide, n) }
}
@Composable
private fun Shapes(i: IeumState, wide: Boolean, n: Int) {
    val p = LocalPalette.current; var part by remember { mutableIntStateOf(0) }
    Segments(listOf(0 to "순서와 모양", 1 to "줄 맞춤"), part) { part = it }
    if (part == 1) { Column(Modifier.padding(top = 8.dp)) { listOf(listOf(Tidy.LEFT to Glyph.SIDE_LEFT, Tidy.CENTER to Glyph.SIDE_MID, Tidy.RIGHT to Glyph.SIDE_RIGHT, Tidy.GAP_X to Glyph.GAP_X), listOf(Tidy.TOP to Glyph.SIDE_TOP, Tidy.MIDDLE to Glyph.SIDE_CENTER, Tidy.BOTTOM to Glyph.SIDE_BOTTOM, Tidy.GAP_Y to Glyph.GAP_Y)).forEach { r -> Row(Modifier.fillMaxWidth()) { r.forEach { (t, g) -> Box(Modifier.weight(1f), Alignment.Center) { Tool(g, t.label) { i.line(t) } } } } } }; return }
    Rows(wide, 6, Modifier.padding(top = 8.dp)) { Order.entries.forEach { o -> val on = i.order == o
        Box(Modifier.height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.tabsB[4] else p.s2).tap { i.sort(o) }.semantics { selected = on }.padding(horizontal = 14.dp), Alignment.Center) { T(o.label, 14.5.sp, color = if (on) p.tabs[4] else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1) } } }
    Rows(wide, 0, Modifier.padding(top = 6.dp)) { listOf(Shape.GRID to Glyph.GRID, Shape.ROW to Glyph.INROW, Shape.COLUMN to Glyph.INCOL, Shape.RING to Glyph.RING, Shape.LANES to Glyph.LANES, Shape.NEAT to Glyph.NEAT).forEach { (s, g) -> Tool(g, s.label, on = i.shape == s) { i.arrange(s) } } }
    val tip = when (i.shape) { Shape.RING -> if (n > 0) "마지막에 고른 카드가 가운데예요" else "선이 가장 많은 카드가 가운데예요"; Shape.LANES -> "${when (i.order) { Order.DATE -> "같은 날짜"; Order.COLOR -> "같은 색"; else -> "같은 종류" }}끼리 한 줄로 세웠어요"; Shape.NEAT -> "이은 것끼리 모아 줄을 맞춰요"; else -> null }
    if (i.shape == Shape.GRID) Row(Modifier.fillMaxWidth().padding(top = 2.dp), Arrangement.Center, Alignment.CenterVertically) { T("한 줄에", 15.sp, Modifier.padding(end = 8.dp)); IconTap(Glyph.LESS, "한 칸 줄이기", size = 18.dp, box = 46.dp) { i.sort(i.cols - 1) }; T("${i.cols}칸", 16.sp, weight = FontWeight.Bold, lines = 1); IconTap(Glyph.ADD, "한 칸 늘리기", size = 18.dp, box = 46.dp) { i.sort(i.cols + 1) } }
    else if (tip != null) T(tip, 14.sp, Modifier.padding(start = 6.dp, top = 8.dp), p.mut)
}

/** 도구 줄의 차례를 바꾸고 켜고 끈다 */
@Composable
private fun ColumnScope.Kit(i: IeumState) {
    val p = LocalPalette.current; val view = LocalView.current; val kit = i.s.prefs.ties.kit; var live by remember(kit) { mutableStateOf(kit) }; var held by remember { mutableStateOf<BoardTool?>(null) }; var lean by remember { mutableFloatStateOf(0f) }
    fun set(l: List<Pair<BoardTool, Boolean>>) { i.s.set(i.s.prefs.copy(ties = i.s.prefs.ties.copy(kit = l))) }
    Head(i, "도구 줄 고치기"); T("점 여섯을 끌어 순서를 바꾸고, 안 쓰는 것은 꺼요.", 14.sp, Modifier.padding(start = 6.dp, bottom = 4.dp), p.mut)
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
        live.forEachIndexed { n, (t, on) -> key(t) { val mine = held == t
            fun move(by: Int) { val to = n + by; if (to in live.indices) set(live.toMutableList().apply { add(to, removeAt(n)) }) }
            Row(Modifier.fillMaxWidth().zIndex(if (mine) 1f else 0f).offset { IntOffset(0, if (mine) lean.roundToInt() else 0) }.height(50.dp).then(if (mine) Modifier.shadow(8.dp, RoundedCornerShape(13.dp)) else Modifier).background(p.bg), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Box(Modifier.size(42.dp, 50.dp).semantics(mergeDescendants = true) { contentDescription = "${t.label} 옮기기"; role = Role.Button; customActions = listOf(CustomAccessibilityAction("앞으로 옮기기") { move(-1); true }, CustomAccessibilityAction("뒤로 옮기기") { move(1); true }) }.pointerInput(t, kit) {
                    detectVerticalDragGestures({ held = t; lean = 0f; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }, { held = null; set(live) }, { held = null; set(live) }) { c, d -> c.consume(); lean += d
                        val h = 50.dp.toPx(); val from = live.indexOfFirst { it.first == t }; val to = from + if (lean > h * .55f) 1 else if (lean < -h * .55f) -1 else 0
                        if (to != from && to in live.indices) { lean -= h * (to - from); live = live.toMutableList().apply { add(to, removeAt(from)) }; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
                }, Alignment.Center) { Icon(Glyph.GRIP6, 20.dp, p.mut) }
                Row(Modifier.weight(1f).height(50.dp).tap { set(live.map { if (it.first == t) t to !on else it }) }.semantics(mergeDescendants = true) { role = Role.Switch; contentDescription = "${t.label} 보이기"; stateDescription = if (on) "켬" else "끔" }.padding(end = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(t.glyph, 21.dp, if (on) p.ink else p.mut); T(t.label, 15.5.sp, Modifier.weight(1f), if (on) p.ink else p.mut, FontWeight.Medium, 1)
                    Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(if (on) p.tabs[4] else p.mut.copy(alpha = .4f)).padding(3.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(22.dp).clip(CircleShape).background(p.bg)) } }
            } } }
    }
    if (kit != BoardTool.first) Quiet("처음 순서로", Modifier.fillMaxWidth().padding(top = 6.dp), soft = true) { set(BoardTool.first) }
}

/** 이 판의 카드 찾기. 고르면 그 카드로 간다 */
@Composable
private fun ColumnScope.Seek(i: IeumState) {
    val p = LocalPalette.current; var q by remember { mutableStateOf("") }; val ask = remember { FocusRequester() }; LaunchedEffect(Unit) { ask.requestFocus() }; val l = remember(q, i.now) { if (q.isBlank()) emptyList() else i.look(q.trim()) }
    Head(i, "카드 찾기")
    BasicTextField(q, { q = it }, Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)).background(p.s2).focusRequester(ask).semantics { contentDescription = "판에서 찾을 말" }.padding(horizontal = 14.dp), textStyle = TextStyle(p.ink, 17.sp), singleLine = true, cursorBrush = SolidColor(p.tabs[4])) { inner -> Box(Modifier.fillMaxSize(), Alignment.CenterStart) { if (q.isEmpty()) T("이 판에서 찾을 말", 16.sp, color = p.mut); inner() } }
    if (q.isNotBlank() && l.isEmpty()) T("이 판에는 없어요", 15.sp, Modifier.padding(start = 6.dp, top = 12.dp, bottom = 6.dp), p.mut)
    Column(Modifier.weight(1f, false).padding(top = 6.dp).verticalScroll(rememberScrollState())) { l.take(40).forEach { t -> Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap { i.showCard(t.id) }.semantics(mergeDescendants = true) {}.padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(glyph(t, i.done(t)) ?: Glyph.GROUPING, 20.dp, tint(t)); Column(Modifier.weight(1f)) { T(i.title(t).replace('\n', ' ').ifBlank { "이름 없음" }, 15.5.sp, weight = FontWeight.Medium, lines = 1); i.sub(t).takeIf { it.isNotEmpty() }?.let { T(it, 13.sp, color = p.mut, lines = 1) } } } } }
}
