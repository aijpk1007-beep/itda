package kr.ocrnote.ui.note

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap
import kr.ocrnote.core.note.naturalNames
import kr.ocrnote.data.*

// 책장에서 고르고, 별을 누르고, 끌어 옮기고, 파일트리로 찾아가는 것. Note와 Viewer가 똑같이 쓴다

/** 끌고 있는 것 */
internal class Haul(val lead: Note, val ids: Set<String>, val at: Offset)

@Stable
internal class ShelfHand {
    /** 고르는 중이 아니면 null */
    var picked by mutableStateOf<Set<String>?>(null)
    var drag by mutableStateOf<Haul?>(null)
    /** 폴더가 놓인 자리 */
    val spots = mutableStateMapOf<String, Rect>()
    /** 꾹 누르고 있다. 뗄 때 책이 함께 열리지 않게 한다 */
    var held = false
    /** 더보기를 연 것 */
    var menu by mutableStateOf<Note?>(null)
    var moving by mutableStateOf(false)
    var throwing by mutableStateOf(false)
    /** 지금 보이는 차례 */
    internal var rows: List<String> = emptyList()
    /** 동그라미를 훑는 손가락 자리 */
    internal var sweep by mutableStateOf<Offset?>(null)
    internal var ring = false
    private var from = ""; private var base = emptySet<String>(); private var put = true
    fun tap(id: String) { picked = picked?.let { if (id in it) it - id else it + id } }
    fun over(ok: (String) -> Boolean) = drag?.let { d -> spots.entries.firstOrNull { (k, r) -> r.contains(d.at) && ok(k) }?.key }
    internal fun begin(id: String) { from = id; base = picked.orEmpty(); put = id !in base }
    /** 훑기 시작한 것부터 여기까지 고른다. 되돌아오면 그만큼 풀린다 */
    internal fun reach(id: String) { val a = rows.indexOf(from); val b = rows.indexOf(id); if (a < 0 || b < 0) return; val l = rows.subList(minOf(a, b), maxOf(a, b) + 1).toSet(); picked = if (put) base + l else base - l }
    fun reset() { picked = null; drag = null; menu = null; moving = false; throwing = false; held = false; sweep = null }
}

/** 꾹 누르면 고르기가 시작된다. 누른 채 움직이면 폴더로 끈다. [many]면 고른 것을 모두 함께 끈다 */
@Composable
internal fun Modifier.shelfHold(hand: ShelfHand, note: Note, many: Boolean, still: Boolean, drop: (Set<String>, Offset) -> Unit): Modifier {
    var at by remember { mutableStateOf(Offset.Zero) }; val haptic = LocalHapticFeedback.current
    val now by rememberUpdatedState(note); val go by rememberUpdatedState(drop); val all by rememberUpdatedState(many)
    return this.onGloballyPositioned { at = it.positionInRoot() }.pointerInput(note.id, still) {
        var way = 0f; var spot = Offset.Zero; var skip = false
        detectDragGesturesAfterLongPress({ o ->
            skip = hand.ring; if (skip) return@detectDragGesturesAfterLongPress
            way = 0f; spot = at + o; hand.held = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress); hand.picked = hand.picked.orEmpty() + now.id
        }, { val d = hand.drag; hand.drag = null; hand.held = false; if (d != null) go(d.ids, d.at) }, { hand.drag = null; hand.held = false }) { c, o ->
            if (skip) return@detectDragGesturesAfterLongPress
            c.consume(); way += o.getDistance(); spot += o; val l = hand.picked.orEmpty()
            if (!still && (hand.drag != null || way >= 12.dp.toPx()) && (all || l.size <= 1)) hand.drag = Haul(now, l, spot)
        }
    }.semantics { onLongClick("고르기") { hand.picked = hand.picked.orEmpty() + now.id; true } }
}

