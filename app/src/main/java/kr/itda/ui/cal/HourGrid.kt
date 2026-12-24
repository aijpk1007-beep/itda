package kr.itda.ui.cal

import kr.itda.ui.tap
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kr.itda.core.Drag
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.Lane
import kr.itda.core.Shift
import kr.itda.core.Show
import kr.itda.core.TimeAxis
import kr.itda.core.clock
import kr.itda.core.holidayEvent
import kr.itda.core.lanes
import kr.itda.ui.LocalPalette
import kr.itda.ui.T

/** 쉬는 날 이름과 빨간 날인지. 공휴일이 요일보다 먼저다 */
private fun offDay(d: LocalDate): Pair<String, Boolean>? =
    holidayEvent(d)?.let { it.name to true } ?: when (d.dayOfWeek) { DayOfWeek.SUNDAY -> "일요일" to true; DayOfWeek.SATURDAY -> "토요일" to false; else -> null }

private enum class Grip { MOVE, TOP, BOTTOM }
/** 들고 있는 일정. [now]는 지금 자리이고 놓아도 위아래 점이 남는다 */
private data class Lifted(val event: Event, val now: Event)

/** 끌기. 끌기로 알아차릴 때까지 움직인 거리도 넣어서 손가락과 어긋나지 않게 한다 */
private suspend fun PointerInputScope.follow(start: (Offset) -> Unit, end: (cancelled: Boolean) -> Unit, move: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown()
    val first = awaitTouchSlopOrCancellation(down.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
    start(down.position); move(first.position - down.position)
    end(!drag(first.id) { move(it.positionChange()); it.consume() })
}

/** 새로 넣으려고 고른 시간 */
private data class Slot(val day: LocalDate, val start: Int, val end: Int)

/** 고른 빈 시간. 위아래를 끌면 늘고, 일정이나 복무로 넣는다 */
@Composable
private fun SlotBox(s: CalState, x: Slot, axis: TimeAxis, left: Dp, width: Dp, put: (Slot?) -> Unit) {
    val p = LocalPalette.current; val px = LocalDensity.current.density
    val now by rememberUpdatedState(x); val axisNow by rememberUpdatedState(axis); val putNow by rememberUpdatedState(put)
    val y = axis.y(x.start).dp; val h = axis.y(x.end).dp - y
    Box(Modifier.offset(left, y).size(width, h).clip(RoundedCornerShape(9.dp)).background(p.calB)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T("${clock(x.start)} – ${if (x.end == 1440) "24:00" else clock(x.end)}", 13.5.sp, Modifier.weight(1f), p.cal, FontWeight.Bold, lines = 1)
            Box(Modifier.height(48.dp).tap { putNow(null); s.create(x.day, x.start, x.end - x.start) }.padding(horizontal = 12.dp), Alignment.Center) { T("일정", 14.sp, color = p.cal, weight = FontWeight.Bold) }
            Box(Modifier.size(1.dp, 16.dp).background(p.cal.copy(alpha = .35f)))
            Box(Modifier.height(48.dp).tap { putNow(null); s.sheet = Sheet.Work(x.day, start = x.start, end = x.end) }.padding(horizontal = 12.dp), Alignment.Center) { T("복무", 14.sp, color = p.cal, weight = FontWeight.Bold) }
        }
    }
    for (top in listOf(true, false)) Box(
        Modifier.offset(left + if (top) 12.dp else width - 60.dp, (if (top) y else y + h) - 18.dp).size(48.dp, 36.dp).semantics { contentDescription = if (top) "시작 끌기" else "끝 끌기" }
            .pointerInput(top) {
                var at = 0f
                follow({ at = axisNow.y(if (top) now.start else now.end) * px }, {}) { d -> at += d.y
                    val m = Drag.snap(axisNow.minute(at / px)); putNow(if (top) now.copy(start = m.coerceIn(0, now.end - 30)) else now.copy(end = m.coerceIn(now.start + 30, 1440))) }
            }, Alignment.Center) { Box(Modifier.size(12.dp).clip(CircleShape).background(p.bg).padding(2.dp).clip(CircleShape).background(p.cal)) }
}

/**
 * 시간표. 하루 시간표는 [days]가 하나이고 근무를 넓은 칸으로, 주에서는 4dp 줄로 그린다.
 * 길게 누르면 일정이 들리고, 빈 칸을 누르면 시간이 골라지고 일정이나 복무를 넣는다. 하루 시간표에서는 고른 시간의 위아래를 끌어 늘린다.
 */
