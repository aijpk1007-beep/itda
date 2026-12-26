package kr.ocrnote.ui.note

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.delay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.data.*

/** 정리하기 화면이 기억하는 것: 지금 폴더, 손에 든 노트와 폴더, 되돌릴 일 */
@Stable
class Tidy(val viewer: Boolean, start: String?, hold: Set<String> = emptySet()) {
    var at by mutableStateOf(start); internal set
    var hold by mutableStateOf(hold); internal set
    internal val done = mutableStateListOf<Pair<ShelfPlan, String?>>()
    internal var say by mutableStateOf<String?>(null)
    internal var find by mutableStateOf<String?>(null)
    /** 막 들어갔으면 1, 나왔으면 -1. 넘어가는 동작에만 쓴다 */
    internal var step = 0
}

/** 놓을 수 있는 자리 */
private data class Spot(val kind: Landing, val id: String?, val level: String? = null)
private enum class Landing { FOLDER, PIN, OUT, UP, WAY, LIST, NOTE, COLUMN }
private class Carry(val ids: List<String>, val from: Spot) { var at by mutableStateOf(Offset.Zero); var way = 0f }
/** 놓으면 일어날 일: 폴더에 넣거나, 형제 폴더의 앞뒤로 간다 */
private data class Aim(val to: String?, val spot: Spot, val side: Int = 0)