/** 고르는 중에 동그라미를 누른 채 훑으면 지나간 것이 모두 골라진다. 위아래 끝에서는 저절로 밀린다 */
@Composable
internal fun Modifier.shelfSweep(hand: ShelfHand, grid: LazyGridState, list: Boolean, side: Dp = 20.dp): Modifier {
    var tall by remember { mutableIntStateOf(0) }; val edge = with(LocalDensity.current) { 56.dp.toPx() }; val left = with(LocalDensity.current) { side.toPx() }
    fun hit(o: Offset): Pair<String, Offset>? { val i = grid.layoutInfo; val y = o.y - i.beforeContentPadding; val x = o.x - left
        return i.visibleItemsInfo.firstOrNull { it.key in hand.rows && x >= it.offset.x && x < it.offset.x + it.size.width && y >= it.offset.y && y < it.offset.y + it.size.height }?.let { it.key as String to Offset(x - it.offset.x, y - it.offset.y) } }
    LaunchedEffect(hand.sweep != null) {
        while (hand.sweep != null) { val o = hand.sweep ?: break; val go = if (o.y < edge) -1 else if (o.y > tall - edge * 2) 1 else 0; if (go != 0 && grid.scrollBy(go * edge / 5) != 0f) hit(o)?.let { hand.reach(it.first) }; delay(16) }
    }
    return this.onGloballyPositioned { tall = it.size.height }.pointerInput(list) {
        awaitEachGesture {
            val down = awaitFirstDown(false, PointerEventPass.Initial); hand.ring = false
            if (hand.picked == null) return@awaitEachGesture
            val (id, at) = hit(down.position) ?: return@awaitEachGesture
            if (at.x > 46.dp.toPx() || !list && at.y > 46.dp.toPx()) return@awaitEachGesture
            hand.ring = true; hand.begin(id); var on = false
            try { while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) { if (on) c.consume(); break }
                if (!on && (c.position - down.position).getDistance() > viewConfiguration.touchSlop) on = true
                if (on) { c.consume(); hand.sweep = c.position; hit(c.position)?.let { hand.reach(it.first) } }
            } } finally { hand.sweep = null; hand.ring = false }
        }
    }
}

@Composable
internal fun ShelfTick(on: Boolean, accent: Color, size: Dp = 24.dp) { val p = LocalPalette.current
    Box(Modifier.size(size).clip(CircleShape).background(if (on) accent else p.sf.copy(alpha = .9f)).border(1.5.dp, if (on) accent else p.mut, CircleShape), Alignment.Center) { if (on) Icon(Glyph.OK, 15.dp, p.onAccent, 2.4f) } }

private val star by lazy { PathParser().parsePathString(Glyph.STAR.d).toPath() }
private val gold = Color(0xFFF7C325); private val goldLine = Color(0xFFE0A100)
/** 별. 켜지면 노랗게 찬다 */
@Composable
internal fun StarMark(on: Boolean, size: Dp = 21.dp, off: Color = LocalPalette.current.mut) = Box(Modifier.size(size).drawBehind { scale(this.size.width / 24f, Offset.Zero) { if (on) drawPath(star, gold); drawPath(star, if (on) goldLine else off, style = Stroke(1.8f, join = StrokeJoin.Round)) } })

/** 누르면 바로 즐겨찾기에 들어가고 빠진다. [round]면 표지 위라서 흰 동그라미를 깐다 */
@Composable
internal fun StarTap(note: Note, round: Boolean, modifier: Modifier = Modifier, set: (Boolean) -> Unit) = Box(modifier.size(46.dp, 48.dp).toggleable(note.favorite, remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Checkbox, onValueChange = set).semantics { contentDescription = "${note.displayTitle} 즐겨찾기" }, Alignment.Center) {
    if (round) Box(Modifier.size(30.dp).shadow(1.dp, CircleShape).background(LocalPalette.current.sf.copy(alpha = .94f), CircleShape), Alignment.Center) { StarMark(note.favorite, 19.dp) } else StarMark(note.favorite)
}

/** 표지 위의 동그라미와 별 */
@Composable
internal fun BoxScope.CoverMarks(hand: ShelfHand, note: Note, accent: Color, set: ((Boolean) -> Unit)?) {
    hand.picked?.let { Box(Modifier.align(Alignment.TopStart).size(44.dp, 46.dp), Alignment.Center) { ShelfTick(note.id in it, accent) } }
    if (set != null) StarTap(note, true, Modifier.align(Alignment.TopEnd), set)
}

private const val EASE = 220
private val ease = CubicBezierEasing(.22f, 1f, .36f, 1f)
private fun toward(w: String) = (w.lastOrNull()?.code ?: 0).let { c -> if (c in 0xAC00..0xD7A3 && (c - 0xAC00) % 28 !in listOf(0, 8)) "으로" else "로" }

