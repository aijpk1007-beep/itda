package kr.ocrnote.ui.note

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import kr.itda.ui.LocalBarBack
import kr.itda.ui.BackTile
import kr.itda.ui.Segments
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.ui.BottomSheet
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.HandText
import kr.ocrnote.core.note.inkBounds
import kr.ocrnote.ui.softCard
import kr.itda.ui.LocalBarOpen
import kr.itda.ui.LocalBarRoom
import kr.itda.ui.LocalPalette
import kr.itda.ui.Pill
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.ReadText
import kr.ocrnote.core.note.nearFirst
import kr.ocrnote.core.note.findMatch
import kr.ocrnote.core.note.around
import kr.ocrnote.data.Document
import kr.ocrnote.data.MARK_FILL
import kr.ocrnote.data.Strength
import kr.ocrnote.data.Tint
import kr.ocrnote.data.MARK_NAMES
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.data.Note

/** 교재 옆에 편 공책의 머리줄에 쓰는 단추들 */
class PaneDoors internal constructor(internal val drag: Modifier, internal val expand: (() -> Unit)?, internal val close: () -> Unit, internal val choose: () -> Unit)
internal val LocalPane = compositionLocalOf<PaneDoors?> { null }

@Composable
internal fun PaneEmpty(pane: PaneDoors, busy: Boolean) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().then(pane.drag)) {
        Row(Modifier.fillMaxWidth().height(48.dp), Arrangement.End) { BarTap(Glyph.CLOSE, "노트 닫기", action = pane.close) }
        Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
            if (busy) T("노트를 여는 중", 14.sp, color = p.mut)
            else {
                T("함께 쓸 노트", 17.sp, weight = FontWeight.Bold)
                Box(Modifier.padding(top = 12.dp).height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.noteB).tap(onClick = pane.choose).padding(horizontal = 18.dp), Alignment.Center) { T("노트 고르기", 15.sp, color = p.note, weight = FontWeight.Bold) }
            }
        }
    }
}

/** 찾은 자리 */
internal enum class HitKind(val label: String) { TITLE("목차와 책갈피"), MARK("칠한 곳과 메모"), TEXT("본문"), HAND("손글씨") }
internal class Hit(val index: Int, val boxes: List<PaperBox>, val text: String, val kind: HitKind)
private fun List<Hit>.byPage(doc: Document) = filter { it.kind == HitKind.TEXT || it.kind == HitKind.HAND }.groupBy({ doc.sheets.getOrNull(it.index)?.page?.id.orEmpty() }, { it.boxes }).mapValues { it.value.flatten() }

/** 교재를 열어 두는 동안 할 일. Viewer와 작은 창이 함께 쓴다 */
@Composable
private fun Follow(r: Reader, books: List<Note>?, texts: List<String>?, shelf: List<Note>, resume: Boolean) {
    val root = r.root
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { r.flush() }
    val id = r.bookId
    LaunchedEffect(id) { if (id != null) r.arrived() }
    LaunchedEffect(id) { r.clips.clear(); if (id != null) root.clips(id).collect { l ->
        r.clips.clear()
        r.clips.putAll(l.map { Clip(it.id, it.noteId, it.title.ifBlank { "제목 없음" }, it.destination, it.link.pageId, it.link.region) }.groupBy { it.pageId })
    } }
    LaunchedEffect(books, texts) { if (books != null && texts != null) r.prune(shelf.mapTo(HashSet()) { it.id }) }
    // 노트 위의 작은 창은 마지막에 보던 교재를 이어 연다. Viewer는 첫 화면에서 고른다
    LaunchedEffect(books != null && texts != null) {
        if (!resume || books == null || texts == null || r.isOpen || r.busy) return@LaunchedEffect
        r.lastBook()?.takeIf { l -> shelf.any { it.id == l } }?.let { r.open(it) }
    }
    LaunchedEffect(id) { r.book.document?.let { r.scan.opened(it) } }
    LaunchedEffect(r.flash) { if (r.flash != null) { delay(1400); r.flash = null } }
}

@Composable
private fun search(r: Reader): Pair<List<Hit>, Boolean> {
    val id = r.bookId; val book = r.book
    // 찾기. 쪽마다 글자를 읽으면서 찾은 것부터 보여 준다
    var hits by remember(id) { mutableStateOf(emptyList<Hit>()) }
    LaunchedEffect(id) { r.scan.fresh.collect { (page, rows) -> if (book.document?.sheets?.any { it.page.id == page.id } == true) r.learned(page, rows) } }
    var seeking by remember(id) { mutableStateOf(false) }
    LaunchedEffect(r.query, id) {
        val q = r.query.trim(); hits = emptyList(); r.hit = -1; seeking = q.isNotEmpty()
        if (q.isEmpty()) return@LaunchedEffect
        delay(250)
        val sheets = book.document?.sheets.orEmpty()
        val top = sheets.flatMapIndexed { i, s -> (listOfNotNull(s.page.bookmark) + s.page.outline?.lines().orEmpty()).map { it.trim() }.distinct().filter { findMatch(it, q) != null }.map { Hit(i, emptyList(), it, HitKind.TITLE) } } +
            sheets.flatMapIndexed { i, s -> s.marks.filter { findMatch(it.memo, q) != null || findMatch(it.quote, q) != null }.map { Hit(i, it.boxes, if (findMatch(it.memo, q) != null) it.memo else it.quote, HitKind.MARK) } }
        val found = java.util.TreeMap<Int, List<Hit>>(); var hand = emptyList<Hit>(); var shown = 0L
        /** 찾은 것을 보인다. 보고 있던 결과는 자리가 밀려도 그대로 고른 채로 둔다 */
        fun show() { val was = hits.getOrNull(r.hit); hits = top + found.values.flatten() + hand; if (was != null) r.hit = hits.indexOf(was); shown = android.os.SystemClock.uptimeMillis() }
        suspend fun put(i: Int, t: ReadText) { val l = withContext(kotlinx.coroutines.Dispatchers.Default) { t.find(q).map { Hit(i, it.boxes, it.text, HitKind.TEXT) } }; if (l.isNotEmpty() || found.containsKey(i)) { found[i] = l; if (android.os.SystemClock.uptimeMillis() - shown > 150) show() } }
        if (top.isNotEmpty()) show()
        // 손글씨도, 적어 둔 글자도 목록에서 먼저 찾는다
        val ready = id?.let { runCatching { book.inBook(q, it) }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull() }
        val pages = sheets.withIndex().associate { it.value.page.id to it.index }
        hand = ready?.hand.orEmpty().mapNotNull { h -> pages[h.entry.pageId]?.let { i -> Hit(i, listOf(PaperBox(h.entry.x, h.entry.y, h.entry.w, h.entry.h)), h.entry.text, HitKind.HAND) } }
        if (hand.isNotEmpty()) show()
        // 찾는 동안 새로 읽은 쪽도 바로 더한다
        launch { r.scan.fresh.collect { (page, rows) -> val i = sheets.indexOfFirst { it.page.id == page.id }; if (i >= 0) sheets[i].page.let { p -> put(i, ReadText(rows).byColumns(p.width, p.height)); show() } } }
        // 이 말이 든 쪽만 펼쳐 보고, 아직 적어 두지 않은 쪽은 그다음에 읽는다. 둘 다 보던 쪽 가까이부터다
        val near = nearFirst(sheets.size, book.current.coerceIn(0, maxOf(0, sheets.lastIndex)))
        for (i in near.filter { sheets[it].page.id in ready?.on.orEmpty() } + near.filter { sheets[it].page.id !in ready?.ready.orEmpty() }) put(i, r.read(sheets[i].page))
        show()
        seeking = false
    }
    return hits to seeking
}

