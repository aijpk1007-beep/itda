package kr.itda.ui.ieum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Ieum
import kr.itda.core.IeumDesk
import kr.itda.core.KnotKind
import kr.itda.core.Memo
import kr.itda.core.Pan
import kr.itda.core.ThingKind
import kr.itda.core.Tie
import kr.itda.core.TieMap
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Palette
import kr.itda.ui.T
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.Sheet
import kr.itda.core.nearDay
import kr.itda.ui.cal.tieOpener
import kr.itda.ui.cal.tiedTitle
import kr.itda.ui.hold
import kr.itda.ui.home.Next
import kr.itda.ui.reducedMotion
import kr.itda.ui.tap
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** 아무것도 담지 않았고 이름도 붙이지 않은 이음. 이름을 붙였거나 고정했으면 일부러 만든 것이라 여기에 들지 않는다 */
fun Ieum.blank() = !pinned && desk.folders.isEmpty() && desk.items.isEmpty() && things.isEmpty() && map == null && pans.all { it.empty } && Regex("새 (이음|프로젝트)( \\d+)?").matches(name)
private fun day(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun ago(at: Long, today: LocalDate) = day(at).let { if (it == today.minusDays(1)) "어제" else nearDay(it, today) }
private fun made(x: Ieum, today: LocalDate) = ago(x.made, today).let { if (it.endsWith("일") && it != "내일") "${it}에 만듦" else "$it 만듦" }

/** 이음의 첫 화면. 이어 하기, 새로 시작하기, 프로젝트, 이음 지도, 최근에 이은 것. 넓으면 두 칸이다 */
@Composable
internal fun First(i: IeumState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 600.dp; val two = maxWidth >= 760.dp; val p = LocalPalette.current; val empties = i.live.filter { it.blank() }; val shown = (i.live - empties.toSet()).filter { !it.id.startsWith(TRIP) }
    val last = shown.filter { x -> x.things.isNotEmpty() || x.map != null || !x.desk.empty }.maxByOrNull { it.touched }; val rest = shown.filter { it.id != last?.id }
    @Composable
    fun left(links: Boolean) {
        if (last != null) { Head("이어 하기", first = true); Again(i, last, if (wide) 236.dp else 176.dp) }
        Starts(i); TripRow(i)
        if (rest.isNotEmpty() || last == null) Head("프로젝트", rest.size.takeIf { it > 0 }?.toString())
        if (shown.isEmpty() && i.ready) T("아직 프로젝트가 없어요. 문서, 노트, 일정, 메모를 한곳에 모아 보세요.", 15.sp, color = p.mut)
        Grid(rest, if (wide && !two) 3 else 2) { x, m -> Card(i, x, if (wide) 140.dp else 112.dp, m) }
        if (empties.isNotEmpty()) Empties(i, empties)
        if (links) LinksPart(i, false)
        Gathered(i, if (wide && !two) 3 else 2)
    }
    @Composable
    fun right(first: Boolean) { if (first) LinksPart(i, true); Map(i, first && i.s.urls.isEmpty()); Recent(i) }
    @Composable
    fun bin() { if (i.gone.isNotEmpty()) Box(Modifier.padding(top = 18.dp)) { Next("휴지통 ${i.gone.size}", Glyph.TRASH) { i.s.sheet = Sheet.IeumTrash } } }
    if (two) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1.12f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 96.dp)) { left(false); bin() }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 96.dp)) { right(true) }
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 24.dp else 16.dp).padding(bottom = 96.dp)) { left(true); right(false); bin() }
    // 모은 것을 고르면 아래에 할 일이 나온다
    if (i.pick.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(14.dp).shadow(10.dp, RoundedCornerShape(20.dp)).background(p.bg).hold().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        T("${i.pick.size}개", 16.sp, weight = FontWeight.Bold); IconTap(Glyph.CLOSE, "고른 것 풀기", size = 16.dp, box = 40.dp) { i.pick = emptyList() }; IconTap(Glyph.TRASH, "모은 것에서 빼기", size = 18.dp, box = 42.dp) { i.forget(i.pick); i.pick = emptyList() }
        if (i.live.isNotEmpty()) Quiet("있는 판에", soft = true) { val k = i.pick; i.pick = emptyList(); i.s.sheet = Sheet.Into(k) }; Go(null, "새 판으로") { val k = i.pick; i.pick = emptyList(); i.into(i.make().id, k, true) }
    }
}
@Composable
internal fun Head(t: String, sub: String? = null, first: Boolean = false, more: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(top = if (first) 2.dp else 18.dp).height(48.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { T(t, 19.sp, weight = FontWeight.Bold); if (sub != null) T(sub, 14.sp, color = LocalPalette.current.mut, weight = FontWeight.Medium)
    if (more != null) { Spacer(Modifier.weight(1f)); Row(Modifier.height(48.dp).tap(onClick = more).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { T("모두 보기", 14.sp, color = LocalPalette.current.tabs[4], weight = FontWeight.Bold, lines = 1); Icon(Glyph.RIGHT, 15.dp, LocalPalette.current.tabs[4]) } } }
@Composable
private fun <X> Grid(l: List<X>, columns: Int, cell: @Composable (X, Modifier) -> Unit) = Column(Modifier, Arrangement.spacedBy(12.dp)) { l.chunked(columns).forEach { r -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { r.forEach { cell(it, Modifier.weight(1f)) }; repeat(columns - r.size) { Spacer(Modifier.weight(1f)) } } } }

/** 마지막에 하던 이음 */
@Composable
private fun Again(i: IeumState, x: Ieum, high: Dp) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(p.sf).border(1.dp, p.ln, shape)) {
        Box(Modifier.fillMaxWidth().tap("이음 열기") { i.open(x.id) }.semantics { contentDescription = "${x.name} 열기" }) { Look(i, x, Modifier.fillMaxWidth().height(high), .4f) }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 11.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).tap("이음 열기") { i.open(x.id) }) { T(x.name, 18.sp, weight = FontWeight.Bold, lines = 1); T(i.lately(x), 13.5.sp, color = p.mut, lines = 1) }
            IconTap(Glyph.MORE, "${x.name} 더 보기", size = 18.dp, box = 40.dp) { i.s.sheet = Sheet.IeumMenu(x.id) }
            Quiet("책상", soft = true) { i.open(x.id); i.turnDesk(true) }; Go(null, "판") { i.open(x.id); i.turnDesk(false) }
        }
    }
}
/** 새로 시작하는 단추 다섯 */
@Composable
private fun Starts(i: IeumState) {
    val p = LocalPalette.current; val l = listOf<Triple<Glyph, String, () -> Unit>>(Triple(Glyph.ADD, "새 프로젝트") { i.project() }, Triple(Glyph.BRANCH, "새 판") { i.start() }, Triple(Glyph.CALENDAR, "일정에서") { i.start(Source.CAL) }, Triple(Glyph.MARKER, "칠한 글에서") { i.start(Source.VIEW) }, Triple(Glyph.WEB, "인터넷에서") { i.start(Source.NET) })
    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) { l.forEachIndexed { n, (g, t, go) -> Column(Modifier.weight(1f).tap(onClick = go).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(if (n == 0) p.tabs[4] else p.sf).then(if (n == 0) Modifier else Modifier.border(1.dp, p.ln, RoundedCornerShape(18.dp))), Alignment.Center) { Icon(g, 24.dp, if (n == 0) p.onAccent else p.tabs[4]) }
        T(t, 13.sp, Modifier.fillMaxWidth().padding(top = 6.dp), weight = FontWeight.Medium, lines = 2, align = TextAlign.Center) } } }
}
@Composable
private fun Card(i: IeumState, x: Ieum, high: Dp, modifier: Modifier) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(20.dp)
    Column(modifier.clip(shape).background(p.sf).border(1.dp, p.ln, shape).tap("이음 열기") { i.open(x.id) }) {
        Look(i, x, Modifier.fillMaxWidth().height(high), .3f)
        Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(top = 10.dp, bottom = 12.dp)) { Row(Modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { if (x.pinned) Icon(Glyph.UP, 14.dp, p.tabs[4]); T(x.name, 15.5.sp, weight = FontWeight.Bold, lines = 1) }; T(i.holds(x), 12.5.sp, color = p.mut, lines = 1); T(i.lately(x).takeIf { "비어 있어요" !in it } ?: made(x, i.s.today), 12.5.sp, color = p.mut, lines = 1) }
            IconTap(Glyph.MORE, "${x.name} 더 보기", size = 18.dp, box = 42.dp) { i.s.sheet = Sheet.IeumMenu(x.id) } }
    }
}
/** 비어 있는 이음은 한 줄로 접어 둔다. 앱이 저절로 지우지 않는다 */
@Composable
private fun Empties(i: IeumState, l: List<Ieum>) {
    val p = LocalPalette.current; var open by rememberSaveable { mutableStateOf(false) }; val turn by animateFloatAsState(if (open) 180f else 0f, tween(150))
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 52.dp).tap { open = !open }.semantics(mergeDescendants = true) { stateDescription = if (open) "펼침" else "접힘" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { T("비어 있는 이음 ${l.size}개", 15.sp, color = p.mut); Box(Modifier.rotate(turn)) { Icon(Glyph.DOWN, 15.dp, p.mut) } }
    if (open) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.s2).padding(horizontal = 14.dp, vertical = 2.dp)) {
        l.forEach { x -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap("이음 열기") { i.open(x.id) }, verticalAlignment = Alignment.CenterVertically) { T(x.name, 15.sp, Modifier.weight(1f), lines = 1); T(made(x, i.s.today), 13.sp, color = p.mut) }; Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln)) }
        Box(Modifier.heightIn(min = 48.dp).tap { i.trash(l.map { it.id }) }, Alignment.CenterStart) { T("모두 휴지통으로", 14.5.sp, color = p.tabs[4], weight = FontWeight.Bold) }
    }
}
/** 다른 탭에서 보냈지만 아직 어느 판에도 없는 것 */
@Composable
private fun Gathered(i: IeumState, columns: Int) {
    val p = LocalPalette.current; val box = i.waiting; if (box.isEmpty()) return
    Head("모은 것", "아직 어느 판에도 없어요")
    Grid(box, columns) { t, m -> val on = i.pick.any { it.id == t.id }
        Column(m.heightIn(min = 82.dp).clip(RoundedCornerShape(14.dp)).background(if (t.kind == ThingKind.MEMO) p.slip else p.sf).border(if (on) 2.5.dp else 1.dp, if (on) p.tabs[4] else p.ln, RoundedCornerShape(14.dp)).tap { i.flip(t) }.semantics(mergeDescendants = true) { selected = on }.padding(12.dp), Arrangement.spacedBy(6.dp)) {
            if (t.kind == ThingKind.PHOTO || t.kind == ThingKind.CLIP) FilePicture(t, Modifier.fillMaxWidth().height(74.dp).clip(RoundedCornerShape(8.dp))) else glyph(t, i.done(t))?.let { Icon(it, 18.dp, tint(t)) }
            if (t.kind == ThingKind.MEMO) kr.itda.ui.HandText(i.title(t), 21.sp, lines = 2) else T(i.title(t).ifBlank { "사진" }, 14.sp, weight = FontWeight.Medium, lines = 3); i.sub(t).takeIf { it.isNotEmpty() }?.let { T(it, 12.sp, color = p.mut, lines = 1) } } }
}

