package kr.ocrnote.ui.note

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.*
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Stroke
import kr.ocrnote.ui.PaperColors
import kr.ocrnote.ui.softCard

/** 펜 창의 견본: "잇다"와 물결. 한 칸은 1pt로 본다 */
private val word: List<List<Point>> by lazy {
    fun line(vararg at: Float) = List(at.size / 2) { Point(at[it * 2], at[it * 2 + 1]) }.let { p ->
        p.zipWithNext().flatMap { (a, b) -> List(6) { i -> Point(a.x + (b.x - a.x) * i / 6, a.y + (b.y - a.y) * i / 6) } } + p.last()
    }
    val ring = List(25) { i -> val a = -1.7 - i * 6.5 / 24; Point(12f + 6.2f * kotlin.math.cos(a).toFloat(), 11f + 5.8f * sin(a).toFloat()) }
    listOf(ring, line(26f, 3f, 25.6f, 10f, 25.8f, 18.500f), line(18f, 23f, 15.500f, 28f, 10f, 34f), line(17f, 26.500f, 21f, 30f, 26f, 33.500f),
        line(44f, 8f, 35.500f, 8.600f, 34.500f, 14f, 34.500f, 23f, 39f, 23.400f, 46f, 21f), line(51f, 3f, 50.600f, 17f, 51f, 33f), line(51f, 15.500f, 54.500f, 15.300f, 57.500f, 14.600f))
}
private val wave: List<Point> by lazy { List(70) { i -> val t = i / 69f; Point(70f + 66 * t, 19f + (11f - 6f * t) * sin(t * 21f)) } }

private fun MyPen.write(points: List<Point>, z: Int): Stroke {
    val last = (points.size - 1).coerceAtLeast(1)
    return Stroke(layerId = "", z = z, tool = brush.tool, color = brush.color, width = brush.drawWidth, points = InkPoints(
        points.mapIndexed { i, p -> val t = i / last.toFloat(); InkPoint(p.x, p.y, .34f + .42f * sin(t * 3.1f), 6) },
        nib = brush.nib.takeIf { brush.tool == InkTool.PEN }, sensitivity = brush.sensitivity, smoothing = brush.smoothing, style = brush.style, angle = brush.angle, cover = brush.cover))
}

/** 가리개 견본. 공책에 붙는 것과 같은 그림이다 */
@Composable
internal fun TapeSample(cover: Washi, color: Int, modifier: Modifier) = BoxWithConstraints(modifier) {
    val w = maxWidth.value; val h = maxHeight.value
    InkSample(remember(cover, color, w, h) { listOf(Stroke(layerId = "", z = 0, tool = InkTool.TAPE, color = color, width = h - 4,
        points = InkPoints(listOf(InkPoint(1f, h / 2 - .5f), InkPoint(w - 1, h / 2 - .5f)), cover = cover))) }, Modifier.matchParentSize())
}

/** 무늬 여섯 */
@Composable
internal fun Washis(now: Washi, color: Int, choose: (Washi) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(5.dp)) {
        for (c in Washi.entries) Column(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(11.dp)).background(if (c == now) p.noteB else Color.Transparent)
            .border(if (c == now) 2.dp else 1.dp, if (c == now) p.note else p.ln, RoundedCornerShape(11.dp))
            .selectable(c == now, role = Role.RadioButton) { choose(c) }.semantics { contentDescription = "무늬 ${c.label}" }, Arrangement.Center, Alignment.CenterHorizontally) {
            TapeSample(c, color, Modifier.fillMaxWidth().padding(horizontal = 5.dp).height(26.dp))
            T(c.label, 11.sp, color = if (c == now) p.note else p.mut, weight = if (c == now) FontWeight.Bold else FontWeight.Normal, lines = 1)
        }
    }
}

/** 공책에 쓰는 것과 같은 방법으로 그린다 */
@Composable
internal fun InkSample(strokes: List<Stroke>, modifier: Modifier, zoom: Float = 1f) {
    @Suppress("RestrictedApi")
    val renderer = remember { CanvasStrokeRenderer.create(forcePathRendering = true) }
    val traces = remember(strokes) { strokes.map { it.trace() } }
    Canvas(modifier.clipToBounds()) {
        val k = density * zoom
        val matrix = android.graphics.Matrix().apply { setScale(k, k) }
        scale(k, Offset.Zero) { for (t in traces) t.draw(drawContext.canvas.nativeCanvas, renderer, matrix) }
    }
}