/**
 * Viewer 화면. 교재를 읽고, 고른 부분을 공책과 일정으로 보낸다.
 * [wide]면 태블릿 배치다.
 */
@Composable
fun ViewerScreen(r: Reader, wide: Boolean) {
    val book = r.book; val root = r.root
    val outside = LocalOutside.current
    val context = LocalContext.current
    val books by root.books.seen(null)
    val texts by root.textbooks.seen(null)
    val tabs by root.tabs.seen(emptyList())
    val folders by root.readFolders.seen(emptyList())
    val pdfs = remember(texts) { texts.orEmpty().toSet() }
    val shelf = remember(books, pdfs) { books.orEmpty().filter { !it.trashed && it.id in pdfs } }
    LaunchedEffect(Unit) { r.beside = false }
    Follow(r, books, texts, shelf, false)
    val id = r.bookId
    ImportDialog(book); SendSheet(book.export, book); SendSheet(root.export, root)
    val import = pdfImport(r)
    val say = { t: String -> outside?.say?.invoke(t, null, null); Unit }

    val doc = book.document
    if (r.home || doc == null && !r.busy) { ReadHome(r, shelf, folders, outside, wide, import); return }
    // 다른 문서가 잠깐 비치지 않게 한다
    if (doc == null || r.coming != null && r.coming != doc.note.id && r.busy) { Box(Modifier.fillMaxSize(), Alignment.Center) { T("문서를 여는 중", 14.sp, color = LocalPalette.current.mut) }; return }
    if (r.mode == ReadMode.BOOK && !r.window) BackupMenu(root, listOf(doc.note), editing = true)
    val target = r.target(books.orEmpty(), pdfs, tabs)
    androidx.compose.runtime.SideEffect { r.aim = target; r.narrow = !wide }

    /** 공책을 함께 펴기 전에 열 공책을 정한다 */
    fun ready(go: () -> Unit) {
        val now = root.document
        if (now != null && now.sheets.none { it.page.pdfId != null }) return go()
        if (target != null) root.openSoon(target.id) else { val t = "${doc.note.displayTitle.take(40)} 정리"; r.useNote(root.startBook(t)) }
        go()
    }
    val turn = LocalDesk.current?.turn
    fun pickNote() { r.sheet = ReadSheet.Notes(r.showsNote) { n ->
        r.sheet = null
        r.useNote(n ?: "")
        turn?.invoke(false)
        if (r.showsNote) { if (n != null) root.openSoon(n) else r.useNote(root.startBook("${doc.note.displayTitle.take(40)} 정리")) }
    } }
    fun toNote() {
        if (target != null) outside?.write?.invoke(target.id, null)
        else r.sheet = ReadSheet.Notes(true) { n -> r.sheet = null; if (n != null) outside?.write?.invoke(n, null) else outside?.write?.invoke(root.startBook("${doc.note.displayTitle.take(40)} 정리"), null) }
    }
    /** 붙일 만한 노트. 최근 것부터 */
    val recent = remember(books, pdfs) { books.orEmpty().filter { !it.trashed && it.formId == null && it.id !in pdfs }.sortedByDescending { it.updatedAt }.take(4) }
    fun attach(p: Pick, to: Note?, at: DropTarget? = null) = r.clip(p, to, at) { n, title, page, undo ->
        outside?.say?.invoke("$title 노트에 붙였어요", if (r.showsNote) null else "보기" to { outside.write(n, page) }, undo)
    }
    val drops = remember { DropPages() }
    val beside = LocalDesk.current?.board?.takeIf { r.mode == ReadMode.BOTH }
    SideEffect { r.board = beside; r.dropped = { p, at -> if (beside != null) { r.materials(p).forEachIndexed { i, m -> beside.drop(m, if (p.box) "" else p.text.trim(), at + Offset(28f * i, 28f * i)) }; if (p.box) r.pieces.clear() } else drops.at(at)?.let { attach(p, target, it) } } }
    DisposableEffect(Unit) { onDispose { r.board = null } }

    BackHandler(!wide && r.penned || r.tabling || r.sheet != null || r.pick != null || r.pieces.isNotEmpty() || r.panel || r.full || r.mode == ReadMode.BOTH || r.window || r.finding && !r.fromList) {
        when { r.tabling -> r.tabling = false; r.sheet != null -> r.sheet = null; r.pick != null -> r.pick = null; r.pieces.isNotEmpty() -> r.unhold(); r.panel -> r.panel = false; r.full -> r.full = false; r.finding -> r.stopFinding(); r.window -> r.window = false; !wide && r.penned -> r.letGo(); else -> r.mode = ReadMode.BOOK }
    }

    val (hits, seeking) = search(r)
    val byPage = remember(hits, doc.sheets) { hits.byPage(doc) }

    val config = LocalConfiguration.current
    val screen = config.screenWidthDp
    val flat = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val desk = LocalDesk.current
    val both = r.mode == ReadMode.BOTH && (wide || desk != null)
    val side = wide && !both && (r.side ?: (screen >= 1280)) && !r.full
    val spread = wide && flat && !both && !r.window
    var origin by remember { mutableStateOf(Offset.Zero) }
    val p = LocalPalette.current
    val folded = kr.itda.ui.LocalSpace.current.fold
    val ime = WindowInsets.ime; val dense = LocalDensity.current; val keys by remember(ime, dense) { derivedStateOf { root.typing && ime.getBottom(dense) > 0 } }
    var tall by remember { mutableIntStateOf(600) }

    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val menus = @Composable {
            // 휴대폰에서 펜을 쥐면 이 줄이 펜 줄로 바뀐다. 문서가 좁아지지 않는다
            val penning = !wide && r.penned
            val near = Modifier.fillMaxWidth().pointerInput(r) { awaitEachGesture { awaitFirstDown(false, androidx.compose.ui.input.pointer.PointerEventPass.Initial); r.root.ink.viewer = true } }
            if (penning) Worn(3) { PenLine(r, near); if (r.allPens && !r.full) PenStrip(r.book, near, eraser = false, plain = true, shown = r.root.ink.front()) }
            else ReadTools(r, wide, { say("가져갈 곳을 끌어서 고르세요") }) {
                if (wide) { Box(Modifier.padding(horizontal = 8.dp).size(1.dp, 24.dp).background(p.ln)); ReadTabs(r, shelf, doc, Modifier.weight(1f)) { r.sheet = ReadSheet.Books } }
                else {
                    Spacer(Modifier.weight(1f)); if (desk == null) kr.itda.ui.Pair2(listOf(0 to "문서", 2 to "노트"), 0, p.view) { if (it == 2) toNote() }
                    if (outside != null) Tying(r, doc, outside, Modifier.padding(start = 2.dp), true)
                }
            }
            if (wide && r.tool == ReadTool.PEN && r.strip && !r.full) Worn(3) { PenStrip(r.book, near, eraser = false, plain = true) }
            FormBar(r, doc, books.orEmpty(), outside)
            LookBand(r, doc)
        }
        if (!both) {
            // 위의 두 줄은 늘 그 자리다. 크게 보기 단추로만 치운다
            val density = LocalDensity.current
            var high by remember(wide) { mutableStateOf(116.dp) }
            val room = sideWidth(r.sideRoom, screen)
            SideDock(side, room, screen, r::showSide, r::sideRoom, Modifier.fillMaxSize(), wide && !r.full, tab = Modifier.padding(end = 20.dp), panel = {
                Box(Modifier.fillMaxSize().padding(start = 18.dp, end = 14.dp, top = 64.dp)) { Contents(r, doc, hits, seeking, true) }
            }) {
                Stage(r, doc, Modifier.fillMaxSize().then(if (wide && !r.full) Modifier.clip(Card(if (side) 0.dp else 8.dp)) else Modifier), spread, wide, byPage, outside, target, recent, { x, n -> attach(x, n) }, ::pickNote, ::ready, high)
            }
            AnimatedVisibility(!r.full, enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(160)), exit = slideOutVertically(tween(220)) { -it } + fadeOut(tween(200))) {
                Column(Modifier.onSizeChanged { high = with(density) { it.height.toDp() } }) {
                    Column(Modifier.background(p.bg).hold()) { if (!folded) ReadHeader(r, doc, wide, side, outside, ::toNote, ::ready); if (r.finding) FindBar(r, hits, seeking, side) }
                    Row { Column(Modifier.weight(1f).background(p.bg).hold()) { if (!folded) menus() }; if (side) Spacer(Modifier.width(room)) }
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            if (!folded) ReadHeader(r, doc, wide, side, outside, ::toNote, ::ready)
            if (r.finding) FindBar(r, hits, seeking, side)
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 8.dp, end = 8.dp).clip(RoundedCornerShape(16.dp))) {
                    if (!folded && !(keys && !flat)) menus()
                    val stage = @Composable { m: Modifier -> Stage(r, doc, m, spread, wide, byPage, outside, target, recent, { x, n -> attach(x, n) }, ::pickNote, ::ready, 0.dp) }
                    val note = @Composable { m: Modifier -> if (beside != null) beside.pane(m.clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)), { r.mode = ReadMode.BOOK }, ::pickNote) else CompositionLocalProvider(LocalDropPages provides drops) { NotePane(r, m, Modifier, null, { r.mode = ReadMode.BOOK }, ::pickNote) } }
                    if (flat) Row(Modifier.weight(1f)) { stage(Modifier.weight(1f).fillMaxHeight()); Spacer(Modifier.width(6.dp)); note(Modifier.weight(1f).fillMaxHeight()) }
                    else {
                        // 위아래로 편 채 글을 치면 쓰는 쪽이 넓어진다. 좁으면 문서를 잠깐 접었다가 키보드가 내려가면 그 자리로 돌려놓는다
                        val away = folded && !r.finding
                        stage(if (away) Modifier.weight(.001f).fillMaxWidth().layout { m, c -> val it = m.measure(c.copy(minHeight = tall, maxHeight = tall)); layout(it.width, 0) { } } else Modifier.weight(if (keys) .7f else 1f).fillMaxWidth().onSizeChanged { if (!keys) tall = it.height })
                        if (!away) Spacer(Modifier.height(6.dp)); note(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
        if (wide && r.window && !both && !r.full) CompositionLocalProvider(LocalDropPages provides drops) { FloatNote(r, ::pickNote) }
        if (r.scan.want == ScanReader.Want.ASK && !r.full && r.sheet == null && r.pick == null) AskScan(r, Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = if (side) sideWidth(r.sideRoom, screen) + 14.dp else 14.dp, bottom = 84.dp))
        Ghost(r, origin)
        var last by remember { mutableStateOf(r.sheet) }
        r.sheet?.let { last = it }
        BottomSheet(r.sheet != null, { r.sheet = null }) { last?.let { x -> key(x) {
            when (x) {
                ReadSheet.Contents -> { T(doc.note.displayTitle, 19.sp, Modifier.padding(start = 4.dp, bottom = 10.dp), weight = FontWeight.Bold, lines = 1); Contents(r, doc, hits, seeking, false) }
                ReadSheet.More -> MoreRead(r, doc, wide, spread, shelf, outside, folders)
                ReadSheet.Books -> RecentSheet(r, shelf, import)
                is ReadSheet.Notes -> NotesSheet(r.root, x, books.orEmpty().filter { !it.trashed && it.formId == null && it.id !in pdfs }, target?.id, beside != null, turn?.takeIf { r.mode == ReadMode.BOTH }?.let { t -> { r.sheet = null; t(true) } })
                is ReadSheet.Memo -> MemoSheet(r, x.pick)
                ReadSheet.Uses -> UsesSheet(r, doc.note, books.orEmpty(), outside)
                ReadSheet.Written -> WrittenSheet(r, doc.note, books.orEmpty(), outside)
            }
        } } }
    }
}

