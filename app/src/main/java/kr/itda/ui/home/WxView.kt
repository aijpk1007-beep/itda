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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import kr.itda.core.duration
import kr.itda.core.common
import kr.itda.core.label
import kr.itda.core.sunTimes
import kr.itda.data.Weather
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.nameOf
import kr.itda.ui.keepSide
import kr.itda.ui.settings.PlacePick
import kr.itda.ui.tap

val LocalWeather = staticCompositionLocalOf<Weather?> { null }

/** 지금의 날씨. 켜지 않았거나 받은 것이 없으면 null */
@Composable
internal fun weatherNow(s: CalState): WeatherNow? { val w = LocalWeather.current ?: return null; if (!w.on) return null
    return remember(s.now, s.book, w.spot, w.forecast, w.measured) { w.now(s.now, s.book, Holidays.isRed(s.today)) } }
@Composable
private fun WeatherNow.tint(): Color { val p = LocalPalette.current; return if (sky.say == null) p.ink else Color(sky.tint).let { if (p.dark) lerp(it, Color.White, .55f) else it } }

/** 보고 있는 동네의 풍경 그림 */
@Composable
internal fun sceneOf(w: Weather, wear: kr.itda.core.Wear? = null): kr.itda.core.Scene? { var it by remember { mutableStateOf<kr.itda.core.Scene?>(null) }; val mine = LocalSights.current?.nearby; LaunchedEffect(w.spot, w.exact, mine, w.nests?.all, wear, kr.itda.data.Scenery.turn) { it = w.scene(wear) }; return it }

/** Home의 날짜에 쓰는 날씨. 날짜 줄의 그림과 온도, 그 오른쪽에 스미는 풍경이 같은 시계로 움직인다 */
internal class HomeWx(val now: WeatherNow, val scene: kr.itda.core.Scene?, val clock: State<Float>?, /** 풍경의 명소. 함께 쓰는 그림이면 null */ val sight: kr.itda.core.Scene? = null, /** 풍경의 이름표 */ val word: kr.itda.core.SceneWord? = null, /** 지금 있는 내 자리 */ val nest: kr.itda.data.Nest? = null)
/** 풍경의 이름표. 따라가는 중이면 있는 곳에서, 읍면동을 골랐으면 그 동네에서 본다. 시군구만 골랐으면 `수영구 명소`다 */
private fun wordOf(w: Weather, x: kr.itda.core.Scene): kr.itda.core.SceneWord { val p = w.spot; val here = p?.here == true; val dong = w.place.takeIf { ' ' in it }.orEmpty()
    return if (here) x.label(w.exact, w.place) else x.label(p?.takeIf { dong.isNotEmpty() }?.let { it.lat to it.lon }, dong).copy(after = "") }
