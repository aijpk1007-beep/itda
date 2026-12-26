package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.ownSide
import kr.itda.ui.tap
import kr.ocrnote.data.Folder
import kr.ocrnote.data.FolderTree
import kr.ocrnote.data.Note
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.theme.OcrNoteTheme

/** 오늘 남은 일정. 같은 이름의 공책이나 이어 둔 공책이 있으면 "오늘 일정에 쓸 것"에 나온다 */
class Need(val id: String, val name: String, val time: String, val books: Set<String> = emptySet())

fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
internal fun dayName(day: LocalDate, today: LocalDate) = when (day) {
    today -> "오늘"
    today.minusDays(1) -> "어제"
    else -> (if (day.year == today.year) "" else "${day.year}년 ") + "${day.monthValue}월 ${day.dayOfMonth}일"
}

/** Home의 노트 쪽: 이어 보기, 오늘 일정에 쓸 것, 책장 */
@Composable
fun HomeNotes(model: NotesModel, needs: List<Need>, today: LocalDate, list: LazyListState, open: (String) -> Unit, openFor: (Need, String) -> Unit, quick: () -> Unit, create: () -> Unit, library: () -> Unit) {
    val p = LocalPalette.current
    val all by model.books.seen(null)
    val pdfs by model.textbooks.seen(emptyList())
    val folders by model.folders.seen(emptyList())
    val words by model.firstWords.seen(emptyMap())
    val books = remember(all) { all?.filterNot { it.trashed || it.formId != null } } ?: return
    val texts = remember(pdfs) { pdfs.toSet() }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    val tree = remember(folders) { FolderTree(folders) }
    if (folder != null && folders.none { it.id == folder }) folder = null
    val used = remember(books, needs) {
        needs.mapNotNull { n ->
            val tied = books.filter { it.id in n.books }
            val named = books.filter { kr.itda.core.withoutEmoji(it.title).let { t -> t.isNotBlank() && t == kr.itda.core.withoutEmoji(n.name) } && it !in tied }
            (tied + named).take(3).takeIf { it.isNotEmpty() }?.let { n to it }
        }
    }
    OcrNoteTheme(p.dark) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val room = maxWidth - 32.dp
            val columns = (((room + 16.dp) / 116.dp).toInt()).coerceAtLeast(3)
            val wide = maxWidth >= 600.dp
            val shown = remember(books, folder) { books.filter { folder == null || tree.within(it.folderId, folder!!) } }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 40.dp)) {
                item("recent") {
                    // 쪽 그림이 여럿이라 다시 만들면 걸린다. 화면 밖으로 나가도 그대로 둔다
                    val keep = androidx.compose.ui.layout.LocalPinnableContainer.current
                    DisposableEffect(keep) { val held = keep?.pin(); onDispose { held?.release() } }
                    Heading("이어 보기", "새로 쓰기", Glyph.PEN, quick)
                    if (books.isEmpty()) T("쓰던 노트와 문서가 여기에 모여요.", 14.sp, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), p.mut)
                    else Row(Modifier.fillMaxWidth().ownSide().padding(horizontal = 16.dp), Arrangement.spacedBy(13.dp)) {
                        books.take(7).forEachIndexed { i, note -> key(note.id) { Recent(note, model, words[note.id], i == 0, wide, note.id in texts, today) { open(note.id) } } }
                    }
                    Spacer(Modifier.height(26.dp))
                }
                if (used.isNotEmpty()) item("needs") {
                    Heading("오늘 일정에 쓸 것")
                    val across = (room / 220.dp).toInt().coerceIn(1, 3)
                    used.chunked(across).forEach { row ->
                        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) {
                            row.forEach { (need, use) -> Used(need, use, model, words, texts, Modifier.weight(1f)) { openFor(need, (use.firstOrNull { it.id !in texts } ?: use.first()).id) } }
                            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                }
                item("shelf") {
                    Heading("책장", "책장 ${books.size}권", Glyph.RIGHT, library, after = true)
                    if (folders.isNotEmpty()) Folders(tree.shown(null, null), folder) { folder = it }
                }
                items((listOf<Note?>(null) + shown).chunked(columns), key = { it.first()?.id ?: "new" }) { row ->
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), Arrangement.spacedBy(16.dp)) {
                        row.forEach { note ->
                            if (note == null) New(Modifier.weight(1f), create)
                            else Book(note, model, words[note.id], note.id in texts, Modifier.weight(1f)) { open(note.id) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String, action: String? = null, glyph: Glyph? = null, onAction: () -> Unit = {}, after: Boolean = false) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, 17.sp, Modifier.weight(1f), weight = FontWeight.Bold)
        if (action != null) Row(Modifier.height(48.dp).tap(onClick = onAction).padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            if (!after) glyph?.let { Icon(it, 17.dp, p.home) }
            T(action, 14.sp, color = p.home, weight = FontWeight.Medium, lines = 1)
            if (after) glyph?.let { Icon(it, 15.dp, p.home) }
        }
    }
}

