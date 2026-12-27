package kr.ocrnote.ui.note

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.around
import kr.ocrnote.data.Document
import kr.ocrnote.data.Folder
import kr.ocrnote.data.Note
import kr.ocrnote.data.color

private val Ribbon = Color(0xFF7954A5)

/** 고르는 알약 하나 */
@Composable
private fun Chip(t: String, on: Boolean, plain: Color? = null, icon: Glyph? = null, enabled: Boolean = true, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.height(44.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.viewB else plain ?: p.sf).selectable(on, enabled, Role.RadioButton, go).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        icon?.let { Icon(it, 17.dp, p.mut) }; T(t, 14.sp, color = if (on) p.view else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
    }
}
@Composable
private fun Head(t: String) = T(t, 14.sp, Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp), LocalPalette.current.mut, FontWeight.Medium)
@Composable
private fun Modifier.under(): Modifier { val c = LocalPalette.current.ln; return drawBehind { drawLine(c, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) } }

/** 목차, 쪽, 표시와 찾기. 태블릿은 옆줄, 휴대폰은 아래 창이다 */
@Composable
internal fun ColumnScope.Contents(r: Reader, doc: Document, hits: List<Hit>, seeking: Boolean, side: Boolean) = ContentsBody(r, doc, hits, seeking, side, Modifier.weight(1f, false))
@Composable
internal fun BoxScope.Contents(r: Reader, doc: Document, hits: List<Hit>, seeking: Boolean, side: Boolean) = Column(Modifier.fillMaxSize()) { ContentsBody(r, doc, hits, seeking, side, Modifier.weight(1f)) }