@Composable
internal fun homeWx(s: CalState): HomeWx? {
    val w = LocalWeather.current ?: return null; if (!w.on) return null
    LaunchedEffect(s.now, w.on, w.spot) { w.refresh() }
    // Home을 열거나 앱으로 돌아오면 있는 곳을 바로 다시 본다
    androidx.lifecycle.compose.LifecycleResumeEffect(w, s.tab) { if (s.tab == 0) w.look(); onPauseOrDispose { } }
    val n = weatherNow(s) ?: return null; val town = sceneOf(w, n.wear); val v = LocalSights.current; val hung = v?.scene(s.prefs.hung); val sc = hung ?: town; val nest = w.nest.takeIf { hung == null && w.spot?.here == true }; val sight = sc?.takeIf { x -> v != null && x.name.isNotEmpty() && v.all.any { it.key == x.key } }; return HomeWx(n, if (v == null) sc else v.home(sc, s.today), wxClock(s.sheet == null), sight, /* 걸어 둔 그림은 직접 고른 것이라 이름만 적는다 */ if (hung != null) sight?.let { kr.itda.core.SceneWord("", it.name, "") } else nest?.let { kr.itda.core.SceneWord("", it.name, "") } ?: (sight ?: sc?.takeIf { it.common })?.let { wordOf(w, it) }, nest)
}
/** 이름표를 누르면: 내 자리면 그 자리, 명소면 그 명소에서 풍경첩이 열린다 */
private fun album(s: CalState, x: HomeWx) { s.sheet = if (x.nest != null) Sheet.Album(nest = x.nest.id) else Sheet.Album(open = x.sight?.key) }
/** 태블릿의 날씨 카드에 단 이름표 */
@Composable
internal fun SceneTag(s: CalState, x: HomeWx, modifier: Modifier = Modifier) { if (LocalSights.current == null) return; val p = LocalPalette.current; val a = x.word?.before.orEmpty(); val b = x.word?.after.orEmpty()
    Box(modifier.heightIn(min = 46.dp).tap("풍경첩 열기") { album(s, x) }.semantics(mergeDescendants = true) {}, Alignment.Center) { Row(Modifier.heightIn(min = 30.dp).clip(RoundedCornerShape(15.dp)).background(p.bg.copy(alpha = .88f)).padding(start = 12.dp, end = 8.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        if (a.isNotEmpty()) kr.itda.ui.T(a.trim() + " ", 13.sp, color = p.mut, lines = 1); kr.itda.ui.T(x.word?.name ?: "풍경첩", 13.5.sp, Modifier.widthIn(max = 130.dp), weight = FontWeight.SemiBold, lines = 1, tight = true); if (b.isNotEmpty()) kr.itda.ui.T(b, 13.sp, color = p.mut, lines = 1); kr.itda.ui.Icon(kr.itda.ui.Glyph.RIGHT, 12.dp, p.ink) } } }
/** 휴대폰 Home의 하늘에 놓는 한 줄: 구와 동, 명소의 이름, 날씨 그림, 온도. 이름을 누르면 풍경첩, 온도를 누르면 날씨가 열린다. 좁으면 구와 동부터 줄인다 */
@Composable
internal fun SkyLine(s: CalState, x: HomeWx, modifier: Modifier = Modifier) = Row(modifier.height(40.dp), verticalAlignment = Alignment.Top) { val p = LocalPalette.current; val w = x.word; val night = x.scene != null && x.now.dark && !p.dark; val ink = if (night) Color.White else p.ink; val mut = if (night) Color(0xFFE6EAF6) else p.mut
    if (LocalSights.current != null && x.scene != null) Box(Modifier.weight(1f, false).fillMaxHeight().tap("풍경첩 열기") { album(s, x) }.semantics(mergeDescendants = true) {}.padding(start = 8.dp, end = 6.dp)) { Row(Modifier.height(28.dp), verticalAlignment = Alignment.CenterVertically) { val a = w?.before.orEmpty().trim().removeSuffix(" ·")
        if (a.isNotEmpty()) /* 앞글은 종이에 스민 자리라 밤에도 짙은 글자다 */ OnScene(a, 12.5.sp, Modifier.weight(1f, false), p.mut, FontWeight.Medium); OnScene(w?.name ?: "풍경첩", 13.5.sp, Modifier.padding(start = if (a.isEmpty()) 0.dp else 5.dp).widthIn(max = 170.dp), ink, FontWeight.Bold); val b = w?.after.orEmpty(); if (b.isNotEmpty()) OnScene(b, 12.5.sp, color = mut); Spacer(Modifier.width(2.dp)); kr.itda.ui.Icon(kr.itda.ui.Glyph.RIGHT, 11.dp, mut) } }
    Box(Modifier.fillMaxHeight().tap("날씨 자세히") { s.sheet = Sheet.Weather }.semantics(mergeDescendants = true) { contentDescription = "날씨 ${x.now.sky.label} ${WeatherNow.deg(x.now.temp)}" }.padding(end = 14.dp)) { Row(Modifier.height(28.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { WxPicture(x.now.picture, Modifier.size(28.dp), x.clock); OnScene(WeatherNow.deg(x.now.temp), 17.sp, Modifier.clearAndSetSemantics {}, ink, FontWeight.Bold) } } }

/** 풍경 위에 걸쳐도 읽히게 종이색을 두른 글자. 밤하늘 위의 흰 글자는 밤빛을 두른다 */
@Composable
internal fun OnScene(t: String, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, color: Color, weight: FontWeight = FontWeight.Normal) { val p = LocalPalette.current; val halo = if (color.red > .85f && !p.dark) Color(0xFF26315F) else p.bg; val r = with(androidx.compose.ui.platform.LocalDensity.current) { 5.dp.toPx() }
    @Composable fun one(m: Modifier, sh: androidx.compose.ui.graphics.Shadow?) = Text(t, m, color, size, fontWeight = weight, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = TextStyle(shadow = sh, fontFeatureSettings = "tnum"))
    Box(modifier) { one(Modifier.clearAndSetSemantics {}, androidx.compose.ui.graphics.Shadow(halo, Offset.Zero, r)); one(Modifier, androidx.compose.ui.graphics.Shadow(halo, Offset.Zero, r / 2)) } }

/** 종이에 스민 동네 풍경. 가로 3, 세로 1이고 크기는 늘 같다. [rise]만큼 하늘이 위로 더 번진다 */
@Composable
internal fun HomeScene(x: HomeWx, high: androidx.compose.ui.unit.Dp, modifier: Modifier, rise: androidx.compose.ui.unit.Dp = 0.dp) = androidx.compose.animation.Crossfade(x.scene, modifier.size(high * 3, high + rise), androidx.compose.animation.core.tween(900), label = "") { sc -> if (sc != null) {
    val d = androidx.compose.ui.platform.LocalDensity.current; val h = with(d) { high.roundToPx() }; val up = with(d) { rise.roundToPx() }; val b = rememberBaked(x.now, sc, h * 3, h, 1f, true, up); val dark = LocalPalette.current.dark
    Canvas(Modifier.size(high * 3, high + rise).graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)) { if (b != null) { drawImage(b.base, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), alpha = if (dark && x.now.dark.not()) .8f else 1f); alive(b, if (b.moves) x.clock?.value ?: 0f else 0f, true, x.now.sky == kr.itda.core.Sky.THUNDER) } } } }

/** 특보 한 줄: 이름, 구역, 시작할 때 */
@Composable
private fun AlertRow(a: kr.itda.core.Alert, now: java.time.LocalDateTime) { val p = LocalPalette.current; val c = alertTint(a, p.dark)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = .12f)).padding(16.dp, 11.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c)); T(a.title, 15.5.sp, color = c, weight = FontWeight.Bold, lines = 1); T(listOfNotNull(a.zone.ifEmpty { null }, a.since(now)).joinToString(" · "), 14.sp, Modifier.weight(1f), p.mut, lines = 2) } }
private fun alertTint(a: kr.itda.core.Alert, dark: Boolean) = Color(when { a.level >= 3 -> if (dark) 0xFFFF9A8A else 0xFFC0392B; a.level == 2 -> if (dark) 0xFFF2B56B else 0xFFA85E00; else -> if (dark) 0xFFB9C2D0 else 0xFF5B6571 })

