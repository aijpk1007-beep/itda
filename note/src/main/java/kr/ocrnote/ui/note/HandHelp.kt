package kr.ocrnote.ui.note

import android.content.SharedPreferences
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.ocrnote.core.note.*
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Stroke

/** 글자 크기를 얼마나 고르게 할지. 보통도 획을 새로 그리지는 않는다 */
internal enum class Even(val label: String, val power: Float) { OFF("끔", 0f), WEAK("약하게", .3f), MIDDLE("보통", .55f) }

/** 손글씨를 도와주는 것 셋. 펜마다가 아니라 모든 펜에 함께 쓴다 */
internal class HandHelp(private val prefs: SharedPreferences) {
    var guide by mutableStateOf(prefs.getBoolean("hand.guide", true)); private set
    /** 0이면 지금 펜의 색 */
    var color by mutableIntStateOf(prefs.getInt("hand.color", guideColors.first().second)); private set
    var strong by mutableIntStateOf(prefs.getInt("hand.strong", 1).coerceIn(0, 2)); private set
    /** 이어진 선으로 그을지. 처음에는 점선이다 */
    var solid by mutableStateOf(prefs.getBoolean("hand.solid", false)); private set
    var align by mutableStateOf(prefs.getBoolean("hand.align", false)); private set
    var even by mutableStateOf(Even.entries.find { it.name == prefs.getString("hand.even", null) } ?: Even.OFF); private set
    /** 단추로 다시 켤 때 돌아갈 세기 */
    private var lastEven = even.takeIf { it != Even.OFF } ?: Even.WEAK
    fun flipEven() = set(even = if (even == Even.OFF) lastEven else Even.OFF)
    val on get() = guide || align || even != Even.OFF
    fun set(guide: Boolean = this.guide, color: Int = this.color, strong: Int = this.strong, solid: Boolean = this.solid, align: Boolean = this.align, even: Even = this.even) {
        if (even != Even.OFF) lastEven = even
        this.guide = guide; this.color = color; this.strong = strong; this.solid = solid; this.align = align; this.even = even
        prefs.edit { putBoolean("hand.guide", guide).putInt("hand.color", color).putInt("hand.strong", strong).putBoolean("hand.solid", solid).putBoolean("hand.align", align).putString("hand.even", even.name) }
    }
}
internal val guideColors = listOf("파랑" to 0xff6aa5f0.toInt(), "회색" to 0xff98a2ae.toInt(), "살구" to 0xfff0a07a.toInt(), "초록" to 0xff69b892.toInt(), "보라" to 0xffa88be0.toInt())

/** 펜 창의 손글씨 칸 */
@Composable
internal fun HandHelpRows(settings: InkSettings) {
    val h = settings.hand; var making by remember { mutableStateOf(false) }
    Line()
    Toggle("스마트선", "글씨를 따라 옅은 선이 보여요. 저장되지 않아요", h.guide) { h.set(guide = it) }
    if (h.guide) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for ((name, c) in guideColors) ColorDot("안내선 $name", Color(c), h.color == c, 20.dp) { h.set(color = c) }
            ColorDot("안내선 지금 펜 색", Color(settings.brush.color), h.color == 0, 20.dp) { h.set(color = 0) }
            val own = h.color != 0 && guideColors.none { it.second == h.color }
            ColorDot("안내선 색 직접 만들기", if (own) Color(h.color) else Color.White, own || making, 20.dp) { making = !making }
        }
        if (making) HueStrip(h.color) { h.set(color = it) }
        Segments(listOf(false to "점선", true to "실선"), h.solid, Modifier.fillMaxWidth().padding(top = 4.dp), fill = true) { h.set(solid = it) }
        Segments(listOf(0 to "옅게", 1 to "보통", 2 to "진하게"), h.strong, Modifier.fillMaxWidth().padding(vertical = 4.dp), fill = true) { h.set(strong = it) }
    }
    Toggle("줄 맞춤", "멈추면 줄에 놓여요. 되돌리기 한 번이면 원래대로", h.align) { h.set(align = it) }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("크기 고르게", 14.sp); T("글자 크기를 조금 고르게 해요. 획은 새로 그리지 않아요", 12.sp, color = LocalPalette.current.mut) }
    }
    Segments(Even.entries.map { it to it.label }, h.even, Modifier.fillMaxWidth().padding(vertical = 6.dp), fill = true) { h.set(even = it) }
}

