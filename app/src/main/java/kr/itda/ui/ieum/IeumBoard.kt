package kr.itda.ui.ieum

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import kr.itda.ui.Light
import kr.itda.ui.cal.ColorDots
import kr.itda.ui.cal.Notice
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.disabled
import kr.itda.core.clumps
import kr.itda.core.hueOf
import kr.itda.core.kin
import kr.itda.core.wires
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.ui.note.lassoLine
import kr.ocrnote.ui.note.trail
import kr.itda.core.EventColor
import kr.itda.core.Ieum
import kr.itda.core.Pan
import kr.ocrnote.ui.theme.OcrNoteTheme
import kr.ocrnote.ui.note.BoardPen
import kr.ocrnote.ui.note.LocalHover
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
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

/** 고른 카드에서 끄는 곳. [side]는 모서리 C, 옆 L R T B, 이음 점 l r t b 다. 자리는 화면의 점이다 */
private class Grip(val side: Char, val at: Offset) { val dot get() = side.isLowerCase() }
private fun grips(t: Thing, r: Room, cam: Camera, shut: Boolean = false): List<Grip> {
    val a = cam.on(Pt(r.x, r.y)); val b = cam.on(Pt(r.right, r.bottom)); val m = (a + b) / 2f; val d = cam.density; val out = 30 * d; val w = (b.x - a.x) / d; val h = (b.y - a.y) / d
    val picture = t.kind == ThingKind.PHOTO || t.kind == ThingKind.CLIP || t.kind == ThingKind.PAGE; val bars = t.spin.square && t.kind != ThingKind.INK && t.kind != ThingKind.GROUP
    return buildList {
        // 이음 점은 크기 막대보다 바깥에 있다
        add(Grip('l', Offset(a.x - out, m.y))); add(Grip('r', Offset(b.x + out, m.y))); add(Grip('t', Offset(m.x, a.y - out))); add(Grip('b', Offset(m.x, b.y + out)))
        if (bars && h > 26) { add(Grip('L', Offset(a.x, m.y))); add(Grip('R', Offset(b.x, m.y))) }
        if (picture && bars && w > 70) { add(Grip('T', Offset(m.x, a.y))); add(Grip('B', Offset(m.x, b.y))) }
        if (!shut) add(Grip('C', b))
    }
}