/** Home의 특보 한 줄. 주의보와 경보만 보이고, 누르면 날씨 자세히 */
@Composable
internal fun WxAlert(s: CalState, modifier: Modifier = Modifier) { val w = LocalWeather.current ?: return; if (!w.on) return; val l = w.alerts.filter { it.level > 1 }; val a = l.firstOrNull() ?: return; val p = LocalPalette.current; val c = alertTint(a, p.dark)
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = .12f)).tap("날씨 자세히") { s.sheet = Sheet.Weather }.padding(14.dp, 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c)); T(l.joinToString(", ") { it.title }, 15.sp, Modifier.weight(1f, false), c, FontWeight.Bold, 2); T(listOfNotNull(a.zone.ifEmpty { null }, a.since(s.now)).joinToString(" · "), 13.sp, color = p.mut, lines = 1) } }

/** 날씨 자세히: 풍경, 오가는 길의 한 문장, 시간마다, 이번 주 */
@Composable
internal fun ColumnScope.WeatherDetail(s: CalState) {
    val p = LocalPalette.current; val w = LocalWeather.current; val n = weatherNow(s); var moving by remember { mutableStateOf(false) }
    if (moving && w != null) { PlacePick(w) { moving = false }; return }
    LaunchedEffect(w) { w?.look(true) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Title("날씨"); Spacer(Modifier.weight(1f)); if (w != null && n != null) Fresh(w, s.now) }
    if (w == null || n == null) { Help(if (w?.on == true && w.spot != null && w.trouble == null) "날씨를 받고 있어요." else w?.trouble ?: "아직 받은 날씨가 없어요."); return }
    val clock = wxClock(true)
    WxStrip(n, w.spot?.name.orEmpty(), sceneOf(w, n.wear).let { LocalSights.current?.home(it, s.today) ?: it }, clock) { w.trouble = null; moving = true }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(p.homeB.copy(alpha = if (p.dark) .5f else .62f)).padding(16.dp, 13.dp)) {
        n.sky.say?.let { T(it, 17.sp, color = n.tint(), weight = FontWeight.Bold) }
        Text(buildAnnotatedString { n.line.forEach { x -> if (x.strong) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(kr.itda.ui.keepWords(x.text)) } else append(kr.itda.ui.keepWords(x.text)) } }, color = p.ink, fontSize = 15.5.sp, lineHeight = 1.5.em, style = TextStyle(lineBreak = LineBreak.Paragraph))
    }
    w.alerts.forEach { a -> AlertRow(a, s.now) }
    @Composable fun Head(t: String) = T(t, 17.sp, Modifier.padding(top = 22.dp, bottom = 10.dp), weight = FontWeight.Bold)
    val hours = n.forecast.hours.filter { it.temp != null && Duration.between(s.now, it.at).toMinutes() > -60 }.take(24)
    if (hours.size > 1) { Head("시간마다"); Hours(s, n, hours) }
    val days = remember(n) { n.forecast.hours.groupBy { it.at.toLocalDate() }.filter { (d, l) -> d == n.today || d > n.today && l.size >= 4 }.keys.sorted().mapNotNull { d -> n.range(d)?.takeIf { it.low != null && it.high != null } } }.let { l -> l + w.farDays.filter { it.day > (l.lastOrNull()?.day ?: n.today) }.map { kr.itda.core.DayRange(it.day, it.low, it.high) } }
    if (days.isNotEmpty()) { Head(if (days.size > 7) "열흘" else "이번 주"); val low = days.minOf { it.low!! } - 1; val wide = (days.maxOf { it.high!! } + 1 - low).coerceAtLeast(1.0)
        days.forEach { r -> val h = n.plain(r.day) ?: w.farDays.firstOrNull { it.day == r.day }?.sky
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Row(Modifier.width(52.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { T(if (r.day == n.today) "오늘" else nameOf(r.day), 15.sp, lines = 1); if (r.day != n.today) T("${r.day.dayOfMonth}", 13.sp, color = p.mut, lines = 1) }; Box(Modifier.size(34.dp, 30.dp), Alignment.Center) { if (h != null) WxPicture(n.plain(h), Modifier.size(30.dp), clock) }
                T(if (h != null && h.chance >= 0) "${h.chance}%" else "", 13.sp, Modifier.width(44.dp), if (h?.chance == 0) p.mut else if (p.dark) Color(0xFF9CC4F2) else Color(0xFF3D6BA8), lines = 1)
                T(WeatherNow.deg(r.low), 15.sp, Modifier.width(38.dp), p.mut, lines = 1, align = androidx.compose.ui.text.style.TextAlign.End)
                Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(p.ln).drawBehind { val a = ((r.low!! - low) / wide).toFloat() * size.width; val b = ((r.high!! - low) / wide).toFloat() * size.width; drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF8FAFD8), Color(0xFFE6A866)), a, b), Offset(a, 0f), Size((b - a).coerceAtLeast(size.height), size.height), CornerRadius(size.height / 2)) })
                T(WeatherNow.deg(r.high), 15.sp, Modifier.width(38.dp), weight = FontWeight.Bold, lines = 1)
            } } }
    val m = n.fresh; val far = w.far
    Help(if (m != null && far != null) "온도는 가까운 관측소에서 잰 값이에요. ${if (far < 1) "1km 안" else "%.1fkm 떨어진 곳".format(far)}, ${clock(m.at.hour * 60 + m.at.minute)}. 기상청" else "예보로 보여 주는 온도예요. 기상청")
    w.trouble?.let { T(if (it.endsWith("보여요.")) it else "새로 받지 못했어요. $it", 13.sp, color = p.cal, weight = FontWeight.Medium) }
}

