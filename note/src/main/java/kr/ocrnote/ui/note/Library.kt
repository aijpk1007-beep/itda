package kr.ocrnote.ui.note

import kr.itda.ui.LocalBarBack
import kr.itda.ui.BackTile
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.ocrnote.core.note.naturalNames
import kr.ocrnote.data.*
import kr.ocrnote.ui.*

@Composable
internal fun NameDialog(label: String, initial: String, cancel: () -> Unit, save: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    GuardedAlert(onDismissRequest = cancel, platformWidth = false, title = { SectionTitle(label) },
        text = { EditField(value, when (label) { "폴더 추가" -> "폴더 이름"; "새 태그" -> "태그 이름"; else -> "제목 없음" }, true, true) { value = it } },
        confirmButton = {
            SmallAction("확인", (label != "폴더 추가" && label != "새 태그") || value.isNotBlank()) {
                save(value.trim())
                cancel()
            }
        }, dismissButton = { SmallAction("취소", action = cancel) })
}

private enum class Action { MENU, NAME, COVER, MOVE, TAG, DELETE }

private const val OUT = "밖으로"

/** 서재의 아래 창 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.bg) {
        Column(popupGuard(close, sheet = true).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 20.dp)) {
            T(title, 20.sp, Modifier.padding(start = 4.dp, bottom = 4.dp), weight = FontWeight.Bold, lines = 1)
            content()
        }
    }
}

@Composable
private fun Group(title: String, vararg items: Triple<Glyph, String, () -> Unit>) {
    val p = LocalPalette.current
    T(title, 13.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), p.mut, FontWeight.Medium)
    for (row in items.toList().chunked(4)) Row {
        for ((g, t, go) in row) Tile(g, t, Modifier.weight(1f), action = go)
        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Wide(t: String, g: Glyph, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(54.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).tap(onClick = go).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        T(t, 16.sp, Modifier.weight(1f), lines = 1); Icon(g, 20.dp)
    }
}

/** 고르면 색이 차는 작은 칸 */
@Composable
private fun Chip(t: String, on: Boolean, g: Glyph? = null, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else p.sf).tap(onClick = go).semantics { selected = on }.padding(horizontal = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (g != null) Icon(g, 16.dp, if (on) p.note else p.mut)
        T(t, 14.sp, color = if (on) p.note else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
    }
}

/** 하나만 고르는 줄 */
@Composable
private fun Choice(t: String, on: Boolean, g: Glyph?, mark: String = "", go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).tap(onClick = go).semantics { selected = on }.padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (g != null) Icon(g, 20.dp, if (on) p.note else p.mut)
        T(t, 16.sp, Modifier.weight(1f), if (on) p.note else p.ink, if (on) FontWeight.Bold else FontWeight.Normal, 1); if (mark.isNotEmpty()) T(mark, 16.sp, color = p.note) else if (on) Icon(Glyph.OK, 18.dp, p.note)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: String, content: @Composable () -> Unit) {
    if (title.isNotEmpty()) T(title, 13.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), LocalPalette.current.mut, FontWeight.Medium)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
internal fun BookActions(note: Note, folders: List<Folder>, model: NotesModel, pinned: Boolean = false, pin: (() -> Unit)? = null, cancel: () -> Unit) {
    var action by rememberSaveable { mutableStateOf(Action.MENU) }
    val outside = LocalOutside.current
    val pdfs by model.textbooks.collectAsStateWithLifecycle(emptyList())
    val clips by remember(note.id) { model.clips(note.id) }.collectAsState(emptyList())
    val books = clips.map { it.noteId }.distinct().size
    fun update(next: Note) {
        model.update(next)
        cancel()
    }
    when (action) {
        Action.NAME -> NameDialog("이름 바꾸기", note.title, cancel) { update(note.copy(title = it)) }
        Action.TAG -> BookTags(model, note.tagNames, cancel) { update(note.copy(tagNames = it)) }
        Action.DELETE -> ConfirmDelete((if (note.trashed) "노트와 사진을 영구 삭제할까요?" else "휴지통으로 옮길까요?") + places(outside, listOf(note)) +
            (if (books > 0) "\n노트 ${books}권에 발췌한 조각이 있어요. 붙인 그림은 남아요." else ""), cancel) {
            if (note.trashed) model.delete(note.id) else model.update(note.copy(trashed = true))
            cancel()
        }
        Action.COVER -> ShelfSheet("표지 바꾸기", cancel) { Covers(note.title, note.cover) { update(note.copy(cover = it)) } }
        Action.MOVE -> ShelfSheet("폴더로 옮기기", cancel) { FolderChips(folders, model, note.folderId, true) { update(note.copy(folderId = it)) } }
        Action.MENU -> ShelfSheet(note.displayTitle, cancel) {
            if (note.trashed) {
                Wide("복원", Glyph.UNDO) { update(note.copy(trashed = false)) }
                Wide("영구 삭제", Glyph.TRASH) { action = Action.DELETE }
            } else {
                if (outside != null) Wide("잇기", Glyph.TIE) { cancel(); outside.tie(listOf(Material(note.id, null, 0, note.displayTitle, note.id in pdfs)), null) }
                Group("바꾸기", Triple(Glyph.PEN, "이름") { action = Action.NAME }, Triple(Glyph.PICTURE, "표지") { action = Action.COVER },
                    Triple(Glyph.TAG, "태그") { action = Action.TAG }, Triple(Glyph.FOLDER, "폴더") { action = Action.MOVE })
                if (pin != null) Wide(if (pinned) "고정 풀기" else "맨 위에 고정", Glyph.UP) { pin(); cancel() }
                Group("정리", Triple(Glyph.STAR, if (note.favorite) "즐겨찾기 해제" else "즐겨찾기") { update(note.copy(favorite = !note.favorite)) },
                    Triple(Glyph.COPY, "복제") { model.copyBook(note.id); cancel() }, Triple(Glyph.TRASH, "휴지통") { action = Action.DELETE })
                Group("내보내기", Triple(Glyph.PDF, "PDF") { cancel(); model.export.open(note.id, false) }, Triple(Glyph.PRINT, "인쇄") { cancel(); model.export.open(note.id, true) },
                    Triple(Glyph.SHARE, "공유(.ocrnote)") { cancel(); model.shareBook = note.id })
            }
        }
    }
}

