package kr.itda.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch
import kr.itda.core.DAY_MINUTES
import kr.itda.core.RecordKind
import kr.itda.core.WorkFace
import kr.itda.core.WorkState
import kr.itda.core.clock
import kr.itda.core.duration
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Palette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.workShort
import kr.itda.ui.hold
import kr.itda.ui.reducedMotion
import kr.itda.ui.tap

/** 하루가 저무는 빛깔: 처음, 반, 4분의 3, 8분의 7 */
private val DUSK = listOf(Color(0xFF3F64A8), Color(0xFF8A66B8), Color(0xFFDD8450), Color(0xFFD64F4A))
private val DUSK_NIGHT = listOf(Color(0xFF8CAAE6), Color(0xFFB79AE0), Color(0xFFEBA077), Color(0xFFEE807A))
private fun Palette.dusk(f: WorkFace) = if (f.state == WorkState.DONE) mut else (if (dark) DUSK_NIGHT else DUSK)[f.tone]
/** 근무 칸의 폭. 글자를 크게 쓰면 함께 넓어진다 */
private val WIDE = 153.sp
private val SIDE = 16.5.dp; private val LOW = 4.dp

/** 날짜 아래의 근무 칸. 오늘이면 남은 시간과 밑의 선, 점이 지금을 알리고, 누르면 그 자리에서 펼쳐진다. 다른 날은 그날의 근무이고 누르면 근무를 적는 창이다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkPill(s: CalState, d: LocalDate, modifier: Modifier, /** 두 줄이 되었는가 */ tall: (Boolean) -> Unit) {
    val p = LocalPalette.current; val w = s.work(d) ?: return; val f = if (d == s.today) s.book.face(d, s.minute).takeIf { it.name.isNotEmpty() } else null
    val (name, time) = f?.let { it.title to it.word } ?: workShort(w).let { if (it.first.isEmpty()) "근무 적기" to it.second else it }
    var open by remember(d) { mutableStateOf(false) }; var spot by remember { mutableStateOf(Rect.Zero) }; val line = f?.timed == true; val dens = LocalDensity.current; val high = with(dens) { 42.dp.toPx() }
    val clock = wxClock(f != null && (f.state == WorkState.ON || f.state == WorkState.SOON) && s.tab == 0 && !open && s.sheet == null)
    Row(modifier.offset(x = (-3).dp).width(with(dens) { WIDE.toDp() }).heightIn(min = 33.dp).onSizeChanged { tall(it.height > high) }.onGloballyPositioned { spot = Rect(it.positionOnScreen(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }.graphicsLayer { alpha = if (open) 0f else 1f }
        .clip(RoundedCornerShape(17.dp)).background(p.s2.copy(alpha = .84f)).then(if (line) Modifier.gauge(f!!, p, clock) else Modifier).tap(if (f == null) "근무 적기" else "근무 펼치기") { if (f == null) s.sheet = Sheet.Work(d) else open = true }.semantics(mergeDescendants = true) {}.padding(start = 9.dp, end = 7.dp, top = if (line) 4.5.dp else 6.5.dp, bottom = if (line) 8.5.dp else 6.5.dp), Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        // 이름이 길어 남은 시간이 들어갈 자리가 없으면 아랫줄로 내린다
        if (time.isEmpty()) T(name, 13.sp, Modifier.weight(1f, false), weight = FontWeight.SemiBold, lines = 2, height = 1.28.em)
        else FlowRow(Modifier.weight(1f, false), Arrangement.spacedBy(4.5.dp)) { T(name, 13.sp, Modifier.alignByBaseline(), weight = FontWeight.SemiBold, lines = 1, height = 1.28.em); T(time, 13.sp, Modifier.alignByBaseline(), color = p.mut, lines = 1, height = 1.28.em) }
        Icon(Glyph.RIGHT, 10.5.dp, p.mut) }
    if (open && f != null) WorkOpen(s, f, spot) { open = false }
}

/** 밑의 선과 점. 왼쪽 끝이 출근, 오른쪽 끝이 퇴근이다. 선의 끝은 늘 지금이고, 점은 출근에서 지금까지 달려와 쉬고 다시 달린다 */
@Composable
private fun Modifier.gauge(f: WorkFace, p: Palette, clock: androidx.compose.runtime.State<Float>?): Modifier { val c by animateColorAsState(p.dusk(f), tween(700), label = "dusk"); val at by animateFloatAsState(f.fill, tween(500), label = "gauge"); val live = f.state == WorkState.ON || f.state == WorkState.SOON
    return drawBehind { val x0 = SIDE.toPx(); val x1 = size.width - x0; val y = size.height - LOW.toPx(); val now = x0 + (x1 - x0) * at; val w = 2.dp.toPx()
        drawLine(c.copy(alpha = .2f), Offset(x0, y), Offset(x1, y), w, StrokeCap.Round); if (at > 0) drawLine(c.copy(alpha = if (live) .55f else .45f), Offset(x0, y), Offset(now, y), w, StrokeCap.Round)
        if (live) runner(x0, now, y, c, clock?.value) } }
private fun DrawScope.runner(from: Float, to: Float, y: Float, c: Color, t: Float?) { val r = 2.8.dp.toPx(); if (t == null) { drawCircle(c, r, Offset(to, y)); return }
    val far = (to - from) / density; val run = if (far > 1) .9f + far * .011f else 0f; val k = t % (run + 4.2f)
    val x = if (k >= run) to else ((k - .2f) / (run - .2f)).coerceIn(0f, 1f).let { from + (to - from) * (it * it * (3 - 2 * it)) }
    val size = if (run > 0 && k < .2f) k / .2f else if (k < run) 1f else { val rest = k - run; if (run > 0 && rest > 3.9f) (4.2f - rest) / .3f else 1 + .3f * sin(rest * PI.toFloat()).let { it * it } }
    drawCircle(c, r * size, Offset(x, y)) }

private fun between(a: Float, b: Float, k: Float) = a + (b - a) * k

/** 근무 칸이 그 자리에서 자라난 창. 밑의 선이 내려와 가로 막대가 된다 */
@Composable
private fun WorkOpen(s: CalState, f: WorkFace, from: Rect, shut: () -> Unit) { val p = LocalPalette.current; val d = LocalDensity.current; val calm = reducedMotion(); val grow = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); var root by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) { if (calm) grow.snapTo(1f) else grow.animateTo(1f, spring(.8f, 330f)) }
    fun close(then: () -> Unit = {}) { scope.launch { if (!calm) grow.animateTo(0f, tween(190)); shut(); then() } }
    Popup(remember { object : PopupPositionProvider { override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero } }, { close() }, PopupProperties(focusable = true, clippingEnabled = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionOnScreen() }.drawBehind { drawRect(p.bg.copy(alpha = .62f * grow.value.coerceIn(0f, 1f))) }.tap("접기") { close() }) {
            val x = from.left - root.x; val y = from.top - root.y; val wide = with(d) { minOf(constraints.maxWidth - 2 * x, 380.dp.toPx()).coerceAtLeast(from.width) }; val back = lerp(p.s2, if (p.dark) p.sf else Color(0xFFF1F4F9), grow.value.coerceIn(0f, 1f)); val round = with(d) { between(17.dp.toPx(), 25.dp.toPx(), grow.value.coerceIn(0f, 1f)).toDp() }
            Box(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.shadow(with(d) { (16.dp.toPx() * grow.value.coerceIn(0f, 1f)).toDp() }, RoundedCornerShape(round)).background(back, RoundedCornerShape(round)).clip(RoundedCornerShape(round)).hold().layout { m, _ -> val a = m.measure(Constraints.fixedWidth(wide.roundToInt())); val k = grow.value
                layout(between(from.width, wide, k).roundToInt().coerceAtLeast(1), between(from.height, a.height.toFloat(), k).roundToInt().coerceAtLeast(1)) { a.place(0, 0) } }) { Inside(s, f, from, { grow.value }) { close { s.sheet = Sheet.Work(f.from) } } } } } }