/** 언제 확인했는지와 새로고침 */
@Composable
private fun Fresh(w: Weather, now: java.time.LocalDateTime) { val p = LocalPalette.current; val ago = w.seen?.let { Duration.between(it, now).toMinutes().coerceAtLeast(0) }
    Row(Modifier.padding(bottom = 4.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).tap("새로고침") { w.look(true) }.padding(start = 10.dp, end = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        T(when { w.busy -> "확인하는 중"; ago == null -> "새로고침"; ago < 1 -> "방금 확인"; ago < 60 -> "${ago}분 전 확인"; else -> "${clock(w.seen!!.hour * 60 + w.seen!!.minute)} 확인" }, 13.5.sp, color = p.mut, lines = 1); kr.itda.ui.Icon(kr.itda.ui.Glyph.LOOP, 18.dp, p.cal) } }

private val STEP = 58.dp
/** 한낮, 낮, 해가 뜨고 질 때, 어스름, 밤의 하늘빛 */
private val DAY_SKY = listOf(0xFFBFE0FB, 0xFFCDE6F8, 0xFFFFCFA6, 0xFFDCC6EE, 0xFFBCC2EE).map { Color(it) }; private val NIGHT_SKY = listOf(0xFF2C5583, 0xFF335682, 0xFF7A5145, 0xFF4A3F74, 0xFF2C316A).map { Color(it) }
private val SKY_AT = listOf(195, 75, 0, -55, -165)
/** 해가 떠 있는 만큼(분, 밤은 음수)의 하늘빛 */
internal fun skyAt(up: Int, c: List<Color>): Color { if (up >= SKY_AT.first()) return c.first(); val i = SKY_AT.indexOfFirst { up > it }; if (i < 0) return c.last(); return lerp(c[i], c[i - 1], (up - SKY_AT[i]) / (SKY_AT[i - 1] - SKY_AT[i]).toFloat()) }
/** 해가 뜬 뒤나 지기 전까지의 분. 밤은 음수다 */
private fun WeatherNow.up(t: java.time.LocalDateTime): Int { val m = t.hour * 60 + t.minute; val (r, s) = sunTimes(t.toLocalDate(), lat, lon); return minOf(m - r, s - m) }
@Composable
private fun Hours(s: CalState, n: WeatherNow, l: List<kr.itda.core.Hourly>) {
    val p = LocalPalette.current; val low = l.minOf { it.temp!! }; val span = (l.maxOf { it.temp!! } - low).coerceAtLeast(1.0); fun y(v: Double) = (62 - (v - low) / span * 26).dp
    val from = l.first().at; fun x(at: java.time.LocalDateTime) = STEP * (Duration.between(from, at).toMinutes() / 60f + .5f)
    // 근무하는 시간. 아래의 가는 띠로 보인다
    val duty = remember(s.book, l) { val a = from.toLocalDate(); (0..2L).flatMap { k -> val d = a.plusDays(k); s.book.spans(d).filter { !it.off && it.record?.whole != true && it.shift.works }.map { Triple(it.shift.title, d.atStartOfDay().plusMinutes(it.start.toLong()), d.atStartOfDay().plusMinutes(it.end.toLong())) } }
        .fold(ArrayList<Triple<String, java.time.LocalDateTime, java.time.LocalDateTime>>()) { o, z -> if (o.isNotEmpty() && o.last().third == z.second && o.last().first == z.first) o[o.lastIndex] = o.last().copy(third = z.third) else o += z; o }.filter { it.third > from.minusMinutes(30) && it.second < l.last().at.plusMinutes(30) } }
    val all = STEP * l.size; val tall = if (duty.isEmpty()) 146.dp else 178.dp
    val sky = remember(l, p.dark) { val c = if (p.dark) NIGHT_SKY else DAY_SKY; val n0 = l.size * 4; Array(n0 + 1) { k -> val t = from.minusMinutes(30).plusMinutes(k * 15L); k / n0.toFloat() to skyAt(n.up(t), c) } }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).keepSide().horizontalScroll(rememberScrollState())) {
        Canvas(Modifier.size(all, tall)) { val low0 = 122.dp.toPx(); val o = Color(0xFFE09A45)
            // 시간을 따라 흐르는 하늘빛. 해님 쪽으로 내려갈수록 창의 바탕으로 옅어진다
            drawRect(Brush.horizontalGradient(*sky), size = Size(size.width, low0)); drawRect(Brush.verticalGradient(0f to p.bg.copy(alpha = 0f), .3f to p.bg.copy(alpha = .18f), .65f to p.bg.copy(alpha = .66f), 1f to p.bg, endY = low0), size = Size(size.width, low0 + 1f))
            // 별은 온도 숫자를 피해 칸 사이에 둔다
            l.forEachIndexed { i, h -> if (n.up(h.at) < -70) for (k in 0..1) { val r = (i * 7 + k * 5 + h.at.hour * 3) % 11; drawCircle(if (p.dark) Color(0xFFFFE9A8) else Color.White, (.9f + r % 4 * .22f).dp.toPx(), Offset((STEP * (i + k * .13f + r / 45f - .17f)).toPx(), (5 + (r * 5 + k * 9) % 19).dp.toPx())) } }
            val path = Path(); l.forEachIndexed { i, h -> val a = (STEP * (i + .5f)).toPx(); val b = y(h.temp!!).toPx(); if (i == 0) path.moveTo(a, b) else path.lineTo(a, b) }; drawPath(path, o, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
            val at = Offset((STEP * .5f).toPx(), y(l.first().temp!!).toPx()); drawCircle(p.bg, 8.dp.toPx(), at); drawCircle(o, 5.dp.toPx(), at)
            if (duty.isNotEmpty()) { val m = 152.dp.toPx(); val side = 14.dp.toPx(); drawLine(p.ln, Offset(side, m), Offset(size.width - side, m), 4.dp.toPx(), StrokeCap.Round)
                duty.forEach { (_, a, b) -> val x0 = x(a).toPx().coerceIn(side, size.width - side); val x1 = x(b).toPx().coerceIn(side, size.width - side); drawLine(p.home, Offset(x0, m), Offset(x1, m), 4.dp.toPx(), StrokeCap.Round)
                    if (x(b) < all - 14.dp) { drawCircle(p.home, 6.dp.toPx(), Offset(x1, m)); drawCircle(p.bg, 3.5.dp.toPx(), Offset(x1, m)) } } } }
        Row { l.forEachIndexed { i, h -> Box(Modifier.size(STEP, 146.dp).semantics(mergeDescendants = true) {}, Alignment.TopCenter) {
            T(WeatherNow.deg(h.temp), 14.sp, Modifier.offset(y = y(h.temp!!) - 29.dp), weight = FontWeight.Bold, lines = 1)
            // 시간마다의 그림은 여러 개라 움직이지 않는다
            WxPicture(n.plain(h), Modifier.padding(top = 76.dp).size(28.dp)); val wet = h.chance >= 50
            T("${h.chance}%", 12.sp, Modifier.padding(top = 105.dp), if (!wet) p.mut else if (p.dark) Color(0xFF9CC4F2) else Color(0xFF2768B5), if (wet) FontWeight.Bold else FontWeight.Normal, 1)
            if (i == 0 && h.at <= n.now) T("지금", 13.sp, Modifier.padding(top = 123.dp), weight = FontWeight.Bold, lines = 1) else T("${h.at.hour}시", 13.sp, Modifier.padding(top = 123.dp), p.mut, lines = 1) } } }
        // 띠 아래의 이름과 끝나는 시각. 겹칠 만큼 짧으면 이름을 뺀다
        var last = 0.dp
        duty.forEach { (name, a, b) -> val x0 = x(a).coerceAtLeast(14.dp); val x1 = x(b); val ends = x1 < all - 14.dp; val mid = x1.coerceAtLeast(52.dp)
            val left = if (a <= s.now && s.now < b) "${duration(Duration.between(s.now, b).toMinutes().toInt())} 남음" else null
            // 일하는 중이면 남은 시간을 1분마다 고쳐 적는다. 곧 끝나서 자리가 좁으면 퇴근 시각 뒤에 적는다
            val room = (if (ends) mid - 42.dp else all) - x0; if (left != null && room < 170.dp) T(left, 12.sp, Modifier.offset(mid + 42.dp, 159.dp), p.home, FontWeight.Medium, 1) else if (room > 56.dp && x0 >= last) T(if (left == null) name else "$name · $left", 12.sp, Modifier.offset(x0, 159.dp).widthIn(max = room), p.home, FontWeight.Medium, 1)
            if (ends) { Box(Modifier.offset(mid - 60.dp, 159.dp).width(120.dp), Alignment.Center) { T("${clock(b.hour * 60 + b.minute)} 퇴근", 12.sp, Modifier, p.home, FontWeight.Bold, 1) }; last = mid + 42.dp } }
    }
}