/** 고른 것에 하는 일. 모두 바로 하고, 아래 알림에서 되돌린다 */
internal class ShelfWork(val model: NotesModel, val hand: ShelfHand, val viewer: Boolean, private val tree: FolderTree, private val outside: Outside?, private val act: Shelve) {
    private fun many(l: List<Note>, say: String, change: (Note) -> Note) { hand.picked = null; if (l.isEmpty()) return; model.updateAll(l.map(change)); outside?.say?.invoke(say, null) { model.updateAll(l) } }
    fun star(l: List<Note>, on: Boolean) = many(l, (if (l.size == 1) "즐겨찾기" else "${l.size}개를 즐겨찾기") + if (on) "에 넣었어요" else "에서 뺐어요") { it.copy(favorite = on) }
    /** 별 하나는 고르던 것을 놓지 않는다 */
    fun star(n: Note, on: Boolean) { val keep = hand.picked; star(listOf(n), on); hand.picked = keep }
    fun drop(l: List<Note>) = many(l, "${l.size}개를 휴지통으로 옮겼어요") { it.copy(trashed = true) }
    fun back(l: List<Note>) = many(l, "${l.size}개를 꺼냈어요") { it.copy(trashed = false) }
    fun move(l: List<Note>, to: String?) { hand.picked = null; val go = l.filter { it.shelf(viewer) != to }; if (go.isEmpty()) return
        library(model.getApplication()).usedFolder(viewer, to); val name = tree[to]?.plainName
        act(if (go.size == 1) name?.let { "'$it' 폴더에 넣었어요" } ?: "폴더에서 꺼냈어요" else name?.let { "${go.size}개를 '$it'${toward(it)} 옮겼어요" } ?: "${go.size}개를 폴더 밖으로 옮겼어요", ShelfPlan(place = go.associate { it.id to to }, viewer = viewer)) }
    fun uses(l: List<Note>) = places(outside, l)
}

/** 고르는 동안의 제목줄 */
@Composable
internal fun PickHead(hand: ShelfHand, accent: Color, modifier: Modifier = Modifier) {
    val now = hand.picked.orEmpty(); val every = now.isNotEmpty() && now.containsAll(hand.rows)
    Row(modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.height(48.dp).toggleable(every, remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, hand.rows.isNotEmpty(), Role.Checkbox) { hand.picked = if (it) hand.rows.toSet() else emptySet() }.padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { ShelfTick(every, accent); T("전체", 15.sp, lines = 1) }
        T("${now.size}개 고름", 20.sp, Modifier.weight(1f).padding(start = 8.dp), weight = FontWeight.Bold, lines = 1)
        Box(Modifier.height(48.dp).tap { hand.picked = null }.padding(horizontal = 12.dp), Alignment.Center) { T("완료", 15.sp, color = accent, weight = FontWeight.Bold) }
    }
}

