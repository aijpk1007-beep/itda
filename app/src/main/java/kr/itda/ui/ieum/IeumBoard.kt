package kr.itda.ui.ieum

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.itda.core.IeumDesk
import kr.itda.core.Pt
import kr.itda.core.Room
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap

/** 이음판. 손가락은 카드를 옮기고 빈 곳을 밀며, S펜은 어디서든 바로 쓴다. 두 손가락은 확대와 축소다 */
@Composable
fun IeumBoard(i: IeumState, wide: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current; val ie = i.now ?: return; val pan = i.pan; val cam = remember(i.id, i.page) { i.camera() }; val density = LocalDensity.current.density; cam.density = density
    val desk = remember(ie.things, i.sizes, i.s.memos) { IeumDesk(ie.things, i.sizes) }
    val scope = rememberCoroutineScope(); val view = LocalView.current
    var drag by remember(i.id, i.page) { mutableStateOf<Pair<Set<String>, Offset>?>(null) }
    var line by remember { mutableStateOf<List<Pt>>(emptyList()) }
    var tie by remember { mutableStateOf<Pair<String, Pt>?>(null) }
    val ink = remember(i.id, i.page) { arrayOf<Any?>(null, 0L) }
    LaunchedEffect(i.flash) { if (i.flash.isNotEmpty()) { delay(1600); i.flash = emptySet() } }
    // 처음 열 때 휴대폰은 전체, 태블릿은 100%로 보인다
    LaunchedEffect(cam, cam.size) { if (cam.fresh && cam.size.width > 0) { cam.fresh = false; val all = desk.whole(pan); if (!wide && i.s.prefs.ties.fit || all != null && (i.flash.isNotEmpty() || (all.w + 60) * density > cam.size.width || (all.h + 170) * density > cam.size.height)) cam.fit(all, 60f, 90f, if (wide) 1f else 1.3f) else if (all != null) { cam.home(); cam.move(Offset((30 - all.x) * density, (70 - all.y) * density)) } } }
    LaunchedEffect(cam, cam.cover) { if (cam.whole && !cam.fresh) cam.fit(desk.whole(pan), 60f, if (cam.cover > 0) 14f else 90f) }
    fun moved(id: String): Offset = drag?.takeIf { id in it.first }?.second ?: Offset.Zero
    fun room(id: String): Room? = desk.room(pan, id)?.let { r -> val o = moved(id); Room(r.x + o.x, r.y + o.y, r.w, r.h) }

    val gesture = rememberUpdatedState<suspend androidx.compose.ui.input.pointer.AwaitPointerEventScope.(PointerInputChange, Array<Job?>) -> Unit> { down, fling ->
        val pen = down.type == PointerType.Stylus || down.type == PointerType.Eraser; val start = down.position; val at = cam.at(start); val slop = viewConfiguration.touchSlop
        val rub = i.hand == Hand.ERASE || down.type == PointerType.Eraser; val links = i.hand == Hand.LINK && !rub; val writes = !rub && !links && (pen || i.hand == Hand.PEN)
        val hit = desk.hit(pan, at); var going = false; var pinch = false; val v = VelocityTracker(); val pts = arrayListOf(at); var last = start
        if (rub && !i.quiet) i.rub(at)
        val ids = if (hit != null && !i.quiet && !rub && !links && !writes) i.moving(hit).toSet() else null
        while (true) {
            val e = awaitPointerEvent(); val on = e.changes.filter { it.pressed }
            if (on.size > 1 && !(pen && going)) {
                pinch = true; drag = null; line = emptyList(); tie = null
                val a = on[0]; val b = on[1]; val was = (a.previousPosition - b.previousPosition).getDistance(); val new = (a.position - b.position).getDistance(); val m0 = (a.previousPosition + b.previousPosition) / 2f; val m1 = (a.position + b.position) / 2f
                cam.move(m1 - m0); if (was > 10) cam.zoom(new / was, m1)
                e.changes.forEach { it.consume() }; continue
            }
            val c = e.changes.firstOrNull { it.id == down.id }
            if (c == null || !c.pressed) {
                e.changes.forEach { it.consume() }
                if (pinch) { if (on.isEmpty()) break else continue }
                val end = cam.at(c?.position ?: last)
                if (i.quiet) { if (going) fling(scope, fling, cam, v) }
                else if (rub) {}
                else if (links) {
                    val other = desk.hit(pan, end)
                    if (going) { if (hit != null && other != null && other != hit) i.link(hit, other) }
                    else if (hit != null) { val f = i.from; if (f != null && f != hit) i.link(f, hit) else i.from = if (f == hit) null else hit }
                } else if (writes) {
                    if (going) {
                        val near = (ink[0] as String?)?.takeIf { k -> k in pan.spots && System.currentTimeMillis() - (ink[1] as Long) < 1500 && desk.room(pan, k)?.let { r -> pts.any { r.has(it, 46f) } } == true }
                        ink[0] = i.wrote(thin(pts), near); ink[1] = System.currentTimeMillis()
                    } else if (pen) i.sel = if (i.sel == hit) null else hit
                } else if (ids != null) { val d = drag; if (going && d != null) i.move(d.first.toList(), d.second.x, d.second.y) else if (!going) i.sel = if (i.sel == hit) null else hit }
                else if (!going) i.sel = null else fling(scope, fling, cam, v)
                break
            }
            if (pinch) { c.consume(); continue }
            v.addPosition(c.uptimeMillis, c.position); last = c.position
            if (!going) { if ((c.position - start).getDistance() < if (pen) slop * .35f else slop) { continue }; going = true; if (ids != null) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); i.sel = null } }
            c.consume(); val now = cam.at(c.position)
            when {
                i.quiet -> cam.move(c.positionChange())
                rub -> { c.historical.forEach { i.rub(cam.at(it.position)) }; i.rub(now) }
                links -> if (hit != null) tie = hit to now else cam.move(c.positionChange())
                writes -> { c.historical.forEach { pts += cam.at(it.position) }; pts += now; line = pts.toList() }
                ids != null -> drag = ids to Offset(now.x - at.x, now.y - at.y)
                else -> cam.move(c.positionChange())
            }
        }
        drag = null; line = emptyList(); tie = null
    }
    Box(modifier.fillMaxSize().clipToBounds().background(p.desk).onSizeChanged { cam.size = it }.onGloballyPositioned { i.desk = it.boundsInRoot() }.semantics { contentDescription = "이음판" }.pointerInput(cam) {
        val fling = arrayOf<Job?>(null)
        awaitEachGesture { val d = awaitFirstDown(); fling[0]?.cancel(); d.consume(); gesture.value(this, d, fling) }
    }) {
        val dot = p.mut.copy(alpha = if (p.dark) .22f else .2f); val flash = i.flash; val over = i.over; val sel = i.sel; val from = i.from
        Canvas(Modifier.fillMaxSize()) {
            var step = 26 * cam.unit; while (step < 14.dp.toPx()) step *= 2
            val x0 = ((cam.x % step) + step) % step; val y0 = ((cam.y % step) + step) % step; val l = ArrayList<Offset>()
            var y = y0; while (y < size.height) { var x = x0; while (x < size.width) { l += Offset(x, y); x += step }; y += step }
            drawPoints(l, PointMode.Points, dot, 1.6.dp.toPx(), StrokeCap.Round)
            withTransform({ translate(cam.x, cam.y); scale(cam.unit, cam.unit, Offset.Zero) }) {
                fun lines(group: Boolean) = pan.lines.filter { (a, b) -> (a in pan.groups || b in pan.groups) == group }.forEach { (a, b) -> val u = room(a)?.mid; val w = room(b)?.mid; if (u != null && w != null) { val m = (u.x + w.x) / 2; drawPath(Path().apply { moveTo(u.x, u.y); cubicTo(m, u.y, m, w.y, w.x, w.y) }, p.mut, style = Stroke(2.6f, cap = StrokeCap.Round)) } }
                lines(true)
                for (g in pan.groups.keys) { val r = room(g) ?: continue; val hue = p.hue(ie[g]?.color ?: 0); val o = Offset(r.x, r.y); val z = Size(r.w, r.h)
                    drawRoundRect(p.desk, o, z, CornerRadius(20f)); drawRoundRect(p.hueSoft(ie[g]?.color ?: 0).copy(alpha = .55f), o, z, CornerRadius(20f))
                    drawRoundRect(if (g == over || g in flash || g == sel || g == from) p.tabs[4] else hue.copy(alpha = .55f), o, z, CornerRadius(20f), Stroke(if (g == over || g == sel || g == from || g in flash) 3f else 1.6f)) }
                lines(false)
                tie?.let { (a, to) -> room(a)?.mid?.let { drawLine(p.tabs[4], Offset(it.x, it.y), Offset(to.x, to.y), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(9f, 7f))) } }
            }
        }
        val tops = remember(pan, desk) { desk.sketch(pan)?.tree?.let { t -> (if (t.it == kr.itda.core.Twig.TOP) t.kids else listOf(t)).filter { it.kids.isNotEmpty() }.map { it.it } }.orEmpty().toSet() }
        CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
            for (g in pan.groups.keys) key(g) { val t = ie[g]; if (t != null) Placed(i, cam, desk.room(pan, g), { moved(g) }, g, t) { if (t.label == null) T(t.text.ifBlank { "이름 쓰기" }, 17.sp, Modifier.padding(start = 18.dp, top = 13.dp), if (t.text.isBlank()) p.mut else p.hue(t.color), FontWeight.Bold, 1) } }
            for (id in pan.spots.keys) key(id) { val t = ie[id]; if (t != null) Placed(i, cam, desk.room(pan, id), { moved(id) }, id, t) { ThingCard(i, t, id == sel || id == from || id == over || id in flash, id in tops, it) } }
        }
        if (line.isNotEmpty()) Canvas(Modifier.fillMaxSize()) { val l = line; withTransform({ translate(cam.x, cam.y); scale(cam.unit, cam.unit, Offset.Zero) }) { drawPath(inkPath(l.flatMap { listOf(it.x, it.y) }), p.home, style = Stroke(2.6f, cap = StrokeCap.Round)) } }
        if (pan.empty && i.panel == null && i.hand != Hand.PEN && !i.quiet) Start(i, Modifier.align(Alignment.Center))
        if (!i.quiet) ZoomBar(cam, Modifier.align(Alignment.TopStart).padding(10.dp)) { cam.fit(desk.whole(pan), 60f, 90f) }
        else Row(Modifier.align(Alignment.BottomCenter).padding(16.dp).height(48.dp).clip(RoundedCornerShape(16.dp)).background(p.tabs[4]).tap { i.quiet = false }.padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.CLOSE, 18.dp, p.onAccent); T("보기 끝내기", 15.sp, color = p.onAccent, weight = FontWeight.Bold) }
        if (!i.quiet) Dock(i, wide)
    }
}

