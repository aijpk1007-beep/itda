package kr.itda.ui.ieum

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.IeumDesk
import kr.itda.core.MindMap
import kr.itda.core.Pt
import kr.itda.core.Room
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.Twig
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap

private const val HIGH = IeumDesk.LEAF

/** 마인드맵 그림. 가지를 끌어 다른 가지에 놓으면 그 아래로 옮긴다. 만들기 전에 미리 보는 창도 이것을 쓴다 */
@Composable
fun MapPicture(i: IeumState, m: MindMap, things: Map<String, Thing>, cam: Camera, sel: String?, bottom: Float, modifier: Modifier, onPick: (String?) -> Unit, onMove: (String, String) -> Unit, onFold: (String) -> Unit) {
    val p = LocalPalette.current; val density = LocalDensity.current.density; cam.density = density; val view = LocalView.current
    val chart = remember(m, things, i.sizes, i.s.events, i.s.todos, i.s.memos) { val z = i.sizes as? Sizer; IeumDesk(things, i.sizes).chart(m) { n, top -> val t = things[n.it]; if (t == null) 90f else z?.leaf(t, n.label?.let(things::get), top) ?: 150f } }
    var drag by remember { mutableStateOf<Pair<String, Offset>?>(null) }; var over by remember { mutableStateOf<String?>(null) }
    val all = Room(0f, 0f, chart.w, chart.h)
    LaunchedEffect(cam, cam.size, cam.fresh) { if (cam.fresh && cam.size.width > 0) { cam.fresh = false; val s = cam.size.width / density / chart.w; if (s < 1f || chart.h > cam.size.height / density) cam.fit(all, 0f, bottom, 1f) else { cam.home(); cam.move(Offset((cam.size.width - chart.w * density).coerceAtLeast(0f) / 3, (cam.size.height - (chart.h + bottom) * density).coerceAtLeast(0f) / 3)) } } }
    val leaves = rememberUpdatedState(chart); val pick = rememberUpdatedState(onPick); val move = rememberUpdatedState(onMove); val fold = rememberUpdatedState(onFold); val now = rememberUpdatedState(sel)
    fun hit(at: Pt) = leaves.value.leaves.lastOrNull { at.x in it.x..it.x + it.w && at.y in it.y - 4..it.y + HIGH + 4 }
    Box(modifier.clipToBounds().background(p.bg).onSizeChanged { cam.size = it }.semantics { contentDescription = "마인드맵" }.pointerInput(cam) {
        awaitEachGesture {
            val down = awaitFirstDown(); down.consume(); val at = cam.at(down.position); val c0 = leaves.value
            val knob = c0.leaves.lastOrNull { it.twig.kids.isNotEmpty() && it.up != null && dist(Pt(it.x + it.w + 11, it.y + HIGH / 2), at) < 17 }
            val n = if (knob == null) hit(at) else null; val root = c0.leaves.firstOrNull { it.up == null && it.id == n?.id } != null && !(m.many && m.apart && n?.id != Twig.LOOSE)
            var going = false; var pinch = false
            while (true) {
                val e = awaitPointerEvent(); val on = e.changes.filter { it.pressed }
                if (on.size > 1) { pinch = true; drag = null; over = null; val a = on[0]; val b = on[1]; val w0 = (a.previousPosition - b.previousPosition).getDistance(); val m1 = (a.position + b.position) / 2f; cam.move(m1 - (a.previousPosition + b.previousPosition) / 2f); if (w0 > 10) cam.zoom((a.position - b.position).getDistance() / w0, m1); e.changes.forEach { it.consume() }; continue }
                val c = e.changes.firstOrNull { it.id == down.id }
                if (c == null || !c.pressed) {
                    e.changes.forEach { it.consume() }; if (pinch && on.isNotEmpty()) continue
                    if (!pinch) { val o = over; if (going && n != null && o != null) move.value(n.id, o) else if (!going) { if (knob != null) fold.value(knob.id) else pick.value(n?.id) } }
                    break
                }
                if (pinch) { c.consume(); continue }
                if (!going) { if ((c.position - down.position).getDistance() < viewConfiguration.touchSlop) continue; going = true; if (n != null && !root) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                c.consume()
                if (n != null && !root) { val q = cam.at(c.position); drag = n.id to Offset(q.x - at.x, q.y - at.y); over = hit(q)?.id?.takeIf { it != n.id && n.twig.find(it) == null } } else cam.move(c.positionChange())
            }
            drag = null; over = null
        }
    }) {
        Canvas(Modifier.fillMaxSize()) { withTransform({ translate(cam.x, cam.y); scale(cam.unit, cam.unit, Offset.Zero) }) {
            for (n in chart.leaves) { val u = n.up?.let(chart.at::get) ?: continue; val x = u.x + u.w; val y = u.y + HIGH / 2; val b = n.y + HIGH / 2; val mid = (x + n.x) / 2; drawPath(Path().apply { moveTo(x, y); cubicTo(mid, y, mid, b, n.x, b) }, if (n.hue < 0) p.tabs[4] else p.hue(n.hue), style = Stroke(2.4f, cap = StrokeCap.Round)) }
            for ((a, b) in m.cross) { val u = chart.at[a] ?: continue; val w = chart.at[b] ?: continue; val r = maxOf(u.x + u.w, w.x + w.w) + 34; drawPath(Path().apply { moveTo(u.x + u.w, u.y + HIGH / 2); cubicTo(r, u.y + HIGH / 2, r, w.y + HIGH / 2, w.x + w.w, w.y + HIGH / 2) }, p.mut, style = Stroke(1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f)))) }
        } }
        CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
            for (n in chart.leaves) key(n.id) { things[n.id]?.let { t -> LeafCard(i, cam, n, t, n.twig.label?.let(things::get), n.id in m.unsure, sel == n.id, over == n.id, { drag?.takeIf { it.first == n.id }?.second ?: Offset.Zero }, { onPick(n.id) }) { onFold(n.id) } } }
        }
    }
}