@Composable
private fun Inside(s: CalState, f: WorkFace, from: Rect, k: () -> Float, write: () -> Unit) { val p = LocalPalette.current; val c = p.dusk(f); val word = lerp(c, p.ink, if (p.dark) 0f else .22f); val w = s.work(f.from); fun Modifier.late() = graphicsLayer { alpha = ((k() - .35f) / .65f).coerceIn(0f, 1f) }
    Column(Modifier.fillMaxWidth().padding(start = 16.5.dp, end = 16.5.dp, top = 12.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().late(), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { T(f.name, 19.sp, weight = FontWeight.Bold, lines = 2); T(if (f.timed) "${hour(f.start)} – ${hour(f.stop)}" else "오늘은 근무가 없어요", 13.5.sp, color = p.mut, lines = 1) }
            if (f.timed) Column(horizontalAlignment = Alignment.End) { T(when (f.state) { WorkState.ON -> "퇴근까지"; WorkState.SOON -> if (f.back) "다시 근무까지" else "출근까지"; else -> "오늘 근무" }, 13.5.sp, color = p.mut, lines = 1); T(when (f.state) { WorkState.ON -> duration(f.end - f.now); WorkState.SOON -> duration(f.go - f.now); else -> "끝" }, 19.sp, color = word, weight = FontWeight.Bold, lines = 1) } }
        if (f.timed) { Gauge(f, c, from, k); Row(Modifier.fillMaxWidth().late(), Arrangement.SpaceBetween) { T("${hour(f.go)} 출근", 12.5.sp, color = p.mut, lines = 1); T("${hour(f.end)} 퇴근", 12.5.sp, color = p.mut, lines = 1) } }
        val more = (w?.records.orEmpty().filter { !it.whole && it.kind != RecordKind.SWAP }.map { it.title } + listOfNotNull("근무 교환".takeIf { w?.records.orEmpty().any { it.kind == RecordKind.SWAP } }, "당번".takeIf { w?.duty == true })).joinToString(" · ")
        if (more.isNotEmpty()) T(more, 14.sp, Modifier.padding(top = 6.dp).late(), lines = 2)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).late(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { if (f.next != null) { T("다음 근무", 12.5.sp, color = p.mut, lines = 1); T("${f.coming} ${clock(f.next!!.second.start)}", 15.sp, weight = FontWeight.SemiBold, lines = 1) } }
            Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(p.homeB).tap(onClick = write).padding(horizontal = 17.dp), Alignment.Center) { T("근무 적기", 14.sp, color = p.home, weight = FontWeight.SemiBold, lines = 1) } } } }