/** 지우기 전에, 이어진 일정과 날을 알려 준다 */
private fun places(outside: Outside?, notes: List<Note>): String {
    val l = notes.flatMap { outside?.uses?.invoke(it.id).orEmpty() }.distinct()
    return if (l.isEmpty()) "" else "\n${l.take(3).joinToString(", ")}${if (l.size > 3) " 등 ${l.size}곳" else ""}에 이어져 있어요."
}

/** 옮길 폴더 고르기. 새 폴더를 만들어 바로 옮길 수도 있다 */
@Composable
private fun FolderChips(folders: List<Folder>, model: NotesModel, now: String?, marks: Boolean, pick: (String?) -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    Chips("") {
        Chip("폴더 없음", marks && now == null, Glyph.FOLDER) { pick(null) }
        for (f in folders) Chip(f.name, marks && now == f.id, Glyph.FOLDER) { pick(f.id) }
    }
    Wide("새 폴더", Glyph.ADD) { adding = true }
    if (adding) NameDialog("폴더 추가", "", { adding = false }) { model.addFolder(Folder(name = it, position = folders.size)) }
}

@Composable
private fun FirstPageTile(note: Note, model: NotesModel) {
    val first by produceState<Sheet?>(null, note.id, note.updatedAt) {
        value = model.firstSheet(note.id)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(.71f), contentAlignment = Alignment.Center) {
        first?.let { sheet ->
            val width = minOf(maxWidth, maxHeight * (sheet.page.width / sheet.page.height))
            PaperSheet(sheet, model, width, preview = true)
        }
    }
}

/** 두 줄까지 보인다. 넘치면 가운데를 줄여서 뒤쪽의 회차나 날짜가 남는다 */
@Composable
internal fun BookName(text: String, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val measure = rememberTextMeasurer(); val width = constraints.maxWidth; val base = LocalTextStyle.current
    val shown = remember(text, width, base) {
        val style = base.merge(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 1.35.em, lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)))
        fun fits(s: String) = measure.measure(s, style, constraints = Constraints(maxWidth = width)).lineCount <= 2
        if (fits(text)) text else {
            var low = 1; var high = text.length
            fun cut(n: Int) = text.take(n - n * 2 / 5).trimEnd() + "…" + text.takeLast(n * 2 / 5).trimStart()
            while (low < high) { val mid = (low + high + 1) / 2; if (fits(cut(mid))) low = mid else high = mid - 1 }
            cut(low)
        }
    }
    T(shown, 15.sp, Modifier.semantics { contentDescription = text }, weight = FontWeight.Bold, lines = 2)
}

