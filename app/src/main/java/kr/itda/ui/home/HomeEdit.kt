package kr.itda.ui.home

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kr.itda.data.HomeKind
import kr.itda.data.HomeLay
import kr.itda.data.HomePart
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.hold
import kr.itda.ui.reducedMotion
import kr.itda.ui.tap

/** 칸 하나의 높이와 다음 칸까지의 거리 */
private val TILE = 88.dp; private val STEP = 100.dp; private val GRIP = 46.dp

/** 칸을 길게 누르면 꾸미기가 열린다. 밀거나 짧게 누른 것은 그대로 지나간다 */
@Composable
internal fun Modifier.longer(open: () -> Unit): Modifier { val go by rememberUpdatedState(open); val view = LocalView.current; return pointerInput(Unit) { awaitEachGesture { val down = awaitFirstDown(false)
    val ended = withTimeoutOrNull(650) { while (true) { val e = awaitPointerEvent(PointerEventPass.Final); val c = e.changes.firstOrNull { it.id == down.id }; if (c == null || !c.pressed || e.changes.size > 1 || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break }; true }
    if (ended == null) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); go() } } } }

/** Home 꾸미기. 칸은 높이가 모두 같아서 끄는 자리를 셈으로 안다. 바꾼 것은 바로 저장된다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeEdit(s: CalState, wide: Boolean, land: Boolean, /** 늘 같은 자리의 위쪽. 줄마다 하나 */ fixed: @Composable (Int) -> Unit, face: @Composable (HomePart, Boolean, Int) -> Unit) {
    val p = LocalPalette.current; val d = LocalDensity.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val calm = reducedMotion(); val saved = if (wide) s.prefs.homeWide else s.prefs.homePhone
    fun keep(l: HomeLay) { s.set(if (wide) s.prefs.copy(homeWide = l) else s.prefs.copy(homePhone = l)) }
    /** 끄는 동안의 모양. 놓으면 저장한다 */ var moving by remember { mutableStateOf<HomeLay?>(null) }; val lay = moving ?: saved; val latest by rememberUpdatedState(lay)
    var held by remember { mutableStateOf<HomePart?>(null) }; var loose by remember { mutableStateOf(false) }; var hand by remember { mutableStateOf(Offset.Zero) }; var grab by remember { mutableStateOf(Offset.Zero) }; var held0 by remember { mutableIntStateOf(0) }
    val cols = remember { arrayOfNulls<LayoutCoordinates>(2) }; val box = remember { arrayOfNulls<LayoutCoordinates>(1) }; val roll = rememberScrollState(); val step = with(d) { STEP.toPx() }; val tile = with(d) { TILE.toPx() }
    /** 줄의 왼쪽 위와 폭. 이 화면의 자리로 */ fun spot(i: Int): Pair<Offset, Int>? { val b = box[0]?.takeIf { it.isAttached } ?: return null; val c = cols[i]?.takeIf { it.isAttached } ?: return null; return b.localPositionOf(c, Offset.Zero) to c.size.width }
    fun change(l: HomeLay, say: String) { val was = saved; keep(l); s.notice = Notice(say, undo = { if (wide) s.set(s.prefs.copy(homeWide = was)) else s.set(s.prefs.copy(homePhone = was)) }) }
    /** 손 아래의 자리로 옮긴다 */ fun seek() { val x = held ?: return; val now = latest; val n = now.cols.indices.mapNotNull { i -> spot(i)?.let { i to it } }; val (i, at) = n.minByOrNull { (_, q) -> val mid = q.first.x + q.second / 2; kotlin.math.abs(hand.x - mid) } ?: return
        val k = ((hand.y - grab.y - at.first.y) / step).roundToInt(); val to = now.move(x, i, k.coerceAtLeast(0)); if (to != now) { moving = to; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
    fun drop() { val x = held ?: return; loose = false; val l = latest; keep(l); scope.launch { val i = l.cols.indexOfFirst { x in it }; spot(i)?.let { (o, _) -> val to = o + Offset(0f, l.cols[i].indexOf(x) * step) + grab; if (!calm) Animatable(hand, Offset.VectorConverter).animateTo(to, tween(200, easing = Ease)) { hand = value } }; if (!loose) { held = null; moving = null } } }
    // 가장자리로 끌면 화면이 따라 움직인다
    LaunchedEffect(loose) { if (loose) snapshotFlow { val high = box[0]?.takeIf { it.isAttached }?.size?.height ?: 0; val edge = 64 * d.density; if (high == 0) 0 else if (hand.y < edge) -1 else if (hand.y > high - edge) 1 else 0 }.collectLatest { v -> while (v != 0) { withFrameNanos { }; if (roll.scrollBy(v * 7 * d.density) == 0f) break; seek() } } }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 8.dp).heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) { T("Home 꾸미기", 20.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
            if (saved.kind != HomeKind.MIX) Box(Modifier.heightIn(min = 44.dp).tap { change(HomeKind.MIX.lay(wide), "처음 모양으로 돌렸어요") }.padding(horizontal = 12.dp), Alignment.Center) { T("처음 모양", 14.sp, color = p.mut, weight = FontWeight.SemiBold, lines = 1) }
            Box(Modifier.heightIn(min = 44.dp).clip(CircleShape).background(p.home).tap { s.homeEdit = false }.padding(horizontal = 20.dp), Alignment.Center) { T("완료", 16.sp, color = p.bg, weight = FontWeight.SemiBold, lines = 1) } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp)) { HomeKind.entries.forEach { k -> val on = lay.kind == k
            Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.home else p.s2).tap { if (!on) { if (saved.kind == null) change(k.lay(wide), "${k.label} 모양으로 바꿨어요") else keep(k.lay(wide)) } }.semantics { selected = on }.padding(horizontal = 14.dp), Alignment.Center) { T(k.label, 14.5.sp, color = if (on) p.bg else p.ink, weight = FontWeight.SemiBold, lines = 1) } } }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onGloballyPositioned { box[0] = it }.pointerInput(wide) { awaitEachGesture {
            val down = awaitFirstDown(false, PointerEventPass.Initial); if (held != null) return@awaitEachGesture; val o = down.position
            val hit = latest.cols.indices.firstNotNullOfOrNull { i -> spot(i)?.let { (a, w) -> val k = ((o.y - a.y) / step).let { if (it < 0) -1 else it.toInt() }; if (o.x < a.x || o.x > a.x + w || o.y - a.y - k * step > tile) null else latest.cols[i].getOrNull(k)?.let { Triple(it, Offset(o.x - a.x, o.y - a.y - k * step), w) } } } ?: return@awaitEachGesture
            if (hit.second.x < hit.third - GRIP.toPx() && withTimeoutOrNull(380) { while (true) { val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }; if (c == null || !c.pressed || (c.position - o).getDistance() > viewConfiguration.touchSlop) break }; true } != null) return@awaitEachGesture
            down.consume(); moving = latest; hand = o; grab = hit.second; held0 = hit.third; held = hit.first; loose = true; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            try { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() }; val c = e.changes.firstOrNull { it.id == down.id } ?: break; if (!c.pressed) break; hand = c.position; seek() } } finally { drop() }
        } }) {
            @Composable fun tiles(i: Int) = Box(Modifier.fillMaxWidth().padding(top = 12.dp).height((STEP * lay.cols[i].size).coerceAtLeast(56.dp)).onGloballyPositioned { cols[i] = it }) { lay.cols[i].forEachIndexed { n, x -> key(x) { val y by animateDpAsState(STEP * n, if (calm) tween(0) else tween(240, easing = Ease), label = "자리")
                if (held != x) Tile(x, x in lay.big, Modifier.offset { IntOffset(0, y.roundToPx()) }.semantics { customActions = listOfNotNull(CustomAccessibilityAction("위로") { keep(saved.move(x, i, (n - 1).coerceAtLeast(0))); true }, CustomAccessibilityAction("아래로") { keep(saved.move(x, i, n + 1)); true }, if (wide) CustomAccessibilityAction("옆 줄로") { keep(saved.move(x, 1 - i, 99)); true } else null) },
                    { change(saved.drop(x), "${x.label} 칸을 뺐어요") }, { keep(saved.size(x)) }) { face(x, x in lay.big, i) } } } }
            @Composable fun top(i: Int) { Box(Modifier.fillMaxWidth()) { Box(Modifier.graphicsLayer { alpha = .38f }.clearAndSetSemantics { }) { fixed(i) }; Box(Modifier.matchParentSize().hold()) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Box(Modifier.weight(1f).height(1.dp).background(p.ln)); T("여기까지는 늘 같은 자리", 13.sp, color = p.mut, lines = 1); Box(Modifier.weight(1f).height(1.dp).background(p.ln)) } }
            @Composable fun more() { T("더 넣기", 16.sp, Modifier.padding(top = 18.dp, bottom = 8.dp), weight = FontWeight.Bold); val l = lay.spare; if (l.isEmpty()) T("모두 넣었어요", 14.sp, color = p.mut)
                FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp), Arrangement.spacedBy(8.dp)) { l.forEach { x -> Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(p.homeB).tap { keep(saved.add(x)) }.semantics(mergeDescendants = true) { contentDescription = "${x.label} 넣기" }.padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.ADD, 15.dp, p.home); T(x.label, 14.5.sp, Modifier.clearAndSetSemantics { }, p.home, FontWeight.SemiBold, 1) } } } }
            Column(Modifier.fillMaxSize().verticalScroll(roll).padding(bottom = 40.dp)) {
                if (!wide) { Box { Column { top(0) } }; Column(Modifier.padding(horizontal = 16.dp)) { tiles(0); more() } }
                else Row(Modifier.fillMaxWidth().drawBehind { val x = size.width * if (land) .337f else .46f; drawLine(p.ln, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()) }) { val side = if (land) 24.dp else 18.dp
                    Column(Modifier.weight(if (land) .337f else .46f)) { top(0); Column(Modifier.padding(horizontal = 16.dp)) { tiles(0) } }; Column(Modifier.weight(if (land) .663f else .54f)) { top(1); Column(Modifier.padding(horizontal = side)) { tiles(1); more() } } } }
            held?.let { x -> Tile(x, x in lay.big, Modifier.zIndex(2f).offset { IntOffset((hand.x - grab.x).roundToInt(), (hand.y - grab.y).roundToInt()) }.width(with(d) { held0.toDp() }), {}, {}, true) { face(x, x in lay.big, lay.cols.indexOfFirst { l -> x in l }.coerceAtLeast(0)) } } } } }