private fun hour(m: Int) = clock(Math.floorMod(m, DAY_MINUTES))

/** 가로 막대. 늦게 나가거나 일찍 나오는 시간은 빗금이다 */
@Composable
private fun Gauge(f: WorkFace, c: Color, from: Rect, k: () -> Float) { val p = LocalPalette.current; val track = p.ln; val leave = p.cal.copy(alpha = .3f); var at by remember { mutableStateOf(Offset.Zero) }; val d = LocalDensity.current
    Box(Modifier.fillMaxWidth().padding(top = 11.dp, bottom = 5.dp).onPlaced { at = it.positionInParent() }.height(9.dp).semantics { contentDescription = "근무 ${(f.fill * 100).roundToInt()}퍼센트 지남" }.graphicsLayer { val z = 1 - k(); val side = with(d) { SIDE.toPx() }; transformOrigin = TransformOrigin(0f, .5f); scaleX = between((from.width - 2 * side) / size.width.coerceAtLeast(1f), 1f, 1 - z); scaleY = between(.24f, 1f, 1 - z); translationX = (side - at.x) * z; translationY = (from.height - with(d) { LOW.toPx() } - at.y - size.height / 2) * z }.drawBehind {
        val long = (f.stop - f.start).coerceAtLeast(1).toFloat()
        fun x(m: Int) = size.width * ((m - f.start) / long).coerceIn(0f, 1f)
        val r = CornerRadius(size.height / 2); val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(Offset.Zero, size), r)) }
        drawContext.canvas.save(); drawContext.canvas.clipPath(body); drawRect(track)
        fun strip(a: Float, b: Float) { if (b - a > 1) clipRect(a, 0f, b, size.height) { drawRect(leave); var q = a - size.height; while (q < b) { drawLine(p.cal.copy(alpha = .45f), Offset(q, size.height), Offset(q + size.height, 0f), 1.5.dp.toPx()); q += 6.dp.toPx() } } }
        strip(0f, x(f.go)); strip(x(f.end), size.width); val now = f.now.coerceIn(f.go, f.end); drawRect(c, Offset(x(f.go), 0f), Size((if (f.state == WorkState.SOON) 0f else x(now) - x(f.go)), size.height)); drawContext.canvas.restore()
        val seen = ((k() - .5f) * 2).coerceIn(0f, 1f); val o = Offset(x(if (f.state == WorkState.SOON) f.go else now).coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2); drawCircle(Color(0x3324324A), 8.dp.toPx() * seen, o.copy(y = o.y + 1.dp.toPx())); drawCircle(Color.White, 7.dp.toPx() * seen, o) }) }
