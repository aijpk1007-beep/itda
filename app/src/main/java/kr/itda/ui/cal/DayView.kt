package kr.itda.ui.cal

import androidx.compose.foundation.layout.heightIn
import kr.itda.ui.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Event
import kr.itda.core.Shift
import kr.itda.core.Show
import kr.itda.core.clock
import kr.itda.ui.Glyph
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.itda.core.DayWork
import kr.itda.core.Tone

fun shiftText(s: Shift) = if (s.works) "${s.title} ${clock(s.start)} – ${if (s.end > DAY_MINUTES) "다음 날 " + clock(s.end - DAY_MINUTES) else clock(s.end)}" else s.title

/** 하루의 근무를 한 줄로. 바뀐 것이 없으면 시각까지, 바뀐 날은 무엇이 어떻게 바뀌었는지 */
fun workText(w: DayWork) = if (w.records.isEmpty() && w.shifts.size == 1) shiftText(w.shifts[0]) + (if (w.duty) " · 당번" else "") else w.text
/** 좁은 칸에 쓰는 글자. 쉬는 날은 비운다. 당번은 별을 단다 */
fun cellText(w: DayWork) = (if (w.works || w.away != null) w.label else "") + if (w.duty) "★" else ""
fun kr.itda.ui.Palette.tone(w: DayWork?) = when { w == null -> mut; w.away != null -> cal; w.shifts.any { it.tone == Tone.NIGHT || it.tone == Tone.FULL } -> nightText; else -> dayText }

/** Home의 짧은 근무 줄: 이름과 시각. '야간', '17:00 – 08:00'. 바뀐 날은 무엇이 바뀌었는지 그대로 적는다. 다 적힌 것은 누르면 나오는 창에 있다 */
fun workShort(w: DayWork): Pair<String, String> { val x = w.shifts.singleOrNull()?.takeIf { w.records.isEmpty() && it.works } ?: return workText(w) to ""
    return x.title.removeSuffix("근무").ifEmpty { x.title }.trim() + (if (w.duty) " · 당번" else "") to "${clock(x.start)} – ${clock(if (x.end > DAY_MINUTES) x.end - DAY_MINUTES else x.end)}" }

/** 근무를 누르면 그날의 휴가, 대직, 출장을 적는다 */
@Composable
fun WorkTap(s: CalState, d: LocalDate, modifier: Modifier = Modifier, brief: Boolean = false) {
    val p = LocalPalette.current; val w = s.work(d) ?: return; val on = s.duty?.takeIf { d == s.today && it.carried }
    val t = on?.let { "${it.shift.title} 중, ${clock(it.end)}까지" } ?: (if (brief) cellText(w).ifEmpty { w.label } else workText(w)).ifEmpty { "근무 적기" }
    Row(modifier.heightIn(min = 44.dp).tap("근무 적기") { s.sheet = Sheet.Work(if (on != null) d.minusDays(1) else d) }, verticalAlignment = Alignment.CenterVertically) {
        T(t, 13.5.sp, Modifier.weight(1f, false), p.mut, lines = 2); Icon(Glyph.RIGHT, 13.dp, p.mut)
    }
}

/** 하루 목록. 태블릿은 옆에, 휴대폰은 아래 창에 나온다 */
@Composable
fun DayPanel(s: CalState, d: LocalDate) {
    val p = LocalPalette.current
    val list = s.shown(d)
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("${dateText(d)} ${nameOf(d)}요일", 24.sp, color = p.dateColor(d), weight = FontWeight.Bold, tight = true)
                val count = list.count { !it.holiday }
                if (!s.book.used || count == 0 && s.work(d)?.text.isNullOrEmpty()) T(if (count > 0) "일정 $count" else "일정이 없는 날", 13.5.sp, Modifier.padding(top = 2.dp), p.mut)
                if (s.book.used) WorkTap(s, d)
                s.almanac(d).takeIf { it.isNotEmpty() }?.let { T(it.joinToString(", "), 13.sp, color = p.mut) }
            }
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(p.calB)) { IconTap(Glyph.ADD, "일정 넣기", color = p.cal) { s.create(d) } }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
        DayRows(s, d, list, if (s.prefs.show == Show.EVENTS) emptyList() else s.book.spans(d), p.cal)
        kr.itda.ui.ieum.DayBoxes(s, d)
    }
}

/** 하루 시간표. 화면 전체를 쓴다 */
@Composable
fun Timeline(s: CalState) {
    val p = LocalPalette.current; val d = s.day
    var pane by remember(d) { mutableStateOf(false) }
    val tied = LocalConfiguration.current.screenWidthDp < 600 && s.shown(d).any { !it.allDay && s.ties(Target(it.id)).isNotEmpty() }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                T(if (tied) "${d.dayOfMonth}일 ${nameOf(d)}" else "${dateText(d)} ${nameOf(d)}요일", 18.sp, color = p.dateColor(d), weight = FontWeight.Bold, lines = 1)
                s.work(d)?.let { T(if (tied) it.text else workText(it), 12.5.sp, color = p.mut, lines = 1) }
            }
            if (tied) Segments(listOf(false to "flow", true to "이음"), pane, Modifier.padding(end = 4.dp)) { pane = it }
            IconTap(Glyph.LEFT, "앞 날", size = 18.dp, color = p.mut) { s.select(d.minusDays(1)) }
            IconTap(Glyph.RIGHT, "다음 날", size = 18.dp, color = p.mut) { s.select(d.plusDays(1)) }
            IconTap(Glyph.ADD, "일정 넣기", color = p.cal) { s.create(d) }
        }
        Turning(d, { it.toEpochDay().toInt() }, { LocalDate.ofEpochDay(it.toLong()) }, Modifier.weight(1f).fillMaxWidth(), onTurn = s::select) { Hours(s, it, pane) }
    }
}

@Composable
private fun Hours(s: CalState, d: LocalDate, pane: Boolean) {
    val p = LocalPalette.current; val density = LocalDensity.current
    val scroll = rememberScrollState(with(density) { val first = s.shown(d).firstOrNull { !it.allDay }?.start ?: 540; ((((if (d == s.today) s.minute else first) - 90).coerceAtLeast(0)) / 60f * 64).dp.roundToPx() })
    Column(Modifier.fillMaxSize()) {
        s.shown(d).filter { it.allDay }.forEach { e: Event ->
            Row(Modifier.fillMaxWidth().padding(start = 50.dp, end = 12.dp, bottom = 4.dp).clip(RoundedCornerShape(9.dp)).background(p.soft(e)).tap { if (e.holiday) s.edit(e) else s.sheet = Sheet.Card(e.id) }.padding(horizontal = 10.dp, vertical = 8.dp)) {
                T(e.name, 14.sp, Modifier.weight(1f), p.of(e), FontWeight.Bold); T(if (e.holiday) "공휴일" else "종일", 13.sp, color = p.of(e))
            }
        }
        s.almanac(d).takeIf { it.isNotEmpty() }?.let { T(it.joinToString(", "), 13.sp, Modifier.padding(start = 50.dp, end = 12.dp, bottom = 6.dp), p.mut) }
        DayTodos(s, d, Modifier.padding(horizontal = 12.dp))
        s.ties(Target(day = d)).takeIf { it.isNotEmpty() }?.let { l ->
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { T("이 날", 12.5.sp, Modifier.width(38.dp), p.mut); TieStrip(s, Target(day = d), l) }
        }
        DayMemos(s, d, Modifier.padding(start = 12.dp), 38.dp)
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
        HourGrid(s, listOf(d), scroll, 64.dp, 48.dp, pane) { s.sheet = Sheet.Card(it.id) }
    }
}