@Composable
private fun ReadHeader(r: Reader, doc: Document, wide: Boolean, side: Boolean, outside: Outside?, note: () -> Unit, ready: (() -> Unit) -> Unit) {
    val p = LocalPalette.current
    val page = doc.sheets[r.book.current.coerceIn(doc.sheets.indices)].page
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = LocalBarRoom.current, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (LocalBarOpen.current) return@Row
        val desk = LocalDesk.current; val penning = !wide && r.penned
        if (penning) BackTile("펜 놓기", p.view, p.viewB, glyph = Glyph.OK) { r.letGo() } else if (desk != null) desk.lead() else if (LocalBarBack.current) Spacer(Modifier.width(4.dp)) else BackTile("문서 닫고 뒤로", p.view, p.viewB) { outside?.leave?.invoke() }
        if (desk != null && !wide && !penning) { desk.views(); Spacer(Modifier.weight(1f)) } else Column(Modifier.weight(1f)) {
            Row(Modifier.tap("최근 문서") { r.sheet = ReadSheet.Books }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T(doc.note.displayTitle, 16.sp, Modifier.weight(1f, false), weight = FontWeight.Bold, lines = 1)
                Icon(Glyph.DOWN, 13.dp, p.mut)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("${page.position + 1}쪽", 12.sp, color = p.mut, lines = 1)
            }
        }
        if (wide) {
            if (desk != null) desk.views() else kr.itda.ui.Pair2(listOf(0 to "문서", 1 to "나란히", 2 to "노트"), if (r.mode == ReadMode.BOTH) 1 else 0, p.view, Modifier.padding(horizontal = 6.dp)) {
                r.window = false
                when (it) { 0 -> r.mode = ReadMode.BOOK; 1 -> ready { r.mode = ReadMode.BOTH; r.pick = null }; else -> note() }
            }
            if (outside != null) Tying(r, doc, outside, Modifier.widthIn(max = 220.dp), false)
            if (r.mode == ReadMode.BOOK) BarTap(Glyph.SIDE, if (side) "옆줄 닫기" else "옆줄 열기", tint = if (side) p.view else null, fill = if (side) p.viewB else null) { r.showSide(!side) }
        }
        // 표시를 남긴 뒤에만 나온다
        if (penning || r.book.history.canUndo || r.book.history.canRedo) {
            BarTap(Glyph.UNDO, "되돌리기", enabled = !r.busy && r.book.history.canUndo) { r.pick = null; r.book.replay(true) }
            BarTap(Glyph.REDO, "다시 하기", enabled = !r.busy && r.book.history.canRedo) { r.pick = null; r.book.replay(false) }
        }
        if (!penning) BarTap(Glyph.FIND, "글자 찾기", tint = if (r.finding) p.view else null, fill = if (r.finding) p.viewB else null) { if (r.finding) r.stopFinding() else r.finding = true }
        BarTap(Glyph.MORE, "더보기") { r.panel = false; r.sheet = ReadSheet.More }
    }
}