/** 이음판. 손은 카드를 고르고 옮기며 빈 곳을 민다. 펜은 노트의 펜 그대로다. 두 손가락은 언제나 확대와 축소다 */
@Composable
fun IeumBoard(i: IeumState, wide: Boolean, modifier: Modifier = Modifier, /** 문서 옆에 폈다 */ beside: Boolean = false, photos: () -> Unit = {}) {
    val p = LocalPalette.current; val ie = i.trial ?: i.now ?: return; val real = ie.pans.getOrElse(i.page) { ie.pans.first() }; val cam = remember(i.id, i.page) { i.camera() }; val density = LocalDensity.current.density; cam.density = density
    val glide = i.glide; val slid = remember(glide) { Animatable(0f) }; LaunchedEffect(glide) { if (glide != null) { slid.animateTo(1f, tween(260)); i.glide = null } }
    // 정렬하거나 펼치면 카드가 새 자리로 미끄러진다
    val pan = if (glide == null) real else real.copy(spots = real.spots.mapValues { (k, v) -> val o = glide[k]; val t = slid.value; if (o == null) v else Pt(o.x + (v.x - o.x) * t, o.y + (v.y - o.y) * t) })
    val desk = remember(ie.things, i.sizes, i.s.memos) { IeumDesk(ie.things, i.sizes) }; val pen = i.pen
    val scope = rememberCoroutineScope(); val view = LocalView.current; val hover = LocalHover.current; val context = LocalContext.current
    val kept = remember { context.getSharedPreferences("screen", 0) }; var hint by remember { mutableStateOf(!kept.getBoolean("boardHint2", false)) }
    fun learnt() { if (hint) { hint = false; kept.edit().putBoolean("boardHint2", true).apply() } }
    var drag by remember(i.id, i.page) { mutableStateOf<Pair<Set<String>, Offset>?>(null) }
    /** 카드가 아니라 그룹을 잡고 끈다 */
    var haul by remember { mutableStateOf(false) }
    var snap by remember { mutableStateOf<IeumDesk.Snap?>(null) }
    var tie by remember { mutableStateOf<Triple<String, Offset, Pt>?>(null) }
    /** 올가미로 두르는 선. 떼면 잠깐 이어진 모습을 보이고 사라진다 */
    var rope by remember { mutableStateOf(emptyList<InkPoint>()) }; var roping by remember { mutableStateOf(false) }
    LaunchedEffect(roping) { if (!roping && rope.isNotEmpty()) { delay(420); rope = emptyList() } }
    /** 끌거나 크기를 바꾸는 중이라 메뉴를 숨긴다 */
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(i.flash) { if (i.flash.isNotEmpty()) { delay(1600); i.flash = emptySet() } }
    // 처음 열 때 읽을 수 있는 크기로 보인다. 다 들어오면 전체를, 넘치면 마지막에 만지던 카드를 가운데 둔다
    fun mark(id: String) = kept.edit().putString("boardAt " + i.id, id).apply()
    LaunchedEffect(i.sel) { i.sel?.let { mark(it) } }
    LaunchedEffect(cam, cam.size) { if (cam.fresh && cam.size.width > 0) { cam.fresh = false; val all = desk.whole(pan); if (all != null && !(!wide && i.s.prefs.ties.fit) && !cam.reads(all, 30f, 90f)) { val l = i.flash.mapNotNull { desk.room(pan, pan.shown(it)) }.ifEmpty { listOfNotNull(kept.getString("boardAt " + i.id, null)?.let { desk.room(pan, it) } ?: (if (i.trip != null) pan.spots.keys.firstOrNull { it == "date:${i.s.today}" } ?: pan.spots.entries.minByOrNull { it.value.x + it.value.y }?.key else pan.spots.keys.lastOrNull())?.let { desk.room(pan, it) }) }; val x = l.minOfOrNull { it.x }; if (x == null) cam.fit(all, 30f, 90f) else { val y = l.minOf { it.y }; cam.read(Room(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y), all, 30f, 90f) } }
        else if (!wide || all != null && (i.flash.isNotEmpty() || (all.w + 60) * density > cam.size.width || (all.h + 170) * density > cam.size.height)) cam.fit(all, 30f, 90f, if (wide) 1f else 1.3f) else if (all != null) { cam.home(); cam.move(Offset((30 - all.x) * density, (40 - all.y) * density)) } } }
    LaunchedEffect(cam, cam.cover) { if (cam.whole && !cam.fresh) cam.fit(desk.whole(pan), 30f, if (cam.cover > 0) 14f else 90f) }
    // 노트의 펜과 판의 글씨를 맞춘다
    val ink = remember(ie.things, pan.spots, pan.shut) { i.inkOf(ie, pan) }
    if (pen != null) {
        SideEffect { pen.wrote = i::wrote; pen.replay = { if (it) i.undo() else i.redo() }; pen.can = { if (it) i.canUndo else i.canRedo }; pen.rubbed = { x, y -> i.rub(Pt(x, y)) }; pen.chosen = { if (!i.quiet && !i.mapOn) i.hand = Hand.PEN }; pen.show(ink) }
        val writes = i.hand == Hand.PEN && !i.quiet
        LaunchedEffect(pen, writes) { if (writes) { pen.take(); pen.idle = false } else { pen.idle = true; pen.rest() } }
        DisposableEffect(pen) { onDispose { pen.idle = true; pen.rest() } }
        LaunchedEffect(pen) { snapshotFlow { drag }.collect { d -> pen.carry(if (d == null) emptyList() else d.first.flatMap(i::strokeIds), d?.second?.x ?: 0f, d?.second?.y ?: 0f) } }
    }
    // 그룹을 끌면 안의 카드가 모두 움직인다. 그때는 그룹의 바탕과 이름과 선도 함께 간다
    fun moved(id: String): Offset = drag?.takeIf { (l, _) -> id in l || (haul || l.size > 1) && pan.groups[id]?.let { it.isNotEmpty() && l.containsAll(it) } == true }?.second ?: Offset.Zero
    fun room(id: String): Room? = desk.room(pan, id)?.let { r -> val o = moved(id); Room(r.x + o.x, r.y + o.y, r.w, r.h) }

    val lastPinch = remember { longArrayOf(0) }
    val gesture = rememberUpdatedState<suspend androidx.compose.ui.input.pointer.AwaitPointerEventScope.(PointerInputChange, Array<Job?>) -> Unit> { down, fling ->
        val start = down.position; val at = cam.at(start); val slop = viewConfiguration.touchSlop; val hands = i.hand == Hand.MOVE && !i.quiet; val palm = i.hand == Hand.PEN && down.type == PointerType.Touch && hover?.guarding() == true
        i.spot = null; val pastes = hands && !i.asking && kr.ocrnote.ui.note.PictureClip.has(view.context)
        val ropes = i.hand == Hand.LASSO && !i.quiet && !(down.type == PointerType.Touch && hover?.guarding() == true)
        val sel = i.sel?.takeIf { hands && it in pan }; val r0 = sel?.takeIf { !i.asking }?.let { desk.room(pan, it) }
        val grip = if (r0 == null) null else grips(ie[sel]!!, r0, cam, sel in pan.shut).map { it to (it.at - start).getDistance() }.filter { it.second < 22 * density }.minByOrNull { it.second + if (it.first.dot) 4 * density else 0f }?.first
        val hit = if (hands && grip == null) i.hit(desk, at) else null; val ids = hit?.let { i.moving(it).toSet() }; haul = hit in pan.groups
        // 그룹 안을 지나는 선은 누르면 선이고, 끌면 그룹이다
        val wire = if (hands && grip == null && (hit == null || hit in pan.groups)) i.cordAt(desk, at, (if (hit == null) 14f else 10f) / cam.zoom.coerceAtMost(1f)) else null
        var going = false; var held = false; var pinch = false; var spread = 0f; val v = VelocityTracker(); val was = i.now; val began = down.uptimeMillis; var last = began
        while (true) {
            // 꾹 누르면 크게 보지 않고 고르기만 한다. 크기를 바꾸거나 이을 때 쓴다
            val e = if (ids == null && wire == null && !(pastes && grip == null) || going || held || pinch) awaitPointerEvent() else withTimeoutOrNull((viewConfiguration.longPressTimeoutMillis - (last - began)).coerceAtLeast(1)) { awaitPointerEvent() }
            if (e == null) { held = true; i.cord = null; i.coloring = null; if (wire != null) { i.sel = null; i.cords = pan.kin(wire) } else if (hit != null) i.choose(listOf(hit)) else { i.sel = null; i.spot = at }; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); continue }
            last = e.changes.first().uptimeMillis; val on = e.changes.filter { it.pressed }
            if (on.size > 1) {
                if (!pinch) { pinch = true; drag = null; snap = null; tie = null; i.trial = null; rope = emptyList(); roping = false }
                val a = on[0]; val b = on[1]; val w0 = (a.previousPosition - b.previousPosition).getDistance(); val w1 = (a.position - b.position).getDistance(); val m0 = (a.previousPosition + b.previousPosition) / 2f; val m1 = (a.position + b.position) / 2f
                spread += abs(w1 - w0) + (m1 - m0).getDistance(); cam.move(m1 - m0); if (w0 > 10) cam.zoom(w1 / w0, m1)
                e.changes.forEach { it.consume() }; continue
            }
            val c = e.changes.firstOrNull { it.id == down.id }
            if (c == null || !c.pressed) {
                // 위에 올라온 창을 닫느라 이미 쓴 손가락이면 판은 모른 척한다
                if (!going && !pinch && c?.isConsumed == true) { drag = null; break }
                e.changes.forEach { it.consume() }
                if (c != null) v.addPosition(c.uptimeMillis, c.position)
                if (pinch) { if (on.isNotEmpty()) continue
                    // 두 손가락으로 두 번 톡톡 치면 전체가 보인다
                    val t = (c?.uptimeMillis ?: began); if (spread < slop * 1.5f && t - began < 280) { if (t - lastPinch[0] < 500) { cam.fit(desk.whole(pan), 30f, 90f); lastPinch[0] = 0 } else lastPinch[0] = t }
                    break }
                if (grip != null) { if (going) { if (grip.dot) { val o = tie?.let { i.hit(desk, it.third) }; if (o != null && o != sel) i.link(sel!!, o) } else i.settle(i.trial); learnt() } else i.sel = null }
                else if (ropes) { if (going) { roping = false; if (c != null) i.roped(rope.map { cam.at(Offset(it.x, it.y)) }) } else i.hit(desk, at)?.let { i.hand = Hand.MOVE; i.choose(listOf(it)) } }
                else if (!going && wire != null) { if (!held) { i.sel = null; i.coloring = null; i.cord = wire }; learnt() }
                else if (ids != null) { val d = drag; if (going && d != null) { i.move(d.first.toList(), d.second.x, d.second.y); mark(d.first.first()); learnt() } else if (!going) { i.cord = null; if (!held) i.press(hit!!); learnt() } }
                else if (!going) { if (!palm && !i.asking) { i.sel = null; i.coloring = null; i.cord = null } } else if (!palm) fling(scope, fling, cam, v)
                break
            }
            if (pinch) { c.consume(); continue }
            v.addPosition(c.uptimeMillis, c.position)
            // 판은 손끝을 그대로 따라온다. 쓴 뒤에는 0이 되므로 먼저 잰다
            val step = c.positionChangeIgnoreConsumed()
            if (!going) { if ((c.position - start).getDistance() < slop) continue; going = true; i.spot = null; if (ropes) { rope = listOf(InkPoint(start.x, start.y)); roping = true }; if (ids != null || grip != null) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); busy = true; if (ids != null) { if (!i.asking) if (i.many.isEmpty() || hit !in i.many && !(hit in pan.groups && i.many.containsAll(pan.groups.getValue(hit!!)))) i.sel = null; i.cord = null } } }
            c.consume(); val now = cam.at(c.position)
            when {
                palm -> {}
                ropes -> rope = rope + c.trail().map { InkPoint(it.x, it.y) }
                grip != null && grip.dot -> tie = Triple(sel!!, grip.at, now).also { i.over = i.hit(desk, now).takeIf { it != sel } }
                grip != null -> was?.let { i.trial = i.sized(it, sel!!, grip.side, now.x - at.x, now.y - at.y) }
                ids != null -> { val s = desk.snap(pan, ids, now.x - at.x, now.y - at.y, 7f / cam.zoom); if ((s.x != null && s.x != snap?.x) || (s.y != null && s.y != snap?.y)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); snap = s; drag = ids to Offset(s.dx, s.dy) }
                else -> cam.move(step)
            }
        }
        drag = null; tie = null; snap = null; busy = false; i.over = null; i.trial = null
    }
    Box(modifier.fillMaxSize().clipToBounds()) {
        CompositionLocalProvider(LocalPalette provides Light) { val p = Light
        Box(Modifier.fillMaxSize().background(p.desk).takes(i).onSizeChanged { cam.size = it }.onGloballyPositioned { i.desk = it.boundsInRoot() }.semantics { contentDescription = "이음판" }.pointerInput(cam) {
            val fling = arrayOf<Job?>(null)
            awaitEachGesture { val d = awaitFirstDown(); fling[0]?.cancel(); d.consume(); gesture.value(this, d, fling) }
        }) {
            val dot = p.mut.copy(alpha = .2f); val flash = i.flash.mapTo(HashSet()) { pan.shown(it) }; val many = i.many.toSet(); val over = i.over; val sel = i.sel; val cords = i.cords
            Canvas(Modifier.fillMaxSize()) {
                var step = 26 * cam.unit; while (step < 14.dp.toPx()) step *= 2
                val x0 = ((cam.x % step) + step) % step; val y0 = ((cam.y % step) + step) % step; val l = ArrayList<Offset>()
                var y = y0; while (y < size.height) { var x = x0; while (x < size.width) { l += Offset(x, y); x += step }; y += step }
                drawPoints(l, PointMode.Points, dot, 1.6.dp.toPx(), StrokeCap.Round)
                withTransform({ translate(cam.x, cam.y); scale(cam.unit, cam.unit, Offset.Zero) }) {
                    
                    for (g in pan.groups.keys) { val r = room(g) ?: continue; val hue = p.hue(ie[g]?.color ?: 0); val o = Offset(r.x, r.y); val z = Size(r.w, r.h)
                        drawRoundRect(p.desk, o, z, CornerRadius(20f)); drawRoundRect(p.hueSoft(ie[g]?.color ?: 0).copy(alpha = .55f), o, z, CornerRadius(20f))
                        drawRoundRect(if (g == over || g in flash || g == sel) p.tabs[4] else hue.copy(alpha = .55f), o, z, CornerRadius(20f), Stroke(if (g == over || g == sel || g in flash) 3f else 1.6f)) }
                    for ((q, w) in desk.wires(pan) { val o = moved(it); Pt(o.x, o.y) }) {
                        val k = pan.look(q); val hue = wireHue(p, ie, pan, q); val fat = listOf(1.6f, 2.8f, 5f)[k.w - 1]; val path = Path().apply { moveTo(w.from.x, w.from.y); cubicTo(w.a.x, w.a.y, w.b.x, w.b.y, w.to.x, w.to.y) }
                        if (q in cords) drawPath(path, p.tabs[4].copy(alpha = .3f), style = Stroke(fat + 11, cap = StrokeCap.Round))
                        drawPath(path, hue, style = Stroke(fat, cap = StrokeCap.Round, pathEffect = if (k.dash) PathEffect.dashPathEffect(floatArrayOf(fat * 2 + 4, fat * 2 + 5)) else null))
                        if (k.arrow) { val z = 9 + fat * 1.6f; fun tip(t: Float): Offset { return Offset(w.to.x - z * kotlin.math.cos(w.angle + t), w.to.y - z * kotlin.math.sin(w.angle + t)) }; val l1 = tip(.46f); val l2 = tip(-.46f); drawPath(Path().apply { moveTo(w.to.x, w.to.y); lineTo(l1.x, l1.y); lineTo(l2.x, l2.y); close() }, hue) }
                    }
                }
            }
            val tops = remember(pan, desk) { desk.sketch(pan)?.tree?.let { t -> (if (t.it == kr.itda.core.Twig.TOP) t.kids else listOf(t)).filter { it.kids.isNotEmpty() }.map { it.it } }.orEmpty().toSet() }
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                for (g in pan.groups.keys) key(g) { val t = ie[g]; if (t != null) Placed(i, cam, desk.room(pan, g), 1f, { moved(g) }, g, t) { if (t.label == null) T(t.text.ifBlank { "이름 쓰기" }, 17.sp, Modifier.padding(start = 18.dp, top = 13.dp), if (t.text.isBlank()) p.mut else p.hue(t.color), FontWeight.Bold, 1)
                    if (g in pan.shut || g in pan.rows) Box(Modifier.fillMaxSize().padding(end = 16.dp, top = 15.dp), Alignment.TopEnd) { T(if (g in pan.shut) "${pan.groups.getValue(g).size}개" else "줄 서기", 13.sp, color = p.hue(t.color), lines = 1) } } }
                for (id in pan.seen) key(id) { val t = ie[id]; if (t != null) Placed(i, cam, desk.room(pan, id), pan.dims[id]?.k ?: 1f, { moved(id) }, id, t) { ThingCard(i, t, id == sel || id in many || id == over || id in flash, id in tops, it) } }
            }
            if (pen != null) OcrNoteTheme(false) { InkLayer(pen, cam) }
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) { for (q in pan.lines) { val k = pan.look(q); val a = pan.shown(q.first); val b = pan.shown(q.second); if (k.name.isNotEmpty() && a != b) key(q) { val hue = wireHue(p, ie, pan, q)
                Box(Modifier.wrapContentSize(Alignment.TopStart, true).graphicsLayer { val u = room(a); val v = room(b); if (u == null || v == null) { alpha = 0f; return@graphicsLayer }; val m = kr.itda.core.Wire.between(u, v).at(.5f); scaleX = cam.zoom; scaleY = cam.zoom; translationX = m.x * cam.unit + cam.x - size.width / 2; translationY = m.y * cam.unit + cam.y - size.height / 2 }.clip(CircleShape).background(p.sf).border(1.5.dp, hue, CircleShape).padding(horizontal = 11.dp, vertical = 3.dp)) { T(k.name, 13.5.sp, color = hue, weight = FontWeight.Bold, lines = 1) } } } }
            // 고른 카드의 이음 점과 크기 막대, 줄 맞춤 선
            Canvas(Modifier.fillMaxSize()) {
                val c = p.tabs[4]
                if (rope.size > 1) lassoLine(rope, 1f, c, roping, 2.4.dp.toPx())
                snap?.let { s -> val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())); s.x?.let { val x = it * cam.unit + cam.x; drawLine(c, Offset(x, 0f), Offset(x, size.height), 1.4.dp.toPx(), pathEffect = dash) }; s.y?.let { val y = it * cam.unit + cam.y; drawLine(c, Offset(0f, y), Offset(size.width, y), 1.4.dp.toPx(), pathEffect = dash) } }
                if (i.picking && drag == null && i.big == null) { val on = i.chosen.toSet(); val e = 11.dp.toPx()
                    for (id in pan.seen) { val r = desk.room(pan, id) ?: continue; val o = cam.on(Pt(r.x, r.y)) - Offset(e * .3f, e * .3f); if (o.x < -e || o.y < -e || o.x > size.width + e || o.y > size.height + e) continue
                        drawCircle(Color(0x33000000), e + 1.5.dp.toPx(), o); if (id in on) { drawCircle(c, e, o); drawPath(Path().apply { moveTo(o.x - e * .45f, o.y + e * .02f); lineTo(o.x - e * .1f, o.y + e * .36f); lineTo(o.x + e * .48f, o.y - e * .32f) }, Color.White, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) } else { drawCircle(Color.White, e, o); drawCircle(p.mut, e - 1.dp.toPx(), o, style = Stroke(1.6.dp.toPx())) } } }
                tie?.let { (_, a, b) -> drawLine(c, a, cam.on(b), 3.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 7.dp.toPx()))); drawCircle(c, 6.dp.toPx(), cam.on(b)) }
                if (sel != null && !i.asking && i.hand == Hand.MOVE && !i.quiet && drag == null && i.big == null) { val t = ie[sel]; val r = desk.room(pan, sel); if (t != null && r != null) for (g in grips(t, r, cam, sel in pan.shut)) {
                    val o = g.at; fun dp(v: Float) = v.dp.toPx()
                    when { g.dot -> { drawCircle(Color.White, dp(9f), o); drawCircle(c, dp(8f), o, style = Stroke(dp(2.6f))) }
                        g.side == 'C' -> { val z = dp(20f); drawRoundRect(Color.White, o - Offset(z / 2 + dp(2f), z / 2 + dp(2f)), Size(z + dp(4f), z + dp(4f)), CornerRadius(dp(7f))); drawRoundRect(c, o - Offset(z / 2, z / 2), Size(z, z), CornerRadius(dp(5f))) }
                        else -> { val tall = g.side == 'L' || g.side == 'R'; val z = if (tall) Size(dp(9f), dp(28f)) else Size(dp(28f), dp(9f)); val q = o - Offset(z.width / 2, z.height / 2); drawRoundRect(Color.White, q - Offset(dp(2f), dp(2f)), Size(z.width + dp(4f), z.height + dp(4f)), CornerRadius(dp(6f))); drawRoundRect(c, q, z, CornerRadius(dp(4.5f))) } }
                } }
            }
        } }
        i.spot?.takeIf { i.hand == Hand.MOVE && !i.quiet }?.let { a -> val context = androidx.compose.ui.platform.LocalContext.current; val o = cam.on(a)
            Row(Modifier.align(Alignment.TopStart).layout { m, c -> val q = m.measure(c); layout(q.width, q.height) { q.place((o.x - q.width / 2).toInt().coerceIn(0, (cam.size.width - q.width).coerceAtLeast(0)), (o.y - q.height - 14.dp.toPx()).toInt().coerceAtLeast(0)) } }
                .shadow(10.dp, RoundedCornerShape(16.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(16.dp)).height(48.dp).tap { i.spot = null; scope.launch { i.stick(context, a) } }.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.PICTURE, 19.dp); T("그림 붙여넣기", 15.sp, weight = FontWeight.Medium) } }
        if (pan.empty && i.panel == null && i.hand != Hand.PEN && !i.quiet) Start(i, photos, Modifier.align(Alignment.Center))
        if (!i.quiet && !busy && i.hand == Hand.MOVE && i.tying == null && i.big == null && i.aid == null && (!i.asking || i.many.isNotEmpty())) Bubble(i, cam, desk, pan, wide)
        val picked = i.sel != null || i.cord != null || i.many.isNotEmpty(); /** 휴대폰에서는 여러 개와 그룹과 선의 메뉴가 아래에 온다 */ val low = !wide && !busy && i.aid == null && i.hand == Hand.MOVE && (i.many.isNotEmpty() || i.cord != null || i.sel in pan.groups)
        if (i.quiet) Row(Modifier.align(Alignment.BottomCenter).padding(16.dp).height(48.dp).clip(RoundedCornerShape(16.dp)).background(p.tabs[4]).tap { i.quiet = false }.padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.CLOSE, 18.dp, p.onAccent); T("보기 끝내기", 15.sp, color = p.onAccent, weight = FontWeight.Bold) }
        else {
            // 확대하고 축소할 때만 잠깐 보인다
            var shown by remember { mutableStateOf(false) }; LaunchedEffect(cam) { var last = -1f; snapshotFlow { cam.zoom }.collect { if (last > 0 && it != last && !cam.whole && !cam.led) shown = true; last = it } }; LaunchedEffect(shown, cam.zoom) { if (shown) { delay(2600); shown = false } }
            if (shown) ZoomBar(cam, Modifier.align(Alignment.TopStart).padding(10.dp)) { cam.fit(desk.whole(pan), 30f, 90f) }
            if (i.hand == Hand.MOVE && !picked && !busy && i.tying == null && (i.panel == null || wide)) Edges(cam, desk, pan, !hint)
            if (i.aid == null && (i.panel == null || wide) && !kr.itda.ui.LocalSpace.current.short) Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                if (hint && !kr.itda.ui.LocalSpace.current.low && !pan.empty && i.hand == Hand.MOVE && !picked) T(if (i.s.prefs.ties.big) "누르면 크게, 꾹 누르면 고르고, 끌면 움직여요" else "누르면 고르고, 한 번 더 누르면 크게, 끌면 움직여요", 13.5.sp, Modifier.shadow(6.dp, RoundedCornerShape(13.dp)).background(p.bg).tap("알겠어요") { learnt() }.padding(horizontal = 14.dp, vertical = 9.dp), p.ink)
                if (i.hand == Hand.PEN && pen != null) OcrNoteTheme(p.dark) { pen.Bar(Modifier.widthIn(max = 900.dp).fillMaxWidth()) }
                if (!picked && (i.hand == Hand.LASSO || pan.home.isNotEmpty()) && pan.seen.size > 1 && i.hand != Hand.PEN) Row(Modifier.shadow(8.dp, RoundedCornerShape(24.dp)).background(p.bg).heightIn(min = 48.dp).tap { if (pan.home.isEmpty()) i.spreadOut() else i.gatherUp() }.semantics(mergeDescendants = true) {}.padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val open = pan.home.isEmpty(); Icon(if (open) Glyph.SPREAD else Glyph.GATHER, 19.dp, p.tabs[4], 2.2f); T(if (open) "펼치기" else "모으기", 15.sp, color = p.tabs[4], weight = FontWeight.Bold, lines = 1) }
                if (i.asking && !low) Picking(i) else if (!low) Dock(i, wide, beside)
            }
        }
        if (i.aid != null && !i.quiet) Aids(i)
        if (pen != null && !i.quiet) OcrNoteTheme(p.dark) { if (i.hand == Hand.PEN) PenMenus(pen, cam); pen.Panels() }
    }
}