@Composable
private fun ContentsBody(r: Reader, doc: Document, hits: List<Hit>, seeking: Boolean, side: Boolean, body: Modifier) {
    val p = LocalPalette.current; val at = r.book.current
    fun go(i: Int, y: Float? = null, x: Float = 0f) { r.sheet = null; r.pick = null; r.go(i, y, x) }
    Row(Modifier.fillMaxWidth().padding(top = if (side) 4.dp else 0.dp).height(48.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).padding(start = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Glyph.FIND, 19.dp, p.mut)
        BasicTextField(r.query, { r.query = it.take(60) }, Modifier.weight(1f).semantics { contentDescription = "이 문서에서 찾기" }, textStyle = TextStyle(p.ink, 15.sp), singleLine = true, cursorBrush = SolidColor(p.view)) { inner ->
            Box { if (r.query.isEmpty()) T("이 문서에서 찾기", 15.sp, color = p.mut); inner() }
        }
        if (r.query.isNotEmpty()) IconTap(Glyph.CLOSE, "찾는 말 지우기", size = 16.dp, color = p.mut) { r.query = "" }
    }
    if (r.query.isNotBlank()) {
        T(if (hits.isNotEmpty()) "${hits.size}곳" + if (seeking) ", 찾는 중" else "" else if (seeking) "찾는 중" else "찾은 곳이 없어요", 14.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp), p.mut)
        if (!seeking) FindNote(r, hits.isEmpty(), Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        LazyColumn(body, contentPadding = PaddingValues(bottom = 20.dp)) {
            for (k in HitKind.entries) {
                val from = hits.indexOfFirst { it.kind == k }; if (from < 0) continue
                val l = hits.filter { it.kind == k }
                if (l.size < hits.size) item(key = k.name) { Head(k.label) }
                itemsIndexed(l) { n, h ->
                    val i = from + n; val on = i == r.hit; val page = doc.sheets.getOrNull(h.index)?.page
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) p.viewB else Color.Transparent).tap { r.show(h, i) }.semantics(mergeDescendants = true) { contentDescription = "${h.index + 1}쪽, ${h.text}" }.padding(horizontal = 6.dp, vertical = 7.dp)) {
                        if (h.kind == HitKind.TEXT && page != null) { T("${h.index + 1}쪽", 13.sp, Modifier.padding(bottom = 3.dp), if (on) p.view else p.mut); HitPicture(r.book, page, h.boxes) }
                        else if (h.kind == HitKind.HAND && page != null) { T("${h.index + 1}쪽", 13.sp, Modifier.padding(bottom = 3.dp), if (on) p.view else p.mut); HandPicture(r.book, page.id, h.boxes[0]) }
                        else Row(Modifier.heightIn(min = 34.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { T(found(h.text, r.query), 15.sp, Modifier.weight(1f), lines = 3); T("${h.index + 1}쪽", 13.sp, color = p.mut) }
                    }
                }
            }
        }
        return
    }
    Segments(ReadTab.entries.map { it to it.label }, r.tab, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), fill = true) { r.tab = it }
    when (r.tab) {
        ReadTab.INDEX -> {
            val marks = doc.sheets.mapIndexedNotNull { i, s -> s.page.bookmark?.let { i to it } }
            val lines = doc.sheets.flatMapIndexed { i, s -> s.page.outline?.lines().orEmpty().filter { it.isNotBlank() }.map { i to it.trim() } }
            val on = lines.indexOfLast { it.first <= at }
            LazyColumn(body, contentPadding = PaddingValues(bottom = 20.dp)) {
                if (marks.isNotEmpty()) { item { Head("책갈피") }; items(marks) { (i, t) -> Line(t, i, false, true) { go(i) } } }
                if (lines.isNotEmpty()) { item { Head("목차") }; itemsIndexed(lines) { k, (i, t) -> Line(t, i, k == on, false) { go(i) } } }
                if (lines.isEmpty()) item { T("이 PDF에는 목차가 없어요." + if (marks.isEmpty()) " 쪽 오른쪽 위의 책갈피를 누르면 여기에 모여요." else "", 14.sp, Modifier.padding(horizontal = 4.dp, vertical = 14.dp), p.mut) }
            }
        }
        ReadTab.PAGES -> { var picks by remember { mutableStateOf<Set<String>?>(null) }; EmptyBar(doc, r.book, picks) { picks = it }
            LazyVerticalGrid(GridCells.Adaptive(if (side) 120.dp else 140.dp), body, rememberLazyGridState(at.coerceAtLeast(0)), PaddingValues(horizontal = 3.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(doc.sheets.size, { doc.sheets[it].page.id }) { i ->
                val s = doc.sheets[i]; val on = i == at; val shape = RoundedCornerShape(4.dp)
                Column(Modifier.tap("${i + 1}쪽으로") { val l = picks; if (l == null) go(i) else picks = if (s.page.id in l) l - s.page.id else l + s.page.id }, horizontalAlignment = Alignment.CenterHorizontally) {
                    BoxWithConstraints(Modifier.fillMaxWidth().border(if (on) 3.dp else 1.dp, if (on) p.view else p.ln, shape).padding(if (on) 3.dp else 1.dp).clipToBounds()) { PaperSheet(s, r.book, maxWidth, preview = true); picks?.let { PagePicked(s.page.id in it, p.view) } }
                    Row(Modifier.padding(top = 5.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                        T("${i + 1}", 13.sp, color = if (on) p.view else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal)
                        if (s.page.bookmark != null) Box(Modifier.size(8.dp).background(Ribbon, CircleShape).semantics { contentDescription = "책갈피" })
                    }
                }
            }
        } }
        ReadTab.MARKS -> {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), Arrangement.spacedBy(6.dp)) { for (f in MarkFilter.entries) Chip(f.label, r.filter == f, if (side) p.s2 else null) { r.filter = f } }
            // 쪽 안에서는 위에 있는 것부터
            val rows = doc.sheets.mapIndexedNotNull { i, s ->
                val l: List<Pair<Float, Any>> = s.marks.filter { r.filter == MarkFilter.ALL || r.filter == MarkFilter.INK && it.style != kr.ocrnote.data.MarkStyle.BOX || r.filter == MarkFilter.MEMO && it.memo.isNotEmpty() }.map { it.boxes.around().y to it } +
                    r.clips[s.page.id].orEmpty().filter { r.filter == MarkFilter.ALL || r.filter == MarkFilter.CLIP }.map { it.region.top * s.page.height to it }
                if (l.isEmpty()) null else i to l.sortedBy { it.first }
            }
            if (rows.isEmpty()) T("아직 표시한 것이 없어요.", 14.sp, Modifier.padding(horizontal = 4.dp, vertical = 16.dp), p.mut)
            LazyColumn(body, contentPadding = PaddingValues(bottom = 20.dp)) {
                for ((i, l) in rows) {
                    item(key = "h$i") { Head("${i + 1}쪽") }
                    items(l) { (y, x) ->
                        val page = doc.sheets[i].page
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).under().tap { go(i, y / page.height - .3f); if (x is kr.ocrnote.data.Highlight) r.choose(x) else if (x is Clip) x.box(page).let { b -> r.flash = Flash(page.id, b.x, b.y, b.w, b.h) } }.padding(horizontal = 6.dp, vertical = 7.dp), Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.width(5.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(if (x is kr.ocrnote.data.Highlight) Color(x.color) else Ribbon))
                            if (x is kr.ocrnote.data.Highlight) Column(Modifier.weight(1f).heightIn(min = 34.dp), Arrangement.Center) {
                                T(x.quote.ifBlank { "그림" }, 15.sp, lines = 4); if (x.memo.isNotEmpty()) HandText(x.memo, 18.sp, color = p.slipMut, lines = 4)
                            } else if (x is Clip) Column(Modifier.weight(1f)) { ClipPicture(r, x, page.id); T("${x.noteTitle} 노트에 붙임", 14.sp, color = p.mut, lines = 1) }
                        }
                    }
                }
            }
        }
    }
}

