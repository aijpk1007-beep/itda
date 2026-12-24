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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.text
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
import kr.itda.core.emojiOf
import kr.itda.core.withEmoji
import kr.itda.core.withoutEmoji
import kr.itda.ui.EmojiPicker
import androidx.compose.ui.text.style.TextAlign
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

private enum class Action { MENU, EMOJI, NAME, COVER, MOVE, TAG, DELETE }

private const val OUT = "밖으로"

/** 서재의 아래 창 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShelfSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.bg) {
        Column(popupGuard(close, sheet = true).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 20.dp)) {
            if (title.isNotEmpty()) T(title, 20.sp, Modifier.padding(start = 4.dp, bottom = 4.dp), weight = FontWeight.Bold, lines = 1)
            content()
        }
    }
}

@Composable
internal fun Group(title: String, vararg items: Triple<Glyph, String, () -> Unit>) {
    val p = LocalPalette.current
    if (title.isEmpty()) Spacer(Modifier.height(8.dp)) else T(title, 13.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), p.mut, FontWeight.Medium)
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
internal fun Chip(t: String, on: Boolean, g: Glyph? = null, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else p.sf).tap(onClick = go).semantics { selected = on }.padding(horizontal = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (g != null) Icon(g, 16.dp, if (on) p.note else p.mut)
        T(t, 14.sp, color = if (on) p.note else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
    }
}

/** 하나만 고르는 줄 */
@Composable
internal fun Choice(t: String, on: Boolean, g: Glyph?, mark: String = "", go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).tap(onClick = go).semantics { selected = on }.padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (g != null) Icon(g, 20.dp, if (on) p.note else p.mut)
        T(t, 16.sp, Modifier.weight(1f), if (on) p.note else p.ink, if (on) FontWeight.Bold else FontWeight.Normal, 1); if (mark.isNotEmpty()) T(mark, 16.sp, color = p.note) else if (on) Icon(Glyph.OK, 18.dp, p.note)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Chips(title: String, content: @Composable () -> Unit) {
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
        Action.NAME -> NameDialog("이름 바꾸기", note.plainTitle, cancel) { update(note.copy(title = withEmoji(note.emoji, it))) }
        Action.EMOJI -> ShelfSheet("", cancel) { EmojiPicker(note.emoji) { update(note.copy(title = withEmoji(it, note.title))) } }
        Action.TAG -> BookTags(model, note.tagNames, cancel) { update(note.copy(tagNames = it)) }
        Action.DELETE -> ConfirmDelete((if (note.trashed) "노트와 사진을 영구 삭제할까요?" else "휴지통으로 옮길까요?") + places(outside, listOf(note)) +
            (if (books > 0) "\n노트 ${books}권에 발췌한 조각이 있어요. 붙인 그림은 남아요." else ""), cancel) {
            if (note.trashed) model.delete(note.id) else model.update(note.copy(trashed = true))
            cancel()
        }
        Action.COVER -> ShelfSheet("표지 바꾸기", cancel) { Covers(null, note.cover, book = note.id in pdfs) { update(note.copy(cover = Cover.picked(it, note.id in pdfs))) } }
        Action.MOVE -> ShelfSheet("폴더로 옮기기", cancel) { FolderChips(folders, model, note.folderId, true) { update(note.copy(folderId = it)) } }
        Action.MENU -> ShelfSheet("", cancel) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                SmallFace(note, model, note.id in pdfs, Modifier.width(44.dp)); T(note.displayTitle, 19.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 2)
            }
            if (note.trashed) {
                Wide("복원", Glyph.UNDO) { update(note.copy(trashed = false)) }
                Wide("영구 삭제", Glyph.TRASH) { action = Action.DELETE }
            } else {
                Group("", Triple(Glyph.FACE, "이모지") { action = Action.EMOJI }, Triple(Glyph.PICTURE, "표지") { action = Action.COVER },
                    Triple(Glyph.PEN, "이름") { action = Action.NAME }, Triple(Glyph.FOLDER, "폴더") { action = Action.MOVE },
                    *listOfNotNull(outside?.let { o -> Triple(Glyph.TIE, "잇기") { cancel(); o.tie(listOf(Material(note.id, null, 0, note.displayTitle, note.id in pdfs)), null) } },
                        pin?.let { Triple(Glyph.UP, if (pinned) "고정 풀기" else "고정") { it(); cancel() } }).toTypedArray(),
                    Triple(Glyph.COPY, "복제") { model.copyBook(note.id); cancel() }, Triple(Glyph.TRASH, "휴지통") { action = Action.DELETE })
                Group("더", Triple(Glyph.STAR, if (note.favorite) "즐겨찾기 해제" else "즐겨찾기") { update(note.copy(favorite = !note.favorite)) }, Triple(Glyph.TAG, "태그") { action = Action.TAG },
                    Triple(Glyph.PDF, "PDF") { cancel(); model.export.open(note.id, false) }, Triple(Glyph.PRINT, "인쇄") { cancel(); model.export.open(note.id, true) },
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

/** 두 줄까지 보인다. 넘치면 가운데를 줄여서 뒤쪽의 회차나 날짜가 남는다 */
@Composable
internal fun BookName(text: String, modifier: Modifier = Modifier, faint: Boolean = false, whole: String = text) = BoxWithConstraints(modifier) {
    val measure = rememberTextMeasurer(); val width = constraints.maxWidth; val base = LocalTextStyle.current
    val shown = remember(text, width, base) {
        val style = base.merge(TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em, lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)))
        fun fits(s: String) = measure.measure(s, style, constraints = Constraints(maxWidth = width)).lineCount <= 2
        fun one(s: String) = measure.measure(s, style, softWrap = false).size.width <= width
        // 두 줄이면 낱말 가운데가 아니라 띄어 쓴 곳에서 나눈다
        if (one(text)) text else text.indices.filter { text[it] == ' ' }.lastOrNull { one(text.take(it)) && one(text.drop(it + 1)) }?.let { text.take(it) + "\n" + text.drop(it + 1) } ?: if (fits(text)) text else {
            var low = 1; var high = text.length
            fun cut(n: Int) = text.take(n - n * 2 / 5).trimEnd() + "…" + text.takeLast(n * 2 / 5).trimStart()
            while (low < high) { val mid = (low + high + 1) / 2; if (fits(cut(mid))) low = mid else high = mid - 1 }
            cut(low)
        }
    }
    T(shown, 14.sp, Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = whole; this.text = androidx.compose.ui.text.AnnotatedString(text) }, if (faint) LocalPalette.current.mut else LocalPalette.current.ink, if (faint) FontWeight.Normal else FontWeight.SemiBold, 2, TextAlign.Center)
}

