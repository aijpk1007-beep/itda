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
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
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
import kr.itda.ui.BottomSheet
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalBarOpen
import kr.itda.ui.LocalBarRoom
import kr.itda.ui.LocalPalette
import kr.itda.ui.Pill
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.ReadText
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
internal enum class HitKind(val label: String) { TITLE("목차와 책갈피"), MARK("칠한 곳과 메모"), TEXT("본문") }
internal class Hit(val index: Int, val boxes: List<PaperBox>, val text: String, val kind: HitKind)
private fun List<Hit>.byPage(doc: Document) = filter { it.kind == HitKind.TEXT }.groupBy({ doc.sheets.getOrNull(it.index)?.page?.id.orEmpty() }, { it.boxes }).mapValues { it.value.flatten() }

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
        val found = java.util.TreeMap<Int, List<Hit>>()
        fun put(i: Int, t: ReadText) { val l = t.find(q).map { Hit(i, it.boxes, it.text, HitKind.TEXT) }; if (l.isNotEmpty() || found.containsKey(i)) { found[i] = l; hits = top + found.values.flatten() } }
        hits = top
        // 찾는 동안 새로 읽은 쪽도 바로 더한다
        launch { r.scan.fresh.collect { (page, rows) -> val i = sheets.indexOfFirst { it.page.id == page.id }; if (i >= 0) sheets[i].page.let { p -> put(i, ReadText(rows).byColumns(p.width, p.height)) } } }
        for (i in 0..(book.document?.sheets?.lastIndex ?: -1)) {
            val s = book.document?.sheets?.getOrNull(i) ?: break
            put(i, r.read(s.page))
        }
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
    val books by root.books.collectAsStateWithLifecycle(null)
    val texts by root.textbooks.collectAsStateWithLifecycle(null)
    val tabs by root.tabs.collectAsStateWithLifecycle(emptyList())
    val folders by root.folders.collectAsStateWithLifecycle(emptyList())
    val pdfs = remember(texts) { texts.orEmpty().toSet() }
    val shelf = remember(books, pdfs) { books.orEmpty().filter { !it.trashed && it.id in pdfs } }
    LaunchedEffect(Unit) { r.beside = false }
    Follow(r, books, texts, shelf, false)
    val id = r.bookId
    ImportDialog(book); ExportDialog(book.export, book.store)
    val file = rememberLauncherForActivityResult(OpenDocument()) { r.import(it) }
    val import = { r.sheet = null; file.launch(arrayOf("application/pdf")) }
    val say = { t: String -> outside?.say?.invoke(t, null, null); Unit }

    val doc = book.document
    if (r.home || doc == null && !r.busy) { ReadHome(r, shelf, folders, outside, wide, import); return }
    // 다른 문서가 잠깐 비치지 않게 한다
    if (doc == null || r.coming != null && r.coming != doc.note.id && r.busy) { Box(Modifier.fillMaxSize(), Alignment.Center) { T("문서를 여는 중", 14.sp, color = LocalPalette.current.mut) }; return }
    if (r.mode == ReadMode.BOOK && !r.window) BackupMenu(root, listOf(doc.note), editing = true)
    val target = r.target(books.orEmpty(), pdfs, tabs)
    androidx.compose.runtime.SideEffect { r.aim = target }

    /** 공책을 함께 펴기 전에 열 공책을 정한다 */
    fun ready(go: () -> Unit) {
        val now = root.document
        if (now != null && now.sheets.none { it.page.pdfId != null }) return go()
        if (target != null) root.openSoon(target.id) else { val t = "${doc.note.displayTitle.take(40)} 정리"; r.useNote(root.startBook(t)) }
        go()
    }
    fun pickNote() { r.sheet = ReadSheet.Notes(r.showsNote) { n ->
        r.sheet = null
        r.useNote(n ?: "")
        if (r.showsNote) { if (n != null) root.openSoon(n) else r.useNote(root.startBook("${doc.note.displayTitle.take(40)} 정리")) }
    } }
    fun toNote() {
        if (target != null) outside?.write?.invoke(target.id, null)
        else r.sheet = ReadSheet.Notes(true) { n -> r.sheet = null; if (n != null) outside?.write?.invoke(n, null) else outside?.write?.invoke(root.startBook("${doc.note.displayTitle.take(40)} 정리"), null) }
    }
    fun attach(p: Pick, at: DropTarget? = null) = r.clip(p, target, at) { n, title, page, undo ->
        outside?.say?.invoke("$title 노트에 붙였어요", if (r.showsNote) null else "보기" to { outside.write(n, page) }, undo)
    }
    val drops = remember { DropPages() }
    SideEffect { r.dropped = { p, at -> drops.at(at)?.let { attach(p, it) } } }

    BackHandler(r.sheet != null || r.pick != null || r.panel || r.full || r.mode == ReadMode.BOTH || r.window || r.finding) {
        when { r.sheet != null -> r.sheet = null; r.pick != null -> r.pick = null; r.panel -> r.panel = false; r.full -> r.full = false; r.finding -> r.stopFinding(); r.window -> r.window = false; else -> r.mode = ReadMode.BOOK }
    }

    val (hits, seeking) = search(r)
    val byPage = remember(hits, doc.sheets) { hits.byPage(doc) }

    val config = LocalConfiguration.current
    val screen = config.screenWidthDp
    val flat = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val both = r.mode == ReadMode.BOTH && wide
    val side = wide && !both && (r.side ?: (screen >= 1280)) && !r.full
    val spread = wide && flat && !both && !r.window
    var origin by remember { mutableStateOf(Offset.Zero) }
    val p = LocalPalette.current

    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val menus = @Composable {
            if (wide) ReadTabs(r, shelf, doc) { r.sheet = ReadSheet.Books }
            ReadTools(r, wide) { say("가져갈 부분을 둘러싸세요") }
            FormBar(r, doc, books.orEmpty(), outside)
        }
        if (!both) {
            // 메뉴는 쪽 위에 덮인다. 사라졌다 나타나도 읽던 글은 움직이지 않는다
            val density = LocalDensity.current
            var high by remember(wide) { mutableStateOf(if (wide) 168.dp else 178.dp) }
            val hide = remember(r) { HideOnScroll(with(density) { 36.dp.toPx() }) { r.immerse(true) } }
            SideEffect { hide.on = !r.full && !side && !r.window && !r.finding && r.tool == ReadTool.HAND && r.sheet == null && r.pick == null && r.layout == ReadLayout.SCROLL }
            val room = sideWidth(r.sideRoom, screen)
            SideDock(side, room, screen, r::showSide, r::sideRoom, Modifier.fillMaxSize(), wide && !r.full, tab = Modifier.padding(end = 20.dp), panel = {
                Box(Modifier.fillMaxSize().padding(start = 18.dp, end = 14.dp, top = 64.dp)) { Contents(r, doc, hits, seeking, true) }
            }) {
                Stage(r, doc, Modifier.fillMaxSize().then(if (wide && !r.full) Modifier.clip(Card(if (side) 0.dp else 8.dp)) else Modifier).nestedScroll(hide), spread, wide, byPage, outside, target, ::attach, ::pickNote, ::ready, high)
            }
            AnimatedVisibility(!r.full, enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(160)), exit = slideOutVertically(tween(220)) { -it } + fadeOut(tween(200))) {
                Column(Modifier.onSizeChanged { high = with(density) { it.height.toDp() } }) {
                    Column(Modifier.background(p.bg).hold()) { ReadHeader(r, doc, wide, side, outside, ::toNote, ::ready); if (r.finding) FindBar(r, hits, seeking, side) }
                    Row { Column(Modifier.weight(1f).then(if (wide) Modifier.background(p.bg).padding(start = 8.dp, end = if (side) 0.dp else 8.dp).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)) else Modifier).hold()) { menus() }; if (side) Spacer(Modifier.width(room)) }
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            ReadHeader(r, doc, wide, side, outside, ::toNote, ::ready)
            if (r.finding) FindBar(r, hits, seeking, side)
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 8.dp, end = 8.dp).clip(RoundedCornerShape(16.dp))) {
                    menus()
                    val stage = @Composable { m: Modifier -> Stage(r, doc, m, spread, wide, byPage, outside, target, ::attach, ::pickNote, ::ready, 0.dp) }
                    val note = @Composable { m: Modifier -> CompositionLocalProvider(LocalDropPages provides drops) { NotePane(r, m, Modifier, null, { r.mode = ReadMode.BOOK }, ::pickNote) } }
                    if (flat) Row(Modifier.weight(1f)) { stage(Modifier.weight(1f).fillMaxHeight()); Spacer(Modifier.width(6.dp)); note(Modifier.weight(1f).fillMaxHeight()) }
                    else { stage(Modifier.weight(1f).fillMaxWidth()); Spacer(Modifier.height(6.dp)); note(Modifier.weight(1f).fillMaxWidth()) }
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
                is ReadSheet.Notes -> NotesSheet(x, books.orEmpty().filter { !it.trashed && it.formId == null && it.id !in pdfs }, target?.id)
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
    @Composable
    fun tie(modifier: Modifier) { if (outside != null) TieLabel(outside.tied(doc.note.id, page.id), modifier, 48.dp) { outside.tie(r.materials()) { r.take(ReadTool.CLIP); outside.say("이을 부분을 둘러 주세요", null, null) } } }
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = LocalBarRoom.current, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (LocalBarOpen.current) return@Row
        if (LocalBarBack.current) Spacer(Modifier.width(4.dp)) else BackTile("문서 닫고 뒤로", p.view, p.viewB) { outside?.leave?.invoke() }
        Column(Modifier.weight(1f)) {
            Row(Modifier.tap("최근 문서") { r.sheet = ReadSheet.Books }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T(doc.note.displayTitle, 16.sp, Modifier.weight(1f, false), weight = FontWeight.Bold, lines = 1)
                Icon(Glyph.DOWN, 13.dp, p.mut)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("${page.position + 1}쪽", 12.sp, color = p.mut, lines = 1)
            }
        }
        if (wide) {
            Pill(listOf(0 to "문서", 1 to "나란히", 2 to "노트"), if (r.mode == ReadMode.BOTH) 1 else 0, p.view, Modifier.padding(horizontal = 6.dp)) {
                r.window = false
                when (it) { 0 -> r.mode = ReadMode.BOOK; 1 -> ready { r.mode = ReadMode.BOTH; r.pick = null }; else -> note() }
            }
            tie(Modifier.widthIn(max = 220.dp))
            if (r.mode == ReadMode.BOOK) BarTap(Glyph.SIDE, if (side) "옆줄 닫기" else "옆줄 열기", tint = if (side) p.view else null, fill = if (side) p.viewB else null) { r.showSide(!side) }
        }
        BarTap(Glyph.FIND, "글자 찾기", tint = if (r.finding) p.view else null, fill = if (r.finding) p.viewB else null) { if (r.finding) r.stopFinding() else r.finding = true }
        BarTap(Glyph.MORE, "더보기") { r.panel = false; r.sheet = ReadSheet.More }
    }
    if (!wide) Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Pill(listOf(0 to "문서", 2 to "노트"), 0, p.view, Modifier.weight(1f), fill = true) { if (it == 2) note() }
        tie(Modifier.widthIn(max = 170.dp))
    }
}