/** 표지 한 권. 고르는 중이면 왼쪽 위에 동그라미가 나온다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(note: Note, model: NotesModel, shelf: StudyShelf, preview: Boolean, list: Boolean, textbook: Boolean, picked: Boolean?, pinned: Boolean, date: String, modifier: Modifier, open: () -> Unit, menu: () -> Unit) {
    val p = LocalPalette.current
    val tags = note.tagNames.lines().filter(String::isNotBlank)
    val beside = shelf.tabs[note.id].orEmpty().size
    val sub = (listOf(date) + (if (beside > 0) listOf("노트 $beside") else emptyList()) + if (list) tags.map { "#$it" } else emptyList()).joinToString(", ")
    @Composable
    fun face(modifier: Modifier, small: Boolean) = Box(modifier) {
        if (!small && !preview && beside > 0) BundleCover(note, model, shelf)
        else if (preview || note.cover == "none") Box(Modifier.shadow(2.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)).aspectRatio(COVER)) { FirstPageTile(note, model) }
        else BookCover(note.cover, null, Modifier.fillMaxWidth())
        if (picked != null) Box(Modifier.padding(if (small) 3.dp else 9.dp).size(if (small) 22.dp else 28.dp).clip(CircleShape).background(if (picked) p.note else p.sf.copy(alpha = .85f)).border(1.dp, if (picked) p.note else p.mut, CircleShape), Alignment.Center) {
            if (picked) Icon(Glyph.OK, 15.dp, p.onAccent, 2.4f)
        }
        if (!small && note.favorite) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(p.sf).semantics { contentDescription = "즐겨찾기" }, Alignment.Center) { Icon(Glyph.STAR, 15.dp, p.note, 2.4f) }
        if (!small && textbook && beside == 0) T("문서", 11.sp, Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(p.sf).padding(horizontal = 7.dp, vertical = 2.dp), p.view, FontWeight.Medium, 1)
    }
    val press = modifier.clickable(onClick = open).semantics { if (picked != null) selected = picked; onLongClick { menu(); true } }
    if (list) Row(Modifier.fillMaxWidth().drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.then(press).padding(vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        face(Modifier.width(46.dp), true)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { if (pinned) Pinned(); T(note.displayTitle, 16.sp, Modifier.weight(1f, false), weight = FontWeight.Medium, lines = 2); if (note.favorite) Icon(Glyph.STAR, 14.dp, p.note, 2.4f) }
            T(if (textbook) "문서, $sub" else sub, 13.sp, Modifier.padding(top = 2.dp), p.mut, lines = 1)
        }
        if (picked == null) IconTap(Glyph.MORE, "${note.displayTitle} 메뉴", onClick = menu)
    } else Column(press) {
        face(Modifier.fillMaxWidth(), false)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(start = 2.dp)) { BookName(note.displayTitle)
                Row(Modifier.padding(top = 1.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { if (pinned) Pinned(); T(sub, 12.sp, color = p.mut, lines = 1) } }
            if (picked == null) IconTap(Glyph.MORE, "${note.displayTitle} 메뉴", size = 18.dp, box = 44.dp, color = p.mut, onClick = menu)
        }
    }
}

@Composable
private fun Pinned() = Box(Modifier.semantics { contentDescription = "맨 위에 고정" }) { Icon(Glyph.UP, 13.dp, LocalPalette.current.note, 2.6f) }

private const val COVER = .77f
private enum class ViewMode(val label: String, val glyph: Glyph) { COVER("큰 표지", Glyph.LAYER), SMALL("작은 표지", Glyph.PAGES), LIST("목록", Glyph.DOTS), PAGE("첫 쪽", Glyph.NOTE) }
/** 정렬. [down]이면 최근이나 큰 것부터다 */
private enum class Order(val label: String, val down: Boolean) { MODIFIED("최신순", true), OPENED("최근에 연 순", true), CREATED("만든 날짜순", true), TITLE("이름순", false) }
private enum class Shown(val label: String) { ALL("모두"), NOTE("노트"), BOOK("문서") }
private enum class Up { MAKE, VIEW, SORT, FILTER, MORE, MOVE }

/** 책장 맨 앞의 폴더. 책을 끌어 올리면 색이 찬다 */
@Composable
private fun FolderTile(f: Folder, count: Int, list: Boolean, over: Boolean, covers: List<String>, modifier: Modifier, open: () -> Unit, menu: () -> Unit) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(14.dp)
    @OptIn(ExperimentalFoundationApi::class)
    val press = modifier.combinedClickable(onLongClickLabel = "폴더 메뉴", onLongClick = menu, onClick = open).semantics { contentDescription = "폴더 ${f.name}, ${count}권" }
    @Composable
    fun face(m: Modifier, small: Boolean) = Box(m.clip(shape).background(if (over) p.noteB else p.sf).border(if (over) 2.dp else 1.dp, if (over) p.note else p.ln, shape), Alignment.Center) {
        if (small || covers.isEmpty()) Icon(Glyph.FOLDER, if (small) 22.dp else 38.dp, p.note)
        else Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { for (c in covers.take(3)) BookCover(if (c == "none") "plain" else c, null, Modifier.weight(1f, false).widthIn(max = 62.dp)) }
    }
    if (list) Row(press.fillMaxWidth().drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.padding(vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        face(Modifier.size(46.dp), true); T(f.name, 16.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); T("${count}권", 13.sp, color = p.mut); Icon(Glyph.RIGHT, 18.dp, p.mut); Spacer(Modifier.width(6.dp))
    } else Column(press) {
        face(Modifier.fillMaxWidth().aspectRatio(1.5f), false)
        T(f.name, 15.sp, Modifier.padding(start = 2.dp, top = 6.dp), weight = FontWeight.Bold, lines = 2); T("${count}권", 12.sp, Modifier.padding(start = 2.dp, top = 1.dp), p.mut)
    }
}

