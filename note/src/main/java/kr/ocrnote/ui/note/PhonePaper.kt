package kr.ocrnote.ui.note

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.*
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Sheet

/** 종이가 끝나는 곳이 보이게 남기는 자리 */
internal val PAPER_END = 30.dp
/** 펜을 뗀 자리(쪽 좌표) */
internal class PenUp(val pageId: String, val x: Float, val y: Float)

/** 휴대폰에서 크게 놓고 쓰는 종이. 노트와 Viewer가 함께 쓴다 */
internal class PhonePaper {
    /** 화면에 있는 쪽들의 자리(창 기준). 화면 밖으로 나가도 잘리지 않은 자리다 */
    val frames = mutableStateMapOf<String, Rect>()
    /** 한 점을 그대로 두고 키우면서 [Offset]만큼 민다. 손가락으로 벌리는 것과 같은 길이다 */
    var pinch: ((Offset, Float, Offset) -> Unit)? = null
    var moving by mutableStateOf(false)
    /** 펜을 쥐어서 저절로 커졌다 */
    var auto = false
}

/** 쓰는 크기를 처음 정할 때의 배율. A4와 PDF는 두 배, 줄이 넓은 휴대폰 종이는 그대로다 */
internal fun NotesModel.penZoom(sheet: Sheet): Float = views.getFloat("${sheet.page.noteId}.pen", if (gapOf(sheet.page.paperData) != null) 1f else views.getFloat("big", 2f))

/**
 * 종이 위에 얹는 것: 배율 단추, 다음 줄, 종이 끝, 다음 줄 자리.
 * [pen]이 참이면 쓰는 크기, 거짓이면 읽는 크기로 간다. null이면 그대로 둔다
 */