@Composable
fun HourGrid(s: CalState, days: List<LocalDate>, scroll: ScrollState, hour: Dp, minHeight: Dp, tiesOnly: Boolean = false, onEvent: (Event) -> Unit) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val single = days.size == 1
    val shown = days.map { d -> s.shown(d).filter { !it.allDay } }
    /** 혼자 있는 일정만 옆에 flow와 이음을 펼친다 */
    val open = if (!single) emptySet() else lanes(shown[0]).filter { it.count == 1 && (it.event.steps.isNotEmpty() || s.ties(Target(it.event.id)).isNotEmpty()) }.mapTo(HashSet()) { it.event.id }
    val axis = remember(shown, single, hour, open) {
        TimeAxis(if (single) shown[0] else emptyList(), hour.value, minHeight.value) { e -> if (e.id !in open) minHeight.value else maxOf(Flow.rows(e.steps) * STEP_HEIGHT, 56f) }
    }
    var lift by remember(days) { mutableStateOf<Lifted?>(null) }
    var slot by remember(days) { mutableStateOf<Slot?>(null) }
    var grip by remember { mutableStateOf<Grip?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var hold by remember { mutableFloatStateOf(0f) }
    var view by remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize().onSizeChanged { view = it.height.toFloat() }.verticalScroll(scroll)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 90.dp).height(axis.height.dp)) {
            val gutter = if (single) 50.dp else 38.dp
            val off = if (single) offDay(days[0]) else null
            val rest = if (off != null) 19.dp else 0.dp
            val duty = rest + if (single && s.book.used && s.prefs.show != Show.EVENTS) 28.dp else 0.dp
            val col = (maxWidth - gutter - duty) / days.size
            val inset = if (single) 4.dp else if (days.size > 3) 5.dp else 7.dp
            val px = density.density
            val boxes = days.indices.map { i -> lanes(shown[i]) }
            fun left(i: Int) = gutter + duty + col * i
            fun top(e: Event) = axis.y(e.start).dp
            fun tall(e: Event) = (axis.y(e.end) - axis.y(e.start)).dp.coerceAtLeast(24.dp)
            fun left(i: Int, l: Lane) = left(i) + inset + (col - inset - 3.dp) / l.count * l.index
            fun wide(l: Lane) = (col - inset - 3.dp) / l.count
            fun box(l: Lane) = if (l.event.id !in open) wide(l) else if (maxWidth >= 600.dp) (col * .34f).coerceAtMost(320.dp) else 132.dp
            fun hit(o: Offset): Event? {
                val x = (o.x / px).dp; val y = (o.y / px).dp
                days.indices.forEach { i -> boxes[i].forEach { l -> if (x in left(i, l)..left(i, l) + wide(l) && y in top(l.event)..top(l.event) + tall(l.event)) return l.event } }
                return null
            }
            fun apply() {
                val l = lift ?: return
                val m = axis.minute((finger.y - hold) / px)
                lift = l.copy(now = when (grip) {
                    Grip.TOP -> Drag.top(l.event, m)
                    Grip.BOTTOM -> Drag.bottom(l.event, m)
                    else -> {
                        val from = ChronoUnit.DAYS.between(days[0], l.event.day).toInt()
                        val to = (from + ((finger.x - origin.x) / px / col.value).roundToInt()).coerceIn(days.indices)
                        Drag.move(l.event, m).movedTo(days[to])
                    }
                })
            }
            fun begin(g: Grip, at: Offset) {
                val e = lift?.event ?: return
                grip = g; finger = at; origin = at
                hold = at.y - axis.y(if (g == Grip.BOTTOM) e.end else e.start) * px
            }
            fun end(cancel: Boolean) {
                val l = lift; grip = null
                if (l == null) return
                if (cancel) { lift = null; return }
                if (l.now == l.event) { if (finger == origin) s.notice = Notice("끌면 옮겨지고, 위아래 점을 끌면 길이가 바뀌어요") }
                else { s.move(l.event, l.now); lift = Lifted(l.now, l.now) }
            }
            // 되돌리거나 지우면 들고 있던 표시도 지운다
            LaunchedEffect(s.events) { lift?.let { l -> if (grip == null && s.events.none { it == l.event }) lift = null } }
            // 손가락이 위아래 끝에 가까우면 천천히 넘긴다
            fun pull(): Float {
                if (grip == null || finger == origin) return 0f
                val y = finger.y - scroll.value; val edge = 56 * px
                return when {
                    y < edge && finger.y < origin.y && scroll.canScrollBackward -> -(edge - y) / 6
                    y > view - edge && finger.y > origin.y && scroll.canScrollForward -> (y - view + edge) / 6
                    else -> 0f
                }.coerceIn(-9 * px, 9 * px)
            }
            val pulling by remember { derivedStateOf { pull() != 0f } }
            val applyScrolled by rememberUpdatedState(::apply)
            LaunchedEffect(pulling) {
                while (pulling) {
                    withFrameNanos { }
                    finger = finger.copy(y = finger.y + scroll.scrollBy(pull())); applyScrolled()
                }
            }
            val hitNow by rememberUpdatedState(::hit)
            val applyNow by rememberUpdatedState(::apply)
            val beginNow by rememberUpdatedState(::begin)
            val endNow by rememberUpdatedState(::end)
            val onEventNow by rememberUpdatedState(onEvent)
            val axisNow by rememberUpdatedState(axis)
            val colNow by rememberUpdatedState(col)
            val startNow by rememberUpdatedState(gutter + duty)
            val gutterNow by rememberUpdatedState(gutter + rest)

            Box(
                Modifier.fillMaxSize().drawBehind {
                    val g = (gutter - if (single) 4.dp else 0.dp).toPx()
                    for (h in 0..24) drawLine(if (single) p.mut.copy(alpha = .26f) else p.ln, Offset(g, axis.y(h * 60) * px), Offset(size.width, axis.y(h * 60) * px), 1.dp.toPx())
                    if (single) for (h in 0..23) drawLine(p.mut.copy(alpha = .1f), Offset((gutter + duty).toPx(), axis.y(h * 60 + 30) * px), Offset(size.width, axis.y(h * 60 + 30) * px), 1.dp.toPx())
                    else days.indices.forEach { drawLine(p.ln, Offset(left(it).toPx(), 0f), Offset(left(it).toPx(), size.height), 1.dp.toPx()) }
                }.pointerInput(days) {
                    detectTapGestures { o ->
                        if (lift != null) { lift = null; return@detectTapGestures }
                        val e = hitNow(o)
                        if (e != null) { slot = null; onEventNow(e); return@detectTapGestures }
                        val i = ((o.x / px).dp - startNow).div(colNow).toInt()
                        val m = axisNow.minute(o.y / px).coerceAtMost(1439)
                        if (single && (o.x / px).dp in gutterNow..startNow && s.prefs.show != Show.EVENTS) {
                            // 근무 줄. 새벽이면 어제 시작한 근무다
                            slot = null; val d = days[0]; val z = s.book.spans(d).firstOrNull { m in it.start until it.end }
                            val day = z?.record?.day ?: if (z != null && z.start == 0 && s.book.base(d)?.start != 0 && m < (s.book.base(d.minusDays(1))?.end ?: 0) - 1440) d.minusDays(1) else d
                            s.sheet = Sheet.Work(day, z?.record?.kind, z?.record?.id)
                            return@detectTapGestures
                        }
                        if ((o.x / px).dp < startNow || i !in days.indices) return@detectTapGestures
                        val old = slot
                        if (old != null && old.day == days[i] && m in old.start until old.end) { slot = null; s.create(old.day, old.start, old.end - old.start) } else slot = Slot(days[i], m / 60 * 60, m / 60 * 60 + 60)
                    }
                }.pointerInput(days) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { o -> hitNow(o)?.let { e -> slot = null; lift = Lifted(e, e); beginNow(Grip.MOVE, o); haptic.performHapticFeedback(HapticFeedbackType.LongPress) } },
                        onDragEnd = { if (grip != null) endNow(false) }, onDragCancel = { if (grip != null) endNow(true) },
                    ) { change, d -> if (grip != null) { change.consume(); finger += d; applyNow() } }
                },
            )
            for (h in (if (single) 0 else 1)..(if (single) 24 else 23)) {
                T("$h", 12.sp, Modifier.width(gutter - if (single) 14.dp else 6.dp).offset(y = axis.y(h * 60).dp - 8.dp), p.mut, align = TextAlign.End)
            }
            off?.let { (name, red) ->
                Box(Modifier.offset(gutter).size(15.dp, axis.height.dp).clip(RoundedCornerShape(4.dp)).background(if (red) p.sunB else p.sat.copy(alpha = .16f))) {
                    T(name.toList().joinToString("\n"), 12.sp, Modifier.padding(top = 10.dp).fillMaxWidth(), if (red) p.sun else p.sat, align = TextAlign.Center, tight = true)
                }
            }
            // 근무
            if (s.prefs.show != Show.EVENTS) days.forEachIndexed { i, d ->
                s.book.spans(d).forEach { z ->
                    val night = z.shift.night; val bar = if (night) p.nightBar else p.dayBar; val ink = if (night) p.nightText else p.dayText
                    // 휴가는 빈 점선, 출장과 교육과 초과근무는 빗금이다
                    val look = Modifier.drawBehind {
                        val w = size.width; val edge = if (single) 1.2.dp.toPx() else w
                        if (z.off) { if (single) drawRoundRect(bar, Offset(edge, edge), Size(w - 2 * edge, size.height - 2 * edge), CornerRadius(5.dp.toPx()), Stroke(edge, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))) else drawLine(bar, Offset(w / 2, 0f), Offset(w / 2, size.height), w / 2, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))) }
                        else if (z.record != null) clipRect { var y0 = -w; while (y0 < size.height) { drawLine(bar.copy(alpha = if (single) .45f else 1f), Offset(0f, y0 + w), Offset(w, y0), 1.5.dp.toPx()); y0 += if (single) 7.dp.toPx() else 4.dp.toPx() } }
                    }
                    val name = z.record?.let { r -> r.name.ifBlank { r.kind.label } } ?: z.shift.title
                    val y = axis.y(z.start).dp; val h = axis.y(z.end).dp - y
                    if (single) Box(Modifier.offset(gutter + rest, y).size(24.dp, h).clip(RoundedCornerShape(5.dp)).background(if (z.off) Color.Transparent else if (night) p.nightFill else p.dayFill).then(look).semantics { contentDescription = "$name ${clock(z.start)} – ${clock(z.end)}" }) {
                        if (z.record == null) Box(Modifier.fillMaxHeight().width(4.dp).background(bar))
                        // 다 들어가지 않으면 앞 글자만 적는다
                        val room = ((h - 12.dp) / 18.dp).toInt()
                        if (room > 0) T(name.filterNot { it.isWhitespace() }.take(room).toList().joinToString("\n"), 12.sp, Modifier.padding(start = if (z.record == null) 4.dp else 0.dp, top = if (room > 3) 10.dp else 4.dp).fillMaxWidth(), ink, align = TextAlign.Center)
                    } else Box(Modifier.offset(left(i), y).size(4.dp, h).then(if (z.record == null) Modifier.background(bar) else look))
                }
            }
            slot?.takeIf { !single }?.let { (d, a, b) ->
                val i = days.indexOf(d)
                if (i >= 0) Box(Modifier.offset(left(i) + inset, axis.y(a).dp).size(col - inset - 3.dp, axis.y(b).dp - axis.y(a).dp).clip(RoundedCornerShape(9.dp)).background(p.calB), Alignment.Center) {
                    T(if (days.size > 3) "+" else "${clock(a)} – ${if (b == 1440) "24:00" else clock(b)}", 13.sp, color = p.cal, align = TextAlign.Center)
                }
            }
            days.indices.forEach { i -> boxes[i].forEach { l ->
                val e = l.event; val h = tall(e); val old = s.past(e)
                Column(
                    Modifier.offset(left(i, l), top(e)).size(box(l) - 2.dp, h - 2.dp).alpha(if (lift?.event?.id == e.id) .3f else if (old) .65f else 1f)
                        .clip(RoundedCornerShape(if (single) 9.dp else 3.dp)).background(p.soft(e))
                        .drawBehind { if (!single) drawRect(p.of(e), size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
                        .semantics(mergeDescendants = true) { contentDescription = "${e.name} ${clock(e.start)} – ${clock(e.end)}"; onClick { onEvent(e); true } }
                        .padding(start = if (single) 10.dp else 6.dp, top = if (h < 30.dp) 1.dp else if (single) 6.dp else 3.dp, end = 3.dp),
                ) {
                    val size = if (single) 15.sp else if (days.size > 3 && col < 80.dp) 12.sp else 13.5.sp
                    T(e.name, size, color = p.of(e), weight = if (single) FontWeight.Bold else FontWeight.Medium, lines = if (h < 42.dp) 1 else if (h < 64.dp) 2 else 5, height = androidx.compose.ui.unit.TextUnit(1.25f, androidx.compose.ui.unit.TextUnitType.Em))
                    if (h >= 42.dp && col > 80.dp) T(if (single) "${clock(e.start)} – ${clock(e.end)}" else clock(e.start), if (single) 13.sp else 12.sp, color = p.of(e), lines = 1)
                }
                if (e.id in open && lift?.event?.id != e.id) FlowStrip(s, e, tiesOnly, h, Modifier.offset(left(i, l) + box(l) - 2.dp, top(e)).width(wide(l) - box(l) + 5.dp))
            } }
            // 여러 날을 볼 때는 칸이 좁아서 고른 칸 위에 따로 띄운다. 칸을 한 번 더 누르면 일정이다
            slot?.takeIf { !single && it.day in days }?.let { x ->
                val i = days.indexOf(x.day); val w = 126.dp; val y = axis.y(x.start).dp
                val at = (left(i) + col / 2 - w / 2).coerceIn(left(0), maxOf(left(0), left(days.lastIndex) + col - w - 3.dp))
                Row(Modifier.offset(at, if (y < 52.dp) axis.y(x.end).dp + 6.dp else y - 50.dp).size(w, 44.dp).shadow(4.dp, RoundedCornerShape(13.dp)).background(p.bg, RoundedCornerShape(13.dp)), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).fillMaxHeight().tap { slot = null; s.create(x.day, x.start, x.end - x.start) }, Alignment.Center) { T("일정", 14.sp, color = p.cal, weight = FontWeight.Bold) }
                    Box(Modifier.size(1.dp, 16.dp).background(p.cal.copy(alpha = .35f)))
                    Box(Modifier.weight(1f).fillMaxHeight().tap { slot = null; s.sheet = Sheet.Work(x.day, start = x.start, end = x.end) }, Alignment.Center) { T("복무", 14.sp, color = p.cal, weight = FontWeight.Bold) }
                }
            }
            slot?.takeIf { single }?.let { SlotBox(s, it, axis, left(0) + inset, col - inset - 3.dp) { x -> slot = x } }
            // 지금
            days.indexOf(s.today).takeIf { it >= 0 }?.let { i ->
                val y = axis.y(s.minute).dp
                Box(Modifier.offset(left(i), y - 1.dp).size(col, 2.dp).background(p.sun))
                Box(Modifier.offset(left(i) - 4.dp, y - 4.dp).size(8.dp).clip(CircleShape).background(p.sun))
            }
            // 들고 있는 일정
            lift?.let { l ->
                val i = days.indexOf(l.now.day).coerceAtLeast(0)
                val lane = Lane(l.now, 0, 1)
                val y = top(l.now); val h = tall(l.now); val x = left(i, lane); val w = wide(lane)
                Box(
                    Modifier.offset(x, y).size(w, h).shadow(8.dp, RoundedCornerShape(9.dp)).background(p.soft(l.now)).border(2.dp, p.of(l.now), RoundedCornerShape(9.dp))
                        .pointerInput(days) { detectTapGestures { lift?.let { val e = it.now; lift = null; s.edit(e) } } }
                        .pointerInput(days) {
                            follow({ o -> lift?.let { beginNow(Grip.MOVE, Offset(o.x, o.y + axisNow.y(it.now.start) * px)) } }, { endNow(it) }) { finger += it; applyNow() }
                        }.padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Column {
                        if (h > 40.dp || !single) T(l.now.name, if (single) 14.sp else 12.sp, color = p.of(l.now), weight = FontWeight.Bold, lines = 1)
                        T("${clock(l.now.start)} – ${clock(l.now.end)}", 12.sp, color = p.of(l.now), weight = FontWeight.Bold, lines = if (single) 1 else 2)
                    }
                }
                for (g in listOf(Grip.TOP, Grip.BOTTOM)) Box(
                    Modifier.offset(if (g == Grip.TOP) x + w - 38.dp else x - 6.dp, if (g == Grip.TOP) y - 22.dp else y + h - 22.dp).size(44.dp)
                        .semantics { contentDescription = if (g == Grip.TOP) "시작 시각 끌기" else "끝 시각 끌기" }
                        .pointerInput(g) {
                            follow({ lift?.let { l -> beginNow(g, Offset(0f, axisNow.y(if (g == Grip.TOP) l.now.start else l.now.end) * px)) } }, { endNow(it) }) { finger += it; applyNow() }
                        }, Alignment.Center,
                ) { Box(Modifier.size(15.dp).clip(CircleShape).background(p.of(l.now)).border(2.dp, p.sf, CircleShape)) }
            }
        }
    }
}