/** 가지 하나와 그 끝의 접기 단추 */
@Composable
private fun LeafCard(i: IeumState, cam: Camera, n: IeumDesk.Leaf, t: Thing, label: Thing?, unsure: Boolean, sel: Boolean, over: Boolean, drag: () -> Offset, pick: () -> Unit, fold: () -> Unit) {
    val p = LocalPalette.current; val hide = i.shown.let { it != null && !n.top && n.id != Twig.LOOSE && n.id !in it } && i.pre == null
    fun Modifier.at(dx: Float, dy: Float) = wrapContentSize(Alignment.TopStart, true).graphicsLayer { val o = drag(); transformOrigin = TransformOrigin(0f, 0f); scaleX = cam.zoom; scaleY = cam.zoom; translationX = (n.x + dx + o.x) * cam.unit + cam.x; translationY = (n.y + dy + o.y) * cam.unit + cam.y }
    val hue = if (n.hue < 0) p.tabs[4] else p.hue(n.hue); val on = sel || over; val shape = RoundedCornerShape(if (n.top) 16.dp else 12.dp)
    Row(Modifier.at(0f, 0f).size(n.w.dp, HIGH.dp).clip(shape).background(when { hide -> p.s2; n.top -> p.tabs[4]; t.kind == ThingKind.MEMO -> p.slip; n.id == Twig.LOOSE -> p.s2; else -> p.sf })
        .border(if (on) 2.5.dp else 1.5.dp, if (on) p.tabs[4] else if (unsure) p.sun else if (n.top) Color.Transparent else hue.copy(alpha = .6f), shape)
        .semantics(mergeDescendants = true) { contentDescription = "가지 " + if (hide) "가림" else i.title(t); selected = sel; onClick { pick(); true } }.padding(horizontal = 13.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        val ink = if (n.top) p.onAccent else p.ink
        if (hide) T("?", 17.sp, color = p.mut, weight = FontWeight.Bold)
        else if (label != null || t.kind == ThingKind.INK) InkPicture(label ?: t, if (n.top) p.onAccent else p.home, Modifier.fillMaxSize().padding(vertical = 6.dp), true, n.top)
        else { val done = i.done(t); if (t.kind != ThingKind.MEMO) glyph(t, done)?.let { Icon(it, 17.dp, if (n.top) ink else tint(t)) }
            if (t.kind == ThingKind.MEMO) HandText(i.brief(i.title(t), 24), 22.sp, color = if (n.top) p.ink else p.ink, lines = 1)
            else T(i.brief(i.title(t).ifBlank { "이름 없음" }, 26), if (n.top) 17.sp else 15.sp, color = if (done) p.mut else ink, weight = if (n.top) FontWeight.Bold else FontWeight.Normal, lines = 1, strike = done) }
    }
    if (n.twig.kids.isNotEmpty() && n.up != null) Box(Modifier.at(n.w, HIGH / 2 - 11).size(22.dp).clip(CircleShape).background(if (n.hidden > 0) hue else p.bg).border(1.5.dp, hue, CircleShape).semantics { contentDescription = if (n.hidden > 0) "펴기" else "접기"; onClick { fold(); true } }, Alignment.Center) { if (n.hidden > 0) T("${n.hidden}", 11.sp, color = p.onAccent, weight = FontWeight.Bold, lines = 1, height = 1.sp) else Icon(Glyph.LESS, 11.dp, hue) }
}

@Composable
fun IeumMap(i: IeumState, wide: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current; val ie = i.now ?: return; val m0 = ie.map
    if (m0 == null) { Column(modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        T("아직 마인드맵이 없어요", 20.sp, weight = FontWeight.Bold); T("판에서 잇고 묶은 뒤 바꿔 보세요", 15.sp, Modifier.padding(vertical = 14.dp), p.mut); Go(Glyph.BRANCH, "지금 판으로 만들기") { i.sketch() }
    }; return }
    // 모르는 것만 볼 때는 그 가지와 거기까지 가는 길만 남긴다
    val m = remember(m0, i.onlyUnsure) { if (!i.onlyUnsure) m0 else { fun cut(t: Twig): Twig? { val k = t.kids.mapNotNull(::cut); return if (t.it in m0.unsure || k.isNotEmpty()) t.copy(kids = k) else null }; m0.copy(tree = cut(m0.tree) ?: m0.tree.copy(kids = emptyList()), folded = emptySet()) } }
    val cam = remember(i.id, i.mapOn, m0.apart) { i.camera() }
    fun pick(x: String?) { val h = i.shown; if (x != null && h != null && x !in h && m0.topics.none { it.it == x }) i.shown = h + x
        // 고른 것을 한 번 더 누르면 크게 보인다. 가지에는 글이 짧게 잘려 있다
        if (x == null || x != i.sel) i.sel = x else { val t = ie[x]; if (h != null || t == null || t.kind == ThingKind.GROUP) i.sel = null else i.see(t) } }
    Box(modifier.fillMaxSize()) {
        if (i.list) LazyColumn(Modifier.fillMaxSize().background(p.bg), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 150.dp)) {
            val rows = ArrayList<Pair<Twig, Int>>(); fun go(t: Twig, d: Int) { rows += t to d; if (t.it !in m.folded) t.kids.forEach { go(it, d + 1) } }; m.topics.forEach { go(it, 0) }
            items(rows, { it.first.it }) { (n, d) -> val t = ie[n.it] ?: return@items; val hide = d > 0 && i.shown.let { it != null && n.it !in it }
                Row(Modifier.fillMaxWidth().padding(start = (d * 22).dp).heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp)).background(if (i.sel == n.it) p.tabsB[4] else Color.Transparent).tap { pick(n.it) }.semantics { selected = i.sel == n.it }.padding(end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (n.kids.isEmpty()) Box(Modifier.width(34.dp), Alignment.Center) { Box(Modifier.size(6.dp).clip(CircleShape).background(p.mut)) } else Box(Modifier.size(34.dp, 48.dp).tap(if (n.it in m.folded) "펴기" else "접기") { fold(i, n.it) }, Alignment.Center) { Icon(if (n.it in m.folded) Glyph.RIGHT else Glyph.DOWN, 16.dp, p.mut) }
                    if (hide) T("?", 17.sp, color = p.mut, weight = FontWeight.Bold) else { val l = n.label?.let(ie::get) ?: t.takeIf { it.kind == ThingKind.INK }
                        if (l != null) InkPicture(l, p.home, Modifier.size(120.dp, 38.dp), true) else { glyph(t, i.done(t))?.let { Icon(it, 17.dp, tint(t)) }; T(i.title(t).ifBlank { "이름 없음" }, if (d == 0) 17.sp else 15.sp, Modifier.weight(1f), if (i.done(t)) p.mut else p.ink, if (d == 0) FontWeight.Bold else FontWeight.Normal, 3, strike = i.done(t)) } }
                    if (n.it in m.unsure) T("모름", 12.sp, color = p.sun, weight = FontWeight.Bold)
                }
            }
        } else MapPicture(i, m, ie.things, cam, i.sel, 76f, Modifier.fillMaxSize(), ::pick, { a, b -> i.editMap { it.copy(tree = it.tree.move(a, b), folded = it.folded - b) } }) { fold(i, it) }
        if (!i.list) ZoomBar(cam, Modifier.align(Alignment.TopStart).padding(10.dp)) { cam.fresh = true }
        MapDock(i, ie.things)
    }
}
private fun fold(i: IeumState, x: String) = i.editMap { it.copy(folded = if (x in it.folded) it.folded - x else it.folded + x) }

