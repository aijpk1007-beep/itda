package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.DAY_MINUTES
import kr.itda.core.DayRow
import kr.itda.core.Event
import kr.itda.core.Shift
import kr.itda.core.Show
import kr.itda.core.clock
import kr.itda.core.dayRows
import kr.itda.core.duration
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

private val glyphs = listOf(
    Regex("점검|순회|정비|수리") to Glyph.WRENCH, Regex("식사|점심|저녁|아침|밥") to Glyph.CUP,
    Regex("회의|교육|모임|면담") to Glyph.PEOPLE, Regex("공부|시험|강의|복습") to Glyph.BOOK,
)

fun shiftText(s: Shift) = if (s.works) "${s.title} ${clock(s.start)} – ${if (s.end > DAY_MINUTES) "다음 날 " + clock(s.end - DAY_MINUTES) else clock(s.end)}" else s.title

/** 하루 목록. 태블릿은 옆에, 휴대폰은 아래 창에 나온다 */
@Composable
fun DayPanel(s: CalState, d: LocalDate) {
    val p = LocalPalette.current
    val list = s.shown(d); val shift = s.prefs.cycle?.on(d)
    val rows = dayRows(list, if (s.prefs.show == Show.EVENTS) emptyList() else s.prefs.cycle?.spans(d).orEmpty(), if (d == s.today) s.minute else null)
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("${dateText(d)} ${nameOf(d)}요일", 24.sp, color = p.dateColor(d), weight = FontWeight.Bold, tight = true)
                val count = list.count { !it.holiday }
                T(listOfNotNull(shift?.let(::shiftText), if (count > 0) "일정 $count" else null).joinToString(", ").ifEmpty { "일정이 없는 날" }, 13.5.sp, Modifier.padding(top = 2.dp), p.mut)
            }
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(p.calB)) { IconTap(Glyph.ADD, "일정 넣기", color = p.cal) { s.create(d) } }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
        if (rows.isEmpty()) T(if (shift?.works == true) "${shift.title}만 있어요." else "아직 적은 일정이 없어요.", 14.sp, Modifier.padding(vertical = 16.dp), p.mut)
        rows.forEach { RowOf(s, d, it) }
        Row(Modifier.fillMaxWidth().padding(start = 80.dp)) {
            Row(Modifier.height(48.dp).tap { s.create(d) }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Icon(Glyph.ADD, 17.dp, p.cal); T("일정", 14.sp, color = p.cal, weight = FontWeight.Medium) }
            Spacer(Modifier.weight(1f))
            Row(Modifier.height(48.dp).tap { s.select(d); s.timeline = true }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { T("하루 시간표", 14.sp, color = p.cal, weight = FontWeight.Medium); Icon(Glyph.RIGHT, 15.dp, p.cal) }
        }
    }
}