/** 끌어서 색을 고르는 띠. 끄는 대로 바로 바뀐다 */
@Composable
internal fun HueStrip(now: Int, pick: (Int) -> Unit) {
    var hue by remember { mutableFloatStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(now, it) }[0]) }; val send by rememberUpdatedState(pick)
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(44.dp).semantics { contentDescription = "색 띠" }.pointerInput(Unit) {
        awaitEachGesture {
            fun set(x: Float) { hue = (x / size.width).coerceIn(0f, 1f) * 359f; send(android.graphics.Color.HSVToColor(floatArrayOf(hue, .6f, .92f))) }
            val d = awaitFirstDown(); d.consume(); set(d.position.x)
            do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; e.changes.firstOrNull()?.let { set(it.position.x) } } while (e.changes.any { it.pressed })
        }
    }) {
        drawRoundRect(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, .6f, .92f) }), Offset(0f, center.y - 9.dp.toPx()), Size(size.width, 18.dp.toPx()), CornerRadius(9.dp.toPx()))
        val at = Offset(hue / 359f * size.width, center.y); drawCircle(Color.White, 13.dp.toPx(), at); drawCircle(Color.hsv(hue, .6f, .92f), 11.dp.toPx(), at)
    }
}

/** 방금 쓴 획. 쓸 때마다 새로 만든다 */
internal class Wrote(val pageId: String, val strokeId: String)

/** 한 쪽에서 지금 쓰는 줄 */
internal class Guide {
    lateinit var scope: CoroutineScope
    var last by mutableStateOf<String?>(null)
    /** 안내선이 놓인 자리. 줄이 이어지는 동안 높이가 바뀌지 않는다 */
    var y by mutableFloatStateOf(0f); private set
    var left0 by mutableFloatStateOf(0f); private set
    var right0 by mutableFloatStateOf(0f); private set
    var size by mutableFloatStateOf(0f); private set
    private var line = emptySet<String>()
    /** 글자가 하나뿐이라 높이가 아직 바뀔 수 있다 */
    private var rough = true
    /** 펜이 막 닿았다. 줄 있는 종이면 획을 다 긋기 전에 그 줄을 밝힌다 */
    fun begin(at: InkPoint, rules: List<Float>) {
        if (alpha.value > 0f && at.y in y - size * 2f..y + size * .7f) return show()
        val gap = if (rules.size > 1) rules[1] - rules[0] else 0f
        val rule = if (gap > 0f) Handwriting.under(rules, at.y, gap) else null
        if (rule == null) return off()
        y = rule; size = gap * .6f; left0 = at.x; right0 = at.x; line = emptySet(); rough = true; last = null; show()
    }
    fun hold(r: WrittenRow, one: Boolean) {
        val same = r.ids.any { it in line }
        if (!same || rough) {
            val under = r.floor + r.size * .14f; val to = r.rule?.takeIf { it >= r.floor - r.size * .06f && it - under < r.size * .4f || one } ?: under
            y = if (same && one) maxOf(y, to) else to
            if (!same) line = emptySet()
        }
        rough = one; line = line + r.ids; left0 = r.left; right0 = r.right; size = r.size
    }
    val alpha = Animatable(0f)
    private var fade: Job? = null; private var shown = false
    /** 획을 긋는 동안에도 끊기지 않게 여기서 따로 움직인다 */
    fun show() { if (shown) return; shown = true; fade?.cancel(); fade = scope.launch { alpha.animateTo(1f, tween(110)) } }
    fun hide() { if (!shown) return; shown = false; fade?.cancel(); fade = scope.launch { alpha.animateTo(0f, tween(700)) } }
    fun off() { shown = false; fade?.cancel(); fade = scope.launch { alpha.snapTo(0f) } }
    /** 맞추는 동안 획이 원래 자리에서 미끄러져 온다. 1이면 원래 자리다 */
    var glide by mutableStateOf(emptyMap<String, Float>()); var left by mutableFloatStateOf(0f)
    /** 이미 맞춘 획과 그 줄의 높이. 되돌린 글씨를 다시 옮기지 않는다 */
    val done = HashMap<String, Float>()
    fun shift(id: String) = glide[id]?.let { it * left } ?: 0f

    /** 뒤의 값이 참이면 글자가 하나뿐이라 안내선만 보인다 */
    fun find(sheet: Sheet, id: String): Pair<WrittenRow, Boolean>? {
        val at = sheet.strokes.filter { it.layerId == sheet.activeId && it.tool == InkTool.PEN && it.points.samples.isNotEmpty() }.sortedBy { it.z }
        val end = at.indexOfLast { it.id == id }; if (end < 0) return null
        val boxes = at.subList(maxOf(0, end - 240), end + 1).map { it.inkBox() }
        val rules = sheet.page.ruleLines()
        val found = Handwriting.row(boxes, rules) ?: return Handwriting.first(boxes, rules)?.let { it to true }
        return (found.ids.firstNotNullOfOrNull { done[it] }?.let { Handwriting.row(boxes, rules, it) } ?: found) to false
    }
}

