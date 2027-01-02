package kr.itda.ui.ieum

import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import kr.ocrnote.ui.note.BoardPen
import kr.itda.core.Ieum
import kr.itda.core.IeumDesk
import kr.itda.core.ThingKind
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.data.BoardTool
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.Sheet
import kr.itda.ui.hold
import kr.itda.ui.pulls
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Title
import kr.itda.ui.tap

/** 이음 탭. 고른 이음이 없으면 모든 이음을 보인다. [photos]는 사진 서랍을 연다 */
@Composable
fun IeumScreen(i: IeumState, pen: BoardPen? = null, photos: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 600.dp; val span = maxWidth; val measure = rememberTextMeasurer(400); val context = LocalContext.current; val sizer = remember(i, measure) { Sizer(i, measure) }
    SideEffect { if (i.sizes !== sizer) i.sizes = sizer; i.pen = pen }
    LaunchedEffect(i.s.writing) { i.settled() }
    if (i.now == null) { if (i.going) TripsScreen(i, wide) else if (i.linking) LinksScreen(i) else First(i) } else Open(i, wide, photos)
    IeumOver(i, span)
}
/** 좁은 자리의 판. 넣기 창은 아래에서 올라온다 */
@Composable
internal fun Narrow(i: IeumState, modifier: Modifier, beside: Boolean, photos: () -> Unit, /** 폭은 넉넉하지 않지만 태블릿이다 */ wide: Boolean = false) = BoxWithConstraints(modifier) {
    val high = if (i.panel == null) 0.dp else maxHeight * if (kr.itda.ui.LocalSpace.current.fold) 1f else if (i.tall) .9f else .56f; val px = with(LocalDensity.current) { high.toPx() }
    IeumBoard(i, wide && i.panel == null, beside = beside, photos = photos); SideEffect { i.camera().cover = px }
    // 손잡이는 손가락을 그대로 따라오고, 놓으면 가까운 크기로 미끄러진다
    val room = constraints.maxHeight.toFloat(); val fold = kr.itda.ui.LocalSpace.current.fold; val goal = if (i.panel == null) 0f else if (fold || i.full) 1f else if (i.tall) .9f else .56f
    var last by remember { mutableStateOf(i.panel) }; i.panel?.let { x -> SideEffect { last = x } }
    val tall = remember { mutableFloatStateOf(goal) }; val here by remember { derivedStateOf { tall.floatValue > 0f } }; var hand by remember { mutableStateOf(false) }
    LaunchedEffect(goal, fold, hand) { if (!hand) { if (fold) tall.floatValue = goal else animate(tall.floatValue, goal, animationSpec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = .001f)) { v, _ -> tall.floatValue = v } } }
    val grip = Modifier.pulls(true, { hand = true }, { v ->
        // 놓은 자리에 손가락의 빠르기를 더해 갈 곳을 정한다
        val end = tall.value - v / room * .12f; if (end < .36f) i.panel = null else i.full = end > .78f; i.tall = false; hand = false }) { d -> tall.floatValue = (tall.floatValue - d / room).coerceIn(.1f, 1f) }
    // 닫히는 동안에도 보이던 것을 그대로 두고 미끄러져 내려간다
    if (i.panel == null && !here) return@BoxWithConstraints
    val shape = RoundedCornerShape(if (i.full) 0.dp else 22.dp).copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0))
    IeumPanel(i, false, Modifier.align(Alignment.BottomCenter).fillMaxWidth().layout { m, c -> val h = (room * tall.value).roundToInt(); val q = m.measure(c.copy(minHeight = h, maxHeight = h)); layout(q.width, h) { q.place(0, 0) } }
        .graphicsLayer { translationY = if (i.full && i.held != null) size.height - px else 0f }.shadow(14.dp, shape).clip(shape), photos, grip, last) { if (hand || tall.value != goal) room.roundToInt() else 0 }
}
/** 어느 화면에서든 위에 뜨는 것: 글 고치기와 크게 보기 */
@Composable
fun IeumOver(i: IeumState, span: androidx.compose.ui.unit.Dp) {
    i.naming?.let { NameThing(i, it) }
    if (i.lining) NameLine(i)
    IeumLook(i)
}

// ---- 모든 이음

