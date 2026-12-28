package kr.ocrnote.ui.note

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kr.itda.ui.Glyph
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.Point
import kr.ocrnote.core.note.around
import kr.ocrnote.data.Document
import kr.ocrnote.data.Highlight
import kr.ocrnote.data.MARK_NAMES
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.data.Page
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Strength
import kr.ocrnote.data.Stroke
import kr.ocrnote.data.Tint
import kr.ocrnote.data.flatMark
import kr.ocrnote.data.unit
import kr.ocrnote.ui.PaperColors

/** 칠한 곳 하나. 글을 칠한 것과 자유롭게 그은 형광펜이다. 그림에 붙인 스티커메모는 세지 않는다. [mark]가 없으면 그은 획이다 */
internal class Painted(val id: String, val page: Page, val boxes: List<PaperBox>, val color: Int, val mark: Highlight?)

/** 그은 획의 색을 형광펜의 색 번호로 되돌린다 */
private fun colorOf(s: Stroke, own: List<Int>): Int = (own + (0..7)).firstOrNull { c -> Strength.entries.any { k -> Tint.of(c, k).let { Tint.ink(it) == s.color || Tint.line(it) == s.color } } } ?: (s.color or 0xff000000.toInt())
internal fun Sheet.painted(own: List<Int>): List<Painted> = (marks.filter { it.style != MarkStyle.BOX && it.boxes.isNotEmpty() }.map { Painted(it.id, page, it.boxes, Tint.color(it.tint), it) } +
    strokes.filter { it.flatMark }.map { s -> Painted(s.id, page, listOf(kr.ocrnote.core.note.inkBounds(s.points.samples).let { b -> val g = s.width / 2; PaperBox(b.x - g, b.y - g, b.w + 2 * g, b.h + 2 * g) }), colorOf(s, own), null) })

/** 칠한 곳만 보기와 가리고 보기. 보는 모습만 바꾸고 문서와 표시는 그대로 둔다 */
@Stable
internal class MarkLook {
    var only by mutableStateOf(false); private set
    var hide by mutableStateOf(false); private set
    /** 보지 않기로 한 색 */
    var off by mutableStateOf(emptySet<Int>()); private set
    /** 가린 것 가운데 열어 본 것 */
    var shown by mutableStateOf(emptySet<String>()); private set
    /** 마지막에 열어 본 것. 그 곁에만 단추를 보인다 */
    var last by mutableStateOf<String?>(null); private set
    /** 접힌 것 가운데 펴 둔 쪽 */
    var unfolded by mutableStateOf(emptySet<String>()); private set
    val on get() = only || hide
    fun showOnly(v: Boolean) { only = v; unfolded = emptySet() }
    fun cover(v: Boolean) { hide = v; again() }
    fun again() { shown = emptySet(); last = null }
    fun leave() { only = false; hide = false; off = emptySet(); unfolded = emptySet(); again() }
    /** 색을 켜고 끈다. 모두 끄면 볼 것이 없으므로 하나는 남긴다 */
    fun color(c: Int, all: Collection<Int>) { off = if (c in off) off - c else (off + c).let { if (it.containsAll(all)) off else it } }
    fun flip(id: String) { if (id in shown) { shown = shown - id; if (last == id) last = null } else { shown = shown + id; last = id } }
    fun unfold(pages: List<String>) { unfolded = unfolded + pages }
    fun fold(page: String) { unfolded = unfolded - page }
    fun sees(p: Painted) = p.color !in off
    fun covers(p: Painted) = hide && sees(p) && p.id !in shown
    /** 고르지 않은 색은 칠하지 않은 것처럼 보인다 */
    fun trim(s: Sheet, own: List<Int>): Sheet { if (!on || off.isEmpty()) return s; val gone = s.painted(own).filterNot(::sees).mapTo(HashSet()) { it.id }; return if (gone.isEmpty()) s else s.copy(marks = s.marks.filter { it.id !in gone }, layers = s.layers, strokes = s.strokes.filter { it.id !in gone }) }
}

private val Hidden = Color(0xFFB9A3D8)
internal fun DrawScope.cover(boxes: List<PaperBox>, k: Float, u: Float) { for (b in boxes) drawRoundRect(Hidden, Offset(b.x * k - 2 * u, b.y * k - u), Size(b.w * k + 4 * u, b.h * k + 4 * u), CornerRadius(3 * u)) }

