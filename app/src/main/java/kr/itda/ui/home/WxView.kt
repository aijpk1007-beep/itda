package kr.itda.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.Duration
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Holidays
import kr.itda.core.WeatherNow
import kr.itda.core.clock
import kr.itda.data.Weather
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.nameOf
import kr.itda.ui.keepSide
import kr.itda.ui.tap

val LocalWeather = staticCompositionLocalOf<Weather?> { null }

/** 지금의 날씨. 켜지 않았거나 받은 것이 없으면 null */
@Composable
internal fun weatherNow(s: CalState): WeatherNow? { val w = LocalWeather.current ?: return null; if (!w.on) return null
    return remember(s.now, s.book, w.spot, w.forecast, w.measured) { w.now(s.now, s.book, Holidays.isRed(s.today)) } }
@Composable
private fun WeatherNow.tint(): Color { val p = LocalPalette.current; return if (sky.say == null) p.ink else Color(sky.tint).let { if (p.dark) lerp(it, Color.White, .55f) else it } }

/** Home의 날짜 옆 작은 그림과 온도. 누르면 자세히 */
@Composable
internal fun WxSpot(s: CalState) {
    val w = LocalWeather.current ?: return; if (!w.on) return
    LaunchedEffect(s.now, w.on, w.spot) { w.refresh() }
    val n = weatherNow(s) ?: return; val big = n.sky.say != null; val clock = wxClock(s.sheet == null)
    Column(Modifier.widthIn(min = if (big) 98.dp else 78.dp).tap("날씨 자세히") { s.sheet = Sheet.Weather }.semantics(mergeDescendants = true) { contentDescription = "날씨 ${n.sky.label} ${WeatherNow.deg(n.temp)}" }, horizontalAlignment = Alignment.CenterHorizontally) {
        WxPicture(n.picture, Modifier.size(if (big) 74.dp else 58.dp, if (big) 70.dp else 54.dp), clock)
        if (big) T(n.sky.say!!, 13.sp, Modifier.padding(top = 1.dp).clearAndSetSemantics {}, n.tint(), FontWeight.Bold, 1)
        T(WeatherNow.deg(n.temp), 15.sp, Modifier.clearAndSetSemantics {}, weight = FontWeight.Bold, lines = 1, height = 1.2.em)
    }
}

/** 날씨 자세히: 풍경, 오가는 길의 한 문장, 시간마다, 이번 주 */
@Composable
internal fun ColumnScope.WeatherDetail(s: CalState) {
    val p = LocalPalette.current; val w = LocalWeather.current; val n = weatherNow(s); Title("날씨"); if (w == null || n == null) { Help("아직 받은 날씨가 없어요."); return }
    val clock = wxClock(true)
    WxStrip(n, w.spot?.name.orEmpty(), clock)
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(p.homeB.copy(alpha = if (p.dark) .5f else .62f)).padding(16.dp, 13.dp)) {
        n.sky.say?.let { T(it, 17.sp, color = n.tint(), weight = FontWeight.Bold) }
        Text(buildAnnotatedString { n.line.forEach { x -> if (x.strong) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(kr.itda.ui.keepWords(x.text)) } else append(kr.itda.ui.keepWords(x.text)) } }, color = p.ink, fontSize = 15.5.sp, lineHeight = 1.5.em, style = TextStyle(lineBreak = LineBreak.Paragraph))
    }
    @Composable fun Head(t: String) = T(t, 17.sp, Modifier.padding(top = 22.dp, bottom = 10.dp), weight = FontWeight.Bold)
    val hours = n.forecast.hours.filter { it.temp != null && Duration.between(s.now, it.at).toMinutes() > -60 }.take(24)
    if (hours.size > 1) { Head("시간마다"); Hours(s, n, hours) }
    val days = remember(n) { n.forecast.hours.groupBy { it.at.toLocalDate() }.filter { (d, l) -> d == n.today || d > n.today && l.size >= 4 }.keys.sorted().mapNotNull { d -> n.range(d)?.takeIf { it.low != null && it.high != null } } }
    if (days.isNotEmpty()) { Head("이번 주"); val low = days.minOf { it.low!! } - 1; val wide = (days.maxOf { it.high!! } + 1 - low).coerceAtLeast(1.0)
        days.forEach { r -> val h = n.plain(r.day)
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T(if (r.day == n.today) "오늘" else nameOf(r.day), 15.sp, Modifier.width(52.dp), lines = 1); Box(Modifier.size(34.dp, 30.dp), Alignment.Center) { if (h != null) WxPicture(n.plain(h), Modifier.size(30.dp), clock) }
                T(if (h != null && h.chance > 0) "${h.chance}%" else "", 13.sp, Modifier.width(44.dp), if (p.dark) Color(0xFF9CC4F2) else Color(0xFF3D6BA8), lines = 1)
                T(WeatherNow.deg(r.low), 15.sp, Modifier.width(38.dp), p.mut, lines = 1, align = androidx.compose.ui.text.style.TextAlign.End)
                Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(p.ln).drawBehind { val a = ((r.low!! - low) / wide).toFloat() * size.width; val b = ((r.high!! - low) / wide).toFloat() * size.width; drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF8FAFD8), Color(0xFFE6A866)), a, b), Offset(a, 0f), Size((b - a).coerceAtLeast(size.height), size.height), CornerRadius(size.height / 2)) })
                T(WeatherNow.deg(r.high), 15.sp, Modifier.width(38.dp), weight = FontWeight.Bold, lines = 1)
            } } }
    val m = n.fresh; val far = w.far
    Help(if (m != null && far != null) "온도는 가까운 관측소에서 잰 값이에요. ${if (far < 1) "1km 안" else "%.1fkm 떨어진 곳".format(far)}, ${clock(m.at.hour * 60 + m.at.minute)}. 기상청" else "예보로 보여 주는 온도예요. 기상청")
    w.trouble?.let { T("새로 받지 못했어요. $it", 13.sp, color = p.cal, weight = FontWeight.Medium) }
}