/** 판의 모양을 작게 그린다 */
@Composable
fun Thumb(i: IeumState, x: Ieum, modifier: Modifier) {
    val p = LocalPalette.current; val pan = x.pans.first(); val rooms = remember(x) { val d = IeumDesk(x.things) { t -> when (t.kind) { ThingKind.PAGE, ThingKind.PHOTO, ThingKind.CLIP -> 190f to 170f; ThingKind.MEMO, ThingKind.QUOTE -> 210f to 90f; ThingKind.INK -> 120f to 60f; ThingKind.GROUP -> 120f to 24f; else -> 205f to 58f } }; d.whole(pan) to (pan.groups.keys + pan.spots.keys).mapNotNull { k -> d.room(pan, k)?.let { k to it } }.toMap() }
    Canvas(modifier.background(p.desk)) {
        val all = rooms.first ?: return@Canvas; val k = minOf(size.width / (all.w + 60), size.height / (all.h + 60)); val at = Offset((size.width - all.w * k) / 2 - all.x * k, (size.height - all.h * k) / 2 - all.y * k)
        withTransform({ translate(at.x, at.y); scale(k, k, Offset.Zero) }) {
            pan.groups.keys.forEach { g -> rooms.second[g]?.let { r -> drawRoundRect(p.hueSoft(x[g]?.color ?: 0), Offset(r.x, r.y), Size(r.w, r.h), CornerRadius(20f)); drawRoundRect(p.hue(x[g]?.color ?: 0).copy(alpha = .5f), Offset(r.x, r.y), Size(r.w, r.h), CornerRadius(20f), Stroke(1.dp.toPx() / k)) } }
            pan.lines.forEach { (a, b) -> val u = rooms.second[pan.shown(a)]?.mid; val w = rooms.second[pan.shown(b)]?.mid; if (u != null && w != null && u != w) { val m = (u.x + w.x) / 2; drawPath(Path().apply { moveTo(u.x, u.y); cubicTo(m, u.y, m, w.y, w.x, w.y) }, p.mut.copy(alpha = .6f), style = Stroke(1.2.dp.toPx() / k)) } }
            pan.seen.forEach { c -> rooms.second[c]?.let { r -> val t = x[c] ?: return@let; val fill = when (t.kind) { ThingKind.EVENT, ThingKind.TODO, ThingKind.WORK -> p.calB; ThingKind.MEMO -> p.slip; ThingKind.TEXT -> p.tabsB[4]; ThingKind.INK -> Color.Transparent; ThingKind.PAGE, ThingKind.QUOTE -> if (t.web) p.tabsB[4] else if (t.doc) p.viewB else p.noteB; else -> p.homeB }
                drawRoundRect(fill, Offset(r.x, r.y), Size(r.w, r.h), CornerRadius(14f)); if (t.kind != ThingKind.INK) drawRoundRect(p.mut.copy(alpha = .35f), Offset(r.x, r.y), Size(r.w, r.h), CornerRadius(14f), Stroke(.8.dp.toPx() / k)) } }
        }
    }
}


