package kr.itda.ui.home

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.EventColor
import kr.itda.core.PastItem
import kr.itda.core.Scene
import kr.itda.core.Soon
import kr.itda.core.SoonItem
import kr.itda.core.SoonKind
import kr.itda.core.clock
import kr.itda.core.heavens
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.hold
import kr.itda.ui.ieum.LocalIeum
import kr.itda.ui.ieum.openTrip
import kr.itda.ui.reducedMotion
import kr.itda.ui.showEvent
import kr.itda.ui.tap

/** 지난 알림에서 지운 것. 이 기기에만 둔다 */
internal class PastStore(c: Context, today: LocalDate) { private val kept = c.getSharedPreferences("soon", Context.MODE_PRIVATE)
    /** 이때(1970년부터 센 분)보다 먼저 끝난 것은 보이지 않는다. 처음에는 이 기능을 받은 날의 0시다 */
    var since by mutableStateOf(kept.getLong("since", -1).let { if (it < 0) (today.toEpochDay() * 1440).also { d -> kept.edit().putLong("since", d).apply() } else it }); private set
    var gone by mutableStateOf(kept.getString("gone", "").orEmpty().lines().filter { it.isNotEmpty() }.toSet()); private set
    /** 고치고, 되돌리는 일을 준다 */
    fun set(since: Long = this.since, gone: Set<String> = this.gone): () -> Unit { val a = this.since; val b = this.gone; this.since = since; this.gone = gone.toList().takeLast(300).toSet(); kept.edit().putLong("since", since).putString("gone", this.gone.joinToString("\n")).apply(); return { set(a, b) } } }

private val WORD by lazy { PathParser().parsePathString("M5.2 4.4Q12.5 2.6 18.2 3.6Q20 6.4 18.9 10M2 14.8Q12 20.2 22 14.8M18.8 21.6Q11.5 21 6.2 21.8Q5.2 24.4 6.4 27Q12.5 28.2 19 26.8").toPath() }
private val HIGH = 66.dp
private fun Long.solid() = Color(0xFF000000 or this)
private fun dotOf(k: SoonKind, c: EventColor?) = c?.mid?.solid() ?: k.dot.solid()
/** 카드 하나의 색: 바탕, 글자, 점 */
private class Hues(val back: Color, val ink: Color, val dot: Color, val night: Boolean)
@Composable
private fun hues(x: SoonItem): Hues { val p = LocalPalette.current; val c = x.kind.tint.solid(); return if (x.night) Hues(Color(0xFF15224A), Color(0xFFB9CCFF), dotOf(x.kind, x.color), true) else if (p.dark) Hues(lerp(p.sf, c, .24f), lerp(c, Color.White, .58f), dotOf(x.kind, x.color), false) else Hues(lerp(c, Color.White, .87f), lerp(c, Color.Black, .14f), dotOf(x.kind, x.color), false) }

/** Home의 `곧`: 가까운 일을 한 장에서 넘겨 본다. 카드는 그대로이고 안의 내용만 바뀐다 */
@Composable
internal fun SoonCard(s: CalState, review: Int, town: Scene?, modifier: Modifier = Modifier, study: () -> Unit) { val c = LocalContext.current; val p = LocalPalette.current; val v = LocalSights.current; val i = LocalIeum.current; val store = remember { PastStore(c, s.today) }; var past by remember { mutableStateOf(false) }; val calm = reducedMotion(); var spot by remember { mutableStateOf(Rect.Zero) }
    val trips = v?.trips.orEmpty(); val all = remember(s.events, s.book, s.todos, review, trips, s.now, s.prefs.tints) { Soon.next(s.events, s.book, s.todos, review, trips, s.today, s.minute, s.prefs.tints, shifts = false) }
    fun go(k: SoonKind, ref: String, day: LocalDate) { when { k == SoonKind.PLAN -> s.showEvent(ref); k == SoonKind.DUTY -> s.sheet = Sheet.Work(day); k == SoonKind.TRIP -> v?.trips?.firstOrNull { it.id == ref }?.let { s.tab = 4; i?.openTrip(it) }; ref == Soon.REVIEW -> study(); ref.isEmpty() -> s.card(day); else -> s.open(ref) } }
    val pulse = remember { Animatable(0f) }
    Box(modifier.fillMaxWidth().onGloballyPositioned { val a = it.positionOnScreen(); spot = Rect(a, Size(it.size.width.toFloat(), it.size.height.toFloat())) }) {
        if (all.isEmpty()) Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(16.dp)).background(p.s2).padding(start = 13.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Mark(p.ink, SoonKind.PLAN.dot.solid(), Modifier.size(19.dp, 24.dp)) { 1f }; T("곧 있을 일이 없어요", 15.sp, Modifier.weight(1f), p.mut, lines = 1); Past(pulse, p.ink) { past = true } }
        else Flow(s, all, town, pulse, calm, { past = true }) { go(it.kind, it.ref, it.day) }
        if (past) PastPop(s, store, spot, { past = false }) { past = false; go(it.kind, it.ref, it.day) } } }