@Composable
internal fun BoxScope.PhonePaperLayer(model: NotesModel, pen: Boolean?, top: Dp = 0.dp, bottom: Dp = 0.dp, always: Boolean = true) {
    val paper = model.phonePaper; val doc = model.document ?: return; val id = doc.note.id
    val density = LocalDensity.current; val scope = rememberCoroutineScope()
    var origin by remember { mutableStateOf(Offset.Zero) }; var size by remember { mutableStateOf(IntSize.Zero) }
    val job = remember { arrayOfNulls<Job>(1) }
    var caret by remember { mutableStateOf<Triple<String, Offset, Float>?>(null) }; val glow = remember { Animatable(0f) }
    fun sheet() = model.document?.sheets?.getOrNull(model.current)
    fun frame(pageId: String): Rect? = paper.frames[pageId]?.translate(-origin.x, -origin.y)
    fun boxes(s: Sheet) = s.strokes.filter { it.layerId == s.activeId && it.tool != InkTool.TAPE && it.points.samples.isNotEmpty() }.sortedBy { it.z }.takeLast(80).map { k -> val p = k.points.samples; InkBox(k.id, p.minOf { it.x }, p.minOf { it.y }, p.maxOf { it.x }, p.maxOf { it.y }) }
    fun rules(s: Sheet) = if (s.page.pdfId != null) emptyList() else Handwriting.rules(Stationery.valueOf(s.page.paper.name), s.page.width, s.page.height, gapOf(s.page.paperData) ?: LINE)
    fun rule(s: Sheet) = rules(s).zipWithNext { a, b -> b - a }.firstOrNull() ?: gapOf(s.page.paperData) ?: if (s.page.pdfId != null) 25f * s.page.width / PAGE_WIDTH else LINE

    /** [by]만큼 민다. 음수면 종이가 왼쪽이나 위로 간다 */
    suspend fun glide(by: Offset, ms: Int = 300) { var was = 0f
        animate(0f, 1f, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { v, _ -> paper.pinch?.invoke(Offset.Zero, 1f, by * (v - was)); was = v } }
    fun run(block: suspend () -> Unit) { job[0]?.cancel(); job[0] = scope.launch { paper.moving = true; try { block() } finally { paper.moving = false } } }
    /** 마지막에 쓴 곳, 없으면 보이는 위쪽을 기준으로 키운다 */
    suspend fun zoomTo(to: Float, ms: Int = 280) {
        val s = sheet() ?: return; model.wholePage = false
        val row = lastRow(boxes(s), rule(s)); val f = frame(s.page.id); val k = f?.let { it.width / s.page.width }
        val y = if (row != null && f != null && k != null) (f.top + row.bottom * k).takeIf { it in 0f..size.height.toFloat() } else null
        val from = model.zoom; if (abs(from - to) < .005f) return
        // 도구 줄에 가려진 곳이 아니라 보이는 맨 위를 붙잡는다
        var was = from; val hold = y ?: with(density) { top.toPx() }
        if (ms == 0) paper.pinch?.invoke(Offset(0f, hold), to / from, Offset.Zero)
        else animate(0f, 1f, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { v, _ -> val z = from * (to / from).pow(v); paper.pinch?.invoke(Offset(0f, hold), z / was, Offset.Zero); was = z }
        model.zoom = to; repeat(2) { withFrameNanos { } }
        // 쓰던 줄이 화면에 들어오게 한다
        val g = frame(s.page.id) ?: return; val n = g.width / s.page.width
        if (to > 1.01f && row != null && y != null) {
            val x = g.left + (row.left - 16f).coerceAtLeast(0f) * n; val dy = (g.top + row.bottom * n).let { b -> if (b > size.height * .6f) size.height * .6f - b else 0f }
            glide(Offset(if (row.left > 40f) with(density) { 8.dp.toPx() } - x else 0f, dy), 200)
        }
    }
    fun nextRow(): Pair<Sheet, Offset>? { val s = sheet() ?: return null; val r = lastRow(boxes(s), rule(s)) ?: return null; val y = nextLine(r, rule(s), rules(s).isNotEmpty()); return if (y < s.page.height) s to Offset(r.left, y) else null }
    fun goNext() { val (s, at) = nextRow() ?: return; val f = frame(s.page.id) ?: return; val k = f.width / s.page.width; val r = lastRow(boxes(s), rule(s))!!
        val was = f.top + (at.y - rule(s) * maxOf(1, ((r.bottom - r.top) / rule(s) + .15f).roundToInt())) * k
        val dx = if (model.zoom <= 1.01f) 0f else maxOf(0f, size.width * .08f - (f.left + at.x * k)).coerceAtMost(maxOf(0f, with(density) { 8.dp.toPx() } - f.left))
        caret = Triple(s.page.id, at, rule(s))
        run { scope.launch { glow.snapTo(1f); delay(1400); glow.animateTo(0f, tween(500)); caret = null }; glide(Offset(dx, minOf(0f, was - (f.top + at.y * k)))) }
    }

    // 펜을 쥐면 쓰는 크기, 놓으면 읽는 크기
    var begun by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id, pen) {
        val first = !begun; begun = true; if (pen == null || paper.pinch == null && !first) return@LaunchedEffect
        var n = 0; while (sheet()?.let { paper.frames[it.page.id] } == null && n++ < 30) withFrameNanos { }
        val s = sheet() ?: return@LaunchedEffect
        val to = if (pen) (if (model.zoom > 1.01f && !first) return@LaunchedEffect else maxOf(model.penZoom(s), if (first) model.zoom else 1f)) else if (first || paper.auto) 1f else return@LaunchedEffect
        paper.auto = pen && to > 1.01f
        if (abs(model.zoom - to) > .01f) run { zoomTo(to, if (first) 0 else 280) }
    }
    // 손가락으로 바꾼 크기도 이 노트의 쓰는 크기가 된다
    val writing by rememberUpdatedState(pen == true)
    LaunchedEffect(id) { snapshotFlow { model.zoom }.collectLatest { z -> delay(600); if (writing && z > 1.01f && sheet()?.let { it.page.noteId == id && abs(model.penZoom(it) - z) > .01f } == true) model.views.edit().putFloat("$id.pen", z).apply() } }
    // 오른쪽 끝까지 쓰면 종이가 따라온다
    val up = model.penUp
    LaunchedEffect(up, model.penDown) {
        if (model.penDown) { if (job[0]?.isActive == true) job[0]?.cancel(); return@LaunchedEffect }
        if (up == null || !model.follow || model.zoom <= 1.01f) return@LaunchedEffect
        delay(420)
        if (model.penUp !== up) return@LaunchedEffect
        val s = model.document?.sheets?.find { it.page.id == up.pageId } ?: return@LaunchedEffect; val f = frame(up.pageId) ?: return@LaunchedEffect
        val by = paperShift(f.left + up.x * f.width / s.page.width, f.right, size.width.toFloat(), with(density) { PAPER_END.toPx() })
        model.penUp = null
        if (by > 1f) run { glide(Offset(-by, 0f), 320) }
    }

    val p = LocalPalette.current; val brown = p.note
    // 종이 끝: 끝이 보일 때만 진한 줄과 바깥쪽 그늘이 있다. 더 이어지면 아무 표시도 없다
    Canvas(Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot(); size = it.size }) {
        if (model.zoom > 1.01f) for ((pageId, r) in paper.frames) {
            if (doc.sheets.none { it.page.id == pageId }) continue
            val f = r.translate(-origin.x, -origin.y); if (f.bottom < 0 || f.top > this.size.height) continue
            val shade = 18.dp.toPx(); val line = 2.dp.toPx(); val dark = if (p.dark) Color(0xAA000000) else Color(0x555A3A1C)
            val t = maxOf(0f, f.top); val b = minOf(f.bottom, this.size.height); val l = maxOf(0f, f.left); val e = minOf(f.right, this.size.width)
            if (f.right < this.size.width) { drawRect(Brush.horizontalGradient(listOf(dark, Color.Transparent), f.right, f.right + shade), Offset(f.right, t), Size(shade, b - t)); drawLine(brown, Offset(f.right, t), Offset(f.right, b), line) }
            if (f.bottom < this.size.height) { val h = minOf(shade, 12.dp.toPx()); drawRect(Brush.verticalGradient(listOf(dark, Color.Transparent), f.bottom, f.bottom + h), Offset(l, f.bottom), Size(e - l, h)); drawLine(brown, Offset(l, f.bottom), Offset(e, f.bottom), line) }
        }
        caret?.let { (page, at, gap) -> frame(page)?.let { f -> val k = f.width / (doc.sheets.find { it.page.id == page }?.page?.width ?: return@let); val o = Offset(f.left + at.x * k, f.top + at.y * k); drawLine(brown.copy(alpha = glow.value), o.copy(y = o.y - gap * .8f * k), o, 2.dp.toPx()) } }
    }
    var menu by remember { mutableStateOf(false) }
    // 쓰는 동안에는 숨는다. 획 사이에 바로 나오면 그 자리에 이어 쓰는 획을 단추가 가로챈다
    var writes by remember(id) { mutableStateOf(false) }; var rests by remember(id) { mutableStateOf(true) }
    val count = remember(id) { model.penCount }
    LaunchedEffect(model.penDown, model.penCount) { if (model.penDown || model.penCount != count) { writes = true; rests = false }; if (!model.penDown) { delay(700); rests = true; delay(900); writes = false } }
    if (!model.penDown && !writes && model.tables.on == null && (always || pen == true || model.zoom > 1.01f)) SizePill(model, Modifier.align(Alignment.TopEnd).padding(top = top + 10.dp, end = 10.dp), menu, { menu = it }, { z -> val s = sheet(); s?.let { rule(it) * (frame(it.page.id)?.width ?: 0f) / it.page.width / model.zoom * z / density.density * 25.4f / 160 } ?: 0f }) { z ->
        val s = sheet() ?: return@SizePill
        val to = z ?: if (model.zoom > 1.01f) 1f else maxOf(model.penZoom(s), if (gapOf(s.page.paperData) != null) 1.5f else 1f).let { if (it <= 1.02f) 2f else it }
        if (z != null && pen == true) model.views.edit().putFloat("$id.pen", z).apply()
        paper.auto = false; run { zoomTo(to) }
    }
    val next = remember(doc, model.current) { nextRow() }
    if (pen == true && !model.penDown && rests && !model.ink.lasso && next != null && !menu && model.picked == null && model.selected == null && model.tables.on == null)
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottom + 14.dp).height(48.dp).shadow(4.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(16.dp)).tap("다음 줄") { goNext() }.semantics(mergeDescendants = true) { contentDescription = "다음 줄로" }.padding(horizontal = 14.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.RETURN, 18.dp, p.note); T("다음 줄", 14.sp, weight = androidx.compose.ui.text.font.FontWeight.Medium, lines = 1) }
}