@Composable
private fun BoxScope.MapDock(i: IeumState, things: Map<String, Thing>) {
    val p = LocalPalette.current; val m = i.now?.map ?: return
    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        val x = i.sel; val t = x?.let(things::get)
        if (i.shown != null) {
            if (x != null && t != null && m.topics.none { it.it == x }) Shelf { DockTap(Glyph.OK, "알아요") { i.editMap { it.copy(unsure = it.unsure - x) }; i.sel = null }; DockTap(Glyph.LOOP, "모르겠어요", color = p.sun) { i.editMap { it.copy(unsure = it.unsure + x) }; i.sel = null } }
            Shelf { DockTap(Glyph.EYE, "모두 가리기") { i.shown = emptySet(); i.sel = null }; if (m.unsure.isNotEmpty()) DockTap(Glyph.LOOP, "모르는 것 ${m.unsure.size}", i.onlyUnsure) { i.onlyUnsure = !i.onlyUnsure; i.shown = emptySet(); i.sel = null; i.camera().fresh = true }; DockTap(Glyph.CLOSE, "끝내기") { i.shown = null; i.onlyUnsure = false; i.sel = null } }
        } else if (x != null && t != null) Shelf {
            DockTap(Glyph.PAGES, "판에 펼치기") { i.spreading = x }; if (x != Twig.LOOSE) DockTap(Glyph.ADD, "가지") { val n = i.twig(x); i.sel = n; i.naming = n }
            if (t.kind != ThingKind.TEXT && t.kind != ThingKind.GROUP && t.kind != ThingKind.INK) DockTap(Glyph.GO, "열기") { i.goTo(t) }
            if (t.kind == ThingKind.TODO) DockTap(Glyph.OK, if (i.done(t)) "다시 하기" else "끝냄") { i.check(t) }
            if (t.kind in listOf(ThingKind.TEXT, ThingKind.GROUP, ThingKind.MEMO, ThingKind.TODO) && x != Twig.TOP) DockTap(Glyph.PEN, "고치기") { if (t.kind == ThingKind.MEMO) i.amend(t) else i.naming = x }
            if (x != Twig.TOP && x != Twig.LOOSE && t.kind !in listOf(ThingKind.TODO, ThingKind.EVENT, ThingKind.WORK, ThingKind.INK)) { DockTap(Glyph.BOX_DONE, "할 일로") { i.toTodo(x) }; DockTap(Glyph.CALENDAR, "일정으로") { i.toEvent(x) } }
            if (x != m.tree.it) DockTap(Glyph.TRASH, "지우기", color = p.sun) { i.cut(x) }
        }
    }
}