/** 웃는 `곧`. 점은 따로 커지고 작아진다 */
@Composable
private fun Mark(ink: Color, dot: Color, modifier: Modifier, big: () -> Float) = Canvas(modifier.semantics { contentDescription = "곧" }) { scale(size.width / 24, size.height / 30, Offset.Zero) { drawPath(WORD, ink, style = Stroke(3.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)); val b = big(); if (b > 0) drawCircle(dot, 3f * b, Offset(11.4f, 11.6f)) } }
@Composable
private fun Past(pulse: Animatable<Float, *>, ink: Color, back: Color = Color.Transparent, modifier: Modifier = Modifier, open: () -> Unit) = Box(modifier.size(46.dp).tap("지난 알림", onClick = open).semantics(mergeDescendants = true) { contentDescription = "지난 알림" }, Alignment.Center) { Box(Modifier.size(30.dp).graphicsLayer { val k = 1 + .22f * pulse.value; scaleX = k; scaleY = k }.drawBehind { drawCircle(lerp(back, Color(0xFFF6CFC7), pulse.value)) }, Alignment.Center) { Icon(Glyph.CLOCK, 18.dp, ink) } }

@Composable
private fun Flow(s: CalState, all: List<SoonItem>, town: Scene?, pulse: Animatable<Float, *>, calm: Boolean, past: () -> Unit, open: (SoonItem) -> Unit) { val p = LocalPalette.current; val dp = LocalDensity.current; var l by remember { mutableStateOf(all) }; val pager = rememberPagerState { l.size }; val scope = rememberCoroutineScope()
    val held by pager.interactionSource.collectIsDraggedAsState(); var touched by remember { mutableStateOf(false) }; if (held) touched = true; val drop = remember { Animatable(1f) }
    // 첫 일이 끝나면 다음 일로 넘어가고, 동그라미가 자리를 다시 나누고, 지난 알림 단추가 한 번 부푼다
    LaunchedEffect(all) { val first = l.firstOrNull()?.key; val ended = first != null && all.none { it.key == first } && l.size > 1 && all.any { it.key == l[1].key } && pager.currentPage == 0
        if (ended && !calm) { pager.animateScrollToPage(1, animationSpec = tween(620)); l = all; scope.launch { pulse.animateTo(1f, tween(240)); pulse.animateTo(0f, tween(460)) } } else l = all }
    // 처음 열 때 점이 실로 떨어지고, 한 바퀴를 보여 준 뒤 가장 가까운 일에서 멎는다
    LaunchedEffect(Unit) { if (s.greeted || calm) return@LaunchedEffect; s.greeted = true; launch { drop.snapTo(0f); drop.animateTo(1f, tween(1250, easing = LinearEasing)) }; delay(900); var n = 1; while (n < l.size) { delay(2200); if (touched) return@LaunchedEffect; if (n < l.size) pager.animateScrollToPage(n, animationSpec = tween(650)); n++ }; delay(2200); if (!touched) pager.animateScrollToPage(0, animationSpec = tween(900)) }
    LaunchedEffect(s.tab) { if (s.tab != 0 && pager.currentPage != 0) { touched = true; pager.scrollToPage(0) } }
    val k = l.map { hues(it) }; fun at() = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (l.size - 1).toFloat().coerceAtLeast(0f))
    fun <X> mix(pick: (Hues) -> X, f: (X, X, Float) -> X): X { val t = at(); val a = t.toInt().coerceIn(0, k.lastIndex); return f(pick(k[a]), pick(k[(a + 1).coerceAtMost(k.lastIndex)]), t - a) }
    fun tone(pick: (Hues) -> Color): Color = mix(pick) { a, b, f -> lerp(a, b, f) }
    fun back() = tone { it.back }
    fun dot() = tone { it.dot }
    val near = l.firstOrNull()?.takeIf { it.near }?.key; val ring = remember { Animatable(1f) }; LaunchedEffect(near) { if (near != null && !calm) repeat(3) { ring.snapTo(0f); ring.animateTo(1f, tween(1500)) } }
    BoxWithConstraints(Modifier.fillMaxWidth().height(HIGH).clip(RoundedCornerShape(20.dp)).drawBehind { drawRect(back()) }) { val w = maxWidth
        l.forEachIndexed { n, x -> key(x.key) { sceneFor(x, town)?.let { Art(it, x.night, w, k[n].back, Modifier.graphicsLayer { alpha = (1 - abs(at() - n)).coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.Offscreen }) }
            val h = k[n]; Row(Modifier.padding(start = 51.dp, end = 50.dp, top = 6.dp).fillMaxWidth().height(45.dp).graphicsLayer { val d = at() - n; alpha = (1 - abs(d) * 2.2f).coerceIn(0f, 1f); translationX = -d * 46.dp.toPx() }.clearAndSetSemantics { }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val red = Color(if (p.dark || h.night) 0xFFF0A090 else 0xFFB23F2E)
                Column(Modifier.weight(1f)) { T(x.name, 16.5.sp, color = if (h.night) Color.White else p.ink, weight = FontWeight.Bold, lines = 1); Row(Modifier, Arrangement.spacedBy(5.dp)) { T(x.word, 13.5.sp, color = if (x.near) red else h.ink, weight = FontWeight.SemiBold, lines = 1); if (x.side.isNotEmpty()) T("· ${x.side}", 13.5.sp, Modifier.weight(1f, false), if (h.night) Color(0xFFDFE6F7) else p.mut, lines = 1) } }
                if (x.clock.isNotEmpty()) T(x.clock, 22.sp, color = h.ink, lines = 1, tight = true) } } }
        // `곧`과 가는 실
        val u = dp.density; Canvas(Modifier.padding(start = 15.dp, top = 13.dp).size(24.dp, 30.dp).semantics { contentDescription = "곧" }) { val ink = tone { if (it.night) Color.White else p.ink }; scale(size.width / 24, size.height / 30, Offset.Zero) { drawPath(WORD, ink, style = Stroke(3.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)); val f = drop.value; val b = if (f < .6f) 0f else if (f < .85f) (f - .6f) / .25f * 1.25f else 1.25f - .25f * (f - .85f) / .15f; drawCircle(dot(), 3f * b, Offset(11.4f, 11.6f)) } }
        val spots = l.mapIndexed { n, x -> key(x.key) { animateFloatAsState(if (l.size < 2) 0f else n / (l.size - 1f), tween(650, easing = kr.itda.ui.Ease), label = "동그라미") } }
        Canvas(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(HIGH)) { val t = at(); val wide = size.width; val push = drop.value.let { f -> if (f in 0.42f..0.6f) (1 - abs(f - .5f) / .1f).coerceIn(0f, 1f) * 2 * u else 0f }; val y = size.height - 9 * u + push; val line = tone { it.ink }; val ground = back()
            val a = t.toInt().coerceIn(0, spots.lastIndex); val x = (spots[a].value + (spots[(a + 1).coerceAtMost(spots.lastIndex)].value - spots[a].value) * (t - a)) * wide
            drawLine(line.copy(alpha = .24f), Offset(0f, y), Offset(wide, y), 2 * u, StrokeCap.Round); if (x > 0) drawLine(line, Offset(0f, y), Offset(x, y), 2 * u, StrokeCap.Round)
            spots.forEachIndexed { n, q -> drawCircle(lerp(ground, k[n].dot, if (n <= t) 1f else .72f), 3 * u, Offset(q.value * wide, y)) }
            // 떨어지는 점: 글자의 점 자리에서 실까지 내려와 한 번 튄다
            val f = (drop.value * 1.25f).coerceAtMost(1f); val (dx, dy) = when { f < .25f -> 10.4f to -31.4f; f < .55f -> ((f - .25f) / .3f).let { q -> (10.4f - 8.4f * q) to -31.4f * (1 - q * q) }; f < .72f -> ((f - .55f) / .17f).let { q -> (2 - 1.2f * q) to -7 * (1 - (1 - q) * (1 - q)) }; f < .88f -> ((f - .72f) / .16f).let { q -> .8f * (1 - q) to -7 * (1 - q * q) }; else -> 0f to 0f }
            val at = Offset(x + dx * u, y + dy * u); val c = dot(); if (ring.value < 1 && t < .5f) drawCircle(c.copy(alpha = .5f * (1 - ring.value)), 5 * u * (1 + 2 * ring.value), at); if (dy == 0f) drawCircle(ground, 7 * u, at); drawCircle(c, (if (f < .25f) 3f else 5f) * u, at) }
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { l.getOrNull(it)?.key ?: it }) { n -> val x = l.getOrNull(n) ?: return@HorizontalPager; Box(Modifier.fillMaxSize().tap("열기") { touched = true; open(x) }.semantics { contentDescription = listOf(x.name, x.word, x.side, x.clock).filter { it.isNotEmpty() }.joinToString(" "); stateDescription = "${l.size}개 가운데 ${n + 1}번째" }) }
        Past(pulse, if (p.dark) Color.White else Color(0xFF47515F), if (p.dark) Color(0x33FFFFFF) else Color(0xD9FFFEF9), Modifier.align(Alignment.TopEnd).offset(x = (-3).dp, y = 5.dp)) { touched = true; past() } } }