/** 노트의 펜이 쓰고 그리는 층. 판을 밀 때 이 층만 다시 그린다 */
@Composable
private fun InkLayer(pen: BoardPen, cam: Camera) = Box(pen.input(Modifier.fillMaxSize(), cam.unit, cam.x, cam.y)) { pen.Strokes(cam.unit, cam.x, cam.y) }
@Composable
private fun PenMenus(pen: BoardPen, cam: Camera) = pen.Menus(cam.unit, cam.x, cam.y)

/** 판의 자리에 놓인 카드나 묶음의 이름. [k]는 안의 글과 그림이 커진 배수다 */
/** 웹에서 고른 글이나 다른 앱에서 끌어 온 글과 주소를 받는다 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.takes(i: IeumState): Modifier {
    val to = remember(i) { object : androidx.compose.ui.draganddrop.DragAndDropTarget { override fun onDrop(event: androidx.compose.ui.draganddrop.DragAndDropEvent): Boolean {
        val e = event.toAndroidDragEvent(); val item = e.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return false
        val text = item.text?.toString() ?: item.uri?.toString()?.takeIf(::webAllowed) ?: return false; val u = i.url?.takeIf { i.panel == Source.NET }; val id = i.newId()
        val t = shared(text, e.clipDescription?.label?.toString(), id)?.let { if (it.kind == ThingKind.TEXT && u != null) Thing.web(id, u, webHost(u), webHost(u)).copy(kind = ThingKind.QUOTE, text = it.text) else it } ?: return false
        i.hover(listOf(t), Offset(e.x, e.y)); i.drop(); return true } } }
    return if (i.quiet) this else dragAndDropTarget({ e -> e.toAndroidDragEvent().clipDescription?.let { it.hasMimeType("text/*") || it.hasMimeType("text/uri-list") } == true }, to)
}

@Composable
private fun Placed(i: IeumState, cam: Camera, r: Room?, k: Float, moved: () -> Offset, id: String, t: Thing, body: @Composable (Modifier) -> Unit) {
    if (r == null) return; val name = i.title(t).ifBlank { "이름 없음" }
    Box(Modifier.wrapContentSize(Alignment.TopStart, true).graphicsLayer { val o = moved(); transformOrigin = TransformOrigin(0f, 0f); scaleX = cam.zoom * k; scaleY = cam.zoom * k; translationX = (r.x + o.x) * cam.unit + cam.x; translationY = (r.y + o.y) * cam.unit + cam.y }.size((r.w / k).dp, (r.h / k).dp)
        .semantics(mergeDescendants = true) { contentDescription = (if (t.kind == ThingKind.GROUP) "그룹 " else "카드 ") + name; selected = i.sel == id || id in i.many; if (i.picking && t.kind != ThingKind.GROUP) stateDescription = if (id in i.chosen) "골랐음" else "안 골랐음"; onClick { i.press(id); true } }) { body(Modifier.fillMaxSize()) }
}

/** 화면 밖에 있는 카드의 수. 누르면 그쪽에서 가장 가까운 카드로 간다 */
@Composable
private fun BoxScope.Edges(cam: Camera, desk: IeumDesk, pan: Pan, low: Boolean) {
    val p = LocalPalette.current; val scope = rememberCoroutineScope(); val now = rememberUpdatedState(desk to pan)
    // 왼쪽, 오른쪽, 위, 아래. 더 많이 벗어난 쪽에서 센다
    fun away(): List<List<Room>> { val (d, n) = now.value; val out = List(4) { ArrayList<Room>() }; if (cam.size.width == 0) return out; val v = cam.view(); val m = 24 / cam.zoom; val floor = v.bottom - 76 / cam.zoom
        for (id in n.seen) { val r = d.room(n, id) ?: continue; val far = listOf(v.x + m - r.right, r.x - v.right + m, v.y + m - r.bottom, r.y - floor); val top = far.max(); if (top > 0) out[far.indexOf(top)] += r }
        return out }
    val counts by remember(cam) { derivedStateOf { away().map { it.size } } }
    counts.forEachIndexed { side, n -> if (n > 0 && (side != 3 || low)) {
        val name = listOf("왼쪽", "오른쪽", "위쪽", "아래쪽")[side]; val at = listOf(Alignment.CenterStart, Alignment.CenterEnd, Alignment.TopCenter, Alignment.BottomCenter)[side]
        Box(Modifier.align(at).padding(bottom = if (side == 3) 80.dp else 0.dp).tap {
            val r = away()[side].minByOrNull { r -> when (side) { 0 -> -r.right; 1 -> r.x; 2 -> -r.bottom; else -> r.y } } ?: return@tap
            val a = cam.on(Pt(r.x, r.y)); val b = cam.on(Pt(r.right, r.bottom)); val w = cam.size.width.toFloat(); val h = cam.size.height - cam.cover - 90 * cam.density; val mid = Offset(w / 2 - (a.x + b.x) / 2, h / 2 - (a.y + b.y) / 2)
            val to = if (side < 2) Offset(mid.x, if (a.y < 0 || b.y > h) mid.y else 0f) else Offset(if (a.x < 0 || b.x > w) mid.x else 0f, mid.y)
            scope.launch { var was = Offset.Zero; AnimationState(Offset.VectorConverter, Offset.Zero).animateTo(to, tween(280)) { cam.move(value - was); was = value } }
        }.semantics(mergeDescendants = true) { contentDescription = "$name 카드 ${n}장 보기" }.padding(6.dp)) {
            Row(Modifier.shadow(5.dp, RoundedCornerShape(12.dp)).background(p.bg).heightIn(min = 40.dp).padding(horizontal = 9.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                val g = listOf(Glyph.LEFT, Glyph.RIGHT, Glyph.UP, Glyph.DOWN)[side]; if (side != 1) Icon(g, 15.dp, p.tabs[4], 2.2f); T("$n", 14.sp, color = p.tabs[4], weight = FontWeight.Bold, lines = 1); if (side == 1) Icon(g, 15.dp, p.tabs[4], 2.2f)
            }
        }
    } }
}

/** 고른 카드에 맞는 것만 카드 곁에 보인다 */
@Composable
private fun BoxScope.Bubble(i: IeumState, cam: Camera, desk: IeumDesk, pan: Pan, wide: Boolean) {
    val p = LocalPalette.current; val t = i.sel?.let { i.now?.get(it) }?.takeIf { it.id in pan }; val cord = i.cord?.takeIf { it in pan.lines }; val many = i.many.isNotEmpty(); if (t == null && cord == null && !many) return
    val set = many || cord != null || t?.kind == ThingKind.GROUP
    if (set && !wide) { if (i.panel == null) SetMenu(i, desk, pan, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 10.dp).fillMaxWidth()); return }
    val r = if (t != null) desk.room(pan, t.id) ?: return else if (many) i.many.mapNotNull { desk.room(pan, pan.shown(it)) }.let { l -> if (l.isEmpty()) return; val x = l.minOf { it.x }; val y = l.minOf { it.y }; Room(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y) } else desk.wires(pan).firstOrNull { it.first == cord }?.second?.at(.5f)?.let { Room(it.x, it.y, 0f, 0f) } ?: return
    Box(Modifier.layout { m, limits ->
        val menu = m.measure(limits.copy(minWidth = 0, minHeight = 0)); val gap = (if (t == null) 16.dp else 44.dp).roundToPx(); val low = limits.maxHeight - cam.cover.toInt() - if (i.panel == null) 78.dp.roundToPx() else 0
        layout(limits.maxWidth, limits.maxHeight) {
            val a = cam.on(Pt(r.x, r.y)); val b = cam.on(Pt(r.right, r.bottom)); val above = a.y.roundToInt() - menu.height - gap; val below = b.y.roundToInt() + gap
            val y = if (above >= 0) above else if (below + menu.height <= low) below else (low - menu.height)
            menu.place(((a.x + b.x) / 2 - menu.width / 2).roundToInt().coerceIn(6, maxOf(6, limits.maxWidth - menu.width - 6)), y.coerceIn(4, maxOf(4, low - menu.height)))
        }
    }) {
        if (set) return@Box SetMenu(i, desk, pan, Modifier)
        if (t != null && i.coloring == t.id) return@Box Column(Modifier.width(300.dp).shadow(10.dp, RoundedCornerShape(16.dp)).background(p.bg).hold().padding(8.dp)) { ColorDots(EventColor.entries.getOrElse(t.color - IeumDesk.FIRST) { EventColor.HOME }) { i.paint(t.id, it) } }
        if (t != null && i.menu == "turn" && i.turnable) return@Box Column(Modifier.width(320.dp).shadow(10.dp, RoundedCornerShape(16.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(16.dp)).hold().padding(4.dp)) { Turning(i) }
        Row(Modifier.shadow(10.dp, RoundedCornerShape(16.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(16.dp)).hold().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f, false).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            if (t == null) return@Row; val k = t.kind; val gone = i.lost(t)
            if (k == ThingKind.TODO && !gone) Act(Glyph.OK, if (i.done(t)) "다시 하기" else "끝냄") { i.check(t) }
            if (k == ThingKind.MEMO || k == ThingKind.TEXT) Act(Glyph.PEN, "고치기") { i.amend(t) }
            if (!gone && k != ThingKind.MEMO && k != ThingKind.TEXT && k != ThingKind.INK) Act(if (k == ThingKind.PHOTO || k == ThingKind.CLIP) Glyph.FULL else Glyph.GO, when (k) { ThingKind.PHOTO, ThingKind.CLIP -> "크게"; ThingKind.DATE -> "달력에서 보기"; else -> "열기" }) { i.goTo(t) }
            if (i.pictured(t)) { val context = androidx.compose.ui.platform.LocalContext.current; val scope = rememberCoroutineScope(); val model = kr.itda.ui.cal.LocalBooks.current?.model; Act(Glyph.COPY, "그림 복사") { scope.launch { i.copyPicture(context, model, t) } } }
            if (k == ThingKind.PHOTO) Act(Glyph.PEN, "설명") { i.naming = t.id }
            if (k == ThingKind.INK) Act(Glyph.FILL, "색") { i.coloring = t.id }
            if (i.turns(t)) Act(Glyph.TURN_RIGHT, "돌리기") { i.menu = "turn" }
            i.natural(t.id)?.let { Act(Glyph.RETURN, it) { i.restore1(t.id) } }
            if (k == ThingKind.SIGHT && t.page == 0) Act(Glyph.CLOCK, if (t.from.isEmpty()) "시각" else t.from) { i.s.sheet = kr.itda.ui.cal.Sheet.SightTime(t.id) }
            if (k != ThingKind.DATE && k != ThingKind.WORK && k != ThingKind.INK && k != ThingKind.SIGHT) Act(Glyph.CALENDAR, "날짜에 묶기") { i.tying = t.id; i.day = i.s.today; i.panel = Source.CAL }
            if (t.own || i.loose(t)) Act(Glyph.MEMO, if (t.own) "Home에도" else "이음판에만") { i.memoHome(t.id) }
            if (k != ThingKind.INK && k != ThingKind.DATE && i.now?.map != null) Act(Glyph.TOWARD, "가운데로") { i.mid(t.id) }
            }
            // 빼기는 좁은 화면에서도 밀려나지 않는다
            if (t != null) { val k = t.kind; Act(Glyph.TRASH, if (t.own || k == ThingKind.INK) "지우기" else "빼기", p.sun) { i.off(t.id) } }
        }
    }
}
/** 돌리기 창의 머리와 내용 */
@Composable
private fun Turning(i: IeumState) {
    Row(verticalAlignment = Alignment.CenterVertically) { IconTap(Glyph.LEFT, "앞 메뉴", size = 17.dp, box = 44.dp) { i.trial = null; i.menu = "" }; T("돌리기", 14.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1) }
    kr.itda.ui.SpinBar(i.turned, i.turning, spin = i::spin, turn = i::twist)
}
/** 선의 색. 정하지 않았으면 그룹의 색을 따라간다 */
private fun wireHue(p: kr.itda.ui.Palette, ie: Ieum, pan: Pan, l: Pair<String, String>): Color = (pan.look(l).color ?: pan.hueOf(l)?.let { ie[it]?.color })?.let { p.hue(it) } ?: p.mut

