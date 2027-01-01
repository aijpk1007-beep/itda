package kr.itda.ui.ieum

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import kr.itda.ui.pulls
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import android.content.res.Configuration
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.rememberTextMeasurer
import kr.itda.ui.cal.tie
import kr.ocrnote.ui.note.BesideBoard
import kr.ocrnote.ui.note.BoardPen
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kr.itda.core.DeskFolder
import kr.itda.core.DeskItem
import kr.itda.core.DeskOf
import kr.itda.core.Ieum
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.ui.*
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.Next
import kr.itda.ui.home.Title
import kr.ocrnote.ui.note.DeskDoors
import kr.ocrnote.ui.note.LocalDesk
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.Piece
import kr.ocrnote.ui.note.both
import kr.ocrnote.ui.note.besideNote
import kr.ocrnote.ui.note.deskImport
import kr.ocrnote.ui.note.displayTitle
import kr.ocrnote.ui.note.pieces
import kr.ocrnote.ui.note.rename
import kr.ocrnote.ui.note.settled
import kr.ocrnote.ui.note.title

/** 판에 놓은 메모. 이 판에만 있는 것과 Home에도 있는 것 모두다 */
fun Ieum.memos(): List<Thing> { val on = pans.flatMapTo(LinkedHashSet()) { it.spots.keys }; return on.mapNotNull { things[it] }.filter { it.kind == ThingKind.MEMO } }
/** 이 프로젝트에 든 노트와 문서. 책상에 담은 것과 판에 놓은 것이다 */
fun Ieum.papers(): List<DeskItem> = desk.items + things.values.filter { it.kind == ThingKind.PAGE && it.ref != null && desk[it.ref!!] == null }.distinctBy { it.ref }.map { DeskItem(it.ref!!, it.doc, it.from.ifBlank { it.text }) }
fun IeumState.holds(x: Ieum): String {
    val l = x.papers(); val events = x.things.values.count { it.kind == ThingKind.EVENT }
    return listOf("문서" to l.count { it.doc }, "노트" to l.count { !it.doc }, "메모" to x.memos().size, "일정" to events, "명소" to x.things.values.count { it.kind == ThingKind.SIGHT }).filter { it.second > 0 }.joinToString(", ") { "${it.first} ${it.second}" }.ifEmpty { "아직 비어 있어요" }
}
private fun IeumState.clock(at: Long): Pair<String, String> { val t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()); val d = t.toLocalDate(); return (when (d) { s.today -> "오늘"; s.today.minusDays(1) -> "어제"; else -> "${d.monthValue}월 ${d.dayOfMonth}일" }) to "%d:%02d".format(t.hour, t.minute) }
/** 마지막에 한 일 */
fun IeumState.lately(x: Ieum): String = x.desk.log.lastOrNull()?.let { d -> clock(d.at).let { "${it.first} ${it.second} ${d.text}" } } ?: when_(x)

/** 목록의 그림 둘. 문서나 노트가 있으면 그 첫 쪽을, 판에 놓은 것이 있으면 판을 보인다 */
@Composable
internal fun Faces(i: IeumState, x: Ieum, modifier: Modifier, /** 판의 그림. 없으면 색 상자로 줄인 판이다 */ face: @Composable (Modifier) -> Unit = { Thumb(i, x, it) }) {
    val p = LocalPalette.current; val books = LocalBooks.current; val l = x.papers().mapNotNull { d -> books?.all?.get(d.ref)?.takeIf { !it.trashed }?.let { d to it } }.take(2); val board = x.pans.any { !it.empty }
    if (l.isEmpty() || books == null) return Thumb(i, x, modifier)
    Row(modifier.background(p.desk).padding(10.dp), Arrangement.spacedBy(8.dp)) {
        l.take(if (board) 1 else 2).forEach { (d, n) -> Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { kr.ocrnote.ui.note.NoteFace(books.model, n, d.doc, Modifier.fillMaxHeight().aspectRatio(.72f).shadow(3.dp, RoundedCornerShape(5.dp)).clip(RoundedCornerShape(5.dp))) } }
        if (board) face(Modifier.weight(1.3f).fillMaxHeight().clip(RoundedCornerShape(8.dp)))
    }
}

