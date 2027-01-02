package kr.itda.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxWithConstraints
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.time.LocalDate
import java.time.format.TextStyle as DateText
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

val TabNames = listOf("Home", "Calendar", "Note", "Viewer", "이음")
private val Spring = CubicBezierEasing(.22f, 1f, .36f, 1f)
private val CssEase = CubicBezierEasing(.25f, .1f, .25f, 1f)
/** 원본 아이콘 색. 어두운 화면에서도 타일은 그대로 두고 선만 밝힌다 */
private class Tint(val fg: Color, val bg: Color)
private val tints = listOf(0xFF4964A5 to 0xFFE3E9FA, 0xFF397B61 to 0xFFE0F0E8, 0xFFA66B36 to 0xFFF8E9D9, 0xFF7954A5 to 0xFFEEE6F8, 0xFF1F6F83 to 0xFFDCF0F4).map { Tint(Color(it.first), Color(it.second)) }

@Composable
fun reducedMotion(): Boolean {
    val c = LocalContext.current
    return remember { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** 휴대폰에서 메인탭을 펼치면 이름이 들어갈 만큼 본문이 내려간다 */
val TabsRoom = 20.dp

/**
 * 제목 줄. 휴대폰은 누르면 다섯 개가 펼쳐지고, 태블릿은 늘 펼쳐 둔다. 휴대폰에서 펼치면 폭에 고르게 놓이고, 본문은 크기를 바꾸지 않고 [TabsRoom]만큼 내려간다.
 */
@Composable
fun MainBar(tab: Int, /** 탭을 놓는 차례 */ order: List<Int>, open: Boolean, wide: Boolean, today: LocalDate, onOpen: (Boolean) -> Unit, onTab: (Int) -> Unit, named: Boolean = true, /** 탭 이름 대신 보일 제목과 누르면 할 일 */ title: Pair<String, () -> Unit>? = null, /** 제목 아래의 작은 글 */ under: String? = null, /** 왼쪽 위의 ← */ back: (@Composable () -> Unit)? = null, room: Dp = 0.dp, tools: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    val full = open || wide
    var played by remember { mutableIntStateOf(0) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp)) {
        // 메인탭을 펼치면 뒤로는 잠깐 비켜난다
        val shift by animateDpAsState(if (back == null || open && !wide) 0.dp else room, tween(250, easing = Spring), label = "back")
        if (back != null && !(open && !wide)) Box(Modifier.zIndex(4f).padding(start = 6.dp).height(64.dp), Alignment.CenterStart) { back() }
        val cell = (maxWidth - 16.dp) / TabNames.size
        order.forEachIndexed { at, i -> androidx.compose.runtime.key(i) { val name = TabNames[i]
            val x by animateDpAsState(if (wide) (at * 58).dp else if (full) cell * at + (cell - 48.dp) / 2 - 4.dp else 0.dp, tween(300, easing = Spring), label = "x")
            val y by animateDpAsState(if (full && !wide) 5.dp else if (full) 8.dp else 15.dp, tween(300, easing = Spring), label = "y")
            val s by animateDpAsState(if (full) 48.dp else 34.dp, tween(300, easing = Spring), label = "s")
            val a by animateFloatAsState(if (full || i == tab) 1f else 0f, tween(220), label = "a")
            val shape = RoundedCornerShape(if (full) 14.dp else 10.dp)
            if (a > 0f) Box(
                Modifier.zIndex(if (i == tab) 3f else 2f).offset(12.dp + shift + x, y).size(s).alpha(a).clip(shape)
                    .background(if (p.dark) p.tabsB[i] else tints[i].bg)
                    .then(if (full && i == tab) Modifier.border(1.5.dp, p.tabs[i], shape) else Modifier)
                    .then(if (full || i == tab) Modifier.tap {
                        if (!full) onOpen(true) else { onOpen(false); if (i != tab) onTab(i); played++ }
                    }.semantics { contentDescription = name; selected = i == tab } else Modifier)
                    .padding(if (full) 6.dp else 4.dp),
            ) { V15Icon(i, today, if (i == tab) played else 0) }
            if (open && !wide) Text(name, Modifier.zIndex(2f).offset(8.dp + cell * at, 55.dp).width(cell), p.mut, 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, softWrap = false)
        } }
        var used by remember { mutableIntStateOf(0) }; val density = androidx.compose.ui.platform.LocalDensity.current
        if (!named) return@BoxWithConstraints
        val shown by animateFloatAsState(if (open && !wide) 0f else 1f, tween(if (open) 120 else 250, if (open) 0 else 160), label = "title")
        Row(
            Modifier.padding(start = shift + if (wide) 310.dp else 54.dp).height(64.dp).alpha(shown).then(if (wide || open) Modifier else Modifier.tap("메인탭 펼치기") { onOpen(true) }),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            if (title != null) Column(Modifier.widthIn(max = if (wide) (this@BoxWithConstraints.maxWidth - shift - 310.dp - 16.dp - with(density) { used.toDp() }).coerceIn(0.dp, 420.dp) else (this@BoxWithConstraints.maxWidth - room - 54.dp - 14.dp - with(density) { used.toDp() }).coerceAtLeast(72.dp)).tap("이름 바꾸기", onClick = title.second).semantics(mergeDescendants = true) {}.padding(vertical = if (under == null) 12.dp else 6.dp)) { T(title.first, if (under == null) 18.sp else 17.sp, weight = androidx.compose.ui.text.font.FontWeight.Bold, lines = 1); if (under != null) T(under, 12.5.sp, color = p.mut, lines = 1) }
            else Text(TabNames[tab], color = p.ink, style = TextStyle(fontSize = 23.sp, fontStyle = if (tab == 4) FontStyle.Normal else FontStyle.Italic, letterSpacing = (-.6).sp), maxLines = 1)
            if (!wide && title == null) Icon(Glyph.DOWN, 15.dp, p.mut)
        }
        Row(Modifier.align(Alignment.CenterEnd).onSizeChanged { used = it.width }.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, content = tools)
    }
}

private fun path(d: String) = PathParser().parsePathString(d).toPath()
private val inkPath by lazy { path("M5 34 C12 35 8 22 15 22 S19 35 26 33 S28 22 35 24") }
private val penTip by lazy { path("M0 0L-2.2 -6H2.2Z") }
private val penClip by lazy { path("M2.3 -33q3 0 3 3v8M-2 -10h4") }
private val book by lazy {
    listOf(
        "M12 27Q10 27 10 33V67Q10 73 16 73Q34 70 46 79Q50 82 54 79Q66 70 84 73Q90 73 90 67V33Q90 27 86 27",
        "M14 27Q32 19 50 32Q68 19 86 27V65Q86 69 82 69Q65 65 50 76Q35 65 18 69Q14 69 14 65Z",
        "M16 64Q33 60 50 72Q67 60 84 64M16 61Q33 57 50 69Q67 57 84 61",
        "M14 24Q14 20 18 19Q35 13 50 27Q65 13 82 19Q86 20 86 24V57Q86 61 82 60Q65 55 50 67Q35 55 18 60Q14 61 14 57Z",
        "M50 27Q48 46 50 67",
        "M22 29Q33 27 43 35M22 38Q33 36 43 44M22 47Q33 45 43 53M57 35Q67 27 78 29M57 44Q67 36 78 38M57 53Q67 45 78 47",
    ).map(::path)
}

/** 다른 화면에 작게 놓는 메인탭 아이콘 */
@Composable
fun TabIcon(i: Int) = V15Icon(i, LocalDate.now(), 0)

/** 탭 그림의 바탕 */
@Composable
internal fun tabBack(i: Int): Color = LocalPalette.current.let { if (it.dark) it.tabsB[i] else tints[i].bg }

/** V15 원본 아이콘. 좌표와 움직임은 design/v5.2-original/MAIN_TAB_FINAL.html과 같다 */
@Composable
internal fun V15Icon(i: Int, today: LocalDate, play: Int) {
    val still = reducedMotion()
    val time = remember { Animatable(1250f) }
    LaunchedEffect(play) {
        if (play > 0 && !still) { time.snapTo(0f); time.animateTo(1250f, tween(1250, easing = LinearEasing)) }
    }
    val fg = if (LocalPalette.current.dark) LocalPalette.current.tabs[i] else tints[i].fg
    Canvas(Modifier.fillMaxSize()) {
        val box = if (i == 3) 100f else 48f
        scale(size.width / box, Offset.Zero) {
            when (i) { 0 -> home(fg, time.value); 1 -> calendar(fg, today, time.value); 2 -> note(fg, time.value); 3 -> viewer(fg, time.value); else -> branch(fg, time.value) }
        }
    }
}

private fun line(w: Float) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.home(fg: Color, t: Float) {
    fun part(x: Float, y: Float, w: Float, h: Float, r: Float, delay: Float, from: Float) {
        val u = CssEase.transform(((t - delay) / 450f).coerceIn(0f, 1f))
        translate(0f, from * (1 - u)) { drawRoundRect(fg, Offset(x, y), Size(w, h), CornerRadius(r), line(2.5f), alpha = u) }
    }
    part(7f, 7f, 14f, 20f, 3.5f, 0f, -12f); part(27f, 7f, 14f, 12f, 3.5f, 80f, 12f)
    part(7f, 33f, 14f, 8f, 3f, 140f, 12f); part(27f, 25f, 14f, 16f, 3.5f, 200f, -12f)
}

private fun DrawScope.calendar(fg: Color, today: LocalDate, t: Float) {
    // 0 → 45% 벌어지고 100%에 돌아온다
    val q = t / 850f
    val u = if (q >= 1) 0f else if (q < .45f) CssEase.transform(q / .45f) else 1 - CssEase.transform((q - .45f) / .55f)
    val dark = fg.red + fg.green + fg.blue > 1.8f
    val back = if (dark) Color(0xFF3C6B57) else Color(0xFFAED3BF)
    val front = if (dark) Color(0xFF22382F) else Color(0xFFEAF5EF)
    rotate(12 + 21 * u, Offset(25f, 35f)) {
        drawRoundRect(back, Offset(13f, 5f), Size(27f, 34f), CornerRadius(5.5f)); drawRoundRect(fg, Offset(13f, 5f), Size(27f, 34f), CornerRadius(5.5f), line(2f))
    }
    withTransform({ translate(-3 * u, -2 * u); rotate(-14 * u, Offset(21f, 35f)) }) {
        drawRoundRect(front, Offset(7f, 9f), Size(28f, 34f), CornerRadius(5.5f)); drawRoundRect(fg, Offset(7f, 9f), Size(28f, 34f), CornerRadius(5.5f), line(2.5f))
        drawIntoCanvas {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fg.toArgb(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
            paint.textSize = 7f; paint.letterSpacing = .1f
            it.nativeCanvas.drawText(today.month.getDisplayName(DateText.SHORT, Locale.ENGLISH).uppercase(), 21f, 19f, paint)
            paint.textSize = 18f; paint.letterSpacing = 0f
            it.nativeCanvas.drawText(today.dayOfMonth.toString(), 21f, 34f, paint)
        }
    }
}

private val limbs by lazy { listOf("M20 24C27 24 23 12.5 30 12.5", "M20 24C27 24 23 35.5 30 35.5").map(::path) }
/** 이음. 큰 카드에서 가지가 뻗고 작은 카드 둘이 붙는다 */
private fun DrawScope.branch(fg: Color, t: Float) {
    val dark = fg.red + fg.green + fg.blue > 1.8f; val back = if (dark) Color(0xFF2F6474) else Color(0xFFA9D5DF); val front = if (dark) Color(0xFF1B3A43) else Color(0xFFF0FAFC)
    val m = PathMeasure()
    for ((i, l) in limbs.withIndex()) {
        val u = CssEase.transform(((t - 120 - i * 120) / 380f).coerceIn(0f, 1f)); if (u > 0) { m.setPath(l, false); val part = Path(); m.getSegment(0f, m.length * u, part, true); drawPath(part, fg, style = line(2.5f)) }
        val v = CssEase.transform(((t - 380 - i * 120) / 360f).coerceIn(0f, 1f)); val at = Offset(30f, if (i == 0) 6f else 29f)
        if (v > 0) scale(.6f + .4f * v, Offset(30f, at.y + 6.5f)) { drawRoundRect(front, at, Size(13f, 13f), CornerRadius(4f), alpha = v); drawRoundRect(fg, at, Size(13f, 13f), CornerRadius(4f), line(2.5f), alpha = v) }
    }
    drawRoundRect(back, Offset(5f, 16f), Size(15f, 16f), CornerRadius(4.5f)); drawRoundRect(fg, Offset(5f, 16f), Size(15f, 16f), CornerRadius(4.5f), line(2.5f))
}

private fun smooth(p: Float) = p * p * (3 - 2 * p)

private fun DrawScope.note(fg: Color, t: Float) {
    val q = min(1f, t / 1250f)
    var x = 12f; var y = 40f; var drawn = 0f; var alpha = 0f
    val m = PathMeasure().apply { setPath(inkPath, false) }
    when {
        q < .12f -> { val u = smooth(q / .12f); x = 12 - 7 * u; y = 40 - 6 * u }
        q < .66f -> { drawn = smooth((q - .12f) / .54f); val at = m.getPosition(drawn * m.length); x = at.x; y = at.y; alpha = 1f }
        q < .76f -> { drawn = 1f; alpha = 1f; x = 35f; y = 24f }
        q < 1f -> { val u = smooth((q - .76f) / .24f); drawn = 1f; alpha = 1 - u; x = 35 - 23 * u; y = 24 + 16 * u - 8 * sin(PI * u).toFloat() }
    }
    if (alpha > 0) { val part = Path(); m.getSegment(0f, drawn * m.length, part, true); drawPath(part, fg, alpha, line(2.2f)) }
    withTransform({ translate(x, y); rotate(38f, Offset.Zero) }) {
        drawPath(penTip, fg); drawPath(penTip, fg, style = line(1f))
        drawRoundRect(Color(0xFFFFF7EC), Offset(-2.3f, -38f), Size(4.6f, 32f), CornerRadius(2.3f)); drawRoundRect(fg, Offset(-2.3f, -38f), Size(4.6f, 32f), CornerRadius(2.3f), line(1.8f))
        drawPath(penClip, fg, style = line(1.6f))
    }
}

private fun DrawScope.viewer(fg: Color, t: Float) = withTransform({ translate(0f, 8f); scale(1f, .84f, Offset.Zero) }) {
    drawPath(book[0], Color(0xFFC4AEDF)); drawPath(book[0], fg, style = line(1.3f))
    drawPath(book[1], Color(0xFFE0D4EE)); drawPath(book[1], Color(0xFFA78ACB), style = line(1f))
    drawPath(book[2], Color(0xFFB6A0D0), style = line(.9f))
    drawPath(book[3], Color(0xFFFDFAFF)); drawPath(book[3], fg, style = line(1.65f))
    drawPath(book[4], Color(0xFFA78ACB), style = line(1.3f)); drawPath(book[5], Color(0xFFB4A0CC), style = line(1.35f))
    if (t < 1250f) repeat(3) { i ->
        val u = (t - i * 100) / 560
        if (u <= 0 || u >= 1) return@repeat
        val a = PI.toFloat() * u; val w = 36 * cos(a); val h = 23 * sin(a); val b = 9 * sin(a); val x = 50 + w
        val alpha = minOf(1f, u * 18, (1 - u) * 18)
        val page = Path().apply {
            moveTo(50f, 27f); quadraticTo(50 + w * .48f + b, 12 - h * .85f, x, 22 - h); lineTo(x, 57 - h * .45f)
            quadraticTo(x, 61 - h * .45f, x - w * .1f, 60 - h * .45f); quadraticTo(50 + w * .48f + b, 52 - h * .25f, 50f, 67f); close()
        }
        drawPath(page, if (u < .5f) Color(0xFFFFFAFF) else Color(0xFFE9DFF4), alpha); drawPath(page, Color(0xFF9273B7), alpha, line(1.25f))
        val rows = Path().apply {
            for (k in 0..1) { val d = k * 9f; moveTo(50 + w * .2f, 35 + d - h * .2f); quadraticTo(50 + w * .5f + b * .4f, 27 + d - h * .65f, 50 + w * .8f, 30 + d - h * .8f) }
        }
        drawPath(rows, Color(0xFFB6A0CE), alpha, line(1.1f))
    }
}