/** 여러 개나 그룹, 선을 고쳤을 때의 메뉴. 태블릿은 고른 것 곁에, 휴대폰은 아래에 뜬다 */
@Composable
private fun SetMenu(i: IeumState, desk: IeumDesk, pan: Pan, modifier: Modifier) {
    val p = LocalPalette.current; val g = i.sel?.takeIf { it in pan.groups }; val lines = i.cords.filter { it in pan.lines }; val cards = i.chosen; val m = if (i.coloring != null) "color" else i.menu; val shut = g != null && g in pan.shut
    val title = when { lines.size > 1 -> "선 ${lines.size}개를 함께"; lines.size == 1 -> "이은 선"; g != null -> "그룹 ‘${i.brief(i.now?.get(g)?.let(i::title).orEmpty().ifBlank { "이름 없음" })}’"; else -> "${cards.size}개 고름" }
    Column(modifier.widthIn(max = 640.dp).shadow(12.dp, RoundedCornerShape(18.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(18.dp)).hold().width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (m.isNotEmpty()) IconTap(Glyph.LEFT, "앞 메뉴", size = 17.dp, box = 44.dp) { i.coloring = null; i.menu = "" }
            T(title, 14.sp, Modifier.weight(1f).padding(start = if (m.isEmpty()) 15.dp else 0.dp), weight = FontWeight.Bold, lines = 1)
            if (lines.isEmpty() && g == null && m.isEmpty()) Quiet("모두") { i.everyone() }
            IconTap(Glyph.CLOSE, "고르기 끝내기", size = 17.dp, box = 44.dp) { i.asking = false; i.coloring = null; i.sel = null; i.cord = null }
        }
        if (m == "star") { T("가운데가 될 카드를 누르세요", 15.sp, Modifier.padding(start = 15.dp, end = 15.dp, bottom = 15.dp)); return@Column }
        if (m == "color") {
            val now = if (lines.isNotEmpty()) pan.look(lines[0]).color else i.now?.get(g ?: "")?.color; val dot = now?.let { EventColor.entries.getOrNull(it - IeumDesk.FIRST) }
            if (lines.isNotEmpty()) Box(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).background(if (now == null) p.tabsB[4] else p.s2).heightIn(min = 46.dp).tap { i.dress { it.copy(color = null) } }.semantics { selected = now == null }.padding(horizontal = 14.dp), Alignment.Center) { T("그룹 색 따라가기", 14.sp, color = if (now == null) p.tabs[4] else p.ink, weight = FontWeight.Medium, lines = 1) }
            ColorDots(dot, Modifier.width(320.dp).align(Alignment.CenterHorizontally).padding(8.dp)) { c -> if (lines.isNotEmpty()) i.dress { it.copy(color = IeumDesk.FIRST + c.ordinal) } else if (g != null) i.paint(g, c) }
            return@Column
        }
        if (m == "turn" && lines.isEmpty()) { kr.itda.ui.SpinBar(i.turned, i.turning, Modifier.width(320.dp).align(Alignment.CenterHorizontally).padding(start = 8.dp, end = 8.dp, bottom = 6.dp), i::spin, i::twist); return@Column }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 6.dp, end = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                lines.isNotEmpty() -> { val k = pan.look(lines[0]); val kin = pan.kin(lines[0])
                    Tool(Glyph.FILL, "색") { i.menu = "color" }; Tool(Glyph.WIRE, "굵기 ${k.w}") { i.dress { it.copy(w = k.w % 3 + 1) } }; Tool(Glyph.LESS, if (k.dash) "점선" else "실선", k.dash) { i.dress { it.copy(dash = !k.dash) } }; Tool(Glyph.GO, "화살표", k.arrow) { i.dress { it.copy(arrow = !k.arrow) } }; Tool(Glyph.TEXT, "이름") { i.lining = true }
                    if (lines.size == 1 && kin.size > 1) Tool(Glyph.CHAINED, "같은 쪽 모두") { i.cords = kin; i.s.notice = Notice("같은 쪽 선 ${kin.size}개를 골랐어요") }; Split(); Tool(Glyph.UNWIRE, "이음 풀기", color = p.sun) { i.cut() } }
                m == "link" -> { val c = desk.clumps(pan, cards); Tool(Glyph.STARRED, "하나에 모두", able = c.size > 1) { i.menu = "star" }; Tool(Glyph.CHAINED, "차례대로", able = c.size > 1) { i.chain() }; Tool(Glyph.BRIDGED, "그룹끼리", able = c.count { it.id in pan.groups } > 1) { i.bridge() }; Split(); Tool(Glyph.UNWIRE, "서로 이은 것 풀기", color = p.sun, able = desk.wires(pan, cards, true).isNotEmpty()) { i.untie() } }
                m == "size" -> { Tool(Glyph.WIDTH, "폭 맞추기", able = cards.size > 1) { i.even(false) }; Tool(Glyph.SAME, "크기 똑같이", able = cards.size > 1) { i.even(true) }; Tool(Glyph.RETURN, "원래 크기", able = cards.any { it in pan.dims }) { i.plain() } }
                g != null -> { Tool(Glyph.PEN, "이름") { i.naming = g }; Tool(Glyph.FILL, "색") { i.coloring = g }
                    if (!shut) { Tool(Glyph.TIE, "잇기") { i.menu = "link" }; Tool(Glyph.NEAT, "정렬") { i.sorting(true) }; Tool(Glyph.WIDTH, "크기") { i.menu = "size" }; if (i.turnable && g !in pan.rows) Tool(Glyph.TURN_RIGHT, "돌리기") { i.menu = "turn" }; Tool(Glyph.QUEUE, "줄 서기", g in pan.rows) { i.rank(g) } }
                    Tool(if (shut) Glyph.UNSHUT else Glyph.SHUT, if (shut) "펼치기" else "접기") { i.fold(g) }; Tool(Glyph.CALENDAR, "날짜에 묶기") { i.tying = g; i.day = i.s.today; i.panel = Source.CAL }; Split(); Tool(Glyph.UNGROUP, "그룹 풀기", color = p.sun) { i.off(g) } }
                else -> { Tool(Glyph.GROUPING, "그룹") { i.bunch() }; Tool(Glyph.TIE, "잇기") { i.menu = "link" }; Tool(Glyph.NEAT, "정렬") { i.sorting(true) }; Tool(Glyph.WIDTH, "크기") { i.menu = "size" }; if (i.turnable) Tool(Glyph.TURN_RIGHT, "돌리기") { i.menu = "turn" }; val w = desk.wires(pan, cards, false); Tool(Glyph.WIRE, "선", able = w.isNotEmpty()) { i.sel = null; i.cords = w }; Split(); Tool(Glyph.TRASH, "판에서 빼기", color = p.sun) { i.offAll() } }
            }
        }
    }
}
@Composable
internal fun Split() = Box(Modifier.padding(horizontal = 5.dp).size(1.dp, 32.dp).background(LocalPalette.current.ln))
@Composable
internal fun Tool(g: Glyph, t: String, on: Boolean = false, able: Boolean = true, color: Color = LocalPalette.current.ink, go: () -> Unit) {
    val p = LocalPalette.current; val c = if (on) p.tabs[4] else if (able) color else color.copy(alpha = .35f)
    Column(Modifier.widthIn(min = 52.dp).height(58.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.tabsB[4] else Color.Transparent).then(if (able) Modifier.tap(onClick = go) else Modifier).semantics(mergeDescendants = true) { selected = on; if (!able) disabled() }.padding(horizontal = 5.dp), Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(g, 21.dp, c); T(t, 12.5.sp, color = c, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1) }
}