/** 여행은 표지 명소, 밤 근무는 보고 있는 동네의 밤 풍경이 오른쪽에 스민다 */
@Composable
private fun sceneFor(x: SoonItem, town: Scene?): Scene? { val v = LocalSights.current ?: return null; return if (x.night) town else if (x.kind == SoonKind.TRIP) v.trips.firstOrNull { it.id == x.ref }?.let { coverSight(v, it) }?.let(v::front) else null }
@Composable
private fun Art(x: Scene, night: Boolean, wide: androidx.compose.ui.unit.Dp, back: Color, modifier: Modifier) { val c = LocalContext.current; val d = LocalDensity.current; val w = with(d) { wide.roundToPx() }; val turn = kr.itda.data.Scenery.turn
    val b by produceState<Baked?>(null, x, night, w, turn) { value = withContext(Dispatchers.Default) { val lat = x.lat ?: 35.18; val lon = x.lon ?: 129.08; val at = LocalDate.now().atTime(if (night) 21 else 12, 0); bake(c, x, heavens(at, lat, lon), Veil.CLEAR, w, w / 3, 1f, false, hour = at.hour) } }
    val k = b ?: return; Canvas(modifier.fillMaxSize()) { val h = size.width / 3; drawImage(k.base, dstOffset = IntOffset(0, (-(h - size.height) * .6f).roundToInt()), dstSize = IntSize(size.width.toInt(), h.toInt())); drawRect(Brush.verticalGradient(0f to Color.Transparent, .75f to back, startY = size.height - 30.dp.toPx(), endY = size.height))
        val from = maxOf(size.width * .5f, 178.dp.toPx()); drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), from, maxOf(size.width * .84f, 236.dp.toPx())), blendMode = BlendMode.DstIn) } }