@Composable
internal fun Organize(d: Tidy, tree: FolderTree, books: List<Note>, model: NotesModel, pdfs: Set<String>, firsts: Map<String, String>, close: () -> Unit) {
    val p = LocalPalette.current; val viewer = d.viewer; val accent = if (viewer) p.view else p.note; val soft = if (viewer) p.viewB else p.noteB
    val prefs = library(LocalContext.current); val haptic = LocalHapticFeedback.current; val density = LocalDensity.current
    val byId = remember(books) { books.associateBy { it.id } }; val totals = remember(tree, books) { tree.totals(books, viewer) }
    fun titled(n: Note) = n.displayTitle.takeIf { n.plainTitle.isNotBlank() } ?: firsts[n.id] ?: "제목 없음"
    fun inside(id: String?) = books.filter { b -> b.shelf(viewer).let { if (id == null) it !in tree else it == id } }.sortedByDescending { it.updatedAt }
    var recent by remember { mutableStateOf(prefs.recentFolders(viewer)) }
    var sheet by remember { mutableStateOf<String?>(null) }; var menu by remember { mutableStateOf<String?>(null) }; var adding by remember { mutableStateOf<String?>(null) }
    val spots = remember { mutableStateMapOf<Spot, Rect>() }; var drag by remember { mutableStateOf<Carry?>(null) }
    val slide = remember { Animatable(0f) }; val lists = remember { HashMap<String, LazyListState>() }
    fun list(key: String) = lists.getOrPut(key) { LazyListState() }
    // 다른 곳에서 지워진 것은 놓는다
    LaunchedEffect(tree, byId) { if (d.at != null && d.at !in tree) d.at = null; d.hold = d.hold.filterTo(LinkedHashSet()) { it in tree || it in byId } }
    val at = d.at.takeIf { it in tree }; val here = remember(books, tree, at) { inside(at) }

    fun go(id: String?) { if (id == at) return; val deeper = tree.way(id).size - tree.way(at).size; d.at = id; d.say = null; d.step = if (deeper < 0) -1 else 1 }
    fun act(say: String, plan: ShelfPlan, then: () -> Unit = {}) { val was = at; model.shelve(plan) { undo -> d.done.add(undo to was); d.say = say; then() } }
    fun undo() { val (plan, was) = d.done.removeLastOrNull() ?: return; model.shelve(plan) { d.at = was; d.say = null } }
    fun can(id: String, to: String?) = tree[id]?.let { tree.above(id) != to && (to == null || !tree.within(to, id)) } ?: byId[id]?.let { n -> n.shelf(viewer).takeIf { it in tree } != to } ?: false
    fun what(l: Collection<String>): String { val f = l.mapNotNull { tree[it] }; val n = l.size - f.size
        return listOfNotNull(when (f.size) { 0 -> null; 1 -> "'${f[0].plainName}' 폴더"; else -> "폴더 ${f.size}개" }, if (n > 0) "${if (viewer) "문서" else "노트"} ${n}권" else null).joinToString("와 ") }
    fun put(ids: Collection<String>, to: String?) {
        val l = ids.filter { can(it, to) }; if (l.isEmpty()) return; val room = tree.room(to); var k = 0
        val folders = l.mapNotNull { tree[it] }; val notes = l.filter { it !in tree }
        act("${what(l)} → ${tree[to]?.plainName ?: if (notes.isEmpty()) "맨 바깥" else "폴더 없음"}", ShelfPlan(folders.map { it.copy(parentId = to, position = room + k++) }, notes.associateWith { to }, viewer = viewer)) { prefs.usedFolder(viewer, to); recent = prefs.recentFolders(viewer) }
        d.hold = d.hold - l.toSet()
    }
    /** 형제 폴더의 앞이나 뒤에 끼운다 */
    fun insert(id: String, beside: String, after: Boolean) { val f = tree[id] ?: return; val dad = tree.above(beside)
        val row = tree.of(dad).filter { it.id != id }.toMutableList(); row.add(row.indexOfFirst { it.id == beside } + if (after) 1 else 0, f)
        val put = row.mapIndexedNotNull { i, x -> x.copy(parentId = dad, position = i).takeIf { it != x } }; if (put.isNotEmpty()) act("폴더 자리를 바꿨어요", ShelfPlan(put, viewer = viewer)) }
    /** 끌고 있는 것이 놓일 곳 */
    fun aim(g: Carry): Aim? {
        val (spot, box) = spots.entries.filter { it.value.contains(g.at) && it.key.kind != Landing.COLUMN }.minByOrNull { if (it.key.kind == Landing.LIST) 2 else if (it.key.kind == Landing.NOTE) 1 else 0 } ?: return null
        val one = g.ids.singleOrNull()?.takeIf { it in tree }; val h = (g.at.y - box.top) / box.height
        if (spot.kind == Landing.FOLDER && one != null && one != spot.id && !tree.within(spot.id, one) && (h < .28f || h > .72f)) return Aim(spot.id, spot, if (h > .5f) 1 else -1)
        val to = if (spot.kind == Landing.LIST || spot.kind == Landing.NOTE) at else spot.id
        return Aim(to, if (spot.kind == Landing.NOTE) Spot(Landing.LIST, null) else spot).takeIf { g.ids.any { can(it, to) } }
    }
    val drop by remember(tree, byId, at) { derivedStateOf { drag?.let(::aim) } }
    // 폴더 위에 머물면 그 안으로 들어간다. 되돌아가는 단추와 지나온 길도 같다
    val hover by remember(tree, at) { derivedStateOf { drag?.let { g -> spots.entries.firstOrNull { (k, r) -> r.contains(g.at) && k.kind in listOf(Landing.FOLDER, Landing.PIN, Landing.UP, Landing.WAY) }?.key?.takeIf { s -> s.id != at && g.ids.none { s.id != null && it in tree && tree.within(s.id, it) } && (s.kind == Landing.UP || s.kind == Landing.WAY || tree.of(s.id).isNotEmpty()) } } } }
    LaunchedEffect(hover) { val h = hover ?: return@LaunchedEffect; delay(750); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); go(h.id) }
    // 왼쪽 목록이 정말 다른 단계로 바뀔 때만 넘어가는 동작을 보인다
    val level = if (at == null || tree.of(at).isNotEmpty()) at else tree.above(at)
    LaunchedEffect(level) { val way = d.step; d.step = 0; if (way != 0) { slide.snapTo(way.toFloat()); slide.animateTo(0f, tween(180)) } }
    LaunchedEffect(d.say) { if (d.say != null) { delay(5000); d.say = null } }
    val edge = with(density) { 60.dp.toPx() }
    LaunchedEffect(drag != null) { while (drag != null) {
        val o = drag!!.at; spots.entries.firstOrNull { it.key.kind == Landing.COLUMN && it.value.contains(o) }?.let { (k, r) -> val v = if (o.y > r.bottom - edge) 1 else if (o.y < r.top + edge) -1 else 0; if (v != 0) list(k.id ?: "").scrollBy(v * edge / 8) }
        delay(16)
    } }
    BackHandler { when { d.find != null -> d.find = null; at != null -> go(tree.above(at)); else -> close() } }

    @Composable
    fun Modifier.spot(s: Spot): Modifier { DisposableEffect(s) { onDispose { spots.remove(s) } }; return onGloballyPositioned { spots[s] = it.boundsInRoot() } }
    @Composable
    fun Modifier.lit(s: Spot): Modifier { val x = drop?.takeIf { it.spot == s }
        return if (x == null) this else drawWithContent { drawContent(); val w = 2.5.dp.toPx()
            if (x.side == 0) drawRoundRect(accent, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()), androidx.compose.ui.graphics.drawscope.Stroke(w)) else drawLine(accent, Offset(6.dp.toPx(), if (x.side > 0) size.height else 0f), Offset(size.width - 6.dp.toPx(), if (x.side > 0) size.height else 0f), w * 1.4f) } }
    @Composable
    fun folder(f: Folder, spot: Spot, on: Boolean, sub: String) {
        val held = f.id in d.hold || drag?.ids?.contains(f.id) == true
        Row(Modifier.spot(spot).fillMaxWidth().padding(vertical = 1.dp).lit(spot).clip(RoundedCornerShape(12.dp)).background(if (on) soft else Color.Transparent).alpha(if (held) .45f else 1f).tap { go(f.id) }.semantics(mergeDescendants = true) { selected = on; contentDescription = "폴더 ${f.plainName}, $sub" }.heightIn(min = 54.dp).padding(horizontal = 7.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            SmallFolder(f.name, f.tint, 27.dp)
            Column(Modifier.weight(1f)) { T(f.plainName, 14.sp, color = p.ink, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 2); T(sub, 12.sp, color = p.mut, lines = 1) }
            if (tree.of(f.id).isNotEmpty()) Icon(Glyph.RIGHT, 12.dp, p.mut)
        }
    }
    /** 한 단계의 폴더들. [on]은 그 가운데 지금 길에 있는 것이다 */
    @Composable
    fun column(level: String?, on: String?, modifier: Modifier) {
        val key = level ?: ""
        LazyColumn(modifier.spot(Spot(Landing.COLUMN, level)).fillMaxHeight().background(p.sf), list(key), PaddingValues(6.dp, 6.dp, 6.dp, 90.dp)) {
            if (level != null) item("up") { val out = tree.above(level); val to = if (at == level) out else level; val s = Spot(Landing.UP, to, key)
                Row(Modifier.spot(s).lit(s).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).tap { go(to) }.semantics(mergeDescendants = true) { contentDescription = "바깥 폴더로" }.padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.LEFT, 14.dp, accent); T(if (at != level) tree[level]!!.plainName else tree[out]?.plainName ?: "전체", 14.sp, color = accent, weight = FontWeight.Bold, lines = 1) }
            } else {
                item("none") { val s = Spot(Landing.OUT, null)
                    Row(Modifier.spot(s).lit(s).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (at == null) soft else Color.Transparent).tap { go(null) }.semantics(mergeDescendants = true) { selected = at == null }.heightIn(min = 54.dp).padding(horizontal = 7.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Box(Modifier.width(27.dp), Alignment.Center) { Icon(Glyph.PAGES, 20.dp, p.mut) }; Column { T("폴더 없음", 14.sp, weight = if (at == null) FontWeight.Bold else FontWeight.Medium, lines = 2); T("${books.count { it.shelf(viewer) !in tree }}권", 12.sp, color = p.mut, lines = 1) } } }
                val pins = tree.all.filter { it.pinned }
                if (pins.isNotEmpty()) { item("hp") { T("고정", 12.sp, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp), p.mut, FontWeight.Medium) }; items(pins, { "p" + it.id }) { f -> folder(f, Spot(Landing.PIN, f.id), false, tree.path(tree.above(f.id)).ifEmpty { "${totals[f.id] ?: 0}권" }) }; item("hf") { T("폴더", 12.sp, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp), p.mut, FontWeight.Medium) } }
            }
            items(tree.of(level), { it.id }) { f -> folder(f, Spot(Landing.FOLDER, f.id, key), on == f.id, "${totals[f.id] ?: 0}권") }
            item("new") { Row(Modifier.fillMaxWidth().height(52.dp).tap { adding = key }.semantics(mergeDescendants = true) { contentDescription = if (level == null) "새 폴더" else "안에 새 폴더" }.padding(horizontal = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Glyph.ADD, 18.dp, p.ink); T("새 폴더", 14.sp, color = accent, weight = FontWeight.Bold, lines = 1) } }
        }
    }

    var origin by remember { mutableStateOf(Offset.Zero) }
    val grab by rememberUpdatedState { o: Offset -> val s = spots.entries.firstOrNull { (k, r) -> r.contains(o) && k.kind in listOf(Landing.FOLDER, Landing.PIN, Landing.NOTE) }?.key; s?.id?.let { id -> Carry(if (id in d.hold) d.hold.toList() else listOf(id), s).also { it.at = o } } }
    val land by rememberUpdatedState { g: Carry -> val x = aim(g); when { g.way < with(density) { 10.dp.toPx() } -> if (g.from.kind != Landing.NOTE) menu = g.from.id; x == null -> Unit; x.side != 0 -> insert(g.ids.single(), x.to!!, x.side > 0); else -> put(g.ids, x.to) } }
    Box(Modifier.fillMaxSize().background(p.bg).onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTap(Glyph.CLOSE, "정리하기 닫기", box = 48.dp) { close() }; T("정리하기", 19.sp, Modifier.weight(1f).padding(start = 4.dp), weight = FontWeight.Bold, lines = 1)
                IconTap(Glyph.FIND, "폴더와 ${if (viewer) "문서" else "노트"} 찾기", box = 48.dp) { d.find = "" }
                Box(Modifier.alpha(if (d.done.isEmpty()) .3f else 1f)) { IconTap(Glyph.UNDO, "되돌리기", box = 48.dp) { undo() } }
            }
            WayBar(tree, at, "전체", Modifier.fillMaxWidth().padding(horizontal = 8.dp), { sheet = "side" }, { id -> Spot(Landing.WAY, id).let { Modifier.spot(it).lit(it) } }) { go(it) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false); val long = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    var base = Offset.Zero; spots.entries.firstOrNull { it.key.kind == Landing.COLUMN && it.key.id == ALL }?.let { base = it.value.topLeft }
                    val g = grab(base + long.position) ?: return@awaitEachGesture; haptic.performHapticFeedback(HapticFeedbackType.LongPress); drag = g
                    var ok = false
                    try { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.firstOrNull { it.id == down.id } ?: break; e.changes.forEach { it.consume() }; if (!c.pressed) { ok = true; break }; val o = base + c.position; g.way += (o - g.at).getDistance(); g.at = o } } finally { drag = null }
                    if (ok) land(g)
                }
            }.spot(Spot(Landing.COLUMN, ALL))) {
                val broad = maxWidth >= 700.dp
                val left = if (maxWidth < 420.dp) maxWidth * .4f else if (broad) 220.dp else 190.dp
                Row(Modifier.fillMaxSize()) {
                    Row(Modifier.graphicsLayer { translationX = slide.value * 28.dp.toPx(); alpha = 1f - kotlin.math.abs(slide.value) * .7f }) {
                        if (broad && level != null) { key("a" + tree.above(level)) { column(tree.above(level), level, Modifier.width(left)) }; Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln)) }
                        key("b$level") { column(level, at, Modifier.width(left)) }
                    }
                    val s = Spot(Landing.LIST, null)
                    Column(Modifier.weight(1f).fillMaxHeight().spot(s).lit(s)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { T(tree[at]?.plainName ?: "폴더 없음", 16.sp, weight = FontWeight.Bold, lines = 1); T("${if (viewer) "문서" else "노트"} ${here.size}권", 13.sp, color = p.mut, lines = 1) }
                            if (here.isNotEmpty()) { val all = here.all { it.id in d.hold }; Box(Modifier.height(48.dp).tap { d.hold = if (all) d.hold - here.map { it.id }.toSet() else d.hold + here.map { it.id } }.padding(horizontal = 10.dp), Alignment.Center) { T(if (all) "모두 놓기" else "모두", 14.sp, color = accent, weight = FontWeight.Bold, lines = 1) } }
                            if (at != null) IconTap(Glyph.MORE, "폴더 메뉴", box = 48.dp) { menu = at }
                        }
                        if (here.isEmpty()) T(if (at == null) "폴더에 넣지 않은 것이 없어요." else if (tree.of(at).isNotEmpty()) "이 폴더에 바로 든 것은 없어요. 왼쪽에서 더 들어가 보세요." else "비어 있어요. ${if (viewer) "문서" else "노트"}를 눌러 들고 와서 여기에 넣으세요.", 14.sp, Modifier.padding(14.dp), p.mut)
                        LazyColumn(Modifier.fillMaxSize().spot(Spot(Landing.COLUMN, "@$at")), list("@$at"), contentPadding = PaddingValues(bottom = 140.dp)) { items(here, { it.id }) { n ->
                            val on = n.id in d.hold; val spot = Spot(Landing.NOTE, n.id)
                            Row(Modifier.spot(spot).fillMaxWidth().alpha(if (drag?.ids?.contains(n.id) == true) .4f else 1f).background(if (on) soft else Color.Transparent).tap { d.hold = if (on) d.hold - n.id else d.hold + n.id }.semantics(mergeDescendants = true) { selected = on; contentDescription = titled(n) }.heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) accent else Color.Transparent).border(1.2.dp, if (on) accent else p.mut, CircleShape), Alignment.Center) { if (on) Icon(Glyph.OK, 13.dp, p.onAccent, 2.6f) }
                                SmallFace(n, model, n.id in pdfs, Modifier.width(30.dp))
                                Column(Modifier.weight(1f)) { T(titled(n), 15.sp, weight = FontWeight.Medium, lines = 2); T(dayName(dayOf(n.updatedAt), LocalDate.now()), 13.sp, color = p.mut, lines = 1) }
                            }
                        } }
                    }
                }
            }
        }
        // 손에 든 것과 알림
        val held = d.hold.toList()
        if (held.isNotEmpty() || d.say != null) Column(Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 520.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(p.ink).padding(8.dp)) {
            @Composable
            fun act(t: String, strong: Boolean = false, on: Boolean = true, go: () -> Unit) = Box(Modifier.height(46.dp).alpha(if (on) 1f else .4f).clip(RoundedCornerShape(12.dp)).background(if (strong) soft else Color.Transparent).then(if (on) Modifier.tap(onClick = go) else Modifier).padding(horizontal = 13.dp), Alignment.Center) { T(t, 15.sp, color = if (strong) accent else p.bg, weight = FontWeight.Bold, lines = 1) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (held.isNotEmpty()) {
                    val fits = held.any { can(it, at) }
                    Column(Modifier.weight(1f).padding(start = 8.dp)) { T("${what(held)} 들고 있어요", 14.sp, color = p.bg, lines = 2); if (!fits) T("옮길 폴더를 누르세요", 13.sp, color = p.bg.copy(alpha = .75f), lines = 1) }
                    act("취소") { d.hold = emptySet() }
                    if (fits) act(if (at == null && held.any { it !in tree }) "폴더에서 빼기" else if (at == null) "맨 바깥에 놓기" else "여기에 넣기", true) { put(held, at) }
                } else { T(d.say.orEmpty(), 14.sp, Modifier.weight(1f).padding(start = 8.dp), p.bg, lines = 2); if (d.done.isNotEmpty()) act("되돌리기") { undo() } }
            }
            val quick = recent.filter { it in tree && it != at && held.any { h -> can(h, it) } }.take(3)
            if (held.isNotEmpty() && quick.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), Arrangement.spacedBy(6.dp)) { for (id in quick) Box(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, p.bg.copy(alpha = .35f), RoundedCornerShape(12.dp)).tap { put(held, id) }.padding(horizontal = 12.dp), Alignment.Center) { T("${tree.way(id).takeLast(2).joinToString(" › ") { it.plainName }}에 바로 넣기", 14.sp, color = p.bg, lines = 1) } }
        }
        drag?.let { g -> val one = g.ids.singleOrNull()
            Row(Modifier.offset { (g.at - origin).let { IntOffset((it.x - 30.dp.toPx()).toInt(), (it.y - 58.dp.toPx()).toInt()) } }.widthIn(max = 210.dp).shadow(10.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(p.bg).border(1.dp, accent, RoundedCornerShape(12.dp)).padding(horizontal = 11.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                tree[one]?.let { SmallFolder(it.name, it.tint, 24.dp) }; T(one?.let { tree[it]?.plainName ?: byId[it]?.let(::titled) } ?: what(g.ids), 14.sp, weight = FontWeight.Bold, lines = 1) } }
        d.find?.let { q -> Finder(q, { d.find = it }, tree, books, ::titled, viewer, model, pdfs, recent, totals, { d.find = null }) { d.find = null; go(it) } }
    }
    if (sheet == "side") ShelfSheet("옆 폴더", { sheet = null }) { for (f in tree.of(tree.above(at))) FolderRow(f, "${totals[f.id] ?: 0}권", on = f.id == at) { sheet = null; go(f.id) } }
    adding?.let { k -> val dad = k.ifEmpty { null }; NameDialog("폴더 추가", "", { adding = null }) { name -> val f = newFolder(tree, name, dad, viewer); act("'${f.plainName}' 폴더를 만들었어요", ShelfPlan(listOf(f), viewer = viewer)) } }
    tree[menu]?.let { f -> FolderMenu(f, tree, model, inside(f.id), viewer, { say, plan -> act(say, plan) }, null, { d.hold = d.hold + f.id; if (at == f.id) go(tree.above(f.id)) }, { to -> if (at == f.id) go(to) }) { menu = null } }
}
private const val ALL = "*"

