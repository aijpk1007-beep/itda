package kr.itda.ui.cal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kr.itda.core.Event
import kr.itda.core.Holidays
import kr.itda.core.Tints
import kr.itda.core.badge
import kr.itda.core.Past
import kr.itda.core.Shift
import kr.itda.core.Show
import kr.itda.core.line
import kr.itda.core.bands
import kr.itda.core.clock
import kr.itda.core.keeps
import kr.itda.core.monthWeeks
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Palette
import kr.itda.ui.T
import kr.itda.ui.keepWords
import kr.itda.ui.tap

val DayNames = listOf("일", "월", "화", "수", "목", "금", "토")
fun nameOf(d: LocalDate) = DayNames[d.dayOfWeek.value % 7]
fun dateText(d: LocalDate) = "${d.monthValue}월 ${d.dayOfMonth}일"
fun Palette.dateColor(d: LocalDate): Color = if (Holidays.isRed(d)) sun else if (d.dayOfWeek == DayOfWeek.SATURDAY) sat else ink

@Composable
fun WeekdayHeader(mondayFirst: Boolean) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(27.dp).drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }) {
        repeat(7) { i ->
            val w = if (mondayFirst) (i + 1) % 7 else i
            T(DayNames[w], 12.5.sp, Modifier.weight(1f).padding(top = 4.dp), if (w == 0) p.sun else if (w == 6) p.sat else p.mut, align = TextAlign.Center)
        }
    }
}

/** 들고 있는 일정과 손가락 자리. [from]은 여러 날 띠에서 잡은 날이다 */
private data class Carry(val event: Event, val from: LocalDate, val at: Offset, val to: LocalDate?)
private data class ChipKey(val id: String, val day: LocalDate)

@Composable
fun MonthView(s: CalState, month: YearMonth, wide: Boolean) {
    val p = LocalPalette.current
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val weeks = remember(month, s.prefs.mondayFirst) { monthWeeks(month, s.prefs.mondayFirst) }
    val spots = remember(month, s.prefs.mondayFirst) { Spots() }
    var carry by remember { mutableStateOf<Carry?>(null) }
    /** 들었다 놓은 손가락이 칸을 누른 것으로 세지지 않게 한다 */
    var lifted by remember { mutableStateOf(false) }
    var view by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(carry != null) { s.carrying = carry != null }
    DisposableEffect(Unit) { onDispose { s.carrying = false } }

    fun cellAt(o: Offset) = spots.day(o)
    val onPick = remember(s, wide) { { d: LocalDate -> if (lifted) lifted = false else s.pick(d, !wide) } }

    LaunchedEffect(month, s.day, s.band, view) {
        // 고른 주가 화면 안에 들어오게 한다
        withFrameNanos { }
        val r = spots.of(s.day) ?: return@LaunchedEffect
        val extra = if (!wide && s.band) with(density) { 290.dp.toPx() } else 0f
        val target = when {
            r.top < scroll.value -> r.top
            r.bottom + extra > scroll.value + view -> minOf(r.top, r.bottom + extra - view)
            else -> return@LaunchedEffect
        }
        scroll.animateScrollTo(target.roundToInt().coerceAtLeast(0), tween(280, easing = Ease))
    }
    // 들고 있는 손가락이 위아래 끝에 가까울 때만 천천히 넘긴다
    fun pull(): Float {
        val c = carry ?: return 0f
        val y = c.at.y - scroll.value; val edge = with(density) { 46.dp.toPx() }
        return if (y < edge && scroll.canScrollBackward) -(edge - y) / 6 else if (y > view - edge && scroll.canScrollForward) (y - view + edge) / 6 else 0f
    }
    val pulling by remember(month) { derivedStateOf { pull() != 0f } }
    LaunchedEffect(pulling) {
        while (pulling) {
            withFrameNanos { }
            val m = scroll.scrollBy(pull())
            carry?.let { c -> val at = c.at.copy(y = c.at.y + m); carry = c.copy(at = at, to = cellAt(at)) }
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { view = it.height.toFloat() }.verticalScroll(scroll)) {
        Column(
            Modifier.fillMaxWidth().onPlaced { spots.root = it }
                .pointerInput(month) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { o ->
                            val e = spots.event(o)
                            if (e != null) {
                                lifted = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (e.holiday) s.notice = Notice("공휴일은 옮길 수 없어요") else cellAt(o)?.let { carry = Carry(e, it, o, it) }
                            }
                        },
                        onDragEnd = { carry?.let { c -> c.to?.let { to -> if (to != c.from) s.move(c.event, c.event.movedTo(c.event.day.plusDays(ChronoUnit.DAYS.between(c.from, to)))) } }; carry = null },
                        onDragCancel = { carry = null },
                    ) { change, d -> carry?.let { change.consume(); val at = it.at + d; carry = it.copy(at = at, to = cellAt(at)) } }
                },
        ) {
            weeks.forEach { week ->
                Week(s, month, week, wide, carry?.event?.id, carry?.to?.takeIf { it in week }, spots, onPick)
                if (!wide) Under(s, week)
            }
            Spacer(Modifier.height(90.dp))
        }
        carry?.let { c ->
            Box(Modifier.offset { IntOffset((c.at.x - 50.dp.toPx()).roundToInt(), (c.at.y - 48.dp.toPx()).roundToInt()) }.width(100.dp).shadow(8.dp, RoundedCornerShape(9.dp)).background(p.soft(c.event)).border(2.dp, p.of(c.event), RoundedCornerShape(9.dp)).padding(6.dp)) {
                T(c.event.name, 13.sp, Modifier.fillMaxWidth(), p.of(c.event), FontWeight.Bold, 2, TextAlign.Center)
            }
        }
    }
}