@Composable
private fun LaserSample(color: Color, modifier: Modifier, zoom: Float) = Canvas(modifier.clipToBounds()) {
    scale(density * zoom, Offset.Zero) { for (line in word) line.zipWithNext { a, b ->
        drawLine(color.copy(alpha = .25f), Offset(a.x, a.y), Offset(b.x, b.y), 7f, StrokeCap.Round)
        drawLine(color, Offset(a.x, a.y), Offset(b.x, b.y), 2.4f, StrokeCap.Round)
    } }
}

private class Kind(val label: String, val nib: Nib? = null, val tool: InkTool = InkTool.PEN, val laser: Boolean = false)
private val kinds = listOf(Kind("볼펜", Nib.BALL), Kind("만년필", Nib.FOUNTAIN), Kind("캘리그라피", Nib.CALLIGRAPHY), Kind("붓펜", Nib.BRUSH), Kind("연필", Nib.PENCIL),
    Kind("사인펜", Nib.SIGN), Kind("형광펜", tool = InkTool.HIGHLIGHTER), Kind("가리개", tool = InkTool.TAPE), Kind("레이저", laser = true), Kind("브러시", Nib.PAINT))
private fun Kind.fits(p: MyPen) = p.laser == laser && (laser || p.brush.tool == tool && (nib == null || p.brush.nib == nib))
internal val MyPen.label get() = kinds.first { it.fits(this) }.label

internal val LaserColor.label get() = when (this) {
    LaserColor.RED -> "빨강"; LaserColor.GREEN -> "초록"; LaserColor.BLUE -> "파랑"
    LaserColor.YELLOW -> "노랑"; LaserColor.WHITE -> "흰색"; LaserColor.RAINBOW -> "무지개"
}

private val Card = RoundedCornerShape(18.dp)

/** 도구 줄에 붙는 흰 창 */
@Composable
internal fun ToolCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(modifier.padding(6.dp).softCard(18.dp).clip(Card).background(p.sf).border(1.dp, p.ln, Card)
        .verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp), content = content)
}

@Composable
internal fun Line() = Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(LocalPalette.current.ln))

@Composable
internal fun TextTap(label: String, modifier: Modifier = Modifier, icon: Glyph? = null, enabled: Boolean = true, color: Color? = null, action: () -> Unit) {
    val p = LocalPalette.current
    Row(modifier.heightIn(min = 44.dp).alpha(if (enabled) 1f else .4f).then(if (enabled) Modifier.tap(onClick = action) else Modifier),
        Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, 16.dp, color ?: p.mut)
        T(label, 13.sp, color = color ?: p.mut, lines = 1)
    }
}

@Composable
internal fun Toggle(label: String, hint: String?, on: Boolean, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).heightIn(min = 48.dp).tap { change(!on) }, Arrangement.Center) {
        T(label, 14.sp)
        if (hint != null) T(hint, 12.sp, color = LocalPalette.current.mut)
    }
    Switch(on, change, Modifier.padding(start = 8.dp).semantics { contentDescription = label })
}

internal const val SIZED = "글자 크기에 맞춰 두께 조절"
internal const val SIZED_HINT = "글자가 없는 곳은 정한 높이로 그어요"

/** 형광펜이 글자를 얼마나 덮을지. 글자 위에 덮인 모양을 그려 보인다 */
@Composable
internal fun Reaches(value: MarkerReach, color: Color, modifier: Modifier = Modifier, pick: (MarkerReach) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
        for (r in MarkerReach.entries) { val on = r == value
            Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(p.s2).border(if (on) 2.dp else 0.dp, if (on) p.ink else Color.Transparent, RoundedCornerShape(12.dp))
                .selectable(on, role = Role.RadioButton) { pick(r) }.semantics(mergeDescendants = true) { contentDescription = "덮는 높이 ${r.label}" }, Arrangement.Center, Alignment.CenterVertically) {
                Box(Modifier.size(30.dp, 28.dp).drawBehind { val h = 24.dp.toPx() * r.fraction; val b = size.height - 2.dp.toPx(); drawRoundRect(color.copy(alpha = .45f), androidx.compose.ui.geometry.Offset(0f, b - h), androidx.compose.ui.geometry.Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())) }, Alignment.Center) { T("가", 18.sp, weight = FontWeight.Bold) }
                T(r.label, 12.sp, Modifier.padding(start = 5.dp), lines = 1) }
        }
    }
}