@Composable
private fun Tile(x: HomePart, big: Boolean, modifier: Modifier, out: () -> Unit, size: () -> Unit, up: Boolean = false, face: @Composable () -> Unit) { val p = LocalPalette.current; val shape = RoundedCornerShape(20.dp); var tall by remember { mutableIntStateOf(1) }
    Box(modifier.fillMaxWidth().height(TILE)) {
        Row(Modifier.fillMaxSize().shadow(if (up) 14.dp else 2.dp, shape).background(p.bg, shape).border(1.dp, p.ln, shape).semantics { contentDescription = "${x.label} 칸" }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, end = 6.dp).clipToBounds().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(.6f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }) {
                // 칸의 위쪽 빈자리는 접어서 보인다
                Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, true).offset(y = (if (x == HomePart.MEMO || x == HomePart.WAYS) -2 else -11).dp).onSizeChanged { tall = it.height }.clearAndSetSemantics { }) { face() }
                if (tall <= 20) Column(Modifier.align(Alignment.CenterStart)) { T(x.label, 18.sp, weight = FontWeight.Bold, lines = 1); T("아직 보일 것이 없어요", 13.sp, color = p.mut, lines = 1) }
                Box(Modifier.matchParentSize().hold()) }
            if (x.sized) Box(Modifier.heightIn(min = 44.dp).tap("크기 바꾸기", onClick = size).semantics { contentDescription = "${x.label} 크기, ${if (big) "크게" else "작게"}" }, Alignment.Center) { T(if (big) "크게" else "작게", 13.5.sp, Modifier.clearAndSetSemantics { }.clip(RoundedCornerShape(12.dp)).background(p.homeB).padding(horizontal = 11.dp, vertical = 5.dp), p.home, FontWeight.SemiBold, 1) }
            Box(Modifier.width(GRIP).fillMaxHeight(), Alignment.Center) { Icon(Glyph.GRIP, 22.dp, p.mut) } }
        Box(Modifier.offset((-14).dp, (-14).dp).size(44.dp).tap(onClick = out).semantics { contentDescription = "${x.label} 빼기" }, Alignment.Center) { Box(Modifier.size(25.dp).clip(CircleShape).background(p.mut), Alignment.Center) { Spacer(Modifier.size(11.dp, 2.4.dp).background(p.bg, CircleShape)) } } } }
