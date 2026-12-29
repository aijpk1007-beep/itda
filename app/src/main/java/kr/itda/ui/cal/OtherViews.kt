package kr.itda.ui.cal

import kr.itda.core.DAY_MINUTES
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kr.itda.core.ListItem
import kr.itda.core.Shift
import kr.itda.core.Show
import kr.itda.core.bands
import kr.itda.core.busy
import kr.itda.core.clock
import kr.itda.core.eventsOn
import kr.itda.core.holidayEvent
import kr.itda.core.keeps
import kr.itda.core.monthList
import kr.itda.core.weekStart
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap

@Composable
fun WeekView(s: CalState, wide: Boolean) {
    val p = LocalPalette.current
    val n = if (s.prefs.threeDays && !wide) 3 else 7
    val first = if (n == 3) s.day.minusDays(1) else weekStart(s.day, s.prefs.mondayFirst)
    val days = List(n) { first.plusDays(it.toLong()) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(Unit) { scroll.scrollTo(with(density) { (7.3f * 46).dp.roundToPx() }) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Glyph.LEFT, "앞으로") { s.select(s.day.minusDays(n.toLong())) }
            val last = days.last()
            T("${dateText(first)} – ${if (last.month == first.month) "${last.dayOfMonth}일" else dateText(last)}", 15.sp, weight = FontWeight.Bold, lines = 1)
            IconTap(Glyph.RIGHT, "뒤로") { s.select(s.day.plusDays(n.toLong())) }
            Spacer(Modifier.weight(1f))
            if (!wide) Segments(listOf(true to "3일", false to "7일"), s.prefs.threeDays) { s.set(s.prefs.copy(threeDays = it)) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 38.dp)) {
            days.forEach { d ->
                val now = d == s.today; val w = s.work(d)
                Column(Modifier.weight(1f).tap { s.openDay(d, true) }.padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(nameOf(d), 12.5.sp, color = p.dateColor(d).let { if (it == p.ink) p.mut else it })
                        if (s.ties(Target(day = d)).isNotEmpty()) Icon(Glyph.TIE, 11.dp, p.mut)
                    }
                    Box(Modifier.size(32.dp, 26.dp).clip(RoundedCornerShape(7.dp)).background(if (now) p.cal else Color.Transparent), Alignment.Center) {
                        T("${d.dayOfMonth}", 17.sp, color = if (now) p.bg else p.dateColor(d), weight = if (now) FontWeight.Bold else FontWeight.Medium)
                    }
                    if (s.book.used) T(if (w != null && s.prefs.show != Show.EVENTS) cellText(w).ifEmpty { " " } else " ", 12.sp, color = p.tone(w), lines = 1)
                    s.almanac(d).firstOrNull()?.let { T(it, 11.5.sp, color = p.mut, lines = 1, tight = true) }
                }
            }
        }
        val whole = bands(days, s.events + days.mapNotNull(::holidayEvent)) { it.allDay && s.prefs.show.keeps(it) }
        Box(Modifier.fillMaxWidth().padding(start = 38.dp)) {
            whole.forEach { b ->
                Row(Modifier.fillMaxWidth().padding(top = (b.row * 22).dp, bottom = 4.dp)) {
                    if (b.from > 0) Spacer(Modifier.weight(b.from.toFloat()))
                    Box(Modifier.weight((b.to - b.from + 1).toFloat()).padding(horizontal = 2.dp).height(20.dp).clip(RoundedCornerShape(3.dp)).background(p.of(b.event)).tap { s.edit(b.event) }.padding(horizontal = 6.dp), Alignment.Center) { T(b.event.name, 12.sp, color = p.bg, lines = 1) }
                    if (b.to < n - 1) Spacer(Modifier.weight((n - 1 - b.to).toFloat()))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
        HourGrid(s, days, scroll, 46.dp, 0.dp) { s.openDay(it.day, true) }
    }
}

@Composable
fun ListView(s: CalState, month: YearMonth, wide: Boolean) {
    val p = LocalPalette.current; val show = s.prefs.show
    val tied = s.links.filter { it.eventId == null }.mapNotNull { it.day }.toSet() + s.memos.filter { s.free(it) }.mapNotNull { it.day } + s.todos.filter { it.from == null }.mapNotNull { it.day }
    val items = remember(month, s.events, s.prefs, s.records, tied) { monthList(month, s.events, s.book, show, if (show == Show.DUTY) emptySet() else tied) }
    val state = rememberLazyListState()
    LaunchedEffect(month) {
        val i = items.indexOfFirst { when (it) { is ListItem.Day -> it.day >= s.today; is ListItem.Gap -> it.to >= s.today } }
        if (month == YearMonth.from(s.today) && i > 0) state.scrollToItem(i)
    }
    val line = Modifier.drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
    LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(start = 22.dp, end = 22.dp, bottom = 90.dp)) {
        items(items.size) { i ->
            when (val it = items[i]) {
                is ListItem.Gap -> Row(Modifier.widthIn(max = 716.dp).fillMaxWidth().heightIn(min = 52.dp).then(line).tap { s.create(it.from) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    T(if (it.from == it.to) "${it.from.dayOfMonth}" else "${it.from.dayOfMonth} – ${it.to.dayOfMonth}", 21.sp, color = p.mut, weight = FontWeight.Bold)
                    T(if (show == Show.DUTY) "비번" else "비어 있어요", 14.sp, color = p.mut)
                }
                is ListItem.Day -> Column(Modifier.widthIn(max = 716.dp).fillMaxWidth().then(line).padding(top = 20.dp, bottom = 14.dp)) {
                    Row(Modifier.fillMaxWidth().tap { s.openDay(it.day, !wide) }) {
                        T("${it.day.dayOfMonth}", 48.sp, Modifier.weight(1f), if (it.day == s.today) p.cal else p.dateColor(it.day), FontWeight.Bold, height = 1.em, tight = true)
                        Column(horizontalAlignment = Alignment.End) {
                            T("${nameOf(it.day)}요일", 15.sp, color = p.dateColor(it.day), weight = FontWeight.Bold)
                            if (show != Show.EVENTS) it.work?.let { x -> T(x.text, 13.5.sp, color = p.mut) }
                            s.almanac(it.day).forEach { x -> T(x, 13.sp, color = p.mut) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val shift = it.work?.main; val ties = s.ties(Target(day = it.day))
                    if (ties.isNotEmpty()) TieStrip(s, Target(day = it.day), ties)
                    if (show == Show.DUTY && shift?.works == true) ListRow(clock(shift.start), shift.title, if (shift.end > DAY_MINUTES) "다음 날 ${clock(shift.end - DAY_MINUTES)}까지" else "${clock(shift.end)}까지", p.tone(it.work), false) { s.openDay(it.day, !wide) }
                    it.events.forEach { e ->
                        val time = when { e.holiday -> "공휴일"; e.multiDay -> "${ChronoUnit.DAYS.between(e.day, it.day) + 1}/${ChronoUnit.DAYS.between(e.day, e.lastDay) + 1}일"; e.allDay -> "종일"; else -> clock(e.start) }
                        ListRow(time, e.name, e.ddayLabel(s.today)?.takeIf { _ -> e.day == it.day }.orEmpty(), p.of(e), s.past(e)) { s.edit(e) }
                    }
                    if (show != Show.DUTY) DayTodos(s, it.day)
                }
            }
        }
    }
}

@Composable
private fun ListRow(time: String, name: String, tail: String, color: Color, old: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        T(time, 13.5.sp, Modifier.width(62.dp), if (old) p.mut else color, if (old) FontWeight.Normal else FontWeight.Bold, 1)
        T(name, 16.sp, Modifier.weight(1f), if (old) p.mut else p.ink)
        if (tail.isNotEmpty()) T(tail, 13.sp, color = if (tail.startsWith("D-")) p.cal else p.mut, weight = if (tail.startsWith("D-")) FontWeight.Bold else FontWeight.Normal)
    }
}

/** 한 해를 한눈에. 바쁜 날이나 근무를 본다 */
@Composable
fun YearView(s: CalState, wide: Boolean) {
    val p = LocalPalette.current; val year = s.month.year
    val grid = rememberLazyGridState()
    LaunchedEffect(year) { if (s.month.monthValue > 1) grid.scrollToItem(s.month.monthValue - 1) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 13.dp, end = 16.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Segments(listOf(false to "바쁜 날", true to "근무"), s.heatDuty) { s.heatDuty = it }
            Spacer(Modifier.width(4.dp))
            val key = if (s.heatDuty) listOf(p.dayBar.copy(alpha = .42f) to "주간", p.nightBar.copy(alpha = .42f) to "야간") else listOf(p.cal.copy(alpha = .13f) to "한가함", p.cal.copy(alpha = .62f) to "바쁨")
            key.forEach { (c, t) -> Box(Modifier.size(16.dp).clip(CircleShape).background(c)); T(t, 13.sp, color = p.mut) }
        }
        if (s.heatDuty && !s.book.used) Hint("근무 형태를 고르면 근무가 채워져요") { s.workOpen = true }
        LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize(), grid, PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp), horizontalArrangement = Arrangement.spacedBy(34.dp)) {
            items(12) { i ->
                val m = YearMonth.of(year, i + 1)
                Column(Modifier.widthIn(max = 420.dp)) {
                    Row(Modifier.padding(top = 14.dp, start = 8.dp).height(48.dp).tap { s.go(m); s.mode = Mode.MONTH }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { T("${m.monthValue}월", 20.sp, weight = FontWeight.Bold); Icon(Glyph.RIGHT, 15.dp, p.mut) }
                    val lead = ChronoUnit.DAYS.between(weekStart(m.atDay(1), s.prefs.mondayFirst), m.atDay(1)).toInt()
                    for (r in 0..(lead + m.lengthOfMonth() - 1) / 7) Row(Modifier.fillMaxWidth()) {
                        for (c in 0..6) {
                            val k = r * 7 + c - lead + 1
                            Box(Modifier.weight(1f).height(44.dp), Alignment.Center) { if (k in 1..m.lengthOfMonth()) YearDay(s, m.atDay(k), wide) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearDay(s: CalState, d: LocalDate, wide: Boolean) {
    val p = LocalPalette.current
    val level = if (s.heatDuty) 0 else busy(d, s.events)
    val shift = if (s.heatDuty) s.work(d)?.main?.takeIf { it.works } else null
    val fill = when { shift != null && !shift.night -> p.dayBar.copy(alpha = .42f); shift != null -> p.nightBar.copy(alpha = .42f); else -> p.cal.copy(alpha = floatArrayOf(0f, .13f, .26f, .42f, .84f)[level]) }
    val now = d == s.today
    Box(
        Modifier.size(44.dp).tap { s.openDay(d, !wide) }.semantics(mergeDescendants = true) { contentDescription = dateText(d) }.padding(1.dp)
            .then(if (now) Modifier.border(2.dp, p.cal, CircleShape) else Modifier).padding(3.dp).clip(CircleShape).background(fill.compositeOver(p.bg)),
        Alignment.Center,
    ) { T("${d.dayOfMonth}", 14.5.sp, color = if (level > 3) p.bg else p.dateColor(d), weight = if (now) FontWeight.Bold else FontWeight.Normal) }
}

@Composable
fun Hint(text: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.calB).tap(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, 14.sp, Modifier.weight(1f), p.cal, FontWeight.Medium); Icon(Glyph.RIGHT, 16.dp, p.cal)
    }
}