@Composable
private fun Act(g: Glyph, t: String, color: Color = LocalPalette.current.ink, go: () -> Unit) = Row(Modifier.heightIn(min = 48.dp).tap(onClick = go).semantics(mergeDescendants = true) {}.padding(horizontal = 9.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(g, 18.dp, color); T(t, 14.sp, color = color, weight = FontWeight.Medium, lines = 1) }

private fun fling(scope: kotlinx.coroutines.CoroutineScope, job: Array<Job?>, cam: Camera, v: VelocityTracker) {
    val s = v.calculateVelocity(); if (kotlin.math.hypot(s.x, s.y) < 160f) return
    job[0] = scope.launch { var was = Offset.Zero; AnimationState(Offset.VectorConverter, Offset.Zero, Offset(s.x, s.y)).animateDecay(exponentialDecay(.75f)) { cam.move(value - was); was = value } }
}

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
private fun Start(i: IeumState, photos: () -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.padding(20.dp).widthIn(max = 380.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        T("무엇부터 놓을까요", 20.sp, Modifier.padding(bottom = 16.dp), weight = FontWeight.Bold)
        Source.entries.take(6).chunked(3).forEach { r -> Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) { r.forEach { x -> Column(Modifier.width(98.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).tap { if (x == Source.PHOTO) photos() else if (x == Source.WRITE) i.newMemo() else i.panel = x }.padding(vertical = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { SourceIcon(x, 38.dp); T(x.label, 14.sp, weight = FontWeight.Medium, lines = 1) } } } }
    }
}

@Composable
internal fun DockTap(g: Glyph, t: String, on: Boolean = false, color: Color = LocalPalette.current.ink, onClick: () -> Unit) {
    val p = LocalPalette.current; val c = if (on) p.tabs[4] else color
    Column(Modifier.widthIn(min = 52.dp).height(56.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.tabsB[4] else Color.Transparent).tap(onClick = onClick).semantics { selected = on }.padding(horizontal = 7.dp), Arrangement.Center, Alignment.CenterHorizontally) { Icon(g, 20.dp, c); T(t, 12.sp, color = c, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }
}
@Composable
internal fun Shelf(modifier: Modifier = Modifier, body: @Composable () -> Unit) { val p = LocalPalette.current; Row(modifier.shadow(10.dp, RoundedCornerShape(18.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(18.dp)).hold().horizontalScroll(rememberScrollState()).padding(5.dp), verticalAlignment = Alignment.CenterVertically) { body() } }

/** 손, 올가미, 펜, 넣기. 넷뿐이라 지금 무엇을 쥐었는지 바로 보인다 */
@Composable
private fun Dock(i: IeumState, wide: Boolean, beside: Boolean) {
    val p = LocalPalette.current
    @Composable fun one(g: Glyph, t: String, on: Boolean, go: () -> Unit) { val c = if (on) p.onAccent else if (g == Glyph.ADD) p.tabs[4] else p.ink
        Column(Modifier.width(if (wide) 80.dp else if (beside) 64.dp else 58.dp).height(54.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.tabs[4] else Color.Transparent).tap(onClick = go).semantics(mergeDescendants = true) { selected = on }, Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(g, 21.dp, c); T(t, 12.5.sp, color = c, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1, tight = true) } }
    Row(Modifier.shadow(10.dp, RoundedCornerShape(19.dp)).background(p.bg).hold().padding(5.dp)) {
        fun hand(h: Hand) { i.asking = false; i.hand = h; i.sel = null; i.cord = null; i.coloring = null; if (!wide || h == Hand.PEN) { i.panel = null; i.tying = null }
            // 손가락으로는 쓰지 않는 설정이면 한 번 알린다
            i.s.notice = if (h == Hand.PEN && i.pen?.finger == false) Notice("S펜으로 써요. 손가락은 판을 옮겨요", "손가락으로도 쓰기" to { i.pen?.finger = true }) else if (h == Hand.LASSO) Notice(i.ropeHint()) else null }
        one(Glyph.HAND, Hand.MOVE.label, i.hand == Hand.MOVE && i.panel == null) { hand(Hand.MOVE) }
        one(Glyph.LASSO, Hand.LASSO.label, i.hand == Hand.LASSO) { hand(Hand.LASSO) }
        one(Glyph.PEN, Hand.PEN.label, i.hand == Hand.PEN) { hand(Hand.PEN) }
        one(Glyph.ADD, "넣기", i.panel != null) { i.tying = null; i.panel = if (i.panel == null) Source.CAL else null; i.hand = Hand.MOVE; i.sel = null; i.cord = null }
        if (!wide && !beside && i.trip == null) { Box(Modifier.padding(horizontal = 5.dp).align(Alignment.CenterVertically).size(1.dp, 28.dp).background(p.ln)); Box(Modifier.height(54.dp).clip(RoundedCornerShape(14.dp)).tap { i.turnDesk(true) }.padding(horizontal = 12.dp), Alignment.Center) { T("책상으로", 14.sp, color = p.tabs[4], weight = FontWeight.Bold, lines = 1) } }
    }
}