// ---- 진짜 판 그림

/** 판이 있으면 판의 카드를 그대로 줄여 보이고, 문서만 담았으면 그 첫 쪽을 보인다 */
@Composable
private fun Look(i: IeumState, x: Ieum, modifier: Modifier, /** 이보다 작게 줄이지 않는다. 넘치는 것은 잘린다 */ least: Float) {
    val books = LocalBooks.current; val pan = x.pans.firstOrNull { !it.empty }; val papers = remember(x) { x.papers() }
    if (pan == null && papers.isEmpty()) return Box(modifier.background(LocalPalette.current.desk), Alignment.Center) { Icon(Glyph.BRANCH, 26.dp, Color(0xFFA9B6BA)) }
    // 책상에 담은 문서가 있으면 그 쪽도 함께 보인다. 판에 놓은 쪽은 판에서 보인다
    if (pan == null || (books?.all != null && x.desk.items.isNotEmpty() && papers.any { books.all[it.ref]?.trashed == false })) Faces(i, x, modifier) { m -> if (pan != null) BoardFace(i, x, pan, m, least * .8f) }
    else BoardFace(i, x, pan, modifier, least)
}
@Composable
internal fun BoardFace(i: IeumState, x: Ieum, pan: Pan, modifier: Modifier, least: Float) {
    val measure = rememberTextMeasurer(80); val desk = remember(x.things, i.s.memos) { IeumDesk(x.things, Sizer(i, measure)) }; var near by remember { mutableStateOf(false) }; val p = LocalPalette.current
    // 화면에 들어올 때 비로소 그린다. 프로젝트가 많아도 첫 화면이 가볍다
    BoxWithConstraints(modifier.background(p.desk).clipToBounds().onGloballyPositioned { if (!near && it.boundsInWindow().height > 0) near = true }.clearAndSetSemantics { }) {
        val all = remember(desk, pan) { desk.whole(pan) } ?: return@BoxWithConstraints; if (!near) return@BoxWithConstraints
        val w = maxWidth.value; val h = maxHeight.value; val fit = minOf(w / (all.w + 48), h / (all.h + 48)); val k = fit.coerceIn(least, 1f)
        // 다 담지 못하면 가장 많이 이은 카드를 가운데에 둔다
        val mid = remember(desk, pan) { (pan.seen.maxByOrNull { c -> pan.lines.count { it.first == c || it.second == c } })?.let { desk.room(pan, it)?.mid } }
        fun start(room: Float, from: Float, size: Float, at: Float): Float = if (size * k <= room) (room - size * k) / 2 - from * k else (room / 2 - at * k).coerceIn(room - (from + size + 24) * k, -(from - 24) * k)
        val ox = start(w, all.x, all.w, mid?.x ?: 0f); val oy = start(h, all.y, all.h, mid?.y ?: 0f); val base = LocalDensity.current.density
        val still = reducedMotion(); val go = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { go.animateTo(1f, tween(700, 250, FastOutSlowInEasing)) }
        val rooms = remember(desk, pan) { (pan.groups.keys + pan.seen).mapNotNull { c -> desk.room(pan, c)?.let { c to it } }.toMap() }
        Canvas(Modifier.fillMaxSize()) {
            val u = k * density; fun at(v: Float, o: Float) = v * u + o * density
            pan.groups.keys.forEach { g -> rooms[g]?.let { r -> val o = Offset(at(r.x, ox), at(r.y, oy)); val s = Size(r.w * u, r.h * u); drawRoundRect(p.hueSoft(x[g]?.color ?: 0), o, s, CornerRadius(20 * u)); drawRoundRect(p.hue(x[g]?.color ?: 0).copy(alpha = .5f), o, s, CornerRadius(20 * u), Stroke(1.dp.toPx())) } }
            pan.lines.forEach { (a, b) -> val m = rooms[pan.shown(a)]?.mid; val n = rooms[pan.shown(b)]?.mid; if (m != null && n != null && m != n) { val ax = at(m.x, ox); val ay = at(m.y, oy); val bx = at(n.x, ox); val by = at(n.y, oy); val c = (ax + bx) / 2; val path = Path().apply { moveTo(ax, ay); cubicTo(c, ay, c, by, bx, by) }
                val drawn = if (go.value >= 1f) path else Path().also { q -> PathMeasure().run { setPath(path, false); getSegment(0f, length * go.value, q) } }; drawPath(drawn, Color(0xFF1F7082), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)) } }
        }
        for (g in pan.groups.keys) x[g]?.takeIf { it.text.isNotBlank() }?.let { t -> val r = rooms[g] ?: return@let; CompositionLocalProvider(LocalDensity provides Density(base * k, 1f)) { T(t.text, 17.sp, Modifier.offset((r.x + ox / k + 18).dp, (r.y + oy / k + 13).dp).width((r.w - 24).coerceAtLeast(20f).dp), p.hue(t.color), FontWeight.Bold, 1) } }
        // 보이는 자리에 걸친 카드만 그린다
        for (c in pan.seen) { val t = x[c] ?: continue; val r = rooms[c] ?: continue; val l = r.x * k + ox; val tp = r.y * k + oy; if (l > w || tp > h || l + r.w * k < 0 || tp + r.h * k < 0) continue
            val s = pan.dims[c]?.k ?: 1f; key(c) { Box(Modifier.offset(l.dp, tp.dp)) { CompositionLocalProvider(LocalDensity provides Density(base * k * s, 1f)) { val m = Modifier.size((r.w / s).dp, (r.h / s).dp); if (t.kind == ThingKind.INK) InkPicture(t, Color(0xFF1F2530), m) else ThingCard(i, t, false, false, m) } } } }
    }
}