/** 칸과 일정이 놓인 자리. 끌거나 넘길 때만 재고, 놓일 때마다 화면을 다시 만들지 않는다 */
private class Spots {
    var root: LayoutCoordinates? = null
    private val cells = LinkedHashMap<LocalDate, LayoutCoordinates>()
    private val chips = LinkedHashMap<ChipKey, Pair<Event, LayoutCoordinates>>()
    private fun place(c: LayoutCoordinates?): Rect? = c?.let { root?.takeIf { r -> r.isAttached && it.isAttached }?.localBoundingBoxOf(it, false) }
    fun cell(d: LocalDate, c: LayoutCoordinates) { cells[d] = c }
    fun chip(e: Event, d: LocalDate, c: LayoutCoordinates) { chips[ChipKey(e.id, d)] = e to c }
    fun off(e: Event, d: LocalDate) { chips.remove(ChipKey(e.id, d)) }
    fun of(d: LocalDate) = place(cells[d])
    fun day(o: Offset) = cells.entries.firstOrNull { place(it.value)?.contains(o) == true }?.key
    fun event(o: Offset) = chips.values.lastOrNull { place(it.second)?.contains(o) == true }?.first
}

/** 고른 주 아래의 시간표. 다른 주를 골라도 이 주가 아니면 다시 만들지 않는다 */
@Composable
private fun Under(s: CalState, week: List<LocalDate>) {
    val open by remember(s, week) { derivedStateOf { s.day.takeIf { s.band && it in week } } }
    AnimatedVisibility(open != null, enter = expandVertically(tween(300, easing = Ease)) + fadeIn(tween(220)), exit = shrinkVertically(tween(300, easing = Ease)) + fadeOut(tween(150))) {
        val d = remember { mutableStateOf(s.day) }
        open?.let { d.value = it }
        DayBand(s, d.value)
    }
}