@Composable
internal fun chosen(model: NotesModel): Set<String> { val l by remember(model) { model.chosen() }.collectAsStateWithLifecycle(emptyList()); return remember(l) { l.toSet() } }

/** 칠한 글을 복습에 넣거나 뺀다 */
internal fun Reader.review(id: String, on: Boolean, outside: Outside?) { root.reviewAction { it.select(id, on) }; outside?.say?.invoke(if (on) "복습에 넣었어요" else "복습에서 뺐어요", null) { root.reviewAction { it.select(id, !on) } } }

@Composable
private fun ReviewChip(r: Reader, id: String, modifier: Modifier = Modifier) {
    val outside = LocalOutside.current; val on = id in chosen(r.root)
    Box(modifier.height(40.dp).tap(if (on) "복습에서 빼기" else "복습에 넣기") { r.review(id, !on, outside) }, Alignment.Center) {
        T(if (on) "복습에 있음" else "복습에", 13.sp, Modifier.shadow(3.dp, RoundedCornerShape(10.dp)).background(if (on) Color.White else Color(0xFFEEE6F8)).padding(horizontal = 10.dp, vertical = 5.dp), if (on) Color(0xFF59616E) else Color(0xFF6B459C), if (on) FontWeight.Medium else FontWeight.Bold, 1)
    }
}

/** 쪽 위에 가린 것과 마지막에 연 것의 단추 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.Covers(r: Reader, sheet: Sheet, k: Float) {
    val look = r.look; if (!look.hide) return
    val all = remember(sheet.marks, sheet.strokes, r.ownTints) { sheet.painted(r.ownTints) }; val u = sheet.page.unit * k
    Canvas(Modifier.matchParentSize()) { for (x in all) if (look.covers(x)) cover(x.boxes, k, u) }
    val m = all.firstOrNull { it.id == look.last && look.sees(it) }?.mark ?: return
    ReviewChip(r, m.id, Modifier.align(Alignment.TopStart).layout { c, limits ->
        val z = c.measure(limits.copy(minWidth = 0, minHeight = 0)); val b = m.boxes.last(); val low = (b.y + b.h) * k
        layout(0, 0) { z.place(((b.x + b.w) * k - z.width).roundToInt().coerceIn(0, maxOf(0, limits.maxWidth - z.width)), (if (low + z.height > limits.maxHeight) m.boxes.first().y * k - z.height else low).roundToInt()) }
    })
}
/** 가리고 볼 때 칠한 곳을 누르면 열고 다시 누르면 가린다 */
internal fun Reader.uncover(sheet: Sheet, p: Point): Boolean {
    if (!look.hide) return false; val pad = 4 * sheet.page.unit
    val x = sheet.painted(ownTints).lastOrNull { m -> look.sees(m) && m.boxes.any { p.x in it.x - pad..it.x + it.w + pad && p.y in it.y - pad..it.y + it.h + pad } } ?: return false
    look.flip(x.id); return true
}