@Composable
fun ColumnScope.IeumMenuSheet(i: IeumState, id: String) {
    if (id.startsWith(TRIP)) { TripEditSheet(i, Sheet.TripEdit(id.removePrefix(TRIP))); return }
    val x = i.all.firstOrNull { it.id == id } ?: return; val s = i.s; fun done(f: () -> Unit) { s.sheet = null; f() }
    Title(x.name); Next("이름 바꾸기", Glyph.PEN) { s.sheet = Sheet.IeumName(id) }; Next(if (x.pinned) "고정 풀기" else "맨 앞에 고정", Glyph.UP) { done { i.pin(id) } }; Next("복제", Glyph.COPY) { done { i.copy(id) } }
    // 이음판이 보일 때 자주 쓰는 것은 판 위의 도구 줄에 있다
    val board = i.id == id && !i.mapOn && !i.deskOn
    if (board && x.map != null) Next("지금 판으로 마인드맵 다시 만들기", Glyph.LOOP) { done { i.sketch() } }
    if (i.id == id && !i.mapOn && !board) { Next("가지런히 놓기", Glyph.PAGES) { done { i.tidy() } }; Next(if (x.map == null) "마인드맵으로 만들기" else "마인드맵 보기", Glyph.BRANCH) { done { if (x.map == null) i.sketch() else i.look(true) } }; if (x.map != null) Next("지금 판으로 마인드맵 다시 만들기", Glyph.LOOP) { done { i.sketch() } }
        Next("보기만 하기", Glyph.EYE) { done { i.watch() } }
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { T("카드를 누르면", 15.sp, Modifier.weight(1f), weight = FontWeight.Medium); kr.itda.ui.Segments(listOf(true to "크게 보기", false to "고르기만"), s.prefs.ties.big) { v -> s.set(s.prefs.copy(ties = s.prefs.ties.copy(big = v))) } } }
    if (i.id == id && !i.mapOn) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { T("이음판에서 쓴 메모", 15.sp, Modifier.weight(1f), weight = FontWeight.Medium); kr.itda.ui.Segments(listOf(false to "이음판에만", true to "Home에도"), s.prefs.ties.memoHome) { v -> s.set(s.prefs.copy(ties = s.prefs.ties.copy(memoHome = v))) } } }
    if (i.id == id) { if (!board) Next("판 하나 더", Glyph.ADD) { done { i.addPan(); i.look(false) } }; if (x.pans.size > 1) Next("이 판 지우기", Glyph.TRASH) { done { i.look(false); i.dropPan() } }
        if (x.map?.many == true) Next(if (x.map!!.apart) "주제를 하나로 모으기" else "주제마다 나누기", Glyph.BRANCH) { done { i.editMap { it.copy(apart = !it.apart) } } } }
    Next("휴지통으로", Glyph.TRASH) { done { i.trash(id) } }
}
@Composable
fun ColumnScope.IeumTrashSheet(i: IeumState) {
    Title("이음 휴지통"); if (i.gone.isEmpty()) Help("비어 있어요"); i.gone.forEach { x -> Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) { T(x.name, 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); Quiet("되살리기", soft = true) { i.restore(x.id) }; Quiet("완전히 지우기") { i.erase(x.id) } } }
}
@Composable
fun ColumnScope.IeumNameSheet(i: IeumState, id: String) { val x = i.all.firstOrNull { it.id == id } ?: return; Title("이음 이름"); Naming(x.name, false) { i.rename(id, it); i.s.sheet = null } }

@Composable
internal fun Naming(old: String, lines: Boolean, /** 비워도 된다 */ blank: Boolean = false, hint: String = "", ok: String = "저장", done: (String) -> Unit) {
    val p = LocalPalette.current; var v by remember { mutableStateOf(TextFieldValue(old, TextRange(0, old.length))) }; val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { f.requestFocus() }
    BasicTextField(v, { v = if (lines) it else it.copy(text = it.text.replace("\n", " ")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).focusRequester(f).semantics { contentDescription = "이름" }.padding(14.dp), textStyle = TextStyle(p.ink, 17.sp), singleLine = !lines, maxLines = 8, cursorBrush = SolidColor(p.tabs[4]), keyboardOptions = if (lines) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done(v.text) })) { inner -> Box { if (v.text.isEmpty() && hint.isNotEmpty()) T(hint, 17.sp, color = p.mut); inner() } }
    Go(null, ok, Modifier.fillMaxWidth().padding(top = 12.dp), blank || v.text.isNotBlank()) { done(v.text) }
}
/** 카드나 가지, 묶음의 글을 고친다 */
@Composable
private fun NameThing(i: IeumState, id: String) {
    val tight = kr.itda.ui.LocalSpace.current.let { it.short || it.low }; val p = LocalPalette.current; val t = i.now?.get(id) ?: return
    Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기") { i.unname() }.padding(if (tight) 6.dp else 20.dp), Alignment.TopCenter) { Column(Modifier.padding(top = if (tight) 0.dp else 60.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(22.dp)).background(p.bg).hold().verticalScroll(rememberScrollState()).padding(if (tight) 12.dp else 18.dp)) {
        T(when (t.kind) { ThingKind.GROUP -> "그룹 이름"; ThingKind.MEMO -> "메모"; ThingKind.TODO -> "할 일"; ThingKind.PHOTO -> "설명"; else -> "가지 이름" }, 17.sp, Modifier.padding(bottom = 10.dp), weight = FontWeight.Bold); Naming(if (t.own) t.text else if (t.kind == ThingKind.MEMO) i.s.memo(t.ref)?.text.orEmpty() else i.title(t), t.kind == ThingKind.MEMO) { i.name(id, it) } } }
}

