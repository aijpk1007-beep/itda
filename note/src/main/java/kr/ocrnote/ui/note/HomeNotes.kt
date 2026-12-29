package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.ownSide
import kr.itda.ui.tap
import kr.ocrnote.data.Folder
import kr.ocrnote.data.FolderTree
import kr.ocrnote.data.Note
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.shelf
import kr.ocrnote.ui.theme.OcrNoteTheme

fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
internal fun dayName(day: LocalDate, today: LocalDate) = when (day) {
    today -> "오늘"
    today.minusDays(1) -> "어제"
    else -> (if (day.year == today.year) "" else "${day.year}년 ") + "${day.monthValue}월 ${day.dayOfMonth}일"
}

/** 마지막에 연 때. 연 적이 없으면 0이다 */
fun NotesModel.openedAt(id: String): Long = views.getLong("$id.opened", 0)

/** 보던 쪽의 번호. 1부터 센다 */
@Composable
fun lastPageOf(model: NotesModel, note: Note): Int? {
    val at = model.views.getString("${note.id}.page", null)
    val n by produceState<Int?>(null, note.id, at) { value = model.lastPage(note.id)?.plus(1) }
    return n
}

/** 마지막에 보던 쪽을 작게. 새로 연 빈 쪽이면 그 앞의 쓴 쪽을, 쓴 자리가 아래에 있으면 그 자리를 보인다 */
@Composable
fun LastFace(note: Note, model: NotesModel, modifier: Modifier = Modifier) {
    val at = model.views.getString("${note.id}.page", null)
    OcrNoteTheme(LocalPalette.current.dark) { BoxWithConstraints(modifier.background(kr.ocrnote.ui.PaperColors.sheet).clipToBounds(), Alignment.TopStart) {
        val room = maxWidth; val high = maxHeight
        KeptPicture(model.faces, remember(note.id, note.updatedAt, at, room, high) { "${note.id}~${note.updatedAt}_${at.hashCode().toUInt()}_${room.value.toInt()}x${high.value.toInt()}~h" }, constraints.maxWidth) {
            val seen by produceState<Sheet?>(null, note.id, note.updatedAt, at) { value = model.lastWritten(note.id) }
            seen?.let { sheet ->
                val spot = remember(sheet) { if (sheet.page.pdfId != null) null else sheet.written() }
                val width = room * (spot?.let { (sheet.page.width / it.w).coerceIn(1f, 1.7f) } ?: 1f); val k = width / sheet.page.width
                val x = spot?.let { minOf(k * it.x, width - room) } ?: 0.dp; val y = spot?.let { minOf(k * it.y, (k * sheet.page.height - high).coerceAtLeast(0.dp)) } ?: 0.dp
                Box(Modifier.wrapContentSize(Alignment.TopStart, true).offset(-x, -y)) { PaperSheet(sheet, model, width, preview = true) }
            }
            seen != null
        }
    } }
}

/** Home의 즐겨찾기: 폴더가 먼저, 다음이 노트와 문서. 폴더를 누르면 안에 든 것이 바로 아래에 펼쳐진다 */
@Composable
fun HomeStars(model: NotesModel, texts: Set<String>, big: Boolean, side: Dp, head: @Composable () -> Unit, open: (String) -> Unit, openFolder: (viewer: Boolean, id: String) -> Unit) {
    val all by model.books.seen(null); val words by model.firstWords.seen(emptyMap())
    val mine by model.folders.seen(emptyList()); val read by model.readFolders.seen(emptyList())
    val books = remember(all) { all?.filterNot { it.trashed || it.formId != null } } ?: return
    val folders = remember(mine, read) { (mine + read).filter { it.favorite }.sortedWith(compareBy<Folder> { it.viewer }.then(byName)) }
    val stars = remember(books) { books.filter { it.favorite } }
    if (folders.isEmpty() && stars.isEmpty()) return
    var at by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = (mine + read).firstOrNull { it.id == at }
    val p = LocalPalette.current; val width = if (big) 96.dp else 78.dp; val tall = width * 1.3f
    @Composable fun folder(f: Folder) = Column(Modifier.width(width).tap(if (at == f.id) "접기" else "펼치기") { at = if (at == f.id) null else f.id }.semantics(mergeDescendants = true) { contentDescription = "폴더 ${f.plainName}"; stateDescription = if (at == f.id) "펼침" else "접힘" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(width).heightIn(min = tall).clip(RoundedCornerShape(16.dp)).background(if (at == f.id) p.homeB else androidx.compose.ui.graphics.Color.Transparent), Alignment.Center) { SmallFolder(f.name, f.tint, width * .78f) }
        T(f.plainName, 13.sp, Modifier.padding(top = 7.dp), if (at == f.id) p.home else p.ink, FontWeight.Medium, 1, TextAlign.Center)
    }
    @Composable fun book(n: Note) = Column(Modifier.width(width).tap(if (n.id in texts) "문서 열기" else "노트 열기") { open(n.id) }.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        SmallFace(n, model, n.id in texts, Modifier.fillMaxWidth()); T(n.called(words[n.id]), 13.sp, Modifier.padding(top = 7.dp), weight = FontWeight.Medium, lines = 1, align = TextAlign.Center)
    }
    OcrNoteTheme(p.dark) { Column(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = side)) { head() }
        val gap = Arrangement.spacedBy(if (big) 18.dp else 14.dp)
        Row(Modifier.fillMaxWidth().ownSide().padding(horizontal = side, vertical = 2.dp), gap) { folders.forEach { key(it.id) { folder(it) } }; stars.forEach { key(it.id) { book(it) } } }
        shown?.let { f ->
            val tree = remember(mine, read) { FolderTree(if (f.viewer) read else mine) }; val within = tree.of(f.id); val inside = books.filter { (it.id in texts) == f.viewer && it.shelf(f.viewer) == f.id }
            Column(Modifier.padding(horizontal = side).padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.homeB).padding(top = 4.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { T(f.plainName, 15.sp, Modifier.weight(1f, false), weight = FontWeight.Bold, lines = 1); T("${within.size + inside.size}", 13.sp, color = p.mut) }
                    Box(Modifier.heightIn(min = 48.dp).tap { openFolder(f.viewer, f.id) }.padding(horizontal = 10.dp), Alignment.Center) { T("폴더 열기", 14.sp, color = p.home, weight = FontWeight.Bold, lines = 1) }
                }
                if (within.isEmpty() && inside.isEmpty()) T("아직 비어 있어요", 14.sp, Modifier.padding(start = 16.dp, bottom = 4.dp), p.mut)
                else key(f.id) { Row(Modifier.fillMaxWidth().ownSide().padding(horizontal = 16.dp), gap) { within.forEach { key(it.id) { folder(it) } }; inside.forEach { key(it.id) { book(it) } } } }
            }
        }
    } }
}