/** 머리줄 아래의 띠. 켜 두었을 때만 있다 */
@Composable
internal fun LookBand(r: Reader, doc: Document) {
    val p = LocalPalette.current; val look = r.look; if (!look.on) return
    val all = remember(doc.sheets, r.ownTints) { doc.sheets.flatMap { it.painted(r.ownTints) } }; val use = all.filter(look::sees); val open = use.count { it.id in look.shown }
    Row(Modifier.fillMaxWidth().background(p.viewB).heightIn(min = 54.dp).padding(start = 14.dp, end = 4.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(if (look.only) "칠한 곳만" else "가리고 보기", 15.sp, color = p.view, weight = FontWeight.Bold, lines = 1)
            T(if (look.hide) "${use.size}곳 중 ${open}곳 열림" else "${use.size}곳", 13.sp, color = p.ink, lines = 1)
        }
        @Composable fun chip(t: String, on: Boolean?, go: () -> Unit) = Box(Modifier.height(44.dp).then(if (on == null) Modifier.tap(onClick = go) else Modifier.toggleable(on, role = Role.Switch) { go() }), Alignment.Center) { T(t, 14.sp, Modifier.clip(RoundedCornerShape(11.dp)).background(if (on == true) p.view else p.sf).padding(horizontal = 12.dp, vertical = 8.dp), if (on == true) p.onAccent else p.ink, FontWeight.Medium, 1) }
        if (look.hide && open > 0) chip("다시 가리기", null) { look.again() }
        chip("가리기", look.hide) { r.pick = null; look.cover(!look.hide); if (!look.on) r.lookAt() }
        IconTap(Glyph.CLOSE, "칠한 곳 보기 끄기", size = 17.dp, color = p.ink) { r.look { leave() } }
    }
    val colors = remember(all) { all.map { it.color }.distinct() }
    // 한 가지 색뿐이면 고를 것이 없다
    if (colors.size > 1) Row(Modifier.fillMaxWidth().background(p.bg).drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(horizontal = 9.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { for (c in colors) { val on = c !in look.off
            Box(Modifier.size(48.dp).toggleable(on, role = Role.Checkbox) { r.pick = null; look.color(c, colors) }.semantics { contentDescription = "${if (c < 0) "내 색" else MARK_NAMES[c]} 보기" }, Alignment.Center) {
                Box(Modifier.size(32.dp).border(if (on) 2.dp else 1.dp, if (on) p.view else p.ln, CircleShape).padding(5.dp).clip(CircleShape).background(Color(Tint.base(c)).copy(alpha = if (on) 1f else .35f))) } } }
        T("볼 색", 13.5.sp, Modifier.padding(horizontal = 8.dp), p.mut, lines = 1)
    }
}
/** 보던 쪽에 머물면서 보는 모습을 바꾼다 */
internal fun Reader.look(f: MarkLook.() -> Unit) { pick = null; leaveStops(false); look.f(); lookAt() }
internal fun Reader.lookAt() { goal = Reader.Goal(book.current) }

/** 접힌 줄, 펴 둔 쪽, 칠한 것만 모은 쪽 */
private class OnlyRow(val pages: List<Int>, val kind: Int) { val at get() = pages.first() }
private const val FOLD = 0; private const val PAGE = 1; private const val BITS = 2

/** 칠한 쪽은 칠한 조각만, 칠하지 않은 쪽은 접어서 이어 보인다 */
@Composable
internal fun OnlyPages(r: Reader, doc: Document, roomW: Dp, phone: Boolean, hits: Map<String, List<PaperBox>>, taps: PageTaps, top: Dp, mover: (((String, Offset) -> Unit)?) -> Unit, pinch: (((Offset, Float, Offset) -> Unit)?) -> Unit) {
    val look = r.look; val book = r.book; val p = LocalPalette.current; val density = LocalDensity.current
    val all = remember(doc.sheets, look.off, r.ownTints) { doc.sheets.map { s -> s.painted(r.ownTints).filter(look::sees) } }
    val rows = remember(all, look.unfolded) { buildList<OnlyRow> {
        var run = ArrayList<Int>(); fun flush() { if (run.isNotEmpty()) add(OnlyRow(run, FOLD)); run = ArrayList() }
        doc.sheets.forEachIndexed { i, s -> if (s.page.id in look.unfolded) { flush(); add(OnlyRow(listOf(i), PAGE)) } else if (all[i].isNotEmpty()) { flush(); add(OnlyRow(listOf(i), BITS)) } else run += i }; flush()
    } }
    fun row(i: Int) = rows.indexOfFirst { i in it.pages }.coerceAtLeast(0)
    val list = rememberLazyListState(row(book.current)); val across = rememberScrollState(); val width = minOf(roomW - if (phone) 20.dp else 44.dp, 760.dp) * book.zoom; val now by rememberUpdatedState(rows)
    SideEffect {
        r.stepper = { by -> val l = now.filter { it.kind != FOLD }; val i = l.indexOfLast { it.at <= book.current }; (if (i < 0) l.firstOrNull() else l.getOrNull(i + by))?.let { r.go(it.at) } }
        mover { page, by -> list.glide(across, page, by) }
        pinch { center, by, pan -> val old = book.zoom; val next = (old * by).coerceIn(1f, MAX_READ_ZOOM); val k = next / old - 1; book.zoom = next
            across.dispatchRawDelta((across.value + center.x) * k - pan.x); list.dispatchRawDelta((list.firstVisibleItemScrollOffset + maxOf(0f, center.y - list.layoutInfo.beforeContentPadding)) * k - pan.y) }
    }
    DisposableEffect(Unit) { onDispose { r.stepper = null } }
    LaunchedEffect(r.goal, rows) {
        val g = r.goal ?: return@LaunchedEffect; val i = g.index.coerceIn(doc.sheets.indices); val x = rows.getOrNull(row(i))
        // 접힌 쪽의 한 자리로 가려면 그 쪽을 편다
        if (g.at != null && x != null && x.kind != PAGE) { val page = doc.sheets[i].page; val y = g.at * page.height; if (x.kind == FOLD || all[i].none { m -> m.boxes.around().let { y + page.height * .4f > it.y && y < it.y + it.h } }) { look.unfold(listOf(page.id)); return@LaunchedEffect } }
        list.scrollToItem(row(i), if (g.at == null || x?.kind != PAGE) 0 else with(density) { (width * (doc.sheets[i].page.let { it.height / it.width }) * g.at).toPx() }.toInt()); r.goal = null
    }
    LaunchedEffect(list, doc.sheets.size) {
        snapshotFlow { list.layoutInfo.let { l -> val y = l.viewportEndOffset * .42f
            // 보던 쪽이 다 보이면 그대로 둔다
            val same = now.indexOfFirst { book.current in it.pages }; if (l.visibleItemsInfo.any { it.index == same && it.offset >= 0 && it.offset + it.size <= l.viewportEndOffset }) same else l.visibleItemsInfo.minByOrNull { maxOf(it.offset - y, 0f, y - it.offset - it.size) }?.index } }.collectLatest { i ->
            val x = i?.let { now.getOrNull(it) }; if (x == null || r.goal != null) return@collectLatest
            if (book.current !in x.pages) book.current = x.at
            delay(350); r.save(0f)
        }
    }
    Box(Modifier.fillMaxSize().horizontalScroll(across, enabled = !book.pinned)) {
        LazyColumn(Modifier.width(maxOf(width, roomW)).fillMaxHeight().testTag("reader"), list, contentPadding = PaddingValues(start = maxOf(0.dp, (roomW - width) / 2), end = maxOf(0.dp, (roomW - width) / 2), top = top + 10.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(10.dp), userScrollEnabled = !book.pinned) {
            if (all.all { it.isEmpty() }) item { T("이 문서에는 아직 칠한 곳이 없어요.", 14.sp, Modifier.padding(16.dp), p.mut) }
            items(rows, key = { "${it.kind} ${doc.sheets[it.at].page.id}" }) { x ->
                val s = doc.sheets[x.at]
                when (x.kind) {
                    FOLD -> Fold(if (x.pages.size == 1) "${x.at + 1}쪽 접힘" else "${x.at + 1}–${x.pages.last() + 1}쪽 접힘") { r.pick = null; look.unfold(x.pages.map { doc.sheets[it].page.id }) }
                    PAGE -> Column { val turned = r.turn % 180 != 0; ReadPage(r, s, if (turned) width * (s.page.width / s.page.height) else width, hits[s.page.id].orEmpty(), taps); Fold("${x.at + 1}쪽 다시 접기") { r.pick = null; look.fold(s.page.id) } }
                    else -> Bits(r, doc, s, all[x.at], width)
                }
            }
        }
    }
}
@Composable
private fun Fold(t: String, go: () -> Unit) {
    val p = LocalPalette.current; val c = p.mut.copy(alpha = .45f)
    @Composable fun androidx.compose.foundation.layout.RowScope.dash() = Box(Modifier.weight(1f).height(2.dp).drawBehind { drawLine(c, Offset(0f, 1f), Offset(size.width, 1f), 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))) })
    Row(Modifier.fillMaxWidth().height(46.dp).tap(onClick = go).padding(horizontal = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { dash(); T(t, 14.sp, color = p.mut, lines = 1); dash() }
}

/** 한 쪽에서 칠한 조각만. 칠하지 않은 글은 보이지 않게 칠한 모양대로 오린다 */
@Composable
private fun Bits(r: Reader, doc: Document, s: Sheet, all: List<Painted>, width: Dp) {
    val page = s.page; val look = r.look; val dark = r.tone == Tone.DARK; val i = page.position
    LaunchedEffect(page.id) { r.read(page) }
    val title = remember(doc.sheets, i) { doc.sheets.take(i + 1).lastOrNull { !it.page.outline.isNullOrBlank() }?.page?.outline?.lines()?.lastOrNull { it.isNotBlank() }?.trim().orEmpty() }
    val parts = r.parts(page); val inner = width - 32.dp; val pad = 3 * page.unit
    val sheet = remember(s, look.off, r.ownTints) { look.trim(s, r.ownTints) }
    // 두 단짜리 쪽은 한 단의 너비를 기준으로 키운다
    val column = (parts.takeIf { it.size > 1 }?.maxOf { it.w } ?: page.width).coerceAtMost(page.width * .88f); val base = inner / column
    val order = remember(all, parts) { all.sortedWith(compareBy({ m -> parts.indexOfFirst { b -> m.boxes[0].let { it.x + it.w / 2 in b.x..b.x + b.w && it.y + it.h / 2 in b.y..b.y + b.h } } }, { it.boxes[0].y }, { it.boxes[0].x })) }
    Column(Modifier.fillMaxWidth().shadow(2.dp).background(if (dark) Color(0xFF1F1F1F) else PaperColors.sheet).padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
        T("${i + 1}쪽 $title".trim(), 15.sp, Modifier.fillMaxWidth().tap("${i + 1}쪽 펴기") { r.pick = null; look.unfold(listOf(page.id)) }.padding(top = 14.dp), if (dark) Color(0xFFE0E0E0) else Color(0xFF22262F), FontWeight.Bold, 2)
        for (m in order) Column(Modifier.fillMaxWidth()) {
            for (seg in m.boxes.segments()) {
                val b = seg.around(); val v = PaperBox(b.x - pad, b.y - pad, b.w + 2 * pad, b.h + 2 * pad); val k = minOf(base, inner / v.w); val px = with(LocalDensity.current) { k.toPx() }; val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
                val hid = look.covers(m)
                Box(Modifier.size(k * v.w, k * v.h).clipToBounds().semantics { contentDescription = if (hid) "가린 글" else "칠한 글"; stateDescription = if (hid) "" else m.mark?.quote.orEmpty() }.pointerInput(m.id, m.mark) { detectTapGestures {
                    if (r.pick != null) r.pick = null else if (look.hide) look.flip(m.id) else m.mark?.let { h -> spot[0]?.takeIf { it.isAttached }?.let { r.frames[page.id] = it; r.moved++ }; r.choose(h) } } }
                    .drawWithContent { clipPath(Path().apply { for (q in seg) addRoundRect(RoundRect(Rect(Offset((q.x - pad - v.x) * px, (q.y - pad - v.y) * px), Size((q.w + 2 * pad) * px, (q.h + 2 * pad) * px)), CornerRadius(2 * pad * px))) }) { this@drawWithContent.drawContent() } }) {
                    Box(Modifier.wrapContentSize(Alignment.TopStart, true).offset(-k * v.x, -k * v.y).onGloballyPositioned { spot[0] = it }.tone(r.tone)) { CompositionLocalProvider(LocalSharp provides v) { PaperSheet(sheet, r.book, k * page.width, preview = true) } }
                    if (hid) Canvas(Modifier.matchParentSize()) { cover(seg.map { PaperBox(it.x - v.x, it.y - v.y, it.w, it.h) }, px, page.unit * px) }
                }
            }
            if (look.hide && !hidden(look, m) && m.mark != null) ReviewChip(r, m.id, Modifier.align(Alignment.End))
        }
    }
}
private fun hidden(look: MarkLook, m: Painted) = look.covers(m)
/** 다음 단으로 넘어간 글은 따로 놓는다 */
private fun List<PaperBox>.segments(): List<List<PaperBox>> { val out = ArrayList<ArrayList<PaperBox>>(); for (b in this) { val last = out.lastOrNull()?.last(); if (last == null || b.y + b.h < last.y) out += arrayListOf(b) else out.last() += b }; return out }