/** 이 문서가 이어진 곳. 아직이면 여기서 잇는다 */
@Composable
private fun Tying(r: Reader, doc: Document, outside: Outside, modifier: Modifier, bare: Boolean) {
    val page = doc.sheets[r.book.current.coerceIn(doc.sheets.indices)].page
    TieLabel(outside.tied(doc.note.id, page.id), modifier, if (bare) 42.dp else 44.dp, bare = bare) { outside.tie(r.materials()) { r.take(ReadTool.CLIP); outside.say("이을 부분을 둘러 주세요", null, null) } }
}
/** 태블릿에서 메뉴가 있을 때 쪽이 놓이는 판의 테두리. 안의 것은 움직이지 않고 둘레만 가린다 */
private class Card(private val end: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = with(density) { val c = CornerRadius(16.dp.toPx()); Outline.Rounded(RoundRect(8.dp.toPx(), 0f, size.width - end.toPx(), size.height - 8.dp.toPx(), CornerRadius.Zero, CornerRadius.Zero, c, c)) }
}

/** 태블릿에서 열어 둔 문서들. 하나뿐이면 제목 줄로 충분하다 */
@Composable
private fun ReadTabs(r: Reader, shelf: List<Note>, doc: Document, modifier: Modifier, add: () -> Unit) {
    val p = LocalPalette.current
    val open = r.opened.mapNotNull { id -> shelf.find { it.id == id } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (open.size > 1) Row(Modifier.weight(1f, false).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp)) {
            for (b in open) {
                val on = b.id == doc.note.id
                Row(Modifier.widthIn(max = 200.dp).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.wd else Color.Transparent)
                    .selectable(on, !r.busy, Role.Tab) { if (!on) r.open(b.id) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(b.displayTitle, 14.sp, Modifier.weight(1f, false), if (on) p.ink else p.mut, if (on) FontWeight.Bold else FontWeight.Normal, 1)
                    IconTap(Glyph.CLOSE, "${b.displayTitle} 탭 닫기", size = 13.dp, box = 36.dp, color = p.mut) { r.shut(b.id) }
                }
            }
        }
        IconTap(Glyph.ADD, "다른 문서 열기", size = 20.dp, box = 44.dp, color = p.mut, onClick = add)
    }
}

/** 둘째 줄: 도구, 그리고 휴대폰은 문서와 노트, 태블릿은 열어 둔 문서 */
@Composable
private fun ReadTools(r: Reader, wide: Boolean, first: () -> Unit, rest: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    val box = if (wide) 48.dp else 42.dp
    @Composable
    fun tool(t: ReadTool, g: Glyph, go: () -> Unit = { r.take(t) }) = BarTap(g, t.label, Modifier.padding(end = if (wide) 4.dp else 0.dp), box = box, tint = if (r.tool == t) p.view else p.mut, fill = if (r.tool == t) p.viewB else null, action = go)
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        tool(ReadTool.HAND, Glyph.HAND); if (wide) tool(ReadTool.PEN, Glyph.PEN); tool(ReadTool.HIGHLIGHT, Glyph.MARKER); tool(ReadTool.ERASER, Glyph.ERASER)
        tool(ReadTool.CLIP, Glyph.CUT) { val on = r.tool == ReadTool.CLIP; if (r.firstClip()) first(); r.take(if (on) ReadTool.HAND else ReadTool.CLIP) }
        BarTap(Glyph.TABLE, "표", Modifier.padding(end = if (wide) 4.dp else 0.dp), box = box, tint = if (r.tabling) p.view else p.mut, fill = if (r.tabling) p.viewB else null) { r.panel = false; r.pick = null; r.tabling = !r.tabling }
        rest()
    }
}