/** 아래로 읽어 내려가면 메뉴를 치운다. 다시 부르는 것은 누르거나 뒤로 가기다 */
private class HideOnScroll(private val reach: Float, private val hide: () -> Unit) : NestedScrollConnection {
    var on = false
    private var far = 0f
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!on || source != NestedScrollSource.UserInput || consumed.y >= 0f) { far = 0f; return Offset.Zero }
        far -= consumed.y; if (far > reach) { far = 0f; hide() }
        return Offset.Zero
    }
}
/** 태블릿에서 메뉴가 있을 때 쪽이 놓이는 판의 테두리. 안의 것은 움직이지 않고 둘레만 가린다 */
private class Card(private val end: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = with(density) { val c = CornerRadius(16.dp.toPx()); Outline.Rounded(RoundRect(8.dp.toPx(), 0f, size.width - end.toPx(), size.height - 8.dp.toPx(), CornerRadius.Zero, CornerRadius.Zero, c, c)) }
}

/** 태블릿에서 열어 둔 교재 */
@Composable
private fun ReadTabs(r: Reader, shelf: List<Note>, doc: Document, add: () -> Unit) {
    val p = LocalPalette.current
    val open = r.opened.mapNotNull { id -> shelf.find { it.id == id } }.ifEmpty { listOf(doc.note) }
    Row(Modifier.fillMaxWidth().height(46.dp).background(if (p.dark) p.s2 else Desk), verticalAlignment = Alignment.Bottom) {
        Row(Modifier.weight(1f, false).horizontalScroll(rememberScrollState())) {
            for (b in open) {
                val on = b.id == doc.note.id
                Row(Modifier.width(210.dp).height(42.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(if (on) p.sf else Color.Transparent)
                    .selectable(on, !r.busy, Role.Tab) { if (!on) r.open(b.id) }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(b.displayTitle, 14.sp, Modifier.weight(1f), if (on) p.ink else p.mut, if (on) FontWeight.Bold else FontWeight.Normal, 1)
                    if (open.size > 1) IconTap(Glyph.CLOSE, "${b.displayTitle} 탭 닫기", size = 14.dp, box = 40.dp, color = p.mut) { r.shut(b.id) }
                }
            }
        }
        IconTap(Glyph.ADD, "다른 문서 열기", size = 20.dp, box = 44.dp, color = p.mut, onClick = add)
    }
}

@Composable
private fun ReadTools(r: Reader, wide: Boolean, first: () -> Unit) {
    val p = LocalPalette.current
    val box = if (wide) 48.dp else 46.dp
    @Composable
    fun tool(t: ReadTool, g: Glyph) = BarTap(g, t.label, Modifier.padding(end = if (wide) 4.dp else 0.dp), box = box, tint = if (r.tool == t) p.view else null, fill = if (r.tool == t) p.viewB else null) { r.take(t) }
    Row(Modifier.fillMaxWidth().height(56.dp).background(p.sf).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        tool(ReadTool.HAND, Glyph.HAND); tool(ReadTool.PEN, Glyph.PEN); tool(ReadTool.HIGHLIGHT, Glyph.MARKER); tool(ReadTool.ERASER, Glyph.ERASER)
        val on = r.tool == ReadTool.CLIP
        Row(Modifier.padding(start = 4.dp).height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.viewB else Color.Transparent).clickable(role = Role.Button) { if (r.firstClip()) first(); r.take(if (on) ReadTool.HAND else ReadTool.CLIP) }.padding(start = 10.dp, end = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(Glyph.CUT, 20.dp, if (on) p.view else p.ink); T("발췌", 14.sp, color = if (on) p.view else p.ink, weight = FontWeight.Bold, lines = 1)
        }
        Spacer(Modifier.weight(1f))
        BarTap(Glyph.UNDO, "되돌리기", enabled = !r.busy && r.book.history.canUndo) { r.pick = null; r.book.replay(true) }
        BarTap(Glyph.REDO, "다시 하기", enabled = !r.busy && r.book.history.canRedo) { r.pick = null; r.book.replay(false) }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
}

/** 쪽이 놓이는 자리와 그 위에 뜨는 것들 */
@Composable
private fun Stage(r: Reader, doc: Document, modifier: Modifier, spread: Boolean, wide: Boolean, hits: Map<String, List<PaperBox>>, outside: Outside?, target: Note?, attach: (Pick, DropTarget?) -> Unit, pickNote: () -> Unit, ready: (() -> Unit) -> Unit, top: Dp = 0.dp) {
    val p = LocalPalette.current
    var stage by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val taps = PageTaps(
        clip = { c -> if (r.showsNote) r.root.openSoon(c.noteId, c.destination) else outside?.write?.invoke(c.noteId, c.destination) },
        parts = { outside?.parts?.invoke(doc.note.id, it).orEmpty() },
        center = { c, o -> stage?.takeIf { it.isAttached }?.let { s ->
            val at = s.localPositionOf(c, o); val ok = at.x / s.size.width in .25f..75f / 100 && at.y / s.size.height in .3f..7f / 10
            if (ok && r.menuHint()) outside?.say?.invoke("쪽을 한 번 누르면 메뉴가 돌아와요", null, null); ok } == true })
    BoxWithConstraints(modifier.onGloballyPositioned { stage = it }) {
        ReadPages(r, doc, spread, !wide, hits, taps, top)
        if (!r.full) PagePillRead(r, doc, wide, ready, Modifier.align(Alignment.BottomCenter))
        // 메뉴가 없을 때도 몇 쪽인지는 보인다
        else Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).height(40.dp).tap("목차와 쪽 보기") { r.sheet = ReadSheet.Contents }.padding(horizontal = 14.dp), Alignment.Center) {
            T("${r.book.current + 1} / ${doc.sheets.size}", 13.sp, Modifier.clip(RoundedCornerShape(10.dp)).background(p.sf.copy(alpha = .82f)).padding(horizontal = 9.dp, vertical = 2.dp), p.mut, FontWeight.Medium)
        }
        BackChip(r.book.cameFrom, Modifier.align(Alignment.BottomCenter).padding(bottom = if (r.full) 50.dp else 72.dp), p.view, { r.book.cameFrom = null }) { r.go(it) }
        if (r.panel) Box(Modifier.align(Alignment.TopStart).padding(top = top).padding(6.dp).heightIn(max = maxHeight - top - 12.dp)) {
            if (r.tool == ReadTool.PEN) BrushPanel(r.root.ink, Modifier.widthIn(max = 420.dp)) else ToolCard(Modifier.widthIn(max = 400.dp)) {
                MarkPanel(r)
            }
        }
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
            }) { PickCard(r, pick, target, { attach(pick, null) }, pickNote, outside) }
        }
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
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { for (c in own + MARK_FILL.indices) TintDot(c, c == value, Strength.MIDDLE, Modifier.width(46.dp)) { pick(c) } }
        more()
    }
}