/** 마지막에 보던 쪽을 실제 그대로 작게 보인다. 맨 앞은 넓게 */
@Composable
private fun Recent(note: Note, model: NotesModel, words: String?, big: Boolean, wide: Boolean, textbook: Boolean, today: LocalDate, open: () -> Unit) {
    val p = LocalPalette.current
    val at = model.views.getString("${note.id}.page", null)
    val page by produceState<Int?>(null, note.id, at) { value = model.lastPage(note.id)?.plus(1) }
    val height = if (wide) 194.dp else 124.dp
    val width = if (big) (if (wide) 312.dp else 188.dp) else if (wide) 146.dp else 94.dp
    val shape = RoundedCornerShape(5.dp, 10.dp, 10.dp, 5.dp)
    Column(Modifier.width(width).tap(onClick = open)) {
        Row(Modifier.fillMaxWidth().height(height).shadow(2.dp, shape).background(p.sf).border(1.dp, p.ln, shape)) {
            Box(Modifier.width(if (wide) 7.dp else 6.dp).fillMaxHeight().background(if (note.cover == "none") note.line else kr.ocrnote.core.note.CoverShot.parse(note.cover)?.line?.let { androidx.compose.ui.graphics.Color(it) } ?: Cover.find(note.cover).spine))
            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.TopStart) {
                val room = maxWidth
                KeptPicture(model.faces, remember(note.id, note.updatedAt, at) { "${note.id}~${note.updatedAt}_${at.hashCode().toUInt()}~r${if (big) "b" else ""}" }, constraints.maxWidth) {
                    val seen by produceState<Sheet?>(null, note.id, note.updatedAt) { value = model.lastSheet(note.id) }
                    seen?.let { sheet -> Box(Modifier.wrapContentHeight(Alignment.Top, true)) { PaperSheet(sheet, model, room, preview = true) } }
                    seen != null
                }
            }
        }
        T(note.called(words), 14.sp, Modifier.padding(top = 7.dp), weight = FontWeight.Bold, lines = 1)
        T(if (big) (if (textbook) "이어 읽기" else "이어 쓰기") else if (textbook && page != null) "${page}쪽 보는 중" else dayName(dayOf(note.updatedAt), today),
            12.sp, Modifier.padding(top = 1.dp), if (big) p.note else p.mut, if (big) FontWeight.Bold else FontWeight.Normal, lines = 1)
    }
}

@Composable
private fun Used(need: Need, books: List<Note>, model: NotesModel, words: Map<String, String>, texts: Set<String>, modifier: Modifier, open: () -> Unit) {
    val p = LocalPalette.current
    Row(modifier.heightIn(min = 66.dp).drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.tap(onClick = open), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.width(56.dp).height(47.dp)) {
            books.take(2).forEachIndexed { i, b -> SmallFace(b, model, b.id in texts, Modifier.offset(x = (18 * i).dp).size(36.dp, 47.dp)) }
        }
        Column(Modifier.weight(1f)) {
            T(need.name, 16.sp, weight = FontWeight.Medium, lines = 1)
            val text = books.firstOrNull { it.id in texts }; val note = books.any { it.id !in texts }
            T("${need.time}, " + listOfNotNull(text?.displayTitle, if (note) (if (text != null) "노트" else "지난 노트") else null).joinToString("과 "), 12.sp, color = p.mut, lines = 1)
        }
    }
}

@Composable
internal fun Folders(folders: List<Folder>, value: String?, pick: (String?) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().ownSide().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        (listOf<Folder?>(null) + folders).forEach { f ->
            val on = f?.id == value
            Row(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.homeB else p.sf).tap { pick(f?.id) }.semantics { selected = on }.padding(horizontal = 13.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                val color = if (on) p.home else p.ink
                if (f != null) Icon(Glyph.FOLDER, 16.dp, if (on) p.home else p.mut)
                T(f?.name ?: "전체", 14.sp, color = color, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

@Composable
private fun New(modifier: Modifier, create: () -> Unit) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(4.dp, 10.dp, 10.dp, 4.dp)
    Column(modifier.tap(onClick = create), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(.77f).clip(shape).background(p.sf.copy(alpha = .5f)).border(1.5.dp, p.ln, shape), Alignment.Center) { Icon(Glyph.ADD, 24.dp, p.ink) }
        T("새 노트", 13.sp, Modifier.padding(top = 7.dp), weight = FontWeight.Medium, lines = 1)
    }
}

@Composable
private fun Book(note: Note, model: NotesModel, words: String?, textbook: Boolean, modifier: Modifier, open: () -> Unit) {
    val p = LocalPalette.current
    Column(modifier.tap(onClick = open).semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            BookFace(note, model, textbook, false, Modifier.fillMaxWidth())
            if (textbook) TextbookMark(Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
        T(if (note.showsPage(textbook, false) && !note.white(textbook)) note.called(words) else note.plainTitle.ifBlank { words ?: "제목 없음" }, 13.sp, Modifier.padding(top = 7.dp), weight = FontWeight.Medium, lines = 1, align = TextAlign.Center)
    }
}

/** 표지 오른쪽 아래의 "교재" */
@Composable
internal fun TextbookMark(modifier: Modifier = Modifier) = Box(modifier.clip(RoundedCornerShape(7.dp)).background(androidx.compose.ui.graphics.Color(0xF2FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp)) {
    T("문서", 12.sp, color = kr.itda.ui.Light.view, weight = FontWeight.Medium, lines = 1)
}