@Composable
internal fun NoteList(model: NotesModel, startReview: Boolean, scan: () -> Unit) {
    val p = LocalPalette.current
    val book = bookPicker(model)
    val pages by model.studyPages.collectAsStateWithLifecycle(emptyList())
    val tabs by model.tabs.collectAsStateWithLifecycle(emptyList())
    val linked by model.linkedPages.collectAsStateWithLifecycle(emptyList())
    val loaded by model.books.collectAsStateWithLifecycle(null)
    val all = loaded.orEmpty()
    // 일정용 사본은 양식의 "쓴 것"에서 본다
    val books = remember(all) { all.filterNot { it.trashed || it.formId != null } }
    val pdfs by model.textbooks.collectAsStateWithLifecycle(emptyList())
    val tags by model.tags.collectAsStateWithLifecycle(emptyList())
    val shelf = remember(books, pages, tabs, linked) {
        StudyShelf(books.associateBy { it.id }, pages.groupBy { it.noteId }, tabs.groupBy { it.member.bookId }, linked.toSet())
    }
    val folders by model.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val outside = LocalOutside.current
    var creating by model::creating
    var searching by rememberSaveable { mutableStateOf(false) }
    var cut by rememberSaveable { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val prefs = LocalContext.current.getSharedPreferences("library", 0)
    // 예전의 "작게"는 작은 표지가 됐다
    var mode by rememberSaveable { mutableStateOf(prefs.getString("view", null).let { v -> ViewMode.entries.find { it.name == v } }?.let { if (it == ViewMode.COVER && prefs.getBoolean("small", false)) ViewMode.SMALL else it } ?: ViewMode.COVER) }
    fun show(m: ViewMode) { mode = m; prefs.edit().putString("view", m.name).putBoolean("small", false).apply() }
    var reviewing by model::reviewing
    LaunchedEffect(Unit) { if (startReview) reviewing = true }
    val due = dueReviews(model)
    if (reviewing) {
        ReviewScreen(model, due) { reviewing = false }
        return
    }
    if (creating) {
        NewBook(model) { creating = false }
        return
    }
    // 찾은 자리로 가면 공책이 열리므로 이 화면은 곧 사라진다.
    BackHandler(searching || cut) { searching = false; cut = false }
    if (searching) {
        SearchScreen(model) { searching = false }
        return
    }
    if (cut) {
        ExcerptShelf(model) { cut = false }
        return
    }
    val settings = BackupMenu(model, books)
    val folderId = model.folder
    val image = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) model.open(newBook = Document(Note(folderId = folderId)), image = uri)
    }
    var kind by rememberSaveable { mutableStateOf(Shown.ALL) }
    var trash by rememberSaveable { mutableStateOf(false) }
    var star by rememberSaveable { mutableStateOf(false) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    // 정렬은 폴더마다 따로 기억한다
    val where = folderId ?: "root"
    var order by remember(where) { mutableStateOf(Order.entries.find { it.name == prefs.getString("order.$where", prefs.getString("order", null)) } ?: Order.MODIFIED) }
    var turned by remember(where) { mutableStateOf(prefs.getBoolean("turned.$where", false)) }
    fun sort(o: Order) { turned = o == order && !turned; order = o; prefs.edit().putString("order.$where", o.name).putBoolean("turned.$where", turned).apply() }
    var pins by remember { mutableStateOf(prefs.getStringSet("pins", null).orEmpty().toSet()) }
    fun pin(id: String) { pins = if (id in pins) pins - id else pins + id; prefs.edit().putStringSet("pins", pins).apply() }
    // 고르는 중이 아니면 null
    var picked by remember { mutableStateOf<Set<String>?>(null) }
    var up by rememberSaveable { mutableStateOf<Up?>(null) }
    var addingTag by rememberSaveable { mutableStateOf(false) }
    var addingFolder by rememberSaveable { mutableStateOf(false) }
    var folderMenu by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    var throwing by remember { mutableStateOf(false) }
    val narrowed = tag != null || star || kind != Shown.ALL
    val opened = { id: String -> model.views.getLong("$id.opened", 0) }
    val rows = remember(all, folders, folderId, star, tag, trash, kind, pdfs, order, turned, pins) {
        val ids = pdfs.toSet(); val known = folders.mapTo(HashSet()) { it.id }
        val found = all.filter { n ->
            // 첫 화면에는 폴더에 넣지 않은 것만 놓는다. 거르는 동안에는 폴더 안의 것도 함께 찾는다
            if (trash) n.trashed else !n.trashed && n.formId == null && (if (folderId != null) n.folderId == folderId else narrowed || n.folderId == null || n.folderId !in known) && (!star || n.favorite) && (tag == null || tag in n.tagNames.lines()) &&
                when (kind) { Shown.ALL -> true; Shown.NOTE -> n.id !in ids; Shown.BOOK -> n.id in ids }
        }
        val up = when (order) { Order.MODIFIED -> found.sortedBy { it.updatedAt }; Order.OPENED -> found.sortedBy { opened(it.id) }; Order.CREATED -> found.sortedBy { it.createdAt }; Order.TITLE -> found.sortedWith(compareBy(naturalNames) { it.displayTitle }) }
        (if (order.down != turned) up.reversed() else up).let { l -> if (trash) l else l.sortedBy { it.id !in pins } }
    }
    val inside = folders.find { it.id == folderId }
    BackHandler(picked != null || trash || narrowed || folderId != null) {
        when { picked != null -> picked = null; trash -> trash = false; narrowed -> { tag = null; star = false; kind = Shown.ALL }; else -> model.enter(null) }
    }
    val accent = MaterialTheme.colorScheme.primary
    // 방금 만든 폴더. 보이는 곳까지 옮겨 가고 잠깐 색을 채운다
    var fresh by remember { mutableStateOf<String?>(null) }
    val grid = model.shelf; val top = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    // 끌고 있는 책과 그 자리, 폴더가 놓인 자리
    var drag by remember { mutableStateOf<Pair<Note, Offset>?>(null) }
    val spots = remember { mutableStateMapOf<String, Rect>() }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(fresh, folders) { val i = folders.indexOfFirst { it.id == fresh }; if (i >= 0) { grid.animateScrollToItem(i + if (due.isNotEmpty()) 1 else 0); delay(1600); fresh = null } }
    if (addingTag) NameDialog("새 태그", "", { addingTag = false }) { model.addTag(it.replace('\n', ' ').take(20), accent.toArgb(), tags.size) }
    if (addingFolder) NameDialog("폴더 추가", "", { addingFolder = false }) { fresh = Folder(name = it, position = (folders.maxOfOrNull { f -> f.position } ?: -1) + 1).also(model::addFolder).id; model.enter(null); tag = null; star = false; kind = Shown.ALL }
    naming?.let { id -> folders.find { it.id == id }?.let { f -> NameDialog("폴더 이름", f.name, { naming = null }) { if (it.isNotBlank()) model.nameFolder(id, it) } } }
    fun chosen() = all.filter { it.id in picked.orEmpty() }
    fun many(done: String, change: (Note) -> Note) {
        val old = chosen(); picked = null
        model.updateAll(old.map(change)); outside?.say?.invoke(done, null) { model.updateAll(old) }
    }
    val allTags = (tags.map { it.name } + books.flatMap { it.tagNames.lines() }).filter(String::isNotBlank).distinct()

    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg)) {
        val broad = maxWidth >= 420.dp
        fun dropAt(o: Offset) = spots.entries.firstOrNull { (k, r) -> r.contains(o) && (k == OUT || folders.any { it.id == k }) }?.key
        val over = drag?.let { dropAt(it.second) }
        fun move(n: Note, to: String?) {
            if (n.folderId == to) return
            model.updateAll(listOf(n.copy(folderId = to)))
            outside?.say?.invoke(folders.find { it.id == to }?.let { "'${it.name}' 폴더에 넣었어요" } ?: "폴더에서 꺼냈어요", null) { model.updateAll(listOf(n)) }
        }
        var origin by remember { mutableStateOf(Offset.Zero) }
        Column(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(start = if (trash || inside != null) 4.dp else 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (trash) BackTile("책장으로", p.note, p.noteB) { trash = false }
                else if (inside != null && !LocalBarBack.current) BackTile("내 노트로", p.note, p.noteB) { model.enter(null) }
                if (inside != null && !trash) Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    if (broad) { T("내 노트", 16.sp, Modifier.tap { model.enter(null) }.padding(vertical = 10.dp), p.mut, lines = 1); T("›", 16.sp, color = p.mut) }
                    T(inside.name, 20.sp, Modifier.weight(1f, false), weight = FontWeight.Bold, lines = 1)
                } else T(if (trash) "휴지통" else "내 노트", 20.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
                if (!trash) {
                    IconTap(mode.glyph, "보기 방식, 지금은 ${mode.label}", box = 46.dp) { up = Up.VIEW }
                    IconTap(Glyph.FIND, "검색", box = 46.dp) { searching = true }
                    Box(Modifier.padding(horizontal = 3.dp).size(46.dp).clip(RoundedCornerShape(15.dp)).background(p.noteB).tap { up = Up.MAKE }.semantics { contentDescription = "추가" }, Alignment.Center) { Icon(Glyph.ADD, 23.dp, p.note) }
                    IconTap(Glyph.MORE, "책장 더보기", box = 46.dp) { up = Up.MORE }
                }
            }
            if (!trash) Box(Modifier.fillMaxWidth().height(48.dp)) {
                if (drag != null && folderId != null) Row(Modifier.padding(horizontal = 14.dp).fillMaxSize().onGloballyPositioned { spots[OUT] = it.boundsInRoot() }.clip(RoundedCornerShape(12.dp)).background(if (over == OUT) p.noteB else p.sf).border(1.dp, if (over == OUT) p.note else p.ln, RoundedCornerShape(12.dp)), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    DisposableEffect(Unit) { onDispose { spots.remove(OUT) } }
                    Icon(Glyph.UP, 18.dp, p.note); T("여기에 놓으면 폴더에서 꺼내요", 14.sp, color = p.note)
                } else Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.height(44.dp).tap { up = Up.SORT }.semantics(mergeDescendants = true) { contentDescription = "정렬, ${order.label}" }.padding(horizontal = 6.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { T(order.label, 14.sp, color = p.mut); T(if (order.down != turned) "↓" else "↑", 14.sp, color = p.mut) }
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState(), reverseScrolling = true).padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp, Alignment.End), Alignment.CenterVertically) {
                        if (kind != Shown.ALL) Chip(kind.label, true, Glyph.CLOSE) { kind = Shown.ALL }
                        if (star) Chip("즐겨찾기", true, Glyph.CLOSE) { star = false }
                        tag?.let { Chip("#$it", true, Glyph.CLOSE) { tag = null } }
                    }
                    Box(Modifier.height(44.dp).tap { up = Up.FILTER }.padding(horizontal = 8.dp), Alignment.Center) { T("거르기", 14.sp, color = if (narrowed) p.note else p.mut, weight = if (narrowed) FontWeight.Bold else FontWeight.Normal) }
                }
            }
            val list = mode == ViewMode.LIST
            key(trash, star, tag, folderId, kind) {
                LazyVerticalGrid(if (list) GridCells.Fixed(1) else GridCells.Adaptive(if (mode == ViewMode.SMALL) 96.dp else 148.dp), Modifier.fillMaxSize(), grid,
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, if (picked != null) 100.dp else 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 14.dp)) {
                    if (due.isNotEmpty() && !trash && !narrowed && folderId == null) item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).tap { reviewing = true }.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Icon(Glyph.LOOP, 20.dp, p.note); T("오늘 복습 ${due.size}", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold); Icon(Glyph.RIGHT, 18.dp, p.mut)
                        }
                    }
                    val shelves = if (trash || narrowed || folderId != null) emptyList() else folders
                    items(shelves, key = { "f" + it.id }) { f ->
                        val within = books.filter { it.folderId == f.id }
                        DisposableEffect(f.id) { onDispose { spots.remove(f.id) } }
                        FolderTile(f, within.size, list, over == f.id || fresh == f.id, within.take(4).map { it.cover }, Modifier.onGloballyPositioned { spots[f.id] = it.boundsInRoot() }, { if (picked == null) model.enter(f.id) }) { if (picked == null) folderMenu = f.id }
                    }
                    // 폴더 다음의 책은 새 줄에서 시작한다
                    if (shelves.isNotEmpty()) item(key = "line", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(0.dp)) }
                    if (rows.isEmpty() && loaded != null && shelves.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(top = 36.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                            T(if (trash) "휴지통이 비었습니다." else if (books.isEmpty()) "아직 노트가 없습니다." else if (inside != null && !narrowed) "아직 비어 있어요. 첫 화면에서 책을 꾹 눌러 끌어다 넣으세요." else "이 조건에 맞는 노트가 없습니다.", 15.sp, color = p.mut)
                            if (!trash && books.isEmpty()) Column(Modifier.size(160.dp, 208.dp).drawBehind { drawRoundRect(p.note, cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))) }
                                .tap { up = Up.MAKE }, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(Glyph.ADD, 30.dp, p.note); T("만들기", 16.sp, weight = FontWeight.Bold) }
                        }
                    }
                    items(rows, key = { it.id }) { note ->
                        var at by remember { mutableStateOf(Offset.Zero) }
                        val menu = { if (picked == null) target = note.id }
                        val date = when (order) { Order.OPENED -> opened(note.id).takeIf { it > 0 }; Order.CREATED -> note.createdAt; else -> note.updatedAt }?.let { dayName(dayOf(it), LocalDate.now()) } ?: "아직 안 엶"
                        val current by rememberUpdatedState(note)
                        // 꾹 누르고 떼면 메뉴, 꾹 누른 채 움직이면 폴더로 끈다
                        val carry = Modifier.onGloballyPositioned { at = it.positionInRoot() }.pointerInput(note.id, picked != null, trash) {
                            if (picked != null) return@pointerInput
                            var way = 0f // 뗄 때 책이 함께 열리지 않게 held로 막는다
                            detectDragGesturesAfterLongPress({ way = 0f; held = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress); drag = current to at + it }, {
                                val d = drag; drag = null; held = false
                                if (way < 12.dp.toPx()) menu() else if (d != null && !trash) dropAt(d.second)?.let { k -> move(d.first, k.takeIf { it != OUT }) }
                            }, { val still = drag != null && way < 12.dp.toPx(); drag = null; held = false; if (still) menu() }) { c, o -> c.consume(); way += o.getDistance(); drag = drag?.let { it.first to it.second + o } }
                        }
                        BookTile(note, model, shelf, mode == ViewMode.PAGE, list, note.id in pdfs, picked?.let { note.id in it }, note.id in pins && !trash, date, carry.alpha(if (drag?.first?.id == note.id) .35f else 1f), open = {
                            val now = picked
                            when {
                                held -> Unit
                                now != null -> picked = if (note.id in now) now - note.id else now + note.id
                                trash -> target = note.id
                                else -> {
                                    // 묶음의 공책을 열면 교재와 나란히 연다.
                                    val home = shelf.tabs.entries.find { (id, l) -> id != note.id && l.any { it.member.noteId == note.id } }?.key
                                    if (home != null && note.id !in shelf.tabs) {
                                        model.views.edit().putString("$home.member", note.id).putBoolean("$home.paired", true).apply()
                                        model.open(home)
                                    } else if (note.id in pdfs && outside?.read != null) outside.read.invoke(note.id, null, null)
                                    else model.open(note.id)
                                }
                            }
                        }, menu = menu)
                    }
                }
            }
        }
        drag?.let { (n, o) -> Box(Modifier.offset { (o - origin).let { IntOffset((it.x - 34.dp.toPx()).toInt(), (it.y - 60.dp.toPx()).toInt()) } }.width(68.dp).shadow(10.dp, RoundedCornerShape(6.dp))) { BookCover(if (n.cover == "none") "plain" else n.cover, null, Modifier.fillMaxWidth()) } }
        picked?.let { now ->
            Row(Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 460.dp).fillMaxWidth().height(58.dp).shadow(8.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(p.sf).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                T("${now.size}권", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
                @Composable
                fun act(t: String, on: Boolean = now.isNotEmpty(), color: Color = p.ink, go: () -> Unit) = Box(Modifier.height(48.dp).then(if (on) Modifier.tap(onClick = go) else Modifier).padding(horizontal = 9.dp), Alignment.Center) { T(t, 14.sp, color = if (on) color else p.mut.copy(alpha = .5f), weight = if (color != p.ink) FontWeight.Bold else FontWeight.Normal, lines = 1) }
                act("전체", rows.isNotEmpty()) { picked = if (now.size == rows.size) emptySet() else rows.mapTo(HashSet()) { it.id } }
                act("폴더") { up = Up.MOVE }
                act("즐겨찾기") { many("${now.size}권을 즐겨찾기에 넣었어요") { it.copy(favorite = true) } }
                act("휴지통") { throwing = true }
                act("완료", true, p.note) { picked = null }
            }
        }
    }
    if (throwing) ConfirmDelete("${picked.orEmpty().size}권을 휴지통으로 옮길까요?" + places(outside, chosen()), { throwing = false }) { throwing = false; many("${picked.orEmpty().size}권을 휴지통으로 옮겼어요") { it.copy(trashed = true) } }
    val shut = { up = null }
    when (up) {
        null -> {}
        Up.MAKE -> ShelfSheet("만들기", shut) {
            Group("쓰기", Triple(Glyph.NOTE, "새 노트") { shut(); creating = true }, Triple(Glyph.PEN, "빠른 메모") { shut(); model.open(newBook = Document(Note(folderId = folderId))) },
                Triple(Glyph.FOLDER, "새 폴더") { shut(); addingFolder = true })
            Group("가져오기", Triple(Glyph.PDF, "PDF 문서") { if (!model.busy) { shut(); book() } }, Triple(Glyph.PICTURE, "그림") { shut(); image.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                Triple(Glyph.CAMERA, "카메라 스캔") { shut(); scan() })
        }
        Up.VIEW -> ShelfSheet("보기 방식", shut) {
            for (m in ViewMode.entries) Choice(m.label, mode == m, m.glyph) { show(m); shut() }
        }
        Up.SORT -> ShelfSheet("정렬", shut) {
            T("같은 것을 한 번 더 누르면 거꾸로 놓여요", 13.sp, Modifier.padding(start = 4.dp, bottom = 6.dp), p.mut)
            for (o in Order.entries) Choice(o.label, order == o, null, if (order == o) (if (o.down != turned) "↓" else "↑") else "") { sort(o) }
        }
        Up.FILTER -> ShelfSheet("거르기", shut) {
            Chips("종류") { for (k in Shown.entries) Chip(k.label, kind == k) { kind = k } }
            Chips("표시") { Chip("즐겨찾기", star, Glyph.STAR) { star = !star } }
            Chips("태그") { for (x in allTags) Chip("#$x", tag == x) { tag = if (tag == x) null else x }; Chip("새 태그", false, Glyph.ADD) { shut(); addingTag = true } }
        }
        Up.MORE -> ShelfSheet("책장", shut) {
            val gone = all.count { it.trashed }
            Group("다시 보기", Triple(Glyph.LOOP, if (due.isEmpty()) "복습" else "복습 ${due.size}") { shut(); reviewing = true }, Triple(Glyph.CUT, "발췌 모음") { shut(); cut = true },
                Triple(Glyph.TRASH, if (gone == 0) "휴지통" else "휴지통 $gone") { shut(); picked = null; trash = true })
            Wide("여러 권 고르기", Glyph.RIGHT) { shut(); picked = emptySet() }
            Group("관리", Triple(Glyph.SAVE, "백업과 복원") { shut(); model.backups.page = BackupPage.MENU }, Triple(Glyph.GEAR, "설정") { shut(); settings() })
        }
        Up.MOVE -> ShelfSheet("폴더로 옮기기", shut) { FolderChips(folders, model, null, false) { id -> shut(); val n = picked.orEmpty().size; many(folders.find { it.id == id }?.let { "${n}권을 '${it.name}' 폴더로 옮겼어요" } ?: "${n}권을 폴더에서 뺐어요") { it.copy(folderId = id) } } }
    }
    folders.find { it.id == folderMenu }?.let { f -> ShelfSheet(f.name, { folderMenu = null }) {
        Wide("이름 바꾸기", Glyph.PEN) { folderMenu = null; naming = f.id }
        Wide("폴더만 지우기", Glyph.TRASH) { folderMenu = null; val old = all.filter { it.folderId == f.id }; model.dropFolder(f); top.launch { delay(250); grid.scrollToItem(0) }; outside?.say?.invoke("폴더만 지웠어요. 노트는 그대로예요", null) { model.restoreFolder(f, old.map { it.id }) } }
    } }
    all.find { it.id == target }?.let { n -> BookActions(n, folders, model, n.id in pins, { pin(n.id) }) { target = null } }
}