/** 판의 자리에 놓인 카드나 묶음의 이름 */
@Composable
private fun Placed(i: IeumState, cam: Camera, r: Room?, moved: () -> Offset, id: String, t: Thing, body: @Composable (Modifier) -> Unit) {
    if (r == null) return; val name = i.title(t).ifBlank { "이름 없음" }
    Box(Modifier.wrapContentSize(Alignment.TopStart, true).graphicsLayer { val o = moved(); transformOrigin = TransformOrigin(0f, 0f); scaleX = cam.zoom; scaleY = cam.zoom; translationX = (r.x + o.x) * cam.unit + cam.x; translationY = (r.y + o.y) * cam.unit + cam.y }.size(r.w.dp, r.h.dp)
        .semantics(mergeDescendants = true) { contentDescription = (if (t.kind == ThingKind.GROUP) "묶음 " else "카드 ") + name; selected = i.sel == id; onClick { if (i.hand == Hand.LINK) { val f = i.from; if (f != null && f != id) i.link(f, id) else i.from = id } else i.sel = if (i.sel == id) null else id; true } }) { body(Modifier.fillMaxSize()) }
}

private fun fling(scope: kotlinx.coroutines.CoroutineScope, job: Array<Job?>, cam: Camera, v: VelocityTracker) {
    val s = v.calculateVelocity(); if (kotlin.math.hypot(s.x, s.y) < 200f) return
    job[0] = scope.launch { var was = Offset.Zero; AnimationState(Offset.VectorConverter, Offset.Zero, Offset(s.x, s.y)).animateDecay(exponentialDecay(1.6f)) { cam.move(value - was); was = value } }
}
/** 가까이 붙은 점을 솎는다 */
private fun thin(l: List<Pt>): List<Pt> { val o = arrayListOf(l.first()); l.forEach { if (dist(o.last(), it) > 1.2f) o += it }; if (o.size == 1) o += Pt(o[0].x + .5f, o[0].y); return o }