/** 쪽이 놓이는 자리와 그 위에 뜨는 것들 */
@Composable
private fun Stage(r: Reader, doc: Document, modifier: Modifier, spread: Boolean, wide: Boolean, hits: Map<String, List<PaperBox>>, outside: Outside?, target: Note?, recent: List<Note>, attach: (Pick, Note?) -> Unit, pickNote: () -> Unit, ready: (() -> Unit) -> Unit, top: Dp = 0.dp) {
    val p = LocalPalette.current
    var stage by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val taps = PageTaps(
        clip = { c -> if (r.showsNote) r.root.openSoon(c.noteId, c.destination) else outside?.write?.invoke(c.noteId, c.destination) },
        parts = { outside?.parts?.invoke(doc.note.id, it).orEmpty() },
        center = { c, o -> stage?.takeIf { it.isAttached }?.let { s ->
            val at = s.localPositionOf(c, o); val ok = at.x / s.size.width in .25f..75f / 100 && at.y / s.size.height in .3f..7f / 10
            ok } == true })
    BoxWithConstraints(modifier.onGloballyPositioned { stage = it }) {
        ReadPages(r, doc, spread, !wide, hits, taps, top)
        val stops = if (r.stopId == null) emptyList() else r.stops(doc); val at = stops.indexOfFirst { it.id == r.stopId }
        if (at >= 0) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).shadow(6.dp, RoundedCornerShape(16.dp)).background(p.sf).height(48.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            BarTap(Glyph.LEFT, "이전 표시", enabled = at > 0, tint = p.view) { r.visit(stops[at - 1]) }
            T("표시 ${at + 1} / ${stops.size}", 14.sp, Modifier.padding(horizontal = 6.dp), p.view, FontWeight.Bold, 1)
            BarTap(Glyph.RIGHT, "다음 표시", enabled = at < stops.lastIndex, tint = p.view) { r.visit(stops[at + 1]) }
            Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 24.dp).background(p.ln))
            Box(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).tap { r.leaveStops(true) }.semantics(mergeDescendants = true) { contentDescription = "보던 곳으로 돌아가기" }.padding(horizontal = 10.dp), Alignment.Center) { T("돌아가기", 14.sp, weight = FontWeight.Medium, lines = 1) }
            BarTap(Glyph.CLOSE, "표시 넘겨 보기 끝내기") { r.leaveStops(false) }
        }
        else if (kr.itda.ui.LocalSpace.current.fold && !r.finding) Unit
        else if (!r.full) PagePillRead(r, doc, wide, ready, Modifier.align(Alignment.BottomCenter))
        // 메뉴가 없을 때도 몇 쪽인지는 보인다
        else Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).height(40.dp).tap("목차와 쪽 보기") { r.sheet = ReadSheet.Contents }.padding(horizontal = 14.dp), Alignment.Center) {
            T("${r.book.current + 1} / ${doc.sheets.size}", 13.sp, Modifier.clip(RoundedCornerShape(10.dp)).background(p.sf.copy(alpha = .82f)).padding(horizontal = 9.dp, vertical = 2.dp), p.mut, FontWeight.Medium)
        }
        if (at < 0) BackChip(r.book.cameFrom, Modifier.align(Alignment.BottomCenter).padding(bottom = if (r.full) 50.dp else 72.dp), p.view, { r.book.cameFrom = null }) { r.go(it) }
        // 발췌를 쥐면 오리는 모양을 고른다. 끄는 동안에는 가리지 않는다
        if ((r.tool == ReadTool.CLIP || r.pieces.isNotEmpty()) && !r.picking && r.pick == null) Column(Modifier.align(Alignment.TopCenter).padding(top = (if (r.full) 0.dp else top) + 6.dp, start = 8.dp, end = 8.dp).shadow(6.dp, RoundedCornerShape(16.dp)).background(p.sf).hold().padding(4.dp).width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
            if (r.pieces.isNotEmpty()) Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T("조각 ${r.pieces.size}개에 이어 붙일 곳을 고르세요", 14.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); IconTap(Glyph.CLOSE, "이어 오리기 그만", size = 18.dp, box = 44.dp) { r.unhold() }
            }
            Row(Modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Segments(CutShapes, if (r.tool == ReadTool.CLIP) r.cutFree else null) { r.cutFree(it); if (r.tool != ReadTool.CLIP) r.take(ReadTool.CLIP) }
            Box(Modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).tap { r.pickPage() }.padding(horizontal = 12.dp), Alignment.Center) { T("이 쪽 통째로", 14.sp, color = p.view, weight = FontWeight.Bold, lines = 1) }
        } }
        if (r.panel) Box(Modifier.align(Alignment.TopStart).padding(top = top).padding(6.dp).heightIn(max = maxHeight - top - 12.dp)) {
            if (r.tool == ReadTool.ERASER) Worn(3) { EraserPanel(r.root.ink, Modifier.widthIn(max = 420.dp), emptying(r.book, doc.sheets.getOrNull(r.book.current)?.page?.id)) } else ToolCard(Modifier.widthIn(max = 400.dp)) {
                MarkPanel(r)
            }
        }
        TableBar(r.book, Modifier.align(Alignment.BottomCenter).padding(bottom = if (r.full) 50.dp else 72.dp), p.view, p.viewB, true)
        if (r.tabling) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); r.tabling = false } })
            Box(Modifier.align(Alignment.TopStart).padding(top = top).padding(6.dp).heightIn(max = maxHeight - top - 12.dp)) { TablePick(r.book, r::middle) { r.tabling = false } }
        }
        if (r.tool == ReadTool.PEN) { PenMenus(r, doc, { stage }, if (r.full) 0.dp else top); Worn(3) { PenPanels(r.book, r.root.ink.viewer, null, if (wide) null else ({ r.tabling = true })) } }
        val pick = r.pick
        val page = pick?.let { x -> doc.sheets.find { it.page.id == x.pageId }?.page }
        if (pick != null && page != null && !r.picking && r.sheet == null && pick.boxes.isNotEmpty()) Box(Modifier.matchParentSize()) {
            Box(Modifier.layout { m, limits ->
                r.moved // 쪽이 움직이면 따라간다
                val card = m.measure(limits.copy(minWidth = 0, minHeight = 0, maxWidth = minOf(312.dp.roundToPx(), limits.maxWidth - 16.dp.roundToPx())))
                val s = stage; val f = r.frames[pick.pageId]
                layout(limits.maxWidth, limits.maxHeight) {
                    if (s == null || f == null || !s.isAttached || !f.isAttached) return@layout
                    val b = pick.boxes.around(); val k = f.size.width / page.width
                    val a = s.localPositionOf(f, Offset(b.x * k, b.y * k)); val z = s.localPositionOf(f, Offset((b.x + b.w) * k, (b.y + b.h) * k))
                    val box = Rect(minOf(a.x, z.x), minOf(a.y, z.y), maxOf(a.x, z.x), maxOf(a.y, z.y))
                    val gap = 16.dp.roundToPx(); val edge = 8.dp.roundToPx(); val roof = edge + if (r.full) 0 else top.roundToPx()
                    if (box.bottom < 0 || box.top > limits.maxHeight) return@layout
                    val x = (box.center.x - card.width / 2f).roundToInt().coerceIn(edge, maxOf(edge, limits.maxWidth - card.width - edge))
                    val y = when { box.top - card.height - gap >= roof -> (box.top - card.height - gap).roundToInt(); box.bottom + gap + card.height <= limits.maxHeight - edge -> (box.bottom + gap).roundToInt(); else -> roof }
                    card.place(x, y)
                }
            }) { PickCard(r, pick, target, recent, { attach(pick, it) }, pickNote, outside) }
        }
    }
}

/** 문서에 쓴 획, 도형, 가리개를 고른 메뉴. 노트와 같은 것이다 */
@Composable
private fun PenMenus(r: Reader, doc: Document, stage: () -> LayoutCoordinates?, top: Dp) {
    val model = r.book; val set = model.ink; val sheet = doc.sheets.getOrNull(model.current) ?: return
    val selection = model.picked?.takeIf { set.lasso }; val shape = set.shapeId.takeIf { set.shapes && set.shapeMenu && !set.shapePanel }?.let { id -> sheet.strokes.find { it.id == id } }
    val tape = model.tapeMenu?.let { (_, id) -> model.tapeShown?.takeIf { it.id == id } ?: sheet.strokes.find { it.id == id } }
    val b = tape?.let { inkBounds(it.points.samples) } ?: shape?.let { inkBounds(it.points.samples) } ?: selection?.items?.bounds; val id = selection?.pageId ?: sheet.page.id
    Box(Modifier.fillMaxSize()) {
        if (b == null) { if (set.lasso) SelectionTools(model, Modifier.align(Alignment.TopCenter).padding(top = top + 6.dp, start = 8.dp, end = 8.dp).softCard()); return@Box }
        val at = Modifier.layout { m, limits ->
            r.moved; val card = m.measure(limits.copy(minWidth = 0, minHeight = 0)); val s = stage(); val f = r.frames[id]; val gap = 18.dp.roundToPx() + if (shape != null) 32.dp.roundToPx() else 0
            layout(limits.maxWidth, limits.maxHeight) {
                if (s == null || f == null || !s.isAttached || !f.isAttached) return@layout
                val k = f.size.width / sheet.page.width; val a = s.localPositionOf(f, Offset(b.x * k, b.y * k)); val z = s.localPositionOf(f, Offset((b.x + b.w) * k, (b.y + b.h) * k)); val roof = top.roundToPx() + 8.dp.roundToPx()
                val y = (minOf(a.y, z.y) - card.height - gap).roundToInt().let { if (it >= roof) it else (maxOf(a.y, z.y) + gap).roundToInt() }
                card.place(((a.x + z.x) / 2 - card.width / 2).roundToInt().coerceIn(0, maxOf(0, limits.maxWidth - card.width)), y.coerceIn(roof, maxOf(roof, limits.maxHeight - card.height)))
            }
        }.widthIn(max = 344.dp).softCard()
        if (tape != null) TapeTools(model, sheet, tape, at) else if (shape != null) ShapeMenu(model, sheet, at) else SelectionTools(model, at)
    }
}