/** 긴 줄은 찾은 말 둘레만 보인다 */
private fun found(text: String, query: String): String { val i = text.indexOf(query.trim(), ignoreCase = true); return if (i <= 24) text else "…" + text.substring(i - 16) }

@Composable
private fun Line(t: String, page: Int, on: Boolean, ribbon: Boolean, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).under().tap(onClick = go).padding(horizontal = 6.dp, vertical = 7.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (ribbon) Canvas(Modifier.size(12.dp, 18.dp)) { ribbon(Ribbon) }
        T(t, 15.sp, Modifier.weight(1f), if (on) p.view else p.ink, if (on) FontWeight.Bold else FontWeight.Normal, 2); T("${page + 1}쪽", 13.sp, color = if (on) p.view else p.mut)
    }
}

@Composable
private fun ClipPicture(r: Reader, c: Clip, page: String) {
    val p = LocalPalette.current
    val picture by produceState<Bitmap?>(null, c.id, c.region) {
        val s = r.book.document?.sheets?.find { it.page.id == page }?.takeIf { it.page.pdfId != null } ?: return@produceState
        value = try { r.book.crop(s, c.region, false) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }
    picture?.let { b -> Image(b.asImageBitmap(), "붙인 부분", Modifier.padding(bottom = 4.dp).widthIn(max = 220.dp).heightIn(max = 90.dp).aspectRatio(b.width.toFloat() / b.height, b.width < b.height * 2).clip(RoundedCornerShape(6.dp)).border(1.dp, p.ln, RoundedCornerShape(6.dp))) }
}

@Composable
internal fun ColumnScope.MoreRead(r: Reader, doc: Document, wide: Boolean, spread: Boolean, shelf: List<Note>, outside: Outside?, folders: List<Folder>) {
    val p = LocalPalette.current; val book = r.book
    var props by remember { mutableStateOf(false) }
    val note = shelf.find { it.id == doc.note.id } ?: doc.note
    if (props) BookActions(note, folders, r.root, viewer = true) { props = false; r.sheet = null; r.finish { r.book.refresh(setOf(note.id)) } }
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        T(doc.note.displayTitle, 19.sp, Modifier.padding(start = 4.dp), weight = FontWeight.Bold, lines = 1)
        Look("칠한 곳만 보기", Glyph.MARKER, r.look.only) { r.sheet = null; r.look { showOnly(!only) } }
        Look("칠한 곳 가리기", Glyph.EYE, r.look.hide) { r.sheet = null; r.look { cover(!hide) } }
        Head("넘기는 방법")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (l in ReadLayout.entries) Chip(l.label, r.layout == l) { r.arrange(l) }; Chip("쪽 고정", book.pinned) { book.pinned = !book.pinned } }
        T(when (r.layout) { ReadLayout.SCROLL -> "위아래로 이어서 봐요."; ReadLayout.PAGE -> "한 쪽씩 옆으로 밀어서 넘겨요. 화면 양옆을 눌러도 돼요."; ReadLayout.SPREAD -> if (spread) "두 쪽을 펼쳐 놓고 책장을 넘겨요. 화면 양옆을 눌러도 돼요." else "책장을 넘기듯 넘겨요. 화면 양옆을 눌러도 돼요." } + if (book.pinned) " 지금은 고정돼 있어 손가락으로 움직이지 않아요." else "", 13.sp, Modifier.padding(start = 4.dp, top = 7.dp), p.mut)
        if (!wide && r.layout == ReadLayout.SCROLL && r.turn % 180 == 0) {
            val page = doc.sheets[book.current.coerceIn(doc.sheets.indices)].page
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Chip("단 따라 읽기", r.columns) { r.follow(!r.columns) }
                T(if (r.columns && r.texts[page.id] != null && r.parts(page).size < 2) "이 쪽은 단이 나뉘어 있지 않아 그대로 보여요." else "두 단짜리 쪽을 한 단씩 크게 이어 봐요.", 13.sp, Modifier.weight(1f), p.mut) }
        }
        Head("종이 색")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (t in Tone.entries) Chip(t.label, r.tone == t) { r.light(t) } }
        if (r.scan.want != ScanReader.Want.NONE) {
            Head("스캔한 글자")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val on = r.scan.want == ScanReader.Want.ON; Chip("찾을 수 있게 읽기", on) { r.scan.answer(!on) }
                T(if (r.scan.failed) "인터넷에 연결한 뒤 다시 열어 주세요." else r.scan.progress?.let { "${it.first} / ${it.second}쪽 읽음" } ?: if (on) "다 읽었어요." else "기기 안에서만 읽어요.", 13.sp, Modifier.weight(1f), p.mut)
            }
        }
        Head("크기")
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarTap(Glyph.LESS, "작게", enabled = book.zoom > 1f) { book.zoom = (book.zoom - .25f).coerceAtLeast(1f) }
            T("${(book.zoom * 100).toInt()}%", 15.sp, Modifier.widthIn(min = 58.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
            BarTap(Glyph.ADD, "크게", enabled = book.zoom < MAX_READ_ZOOM) { book.zoom = (book.zoom + .25f).coerceAtMost(MAX_READ_ZOOM) }
            Spacer(Modifier.width(8.dp)); Chip("돌리기", false, icon = Glyph.LOOP) { r.rotate() }
        }
        if (!wide) {
            Head("열어 둔 문서")
            for (b in r.opened.mapNotNull { id -> shelf.find { it.id == id } }) BookRow(b, r.root, b.id == doc.note.id) { r.sheet = null; if (b.id != doc.note.id) r.open(b.id) }
            Wide("다른 문서 열기", Glyph.ADD) { r.sheet = ReadSheet.Books }
        }
        if (outside != null) {
            Wide("잇기", Glyph.TIE) { r.sheet = null; outside.tie(r.materials()) { r.take(ReadTool.CLIP); outside.say("이을 부분을 둘러 주세요", null, null) } }
            val n = outside.knots(doc.note.id)
            if (n > 0) Wide("이 문서의 이음 ${n}개", Glyph.DOTS) { r.sheet = null; outside.list(doc.note.id, true) }
        }
        Head("내보내기")
        Row {
            Tile(Glyph.PDF, "PDF", Modifier.weight(1f)) { r.sheet = null; book.export.open(doc.note.id, false, doc, book.current) }
            Tile(Glyph.PRINT, "인쇄", Modifier.weight(1f)) { r.sheet = null; book.export.open(doc.note.id, true, doc, book.current) }
            Tile(Glyph.SHARE, "공유", Modifier.weight(1f)) { r.sheet = null; r.root.prepareBackup { r.root.shareBook = doc.note.id } }
            Tile(Glyph.SAVE, "백업", Modifier.weight(1f)) { r.sheet = null; r.root.prepareBackup { r.root.backups.page = BackupPage.MENU } }
        }
        Spacer(Modifier.height(8.dp))
        if (outside?.forms != null) if (doc.note.formId == null) Wide("일정용으로 쓰기", Glyph.COPY) { r.sheet = ReadSheet.Uses }
        else Wide("이 일정용 사본 지우기", Glyph.TRASH) { r.finish { r.dropCopy(outside) } }
        if (doc.note.asForm) Wide("양식 표시 떼기", Glyph.CLOSE) { r.finish { r.root.markForm(doc.note.id, false); r.book.refresh(setOf(doc.note.id)); r.sheet = null } }
        if (doc.note.formId == null) Wide("이름, 표지, 태그, 폴더", Glyph.RIGHT) { props = true }
        Wide("Note에서 열기", Glyph.NOTE) { r.sheet = null; outside?.write?.invoke(doc.note.id, doc.sheets[book.current].page.id) }
    }
}
/** 켜고 끄는 한 줄 */
@Composable
private fun Look(t: String, g: Glyph, on: Boolean, go: () -> Unit) {
    val p = LocalPalette.current; val c = if (on) p.view else p.ink
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(52.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.viewB else p.sf).selectable(on, role = Role.Switch, onClick = go).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(g, 20.dp, if (on) p.view else p.mut); T(t, 15.sp, Modifier.weight(1f), c, if (on) FontWeight.Bold else FontWeight.Normal); if (on) Icon(Glyph.OK, 19.dp, p.view) }
}
@Composable
private fun Wide(t: String, g: Glyph, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(13.dp)).background(p.sf).tap(onClick = go).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { T(t, 15.sp, Modifier.weight(1f)); Icon(g, 19.dp, p.mut) }
}