/** 책 한 권. 고르는 중이면 왼쪽 위에 동그라미가 나온다. 메뉴는 꾹 눌러 연다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(note: Note, model: NotesModel, shelf: StudyShelf, view: ShelfView, textbook: Boolean, first: String?, picked: Boolean?, pinned: Boolean, date: String, modifier: Modifier, open: () -> Unit, menu: () -> Unit) {
    val p = LocalPalette.current; val list = view == ShelfView.LIST; val big = view == ShelfView.BIG
    val tags = note.tagNames.lines().filter(String::isNotBlank)
    val beside = shelf.tabs[note.id].orEmpty().size
    val none = note.plainTitle.isBlank(); val name = note.plainTitle.ifBlank { first ?: "제목 없음" }
    val more = listOfNotNull("문서".takeIf { textbook }, "노트 $beside".takeIf { beside > 0 })
    @Composable
    fun mark(small: Boolean) = Box(Modifier.padding(if (small) 3.dp else 7.dp).size(if (small) 22.dp else 26.dp).clip(CircleShape).background(if (picked == true) p.note else p.sf.copy(alpha = .85f)).border(1.dp, if (picked == true) p.note else p.mut, CircleShape), Alignment.Center) {
        if (picked == true) Icon(Glyph.OK, 15.dp, p.onAccent, 2.4f)
    }
    @Composable
    fun signs() { if (pinned) Pinned(); if (note.favorite) Box(Modifier.semantics { contentDescription = "즐겨찾기" }) { Icon(Glyph.STAR, 13.dp, p.note, 2.4f) } }
    val press = modifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = open).semantics { if (picked != null) selected = picked; onLongClick("메뉴") { menu(); true } }
    if (list) Row(press.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.width(42.dp), Alignment.Center) { SmallFace(note, model, textbook, Modifier.width(38.dp)); if (picked != null) mark(true) }
        Column(Modifier.weight(1f)) {
            T((if (note.emoji.isEmpty()) "" else note.emoji + " ") + name, 16.sp, Modifier.semantics { contentDescription = note.displayTitle }, if (none) p.mut else p.ink, if (none) FontWeight.Normal else FontWeight.SemiBold, 2)
            (more + tags.map { "#$it" }).takeIf { it.isNotEmpty() }?.let { T(it.joinToString(", "), 13.sp, Modifier.padding(top = 1.dp), p.mut, lines = 1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { signs(); T(date, 13.sp, color = p.mut, lines = 1) }
    } else Column(press) {
        Box { if (beside > 0 && !big) BundleCover(note, model, shelf) else BookFace(note, model, textbook, big, Modifier.fillMaxWidth()); if (picked != null) mark(false) }
        ShelfLabel(if (note.showsPage(textbook, big) && !note.white(textbook) && note.emoji.isNotEmpty()) "${note.emoji} $name" else name, none, note.displayTitle) { signs(); T((listOf(date) + more).joinToString(", "), 12.sp, color = p.mut, lines = 1) }
    }
}

@Composable
private fun Pinned() = Box(Modifier.semantics { contentDescription = "맨 위에 고정" }) { Icon(Glyph.UP, 13.dp, LocalPalette.current.note, 2.6f) }

/** 정렬. [down]이면 최근이나 큰 것부터다 */
private enum class Order(val label: String, val down: Boolean) { MODIFIED("최신순", true), OPENED("최근에 연 순", true), CREATED("만든 날짜순", true), TITLE("이름순", false) }
private enum class Shown(val label: String) { ALL("모두"), NOTE("노트"), BOOK("문서") }
private enum class Up { MAKE, VIEW, SORT, FILTER, MORE, MOVE }