/** 고른 뒤에 할 일을 한곳에 모은다 */
@Composable
private fun PickCard(r: Reader, pick: Pick, target: Note?, attach: () -> Unit, notes: () -> Unit, outside: Outside?) {
    val p = LocalPalette.current; val context = LocalContext.current
    val old = r.marked(pick)
    if (pick.mark != null && old == null) return
    Column(Modifier.shadow(12.dp, RoundedCornerShape(18.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(18.dp)).hold().padding(6.dp)) {
        old?.memo?.takeIf { it.isNotEmpty() }?.let { T(it, 15.sp, Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 5.dp).heightIn(max = 140.dp).verticalScroll(rememberScrollState())) }
        if (!pick.box) Tints(old?.takeIf { it.style == MarkStyle.FILL }?.let { Tint.color(it.tint) }, r.ownTints, {
            Box(Modifier.size(46.dp, 48.dp).clip(RoundedCornerShape(12.dp)).background(if (old?.style == MarkStyle.LINE) p.viewB else Color.Transparent).tap { r.underline() }.semantics(mergeDescendants = true) { contentDescription = "밑줄" }, Alignment.Center) {
                Box(Modifier.drawBehind { drawLine(p.sun, Offset(0f, size.height), Offset(size.width, size.height), 3.dp.toPx(), StrokeCap.Round) }.padding(horizontal = 2.dp)) { T("가", 16.sp, weight = FontWeight.Bold) }
            }
        }) { r.colour(it) }
        Row {
            @Composable
            fun RowScope.act(g: Glyph, t: String, main: Boolean = false, go: () -> Unit) = Column(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(if (main) p.noteB else Color.Transparent).clickable(role = Role.Button, onClick = go).padding(vertical = 7.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                Icon(g, 22.dp, if (main) p.note else p.ink); T(t, 12.sp, color = if (main) p.note else p.ink, weight = if (main) FontWeight.Bold else FontWeight.Normal, lines = 1, align = TextAlign.Center)
            }
            act(Glyph.NOTE, "노트에", true, attach)
            act(Glyph.TIE, "잇기") { r.material(pick)?.let { m -> r.pick = null; outside?.tie?.invoke(listOf(m), null) } }
            act(Glyph.MEMO, if (old?.memo?.isNotEmpty() == true) "메모 고치기" else "스티커") { r.sheet = ReadSheet.Memo(pick) }
            if (old != null) act(Glyph.TRASH, "지우기") { if (r.unmark()) outside?.say?.invoke("표시를 지웠어요", null) { r.book.replay(true) } }
            else if (pick.text.isNotEmpty()) act(Glyph.COPY, "복사") {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("문서", pick.text)); r.pick = null
                outside?.say?.invoke("글을 복사했어요", null, null)
            }
        }
        if (r.beside) return@Column
        Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(1.dp).background(p.ln))
        Row(Modifier.fillMaxWidth().height(44.dp).tap("붙일 노트 바꾸기", onClick = notes).padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            T("붙일 노트", 13.sp, color = p.mut); T(target?.displayTitle ?: "새 노트", 13.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); Icon(Glyph.DOWN, 14.dp, p.mut)
        }
    }
}