/** 책상에서 [ref]를 편다. 프로젝트에 없던 것이면 함께 담는다 */
fun IeumState.spread(notes: NotesModel, ref: String, doc: Boolean, name: String, page: String? = null, area: String? = null) {
    take(ref, doc, name); files = false; if (!deskOn) turnDesk(true)
    if (doc) { noteOnly = false; if (notes.reader.bookId != ref || page != null || notes.reader.home) notes.reader.open(ref, page, area) }
    else { turnBeside(false); now?.desk?.doc?.let { notes.reader.besideNote(ref, it) }; if (now?.desk?.doc == null || !notes.reader.both) noteOnly = true; if (notes.openId != ref || page != null) notes.openSoon(ref, page) }
}

/** 책상. 왼쪽은 이 프로젝트의 파일이고, 오른쪽은 Viewer와 Note의 화면 그대로다. 여기서 쓴 것은 원본에 저장된다 */
@Composable
fun DeskScreen(i: IeumState, notes: NotesModel, wide: Boolean, pen: BoardPen?, photos: () -> Unit, viewer: @Composable () -> Unit, editor: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val x = i.now ?: return@BoxWithConstraints; val p = LocalPalette.current; val r = notes.reader; val books = LocalBooks.current; val span = maxWidth
    fun alive(ref: String?) = ref?.takeIf { books?.all == null || books.all[it]?.trashed == false }
    val doc = alive(x.desk.doc); val note = alive(x.desk.note)
    // 파일 줄을 접어 두었는지와 그 폭은 다음에도 그대로다
    val kept = LocalContext.current.let { remember(it) { it.getSharedPreferences("desk", 0) } }; var side by remember { mutableStateOf(kept.getBoolean("files", true)) }; var broad by remember { mutableFloatStateOf(kept.getFloat("wide", if (span < 900.dp) 252f else 288f)) }
    fun files(on: Boolean) { side = on; kept.edit().putBoolean("files", on).apply() }
    val measure = rememberTextMeasurer(400); val sizer = remember(i, measure) { Sizer(i, measure) }; SideEffect { if (i.sizes !== sizer) i.sizes = sizer; i.pen = pen }
    /** 문서 옆의 이음판. 넓은 화면에서만 편다 */
    val board = if (!wide || !x.desk.beside) null else remember(i, notes, x.id) { BesideBoard({ m, close, choose -> BoardPane(i, m, close, choose, photos) },
        { at -> if (at == null) { i.held = null; i.over = null } else i.hover(emptyList(), at) },
        { m, text, at -> val pl = m.tie().place; i.hover(listOf(if (text.isEmpty()) Thing.page(pl) else Thing.quote(text, pl)), at); i.drop() },
        { n, page -> i.now?.things?.values.orEmpty().filter { t -> t.ref == n && t.pageId == page && t.area != null && i.now!!.pans.any { t.id in it.spots } }.map { it.id to it.area!! } }, i::point) }
    DisposableEffect(board, doc) { i.tapped = if (board == null) null else { t -> t.place?.takeIf { it.noteId == doc && it.pageId != null && r.both && !i.noteOnly }?.let { r.open(it.noteId, it.pageId, it.area); true } ?: false }; onDispose { i.tapped = null } }
    /** 책상에서 연 것은 모두 이 프로젝트의 것이 된다. 들어올 때 이미 열려 있던 다른 자료는 세지 않는다 */
    LaunchedEffect(i.id) {
        val d = i.now?.desk ?: return@LaunchedEffect
        if (d.note != null) { if (notes.openId != d.note) notes.openSoon(d.note!!) } else if (notes.document != null) notes.close()
        if (d.doc != null) { r.besideNote(d.note ?: "", d.doc); if (r.home || r.bookId != d.doc) r.open(d.doc!!) }
        coroutineScope {
            launch { snapshotFlow { r.bookId.takeIf { !r.home } }.drop(1).collect { id -> val at = i.now?.desk; if (id != null && at != null && id != at.doc && r.settled) { i.take(id, true, r.title); i.noteOnly = false } } }
            launch { snapshotFlow { notes.document?.note?.let { it.id to it.displayTitle } }.drop(1).collect { n -> val at = i.now?.desk; if (n != null && at != null && n.first != at.note && books?.texts?.contains(n.first) != true) { i.take(n.first, false, n.second); if (at.doc == null || !r.both) i.noteOnly = true } } }
        }
    }
    DisposableEffect(i.id) { notes.worked = { w -> if (i.deskOn && i.now?.desk?.get(w.note) != null) i.did("‘${i.brief(w.title)}’에 ${w.what}", w.note, w.page, w.doc) }; onDispose { notes.worked = null } }
    val space = kr.itda.ui.LocalSpace.current; val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    // 파일을 늘 펴 둘 만큼 넓지 않으면 위에 잠깐 덮는다
    val dock = wide && span >= 720.dp && !space.low
    val lead: @Composable () -> Unit = {
        val on = if (dock) side else i.files
        if (space.low && wide) { kr.itda.ui.BackTile("뒤로", p.tabs[4], p.tabsB[4], Modifier.padding(start = 6.dp)) { back?.onBackPressed() }; Pair2(listOf(true to "책상", false to "판"), true, p.tabs[4], Modifier.padding(start = 6.dp)) { i.turnDesk(it) } }
        Row(Modifier.padding(start = 6.dp, end = 4.dp).height(44.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.tabsB[4] else p.s2).tap(if (on) "파일 접기" else "파일 펴기") { if (dock) files(!side) else i.files = !i.files }.semantics { contentDescription = if (on) "파일 접기" else "파일 펴기" }.padding(horizontal = 11.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.SIDE, 20.dp, if (on) p.tabs[4] else p.ink); if (wide) T("파일", 14.sp, color = if (on) p.tabs[4] else p.ink, weight = FontWeight.Medium) }
    }
    val at = if (i.noteOnly) 2 else if (r.both) 1 else 0
    val views: @Composable () -> Unit = { Pair2(listOf(0 to "문서", 1 to "나란히", 2 to "노트"), at, if (at == 2) p.note else p.view, Modifier.padding(horizontal = if (wide) 6.dp else 2.dp)) { v ->
        when (v) { 0 -> { i.noteOnly = false; r.both = false }; 2 -> i.noteOnly = true
            else -> { i.noteOnly = false; if (doc == null) i.s.notice = Notice("먼저 볼 문서를 펴세요") else { if (note != null && board == null) { r.besideNote(note, doc); if (notes.openId != note) notes.openSoon(note) }; r.both = true } } }
    } }
    val doors = remember(i, wide, dock, space.low, side, i.files, at, doc, note, p, board) { DeskDoors(lead, views, board, if (wide) i::turnBeside else null) }
    val reading = !i.noteOnly && doc != null && r.bookId == doc && !r.home; val import = deskImport(r, reading); SideEffect { i.importPdf = import }
    val want = kr.ocrnote.ui.note.sideWidth(broad, span.value.toInt()); val tree = if (dock && side) want else 0.dp
    kr.ocrnote.ui.note.SideDock(side, want, span.value.toInt(), ::files, { broad = it; kept.edit().putFloat("wide", it).apply() }, Modifier.fillMaxSize(), dock, left = true, name = "파일 줄", panel = { Tree(i, notes, Modifier.fillMaxSize()) }) {
        val config = LocalConfiguration.current; val left = (span - tree).value.toInt()
        val fit = remember(config, left) { Configuration(config).apply { if (tree > 0.dp) { screenWidthDp = left } } }
        Box(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalDesk provides doors, LocalBarRoom provides 0.dp, LocalBarOpen provides false, LocalConfiguration provides fit) {
            if (i.noteOnly) { if (note != null && notes.openId == note) editor() else Blank(doors, note != null && notes.busy, "쓸 노트를 펴세요", "여기서 쓴 것은 Note에도 그대로 있어요", listOf(Triple(Glyph.ADD, "새 노트") { i.newNote(notes) }, Triple(Glyph.NOTE, "Note에서 꺼내기") { i.s.sheet = Sheet.DeskPick(false) })) }
            else if (reading) viewer()
            else { Blank(doors, doc != null, "볼 문서를 펴세요", "원본은 Viewer에 그대로 있어요", listOf(Triple(Glyph.PDF, "휴대폰에서 PDF 불러오기", import), Triple(Glyph.BOOK, "Viewer에서 꺼내기") { i.s.sheet = Sheet.DeskPick(true) })) }
        } }
    }
    // 좁은 화면에서는 위에 덮으며 미끄러져 나오고, 왼쪽으로 밀거나 바깥을 누르면 들어간다
    AnimatedVisibility(!dock && i.files, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) { Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("파일 접기") { i.files = false }) }
    AnimatedVisibility(!dock && i.files, enter = slideInHorizontally(tween(220)) { -it }, exit = slideOutHorizontally(tween(200)) { -it }) {
        var by by remember { mutableFloatStateOf(0f) }; val far = with(LocalDensity.current) { 60.dp.toPx() }
        Tree(i, notes, Modifier.graphicsLayer { translationX = by }.width(minOf(320.dp, span - 48.dp)).fillMaxHeight().shadow(14.dp).hold().pulls(false, stop = { v -> if (by < -far || v < -1200) i.files = false else by = 0f }) { by = (by + it).coerceAtMost(0f) })
    }
    IeumOver(i, span)
}
/** 문서와 나란히 편 이음판. 머리줄은 옆에 편 노트와 같다 */
@Composable
private fun BoardPane(i: IeumState, modifier: Modifier, close: () -> Unit, choose: () -> Unit, photos: () -> Unit) = Column(modifier) {
    val p = LocalPalette.current; val x = i.now ?: return@Column
    if (!kr.itda.ui.LocalSpace.current.fold) Row(Modifier.fillMaxWidth().height(48.dp).background(if (p.dark) Color(0xff343b46) else Color(0xffe4e8ef)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(48.dp).tap("옆에 펼 것 고르기", onClick = choose), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.BRANCH, 18.dp, p.tabs[4]); T("이음판", 15.sp, weight = FontWeight.Bold, lines = 1); Icon(Glyph.DOWN, 13.dp, p.mut) }
        IconTap(Glyph.UNDO, "판 되돌리기", size = 20.dp, box = 46.dp, color = if (i.canUndo) p.ink else p.mut.copy(alpha = .4f)) { i.undo() }
        IconTap(Glyph.REDO, "판 다시 하기", size = 20.dp, box = 46.dp, color = if (i.canRedo) p.ink else p.mut.copy(alpha = .4f)) { i.redo() }
        IconTap(Glyph.CLOSE, "이음판 닫기", size = 18.dp, box = 46.dp, color = p.ink, onClick = close)
    }
    if (x.pans.size > 1) Row(Modifier.fillMaxWidth().background(p.bg).padding(horizontal = 8.dp, vertical = 2.dp), Arrangement.spacedBy(4.dp)) { x.pans.forEachIndexed { n, q -> Box(Modifier.height(44.dp).tap { i.turn(n) }, Alignment.Center) { T(q.name, 14.sp, Modifier.clip(RoundedCornerShape(11.dp)).background(if (n == i.page) p.tabsB[4] else p.sf).padding(horizontal = 12.dp, vertical = 7.dp), if (n == i.page) p.tabs[4] else p.ink, FontWeight.Medium, 1) } } }
    val config = LocalConfiguration.current
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val w = maxWidth.value.toInt(); val small = remember(config, w) { Configuration(config).apply { screenWidthDp = w; smallestScreenWidthDp = minOf(w, 599) } }
        CompositionLocalProvider(LocalConfiguration provides small, LocalDesk provides null) { Narrow(i, Modifier.fillMaxSize(), true, photos) } }
}
/** 펼 것이 없을 때 */
@Composable
private fun Blank(doors: DeskDoors, opening: Boolean, title: String, say: String, go: List<Triple<Glyph, String, () -> Unit>>) = Column(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) { doors.lead(); doors.views() }
    if (opening) Box(Modifier.fillMaxSize(), Alignment.Center) { T("여는 중", 14.sp, color = p.mut) }
    else Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        T(title, 19.sp, weight = FontWeight.Bold); T(say, 14.sp, Modifier.padding(bottom = 8.dp), p.mut)
        go.forEachIndexed { n, (g, t, f) -> Row(Modifier.widthIn(min = 250.dp).height(54.dp).clip(RoundedCornerShape(16.dp)).background(if (n == 0) p.tabs[4] else p.tabsB[4]).tap(onClick = f).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { val c = if (n == 0) p.onAccent else p.tabs[4]; Icon(g, 20.dp, c); T(t, 15.sp, color = c, weight = FontWeight.Bold) } }
    }
}