@Composable
private fun Week(s: CalState, month: YearMonth, week: List<LocalDate>, wide: Boolean, lifted: String?, drop: LocalDate?, spots: Spots, onPick: (LocalDate) -> Unit) {
    val picked by remember(s, week, wide) { derivedStateOf { s.day.takeIf { (wide || s.band) && it in week } } }
    val p = LocalPalette.current; val o = s.prefs
    val strips = remember(week, s.events, o.show) { bands(week, s.events) { it.multiDay && o.show.keeps(it) } }
    val rows = (strips.maxOfOrNull { it.row } ?: -1) + 1
    // 파스텔 바탕이면 근무가 날짜 아래에 한 줄을 차지한다
    val bar = o.pastel && s.book.used && o.show != Show.EVENTS && (o.dutyText || o.show == Show.DUTY); val head = if (bar) 46 else 27
    Box(Modifier.fillMaxWidth().drawBehind { drawLine(p.cell, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            week.forEachIndexed { i, d ->
                Day(s, month, d, i, wide, d == picked, drop == d, lifted, rows, bar, spots, onPick)
            }
        }
        strips.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(top = (head + b.row * 20).dp)) {
                if (b.from > 0) Spacer(Modifier.weight(b.from.toFloat()))
                androidx.compose.runtime.DisposableEffect(b.event, week) { onDispose { spots.off(b.event, week[0]) } }
                Box(Modifier.weight((b.to - b.from + 1).toFloat()).padding(horizontal = 2.dp).height(18.dp).onPlaced { spots.chip(b.event, week[0], it) }.alpha(if (lifted == b.event.id) .3f else if ((b.from..b.to).all { YearMonth.from(week[it]) != month }) .52f else 1f).clip(RoundedCornerShape(3.dp)).background(p.of(b.event)).padding(horizontal = 3.dp), Alignment.Center) {
                    T(b.event.name, 12.sp, color = p.bg, lines = 1)
                }
                if (b.to < 6) Spacer(Modifier.weight((6 - b.to).toFloat()))
            }
        }
    }
}

@Composable
private fun RowScope.Day(s: CalState, month: YearMonth, d: LocalDate, i: Int, wide: Boolean, on: Boolean, drop: Boolean, lifted: String?, rows: Int, bar: Boolean, spots: Spots, onPick: (LocalDate) -> Unit) {
    val p = LocalPalette.current; val o = s.prefs
    val other = YearMonth.from(d) != month
    val list = s.shown(d).filter { !it.multiDay && (o.past != Past.HIDE || !s.past(it)) }
    val tied = s.ties(Target(day = d)).size
    Column(
        Modifier.weight(1f).fillMaxHeight().heightIn(min = if (wide) 106.dp else 92.dp).onPlaced { spots.cell(d, it) }
            .background(if (drop) p.calB else if (on) p.wd else if (other) p.away else Color.Transparent)
            .drawBehind { if (i < 6) drawLine(p.cell, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx()) }
            .tap { onPick(d) }
            .semantics(mergeDescendants = true) { contentDescription = "${dateText(d)} ${nameOf(d)}요일, 일정 ${list.size}개" + if (tied > 0) ", 이음 ${tied}개" else ""; selected = on }
            .padding(bottom = 4.dp),
    ) {
        val w = s.work(d); val duty = w?.let(::cellText).orEmpty()
        Row(Modifier.fillMaxWidth().height(27.dp).alpha(if (other) .6f else 1f).padding(start = if (wide) 5.dp else 3.dp, end = 1.dp, top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!bar && duty.isNotEmpty() && o.show != Show.EVENTS && (o.dutyText || o.show == Show.DUTY))
                T(if (wide || tied < 2 && duty.length < 4) duty else if (w!!.duty) duty.take(1) + "★" else duty.take(1), 12.sp, color = p.tone(w), lines = 1, tight = true)
            Spacer(Modifier.weight(1f))
            if (tied > 0) { Icon(Glyph.TIE, 12.dp, p.mut); if (tied > 1) T("$tied", 12.sp, color = p.mut, lines = 1, tight = true) }
            val now = d == s.today
            Box(Modifier.widthIn(min = 23.dp).height(21.dp).clip(RoundedCornerShape(6.dp)).background(if (now) p.cal else Color.Transparent).padding(horizontal = 2.dp), Alignment.Center) {
                T(if (d.dayOfMonth == 1) "${d.monthValue}/1" else "${d.dayOfMonth}", 14.sp, color = if (now) p.bg else p.dateColor(d), weight = if (now || d.dayOfMonth == 1) FontWeight.Bold else FontWeight.Medium, lines = 1)
            }
        }
        if (bar) w?.badge(o.tints).let { b ->
            Box(Modifier.fillMaxWidth().height(19.dp).alpha(if (other) .6f else 1f).padding(start = 2.dp, end = 2.dp, bottom = 2.dp).clip(RoundedCornerShape(4.dp)).background(if (b == null) Color.Transparent else p.soft(b.color)), Alignment.Center) {
                if (b != null) T((if (o.pictures) b.picture else "") + b.text, 12.sp, lines = 1, tight = true)
            }
        }
        Spacer(Modifier.height((rows * 20).dp))
        Column(Modifier.fillMaxWidth().weight(1f).alpha(if (other) .52f else 1f)) {
        s.almanac(d).forEach { T(it, 11.5.sp, Modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp, bottom = 1.dp), p.mut, lines = 1, tight = true) }
        list.forEach { e ->
            androidx.compose.runtime.DisposableEffect(e, d) { onDispose { spots.off(e, d) } }
            Chip(e, s, wide, Modifier.onPlaced { spots.chip(e, d, it) }.alpha(if (lifted == e.id) .3f else if (s.past(e) && o.past == Past.FADE) .78f else 1f))
        }
        if (o.show != Show.DUTY) s.todosOn(d).forEach { TodoChip(it, wide, if (o.pastel) p.soft(Tints.of(Tints.TODO, o.tints)) else null) }
        if (o.show != Show.EVENTS) w?.records.orEmpty().filter { it.line }.forEach { r -> Box(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 2.dp).clip(RoundedCornerShape(3.dp)).background(p.s2).padding(horizontal = 4.dp, vertical = 2.dp)) { T(r.title, 12.sp, color = p.ink, lines = 1) } }
        if (o.memos) s.memosOn(d).let { l ->
            if (l.isNotEmpty()) Spacer(Modifier.weight(1f).heightIn(min = 2.dp))
            l.forEach { HandText(it.title, 14.sp, Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 1.dp).background(p.slip).padding(horizontal = 3.dp), p.note, 1) }
        }
        }
    }
}