/** 이름, 줄, 값이 한 줄에 있는 막대 */
@Composable
internal fun Slide(label: String, value: String, fraction: Float, ticks: Int = 0, change: (Float) -> Unit) {
    val p = LocalPalette.current
    val update by rememberUpdatedState(change)
    Row(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, 13.sp, Modifier.width(56.dp), lines = 1)
        Canvas(Modifier.weight(1f).fillMaxHeight().semantics {
            contentDescription = "$label $value"
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            setProgress { update(it.coerceIn(0f, 1f)); true }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val pad = 12.dp.toPx()
                fun pick(x: Float) = update(((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f))
                down.consume(); pick(down.position.x)
                drag(down.id) { it.consume(); pick(it.position.x) }
            }
        }) {
            val pad = 12.dp.toPx(); val y = center.y; val w = size.width - 2 * pad; val x = pad + w * fraction.coerceIn(0f, 1f)
            for (i in 1 until ticks) drawLine(p.ln, Offset(pad + w * i / ticks, y - 6.dp.toPx()), Offset(pad + w * i / ticks, y + 6.dp.toPx()), 1.dp.toPx())
            drawLine(p.ln, Offset(pad, y), Offset(pad + w, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(p.note, Offset(pad, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.Black.copy(alpha = .13f), 12.dp.toPx(), Offset(x, y + 1.dp.toPx()))
            drawCircle(Color.White, 11.dp.toPx(), Offset(x, y))
        }
        T(value, 13.sp, Modifier.width(58.dp), p.mut, align = androidx.compose.ui.text.style.TextAlign.End, lines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColorDot(label: String, color: Color, on: Boolean, size: Dp = 24.dp, box: Dp = 44.dp, enabled: Boolean = true, edit: (() -> Unit)? = null, pick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.size(box).clip(RoundedCornerShape(12.dp)).combinedClickable(enabled = enabled, onLongClick = edit, onLongClickLabel = edit?.let { "색 고치기" }, onClick = pick)
        .semantics { contentDescription = label; selected = on }, Alignment.Center) {
        if (on) Box(Modifier.size(size + 7.dp).border(2.dp, p.note, CircleShape))
        Box(Modifier.size(size).clip(CircleShape).background(color).border(1.dp, Color.Black.copy(alpha = .12f), CircleShape))
    }
}
private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.selected: Boolean
    get() = false
    set(value) { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = value }

@Composable
internal fun BrushPanel(settings: InkSettings, modifier: Modifier, empty: Emptying? = null) = when {
    settings.erasing -> EraserPanel(settings, modifier, empty)
    else -> PenPanel(settings, modifier)
}

/** 지우개 창의 비우기. [kinds]는 고른 종류만, [all]은 사진과 표까지다. 지울 것이 없으면 null이다 */
internal class Emptying(val name: String, val kinds: (() -> Unit)?, val all: (() -> Unit)?)
/** 이 쪽을 비우고 되돌릴 수 있게 알린다 */
@Composable
internal fun emptying(model: NotesModel, pageId: String?): Emptying? {
    if (pageId == null) return null
    val outside = LocalOutside.current
    fun go(all: Boolean): (() -> Unit)? = if (!model.canEmpty(pageId, all)) null else ({ model.ink.closePanel(); if (model.emptyPages(listOf(pageId), all) > 0) outside?.say?.invoke("이 쪽을 비웠어요", null) { model.replay(true) } })
    return Emptying("이 쪽", go(false), go(true))
}

@Composable
internal fun EraserPanel(settings: InkSettings, modifier: Modifier, empty: Emptying?) {
    val p = LocalPalette.current; var more by rememberSaveable { mutableStateOf(false) }; val all = settings.erases.size == Erase.entries.size
    ToolCard(modifier.widthIn(max = 380.dp)) {
        Segments(listOf(true to "획 전체", false to "닿은 곳만"), settings.whole, Modifier.fillMaxWidth(), fill = true) { settings.eraser(all = it) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            T("크기", 14.sp, Modifier.weight(1f), weight = FontWeight.Medium)
            for (i in 0..2) Box(Modifier.size(56.dp, 48.dp).clip(RoundedCornerShape(12.dp)).background(if (settings.eraserSize == i) p.noteB else Color.Transparent)
                .tap { settings.eraser(size = i) }.semantics { contentDescription = "지우개 " + listOf("작게", "보통", "크게")[i] }, Alignment.Center) {
                Box(Modifier.size((10 + i * 8).dp).border(2.dp, if (settings.eraserSize == i) p.note else p.ink, CircleShape))
            }
        }
        // 고른 종류만 비운다. 다 골랐으면 모두다
        if (empty != null) Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(48.dp).clip(RoundedCornerShape(12.dp)).background(p.sunB).alpha(if (empty.kinds == null) .4f else 1f).clickable(empty.kinds != null, role = Role.Button) { empty.kinds?.invoke() }.semantics(mergeDescendants = true) { contentDescription = "${empty.name} 비우기" }, Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(Glyph.TRASH, 18.dp, p.sun); T("${empty.name} 비우기", 14.sp, color = p.sun, weight = FontWeight.Bold, lines = 1); if (!all) T(settings.erases.joinToString(", ") { it.label } + "만", 12.sp, color = p.sun, lines = 1)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).tap { more = !more }.semantics(mergeDescendants = true) { contentDescription = if (more) "지우개 자세히 접기" else "지우개 자세히" }.padding(horizontal = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            T("지울 것과 자세히", 14.sp, Modifier.weight(1f)); T(if (all) "모두" else settings.erases.joinToString(", ") { it.label }.ifEmpty { "없음" }, 13.sp, color = p.mut, lines = 1); Icon(if (more) Glyph.UP else Glyph.DOWN, 15.dp, p.mut)
        }
        if (!more) return@ToolCard
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (kind in Erase.entries) {
                val on = kind in settings.erases
                Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).border(1.dp, if (on) p.note else p.ln, RoundedCornerShape(12.dp))
                    .toggleable(on, role = Role.Checkbox) { settings.toggleErase(kind) }.semantics(mergeDescendants = true) { contentDescription = "${kind.label} 지우기" }, Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    if (on) Icon(Glyph.OK, 15.dp, p.note, 2.2f)
                    T(kind.label, 14.sp, color = if (on) p.note else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
                }
            }
        }
        T("가리개로 덮인 글씨는 지워지지 않아요", 12.sp, Modifier.padding(4.dp), p.mut)
        if (empty?.all != null) Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).tap(onClick = empty.all).padding(horizontal = 4.dp), Alignment.CenterStart) { T("사진과 표까지 모두 비우기", 14.sp, color = p.sun, lines = 1) }
        Toggle("지운 뒤 펜으로", "한 번 지우면 쓰던 펜으로 돌아가요", settings.backToPen) { settings.backAfterErase(it) }
        Toggle("문질러 지우기", "펜으로 여러 번 문지르면 지워져요", settings.scrub, settings::useScrub)
    }
}

