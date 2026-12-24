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

/** Viewer의 첫 화면. 읽던 문서, 오늘 쓸 문서, 최근 문서, 전체 문서 차례다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReadHome(r: Reader, shelf: List<Note>, folders: List<Folder>, outside: Outside?, wide: Boolean, import: () -> Unit) {
    val p = LocalPalette.current; val root = r.root
    val pages by root.pageCounts.collectAsStateWithLifecycle(emptyList())
    val books = remember(shelf) { shelf.filter { it.formId == null } }
    val count = remember(pages) { pages.associate { it.noteId to it.count } }
    var folder by r::folder
    var finding by rememberSaveable { mutableStateOf(false) }
    var word by rememberSaveable { mutableStateOf("") }
    var menu by rememberSaveable { mutableStateOf<String?>(null) }
    val inside = folders.find { it.id == folder }
    // 이름뿐 아니라 읽어 둔 글자에서도 찾는다
    val ids = remember(books) { books.mapTo(HashSet()) { it.id } }
    var more by remember(word) { mutableStateOf(emptySet<String>()) }
    val inText by produceState(emptyList<Pair<String, List<SearchHit>>>(), word, ids) {
        if (word.isBlank()) { value = emptyList(); return@produceState }
        delay(250); value = runCatching { root.search(word) }.getOrDefault(emptyList()).filter { it.entry.noteId in ids && it.entry.pageId != null && (it.entry.kind == SearchKind.PDF || it.entry.kind == SearchKind.PAGE) }.groupBy { it.entry.noteId }.toList()
    }
    LaunchedEffect(Unit) { r.scan.resume() }
    BackHandler(finding || inside != null) { if (finding) { finding = false; word = "" } else folder = null }
    books.find { it.id == menu }?.let { n -> BookActions(n, folders, root) { menu = null } }
    val recent = r.recent(books); val known = folders.mapTo(HashSet()) { it.id }
    /** 마지막에 보던 쪽 번호와 전체 쪽 수 */
    fun at(b: Note): Pair<Int, Int> = (r.lastPage(b.id) + 1).let { i -> val n = count[b.id] ?: 0; minOf(i, maxOf(n, 1)) to n }
    fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, { GridItemSpan(maxLineSpan) }) { Box(Modifier.wrapContentWidth(Alignment.Start)) { content() } }
    fun LazyGridScope.head(t: String) = wide("h$t") { T(t, 14.sp, Modifier.padding(top = 10.dp), p.mut, FontWeight.Medium) }
    @Composable
    fun page(b: Note, modifier: Modifier) = PagePicture(root, b.id, null, b.updatedAt to root.views.getString("${b.id}.page", null), modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, p.ln, RoundedCornerShape(8.dp))) {}
    fun LazyGridScope.covers(l: List<Note>) = items(l, { it.id }) { b ->
        Column(Modifier.combinedClickable(onLongClickLabel = "문서 메뉴", onLongClick = { menu = b.id }) { r.open(b.id) }) {
            BookCover(if (b.cover == "none") "plain" else b.cover, null, Modifier.fillMaxWidth())
            T(b.displayTitle, 14.sp, Modifier.padding(start = 2.dp, top = 6.dp), weight = FontWeight.Medium, lines = 2)
            val (i, n) = at(b); T(if (n == 0) "" else if (i > 1) "$i / ${n}쪽" else "${n}쪽", 12.sp, Modifier.padding(start = 2.dp, top = 1.dp), p.mut, lines = 1)
        }
    }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = if (inside != null && !finding) 4.dp else 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (finding) {
                val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).padding(start = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(Glyph.FIND, 19.dp, p.mut)
                    BasicTextField(word, { word = it.take(60) }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "문서와 글자 찾기" }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(p.view)) { inner -> Box { if (word.isEmpty()) T("문서와 글자 찾기", 16.sp, color = p.mut); inner() } }
                }
                IconTap(Glyph.CLOSE, "찾기 닫기", box = 46.dp) { finding = false; word = "" }
            } else {
                if (inside != null && !LocalBarBack.current) BackTile("전체 문서로", p.view, p.viewB) { folder = null }
                T(inside?.name ?: "내 문서", 20.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
                IconTap(Glyph.FIND, "문서 찾기", box = 46.dp) { finding = true }
                Row(Modifier.padding(horizontal = 6.dp).height(46.dp).clip(RoundedCornerShape(15.dp)).background(p.viewB).tap(onClick = import).semantics(mergeDescendants = true) { contentDescription = "PDF 가져오기" }.padding(horizontal = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.ADD, 20.dp, p.view); T("PDF", 14.sp, color = p.view, weight = FontWeight.Bold) }
            }
        }
        val words = word.filterNot { it.isWhitespace() }
        LazyVerticalGrid(GridCells.Adaptive(if (wide) 124.dp else 100.dp), Modifier.fillMaxSize(), r.shelf, contentPadding = PaddingValues(16.dp, 2.dp, 16.dp, 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (words.isNotEmpty()) {
                val l = books.filter { b -> b.displayTitle.filterNot { it.isWhitespace() }.contains(words, true) || b.tagNames.contains(word.trim(), true) }
                if (l.isNotEmpty()) { head("이름"); covers(l) }
                if (inText.isNotEmpty()) head("문서 속 글자")
                for ((id, rows) in inText) { val b = books.find { it.id == id } ?: continue
                    item("t$id", { GridItemSpan(maxLineSpan) }) { Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        T("${b.displayTitle}, ${rows.size}곳", 15.sp, weight = FontWeight.Bold, lines = 1)
                        for (h in rows.take(if (id in more) 60 else 3)) Column(Modifier.tap("찾은 곳 열기") { r.openFound(id, h.entry.pageId!!, h.entry.takeIf { it.kind == SearchKind.PDF }?.let { listOf(PaperBox(it.x, it.y, it.w, it.h)).encodeArea() }, word.trim()) }.semantics(mergeDescendants = true) { contentDescription = "${h.pageNumber}쪽, ${h.entry.text}" }) {
                            T("${h.pageNumber}쪽" + if (h.entry.kind == SearchKind.PAGE) ", ${h.entry.text.lines().firstOrNull { findMatch(it, word) != null } ?: h.entry.text}" else "", 13.sp, Modifier.padding(bottom = 3.dp), p.mut, lines = 1)
                            if (h.entry.kind == SearchKind.PDF) HitPicture(root, h.entry.pageId, h.entry.text, word, PaperBox(h.entry.x, h.entry.y, h.entry.w, h.entry.h))
                        }
                        if (rows.size > 3 && id !in more) T("${rows.size - 3}곳 더 보기", 14.sp, Modifier.tap { more = more + id }.padding(vertical = 8.dp), p.view, FontWeight.Bold)
                    } }
                }
                wide("no") { T(if (l.isEmpty() && inText.isEmpty()) "찾은 곳이 없어요. 한 번도 열지 않은 문서와, 글자를 읽어 두지 않은 스캔 문서는 이름으로만 찾아요." else "한 번도 열지 않은 문서와, 글자를 읽어 두지 않은 스캔 문서는 이름으로만 찾아요.", 13.sp, Modifier.padding(top = 10.dp), p.mut) }
            } else if (inside != null) {
                val l = books.filter { it.folderId == inside.id }
                if (l.isEmpty()) wide("no") { T("이 폴더에는 문서가 없어요", 15.sp, Modifier.padding(top = 20.dp), p.mut) } else covers(l)
            } else if (books.isEmpty()) wide("no") {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                    T(if (r.busy) "문서를 여는 중" else "아직 문서가 없어요", 20.sp, weight = FontWeight.Bold)
                    T("PDF를 가져오면 여기에서 읽고, 고른 부분을 노트와 일정으로 보낼 수 있어요. 휴지통에 있는 문서는 책장에서 되돌릴 수 있어요.", 14.sp, Modifier.widthIn(max = 420.dp), p.mut, align = TextAlign.Center)
                    Row(Modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.viewB).tap(onClick = import).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.PDF, 20.dp, p.view); T("PDF 가져오기", 15.sp, color = p.view, weight = FontWeight.Bold) }
                }
            } else {
                recent.firstOrNull()?.let { b -> wide("go") {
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
                        }
                        Icon(Glyph.RIGHT, 20.dp, p.mut)
                    }
                } }
                val today = outside?.today?.invoke().orEmpty()
                if (today.isNotEmpty()) {
                    head("오늘 쓸 문서")
                    wide("today") { Column(Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(16.dp)).background(p.sf)) { for (x in today.take(6)) Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).tap(onClick = x.go).padding(horizontal = 12.dp, vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        PagePicture(root, x.noteId, x.pageId, books.find { it.id == x.noteId }?.updatedAt, Modifier.size(38.dp, 46.dp).clip(RoundedCornerShape(5.dp)).border(1.dp, p.ln, RoundedCornerShape(5.dp))) {}
                        Column(Modifier.weight(1f)) { T(x.title, 15.sp, weight = FontWeight.Medium, lines = 1); T(x.text, 13.sp, color = p.cal, lines = 1) }
                        Icon(Glyph.RIGHT, 18.dp, p.mut)
                    } } }
                }
                if (recent.size > 1) {
                    head("최근 문서")
                    wide("recent") { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) { for (b in recent.drop(1).take(8)) Column(Modifier.width(96.dp).combinedClickable(onLongClickLabel = "문서 메뉴", onLongClick = { menu = b.id }) { r.open(b.id) }) {
                        page(b, Modifier.size(96.dp, 124.dp)); T(b.displayTitle, 13.sp, Modifier.padding(top = 5.dp), weight = FontWeight.Medium, lines = 1); T(dayName(dayOf(root.views.getLong("${b.id}.opened", 0)), LocalDate.now()), 12.sp, color = p.mut, lines = 1)
                    } } }
                }
                head("전체 문서")
                items(folders.filter { f -> books.any { it.folderId == f.id } }, { "f" + it.id }) { f ->
                    val l = books.filter { it.folderId == f.id }; val shape = RoundedCornerShape(14.dp)
                    Column(Modifier.tap("폴더 열기") { folder = f.id }) {
                        Row(Modifier.fillMaxWidth().aspectRatio(.77f).clip(shape).background(p.sf).border(1.dp, p.ln, shape).padding(10.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { for (b in l.take(2)) BookCover(if (b.cover == "none") "plain" else b.cover, null, Modifier.weight(1f, false).widthIn(max = 54.dp)) }
                        T(f.name, 14.sp, Modifier.padding(start = 2.dp, top = 6.dp), weight = FontWeight.Bold, lines = 1); T("문서 ${l.size}", 12.sp, Modifier.padding(start = 2.dp, top = 1.dp), p.mut)
                    }
                }
                covers(books.filter { it.folderId == null || it.folderId !in known }.sortedByDescending { it.updatedAt })
            }
        }
    }
}