/** 제목을 눌렀을 때. 최근에 본 다섯 권만 보이고 나머지는 첫 화면에서 고른다 */
@Composable
internal fun ColumnScope.RecentSheet(r: Reader, shelf: List<Note>, import: () -> Unit) {
    T("최근 문서", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
    LazyColumn(Modifier.weight(1f, false)) { items(r.recent(shelf).take(5), key = { it.id }) { b -> BookRow(b, r.root, b.id == r.bookId) { r.sheet = null; if (b.id != r.bookId) r.open(b.id) } } }
    Wide("전체 문서", Glyph.BOOK) { r.toHome() }
    Wide("PDF 가져오기", Glyph.PDF, import); Spacer(Modifier.height(16.dp))
}

@Composable
internal fun ColumnScope.BooksSheet(r: Reader, shelf: List<Note>, import: () -> Unit) {
    T("문서 열기", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
    LazyColumn(Modifier.weight(1f, false)) { items(shelf.filter { it.formId == null }, key = { it.id }) { b -> BookRow(b, r.root, b.id == r.bookId) { r.sheet = null; if (b.id != r.bookId) r.open(b.id) } } }
    Wide("PDF 가져오기", Glyph.PDF, import); Spacer(Modifier.height(16.dp))
}

@Composable
internal fun ColumnScope.NotesSheet(model: NotesModel, x: ReadSheet.Notes, books: List<Note>, now: String?, boarding: Boolean = false, board: (() -> Unit)? = null) {
    val p = LocalPalette.current
    T(if (board != null) "문서 옆에 펼 것" else if (x.open) "함께 볼 노트" else "어느 노트에 붙일까요", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
    if (board != null) { Row(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(13.dp)).background(p.tabsB[4]).tap(onClick = board).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Glyph.BRANCH, 21.dp, p.tabs[4]); T("이음판", 16.sp, Modifier.weight(1f), p.tabs[4], FontWeight.Bold); if (boarding) Icon(Glyph.OK, 20.dp, p.tabs[4]) }; Head("노트") }
    LazyColumn(Modifier.weight(1f, false)) { items(books, key = { it.id }) { b -> BookRow(b, model, b.id == now && !boarding, false) { x.chosen(b.id) } } }
    Wide("새 노트", Glyph.ADD) { x.chosen(null) }; Spacer(Modifier.height(16.dp))
}

@Composable
internal fun MemoSheet(r: Reader, pick: Pick) {
    val p = LocalPalette.current; val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf(r.marked(pick)?.memo.orEmpty()) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    T("스티커메모", 20.sp, Modifier.padding(bottom = 10.dp), weight = FontWeight.Bold)
    if (pick.text.isNotBlank()) T(pick.text, 14.sp, Modifier.padding(start = 4.dp, bottom = 10.dp), p.mut, lines = 2)
    BasicTextField(text, { text = it.take(2000) }, Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 320.dp).clip(RoundedCornerShape(14.dp)).background(p.slip).padding(14.dp).focusRequester(focus).semantics { contentDescription = "이 부분에 남길 말" }, textStyle = TextStyle(p.ink, 21.sp, fontFamily = kr.itda.ui.Hand), cursorBrush = SolidColor(p.view)) { inner ->
        Box { if (text.isEmpty()) kr.itda.ui.HandText("이 부분에 남길 말", 21.sp, color = p.slipMut); inner() }
    }
    Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)).background(p.view).tap { r.note(pick, text); r.sheet = null }, Alignment.Center) { T("저장", 16.sp, color = p.onAccent, weight = FontWeight.Bold) }
    val outside = LocalOutside.current; val old = r.marked(pick)
    if (outside?.settle != null && old != null && old.memo.isNotEmpty() && text.isNotBlank()) Column(Modifier.padding(bottom = 14.dp)) {
        Wide("노트로 옮기기", Glyph.NOTE) { r.sheet = null; r.settleMemo(pick, text, outside) }
        T("이 자리에는 고리가 남아서 옮긴 글을 볼 수 있어요.", 13.sp, Modifier.padding(horizontal = 4.dp), p.mut)
    }
}

