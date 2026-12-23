package kr.ocrnote.ui.note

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: String, content: @Composable () -> Unit) {
    if (title.isNotEmpty()) T(title, 13.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), LocalPalette.current.mut, FontWeight.Medium)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
internal fun BookActions(note: Note, folders: List<Folder>, model: NotesModel, cancel: () -> Unit) {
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
        Action.DELETE -> ConfirmDelete((if (note.trashed) "공책과 사진을 영구 삭제할까요?" else "휴지통으로 옮길까요?") + places(outside, listOf(note)) +
            (if (books > 0) "\n공책 ${books}권에 발췌한 조각이 있어요. 붙인 그림은 남아요." else ""), cancel) {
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
                if (outside != null) Wide("잇기", Glyph.TIE) { cancel(); outside.tie(listOf(Material(note.id, null, 0, note.displayTitle, note.id in pdfs))) }
                Group("바꾸기", Triple(Glyph.PEN, "이름") { action = Action.NAME }, Triple(Glyph.PICTURE, "표지") { action = Action.COVER },
                    Triple(Glyph.TAG, "태그") { action = Action.TAG }, Triple(Glyph.FOLDER, "폴더") { action = Action.MOVE })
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

/** 표지 한 권. 고르는 중이면 왼쪽 위에 동그라미가 나온다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(note: Note, model: NotesModel, shelf: StudyShelf, preview: Boolean, list: Boolean, textbook: Boolean, picked: Boolean?, today: LocalDate, open: () -> Unit, menu: () -> Unit) {
    val p = LocalPalette.current
    val tags = note.tagNames.lines().filter(String::isNotBlank)
    val sub = (listOf(dayName(dayOf(note.updatedAt), today)) + if (list) tags.map { "#$it" } else emptyList()).joinToString(", ")
    @Composable
    fun face(modifier: Modifier, small: Boolean) = Box(modifier) {
        if (preview || note.cover == "none") Box(Modifier.shadow(2.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp))) { FirstPageTile(note, model) }
        else if (!small && note.id in shelf.pages) Column { BundleCover(note, model, shelf) }
        else BookCover(note.cover, null, Modifier.fillMaxWidth())
        if (picked != null) Box(Modifier.padding(if (small) 3.dp else 9.dp).size(if (small) 22.dp else 28.dp).clip(CircleShape).background(if (picked) p.note else p.sf.copy(alpha = .85f)).border(1.dp, if (picked) p.note else p.mut, CircleShape), Alignment.Center) {
            if (picked) Icon(Glyph.OK, 15.dp, p.onAccent, 2.4f)
        }
        if (!small && note.favorite) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(p.sf).semantics { contentDescription = "즐겨찾기" }, Alignment.Center) { Icon(Glyph.STAR, 15.dp, p.note, 2.4f) }
        if (!small && textbook && note.id !in shelf.pages) T("교재", 11.sp, Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(p.sf).padding(horizontal = 7.dp, vertical = 2.dp), p.view, FontWeight.Medium, 1)
    }
    val press = Modifier.combinedClickable(onLongClick = menu, onClick = open).semantics { if (picked != null) selected = picked }
    if (list) Row(Modifier.fillMaxWidth().drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.then(press).padding(vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        face(Modifier.width(46.dp), true)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { T(note.displayTitle, 16.sp, Modifier.weight(1f, false), weight = FontWeight.Medium, lines = 1); if (note.favorite) Icon(Glyph.STAR, 14.dp, p.note, 2.4f) }
            T(if (textbook) "교재, $sub" else sub, 13.sp, Modifier.padding(top = 2.dp), p.mut, lines = 1)
        }
        if (picked == null) IconTap(Glyph.MORE, "${note.displayTitle} 메뉴", onClick = menu)
    } else Column(press) {
        face(Modifier.fillMaxWidth(), false)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(start = 2.dp)) { T(note.displayTitle, 15.sp, weight = FontWeight.Bold, lines = 1); T(sub, 12.sp, Modifier.padding(top = 1.dp), p.mut, lines = 1) }
            if (picked == null) IconTap(Glyph.MORE, "${note.displayTitle} 메뉴", size = 18.dp, box = 44.dp, color = p.mut, onClick = menu)
        }
    }
}

private enum class ViewMode(val label: String) { COVER("표지"), PAGE("첫 쪽"), LIST("목록") }
private enum class Order(val label: String) { MODIFIED("최근"), CREATED("만든 날"), TITLE("이름") }
private enum class Shown(val label: String) { ALL("전체"), NOTE("공책"), BOOK("교재"), PAIR("묶음") }
private enum class Up { MAKE, VIEW, MORE, FOLDERS, MOVE }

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
    var mode by rememberSaveable { mutableStateOf(prefs.getString("view", null).let { v -> ViewMode.entries.find { it.name == v } } ?: ViewMode.COVER) }
    // 예전의 "표지 작게"는 표지와 작게로 나눴다
    var small by rememberSaveable { mutableStateOf(prefs.getBoolean("small", prefs.getString("view", null) == "SMALL")) }
    var order by rememberSaveable { mutableStateOf(Order.entries.find { it.name == prefs.getString("order", null) } ?: Order.MODIFIED) }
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
    // 고르는 중이 아니면 null
    var picked by remember { mutableStateOf<Set<String>?>(null) }
    var up by rememberSaveable { mutableStateOf<Up?>(null) }
    var addingTag by rememberSaveable { mutableStateOf(false) }
    var addingFolder by rememberSaveable { mutableStateOf(false) }
    var throwing by remember { mutableStateOf(false) }
    val rows = remember(all, folderId, star, tag, trash, kind, pdfs, shelf, order) {
        val ids = pdfs.toSet()
        all.filter { n ->
            if (trash) n.trashed else !n.trashed && n.formId == null && (folderId == null || n.folderId == folderId) && (!star || n.favorite) && (tag == null || tag in n.tagNames.lines()) &&
                when (kind) { Shown.ALL -> true; Shown.NOTE -> n.id !in ids; Shown.BOOK -> n.id in ids; Shown.PAIR -> n.id in shelf.pages }
        }.let { l -> when (order) { Order.MODIFIED -> l; Order.CREATED -> l.sortedByDescending { it.createdAt }; Order.TITLE -> l.sortedBy { it.displayTitle } } }
    }
    val narrowed = folderId != null || tag != null || star || kind != Shown.ALL
    BackHandler(picked != null || trash || narrowed) {
        when { picked != null -> picked = null; trash -> trash = false; else -> { model.enter(null); tag = null; star = false; kind = Shown.ALL } }
    }
    val accent = MaterialTheme.colorScheme.primary
    if (addingTag) NameDialog("새 태그", "", { addingTag = false }) { model.addTag(it.replace('\n', ' ').take(20), accent.toArgb(), tags.size) }
    if (addingFolder) NameDialog("폴더 추가", "", { addingFolder = false }) { model.addFolder(Folder(name = it, position = folders.size)) }
    fun chosen() = all.filter { it.id in picked.orEmpty() }
    fun many(done: String, change: (Note) -> Note) {
        val old = chosen(); picked = null
        model.updateAll(old.map(change)); outside?.say?.invoke(done, null) { model.updateAll(old) }
    }
    val allTags = (tags.map { it.name } + books.flatMap { it.tagNames.lines() }).filter(String::isNotBlank).distinct()

    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg)) {
        val wide = maxWidth >= 700.dp
        val kinds: @Composable (Modifier) -> Unit = { m -> Segments(Shown.entries.map { it to it.label }, kind, m, fill = !wide) { kind = it; picked = picked?.let { emptySet() } } }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(start = if (trash) 4.dp else 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (trash) IconTap(Glyph.LEFT, "서재로") { trash = false }
                T(if (trash) "휴지통" else "공책과 교재", 20.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
                if (!trash) {
                    if (wide) { kinds(Modifier); Spacer(Modifier.width(8.dp)) }
                    IconTap(Glyph.SORT, "보기와 정렬", box = 46.dp) { up = Up.VIEW }
                    IconTap(Glyph.FIND, "검색", box = 46.dp) { searching = true }
                    Box(Modifier.padding(horizontal = 3.dp).size(46.dp).clip(RoundedCornerShape(15.dp)).background(p.noteB).tap { up = Up.MAKE }.semantics { contentDescription = "추가" }, Alignment.Center) { Icon(Glyph.ADD, 23.dp, p.note) }
                    IconTap(Glyph.MORE, "서재 더보기", box = 46.dp) { up = Up.MORE }
                }
            }
            if (!trash) {
                if (!wide) kinds(Modifier.fillMaxWidth().padding(horizontal = 14.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
                    Chip("즐겨찾기", star, Glyph.STAR) { star = !star }
                    for (f in folders) Chip(f.name, folderId == f.id, Glyph.FOLDER) { model.enter(if (folderId == f.id) null else f.id) }
                    for (t in allTags) Chip("#$t", tag == t) { tag = if (tag == t) null else t }
                    Chip("폴더, 태그", false, Glyph.ADD) { up = Up.FOLDERS }
                }
            }
            val list = mode == ViewMode.LIST
            key(trash, star, tag, folderId, kind) {
                LazyVerticalGrid(if (list) GridCells.Fixed(1) else GridCells.Adaptive(if (small) 104.dp else 148.dp), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, if (picked != null) 100.dp else 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 14.dp)) {
                    if (due.isNotEmpty() && !trash && !narrowed) item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).tap { reviewing = true }.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Icon(Glyph.LOOP, 20.dp, p.note); T("오늘 복습 ${due.size}", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold); Icon(Glyph.RIGHT, 18.dp, p.mut)
                        }
                    }
                    if (rows.isEmpty() && loaded != null) item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(top = 36.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                            T(if (trash) "휴지통이 비었습니다." else if (books.isEmpty()) "아직 공책이 없습니다." else "이 조건에 맞는 공책이 없습니다.", 15.sp, color = p.mut)
                            if (!trash && books.isEmpty()) Column(Modifier.size(160.dp, 208.dp).drawBehind { drawRoundRect(p.note, cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))) }
                                .tap { up = Up.MAKE }, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(Glyph.ADD, 30.dp, p.note); T("만들기", 16.sp, weight = FontWeight.Bold) }
                        }
                    }
                    items(rows, key = { it.id }) { note ->
                        BookTile(note, model, shelf, mode == ViewMode.PAGE, list, note.id in pdfs, picked?.let { note.id in it }, LocalDate.now(), open = {
                            val now = picked
                            when {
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
                        }) { if (picked == null) target = note.id }
                    }
                }
            }
        }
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
            Group("쓰기", Triple(Glyph.NOTE, "새 공책") { shut(); creating = true }, Triple(Glyph.PEN, "빠른 메모") { shut(); model.open(newBook = Document(Note(folderId = folderId))) })
            Group("가져오기", Triple(Glyph.PDF, "PDF 교재") { if (!model.busy) { shut(); book() } }, Triple(Glyph.PICTURE, "그림") { shut(); image.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                Triple(Glyph.CAMERA, "카메라 스캔") { shut(); scan() })
        }
        Up.VIEW -> ShelfSheet("보기와 정렬", shut) {
            Chips("모양") { for (m in ViewMode.entries) Chip(m.label, mode == m) { mode = m; prefs.edit().putString("view", m.name).putBoolean("small", small).apply() } }
            if (mode != ViewMode.LIST) Chips("크기") { for ((v, t) in listOf(false to "크게", true to "작게")) Chip(t, small == v) { small = v; prefs.edit().putString("view", mode.name).putBoolean("small", v).apply() } }
            Chips("정렬") { for (o in Order.entries) Chip(o.label, order == o) { order = o; prefs.edit().putString("order", o.name).apply() } }
            Wide("여러 권 고르기", Glyph.RIGHT) { shut(); picked = emptySet() }
        }
        Up.MORE -> ShelfSheet("서재", shut) {
            val gone = all.count { it.trashed }
            Group("다시 보기", Triple(Glyph.LOOP, if (due.isEmpty()) "복습" else "복습 ${due.size}") { shut(); reviewing = true }, Triple(Glyph.CUT, "발췌 모음") { shut(); cut = true },
                Triple(Glyph.TRASH, if (gone == 0) "휴지통" else "휴지통 $gone") { shut(); picked = null; trash = true })
            Group("관리", Triple(Glyph.SAVE, "백업과 복원") { shut(); model.backups.page = BackupPage.MENU }, Triple(Glyph.GEAR, "설정") { shut(); settings() })
        }
        Up.FOLDERS -> ShelfSheet("폴더와 태그", shut) {
            if (folders.isNotEmpty()) {
                Chips("폴더") { for (f in folders) Chip("${f.name} 빼기", false, Glyph.CLOSE) { val old = all.filter { it.folderId == f.id }; if (folderId == f.id) model.enter(null); shut(); model.dropFolder(f); outside?.say?.invoke("폴더만 지웠어요. 공책은 그대로예요", null) { model.restoreFolder(f, old.map { it.id }) } } }
            }
            Wide("새 폴더", Glyph.ADD) { shut(); addingFolder = true }
            Wide("새 태그", Glyph.ADD) { shut(); addingTag = true }
        }
        Up.MOVE -> ShelfSheet("폴더로 옮기기", shut) { FolderChips(folders, model, null, false) { id -> shut(); val n = picked.orEmpty().size; many(folders.find { it.id == id }?.let { "${n}권을 '${it.name}' 폴더로 옮겼어요" } ?: "${n}권을 폴더에서 뺐어요") { it.copy(folderId = id) } } }
    }
    all.find { it.id == target }?.let { BookActions(it, folders, model) { target = null } }
}

private data class StudyShelf(val books: Map<String,Note>, val pages: Map<String,List<StudyPage>>,
    val tabs: Map<String,List<TabInfo>>, val linked: Set<String>)

@Composable
private fun BundleCover(note: Note, model: NotesModel, shelf: StudyShelf) {
    val tabs = shelf.tabs[note.id].orEmpty()
    val pages = shelf.pages.getValue(note.id)
    val current = model.views.getString("${note.id}.page",null)
    val progress = (pages.indexOfFirst { it.id == current } + 1f) / pages.size
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val spread = if (tabs.isEmpty()) 0.dp else maxWidth * .32f
        val width = maxWidth - spread
        val shown = tabs.take(3)
        for (i in shown.indices.reversed()) {
            val book = shelf.books[shown[i].member.noteId] ?: continue
            val tile = Modifier.offset(x = spread * ((i + 1f) / shown.size)).width(width)
            if (book.cover == "none") Box(tile) { FirstPageTile(book, model) }
            else BookCover(book.cover, null, tile)
        }
        BookCover(note.cover,note.title,Modifier.width(width))
    }
    if (tabs.isNotEmpty()) {
        val shown = tabs.take(3)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End,verticalArrangement=Arrangement.spacedBy(3.dp)) {
            for (tab in shown) Text(tab.title.ifBlank { "제목 없음" },maxLines=1,
                style=MaterialTheme.typography.labelSmall,color=PaperColors.sheet,
                modifier=Modifier
                    .background(Color(tab.member.color),MaterialTheme.shapes.small).padding(3.dp))
            if (tabs.size > shown.size) Muted("+${tabs.size-shown.size}")
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    val mark = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().padding(vertical=5.dp).height(6.dp)) {
        drawRect(accent.copy(alpha=.18f))
        drawRect(accent,size=Size(size.width*progress,size.height))
        for (page in pages) if (page.id in shelf.linked) {
            val x = size.width*(page.position+.5f)/pages.size
            drawLine(mark,Offset(x,0f),Offset(x,size.height),2.dp.toPx())
        }
    }
    Muted("공책 ${tabs.size} · 연결 ${tabs.sumOf { it.total }}", lines = 1)
}