/** 고르는 동안 아래에 뜨는 줄과 거기서 여는 창 */
@Composable
internal fun BoxScope.PickBar(work: ShelfWork, all: List<Note>, folders: List<Folder>, tree: FolderTree, trash: Boolean, menu: @Composable (Note, () -> Unit) -> Unit) {
    val hand = work.hand; val p = LocalPalette.current; val accent = if (work.viewer) p.view else p.note
    fun chosen() = all.filter { it.id in hand.picked.orEmpty() }
    // 내려가는 동안에도 글자가 바뀌지 않는다
    var starred by remember { mutableStateOf(false) }; if (hand.picked != null) starred = chosen().let { l -> l.isNotEmpty() && l.all { it.favorite } }
    AnimatedVisibility(hand.picked != null, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(EASE, easing = ease)) { it * 2 } + fadeIn(tween(80)), slideOutVertically(tween(160)) { it * 2 } + fadeOut(tween(160))) {
        val n = hand.picked.orEmpty().size
        Row(Modifier.padding(12.dp).widthIn(max = 430.dp).fillMaxWidth().height(66.dp).shadow(10.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(p.sf).hold().padding(horizontal = 4.dp)) {
            @Composable
            fun key(g: Glyph, t: String, on: Boolean = n > 0, color: Color = p.ink, mark: Boolean = false, go: () -> Unit) = Column(Modifier.weight(1f).fillMaxHeight().alpha(if (on) 1f else .35f).then(if (on) Modifier.tap(onClick = go) else Modifier.semantics(mergeDescendants = true) { disabled() }), Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { if (mark) StarMark(true, 22.dp) else Icon(g, 22.dp, color); T(t, 12.5.sp, color = color, weight = FontWeight.Medium, lines = 1) }
            if (trash) key(Glyph.UNDO, "되돌리기") { work.back(chosen()) } else {
                key(Glyph.STAR, if (starred) "즐겨찾기 빼기" else "즐겨찾기", mark = starred) { work.star(chosen(), !starred) }
                key(Glyph.FOLDER, "폴더") { hand.moving = true }
                key(Glyph.TRASH, "휴지통") { val l = chosen(); if (work.uses(l).isEmpty()) work.drop(l) else hand.throwing = true }
                key(Glyph.MORE, "더보기", n == 1) { hand.menu = chosen().firstOrNull() }
            }
        }
    }
    if (hand.moving) ShelfSheet("${hand.picked.orEmpty().size}개를 어디로 옮길까요?", { hand.moving = false }) { FolderPick(tree, work.model, work.viewer, null, false) { to -> hand.moving = false; work.move(chosen(), to) } }
    if (hand.throwing) kr.ocrnote.ui.ConfirmDelete("${hand.picked.orEmpty().size}개를 휴지통으로 옮길까요?" + work.uses(chosen()), { hand.throwing = false }) { hand.throwing = false; work.drop(chosen()) }
    hand.menu?.let { m -> all.find { it.id == m.id }?.let { menu(it) { hand.menu = null; hand.picked = null } } }
}

/** 끌고 있는 표지. 여러 개면 수를 적는다 */
@Composable
internal fun DragFace(hand: ShelfHand, origin: Offset, model: NotesModel, book: (Note) -> Boolean) { val p = LocalPalette.current
    hand.drag?.let { d -> Box(Modifier.offset { (d.at - origin).let { IntOffset((it.x - 34.dp.toPx()).toInt(), (it.y - 74.dp.toPx()).toInt()) } }.width(80.dp)) {
        Box(Modifier.padding(top = 12.dp).width(66.dp).shadow(10.dp, RoundedCornerShape(6.dp))) { SmallFace(d.lead, model, book(d.lead), Modifier.fillMaxWidth()) }
        if (d.ids.size > 1) Box(Modifier.align(Alignment.TopEnd).widthIn(min = 28.dp).height(28.dp).clip(CircleShape).background(p.ink).padding(horizontal = 7.dp), Alignment.Center) { T("${d.ids.size}개", 13.sp, color = p.bg, weight = FontWeight.Bold, lines = 1) }
    } } }

/** 파일트리가 가리키는 자리. 나머지는 폴더의 id다 */
internal object Twig { const val ALL = "*all"; const val STAR = "*star"; const val GONE = "*gone" }
private class Bough(val key: String, val deep: Int, val folder: Folder? = null, val note: Note? = null)

internal fun treeOpen(prefs: android.content.SharedPreferences) = prefs.getBoolean("tree.side", true)
/** 넓은 화면에서만 늘 옆에 둔다. 무극도 가로로 들면 넓은 화면이다 */
internal val TREE_ROOM = 720.dp
internal val TREE_WIDE = 268.dp

/** 모두, 즐겨찾기, 폴더와 그 안의 이름, 휴지통 */
@Composable
internal fun ShelfTree(tree: FolderTree, books: List<Note>, gone: Int, at: String, viewer: Boolean, hand: ShelfHand?, modifier: Modifier, go: (String) -> Unit, open: (Note) -> Unit) {
    val p = LocalPalette.current; val accent = if (viewer) p.view else p.note; val soft = if (viewer) p.viewB else p.noteB; val prefs = library(LocalContext.current); val key = if (viewer) "viewer.tree.open" else "tree.open"
    var spread by remember { mutableStateOf(prefs.getStringSet(key, null).orEmpty().toSet()) }
    fun keep(s: Set<String>) { spread = s; prefs.edit().putStringSet(key, s).apply() }
    LaunchedEffect(at, tree) { tree.way(at).dropLast(1).map { it.id }.filter { it !in spread }.let { if (it.isNotEmpty()) keep(spread + it) } }
    val inside = remember(books, viewer) { books.groupBy { it.shelf(viewer) }.mapValues { (_, l) -> l.sortedWith(compareBy(naturalNames) { it.plainTitle }) } }
    val totals = remember(tree, books) { tree.totals(books, viewer) }
    val leaves = remember(tree, inside, spread) { buildList { fun walk(id: String?, d: Int) { for (f in tree.of(id)) { add(Bough(f.id, d, f)); if (f.id in spread) { walk(f.id, d + 1); inside[f.id]?.forEach { add(Bough("${f.id}/${it.id}", d + 1, note = it)) } } } }; walk(null, 0) } }
    val over = hand?.over { it in tree }
    // 닫힌 폴더 위에 잠깐 머물면 펼친다
    LaunchedEffect(over) { if (over != null && over !in spread && tree.of(over).isNotEmpty()) { delay(650); keep(spread + over) } }
    @Composable
    fun fixed(id: String, g: Glyph, t: String, n: Int) = Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(if (at == id) soft else Color.Transparent).tap { go(id) }.semantics(mergeDescendants = true) { selected = at == id; contentDescription = "$t, ${n}개" }.padding(start = 10.dp, end = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Icon(g, 20.dp, if (at == id) accent else p.ink); T(t, 15.sp, Modifier.weight(1f), weight = if (at == id) FontWeight.Bold else FontWeight.Medium, lines = 1); T("$n", 13.sp, color = p.mut, lines = 1)
    }
    @Composable fun line() = Box(Modifier.padding(horizontal = 8.dp, vertical = 7.dp).fillMaxWidth().height(1.dp).background(p.ln))
    LazyColumn(modifier.semantics { contentDescription = "파일트리" }, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 90.dp)) {
        item(Twig.ALL) { fixed(Twig.ALL, if (viewer) Glyph.PDF else Glyph.NOTE, "모두", books.size) }
        item(Twig.STAR) { fixed(Twig.STAR, Glyph.STAR, "즐겨찾기", books.count { it.favorite } + tree.all.count { it.favorite }) }
        item("line1") { line() }
        items(leaves, { it.key }) { l ->
            l.folder?.let { f ->
                val more = tree.of(f.id).isNotEmpty() || !inside[f.id].isNullOrEmpty(); val shown = f.id in spread
                if (hand != null) DisposableEffect(f.id) { onDispose { hand.spots.remove(f.id) } }
                Row((if (hand != null) Modifier.onGloballyPositioned { hand.spots[f.id] = it.boundsInRoot() } else Modifier).padding(start = 18.dp * minOf(l.deep, 6)).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(if (at == f.id || over == f.id) soft else Color.Transparent).then(if (over == f.id) Modifier.border(2.dp, accent, RoundedCornerShape(12.dp)) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                    if (more) Box(Modifier.size(34.dp, 46.dp).tap { keep(if (shown) spread - f.id else spread + f.id) }.semantics { contentDescription = "${f.plainName} ${if (shown) "접기" else "펼치기"}" }, Alignment.Center) { Box(Modifier.rotate(if (shown) 90f else 0f)) { Icon(Glyph.RIGHT, 15.dp, p.mut) } } else Spacer(Modifier.width(34.dp))
                    Row(Modifier.weight(1f).fillMaxHeight().tap { go(f.id) }.semantics(mergeDescendants = true) { selected = at == f.id; contentDescription = "파일트리 ${f.plainName}, ${totals[f.id] ?: 0}개" }.padding(end = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                        SmallFolder(f.name, f.tint, 25.dp); T(f.plainName, 15.sp, Modifier.weight(1f), weight = if (at == f.id) FontWeight.Bold else FontWeight.Medium, lines = 1)
                        if (f.favorite) StarMark(true, 14.dp); T("${totals[f.id] ?: 0}", 13.sp, color = p.mut, lines = 1)
                    }
                }
            } ?: l.note?.let { n -> Row(Modifier.padding(start = 18.dp * minOf(l.deep, 6) + 22.dp).fillMaxWidth().height(42.dp).tap("열기") { open(n) }.padding(end = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Icon(if (viewer) Glyph.PDF else Glyph.NOTE, 16.dp, p.mut); T(n.displayTitle, 14.sp, Modifier.weight(1f), p.mut, lines = 1) } }
        }
        item("line2") { line() }
        item(Twig.GONE) { fixed(Twig.GONE, Glyph.TRASH, "휴지통", gone) }
    }
}

/** 좁은 화면에서 왼쪽에서 나오는 파일트리 */
@Composable
internal fun BoxScope.TreeDrawer(open: Boolean, title: String, close: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    BackHandler(open, close)
    AnimatedVisibility(open, Modifier.matchParentSize(), fadeIn(tween(180)), fadeOut(tween(180))) { Box(Modifier.fillMaxSize().background(Color(0x59000000)).tap("닫기", onClick = close)) }
    AnimatedVisibility(open, Modifier.align(Alignment.CenterStart), slideInHorizontally(tween(EASE, easing = ease)) { -it }, slideOutHorizontally(tween(180)) { -it }) {
        Column(Modifier.fillMaxHeight().padding(end = 40.dp).widthIn(max = 310.dp).fillMaxWidth().clip(RoundedCornerShape(0.dp, 24.dp, 24.dp, 0.dp)).background(p.bg).hold()) { T(title, 20.sp, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp), weight = FontWeight.Bold); content() }
    }
}

@Composable
internal fun Modifier.treeEdge(): Modifier { val c = LocalPalette.current.ln; return this.width(TREE_WIDE).fillMaxHeight().drawBehind { drawLine(c, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx()) } }