// ---- 일정용 사본: 점검표처럼 매번 새로 채우는 문서

private fun copies(note: Note, books: List<Note>) = (note.formId ?: note.id).let { f -> books.filter { it.formId == f && !it.trashed } }

/** 이 양식을 [u]에 쓴다. 이미 만든 사본이 있으면 그것을 연다 */
internal suspend fun Reader.useForm(form: String, u: UseFor, books: List<Note>, outside: Outside) {
    val doors = outside.forms ?: return
    sheet = null
    books.find { it.formId == form && !it.trashed && doors.of(it.id)?.key == u.key }?.let { return open(it.id) }
    val source = root.rowOf(form) ?: return
    book.settle()
    val id = root.copyForm(form, "${source.displayTitle}, ${u.label}".take(80))
    val marked = source.asForm
    if (!marked) root.markForm(form, true)
    val undo = doors.tie(u, form, Material(id, null, 0, source.displayTitle, true))
    open(id)
    outside.say("${u.label}용 사본을 만들었어요", null) { undo(); root.trash(id, true); if (!marked) root.unform(form); open(form) }
}
/** 보고 있는 사본을 지운다. 양식은 그대로다 */
internal suspend fun Reader.dropCopy(outside: Outside) {
    val note = book.document?.note ?: return; val form = note.formId ?: return
    sheet = null; book.settle()
    val name = root.rowOf(form)?.displayTitle.orEmpty()
    val undo = outside.forms?.untie?.invoke(note.id, Material(form, null, 0, name, true))
    root.trash(note.id, true)
    if (root.rowOf(form)?.trashed == false) open(form) else shut(note.id)
    outside.say("사본을 지웠어요", null) { undo?.invoke(); root.trash(note.id, false); open(note.id) }
}