@Composable
private fun PagePillRead(r: Reader, doc: Document, wide: Boolean, ready: (() -> Unit) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current; val i = r.book.current
    val shape = RoundedCornerShape(16.dp)
    Row(modifier.padding(bottom = 14.dp).shadow(6.dp, shape).background(p.sf).height(48.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        BarTap(Glyph.LEFT, "이전 쪽", enabled = i > 0) { r.step(-1) }
        Row(Modifier.height(48.dp).tap { if (wide && r.mode == ReadMode.BOOK) { r.tab = ReadTab.PAGES; r.showSide(true) } else r.sheet = ReadSheet.Contents }.padding(horizontal = 6.dp).semantics(mergeDescendants = true) { contentDescription = "목차와 쪽 보기" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            T("${i + 1}쪽", 14.sp, weight = FontWeight.Bold); Icon(Glyph.UP, 14.dp, p.mut)
        }
        BarTap(Glyph.RIGHT, "다음 쪽", enabled = i < doc.sheets.lastIndex) { r.step(1) }
        if (r.book.pinned) BarTap(Glyph.HAND, "쪽 고정 풀기", tint = p.view, fill = p.viewB) { r.book.pinned = false }
        if (r.mode == ReadMode.BOTH || r.beside) return@Row
        Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 24.dp).background(p.ln))
        BarTap(Glyph.FULL, "몰입 보기") { r.immerse(true) }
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
        CompositionLocalProvider(LocalConfiguration provides small, LocalPane provides PaneDoors(drag, expand, close, choose), LocalBarRoom provides 0.dp, LocalBarOpen provides false) { NotesScreen(r.root) }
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
    val books by root.books.collectAsStateWithLifecycle(null)
    val texts by root.textbooks.collectAsStateWithLifecycle(null)
    val shelf = remember(books, texts) { val t = texts.orEmpty().toSet(); books.orEmpty().filter { !it.trashed && it.id in t } }
    Follow(r, books, texts, shelf, true)
    LaunchedEffect(Unit) { r.arriveScreen() }
    DisposableEffect(Unit) { onDispose { r.pick = null; r.sheet = null; r.dropped = null; r.leaveSoon() } }
    ImportDialog(book)
    val file = rememberLauncherForActivityResult(OpenDocument()) { r.import(it) }
    val import = { r.sheet = null; file.launch(arrayOf("application/pdf")) }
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
                        BarTap(Glyph.CUT, "네모로 고르기", tint = if (on) p.onAccent else p.view, fill = if (on) p.view else null) { r.take(if (on) ReadTool.HAND else ReadTool.CLIP) }
                        BarTap(Glyph.FULL, "Viewer에서 크게 보기") { val page = doc.sheets.getOrNull(book.current)?.page?.id; outside?.read?.invoke(doc.note.id, page, null) }
                    }
                    BarTap(Glyph.CLOSE, "문서 닫기") { r.beside = false }
                }
                if (doc == null) NoBook(r, shelf, import)
                else Stage(r, doc, Modifier.weight(1f).fillMaxWidth(), false, false, remember(hits, doc.sheets) { hits.byPage(doc) }, outside, target, ::attach, {}, { it() })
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
            if (!r.busy && shelf.isEmpty()) T("PDF를 가져오면 여기에서 읽고, 고른 부분을 노트와 일정으로 보낼 수 있어요. 휴지통에 있는 문서는 책장에서 되돌릴 수 있어요.", 14.sp, Modifier.widthIn(max = 420.dp).padding(top = 8.dp), p.mut, align = TextAlign.Center)
            Spacer(Modifier.height(16.dp)) }
        if (!r.busy) {
            items(shelf, key = { it.id }) { b -> Box(Modifier.widthIn(max = 460.dp)) { BookRow(b, false) { r.open(b.id) } } }
            item { Row(Modifier.padding(vertical = 16.dp).height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.viewB).tap(onClick = import).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.PDF, 20.dp, p.view); T("PDF 가져오기", 15.sp, color = p.view, weight = FontWeight.Bold) } }
        }
    }
}

@Composable
internal fun BookRow(b: Note, on: Boolean, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).tap(onClick = go).padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        BookCover(b.cover, null, Modifier.width(36.dp)); T(b.displayTitle, 15.sp, Modifier.weight(1f), weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 2)
        if (on) Icon(Glyph.OK, 20.dp, p.view)
    }
}