/** 형광펜의 색, 진하기, 칠하는 방식 */
@Composable
private fun ColumnScope.MarkPanel(r: Reader) {
    val p = LocalPalette.current; var making by remember { mutableStateOf(false) }; val hint = remember { r.markHint.also { r.hinted() } }
    for (row in (MARK_FILL.indices + r.ownTints).chunked(4).let { l -> if (l.last().size == 4) l + listOf(emptyList()) else l }.withIndex()) Row(Modifier.fillMaxWidth()) {
        for (c in row.value) TintDot(c, c == r.tint, r.strength, Modifier.weight(1f)) { r.paint(c) }
        val last = row.index == (MARK_FILL.size + r.ownTints.size) / 4
        if (last) Box(Modifier.weight(1f).height(48.dp).tap { making = !making }.semantics { contentDescription = "색 직접 만들기" }, Alignment.Center) { Box(Modifier.size(26.dp).border(1.5.dp, p.mut, RoundedCornerShape(13.dp)), Alignment.Center) { Icon(Glyph.ADD, 15.dp, p.mut) } }
        repeat(4 - row.value.size - if (last) 1 else 0) { Spacer(Modifier.weight(1f)) }
    }
    if (making) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        var hue by remember { mutableFloatStateOf(50f) }
        Box(Modifier.weight(1f).height(44.dp).pointerInput(Unit) {
            awaitEachGesture { val d = awaitFirstDown(); d.consume(); fun set(x: Float) { hue = (x / size.width).coerceIn(0f, 1f) * 359f }; set(d.position.x)
                do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; e.changes.firstOrNull()?.let { set(it.position.x) } } while (e.changes.any { it.pressed }) }
        }.semantics { contentDescription = "색 띠" }.drawBehind {
            drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, .5f, 1f) }), Offset(0f, size.height / 2 - 9.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 18.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()))
            val at = Offset(hue / 359f * size.width, size.height / 2); drawCircle(Color.White, 13.dp.toPx(), at); drawCircle(Color.hsv(hue, .5f, 1f), 11.dp.toPx(), at); drawCircle(Color(0x40000000), 13.dp.toPx(), at, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        })
        Box(Modifier.padding(start = 10.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(p.viewB).tap { r.ownTint(android.graphics.Color.HSVToColor(floatArrayOf(hue, .5f, 1f))); making = false }.padding(horizontal = 14.dp), Alignment.Center) { T("넣기", 14.sp, color = p.view, weight = FontWeight.Bold) }
    }
    Segments(Strength.entries.map { it to it.label }, r.strength, Modifier.fillMaxWidth().padding(top = 6.dp), fill = true) { r.thicken(it) }
    Segments(MarkWay.entries.map { it to it.label }, r.way, Modifier.fillMaxWidth().padding(top = 8.dp), fill = true) { r.sweep(it) }
    if (r.way == MarkWay.FREE || r.way == MarkWay.LINE) { Toggle(SIZED, "글자가 없는 곳은 늘 쓰던 두께예요", r.sized, r::size)
        if (r.sized) Reaches(r.cover, Color(Tint.fill(r.shade)), pick = r::reach) }
    if (hint) T("줄 맞춤과 밑줄은 글자 위를 그으면 줄에 맞춰져요. 그림 위에서는 그은 대로 칠해요.", 13.sp, Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp), p.mut)
}

@Composable
private fun TintDot(c: Int, on: Boolean, strength: Strength, modifier: Modifier, pick: () -> Unit) {
    val p = LocalPalette.current
    Box(modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.viewB else Color.Transparent).selectable(on, role = Role.RadioButton, onClick = pick).semantics { contentDescription = "형광펜 ${if (c < 0) "내 색" else MARK_NAMES[c]}" }, Alignment.Center) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).background(Color(Tint.fill(Tint.of(c, strength)))).border(if (on) 2.dp else 1.dp, if (on) p.view else Color(0x20000000), RoundedCornerShape(13.dp)))
    }
}

/** 고른 자리의 색. 옆으로 밀면 나머지 색이 나온다 */
@Composable
private fun Tints(value: Int?, own: List<Int>, more: @Composable () -> Unit, pick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { for (c in own + MARK_FILL.indices) TintDot(c, c == value, Strength.MIDDLE, Modifier.width(42.dp)) { pick(c) } }
        more()
    }
}

/** 고른 뒤에 할 일을 한곳에 모은다 */
@Composable
private fun PickCard(r: Reader, pick: Pick, target: Note?, recent: List<Note>, attach: (Note?) -> Unit, notes: () -> Unit, outside: Outside?) {
    val p = LocalPalette.current; val context = LocalContext.current
    val old = r.marked(pick)
    if (pick.mark != null && old == null) return
    Column(Modifier.shadow(12.dp, RoundedCornerShape(18.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(18.dp)).hold().padding(6.dp)) {
        old?.memo?.takeIf { it.isNotEmpty() }?.let { HandText(it, 20.sp, Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 5.dp).heightIn(max = 140.dp).verticalScroll(rememberScrollState())) }
        if (!pick.box) Tints(old?.takeIf { it.style == MarkStyle.FILL }?.let { Tint.color(it.tint) }, r.ownTints, {
            Box(Modifier.size(46.dp, 48.dp).clip(RoundedCornerShape(12.dp)).background(if (old?.style == MarkStyle.LINE) p.viewB else Color.Transparent).tap { r.underline() }.semantics(mergeDescendants = true) { contentDescription = "밑줄" }, Alignment.Center) {
                Box(Modifier.drawBehind { drawLine(p.sun, Offset(0f, size.height), Offset(size.width, size.height), 3.dp.toPx(), StrokeCap.Round) }.padding(horizontal = 2.dp)) { T("가", 16.sp, weight = FontWeight.Bold) }
            }
        }) { r.colour(it) }
        var where by remember(pick) { mutableStateOf(false) }
        if (pick.from != null) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(11.dp)).background(p.s2)) {
            for (kind in Reader.Span.entries) {
                val on = remember(pick) { r.span(pick, kind)?.let { it.from == minOf(pick.from, pick.to!!) && it.to == maxOf(pick.from, pick.to) } == true }
                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(11.dp)).background(if (on) p.viewB else Color.Transparent).selectable(on, role = Role.RadioButton) { r.widen(kind) }, Alignment.Center) { T(kind.label, 14.sp, color = if (on) p.view else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }
            }
        }
        // 문제가 다음 쪽으로 넘어갈 때. 먼저 오린 것과 이어서 한 장으로 붙인다
        if (pick.box && old == null) Row(Modifier.fillMaxWidth().padding(bottom = 3.dp).clip(RoundedCornerShape(11.dp)).background(p.s2).height(44.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T(if (r.pieces.isEmpty()) "다음 쪽에도 이어져요?" else "조각 ${r.pieces.size + 1}개를 한 장으로 이어요", 13.sp, Modifier.weight(1f), p.mut, lines = 1)
            Box(Modifier.fillMaxHeight().tap { r.hold(pick) }.padding(horizontal = 12.dp), Alignment.Center) { T(if (r.pieces.isEmpty()) "이어 오리기" else "더 이어 오리기", 14.sp, color = p.view, weight = FontWeight.Bold, lines = 1) }
        }
        @Composable
        fun RowScope.act(t: String, on: Boolean = false, go: () -> Unit) = Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(11.dp)).background(if (on) p.noteB else Color.Transparent).clickable(role = Role.Button, onClick = go), Alignment.Center) {
            T(t, 14.sp, color = if (on) p.note else p.ink, weight = FontWeight.SemiBold, lines = 1)
        }
        fun words() {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("문서", pick.text)); r.pick = null
            outside?.say?.invoke("글을 복사했어요", null, null)
        }
        Row {
            act("노트에", where) { if (r.beside) attach(target) else where = !where }
            outside?.board?.invoke()?.let { put -> act("판에") { r.materials(pick).forEach { m -> put(m, if (pick.box) "" else pick.text.trim()) }; if (pick.box) r.pieces.clear(); r.pick = null } }
            act("잇기") { r.materials(pick).ifEmpty { null }?.let { l -> if (pick.box) r.pieces.clear(); r.pick = null; outside?.tie?.invoke(l, null) } }
            act(if (old?.memo?.isNotEmpty() == true) "메모 고치기" else "스티커") { r.sheet = ReadSheet.Memo(pick) }
            if (old == null && !pick.box && pick.text.isNotEmpty()) act("복사", go = ::words)
            if (old != null && pick.box) act("지우기") { if (r.unmark()) outside?.say?.invoke("표시를 지웠어요", null) { r.book.replay(true) } }
        }
        // 네모나 올가미로 고른 것은 그림이 먼저다. 안에 글이 있으면 글자로도 복사한다
        if (pick.box) Row {
            act("그림 복사") { r.copyPicture(pick) { ok -> outside?.say?.invoke(if (ok) PictureClip.DONE else PictureClip.FAIL, null, null) } }
            if (pick.text.isNotBlank()) act("글자 복사", go = ::words)
        }
        // 이미 칠한 글에만 있는 것
        if (old != null && !pick.box) Row {
            val on = old.id in chosen(r.root); act(if (on) "복습에서 빼기" else "복습에") { r.pick = null; r.review(old.id, !on, outside) }
            act("지우기") { if (r.unmark()) outside?.say?.invoke("표시를 지웠어요", null) { r.book.replay(true) } }
        }
        // 붙일 노트는 '노트에'를 눌렀을 때만. 맨 위가 지난번에 붙인 노트다
        if (where) {
            Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(p.ln))
            @Composable
            fun into(g: Glyph, t: String, say: String, go: () -> Unit) = Row(Modifier.fillMaxWidth().height(46.dp).tap(say, onClick = go).padding(horizontal = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(g, 18.dp, p.note); T(t, 15.sp, Modifier.weight(1f), lines = 1) }
            val words = r.root.words()
            (listOfNotNull(target) + recent.filter { it.id != target?.id }).take(3).forEach { n -> val name = n.called(words[n.id]); into(Glyph.NOTE, name, "${name}에 붙이기") { r.useNote(n.id); attach(n) } }
            into(Glyph.ADD, "새 노트", "새 노트에 붙이기") { r.useNote(""); attach(null) }
            if (recent.size > 3) into(Glyph.RIGHT, "다른 노트", "다른 노트 고르기", notes)
        }
    }
}