/** 폴더와 노트를 이름으로 찾아 그 자리로 간다 */
@Composable
private fun Finder(q: String, change: (String) -> Unit, tree: FolderTree, books: List<Note>, titled: (Note) -> String, viewer: Boolean, model: NotesModel, pdfs: Set<String>, recent: List<String>, totals: Map<String, Int>, close: () -> Unit, go: (String?) -> Unit) {
    val p = LocalPalette.current; val k = q.trim()
    val folders = if (k.isEmpty()) (tree.all.filter { it.pinned } + recent.mapNotNull { tree[it] }).distinctBy { it.id } else tree.search(k).take(30)
    val notes = if (k.isEmpty()) emptyList() else books.filter { titled(it).contains(k, true) }.sortedBy { n -> titled(n).let { if (it.equals(k, true)) 0 else if (it.startsWith(k, true)) 1 else 2 } }.take(30)
    fun where(id: String?) = tree.path(id).ifEmpty { "맨 바깥" }
    Column(Modifier.fillMaxSize().background(p.bg).pointerInput(Unit) { }) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 6.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) { IconTap(Glyph.LEFT, "찾기 닫기", box = 48.dp, onClick = close); FindField(q, "폴더나 ${if (viewer) "문서" else "노트"} 이름", Modifier.weight(1f), change) }
        LazyColumn(contentPadding = PaddingValues(14.dp, 4.dp, 14.dp, 40.dp)) {
            if (folders.isNotEmpty()) item("hf") { T(if (k.isEmpty()) "고정한 폴더와 최근 폴더" else "폴더", 13.sp, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 4.dp), p.mut, FontWeight.Medium) }
            items(folders, { "f" + it.id }) { f -> FolderRow(f, "${where(tree.above(f.id))}, ${totals[f.id] ?: 0}권") { go(f.id) } }
            if (notes.isNotEmpty()) item("hn") { T(if (viewer) "문서" else "노트", 13.sp, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 4.dp), p.mut, FontWeight.Medium) }
            items(notes, { it.id }) { n -> val at = n.shelf(viewer).takeIf { it in tree }
                Row(Modifier.fillMaxWidth().tap { go(at) }.semantics(mergeDescendants = true) { }.heightIn(min = 58.dp).padding(horizontal = 8.dp, vertical = 5.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { SmallFace(n, model, n.id in pdfs, Modifier.width(32.dp)); Column(Modifier.weight(1f)) { T(titled(n), 16.sp, weight = FontWeight.Medium, lines = 1); T(if (at == null) "폴더 없음" else tree.path(at), 13.sp, color = p.mut, lines = 1) } } }
            if (k.isNotEmpty() && folders.isEmpty() && notes.isEmpty()) item("no") { T("찾는 이름이 없어요", 15.sp, Modifier.padding(20.dp), p.mut) }
        }
    }
}