@Composable
private fun PenPanel(settings: InkSettings, modifier: Modifier) {
    val p = LocalPalette.current
    val pen = settings.pen ?: MyPen(settings.brush)
    val brush = pen.brush
    val low = LocalConfiguration.current.screenHeightDp < 760 || LocalConfiguration.current.smallestScreenWidthDp < 600
    var more by remember { mutableStateOf(false) }
    var palette by remember(pen.brush.tool, pen.laser) { mutableStateOf(false) }
    fun save(next: Brush) = settings.change(MyPen(next))
    ToolCard(modifier.widthIn(max = 420.dp)) {
        if (!pen.laser) TryOut(pen)
        // 종류
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            val columns = if (maxWidth < 360.dp) 5 else 6
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (row in kinds.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (kind in row) KindCard(kind, kind.fits(pen), pen, settings, Modifier.weight(1f))
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        // 색
        if (pen.laser) Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
            for (c in LaserColor.entries) ColorDot("레이저 ${c.label}", if (c == LaserColor.RAINBOW) Color(0xffa03bff) else Color(c.argb), settings.laserColor == c) { settings.laserColor = c }
        } else {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                for (c in quickColors(brush.tool)) ColorDot(colorName(c), Color(c), brush.color == c, 22.dp) { save(brush.copy(color = c)) }
                if (brush.tool != InkTool.TAPE) Box(Modifier.size(44.dp).tap { palette = !palette }.semantics { contentDescription = "색 모음" }, Alignment.Center) {
                    if (brush.color !in quickColors(brush.tool)) Box(Modifier.size(30.dp).background(Color(brush.color), CircleShape))
                    else Canvas(Modifier.size(22.dp)) { drawCircle(androidx.compose.ui.graphics.Brush.sweepGradient((0..6).map { Color.hsv(it * 60f, .55f, .92f) })) }
                }
            }
            if (palette) {
                Palette(settings)
                if (settings.recent.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { T("최근 색", 13.sp, Modifier.width(56.dp).padding(start = 4.dp), p.mut); Colors(settings, settings.recent) }
            }
        }
        if (!pen.laser && brush.tool == InkTool.TAPE) Washis(brush.cover, brush.color) { save(brush.copy(cover = it)) }
        if (pen.laser) {
            Segments(listOf(LaserShape.SCRIBBLE to "끄적이기", LaserShape.TRAIL to "꼬리", LaserShape.DOT to "점"), settings.laserShape, Modifier.fillMaxWidth().padding(top = 6.dp), fill = true) { settings.useLaser(shape = it) }
            if (settings.laserShape != LaserShape.DOT) Segments(listOf(LaserFade.ONE to "1초", LaserFade.TWO to "2초", LaserFade.FIVE to "5초") +
                (if (settings.laserShape == LaserShape.SCRIBBLE) LaserFade.KEEP to "안 지움" else LaserFade.UNTIL_LIFT to "뗄 때까지"),
                settings.laserFade, Modifier.fillMaxWidth().padding(top = 6.dp), fill = true) { settings.useLaser(fade = it) }
            T(when (settings.laserShape) {
                LaserShape.SCRIBBLE -> "쓰는 동안 남아 있다가 손을 멈추면 함께 사라져요."
                LaserShape.TRAIL -> "지나간 자리가 꼬리처럼 뒤에서부터 사라져요."
                LaserShape.DOT -> "누르고 있는 자리만 빛나요."
            } + " 노트에는 저장하지 않아요.", 12.sp, Modifier.padding(6.dp), p.mut)
        } else {
            val kind = brush.kind
            if (!low || more) WidthDots(settings, brush, ::save)
            Slide(if (brush.tool == InkTool.PEN) "굵기" else "높이", "%.2fmm".format(brush.mm), kind.fraction(brush.mm)) { save(brush.withMm(kind.fromFraction(it))) }
            if (brush.tool == InkTool.PEN && brush.nib != Nib.BALL) Slide("압력", "${brush.sensitivity}%", brush.sensitivity / 100f, 10) { save(brush.copy(sensitivity = (it * 10).roundToInt() * 10)) }
            if (brush.tool == InkTool.HIGHLIGHTER) { val now = if (brush.opacity == 0) 40 else brush.opacity
                Slide("진하기", "$now%", (now - 10) / 90f, 18) { f -> val v = 10 + (f * 18).roundToInt() * 5; save(brush.copy(opacity = if (v == 40) 0 else v)) } }
            Slide("안정화", "${brush.smoothing}%", brush.smoothing / 100f, 10) { save(brush.copy(smoothing = (it * 10).roundToInt() * 10)) }
            if (brush.tool == InkTool.PEN && brush.nib == Nib.CALLIGRAPHY) Slide("촉 각도", "${brush.angle}°", brush.angle / 90f) { save(brush.copy(angle = (it * 90).roundToInt())) }
            if (brush.tool != InkTool.PEN) Segments(if (brush.tool == InkTool.TAPE) listOf(MarkerMode.FIT to "글자 맞춤", MarkerMode.STRAIGHT to "띠", MarkerMode.BOX to "네모")
                else listOf(MarkerMode.FIT to "글자 맞춤", MarkerMode.FREE to "자유", MarkerMode.STRAIGHT to "직선", MarkerMode.UNDERLINE to "밑줄"),
                brush.mode, Modifier.fillMaxWidth().padding(top = 4.dp), fill = true) { save(brush.copy(mode = it)) }
            if (brush.tool == InkTool.HIGHLIGHTER) {
                if (brush.mode == MarkerMode.FREE || brush.mode == MarkerMode.STRAIGHT) Toggle(SIZED, SIZED_HINT, brush.sized) { save(brush.copy(sized = it)) }
                if (more || brush.sizes || brush.mode == MarkerMode.FIT) Reaches(brush.reach, Color(brush.color)) { save(brush.copy(reach = it)) }
            }
            if (brush.tool == InkTool.PEN && brush.nib in listOf(Nib.BALL, Nib.SIGN) || more && brush.tool != InkTool.TAPE) LineStyles(brush, ::save)
        }
        if (!pen.laser && brush.tool == InkTool.PEN) HandHelpRows(settings)
        if (more) {
            Line()
            Toggle("잠깐 멈춰 다듬기", "선과 도형을 그리고 잠깐 멈추면 반듯해져요", settings.straighten, settings::autoShape)
            Toggle("손가락으로도 쓰기", null, settings.finger, settings::useFinger)
            Toggle("필기할 때 시스템 막대 숨기기", null, settings.hideBars) { settings.hideSystemBars(navigation = it) }
            if (settings.hideBars) Toggle("위 상태 바도 숨기기", null, settings.hideStatus) { settings.hideSystemBars(status = it) }
            if (!pen.laser) Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(p.s2).tap {
                save(Brush(brush.tool, brush.color, nib = brush.nib, sensitivity = if (brush.tool == InkTool.TAPE) 0 else Brush().sensitivity))
            }, Alignment.Center) { T("처음 값으로", 14.sp, weight = FontWeight.Bold) }
        }
        Line()
        Row(Modifier.fillMaxWidth()) {
            TextTap("펜 하나 더", Modifier.weight(1f), Glyph.ADD, settings.pens.size < MAX_PENS, action = settings::addPen)
            TextTap("이 펜 빼기", Modifier.weight(1f), Glyph.TRASH, settings.pens.size > 1 && settings.pen != null, action = settings::dropPen)
            TextTap(if (more) "접기" else "더 보기", Modifier.weight(1f)) { more = !more }
        }
    }
}