@Composable
private fun PagePillRead(r: Reader, doc: Document, wide: Boolean, ready: (() -> Unit) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current; val i = r.book.current; val told = LocalOutside.current
    val shape = RoundedCornerShape(16.dp)
    Row(modifier.padding(bottom = 14.dp).shadow(6.dp, shape).background(p.sf).height(48.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        // 펜은 엄지가 닿는 아래에 둔다
        if (!wide) BarTap(Glyph.PEN, "펜", tint = p.view, fill = if (r.penned) p.viewB else null) { r.panel = false; r.tabling = false; if (r.penned) r.letGo() else r.take(ReadTool.PEN) }
        BarTap(Glyph.LEFT, "이전 쪽", enabled = i > 0) { r.step(-1) }
        Row(Modifier.height(48.dp).tap { if (wide && r.mode == ReadMode.BOOK) { r.tab = ReadTab.PAGES; r.showSide(true) } else r.sheet = ReadSheet.Contents }.padding(horizontal = 6.dp).semantics(mergeDescendants = true) { contentDescription = "목차와 쪽 보기" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            T("${i + 1}쪽", 14.sp, weight = FontWeight.Bold); Icon(Glyph.UP, 14.dp, p.mut)
        }
        BarTap(Glyph.RIGHT, "다음 쪽", enabled = i < doc.sheets.lastIndex) { r.step(1) }
        if (r.book.pinned) BarTap(Glyph.HAND, "쪽 고정 풀기", tint = p.view, fill = p.viewB) { r.book.pinned = false }
        if (r.mode == ReadMode.BOTH || r.beside) return@Row
        Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 24.dp).background(p.ln))
        BarTap(Glyph.FULL, "크게 보기") { r.immerse(true); if (r.menuHint()) told?.say?.invoke("쪽을 한 번 누르면 메뉴가 돌아와요", null, null) }
        if (wide) Row(Modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).background(if (r.window) p.noteB else Color.Transparent).tap { if (r.window) r.window = false else ready { r.window = true } }.semantics(mergeDescendants = true) { contentDescription = "노트 작은 창" }.padding(start = 9.dp, end = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(Glyph.WINDOW, 21.dp, p.note); T("노트", 14.sp, color = p.note, weight = FontWeight.Medium)
        }
    }
}

/** 교재 옆의 공책. Note와 같은 편집 화면을 이 칸의 너비에 맞춰 쓴다 */
@Composable
private fun NotePane(r: Reader, modifier: Modifier, drag: Modifier, expand: (() -> Unit)?, close: () -> Unit, choose: () -> Unit) {
    val p = LocalPalette.current; val config = LocalConfiguration.current
    BoxWithConstraints(modifier.background(p.bg)) {
        val w = maxWidth.value.toInt(); val h = maxHeight.value.toInt()
        val small = remember(config, w, h) { Configuration(config).apply { screenWidthDp = w; screenHeightDp = h; smallestScreenWidthDp = minOf(w, h, 599); orientation = Configuration.ORIENTATION_PORTRAIT } }
        CompositionLocalProvider(LocalConfiguration provides small, LocalPane provides PaneDoors(drag, expand, close, choose), LocalBarRoom provides 0.dp, LocalBarOpen provides false) { Box(Modifier.pointerInput(r) { awaitEachGesture { awaitFirstDown(false, androidx.compose.ui.input.pointer.PointerEventPass.Initial); r.root.ink.viewer = false } }) { NotesScreen(r.root) } }
    }
}

/** 태블릿의 작은 창. 머리를 끌어 옮기고 오른쪽 아래를 끌어 크기를 바꾼다 */
@Composable
private fun FloatFrame(r: Reader, content: @Composable (drag: Modifier) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = LocalPalette.current; val density = LocalDensity.current.density
    val w = maxWidth.value; val h = maxHeight.value
    val start = remember(w, h) { val ww = minOf(420f, w * .46f).coerceAtLeast(300f); val hh = minOf(470f, h - 70); Rect(w - ww - 26, h - hh - 26, w - 26, h - 26) }
    fun fit(b: Rect): Rect { val ww = b.width.coerceIn(300f, w - 8); val hh = b.height.coerceIn(minOf(260f, h - 8), h - 8); val x = b.left.coerceIn(0f, w - ww); val y = b.top.coerceIn(0f, h - hh); return Rect(x, y, x + ww, y + hh) }
    val box = fit(r.windowBox ?: start)
    val now by rememberUpdatedState(box)
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.offset(box.left.dp, box.top.dp).size(box.width.dp, box.height.dp).shadow(18.dp, shape).background(p.sf).border(1.dp, p.ln, shape).hold()) {
        content(Modifier.pointerInput(w, h) { detectDragGestures { c, d -> c.consume(); r.windowBox = fit(now.translate(d.x / density, d.y / density)) } })
        Box(Modifier.align(Alignment.BottomEnd).size(34.dp).semantics { contentDescription = "작은 창 크기" }.pointerInput(w, h) { detectDragGestures { c, d -> c.consume(); r.windowBox = fit(Rect(now.left, now.top, now.right + d.x / density, now.bottom + d.y / density)) } }.drawBehind {
            val e = 8.dp.toPx(); val l = 10.dp.toPx(); val x = size.width - e; val y = size.height - e
            drawLine(p.mut, Offset(x, y - l), Offset(x, y), 2.5.dp.toPx(), StrokeCap.Round); drawLine(p.mut, Offset(x - l, y), Offset(x, y), 2.5.dp.toPx(), StrokeCap.Round)
        })
    }
}