// ---- 이음 지도와 최근에 이은 것

private fun Palette.knot(k: KnotKind): Color = if (dark) when (k) { KnotKind.NOTE -> Color(0xFFB98558); KnotKind.DOC -> Color(0xFF9379B8); KnotKind.DAY -> Color(0xFF6C9E80); KnotKind.MEMO -> Color(0xFFB59B45) } else when (k) { KnotKind.NOTE -> Color(0xFFF3CFAE); KnotKind.DOC -> Color(0xFFD6C3EE); KnotKind.DAY -> Color(0xFFB9DCC7); KnotKind.MEMO -> Color(0xFFFFE58E) }
@Composable
private fun Map(i: IeumState, first: Boolean) {
    val s = i.s; val p = LocalPalette.current; val books = LocalBooks.current; val made = made(i)
    val goTo = remember(made) { HashMap<String, Tie>() }
    val map = remember(made, s.memos, books?.live, books?.words) {
        val names = LinkedHashMap<String, Pair<KnotKind, String>>(); val ties = ArrayList<Pair<String, String>>(); goTo.clear()
        fun paper(id: String, name: String, doc: Boolean) = "n:$id".also { k -> if (k !in names) names[k] = (if (doc) KnotKind.DOC else KnotKind.NOTE) to (books?.all?.get(id)?.let { books.name(it) } ?: name) }
        fun memo(id: String) = s.memo(id)?.let { m -> "m:$id".also { names[it] = KnotKind.MEMO to m.title.ifBlank { "메모" } } }
        fun title(e: String) = s.event(e)?.name ?: s.todo(e)?.name ?: s.nameOf(e).orEmpty()
        fun one(id: String, name: String, doc: Boolean) = if (id.startsWith(Tie.MEMO)) memo(id.removePrefix(Tie.MEMO)) else if (id.startsWith(Tie.PHOTO) || id.startsWith(Tie.LINK)) null else paper(id, name, doc)
        made.forEach { x -> val a = one(x.noteId, x.name, x.textbook); val b = x.to?.let { one(it.noteId, it.name, it.textbook) } ?: x.eventId?.let { e -> "e:$e".also { names[it] = KnotKind.DAY to title(e); goTo.getOrPut(it) { x } } } ?: x.day?.let { d -> "d:$d".also { names[it] = KnotKind.DAY to nearDay(d, s.today); goTo.getOrPut(it) { x } } }; if (a != null && b != null) ties += a to b }
        s.memos.forEach { m -> val e = m.eventId ?: return@forEach; if (s.nameOf(e) == null) return@forEach; val name = title(e); memo(m.id)?.let { a -> "e:$e".let { names[it] = KnotKind.DAY to name; goTo.getOrPut(it) { Tie("", "", null, 0, "", false, 0, eventId = e) }; ties += a to it } } }
        books?.live.orEmpty().forEach { n -> paper(n.id, n.title, n.id in books!!.texts) }
        TieMap(names, ties)
    }
    if (map.dots.isEmpty()) return
    var at by rememberSaveable { mutableStateOf<String?>(null) }; val sel = map[at] ?: map.dots.first(); val measure = rememberTextMeasurer(24)
    Head("이음 지도", first = first)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (p.dark) p.s2 else Color(0xFFF0F5F5))) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp), Arrangement.spacedBy(13.dp)) { KnotKind.entries.forEach { k -> Row(Modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(p.knot(k))); T(k.label, 12.5.sp, color = p.mut) } } }
        BoxWithConstraints(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 460.dp).fillMaxWidth().aspectRatio(TieMap.W / TieMap.H)) {
            val u = maxWidth / TieMap.W; val back = if (p.dark) p.s2 else Color(0xFFF0F5F5)
            val dim = map.dots.associate { d -> d.id to key(d.id) { animateFloatAsState(if (sel.near.isEmpty() || d.id == sel.id || d.id in sel.near) 1f else .42f, tween(200)) } }
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / TieMap.W
                map.lines.forEach { (a, b) -> val m = map[a]!!; val n = map[b]!!; val on = a == sel.id || b == sel.id; drawLine(if (on) p.tabs[4] else Color(0xFF6AA3AF).copy(alpha = .4f), Offset(m.x * k, m.y * k), Offset(n.x * k, n.y * k), (if (on) 3.5f else 2f) * k, StrokeCap.Round) }
                map.dots.forEach { d -> val o = Offset(d.x * k, d.y * k); val f = dim.getValue(d.id).value; drawCircle(back, (d.r + 1.5f) * k, o)
                    if (d.near.isEmpty()) { drawCircle(p.bg, d.r * k, o); drawCircle(if (d.id == sel.id) p.tabs[4] else p.mut, d.r * k, o, style = Stroke((if (d.id == sel.id) 3f else 2f) * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * k, 4 * k)))) } else { drawCircle(p.knot(d.kind), d.r * k, o, alpha = f); if (d.id == sel.id) drawCircle(p.tabs[4], d.r * k, o, style = Stroke(3.5f * k)) }
                    val t = measure.measure(i.brief(d.name, 9), TextStyle(p.ink, 12.5.sp, FontWeight.Medium), maxLines = 1); val lo = Offset((o.x - t.size.width / 2).coerceIn(4f, size.width - t.size.width - 4), o.y + (d.r + 3) * k); drawText(t, back, lo, drawStyle = Stroke(4 * k, join = androidx.compose.ui.graphics.StrokeJoin.Round)); drawText(t, p.ink, lo, alpha = .35f + f * .65f, drawStyle = Fill) }
            }
            map.dots.forEach { d -> Box(Modifier.offset(u * d.x - 28.dp, u * d.y - 26.dp).size(56.dp).tap { at = d.id }.semantics { selected = d.id == sel.id; contentDescription = "${d.name}, ${d.kind.label}, 이어진 것 ${d.near.size}개" }) }
        }
        val (kind, id) = sel.id.split(":", limit = 2); val open = tieOpener(s); val whole = map.dots.associate { it.id to it.name }
        Row(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.sf).heightIn(min = 68.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).then(if (kind == "n" && sel.near.isNotEmpty()) Modifier.tap("이은 것 모두 보기") { s.sheet = Sheet.Knots(id, sel.kind == KnotKind.DOC) } else Modifier)) { T(sel.name, 16.sp, weight = FontWeight.Bold, lines = 2); T(if (sel.near.isEmpty()) "아직 이은 것이 없어요" else sel.near.joinToString(", ") { whole.getValue(it) }, 13.5.sp, color = p.mut, lines = 2) }
            fun tie() = Tie(UUID.randomUUID().toString(), id, null, 0, sel.name, sel.kind == KnotKind.DOC, System.currentTimeMillis())
            if (sel.near.isEmpty() && kind == "n") Quiet("잇기", soft = true) { s.sheet = Sheet.PlaceBook(listOf(tie())) }
            Quiet("열기", soft = sel.near.isNotEmpty()) { when (kind) { "n" -> open(tie()); "m" -> s.sheet = Sheet.MemoEdit(id); else -> goTo[sel.id]?.let(s::goTo) } }
        }
    }
}
/** 지금도 양쪽이 다 있는 이음. 최근 것이 앞이다 */
@Composable
private fun made(i: IeumState): List<Tie> { val s = i.s; val books = LocalBooks.current; return remember(s.links, s.memos, s.events, s.todos, books?.all) { s.links.filter { books?.lost(it) != true && (it.memoId == null || s.memo(it.memoId) != null) && (it.linkId == null || s.url(it.linkId) != null) && (it.eventId == null || s.nameOf(it.eventId) != null) }.sortedByDescending { it.order } } }
@Composable
private fun Recent(i: IeumState) {
    val s = i.s; val p = LocalPalette.current; val l = made(i).distinctBy { listOf(it.noteId, it.pageId, it.area, it.eventId, it.day, it.to) }; if (l.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }; val open = tieOpener(s)
    Head("최근에 이은 것")
    l.take(if (all) 12 else 4).forEach { x -> key(x.id) { val (g, back, ink) = when { x.memoId != null -> Triple(Glyph.MEMO, p.slip, p.slipMut); x.photo -> Triple(Glyph.PICTURE, p.homeB, p.home); x.linkId != null -> Triple(Glyph.WEB, p.tabsB[4], p.tabs[4]); x.textbook -> Triple(Glyph.BOOK, p.viewB, p.view); else -> Triple(Glyph.PEN, p.noteB, p.note) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).tap { x.memoId?.let { s.sheet = Sheet.MemoEdit(it) } ?: open(x) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(back), Alignment.Center) { Icon(g, 22.dp, ink) }
            Column(Modifier.weight(1f)) { T(tiedTitle(x).ifBlank { "메모" }, 15.5.sp, weight = FontWeight.Bold, lines = 1); T("${s.placeName(x)}에 이음", 13.5.sp, color = p.mut, lines = 1) }
            T(ago(x.order, s.today), 13.sp, color = p.mut) } } }
    if (!all && l.size > 4) Next("${minOf(l.size, 12)}개까지 보기", Glyph.DOWN) { all = true }
}