private fun colorName(c: Int) = listOf("먹색", "파랑", "빨강", "초록", "보라", "주황").getOrNull(PaperColors.palette.indexOf(c))
    ?: listOf("살구", "연두", "하늘", "연노랑", "연보라", "모래").getOrNull(PaperColors.tape.indexOf(c))
    ?: listOf("노랑", "분홍", "연두 형광", "하늘 형광", "살구 형광", "보라 형광").getOrNull(quickColors(InkTool.HIGHLIGHTER).indexOf(c)) ?: "내 색"

/** 이름, 견본, 써 보는 칸이 한 줄에 있다 */
@Composable
private fun TryOut(pen: MyPen) {
    val p = LocalPalette.current
    var tries by remember { mutableStateOf(emptyList<List<Point>>()) }
    var live by remember { mutableStateOf<List<Point>?>(null) }
    Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, p.ln, RoundedCornerShape(12.dp)).semantics { contentDescription = "써 보는 칸" }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(); down.consume()
            fun at(o: Offset) = Point(o.x / density, o.y / density)
            var line = listOf(at(down.position)); live = line
            drag(down.id) { it.consume(); line = line + at(it.position); live = line }
            if (line.size > 1) tries = (tries + listOf(line)).takeLast(12)
            live = null
        }
    }) {
        val written = remember(pen, tries, live) { (tries + listOfNotNull(live?.takeIf { it.size > 1 })).mapIndexed { i, l -> pen.write(l, i) } }
        if (written.isEmpty()) {
            Column(Modifier.align(Alignment.CenterStart).padding(start = 12.dp)) {
                T(pen.label, 14.sp, color = Color(0xff292e36), weight = FontWeight.Bold)
                T("여기에 써 보세요", 11.sp, color = Color(0xff5b6571))
            }
            if (!pen.laser && pen.brush.tool == InkTool.TAPE) TapeSample(pen.brush.cover, pen.brush.color, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).size(144.dp, 28.dp))
            else { val sample = remember(pen) { (word + listOf(wave)).mapIndexed { i, l -> pen.write(l, i) } }
            InkSample(sample, Modifier.align(Alignment.CenterEnd).size(144.dp, 42.dp)) }
        } else {
            InkSample(written, Modifier.matchParentSize())
            Box(Modifier.align(Alignment.CenterEnd)) { TextTap("지우기", Modifier.padding(horizontal = 10.dp)) { tries = emptyList() } }
        }
    }
}