fun IeumState.newNote(notes: NotesModel, folder: String? = null) { val name = now?.name?.let { "$it 노트" } ?: "새 노트"; files = false; if (!deskOn) turnDesk(true); noteOnly = true; val id = notes.startBook(name); notes.keepNew(); take(id, false, name); if (folder != null) desk { d -> d.copy(items = d.items.map { if (it.ref == id) it.copy(folder = folder) else it }) } }

// ---- 파일트리

/** 폴더 안의 차례. 폴더, 문서, 노트 순이다 */
private class Drag(val key: String, val at: Offset)

@Composable
private fun Tree(i: IeumState, notes: NotesModel, modifier: Modifier) {
    val p = LocalPalette.current; val x = i.now ?: return; val d = x.desk; var log by remember(x.id) { mutableStateOf(false) }; val shut = remember(x.id) { mutableStateMapOf<String, Boolean>() }
    val books = LocalBooks.current; val view = LocalView.current; val rows = remember { HashMap<String, Rect>() }; var drag by remember { mutableStateOf<Drag?>(null) }; var top by remember { mutableStateOf(Offset.Zero) }
    fun name(t: DeskItem) = books?.all?.get(t.ref)?.let { books.name(it) } ?: t.name.ifBlank { "이름 없음" }
    fun gone(t: DeskItem) = books?.all != null && books.all[t.ref]?.trashed != false
    /** 끌고 있는 것이 들어갈 폴더. 빈 글이면 맨 바깥이다 */
    val over = drag?.let { g -> rows.entries.firstOrNull { (k, b) -> k.startsWith("f:") && k != g.key && b.contains(g.at) }?.key?.drop(2) ?: "" }
    fun drop(key: String, to: String) { val into = to.ifEmpty { null }; val where = into?.let { f -> d.folders.firstOrNull { it.id == f }?.name }
        i.desk(if (where != null) "‘$where’ 폴더로 옮겼어요" else "폴더 밖으로 꺼냈어요") { o -> when { key.startsWith("f:") -> o.move(key.drop(2), into); key.startsWith("m:") -> o.copy(put = if (into == null) o.put - key.drop(2) else o.put + (key.drop(2) to into)); else -> o.move2(key.drop(2), into) } } }
    @Composable
    fun Modifier.lift(key: String) = onGloballyPositioned { rows[key] = it.boundsInRoot() }.pointerInput(key) { detectDragGesturesAfterLongPress(onDragStart = { o -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); drag = Drag(key, (rows[key]?.topLeft ?: Offset.Zero) + o) }, onDragEnd = { val g = drag; val to = over(rows, g); drag = null; if (g != null) drop(g.key, to) }, onDragCancel = { drag = null }) { c, by -> c.consume(); drag = drag?.let { Drag(it.key, it.at + by) } } }
    @Composable
    fun line(key: String, depth: Int, g: Glyph?, tint: Color, text: String, on: Boolean = false, end: String? = null, hand: Boolean = false, dim: Boolean = false, more: (() -> Unit)? = null, fold: Boolean? = null, go: () -> Unit) {
        val into = over != null && key == "f:$over"
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).background(if (into) p.tabsB[4] else if (on) p.tabsB[4].copy(alpha = .7f) else Color.Transparent).then(if (into) Modifier.border(2.dp, p.tabs[4], RoundedCornerShape(12.dp)) else Modifier).then(if (key.isEmpty()) Modifier else Modifier.lift(key)).tap(onClick = go).semantics(mergeDescendants = true) { selected = on; contentDescription = text; if (fold != null) stateDescription = if (fold) "접힘" else "펼침" }.padding(start = (8 + depth * 18).dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            if (fold != null) Icon(if (fold) Glyph.RIGHT else Glyph.DOWN, 13.dp, p.mut)
            if (g != null) Icon(g, 18.dp, tint)
            if (hand) HandText(text, 20.sp, Modifier.weight(1f).padding(vertical = 6.dp), if (dim) p.mut else p.ink, 1) else T(text, 14.5.sp, Modifier.weight(1f).padding(vertical = 8.dp), if (dim) p.mut else p.ink, if (on || g == Glyph.FOLDER) FontWeight.Bold else FontWeight.Medium, 1)
            if (end != null) T(end, 12.sp, Modifier.padding(end = 8.dp), p.mut, lines = 1)
            if (more != null) IconTap(Glyph.MORE, "$text 더 보기", size = 16.dp, box = 40.dp, color = p.mut, onClick = more)
        }
    }
    Box(modifier.background(p.sf).onGloballyPositioned { top = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Segments(listOf(false to "파일", true to "한 일"), log, Modifier.weight(1f), true) { log = it }
                IconTap(Glyph.ADD, "이 프로젝트에 새로 만들기", size = 22.dp, color = p.tabs[4]) { i.s.sheet = Sheet.DeskAdd() }
                if (kr.itda.ui.LocalSpace.current.low && LocalConfiguration.current.screenWidthDp >= 600) IconTap(Glyph.MORE, "이음 더 보기", size = 20.dp, box = 44.dp) { i.s.sheet = Sheet.IeumMenu(x.id) }
            }
            if (log) Done(i, notes, Modifier.weight(1f)) else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
                line("", 0, Glyph.BRANCH, p.tabs[4], "이음판", end = "카드 ${x.pans.sumOf { it.spots.size }}") { i.files = false; i.turnDesk(false) }
                val memos = x.memos()
                @Composable
                fun inside(folder: String?, depth: Int) {
                    for (f in d.folders.filter { it.parent == folder }) key(f.id) { val c = shut[f.id] == true; val n = d.items.count { it.folder == f.id } + d.put.count { it.value == f.id } + d.folders.count { it.parent == f.id }
                        line("f:${f.id}", depth, Glyph.FOLDER, p.tabs[4], f.name, end = "$n", more = { i.s.sheet = Sheet.DeskFolderMenu(f.id) }, fold = c) { shut[f.id] = !c }
                        if (!c) inside(f.id, depth + 1) }
                    for (t in d.items.filter { it.folder == folder }.sortedByDescending { it.doc }) key(t.ref) {
                        val on = if (t.doc) !i.noteOnly && d.doc == t.ref else d.note == t.ref && (i.noteOnly || notes.reader.both)
                        line("i:${t.ref}", depth, if (t.doc) Glyph.PDF else Glyph.NOTE, if (t.doc) p.view else p.note, name(t), on, dim = gone(t), more = { i.s.sheet = Sheet.DeskRow(t.ref) }) { if (gone(t)) i.s.notice = Notice(if (books?.all?.get(t.ref)?.trashed == true) "책장 휴지통에 있어요. 복원하면 다시 열려요" else "원본이 없어요") else i.spread(notes, t.ref, t.doc, name(t)) }
                        if (!t.doc && !gone(t)) { val l by produceState(emptyList<Piece>(), t.ref, books?.all?.get(t.ref)?.updatedAt) { value = runCatching { notes.pieces(t.ref) }.getOrDefault(emptyList()) }
                            l.forEach { c -> line("", depth + 1, if (c.table) Glyph.TABLE else Glyph.CUT, p.mut, c.text, end = "${c.page + 1}쪽") { i.spread(notes, t.ref, false, name(t), c.pageId) } } }
                    }
                    for (m in memos.filter { d.put[it.id] == folder }) key(m.id) { line("m:${m.id}", depth, Glyph.MEMO, p.slipMut, i.title(m).ifBlank { "빈 메모" }, hand = true, more = { i.s.sheet = Sheet.DeskRow("m:${m.id}") }) { i.files = false; i.see(m) } }
                }
                inside(null, 0)
                if (d.items.isEmpty() && d.folders.isEmpty() && memos.isEmpty()) T("위의 ＋로 노트, 메모, PDF를 넣으세요. 이 프로젝트에서 만들거나 연 것이 여기에 모여요.", 13.5.sp, Modifier.padding(horizontal = 16.dp, vertical = 14.dp), p.mut)
                else if (d.folders.isNotEmpty() && d.put.isEmpty() && d.items.none { it.folder != null }) T("꾹 눌러 폴더로 끌면 옮겨져요", 12.5.sp, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), p.mut)
            }
        }
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(1.dp).background(p.ln))
        drag?.let { g -> val label = when { g.key.startsWith("f:") -> d.folders.firstOrNull { "f:${it.id}" == g.key }?.name; g.key.startsWith("m:") -> x[g.key.drop(2)]?.let(i::title); else -> d[g.key.drop(2)]?.let(::name) }.orEmpty()
            T(label, 14.sp, Modifier.offset { IntOffset((g.at.x - top.x + 12.dp.toPx()).roundToInt(), (g.at.y - top.y - 44.dp.toPx()).roundToInt()) }.shadow(8.dp, RoundedCornerShape(11.dp)).background(p.bg).border(1.5.dp, p.tabs[4], RoundedCornerShape(11.dp)).padding(horizontal = 12.dp, vertical = 8.dp), weight = FontWeight.Bold, lines = 1) }
    }
}
private fun over(rows: Map<String, Rect>, g: Drag?): String = g?.let { d -> rows.entries.firstOrNull { (k, b) -> k.startsWith("f:") && k != d.key && b.contains(d.at) }?.key?.drop(2) } ?: ""
internal fun DeskOf.move2(ref: String, to: String?) = copy(items = items.map { if (it.ref == ref) it.copy(folder = to) else it })

