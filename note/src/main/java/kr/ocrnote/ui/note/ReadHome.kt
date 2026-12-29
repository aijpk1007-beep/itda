package kr.ocrnote.ui.note

import kr.itda.ui.LocalBarBack
import kr.itda.ui.BackTile
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.data.Folder
import kr.ocrnote.data.FolderTree
import kr.ocrnote.data.Note
import kr.ocrnote.data.SearchHit
import kr.ocrnote.data.SearchKind
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.core.note.findMatch
import kotlinx.coroutines.delay

/** 최근에 연 차례. 아직 연 적이 없는 것은 넣지 않는다 */
internal fun Reader.recent(shelf: List<Note>): List<Note> {
    val last = lastBook()
    return shelf.filter { it.formId == null }.mapNotNull { b -> root.views.getLong("${b.id}.opened", if (b.id == last) 1 else 0).takeIf { it > 0 }?.let { b to it } }.sortedByDescending { it.second }.map { it.first }
}

private enum class ReadOrder(val label: String, val down: Boolean) { READ("최근 읽은 순", true), NAME("이름순", false), ADDED("넣은 순", true) }
private enum class Reading(val label: String) { ALL("모두"), NOW("읽는 중"), NEW("안 읽음"), DONE("다 읽음") }

/** Viewer의 첫 화면. 이어 읽을 문서와 오늘 쓸 문서 아래에 폴더와 문서를 놓는다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReadHome(r: Reader, shelf: List<Note>, folders: List<Folder>, outside: Outside?, wide: Boolean, import: () -> Unit) {
    val p = LocalPalette.current; val root = r.root
    val pages by root.pageCounts.seen(emptyList())
    val tree = remember(folders) { FolderTree(folders) }
    val books = remember(shelf) { shelf.filter { it.formId == null } }
    val count = remember(pages) { pages.associate { it.noteId to it.count } }
    var folder by r::folder
    val every by root.books.seen(emptyList())
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("library", 0)
    var view by remember { mutableStateOf(prefs.shelfView("viewer.view")) }
    var order by remember { mutableStateOf(ReadOrder.entries.find { it.name == prefs.getString("viewer.order", null) } ?: ReadOrder.READ) }
    var turned by remember { mutableStateOf(prefs.getBoolean("viewer.turned", false)) }
    var shut by remember { mutableStateOf(prefs.getBoolean("viewer.folders.shut", false)) }
    var reading by rememberSaveable { mutableStateOf(Reading.ALL) }; var star by rememberSaveable { mutableStateOf(false) }; var trash by rememberSaveable { mutableStateOf(false) }
    val hand = remember { ShelfHand() }; var drawer by rememberSaveable { mutableStateOf(false) }; var treeSide by remember { mutableStateOf(treeOpen(prefs)) }
    val pdfs by root.textbooks.seen(emptyList()); val gone = remember(every, pdfs) { val x = pdfs.toSet(); every.filter { it.trashed && it.formId == null && it.id in x } }
    var up by rememberSaveable { mutableStateOf("") }
    var folderMenu by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by rememberSaveable { mutableStateOf<String?>(null) }
    val inside = tree[folder]; val outer = tree.above(folder); val act = shelver(root)
    var spread by remember { mutableStateOf(prefs.getBoolean("viewer.folders.all", false)) }
    root.desk?.let { d -> if (d.viewer) { Organize(d, tree, books, root, books.mapTo(HashSet()) { it.id }, emptyMap()) { root.desk = null }; return } }
    // 이름뿐 아니라 읽어 둔 글자에서도 찾는다
    LaunchedEffect(Unit) { r.scan.resume() }
    BackHandler(hand.picked != null || trash || star || inside != null || reading != Reading.ALL) { if (hand.picked != null) hand.picked = null else if (trash) trash = false else if (reading != Reading.ALL || star) { reading = Reading.ALL; star = false } else folder = outer }
    (books + gone).find { it.id == menu }?.let { n -> BookActions(n, folders, root, viewer = true) { menu = null } }
    val recent = r.recent(books); val totals = remember(tree, books) { tree.totals(books, true) }
    /** 마지막에 보던 쪽 번호와 전체 쪽 수 */
    // 다른 탭에서 읽고 와도 쪽 번호가 맞게, 다시 보일 때 새로 읽는다
    val shown = kr.itda.ui.LocalShown.current
    if (!shown) SideEffect { reading = Reading.ALL; star = false; trash = false; drawer = false; hand.reset(); up = ""; folderMenu = null; menu = null }
    fun at(b: Note): Pair<Int, Int> = ((if (shown) r.lastPage(b.id) else 0) + 1).let { i -> val n = count[b.id] ?: 0; minOf(i, maxOf(n, 1)) to n }
    fun opened(b: Note) = root.views.getLong("${b.id}.opened", 0)
    fun state(b: Note) = at(b).let { (i, n) -> if (opened(b) == 0L && i <= 1) Reading.NEW else if (n > 0 && i >= n) Reading.DONE else Reading.NOW }
    fun sorted(l: List<Note>) = when (order) { ReadOrder.READ -> l.sortedWith(compareBy({ opened(it) }, { it.createdAt })); ReadOrder.NAME -> l.sortedWith(compareBy(kr.ocrnote.core.note.naturalNames) { it.plainTitle }); ReadOrder.ADDED -> l.sortedBy { it.createdAt } }.let { if (order.down != turned) it.reversed() else it }
    val list = view == ShelfView.LIST; val big = view == ShelfView.BIG
    fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, { GridItemSpan(maxLineSpan) }) { Box(Modifier.wrapContentWidth(Alignment.Start)) { content() } }
    fun LazyGridScope.head(t: String) = wide("h$t") { T(t, 14.sp, Modifier.padding(top = 10.dp), p.mut, FontWeight.Medium) }
    @Composable
    fun page(b: Note, modifier: Modifier) = PagePicture(root, b.id, null, b.updatedAt to root.views.getString("${b.id}.page", null), modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, p.ln, RoundedCornerShape(8.dp))) {}
    val work = ShelfWork(root, hand, true, tree, outside, act)
    // 옆에 파일트리가 있으면 폴더 그림 줄이 없으니 모두에는 폴더 안의 것도 놓는다
    val screen = androidx.compose.ui.platform.LocalConfiguration.current; var broad by remember { mutableStateOf(screen.screenWidthDp.dp >= TREE_ROOM) }; val side = broad && treeSide; val narrowed = reading != Reading.ALL || star
    fun fit(b: Note) = (reading == Reading.ALL || state(b) == reading) && (!star || b.favorite)
    val rows = if (trash) gone.sortedByDescending { it.updatedAt } else sorted(books.filter { b -> fit(b) && if (inside != null) (if (narrowed) tree.within(b.shelfId, inside.id) else b.shelfId == inside.id) else narrowed || side || b.shelfId !in tree })
    SideEffect { hand.rows = rows.map { it.id } }
    fun visit(at: String) { drawer = false; hand.picked = null; reading = Reading.ALL; trash = at == Twig.GONE; star = at == Twig.STAR; folder = at.takeIf { it in tree } }
    fun drop(ids: Set<String>, at: Offset) { hand.spots.entries.firstOrNull { (k, x) -> x.contains(at) && k in tree }?.let { work.move(books.filter { b -> b.id in ids }, it.key) } }
    fun LazyGridScope.covers(l: List<Note>) = items(l, { it.id }) { b ->
        val picked = hand.picked?.contains(b.id); val mark: ((Boolean) -> Unit)? = if (trash) null else { on -> work.star(b, on) }; val home = tree[b.shelfId]?.plainName?.takeIf { b.shelfId != folder }
        val press = Modifier.shelfHold(hand, b, broad, trash, { x, y -> drop(x, y) }).alpha(if (hand.drag?.ids?.contains(b.id) == true) .35f else 1f).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { if (hand.held) Unit else if (hand.picked != null) hand.tap(b.id) else if (trash) menu = b.id else r.open(b.id) }.semantics { if (picked != null) selected = picked }
        val (i, n) = at(b); val paged = b.showsPage(true, false)
        val where = if (n == 0) "" else when (state(b)) { Reading.NOW -> "$i / ${n}쪽"; Reading.DONE -> "다 읽음"; else -> "${n}쪽" }
        if (list) Row(press.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (picked != null) Box(Modifier.size(34.dp, 48.dp), Alignment.Center) { ShelfTick(picked, p.view) }
            Box(Modifier.width(42.dp), Alignment.Center) { SmallFace(b, root, true, Modifier.width(38.dp)) }; Column(Modifier.weight(1f)) { T(b.displayTitle, 16.sp, weight = FontWeight.SemiBold, lines = 2); home?.let { T(it, 13.sp, Modifier.padding(top = 1.dp), p.mut, lines = 1) } }; T(where, 13.sp, color = p.mut, lines = 1); mark?.let { StarTap(b, false, set = it) }
        } else Column(press) {
            Box { BookFace(b, root, true, big, Modifier.fillMaxWidth())
                // 읽은 만큼 아래가 찬다
                if (state(b) == Reading.NOW) Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 6.dp, vertical = 5.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(p.ln)) { Box(Modifier.fillMaxWidth(i.toFloat() / n).fillMaxHeight().background(p.view)) }
                CoverMarks(hand, b, p.view, mark) }
            ShelfLabel(if (paged || big) b.displayTitle else b.plainTitle.ifBlank { "제목 없음" }, b.plainTitle.isBlank(), b.displayTitle) { T(listOfNotNull(home, where.ifEmpty { null }).joinToString(", "), 12.sp, color = p.mut, lines = 1) }
        }
    }
    @Composable
    fun bar() = ShelfBar(view, order.label, order.down == turned, reading != Reading.ALL, p.view, { up = "view" }, { up = "order" }, { up = "filter" }, false, star, { star = !star }) { if (reading != Reading.ALL) Chip(reading.label, true, Glyph.CLOSE) { reading = Reading.ALL } }
    when (up) {
        "view" -> ShelfSheet("보기", { up = "" }) { for (m in ShelfView.entries) Choice(m.label, view == m, null) { view = m; prefs.edit().putString("viewer.view", m.name).apply(); up = "" } }
        "order" -> ShelfSheet("정렬", { up = "" }) {
            T("같은 것을 한 번 더 누르면 거꾸로 놓여요", 13.sp, Modifier.padding(start = 4.dp, bottom = 6.dp), p.mut)
            for (o in ReadOrder.entries) Choice(o.label, order == o, null, if (order == o) (if (o.down != turned) "↓" else "↑") else "") { turned = o == order && !turned; order = o; prefs.edit().putString("viewer.order", o.name).putBoolean("viewer.turned", turned).apply() }
        }
        "filter" -> ShelfSheet("거르기", { up = "" }) { Chips("") { for (x in Reading.entries) Chip(x.label, reading == x) { reading = x; up = "" } } }
        "folder" -> NameDialog("폴더 추가", "", { up = "" }) { root.addFolder(newFolder(tree, it, folder, true)) }
        "more" -> ShelfSheet("내 문서", { up = "" }) { WideRow("정리하기", Glyph.FOLDER) { up = ""; root.desk = Tidy(true, folder) }; WideRow("여러 개 고르기", Glyph.RIGHT) { up = ""; hand.picked = emptySet() }; WideRow("휴지통", Glyph.TRASH) { up = ""; visit(Twig.GONE) }; WideRow("새 폴더", Glyph.ADD) { up = "folder" } }
    }
    tree[folderMenu]?.let { f -> FolderMenu(f, tree, root, every.filter { it.shelfId == f.id }, true, act, { folder = f.id }, { root.desk = Tidy(true, tree.above(f.id), setOf(f.id)) }) { folderMenu = null } }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg)) {
    broad = maxWidth >= TREE_ROOM; val space = maxWidth - if (side) TREE_WIDE else 0.dp; var origin by remember { mutableStateOf(Offset.Zero) }
    val over = hand.over { it in tree }
    val at = when { trash -> Twig.GONE; star && inside == null -> Twig.STAR; else -> folder ?: Twig.ALL }
    @Composable
    fun trees(modifier: Modifier, hand: ShelfHand?) = ShelfTree(tree, books, gone.size, at, true, hand, modifier, { visit(it) }) { drawer = false; r.open(it.id) }
    Column(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        if (hand.picked != null) PickHead(hand, p.view) else Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 4.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Glyph.TREE, if (side) "파일트리 접기" else "파일트리 열기", size = 24.dp, box = 46.dp, color = if (side) p.view else p.ink) { if (broad) { treeSide = !treeSide; prefs.edit().putBoolean("tree.side", treeSide).apply() } else drawer = true }
            if (trash) BackTile("전체 문서로", p.view, p.viewB) { trash = false } else
            if (inside != null && !LocalBarBack.current) BackTile(tree[outer]?.let { "${it.plainName} 폴더로" } ?: "전체 문서로", p.view, p.viewB) { folder = outer }
            T(if (trash) "휴지통" else inside?.name ?: if (star) "즐겨찾기" else "내 문서", 20.sp, Modifier.weight(1f).padding(start = 6.dp), weight = FontWeight.Bold, lines = 1)
            IconTap(Glyph.FIND, "찾기", box = 46.dp) { outside?.find?.invoke() }
            IconTap(Glyph.ADD, "PDF 가져오기", size = 24.dp, box = 46.dp, onClick = import)
            if (books.isNotEmpty() || folders.isNotEmpty()) IconTap(Glyph.MORE, "문서 더보기", box = 46.dp) { up = "more" }
        }
        Row(Modifier.weight(1f)) {
        if (side) trees(Modifier.treeEdge(), hand)
        Column(Modifier.weight(1f)) {
        if (outer != null && !trash && !side) WayBar(tree, folder, "내 문서", Modifier.padding(horizontal = 10.dp)) { folder = it }
        val room = space - 40.dp; LazyVerticalGrid(view.cells(space), Modifier.fillMaxSize().shelfSweep(hand, r.shelf, list), r.shelf, contentPadding = PaddingValues(20.dp, 2.dp, 20.dp, if (hand.picked != null) 110.dp else 40.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 22.dp)) {
            fun strip(): Boolean {
                if (trash || reading != Reading.ALL || side && !star) return false
                val last = HashMap<String, Long>(); for (n in books) { val v = if (order == ReadOrder.ADDED) n.createdAt else maxOf(opened(n), n.createdAt); for (f in tree.way(n.shelfId)) last[f.id] = maxOf(last[f.id] ?: 0, v) }
                val shelves = if (star) tree.all.filter { it.favorite && (folder == null || tree.within(it.id, folder!!)) }.sortedWith(byName) else if (order == ReadOrder.NAME) tree.shown(folder, byName, turned) else tree.shown(folder, compareByDescending { last[it.id] ?: it.createdAt }, turned); if (shelves.isEmpty()) return false
                item("folders", { GridItemSpan(maxLineSpan) }) { StripHead(shelves.size, !shut, spread.takeIf { shelves.size > fitting(room) }, p.view, { shut = !shut; prefs.edit().putBoolean("viewer.folders.shut", shut).apply() }, list) { spread = !spread; prefs.edit().putBoolean("viewer.folders.all", spread).apply() } }
                if (!shut) item("strip", { GridItemSpan(maxLineSpan) }) { FolderStrip(shelves, { "문서 ${totals[it.id] ?: 0}" }, spread && shelves.size > fitting(room), p.view, over, null, hand.spots, { hand.drag?.at }, { if (hand.picked == null) { star = false; folder = it.id } }) { if (hand.picked == null) folderMenu = it.id } }
                return true
            }
            fun shelf(none: String) { val some = strip(); if (rows.isEmpty()) { if (!some) wide("no") { T(none, 15.sp, Modifier.padding(top = 20.dp), p.mut) } } else { if (!trash) item("books", { GridItemSpan(maxLineSpan) }) { ShelfHead("문서", rows.size, line = some, list = list) }; covers(rows) } }
            val none = if (star) "별을 누르면 여기에 모여요" else if (narrowed) "이 조건에 맞는 문서가 없어요" else "이 폴더에는 문서가 없어요"
            if (trash) shelf("휴지통이 비었어요") else if (inside != null) {
                item("bar", { GridItemSpan(maxLineSpan) }) { bar() }; shelf(none)
            } else if (books.isEmpty() && folders.isEmpty()) wide("no") {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                    T(if (r.busy) "문서를 여는 중" else "아직 문서가 없어요", 20.sp, weight = FontWeight.Bold)
                    T("PDF, 한글, 워드, 엑셀, 파워포인트, txt, md, csv 파일을 가져오면 여기에서 읽고, 고른 부분을 노트와 일정으로 보낼 수 있어요. 휴지통에 있는 문서는 책장에서 되돌릴 수 있어요.", 14.sp, Modifier.widthIn(max = 420.dp), p.mut, align = TextAlign.Center)
                    Row(Modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.viewB).tap(onClick = import).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.PDF, 20.dp, p.view); T("PDF 가져오기", 15.sp, color = p.view, weight = FontWeight.Bold) }
                }
            } else {
                // 이어 읽을 문서가 오늘 쓸 문서이면 한 칸에 함께 적는다
                val today = outside?.today?.invoke().orEmpty(); val now = recent.firstOrNull(); val mine = today.find { it.noteId == now?.id }
                if (!narrowed) now?.let { b -> wide("go") {
                    val (i, n) = at(b)
                    Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.sf).tap("이어 읽기") { r.open(b.id) }.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        page(b, Modifier.size(92.dp, 120.dp))
                        Column(Modifier.weight(1f)) {
                            T("이어 읽기", 13.sp, color = p.view, weight = FontWeight.Bold)
                            T(b.displayTitle, 18.sp, Modifier.padding(top = 3.dp), weight = FontWeight.Bold, lines = 2)
                            if (n > 0) {
                                T("$i / ${n}쪽", 14.sp, Modifier.padding(top = 6.dp, bottom = 8.dp), p.mut)
                                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(p.ln)) { Box(Modifier.fillMaxWidth(i.toFloat() / n).fillMaxHeight().background(p.view)) }
                            }
                            mine?.let { T(it.text, 13.sp, Modifier.padding(top = 8.dp), p.cal, lines = 1) }
                        }
                        Icon(Glyph.RIGHT, 20.dp, p.mut)
                    }
                } }
                val rest = today.filter { it !== mine }
                if (rest.isNotEmpty() && !narrowed) {
                    head("오늘 쓸 문서")
                    wide("today") { Column(Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(16.dp)).background(p.sf)) { for (x in rest.take(6)) Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).tap(onClick = x.go).padding(horizontal = 12.dp, vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        PagePicture(root, x.noteId, x.pageId, books.find { it.id == x.noteId }?.updatedAt, Modifier.size(38.dp, 46.dp).clip(RoundedCornerShape(5.dp)).border(1.dp, p.ln, RoundedCornerShape(5.dp))) {}
                        Column(Modifier.weight(1f)) { T(x.title, 15.sp, weight = FontWeight.Medium, lines = 1); T(x.text, 13.sp, color = p.cal, lines = 1) }
                        Icon(Glyph.RIGHT, 18.dp, p.mut)
                    } } }
                }
                item("bar", { GridItemSpan(maxLineSpan) }) { bar() }; if (rows.isNotEmpty() || narrowed || folders.isNotEmpty() && !side) shelf(none)
            }
        }
        } }
    }
    DragFace(hand, origin, root) { true }
    PickBar(work, books + gone, folders, tree, trash) { n, done -> BookActions(n, folders, root, viewer = true, cancel = done) }
    TreeDrawer(drawer && !broad, "문서 찾아가기", { drawer = false }) { trees(Modifier.fillMaxSize(), null) }
    }
}