/** 지금 배율과, 전체 너비와 쓰는 크기를 오가는 단추. 쓰는 동안에는 숨고 가만히 두면 옅어진다 */
@Composable
private fun SizePill(model: NotesModel, modifier: Modifier, menu: Boolean, open: (Boolean) -> Unit, gap: (Float) -> Float, go: (Float?) -> Unit) {
    val p = LocalPalette.current; val z = model.zoom; var fresh by remember { mutableStateOf(true) }
    LaunchedEffect(z, menu) { fresh = true; delay(2200); fresh = menu }
    val see by animateFloatAsState(if (fresh || menu) 1f else .55f, tween(300), label = "pill")
    val shape = RoundedCornerShape(14.dp)
    Column(modifier, Arrangement.spacedBy(6.dp), Alignment.End) {
        Row(Modifier.alpha(see).shadow(if (fresh) 3.dp else 0.dp, shape).clip(shape).background(p.sf).border(1.dp, p.ln, shape).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.height(48.dp).widthIn(min = 64.dp).tap("배율 고르기") { open(!menu) }.semantics(mergeDescendants = true) { contentDescription = "배율 ${(z * 100).roundToInt()}%" }.padding(horizontal = 10.dp), Alignment.Center) { T("${(z * 100).roundToInt()}%", 14.sp, weight = androidx.compose.ui.text.font.FontWeight.Bold, lines = 1) }
            Box(Modifier.width(1.dp).height(22.dp).background(p.ln))
            val whole = z <= 1.01f
            Box(Modifier.size(48.dp).tap { open(false); go(null) }.semantics { contentDescription = if (whole) "쓰는 크기로" else "전체 너비로" }, Alignment.Center) { Icon(if (whole) Glyph.ENLARGE else Glyph.FITWIDE, 20.dp, p.ink) }
        }
        if (menu) Column(Modifier.width(196.dp).shadow(8.dp, shape).clip(shape).background(p.bg).padding(6.dp)) {
            for (v in listOf(1f, 1.5f, 2f, 2.5f, 3f)) { val on = abs(v - z) < .02f
                Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(10.dp)).background(if (on) p.noteB else Color.Transparent).tap { open(false); go(v) }.semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("${(v * 100).roundToInt()}%", 15.sp, Modifier.weight(1f), weight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium, lines = 1)
                    T(if (v == 1f) "전체 너비" else "줄 간격 %.1fmm".format(gap(v)).replace(".0mm", "mm"), 12.sp, color = p.mut, lines = 1)
                } }
            Toggle("종이 따라오기", null, model.follow) { model.follow(it) }
        }
    }
}