@Composable
private fun RowOf(s: CalState, d: LocalDate, r: DayRow) {
    val p = LocalPalette.current
    val rail = Modifier.width(30.dp).fillMaxHeight().drawBehind { drawRect(p.ln, Offset(size.width / 2 - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height)) }
    val under = Modifier.drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        when (r) {
            is DayRow.Item -> {
                val e = r.event; val old = s.past(e) && s.prefs.past != kr.itda.core.Past.KEEP
                val live = !e.allDay && d == s.today && s.minute in e.start until e.end
                val tall = if (e.allDay) 46 else ((e.end - e.start) * 3 / 4).coerceIn(46, 104)
                Column(Modifier.width(38.dp).fillMaxHeight().heightIn(min = (tall + 6).dp).padding(top = 9.dp, bottom = 7.dp), Arrangement.SpaceBetween) {
                    T(if (e.allDay) "종일" else clock(e.start), 12.5.sp, color = p.mut, lines = 1, tight = true)
                    if (r.showEnd) T(clock(e.end), 12.5.sp, color = p.mut, lines = 1, tight = true)
                }
                Box(rail.padding(vertical = 3.dp), Alignment.TopCenter) {
                    val done = when { s.past(e) -> 1f; live -> (s.minute - e.start) / (e.end - e.start).toFloat(); else -> 0f }
                    Box(Modifier.width(30.dp).fillMaxHeight().alpha(if (old) .5f else 1f).clip(RoundedCornerShape(15.dp)).background(p.soft(e)).drawBehind { drawRect(p.of(e), size = Size(size.width, size.height * done)) }, Alignment.TopCenter) {
                        glyphs.firstOrNull { it.first.containsMatchIn(e.name) }?.second?.let { Box(Modifier.padding(top = 7.dp)) { Icon(it, 18.dp, if (done * tall > 27) p.bg else p.of(e)) } }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().then(under).tap { s.edit(e) }.alpha(if (old) .75f else 1f), Arrangement.Center) {
                    val wait = if (d == s.today && !e.allDay) when { live -> "${duration(e.end - s.minute)} 남음"; e.start > s.minute && s.shown(d).none { !it.allDay && it.end > s.minute && it.start < e.start } -> "${duration(e.start - s.minute)} 뒤"; else -> null } else null
                    wait?.let { T(it, 12.5.sp, Modifier.padding(top = 6.dp), p.sun, FontWeight.Bold) }
                    Row(Modifier.heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(e.name, 16.sp, Modifier.weight(1f), if (e.holiday) p.sun else p.ink, if (live) FontWeight.Bold else FontWeight.Medium)
                        e.ddayLabel(s.today)?.let { T(it, 13.sp, Modifier.padding(start = 8.dp), p.cal, FontWeight.Bold) }
                    }
                }
            }
            is DayRow.Free -> {
                Spacer(Modifier.width(38.dp)); Box(rail)
                Row(Modifier.weight(1f).heightIn(min = 48.dp).then(under).tap { s.create(d, r.from, minOf(60, r.to - r.from)) }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                    T("${duration(r.to - r.from)} 비어 있어요", 13.5.sp, Modifier.weight(1f), p.mut); Icon(Glyph.ADD, 16.dp, p.cal); T("일정", 13.5.sp, color = p.cal)
                }
            }
            is DayRow.DutyEnd -> {
                T(clock(r.at), 12.sp, Modifier.width(38.dp).padding(vertical = 3.dp), p.mut, lines = 1, tight = true); Box(rail)
                T("근무 끝", 12.sp, Modifier.weight(1f).then(under).padding(vertical = 3.dp), p.mut)
            }
            is DayRow.Now -> {
                Box(Modifier.width(38.dp).height(38.dp), Alignment.CenterStart) { T(clock(r.at), 12.5.sp, color = p.sun, weight = FontWeight.Bold, lines = 1, tight = true) }
                Box(rail, Alignment.Center) { Box(Modifier.size(20.dp).clip(CircleShape).background(p.bg), Alignment.Center) { Box(Modifier.size(14.dp).clip(CircleShape).background(p.sun)) } }
                Box(Modifier.weight(1f).height(38.dp).then(under), Alignment.CenterStart) { T(r.next?.let { "${duration(it - r.at)} 비어 있어요" } ?: "남은 일정이 없어요", 13.5.sp, color = p.mut) }
            }
        }
    }
}

/** 하루 시간표. 화면 전체를 쓴다 */
@Composable
fun Timeline(s: CalState) {
    val p = LocalPalette.current; val d = s.day; val scroll = rememberScrollState(); val density = LocalDensity.current
    LaunchedEffect(d) {
        val first = s.shown(d).firstOrNull { !it.allDay }?.start ?: 540
        val at = (if (d == s.today) s.minute else first) - 90
        scroll.scrollTo(with(density) { (at.coerceAtLeast(0) / 60f * 64).dp.roundToPx() })
    }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Glyph.LEFT, "달력으로") { s.timeline = false }
            Column(Modifier.weight(1f)) {
                T("${dateText(d)} ${nameOf(d)}요일", 18.sp, color = p.dateColor(d), weight = FontWeight.Bold, lines = 1)
                s.prefs.cycle?.on(d)?.let { T(shiftText(it), 12.5.sp, color = p.mut, lines = 1) }
            }
            IconTap(Glyph.LEFT, "앞 날", size = 18.dp, color = p.mut) { s.select(d.minusDays(1)) }
            IconTap(Glyph.RIGHT, "다음 날", size = 18.dp, color = p.mut) { s.select(d.plusDays(1)) }
            IconTap(Glyph.ADD, "일정 넣기", color = p.cal) { s.create(d) }
        }
        s.shown(d).filter { it.allDay }.forEach { e: Event ->
            Row(Modifier.fillMaxWidth().padding(start = 50.dp, end = 12.dp, bottom = 4.dp).clip(RoundedCornerShape(9.dp)).background(p.soft(e)).tap { s.edit(e) }.padding(horizontal = 10.dp, vertical = 8.dp)) {
                T(e.name, 14.sp, Modifier.weight(1f), p.of(e), FontWeight.Bold); T(if (e.holiday) "공휴일" else "종일", 13.sp, color = p.of(e))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
        HourGrid(s, listOf(d), scroll, 64.dp, 44.dp) { s.edit(it) }
    }
}