private val STEP = 58.dp
@Composable
private fun Hours(s: CalState, n: WeatherNow, l: List<kr.itda.core.Hourly>) {
    val p = LocalPalette.current; val low = l.minOf { it.temp!! }; val span = (l.maxOf { it.temp!! } - low).coerceAtLeast(1.0); fun y(v: Double) = (62 - (v - low) / span * 26).dp
    val from = l.first().at; fun x(at: java.time.LocalDateTime) = STEP * (Duration.between(from, at).toMinutes() / 60f + .5f)
    // 근무하는 시간의 바탕
    val duty = remember(s.book, l) { val a = from.toLocalDate(); (0..2L).flatMap { k -> val d = a.plusDays(k); s.book.spans(d).filter { !it.off && it.record?.whole != true && it.shift.works }.map { Triple(it.shift.title, d.atStartOfDay().plusMinutes(it.start.toLong()), d.atStartOfDay().plusMinutes(it.end.toLong())) } }
        .fold(ArrayList<Triple<String, java.time.LocalDateTime, java.time.LocalDateTime>>()) { o, z -> if (o.isNotEmpty() && o.last().third == z.second && o.last().first == z.first) o[o.lastIndex] = o.last().copy(third = z.third) else o += z; o }.filter { it.third > from.minusMinutes(30) && it.second < l.last().at.plusMinutes(30) } }
    Box(Modifier.fillMaxWidth().keepSide().horizontalScroll(rememberScrollState())) {
        val all = STEP * l.size
        duty.forEach { (name, a, b) -> val x0 = x(a).coerceAtLeast(0.dp); val x1 = x(b).coerceAtMost(all)
            Box(Modifier.offset(x = x0).size((x1 - x0).coerceAtLeast(2.dp), 160.dp).clip(RoundedCornerShape(14.dp)).background(p.homeB.copy(alpha = if (p.dark) .5f else .62f)), Alignment.BottomStart) { if (x1 - x0 > 60.dp) T(name, 11.5.sp, Modifier.padding(start = 12.dp, bottom = 4.dp), p.home, lines = 1) } }
        Canvas(Modifier.size(all, 160.dp)) { val o = Color(0xFFE09A45); val path = Path(); l.forEachIndexed { i, h -> val a = (STEP * (i + .5f)).toPx(); val b = y(h.temp!!).toPx(); if (i == 0) path.moveTo(a, b) else path.lineTo(a, b); drawCircle(o, 3.5.dp.toPx(), Offset(a, b)) }; drawPath(path, o, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round)) }
        Row { l.forEach { h -> Box(Modifier.size(STEP, 160.dp).semantics(mergeDescendants = true) {}, Alignment.TopCenter) {
            T(WeatherNow.deg(h.temp), 14.sp, Modifier.offset(y = y(h.temp!!) - 27.dp), weight = FontWeight.Bold, lines = 1)
            // 시간마다의 그림은 여러 개라 움직이지 않는다
            WxPicture(n.plain(h), Modifier.padding(top = 74.dp).size(28.dp)); val wet = h.chance >= 50
            T("${h.chance}%", 12.sp, Modifier.padding(top = 102.dp), if (!wet) p.mut else if (p.dark) Color(0xFF9CC4F2) else Color(0xFF2768B5), if (wet) FontWeight.Bold else FontWeight.Normal, 1)
            T("${h.at.hour}시", 13.sp, Modifier.padding(top = 119.dp), p.mut, lines = 1) } } }
    }
}