/** 폴더를 꾹 눌러 여는 창. Note와 Viewer가 함께 쓴다 */
@Composable
internal fun FolderMenu(f: Folder, model: NotesModel, inside: List<Note>, open: () -> Unit, dropped: () -> Unit = {}, close: () -> Unit) {
    var step by rememberSaveable(f.id) { mutableStateOf("") }; val outside = LocalOutside.current
    when (step) {
        "name" -> NameDialog("폴더 이름", withoutEmoji(f.name), close) { if (it.isNotBlank()) model.nameFolder(f.id, withEmoji(emojiOf(f.name), it)) }
        "emoji" -> ShelfSheet("", close) { EmojiPicker(emojiOf(f.name)) { e -> withEmoji(e, f.name).takeIf(String::isNotBlank)?.let { model.nameFolder(f.id, it) }; close() } }
        else -> ShelfSheet("", close) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { FolderFace(f.name, f.tint, Modifier.width(54.dp)); T(f.plainName, 19.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 2) }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState())) { folderColors.forEachIndexed { i, c -> ShelfDot(c, f.tint == c, "폴더 색 ${i + 1}") { model.change(f.copy(color = c.toArgb())) } } }
            Group("", Triple(Glyph.FACE, "이모지") { step = "emoji" }, Triple(Glyph.PEN, "이름 바꾸기") { step = "name" }, Triple(Glyph.FOLDER, "열기") { close(); open() },
                Triple(Glyph.TRASH, "폴더만 지우기") { close(); model.dropFolder(f); dropped(); outside?.say?.invoke("폴더만 지웠어요. 안에 있던 것은 그대로예요", null) { model.restoreFolder(f, inside.map { it.id }) } })
        }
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
    val shelved by model.folders.collectAsStateWithLifecycle<List<Folder>?>(null)
    val folders = shelved.orEmpty()
    val outside = LocalOutside.current
    var creating by model::creating
    var searching by rememberSaveable { mutableStateOf(false) }
    var cut by rememberSaveable { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val prefs = LocalContext.current.getSharedPreferences("library", 0)
    var mode by rememberSaveable { mutableStateOf(prefs.shelfView("view")) }
    fun show(m: ShelfView) { mode = m; prefs.edit().putString("view", m.name).apply() }
    val firsts by model.firstWords.collectAsStateWithLifecycle(emptyMap())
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
        val up = when (order) { Order.MODIFIED -> found.sortedBy { it.updatedAt }; Order.OPENED -> found.sortedBy { opened(it.id) }; Order.CREATED -> found.sortedBy { it.createdAt }; Order.TITLE -> found.sortedWith(compareBy(naturalNames) { it.plainTitle.ifBlank { "제목 없음" } }) }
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
    var folded by remember { mutableStateOf(prefs.getBoolean("folders.shut", false)) }
    fun fold(v: Boolean) { folded = v; prefs.edit().putBoolean("folders.shut", v).apply() }
    // 거르거나 폴더에 들어가면 맨 위부터 보인다. 첫 화면으로 돌아오면 보던 자리다
    val place = listOf(trash, star, tag, kind, folderId); val seen = remember { mutableStateOf(place) }
    SideEffect {
        if (seen.value == place) return@SideEffect
        val (i, o) = if (place == home) model.shelfSpot else 0 to 0
        if (seen.value == home) model.shelfSpot = grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
        seen.value = place; grid.requestScrollToItem(i, o)
    }
    // 맨 위를 보고 있었으면 뒤늦게 생긴 "오늘 복습"도 보이게 맨 위에 둔다
    LaunchedEffect(due.isNotEmpty()) { if (due.isNotEmpty() && grid.firstVisibleItemIndex <= 1 && grid.firstVisibleItemScrollOffset == 0) grid.requestScrollToItem(0) }
    LaunchedEffect(fresh, folders) { val i = folders.indexOfFirst { it.id == fresh }; if (i >= 0) { fold(false); grid.animateScrollToItem(i + if (due.isNotEmpty()) 2 else 1); delay(1600); fresh = null } }
    if (addingTag) NameDialog("새 태그", "", { addingTag = false }) { model.addTag(it.replace('\n', ' ').take(20), accent.toArgb(), tags.size) }
    if (addingFolder) NameDialog("폴더 추가", "", { addingFolder = false }) { fresh = Folder(name = it, position = (folders.maxOfOrNull { f -> f.position } ?: -1) + 1).also(model::addFolder).id; model.enter(null); tag = null; star = false; kind = Shown.ALL }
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
                    IconTap(Glyph.FIND, "찾기", box = 46.dp) { outside?.find?.invoke() ?: run { searching = true } }
                    IconTap(Glyph.ADD, "추가", size = 24.dp, box = 46.dp) { up = Up.MAKE }
                    IconTap(Glyph.MORE, "책장 더보기", box = 46.dp) { up = Up.MORE }
                }
            }
            if (!trash) Box(Modifier.fillMaxWidth().height(48.dp)) {
                if (drag != null && folderId != null) Row(Modifier.padding(horizontal = 14.dp).fillMaxSize().onGloballyPositioned { spots[OUT] = it.boundsInRoot() }.clip(RoundedCornerShape(12.dp)).background(if (over == OUT) p.noteB else p.sf).border(1.dp, if (over == OUT) p.note else p.ln, RoundedCornerShape(12.dp)), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    DisposableEffect(Unit) { onDispose { spots.remove(OUT) } }
                    Icon(Glyph.UP, 18.dp, p.note); T("여기에 놓으면 폴더에서 꺼내요", 14.sp, color = p.note)
                } else ShelfBar(mode, order.label, order.down == turned, narrowed, p.note, { up = Up.VIEW }, { up = Up.SORT }, { up = Up.FILTER }) {
                    if (kind != Shown.ALL) Chip(kind.label, true, Glyph.CLOSE) { kind = Shown.ALL }
                    if (star) Chip("즐겨찾기", true, Glyph.CLOSE) { star = false }
                    tag?.let { Chip("#$it", true, Glyph.CLOSE) { tag = null } }
                }
            }
            val list = mode == ShelfView.LIST
            key(trash, star, tag, folderId, kind) {
                // 하나씩 읽히는 대로 놓으면 나중에 온 폴더가 위로 밀려나 숨는다. 다 읽고 한 번에 놓는다
                if (loaded != null && shelved != null) LazyVerticalGrid(mode.cells(this@BoxWithConstraints.maxWidth), Modifier.fillMaxSize(), grid,
                    contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, if (picked != null) 100.dp else 40.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 24.dp)) {
                    if (due.isNotEmpty() && !trash && !narrowed && folderId == null) item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).tap { reviewing = true }.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Icon(Glyph.LOOP, 20.dp, p.note); T("오늘 복습 ${due.size}", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold); Icon(Glyph.RIGHT, 18.dp, p.mut)
                        }
                    }
                    val shelves = if (trash || narrowed || folderId != null) emptyList() else folders
                    // 폴더는 폴더끼리, 노트는 새 줄에서 노트끼리 모은다
                    if (shelves.isNotEmpty()) item("folders", { GridItemSpan(maxLineSpan) }) { ShelfHead("폴더", shelves.size, !folded) { fold(!folded) } }
                    if (!folded) items(shelves, key = { "f" + it.id }) { f ->
                        val within = books.filter { it.folderId == f.id }
                        DisposableEffect(f.id) { onDispose { spots.remove(f.id) } }
                        FolderTile(f, "${within.size}권", list, Modifier.onGloballyPositioned { spots[f.id] = it.boundsInRoot() }, over == f.id || fresh == f.id, { if (picked == null) model.enter(f.id) }) { if (picked == null) folderMenu = f.id }
                    }
                    if (rows.isEmpty() && loaded != null && shelves.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(top = 36.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                            T(if (trash) "휴지통이 비었습니다." else if (books.isEmpty()) "아직 노트가 없습니다." else if (inside != null && !narrowed) "아직 비어 있어요. 첫 화면에서 책을 꾹 눌러 끌어다 넣으세요." else "이 조건에 맞는 노트가 없습니다.", 15.sp, color = p.mut)
                            if (!trash && books.isEmpty()) Column(Modifier.size(160.dp, 208.dp).drawBehind { drawRoundRect(p.note, cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))) }
                                .tap { up = Up.MAKE }, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(Glyph.ADD, 30.dp, p.note); T("만들기", 16.sp, weight = FontWeight.Bold) }
                        }
                    }
                    if (shelves.isNotEmpty() && rows.isNotEmpty()) item("notes", { GridItemSpan(maxLineSpan) }) { ShelfHead("노트", rows.size) }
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
                        BookTile(note, model, shelf, mode, note.id in pdfs, firsts[note.id], picked?.let { note.id in it }, note.id in pins && !trash, date, carry.alpha(if (drag?.first?.id == note.id) .35f else 1f), open = {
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
        drag?.let { (n, o) -> Box(Modifier.offset { (o - origin).let { IntOffset((it.x - 34.dp.toPx()).toInt(), (it.y - 60.dp.toPx()).toInt()) } }.width(68.dp).shadow(10.dp, RoundedCornerShape(6.dp))) { SmallFace(n, model, n.id in pdfs, Modifier.fillMaxWidth()) } }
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
        Up.VIEW -> ShelfSheet("보기", shut) {
            for (m in ShelfView.entries) Choice(m.label, mode == m, null) { show(m); shut() }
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
    folders.find { it.id == folderMenu }?.let { f -> FolderMenu(f, model, all.filter { it.folderId == f.id }, { model.enter(f.id) }, { top.launch { delay(250); grid.scrollToItem(0) } }) { folderMenu = null } }
    all.find { it.id == target }?.let { n -> BookActions(n, folders, model, n.id in pins, { pin(n.id) }) { target = null } }
}

/** 책장의 첫 화면: 거르지 않고 폴더 밖 */
private val home = listOf(false, false, null, Shown.ALL, null)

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
            BookCover(book.cover, null, Modifier.align(Alignment.BottomStart).offset(x = spread * ((i + 1f) / shown.size)).width(width).scale(1f - .05f * (i + 1)), line = book.line)
        }
        Box(Modifier.align(Alignment.BottomStart).width(width)) {
            BookFace(note, model, true, false, Modifier.fillMaxWidth())
            if (pages.isNotEmpty()) Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(5.dp)) {
                drawRect(p.sf.copy(alpha = .85f)); drawRect(p.note, size = Size(size.width * (pages.indexOfFirst { it.id == current } + 1f) / pages.size, size.height))
                for (page in pages) if (page.id in shelf.linked) { val x = size.width * (page.position + .5f) / pages.size; drawLine(p.ink, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx()) }
            }
        }
    }
}