/** 쓰는 줄을 따라가며 선을 보이고, 손을 멈추면 켜 둔 것을 맞춘다. [from]은 지금 긋는 획의 첫 점이고 펜이 떨어져 있으면 null이다 */
@Composable
internal fun GuideWork(guide: Guide, model: NotesModel, pageId: String, writing: Boolean, from: () -> InkPoint?) {
    val wrote = model.wrote?.takeIf { it.pageId == pageId }; val help = model.ink.hand
    val busy by rememberUpdatedState(writing)
    guide.scope = rememberCoroutineScope()
    LaunchedEffect(wrote, writing) {
        if (!help.on) return@LaunchedEffect guide.off()
        fun sheet() = model.document?.sheets?.find { it.page.id == pageId }
        if (writing) {
            val at = from(); val page = sheet()?.page
            if (help.guide && at != null && page != null) guide.begin(at, page.ruleLines())
            return@LaunchedEffect
        }
        val now = sheet() ?: return@LaunchedEffect
        val found = wrote?.let { w -> withContext(Dispatchers.Default) { guide.find(now, w.strokeId) } } ?: return@LaunchedEffect guide.off()
        val (row, one) = found
        guide.last = wrote.strokeId; guide.hold(row, one); guide.show()
        delay(900)
        if (!busy && !one && (help.align || help.even != Even.OFF)) guide.settle(model, sheet(), row, help)
        delay(700)
        guide.hide()
    }
}

private suspend fun Guide.settle(model: NotesModel, sheet: Sheet?, row: WrittenRow, help: HandHelp) {
    val s = sheet ?: return
    val nudges = Handwriting.nudges(row, done.keys, help.even.power, help.align)
    for (id in row.ids) if (id !in done) done[id] = row.level
    val before = s.strokes.filter { it.id in nudges && it.layerId == s.activeId }
    if (before.isEmpty()) return
    val after = before.map { k -> val n = nudges.getValue(k.id); k.copy(points = k.points.copy(samples = k.points.samples.map(n::move))) }
    model.commitInk(s.page.id, s.activeId, before, after)
    // 다른 일로 바쁘면 옮기지 않는다
    if (model.document?.sheets?.find { it.page.id == s.page.id } === s) return
    glide = nudges.mapValues { -it.value.dy }; left = 1f
    try { animate(1f, 0f, animationSpec = tween(280, easing = FastOutSlowInEasing)) { v, _ -> left = v } } finally { left = 0f; glide = emptyMap() }
}

/** 쓰는 글자 바로 아래의 한 줄. 양 끝에서 사라지고 화면에만 그린다. 모양과 색은 사용자가 고른 그대로다 */
@Composable
internal fun BoxScope.GuideLines(guide: Guide, settings: InkSettings, sheet: Sheet, scale: PageScale) {
    val h = settings.hand
    if (!h.guide || guide.last.let { l -> l != null && sheet.strokes.none { it.id == l } }) return
    val color = Color(if (h.color == 0) settings.brush.color else h.color)
    Canvas(Modifier.matchParentSize()) {
        val a = guide.alpha.value * listOf(.45f, .7f, 1f)[h.strong]; if (a <= 0f) return@Canvas
        val from = scale.screen((guide.left0 - guide.size * 1.2f).coerceAtLeast(0f)); val to = scale.screen((guide.right0 + guide.size * 5).coerceAtMost(sheet.page.width)); val fade = scale.screen(guide.size * 2)
        if (guide.y < sheet.page.height) guideLine(from, to, scale.screen(guide.y), fade, color, a, h.solid)
    }
}

private fun DrawScope.guideLine(from: Float, to: Float, y: Float, fade: Float, color: Color, alpha: Float, solid: Boolean) {
    fun at(x: Float) = (minOf(x - from, to - x) / fade).coerceIn(0f, 1f) * alpha
    if (solid) { val n = 40; for (i in 0 until n) { val x = from + (to - from) * i / n; val e = from + (to - from) * (i + 1) / n; drawLine(color.copy(alpha = at((x + e) / 2)), Offset(x, y), Offset(e, y), 1.6.dp.toPx(), StrokeCap.Butt) } }
    else { val step = 5.5.dp.toPx(); var x = from + step / 2; while (x < to) { drawCircle(color.copy(alpha = at(x)), 1.dp.toPx(), Offset(x, y)); x += step } }
}