/** 지난 알림: 단추에서 자라나는 창. 날마다 묶고, 하나씩 또는 모두 지우고, 되돌린다 */
@Composable
private fun PastPop(s: CalState, store: PastStore, spot: Rect, shut: () -> Unit, open: (PastItem) -> Unit) { val p = LocalPalette.current; val d = LocalDensity.current; val v = LocalSights.current; val l = remember(s.events, s.book, s.todos, v?.trips, s.now, store.since, store.gone) { Soon.past(s.events, s.book, s.todos, v?.trips.orEmpty(), s.today, s.minute, store.since, store.gone, s.prefs.tints) }
    var undo by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }; val grow = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); var root by remember { mutableStateOf(Offset.Zero) }; val calm = reducedMotion(); LaunchedEffect(Unit) { if (calm) grow.snapTo(1f) else grow.animateTo(1f, spring(.78f, 420f)) }
    fun close() { scope.launch { if (!calm) grow.animateTo(0f, tween(170)); shut() } }
    Popup(remember { object : PopupPositionProvider { override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero } }, ::close, PopupProperties(focusable = true, clippingEnabled = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionOnScreen() }.drawBehind { drawRect(Color(0xFF1F2A44).copy(alpha = .2f * grow.value.coerceIn(0f, 1f))) }.tap("닫기", onClick = ::close)) { val wide = with(d) { maxWidth.toPx() }; val w = with(d) { minOf(maxOf(340.dp.toPx(), spot.width), wide - 32.dp.toPx()) }; val right = (spot.right - root.x).coerceAtMost(wide - 16 * d.density); val x = maxOf(16 * d.density, right - w); val y = spot.bottom - root.y + 8 * d.density; val most = with(d) { (constraints.maxHeight - y).toDp() } - 24.dp
            Column(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.width(with(d) { w.toDp() }).heightIn(max = most.coerceIn(220.dp, 520.dp)).graphicsLayer { val k = grow.value; alpha = (k * 1.6f).coerceIn(0f, 1f); scaleX = .3f + .7f * k; scaleY = scaleX; transformOrigin = TransformOrigin(1 - 26 * density / size.width.coerceAtLeast(1f), 0f) }.shadow(18.dp, RoundedCornerShape(24.dp)).background(if (p.dark) p.sf else p.bg, RoundedCornerShape(24.dp)).then(if (p.dark) Modifier.border(1.dp, p.ln, RoundedCornerShape(24.dp)) else Modifier).hold().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { T("지난 알림", 19.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); if (l.isNotEmpty()) Box(Modifier.heightIn(min = 44.dp).tap { undo = "모두 지웠어요" to store.set(since = s.today.toEpochDay() * 1440 + s.minute + 1) }.padding(horizontal = 10.dp), Alignment.Center) { T("모두 지우기", 14.sp, color = p.home, weight = FontWeight.SemiBold, lines = 1) }; IconTap(Glyph.CLOSE, "지난 알림 닫기", size = 16.dp, box = 44.dp, color = p.mut, onClick = ::close) }
                Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) { if (l.isEmpty()) T("지난 알림이 없어요", 15.sp, Modifier.padding(horizontal = 12.dp, vertical = 22.dp), p.mut)
                    l.groupBy { it.day }.forEach { (day, rows) -> T(Soon.dayName(day, s.today), 13.sp, Modifier.padding(start = 12.dp, top = 8.dp), p.mut, FontWeight.Medium, 1)
                        rows.forEach { y -> key(y.key) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).heightIn(min = 46.dp).tap("열기") { open(y) }.semantics(mergeDescendants = true) {}.padding(start = 12.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(dotOf(y.kind, y.color))); T(y.name, 15.5.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); if (y.minute >= 0) T(clock(y.minute % 1440), 13.5.sp, color = p.mut, lines = 1) }
                            IconTap(Glyph.CLOSE, "${y.name} 지우기", size = 14.dp, box = 44.dp, color = p.mut) { undo = "지웠어요" to store.set(gone = store.gone + y.key) } } } } } }
                undo?.let { (t, back) -> Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) { T(t, 14.sp, Modifier.weight(1f), p.mut, lines = 1); Box(Modifier.heightIn(min = 44.dp).tap { back(); undo = null }.padding(horizontal = 10.dp), Alignment.Center) { T("되돌리기", 14.sp, color = p.home, weight = FontWeight.Bold, lines = 1) } } } } } } }