private data class StudyShelf(val books: Map<String,Note>, val pages: Map<String,List<StudyPage>>,
    val tabs: Map<String,List<TabInfo>>, val linked: Set<String>)

/** 나란히 보는 노트가 있는 문서. 뒤로 노트가 조금 보이고, 아래 줄은 읽은 자리와 이은 쪽이다. 높이는 다른 표지와 같다 */
@Composable
private fun BundleCover(note: Note, model: NotesModel, shelf: StudyShelf) {
    val shown = shelf.tabs[note.id].orEmpty().take(2); val pages = shelf.pages[note.id].orEmpty(); val p = LocalPalette.current
    val current = model.views.getString("${note.id}.page", null)
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(COVER)) {
        val spread = maxWidth * .14f; val width = maxWidth - spread
        for (i in shown.indices.reversed()) {
            val book = shelf.books[shown[i].member.noteId] ?: continue
            BookCover(if (book.cover == "none") "plain" else book.cover, null, Modifier.align(Alignment.BottomStart).offset(x = spread * ((i + 1f) / shown.size)).width(width).scale(1f - .05f * (i + 1)))
        }
        Box(Modifier.align(Alignment.BottomStart).width(width)) {
            BookCover(note.cover, null, Modifier.fillMaxWidth())
            if (pages.isNotEmpty()) Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(5.dp)) {
                drawRect(p.sf.copy(alpha = .85f)); drawRect(p.note, size = Size(size.width * (pages.indexOfFirst { it.id == current } + 1f) / pages.size, size.height))
                for (page in pages) if (page.id in shelf.linked) { val x = size.width * (page.position + .5f) / pages.size; drawLine(p.ink, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx()) }
            }
        }
    }
}