@Composable
internal fun FormBar(r: Reader, doc: Document, books: List<Note>, outside: Outside?) {
    val p = LocalPalette.current; val forms = outside?.forms ?: return; val note = doc.note
    if (note.formId == null && !note.asForm) return
    val list = copies(note, books); val original = if (doc.sheets.size > 1) "원본" else "빈 양식"
    @Composable
    fun plain(t: String, go: () -> Unit) = Box(Modifier.height(44.dp).tap(onClick = go).padding(horizontal = 10.dp), Alignment.Center) { T(t, 14.sp, color = p.ink, lines = 1) }
    Row(Modifier.fillMaxWidth().height(52.dp).background(p.sf).under().padding(start = 16.dp, end = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (note.formId != null) {
            val here = forms.of(note.id)
            Icon(Glyph.CALENDAR, 18.dp, p.cal); T(here?.let { "${it.label}용" } ?: "일정용 사본", 14.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
            val day = here?.day
            val before = list.filter { it.id != note.id }.mapNotNull { c -> forms.of(c.id)?.let { c to it.day } }.filter { day == null || it.second < day }.maxByOrNull { it.second }
            if (before != null) plain("지난번") { r.open(before.first.id) }
            if (books.any { it.id == note.formId && !it.trashed }) plain(original) { r.open(note.formId) }
        } else {
            T(original, 14.sp, Modifier.weight(1f), p.mut, FontWeight.Medium, 1)
            if (list.isNotEmpty()) plain("쓴 것 ${list.size}") { r.sheet = ReadSheet.Written }
            val next = forms.next(note.id, list.map { it.id }); val old = next != null && list.any { forms.of(it.id)?.key == next.key }
            Row(Modifier.widthIn(max = 230.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(p.calB).tap { if (next == null) r.sheet = ReadSheet.Uses else r.finish { r.useForm(note.id, next, books, outside) } }.padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Icon(if (old) Glyph.PEN else Glyph.COPY, 18.dp, p.cal); T(if (next == null) "일정용으로 쓰기" else "${next.label}용으로 ${if (old) "이어 쓰기" else "쓰기"}", 14.sp, color = p.cal, weight = FontWeight.Bold, lines = 1)
            }
        }
    }
}

@Composable
internal fun ColumnScope.UsesSheet(r: Reader, note: Note, books: List<Note>, outside: Outside?) {
    val p = LocalPalette.current
    T("어느 일정에 쓸까요", 20.sp, Modifier.padding(bottom = 4.dp), weight = FontWeight.Bold)
    T("원본은 그대로 두고, 고른 일정에 쓸 사본을 만들어요.", 14.sp, Modifier.padding(bottom = 8.dp), p.mut)
    LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(outside?.forms?.choices?.invoke().orEmpty(), key = { it.key }) { u ->
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).under().tap { r.finish { r.useForm(note.formId ?: note.id, u, books, outside!!) } }.padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                T(if (u.eventId == null) "오늘 날짜에" else u.name, 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 2); T(u.time, 14.sp, color = p.mut)
            }
        }
    }
}

@Composable
internal fun ColumnScope.WrittenSheet(r: Reader, note: Note, books: List<Note>, outside: Outside?) {
    val p = LocalPalette.current
    T("${note.displayTitle}, 쓴 것", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold, lines = 1)
    val list = copies(note, books).map { it to outside?.forms?.of?.invoke(it.id) }.sortedByDescending { (c, u) -> u?.day ?: dayOf(c.createdAt) }
    LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.weight(1f, false), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(list.size, { list[it].first.id }) { i ->
            val (c, u) = list[i]
            Column(Modifier.tap { r.sheet = null; r.open(c.id) }) {
                PagePicture(r.root, c.id, null, c.updatedAt, Modifier.fillMaxWidth().aspectRatio(.8f).clip(RoundedCornerShape(8.dp)).border(1.dp, p.ln, RoundedCornerShape(8.dp))) {}
                T(dayName(u?.day ?: dayOf(c.createdAt), LocalDate.now()), 14.sp, Modifier.padding(top = 8.dp), weight = FontWeight.Bold); T(u?.name ?: "이은 일정 없음", 13.sp, color = p.mut, lines = 1)
            }
        }
    }
}