@Composable
private fun KindCard(kind: Kind, on: Boolean, pen: MyPen, settings: InkSettings, modifier: Modifier) {
    val p = LocalPalette.current
    val color = when {
        kind.laser -> 0xffff3b30.toInt()
        !pen.laser && kind.tool == pen.brush.tool -> pen.brush.color
        else -> quickColors(kind.tool).first()
    }
    val sample = remember(kind, color) { MyPen(Brush(kind.tool, color, nib = kind.nib ?: Nib.BALL).let { if (kind.tool == InkTool.PEN) it else it.withMm(4f) }, kind.laser) }
    Column(modifier.height(54.dp).clip(RoundedCornerShape(11.dp)).background(if (on) p.noteB else Color.Transparent)
        .border(if (on) 2.dp else 1.dp, if (on) p.note else p.ln, RoundedCornerShape(11.dp))
        .selectable(on, role = Role.RadioButton) {
            if (kind.laser) settings.change(MyPen(pen.brush, true))
            else settings.change(MyPen(if (kind.tool == InkTool.PEN) settings.withNib(kind.nib!!).copy(tool = InkTool.PEN, color = color, mode = MarkerMode.FIT)
                else Brush(kind.tool, color, sensitivity = if (kind.tool == InkTool.TAPE) 0 else Brush().sensitivity)))
        }.semantics { contentDescription = "펜 종류 ${kind.label}" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(35.dp).padding(start = 1.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.padding(top = 5.dp)) { PenPicture(sample, Color(color), 20.dp, 30.dp) }
            val area = Modifier.weight(1f).height(30.dp)
            when {
                kind.laser -> LaserSample(Color(color), area, .55f)
                kind.tool == InkTool.PEN -> InkSample(remember(sample) { word.mapIndexed { i, l -> sample.write(l, i) } }, area, .55f)
                kind.tool == InkTool.TAPE -> Box(area, Alignment.CenterStart) { TapeSample(if (on) pen.brush.cover else Washi.STRIPE, color, Modifier.fillMaxWidth().padding(end = 3.dp).height(18.dp)) }
                else -> Box(area, Alignment.CenterStart) { Box(Modifier.fillMaxWidth().padding(end = 4.dp).height(11.dp).background(Color(color).copy(alpha = .6f), RoundedCornerShape(3.dp))) }
            }
        }
        T(kind.label, 11.sp, color = if (on) p.note else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
    }
}

/** 자주 쓰는 굵기 셋. 길게 누르면 지금 굵기를 그 자리에 담는다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WidthDots(settings: InkSettings, brush: Brush, save: (Brush) -> Unit) {
    val p = LocalPalette.current
    val kind = brush.kind
    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        settings.presets(kind).forEachIndexed { i, mm ->
            val on = abs(mm - brush.mm) < .001f
            Column(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent)
                .combinedClickable(onLongClickLabel = "지금 굵기 담기", onLongClick = { settings.savePresetWidth(kind, i, brush.mm) }) { save(brush.withMm(mm)) }
                .semantics { contentDescription = "굵기 점 ${i + 1}" }, Arrangement.Center, Alignment.CenterHorizontally) {
                Box(Modifier.height(20.dp), Alignment.Center) { Box(Modifier.size(mmDp(mm, 3f, 20f)).background(if (on) p.note else p.mut, CircleShape)) }
                T("%.2f".format(mm).trimEnd('0').trimEnd('.'), 12.sp, color = if (on) p.note else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun LineStyles(brush: Brush, save: (Brush) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        for ((style, label) in listOf(LineStyle.SOLID to "실선", LineStyle.DOT to "점선", LineStyle.DASH to "파선", LineStyle.WAVE to "물결", LineStyle.DOUBLE to "이중선")) {
            val on = brush.style == style
            Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).tap { save(brush.copy(style = style)) }
                .semantics { contentDescription = "선 모양 $label" }, Alignment.Center) {
                val c = if (on) p.note else p.mut
                Canvas(Modifier.size(42.dp, 12.dp)) {
                    val w = 2.dp.toPx(); val y = center.y
                    when (style) {
                        LineStyle.SOLID -> drawLine(c, Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
                        LineStyle.DOT -> for (i in 0..8) drawCircle(c, w * .55f, Offset(size.width * i / 8f, y))
                        LineStyle.DASH -> for (i in 0..2) drawLine(c, Offset(size.width * (i * .36f), y), Offset(size.width * (i * .36f + .26f), y), w, StrokeCap.Round)
                        LineStyle.WAVE -> { val at = List(41) { k -> Offset(size.width * k / 40f, y + 3.dp.toPx() * sin(k * .47f)) }; at.zipWithNext { a, b -> drawLine(c, a, b, w, StrokeCap.Round) } }
                        LineStyle.DOUBLE -> for (d in listOf(-1, 1)) drawLine(c, Offset(0f, y + d * 2.5.dp.toPx()), Offset(size.width, y + d * 2.5.dp.toPx()), w * .7f, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

/** 필통: 묶음을 고르고 자리를 옮긴다 */
@Composable
internal fun CasePanel(settings: InkSettings) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf(false) }
    name?.let { mode -> NameDialog(if (mode == "new") "새 필통 이름" else "필통 이름", if (mode == "new") "" else settings.cases[settings.caseAt].title, { name = null }) { if (mode == "new") settings.addCase(it) else settings.renameCase(it) } }
    if (delete) kr.ocrnote.ui.ConfirmDelete("${settings.cases[settings.caseAt].title} 필통을 지울까요?", { delete = false }) { delete = false; settings.dropCase() }
    ToolCard(Modifier.width(362.dp)) {
        settings.cases.forEachIndexed { i, case ->
            Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(13.dp)).background(if (i == settings.caseAt) p.noteB else Color.Transparent).tap { settings.openCase(i) }.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                T(case.title, 14.sp, Modifier.width(96.dp), if (i == settings.caseAt) p.note else p.ink, FontWeight.Bold, 1)
                Row(Modifier.fillMaxHeight().padding(top = 16.dp).clipToBounds()) { for (pen in case.pens.take(7)) PenPicture(pen, pen.tint(settings), 26.dp, 39.dp) }
            }
        }
        Line()
        Row(Modifier.fillMaxWidth()) {
            TextTap("새 필통", Modifier.weight(1f), Glyph.ADD, settings.cases.size < 6) { name = "new" }
            TextTap("이름", Modifier.weight(1f)) { name = "edit" }
            TextTap("지우기", Modifier.weight(1f), enabled = settings.cases.size > 1) { delete = true }
        }
        Line()
        T("필통 자리", 13.sp, Modifier.padding(4.dp), p.mut)
        DockChoice(settings) { settings.closePanel() }
    }
}

@Composable
internal fun DockChoice(settings: InkSettings, done: () -> Unit) = Segments(listOf(Dock.TOP to "위", Dock.BOTTOM to "아래", Dock.LEFT to "왼쪽", Dock.RIGHT to "오른쪽", Dock.FLOAT to "띄움"), settings.bar.dock, Modifier.fillMaxWidth(), fill = true) {
    settings.moveBar(settings.bar.copy(dock = it, x = .2f, y = .3f)); done()
}

internal fun MyPen.tint(settings: InkSettings) = Color(if (laser) settings.laserColor.argb else brush.color)