@Composable
private fun Chip(e: Event, s: CalState, wide: Boolean, modifier: Modifier) {
    val p = LocalPalette.current; val solid = s.prefs.solid
    val red = if (e.holiday && s.prefs.pastel) Tints.of(Tints.RED, s.prefs.tints) else null
    val deep = red?.let(p::deep) ?: p.of(e); val soft = red?.let(p::soft) ?: p.soft(e)
    Box(modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 2.dp).clip(RoundedCornerShape(3.dp)).background(if (solid) deep else soft).padding(start = 4.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)) {
        T(keepWords(e.name), if (wide) 12.5.sp else 12.sp, Modifier.clearAndSetSemantics { text = AnnotatedString(e.name) }, color = if (solid) p.bg else deep, lines = s.prefs.lines, height = 1.29.em)
    }
}

/** 고른 주 아래에 펼쳐지는 가로 시간표 */
@Composable
private fun DayBand(s: CalState, d: LocalDate) {
    val p = LocalPalette.current
    val all = s.shown(d); val timed = all.filter { !it.allDay }; val whole = all.filter { it.allDay }
    Column(Modifier.fillMaxWidth().background(p.wd).drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(top = 4.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            T("${d.dayOfMonth}일 ${nameOf(d)}요일", 17.sp, color = p.dateColor(d), weight = FontWeight.Bold, lines = 1)
            Box(Modifier.weight(1f).padding(start = 8.dp)) { WorkTap(s, d, brief = true) }
            Box(Modifier.height(48.dp).tap { s.dayCard = true }.padding(horizontal = 10.dp), Alignment.Center) { T("하루 보기", 14.sp, color = p.cal, weight = FontWeight.Bold) }
            IconTap(Glyph.CLOSE, "접기", color = p.cal) { s.band = false }
        }
        s.almanac(d).takeIf { it.isNotEmpty() }?.let { T(it.joinToString(", "), 13.sp, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp), p.mut) }
        if (whole.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
            whole.forEach { e -> Box(Modifier.clip(RoundedCornerShape(5.dp)).background(p.soft(e)).tap { s.edit(e) }.padding(horizontal = 9.dp, vertical = 3.dp)) { T(e.name, 13.5.sp, color = p.of(e), lines = 1) } }
        }
        // 날짜에 이은 자료. 시간이 없으니 시간 일정보다 위에 둔다
        val tied = s.ties(Target(day = d))
        if (tied.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 16.dp), Arrangement.spacedBy(10.dp)) {
            T("이음", 13.sp, Modifier.padding(top = 10.dp), p.mut, lines = 1)
            TieStrip(s, Target(day = d), tied)
        }
        DayMemos(s, d, Modifier.padding(start = 16.dp))
        DayTodos(s, d, Modifier.padding(horizontal = 16.dp))
        if (timed.isNotEmpty()) {
            val scroll = rememberScrollState()
            val focus = timed.firstOrNull { !s.past(it) } ?: timed.first()
            val density = LocalDensity.current
            LaunchedEffect(d) { scroll.scrollTo(with(density) { (focus.start - 55).coerceAtLeast(0).dp.roundToPx() }) }
            // 1분이 1dp. 이름이 겹치지 않게 줄을 나눈다
            val ends = mutableListOf<Int>()
            val placed = timed.map { e ->
                val w = maxOf(e.end - e.start, e.name.length * 15, 94) + 12
                var r = ends.indexOfFirst { it <= e.start }
                if (r < 0) { r = ends.size; ends += e.start + w } else ends[r] = e.start + w
                e to r
            }
            Box(Modifier.horizontalScroll(scroll).size(1500.dp, (36 + ends.size * 60).dp).drawBehind {
                for (h in 0..24) drawLine(p.ln, Offset((20 + h * 60).dp.toPx(), 20.dp.toPx()), Offset((20 + h * 60).dp.toPx(), size.height), 1.dp.toPx())
                if (d == s.today) drawLine(p.sun, Offset((20 + s.minute).dp.toPx(), 18.dp.toPx()), Offset((20 + s.minute).dp.toPx(), size.height), 2.dp.toPx())
            }) {
                for (h in 0..24) T("$h", 12.sp, Modifier.offset((5 + h * 60).dp).width(30.dp), p.mut, align = TextAlign.Center)
                placed.forEach { (e, r) ->
                    Column(Modifier.offset((20 + e.start).dp, (30 + r * 60).dp).height(58.dp).alpha(if (s.past(e)) .78f else 1f).tap { s.edit(e) }) {
                        Box(Modifier.size((e.end - e.start - 3).coerceAtLeast(9).dp, 8.dp).clip(RoundedCornerShape(4.dp)).background(p.of(e)))
                        T("${clock(e.start)} – ${clock(e.end)}", 12.5.sp, Modifier.padding(top = 3.dp), p.mut, lines = 1)
                        val n = s.ties(Target(e.id)).size
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(e.name, 15.sp, lines = 1, height = TextUnit.Unspecified)
                            if (n > 0) Row(Modifier.tap { s.sheet = Sheet.Card(e.id) }.semantics(mergeDescendants = true) { contentDescription = "${e.name} 이음 ${n}개 보기" }.padding(horizontal = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { Icon(Glyph.TIE, 14.dp, p.cal); T("$n", 13.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
                        }
                    }
                }
            }
        }
        if (timed.isEmpty() && tied.isEmpty() && s.todosOn(d).isEmpty()) T("시간 정한 일정 없음", 13.sp, Modifier.padding(start = 16.dp, top = 6.dp), p.mut, lines = 1)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            Foot(Glyph.ADD, "일정", p.cal) { s.create(d) }
            Foot(Glyph.ADD, "할 일", p.cal) { s.newTodo(d) }
            Foot(Glyph.ADD, "복무", p.cal) { s.openWork(d) }
            if (tied.isEmpty()) Foot(Glyph.ADD, "자료", p.cal) { s.sheet = Sheet.Attach(Target(day = d)) }
        }
    }
}