/** 교재 위에 뜬 공책 */
@Composable
private fun FloatNote(r: Reader, choose: () -> Unit) = FloatFrame(r) { drag ->
    NotePane(r, Modifier.fillMaxSize(), drag, { r.window = false; r.mode = ReadMode.BOTH }, { r.window = false }, choose)
}

/** 끄는 동안 손끝을 따라다니는 조각 */
@Composable
private fun Ghost(r: Reader, origin: Offset) = r.ghost?.let { at ->
    val g = r.pick
    Box(Modifier.offset { IntOffset((at.x - origin.x).roundToInt() - 90.dp.roundToPx(), (at.y - origin.y).roundToInt() - 24.dp.roundToPx()) }.width(180.dp).shadow(10.dp, RoundedCornerShape(8.dp)).background(Color.White).border(2.dp, Color(0xFF7954A5), RoundedCornerShape(8.dp)).padding(12.dp)) {
        T(g?.text?.ifBlank { null } ?: "그림", 13.sp, color = Color(0xFF202632), lines = 2)
    }
}

/** 공책 위에 뜬 교재. 고른 부분은 지금 보는 공책에 붙는다 */
@Composable
internal fun BesideBook(r: Reader, drops: DropPages) {
    val p = LocalPalette.current; val root = r.root; val book = r.book
    val outside = LocalOutside.current
    val books by root.books.seen(null)
    val texts by root.textbooks.seen(null)
    val shelf = remember(books, texts) { val t = texts.orEmpty().toSet(); books.orEmpty().filter { !it.trashed && it.id in t } }
    Follow(r, books, texts, shelf, true)
    LaunchedEffect(Unit) { r.arriveScreen() }
    DisposableEffect(Unit) { onDispose { r.pick = null; r.sheet = null; r.dropped = null; r.leaveSoon() } }
    ImportDialog(book)
    val import = pdfImport(r)
    val target = books.orEmpty().find { it.id == root.document?.note?.id }
    fun attach(x: Pick, at: DropTarget? = null) = r.clip(x, target, at) { _, title, _, undo -> outside?.say?.invoke("$title 노트에 붙였어요", null, undo) }
    SideEffect { r.dropped = { x, at -> drops.at(at)?.let { attach(x, it) } } }
    BackHandler { when { r.sheet != null -> r.sheet = null; r.pick != null -> r.pick = null; else -> r.beside = false } }
    val (hits, seeking) = search(r)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val doc = book.document
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        FloatFrame(r) { drag ->
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(48.dp).background(if (p.dark) Color(0xff343b46) else Color(0xffe4e8ef)).then(drag).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).height(48.dp).tap("다른 문서 고르기") { r.sheet = ReadSheet.Books }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        T(doc?.note?.displayTitle ?: "문서", 15.sp, Modifier.weight(1f, false), weight = FontWeight.Bold, lines = 1); Icon(Glyph.DOWN, 13.dp, p.mut)
                    }
                    if (doc != null) {
                        val on = r.tool == ReadTool.CLIP
                        BarTap(Glyph.CUT, "발췌", tint = if (on) p.onAccent else p.view, fill = if (on) p.view else null) { r.take(if (on) ReadTool.HAND else ReadTool.CLIP) }
                        BarTap(Glyph.FULL, "Viewer에서 크게 보기") { val page = doc.sheets.getOrNull(book.current)?.page?.id; outside?.read?.invoke(doc.note.id, page, null) }
                    }
                    BarTap(Glyph.CLOSE, "문서 닫기") { r.beside = false }
                }
                if (doc == null) NoBook(r, shelf, import)
                else Stage(r, doc, Modifier.weight(1f).fillMaxWidth(), false, false, remember(hits, doc.sheets) { hits.byPage(doc) }, outside, target, emptyList(), { x, _ -> attach(x) }, {}, { it() })
            }
        }
        Ghost(r, origin)
        var last by remember { mutableStateOf(r.sheet) }
        r.sheet?.let { last = it }
        BottomSheet(r.sheet != null, { r.sheet = null }) { last?.let { x -> key(x) { when (x) {
            ReadSheet.Contents -> if (doc != null) { T(doc.note.displayTitle, 19.sp, Modifier.padding(start = 4.dp, bottom = 10.dp), weight = FontWeight.Bold, lines = 1); Contents(r, doc, hits, seeking, false) }
            is ReadSheet.Memo -> MemoSheet(r, x.pick)
            else -> BooksSheet(r, shelf, import)
        } } } }
    }
}

/** 열어 둔 교재가 없을 때 */
@Composable
private fun NoBook(r: Reader, shelf: List<Note>, import: () -> Unit) {
    val p = LocalPalette.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        item { T(if (r.busy) "문서를 여는 중" else if (shelf.isEmpty()) "열 문서가 없어요" else "어떤 문서를 열까요", 20.sp, weight = FontWeight.Bold, align = TextAlign.Center)
            if (!r.busy && shelf.isEmpty()) T("PDF, 한글, 워드, 엑셀, 파워포인트, txt, md, csv 파일을 가져오면 여기에서 읽고, 고른 부분을 노트와 일정으로 보낼 수 있어요. 휴지통에 있는 문서는 책장에서 되돌릴 수 있어요.", 14.sp, Modifier.widthIn(max = 420.dp).padding(top = 8.dp), p.mut, align = TextAlign.Center)
            Spacer(Modifier.height(16.dp)) }
        if (!r.busy) {
            items(shelf, key = { it.id }) { b -> Box(Modifier.widthIn(max = 460.dp)) { BookRow(b, r.root, false) { r.open(b.id) } } }
            item { Row(Modifier.padding(vertical = 16.dp).height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.viewB).tap(onClick = import).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.PDF, 20.dp, p.view); T("PDF 가져오기", 15.sp, color = p.view, weight = FontWeight.Bold) } }
        }
    }
}

@Composable
internal fun BookRow(b: Note, model: NotesModel, on: Boolean, book: Boolean = true, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).tap(onClick = go).padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        SmallFace(b, model, book, Modifier.width(36.dp)); T(b.called(model.words()[b.id]), 15.sp, Modifier.weight(1f), weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 2)
        if (on) Icon(Glyph.OK, 20.dp, p.view)
    }
}

/** PDF를 고르고, 폴더가 있으면 넣을 폴더도 고른다. 폴더 안에서 가져오면 그 폴더에 바로 넣는다 */
@Composable
internal fun pdfImport(r: Reader, /** 주면 문서를 펴지 않는다 */ stay: (() -> Unit)? = null): () -> Unit {
    val outside = LocalOutside.current; val folders by r.root.readFolders.seen(emptyList()); val tree = remember(folders) { kr.ocrnote.data.FolderTree(folders) }
    val say = { t: String -> outside?.say?.invoke(t, null, null); Unit }
    val file = rememberLauncherForActivityResult(OpenMultipleDocuments()) { l -> when { l.isEmpty() -> Unit; stay == null && r.home && r.folder in tree -> r.import(l, r.folder, say); folders.isEmpty() -> r.import(l, null, say, stay); else -> r.incoming = l } }
    if (r.incoming.isNotEmpty() && kr.itda.ui.LocalShown.current) ShelfSheet(if (r.incoming.size == 1) "어느 폴더에 넣을까요?" else "${r.incoming.size}권을 어느 폴더에 넣을까요?", { r.incoming = emptyList() }) { FolderPick(tree, r.root, true, null, false) { r.import(r.incoming, it, say, stay) } }
    return { r.sheet = null; file.launch(kr.ocrnote.pdf.Papers.MIMES) }
}