/** 이은 선에 붙이는 짧은 이름 */
@Composable
private fun NameLine(i: IeumState) {
    val tight = kr.itda.ui.LocalSpace.current.let { it.short || it.low }; val p = LocalPalette.current; val l = i.cord ?: return
    fun done(t: String) { i.dress { it.copy(name = t.trim().take(20)) }; i.lining = false }
    Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기") { i.lining = false }.padding(if (tight) 6.dp else 20.dp), Alignment.TopCenter) { Column(Modifier.padding(top = if (tight) 0.dp else 60.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(22.dp)).background(p.bg).hold().verticalScroll(rememberScrollState()).padding(if (tight) 12.dp else 18.dp)) {
        T("선 이름", 17.sp, Modifier.padding(bottom = 10.dp), weight = FontWeight.Bold)
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) { listOf("원인", "근거", "다음").forEach { t -> Quiet(t, soft = true) { done(t) } } }
        Naming(i.pan.look(l).name, false, blank = true) { done(it) } } }
}

// ---- 판과 마인드맵

private val ShelfHigh = 62.dp
/** 판 위의 도구 줄. 판에서 자주 쓰는 것만 있다. 위로 밀거나 끝의 화살표로 접고, 남은 손잡이로 편다. 판의 카드는 화면의 제자리에 그대로 있다 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Shelf(i: IeumState, open: Boolean, wide: Boolean) {
    val p = LocalPalette.current; val x = i.now ?: return; val o = i.s.prefs.ties; val high = with(LocalDensity.current) { ShelfHigh.toPx() }; val far = high / 4; var by by remember { mutableFloatStateOf(0f) }
    fun set(on: Boolean) { by = 0f; if (on == open) return; i.camera().move(Offset(0f, if (on) -high else high)); i.s.set(i.s.prefs.copy(ties = i.s.prefs.ties.copy(tools = on))) }
    AnimatedVisibility(open, enter = slideInVertically(tween(200)) { -it }, exit = slideOutVertically(tween(200)) { -it }) {
        Row(Modifier.fillMaxWidth().height(ShelfHigh).background(p.bg).pulls(true, stop = { v -> if (by < -far || v < -900) set(false); by = 0f }) { by += it }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                for ((t, on) in o.kit) if (on && (i.trip == null || t != BoardTool.MAP && t != BoardTool.PAN)) when (t) {
                    BoardTool.PAD -> Tool(Glyph.PAD, t.label, on = i.pad.open || i.pad.mini) { i.pad.toggle() }
                    BoardTool.PICK -> Tool(Glyph.PICK, t.label, on = i.asking, able = i.pan.spots.isNotEmpty()) { i.aid = null; i.ask(!i.asking) }
                    BoardTool.SORT -> Tool(Glyph.NEAT, t.label, on = i.aid == Aid.SORT, able = i.pan.spots.size > 1) { i.sorting(i.aid != Aid.SORT) }
                    BoardTool.FIND -> Tool(Glyph.FIND, t.label, on = i.aid == Aid.FIND, able = i.pan.spots.isNotEmpty()) { i.panel = null; i.aid = if (i.aid == Aid.FIND) null else Aid.FIND }
                    BoardTool.WHOLE -> Tool(Glyph.WHOLE, t.label, able = i.pan.spots.isNotEmpty()) { i.fitAll() }
                    BoardTool.MAP -> Tool(Glyph.BRANCH, t.label) { if (x.map == null) i.sketch() else i.look(true) }
                    BoardTool.PAN -> Tool(Glyph.ENLARGE, t.label) { i.addPan() }
                    BoardTool.VIEW -> Tool(Glyph.EYE, t.label) { i.watch() }
                    BoardTool.BIG -> Tool(Glyph.FULL, t.label, on = o.big) { i.s.set(i.s.prefs.copy(ties = i.s.prefs.ties.copy(big = !o.big))) }
                }
            }
            IconTap(Glyph.GEAR, "도구 줄 고치기", size = 19.dp, box = 42.dp, color = if (i.aid == Aid.TOOLS) p.tabs[4] else p.ink) { i.panel = null; i.aid = if (i.aid == Aid.TOOLS) null else Aid.TOOLS }
            IconTap(Glyph.UP, "도구 줄 접기", size = 16.dp, box = 42.dp, color = p.mut) { set(false) }
        }
    }
    if (!open) Box(Modifier.align(Alignment.TopCenter).size(76.dp, 30.dp).pulls(true, stop = { v -> if (by > far || v > 900) set(true); by = 0f }) { by += it }.tap { set(true) }.semantics { contentDescription = "도구 줄 펴기" }, Alignment.TopCenter) {
        Box(Modifier.size(64.dp, 24.dp).shadow(4.dp, RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)).background(p.sf), Alignment.Center) { Icon(Glyph.DOWN, 14.dp, p.mut) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Open(i: IeumState, wide: Boolean, photos: () -> Unit) {
    val tap = if (wide) 46.dp else 42.dp
    val p = LocalPalette.current; val x = i.now ?: return; val o = i.s.prefs.ties
    val trip = i.trip; if (trip != null && i.tour == Tour.PAST) { Column(Modifier.fillMaxSize()) { TripHead(i, trip, LocalConfiguration.current.screenWidthDp >= 840); PastPage(i, trip, wide) }; return }
    val side = trip != null && LocalConfiguration.current.screenWidthDp >= 840 && !i.quiet && !i.full && i.panel == null
    // 좁은 화면의 여행판은 판이 먼저다. 지도와 보내기는 아래 한 줄에 접혀 있다가 판 위로 올라온다
    val line = trip != null && !side && !i.quiet && !i.full && i.panel == null && !kr.itda.ui.LocalSpace.current.low; var up by rememberSaveable(trip?.id, i.tour, line) { mutableStateOf(false) }
    val fill = if (line && i.tour == Tour.MEMORY) filler(i, trip!!) else null; val blank = line && i.pan.spots.keys.all { it.startsWith("date:") || i.tour == Tour.PLAN && !it.startsWith("sight:") }
    if (fill != null) { var was by remember(trip!!.id) { mutableStateOf(blank) }; LaunchedEffect(blank) { if (was && !blank) { i.align(); i.sit() }; was = blank } }
    // 빈 판에서는 날짜를 위에 두고 그 아래에 안내를 둔다
    if (blank) LaunchedEffect(i.tour, i.camera().size) { val c = i.camera(); if (c.size.width > 0) { c.fresh = false; i.align(); IeumDesk(i.now!!.things, i.sizes).room(i.pan, "day-0")?.let { r -> val to = c.above(r, c.size.height.toFloat(), 40f); c.set(to[0], 14 * c.density - r.x * to[0] * c.density, to[2]) } } }
    Row(Modifier.fillMaxSize()) { Column(Modifier.weight(1f).fillMaxHeight()) {
        if (trip != null && !i.quiet && !i.full) TripHead(i, trip, LocalConfiguration.current.screenWidthDp >= 840)
        // 자주 쓰는 것은 판 위의 도구 줄에, 드문 일은 ⋯에 있다
        if (!i.quiet && !i.full && (i.mapOn || x.pans.size > 1) && trip == null) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp), Arrangement.spacedBy(4.dp), Arrangement.Center) {
            if (i.mapOn) Box(Modifier.height(48.dp), Alignment.Center) { Segments(listOf(false to "판", true to "마인드맵"), i.mapOn) { if (it != i.mapOn) i.look(it) } }
            if (i.mapOn && x.map != null) { IconTap(if (i.list) Glyph.BRANCH else Glyph.DOTS, if (i.list) "그림으로" else "목록으로", size = 20.dp, box = tap) { i.list = !i.list; i.sel = null }; IconTap(Glyph.EYE, "가리기", size = 20.dp, box = tap, color = if (i.shown != null) p.tabs[4] else p.ink) { i.sel = null; if (i.shown == null) i.shown = emptySet() else { i.shown = null; i.onlyUnsure = false } }
                Quiet(if (wide) "모두 판에 펼치기" else "펼치기", g = Glyph.PAGES, soft = true) { i.spreading = x.map!!.tree.it } }
            if (!i.mapOn) x.pans.forEachIndexed { n, q -> Box(Modifier.height(48.dp).tap { i.turn(n) }.semantics { selected = n == i.page }, Alignment.Center) { T(q.name, 14.sp, Modifier.clip(RoundedCornerShape(11.dp)).background(if (n == i.page) p.tabsB[4] else p.s2).padding(horizontal = 12.dp, vertical = 8.dp), if (n == i.page) p.tabs[4] else p.ink, FontWeight.Medium, 1) } }
        }
        val bar = !i.mapOn && !i.quiet && !i.full; val low = kr.itda.ui.LocalSpace.current.low; val spread = bar && (o.tools ?: (wide && !low))
        Box(Modifier.weight(1f).fillMaxWidth()) { Box(Modifier.fillMaxSize().background(if (line) p.desk else Color.Transparent).padding(bottom = if (line) TripLine - 6.dp else 0.dp)) {
            Box(Modifier.fillMaxSize().padding(top = if (spread) ShelfHigh else 0.dp).shuts(line && up) { up = false }) {
            if (i.mapOn) IeumMap(i, wide)
            else if (wide && (LocalConfiguration.current.screenWidthDp >= 720 || kr.itda.ui.LocalSpace.current.low)) Box(Modifier.fillMaxSize()) {
                // 경계를 끌면 폭이 바뀐다. 다음에 열 때도 그 폭이다
                var room by remember { mutableFloatStateOf(o.room.toFloat()) }; val span = LocalConfiguration.current.screenWidthDp.toFloat(); val most = span * .62f; val density = LocalDensity.current.density
                // 옆 패널의 움직임은 어디서나 같다. 손잡이를 누르거나 바깥으로 끝까지 밀면 접히고, 남은 얇은 손잡이로 다시 편다
                var hand by remember { mutableStateOf(false) }; val now = room.coerceIn(300f, if (hand) span - 14f else maxOf(300f, most)).dp; val on = i.panel != null; val open = remember { mutableFloatStateOf(if (i.full) 1f else 0f) }
                // 크게 편 만큼(0~1). 경계를 화면 끝까지 밀면 전체 화면이 되고, 전체 화면에서 되밀면 옆 패널로 돌아온다
                LaunchedEffect(i.full, hand) { if (!hand) animate(open.floatValue, if (i.full) 1f else 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = .001f)) { v, _ -> open.floatValue = v } }
                var last by remember { mutableStateOf(i.panel) }; i.panel?.let { x -> SideEffect { last = x } }
                val out = remember { mutableFloatStateOf(if (on) 0f else 1f) }; val here by remember { derivedStateOf { out.floatValue < 1f } }
                LaunchedEffect(on, hand) { if (!hand) animate(out.floatValue, if (on) 0f else 1f, animationSpec = tween(200)) { v, _ -> out.floatValue = v } }
                fun stop(v: Float) { val away = if (o.left) -v else v; if (i.full) { if (open.floatValue < .75f || away / density > 900) i.full = false; hand = false; return }
                    val base = o.room.toFloat().coerceIn(300f, maxOf(300f, most)); if (room > span * .74f || away / density < -1400 && room > base) { open.floatValue = ((room - base) / (span - 14f - base)).coerceIn(0f, 1f); room = o.room.toFloat(); i.full = true; hand = false; return }
                    if (room < 225f || away / density > 1100) { room = o.room.toFloat(); i.panel = null } else { room = room.coerceIn(300f, maxOf(300f, most)); i.s.set(i.s.prefs.copy(ties = i.s.prefs.ties.copy(room = room.roundToInt()))) }; hand = false }
                val edge = @Composable { Box(Modifier.width(14.dp).fillMaxHeight().background(p.bg).pulls(false, { hand = true }, ::stop) { d -> val more = d / density * if (o.left) 1 else -1; if (i.full) { open.floatValue = (open.floatValue + more / (span - now.value)).coerceIn(0f, 1f); return@pulls }; room = (room + more).coerceIn(0f, span - 14f); out.floatValue = ((300f - room) / 300f).coerceIn(0f, .99f) }.tap(if (i.full) "넣기 작게" else "넣기 접기") { if (i.full) i.full = false else i.panel = null }.semantics { contentDescription = "넣기 폭 바꾸기" }, Alignment.Center) { Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln)); Box(Modifier.size(5.dp, 44.dp).clip(RoundedCornerShape(3.dp)).background(p.mut.copy(alpha = .5f))) } }
                val wideOf = now + 14.dp; val gap = if (on) wideOf else 0.dp
                Box(Modifier.fillMaxSize().padding(start = if (o.left) gap else 0.dp, end = if (o.left) 0.dp else gap)) { IeumBoard(i, true, photos = photos); SideEffect { i.camera().cover = 0f } }
                // 전체 화면이어도 판은 제자리에 있다. 무엇을 끌면 패널이 원래 자리로 비켜나 판이 보인다
                // 크게 펴고 작게 줄일 때 속은 갈 크기로 한 번만 놓고, 겉이 미끄러지며 드러난다
                if (on || here) {
                Row(Modifier.align(if (o.left) Alignment.CenterStart else Alignment.CenterEnd).fillMaxHeight()
                    .graphicsLayer { val way = if (o.left) -1 else 1; translationX = if (i.full && i.held != null) (size.width - wideOf.toPx()) * way else size.width * out.floatValue * way }
                    .layout { m, c -> val end = if (i.full) c.maxWidth else wideOf.roundToPx(); val q = m.measure(c.copy(minWidth = end, maxWidth = end)); val w = (wideOf.toPx() + (c.maxWidth - wideOf.toPx()) * open.value).roundToInt(); layout(w, q.height) { q.place(0, 0) } }.background(p.bg)) {
                    if (!o.left) edge(); IeumPanel(i, true, Modifier.weight(1f).fillMaxHeight(), photos, last = last); if (o.left) edge()
                } }
                else if (!i.quiet && (i.aid == null || o.left)) kr.ocrnote.ui.note.SideTab(o.left, "넣기 펴기", Modifier.align(androidx.compose.ui.BiasAlignment(if (o.left) -1f else 1f, -.5f)), stop = { v -> if ((if (o.left) v else -v) > 0) i.panel = last ?: Source.CAL }) { i.panel = last ?: Source.CAL }
            } else Narrow(i, Modifier, wide, photos, wide)
            }
            if (bar) Shelf(i, spread, wide)
            val fresh = i.fresh
            if (x.map != null && !i.mapOn && fresh.isNotEmpty() && i.panel == null && !i.quiet && i.sel == null) Row(Modifier.align(Alignment.TopEnd).padding(top = if (spread) ShelfHigh + 10.dp else 10.dp, end = 10.dp).shadow(6.dp, RoundedCornerShape(15.dp)).background(p.bg).hold().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { T("새로 넣은 ${fresh.size}개", 14.sp, lines = 1); Quiet("마인드맵에도 넣기") { i.grow() }; IconTap(Glyph.CLOSE, "넣지 않기", size = 15.dp, box = 42.dp) { i.later() } }
            if (blank && !up && i.hand == Hand.MOVE && !i.asking && i.aid == null && i.held == null) TripBlank(i, trip!!, fill, Modifier.align(Alignment.Center).padding(top = if (spread) ShelfHigh + 60.dp else 100.dp, bottom = 84.dp)) { up = true }
            }
            if (line) TripSheet(i, trip!!, fill, up) { up = it }
        }
    }
        if (side && trip != null) { Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln)); TripSide(i, trip, Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 90.dp)) } }
    var root by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { root = it.boundsInRoot().topLeft }) { i.held?.let { (l, at) -> Row(Modifier.offset { IntOffset((at.x - root.x).roundToInt() - 40, (at.y - root.y).roundToInt() - 70) }.widthIn(max = 220.dp).shadow(12.dp, RoundedCornerShape(13.dp)).background(p.bg).border(2.dp, p.tabs[4], RoundedCornerShape(13.dp)).padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { glyph(l.first())?.let { Icon(it, 17.dp, tint(l.first())) }; T(if (l.size == 1) i.title(l[0]).ifBlank { "사진" } else "${l.size}개", 14.sp, weight = FontWeight.Medium, lines = 1) } } }
    if (i.pre != null) PreviewSheet(i, wide)
    if (i.spreading != null) Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기") { i.spreading = null }, Alignment.BottomCenter) { Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(p.bg).hold().padding(20.dp)) { Title("어디에 펼칠까요"); Next("${i.pan.name}의 빈 곳에", Glyph.PAGES) { i.spread(false) }; Next("새 판에", Glyph.ADD) { i.spread(true) } } }
}