@Composable
fun ZoomBar(cam: Camera, modifier: Modifier, all: () -> Unit) {
    val p = LocalPalette.current; fun mid() = Offset(cam.size.width / 2f, (cam.size.height - cam.cover) / 2f)
    Row(modifier.shadow(6.dp, RoundedCornerShape(14.dp)).background(p.bg).hold(), verticalAlignment = Alignment.CenterVertically) {
        IconTap(Glyph.LESS, "작게", size = 17.dp, box = 46.dp) { cam.zoom(.8f, mid()) }
        Box(Modifier.width(48.dp).height(46.dp).tap("100%로") { cam.zoom(1 / cam.zoom, mid()) }, Alignment.Center) { T("${(cam.zoom * 100).roundToInt()}%", 14.sp, lines = 1) }
        IconTap(Glyph.ADD, "크게", size = 17.dp, box = 46.dp) { cam.zoom(1.25f, mid()) }
        Box(Modifier.height(46.dp).tap("전체 보기", onClick = all).padding(start = 6.dp, end = 14.dp), Alignment.Center) { T("전체", 14.sp, lines = 1) }
    }
}

/** 빈 판에서 무엇부터 놓을지 */
@Composable
private fun Start(i: IeumState, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.padding(20.dp).widthIn(max = 380.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        T("무엇부터 놓을까요", 20.sp, Modifier.padding(bottom = 16.dp), weight = FontWeight.Bold)
        Source.entries.take(6).chunked(3).forEach { r -> Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) { r.forEach { x -> Column(Modifier.width(98.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).tap { i.panel = x }.padding(vertical = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { SourceIcon(x, 38.dp); T(x.label, 14.sp, weight = FontWeight.Medium, lines = 1) } } } }
    }
}

@Composable
internal fun DockTap(g: Glyph, t: String, on: Boolean = false, color: Color = LocalPalette.current.ink, onClick: () -> Unit) {
    val p = LocalPalette.current; val c = if (on) p.tabs[4] else color
    Column(Modifier.widthIn(min = 52.dp).height(56.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.tabsB[4] else Color.Transparent).tap(onClick = onClick).semantics { selected = on }.padding(horizontal = 7.dp), Arrangement.Center, Alignment.CenterHorizontally) { Icon(g, 20.dp, c); T(t, 12.sp, color = c, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }
}
@Composable
internal fun Shelf(modifier: Modifier = Modifier, body: @Composable () -> Unit) { val p = LocalPalette.current; Row(modifier.shadow(10.dp, RoundedCornerShape(18.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(18.dp)).hold().horizontalScroll(rememberScrollState()).padding(5.dp), verticalAlignment = Alignment.CenterVertically) { body() } }

@Composable
private fun BoxScope.Dock(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; if (i.panel != null && !wide) return
    val t = i.sel?.let { i.now?.get(it) }
    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        if (t != null && i.hand == Hand.MOVE) Shelf {
            val g = t.kind == ThingKind.GROUP
            if (!g && t.kind != ThingKind.TEXT && t.kind != ThingKind.INK) DockTap(Glyph.GO, "열기") { i.goTo(t) }
            if (g || t.kind == ThingKind.TEXT || t.kind == ThingKind.MEMO || t.kind == ThingKind.TODO) DockTap(Glyph.PEN, "고치기") { i.naming = t.id }
            if (t.kind == ThingKind.TODO) DockTap(Glyph.OK, if (i.done(t)) "다시 하기" else "끝냄") { i.check(t) }
            if (!g && t.kind != ThingKind.INK) DockTap(Glyph.TOWARD, "가운데로") { i.mid(t.id) }
            if (g) DockTap(Glyph.FILL, "색") { i.hue(t.id) }
            DockTap(Glyph.TRASH, if (g) "묶음 풀기" else "판에서 빼기", color = p.sun) { i.off(t.id) }
        }
        Shelf {
            fun hand(h: Hand) { i.hand = h; i.sel = null; i.from = null; if (h != Hand.MOVE && !wide) i.panel = null
                i.s.notice = when (h) { Hand.LINK -> kr.itda.ui.cal.Notice("카드에서 카드로 끌어 이어요. 이은 것을 다시 이으면 풀려요"); Hand.PEN -> kr.itda.ui.cal.Notice("손가락으로 쓰거나, 카드 둘 이상을 둘러 묶어 보세요"); else -> null } }
            for ((h, g) in listOf(Hand.MOVE to Glyph.HAND, Hand.LINK to Glyph.JOIN, Hand.PEN to Glyph.PEN, Hand.ERASE to Glyph.ERASER)) DockTap(g, h.label, i.hand == h) { hand(h) }
            Spacer(Modifier.padding(horizontal = 4.dp).width(1.dp).height(38.dp).background(p.ln))
            DockTap(Glyph.TRAY_IN, "가져오기", i.panel != null) { i.panel = if (i.panel == null) Source.CAL else null; i.hand = Hand.MOVE; i.sel = null }
            DockTap(Glyph.PAGES, "가지런히") { i.tidy() }
        }
    }
}