/** 한 일. 새것이 위이고 날마다 묶는다. 누르면 그 자리로 간다 */
@Composable
private fun Done(i: IeumState, notes: NotesModel, modifier: Modifier) {
    val p = LocalPalette.current; val x = i.now ?: return; val l = x.desk.log.asReversed().take(200)
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 20.dp)) {
        if (l.isEmpty()) T("이 프로젝트에서 한 일이 날짜대로 적혀요.", 13.5.sp, Modifier.padding(vertical = 14.dp), p.mut)
        var day = ""
        for (d in l) { val (a, b) = i.clock(d.at); if (a != day) { day = a; T(a, 14.sp, Modifier.padding(top = 12.dp, bottom = 4.dp), p.tabs[4], FontWeight.Bold) }
            Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp)).then(if (d.ref == null) Modifier else Modifier.tap { x.desk[d.ref!!]?.let { t -> i.spread(notes, t.ref, t.doc, t.name, d.page) } ?: run { i.s.notice = Notice("이 프로젝트에서 뺀 자료예요") } }).padding(vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
                T(b, 13.sp, Modifier.width(42.dp), p.mut); T(d.text, 14.sp, Modifier.weight(1f), lines = 2) } }
    }
}

// ---- 창

@Composable
fun ColumnScope.DeskAddSheet(i: IeumState, folder: String?) {
    val books = LocalBooks.current ?: return; val notes = books.model; val s = i.s
    Title("이 프로젝트에 새로 만들기")
    Next("새 노트", Glyph.NOTE) { s.sheet = null; i.newNote(notes, folder) }
    Next("새 메모", Glyph.MEMO) { s.sheet = null; i.files = false; i.newMemo(); i.naming?.let { id -> if (folder != null) i.desk { it.copy(put = it.put + (id to folder)) } } }
    Next("PDF 불러오기", Glyph.PDF) { s.sheet = null; i.files = false; i.noteOnly = false; i.importPdf() }
    Next("Viewer에서 꺼내기", Glyph.BOOK) { s.sheet = Sheet.DeskPick(true) }
    Next("Note에서 꺼내기", Glyph.PAGES) { s.sheet = Sheet.DeskPick(false) }
    Next("새 폴더", Glyph.FOLDER) { s.sheet = Sheet.DeskName(null, true, folder) }
}
@Composable
fun ColumnScope.DeskRowSheet(i: IeumState, ref: String) {
    val x = i.now ?: return; val d = x.desk; val s = i.s; val memo = if (ref.startsWith("m:")) x[ref.drop(2)] else null; val item = d[ref]; val books = LocalBooks.current
    val here = if (memo != null) d.put[memo.id] else item?.folder; val title = memo?.let(i::title) ?: item?.let { t -> books?.all?.get(t.ref)?.let { books.name(it) } ?: t.name } ?: return
    fun move(to: String?) { s.sheet = null; val name = d.folders.firstOrNull { it.id == to }?.name; i.desk(if (name != null) "‘$name’ 폴더로 옮겼어요" else "폴더 밖으로 꺼냈어요") { o -> if (memo != null) o.copy(put = if (to == null) o.put - memo.id else o.put + (memo.id to to)) else o.move2(ref, to) } }
    Title(title)
    if (memo != null) Next("고치기", Glyph.PEN) { s.sheet = null; i.files = false; i.amend(memo) } else Next("이름 바꾸기", Glyph.PEN) { s.sheet = Sheet.DeskName(ref, false) }
    d.folders.filter { it.id != here }.forEach { f -> Next("‘${f.name}’로 옮기기", Glyph.FOLDER) { move(f.id) } }
    if (d.folders.isEmpty()) Next("새 폴더 만들기", Glyph.FOLDER) { s.sheet = Sheet.DeskName(null, true) }
    if (here != null) Next("폴더 밖으로 꺼내기", Glyph.ROW_OUT) { move(null) }
    if (memo != null) Next(if (memo.own) "지우기" else "프로젝트에서 빼기", Glyph.TRASH) { s.sheet = null; i.off(memo.id) }
    else { Next("프로젝트에서 빼기", Glyph.TRASH) { s.sheet = null; i.desk("프로젝트에서 뺐어요. ${if (item!!.doc) "Viewer" else "Note"}에는 그대로 있어요") { it.without(ref) } }; T("원본은 ${if (item?.doc == true) "Viewer" else "Note"}에 그대로 있어요", 13.sp, Modifier.padding(top = 4.dp), LocalPalette.current.mut) }
}
@Composable
fun ColumnScope.DeskFolderSheet(i: IeumState, id: String) {
    val d = i.now?.desk ?: return; val f = d.folders.firstOrNull { it.id == id } ?: return; val s = i.s; val under = d.under(id)
    Title(f.name); Next("이름 바꾸기", Glyph.PEN) { s.sheet = Sheet.DeskName(id, true) }; Next("이 폴더에 새로 만들기", Glyph.ADD) { s.sheet = Sheet.DeskAdd(id) }
    d.folders.filter { it.id !in under && it.id != f.parent }.forEach { t -> Next("‘${t.name}’ 안으로 옮기기", Glyph.FOLDER) { s.sheet = null; i.desk("‘${t.name}’ 안으로 옮겼어요") { it.move(id, t.id) } } }
    if (f.parent != null) Next("맨 바깥으로 꺼내기", Glyph.ROW_OUT) { s.sheet = null; i.desk("맨 바깥으로 꺼냈어요") { it.move(id, null) } }
    Next("폴더만 지우기", Glyph.TRASH) { s.sheet = null; i.desk("폴더만 지웠어요. 안에 있던 것은 그대로예요") { it.dropFolder(id) } }
}
@Composable
fun ColumnScope.DeskNameSheet(i: IeumState, ref: String?, folder: Boolean, into: String?) {
    val d = i.now?.desk ?: return; val books = LocalBooks.current; val s = i.s
    Title(if (folder) (if (ref == null) "새 폴더" else "폴더 이름") else "이름 바꾸기")
    val old = if (folder) d.folders.firstOrNull { it.id == ref }?.name.orEmpty() else d[ref!!]?.let { t -> books?.all?.get(t.ref)?.let { books.name(it) } ?: t.name }.orEmpty()
    Naming(old, false) { v -> s.sheet = null; val name = v.trim(); if (name.isEmpty()) return@Naming
        if (folder) i.desk { o -> if (ref == null) o.copy(folders = o.folders + DeskFolder(i.newId(), name, into)) else o.copy(folders = o.folders.map { if (it.id == ref) it.copy(name = name) else it }) }
        else { books?.model?.rename(ref!!, name); i.desk { o -> o.copy(items = o.items.map { if (it.ref == ref) it.copy(name = name) else it }) } } }
}
@Composable
fun ColumnScope.DeskPickSheet(i: IeumState, doc: Boolean) {
    val books = LocalBooks.current ?: return; val p = LocalPalette.current; val have = i.now?.desk?.items.orEmpty().mapTo(HashSet()) { it.ref }; val l = books.live.filter { (it.id in books.texts) == doc && it.formId == null }
    Title(if (doc) "Viewer에서 꺼내기" else "Note에서 꺼내기"); T("복사하지 않아요. 여기서 고치면 ${if (doc) "Viewer" else "Note"}에서도 바뀌어요.", 13.5.sp, Modifier.padding(bottom = 8.dp), p.mut)
    if (l.isEmpty()) T(if (doc) "Viewer에 문서가 없어요" else "Note에 노트가 없어요", 15.sp, Modifier.padding(vertical = 14.dp), p.mut)
    l.take(80).forEach { n -> Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clip(RoundedCornerShape(12.dp)).tap { i.s.sheet = null; i.spread(books.model, n.id, doc, books.name(n)) }.padding(vertical = 5.dp, horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        kr.ocrnote.ui.note.NoteFace(books.model, n, doc, Modifier.size(38.dp, 50.dp).clip(RoundedCornerShape(5.dp))); T(books.name(n), 15.5.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 2); if (n.id in have) T("담겨 있음", 12.sp, color = p.tabs[4]) } }
}