/** 만들기 전에 모양을 보고 고친다 */
@Composable
fun PreviewSheet(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; val x = i.pre ?: return; val m = x.map; val n = m.topics.count { it.it != Twig.LOOSE }
    val cam = remember(m.apart) { Camera() }
    Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기") { i.pre = null }, Alignment.Center) {
        Column(Modifier.padding(if (wide) 28.dp else 10.dp).fillMaxSize().clip(RoundedCornerShape(24.dp)).background(p.bg).tap("") {}.padding(18.dp)) {
            T(if (m.many) "주제가 ${n}개예요" else "이렇게 바뀌어요", 20.sp, weight = FontWeight.Bold)
            if (m.many) Segments(listOf(true to "주제마다 따로", false to "하나로 모으기"), m.apart, Modifier.padding(top = 8.dp)) { i.pre = Preview(m.copy(apart = it), x.things) }
            T("자리가 틀린 가지는 끌어서 다른 가지 위에 놓으세요. 판은 그대로 남아요", 14.sp, Modifier.padding(vertical = 8.dp), p.mut)
            MapPicture(i, m, x.things, cam, null, 0f, Modifier.fillMaxWidth().weight(1f).border(1.dp, p.ln, RoundedCornerShape(14.dp)), {}, { a, b -> i.pre = Preview(m.copy(tree = m.tree.move(a, b)), x.things) }) { k -> i.pre = Preview(m.copy(folded = if (k in m.folded) m.folded - k else m.folded + k), x.things) }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) { Quiet("판으로 돌아가기") { i.pre = null }; Go(null, "마인드맵 만들기") { i.adopt() } }
        }
    }
}

@Composable
fun Go(g: Glyph?, t: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) { val p = LocalPalette.current; Row(modifier.height(48.dp).clip(RoundedCornerShape(15.dp)).background(if (enabled) p.tabs[4] else p.s2).then(if (enabled) Modifier.tap(onClick = onClick) else Modifier).padding(horizontal = 17.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (g != null) Icon(g, 19.dp, if (enabled) p.onAccent else p.mut); T(t, 15.sp, color = if (enabled) p.onAccent else p.mut, weight = FontWeight.Bold, lines = 1) } }
@Composable
fun Quiet(t: String, modifier: Modifier = Modifier, g: Glyph? = null, soft: Boolean = false, onClick: () -> Unit) { val p = LocalPalette.current; Row(modifier.height(48.dp).clip(RoundedCornerShape(15.dp)).background(if (soft) p.tabsB[4] else Color.Transparent).tap(onClick = onClick).padding(horizontal = 14.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (g != null) Icon(g, 18.dp, if (soft) p.tabs[4] else p.ink); T(t, 15.sp, color = if (soft) p.tabs[4] else p.ink, weight = FontWeight.Medium, lines = 1) } }
