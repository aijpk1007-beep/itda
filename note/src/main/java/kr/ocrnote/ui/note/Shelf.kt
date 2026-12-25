package kr.ocrnote.ui.note

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.emojiOf
import kr.itda.core.withoutEmoji
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.boundsOf
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.inkBounds
import kr.ocrnote.data.frame
import kr.ocrnote.data.Folder
import kr.ocrnote.data.Note
import kr.ocrnote.data.Sheet

// Note의 책장과 Viewer의 첫 화면이 함께 쓰는 것

internal const val COVER = .77f

/** 책장을 보는 방식. 두 탭이 따로 기억한다 */
internal enum class ShelfView(val label: String) { COVER("표지"), BIG("크게"), LIST("목록") }

internal fun SharedPreferences.shelfView(key: String) = when (getString(key, null)) {
    // 0.1.13까지는 큰 표지(COVER), 작은 표지(SMALL), 첫 쪽(PAGE), 목록이었다
    "PAGE", "BIG" -> ShelfView.BIG
    "LIST" -> ShelfView.LIST
    else -> ShelfView.COVER
}

/** 휴대폰은 한 줄에 셋, 크게 보면 둘이다 */
internal fun ShelfView.cells(room: Dp): GridCells = when {
    this == ShelfView.LIST -> GridCells.Fixed(1)
    room < 600.dp -> GridCells.Fixed(if (this == ShelfView.BIG) 2 else 3)
    else -> GridCells.Adaptive(if (this == ShelfView.BIG) 190.dp else 124.dp)
}

/** 책장 위의 줄. 보기와 정렬은 왼쪽, 거르기는 오른쪽이다 */
@Composable
internal fun ShelfBar(view: ShelfView, order: String, up: Boolean, narrowed: Boolean, accent: Color, onView: () -> Unit, onOrder: () -> Unit, onFilter: () -> Unit, inset: Boolean = true, chips: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = if (inset) 12.dp else 0.dp).offset(x = if (inset) 0.dp else (-8).dp), verticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun word(t: String, label: String, bold: Boolean, mark: String = "", go: () -> Unit) = Row(Modifier.height(46.dp).tap(onClick = go).semantics(mergeDescendants = true) { contentDescription = label }.padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            T(t + mark, 15.sp, color = if (bold) p.ink else p.mut, weight = if (bold) FontWeight.Bold else FontWeight.Normal, lines = 1); Icon(Glyph.DOWN, 13.dp, if (bold) p.ink else p.mut)
        }
        word(view.label, "보기 방식, 지금은 ${view.label}", true, go = onView)
        word(order, "정렬, $order", false, if (up) " ↑" else "", onOrder)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState(), reverseScrolling = true).padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp, Alignment.End), Alignment.CenterVertically) { chips() }
        Box(Modifier.height(46.dp).offset(x = if (inset) 0.dp else 16.dp).tap(onClick = onFilter).padding(horizontal = 8.dp), Alignment.Center) { T("거르기", 15.sp, color = if (narrowed) accent else p.mut, weight = if (narrowed) FontWeight.Bold else FontWeight.Normal) }
    }
}

/** 폴더 색. 처음에는 만든 차례대로 돌아가고, 고르면 그 색이 된다 */
internal val folderColors = listOf(0xFF8FB0D6, 0xFF9CC9B8, 0xFFE0A9B2, 0xFFE6CF9A, 0xFFB9ADD9, 0xFFE2B48A, 0xFFBCD3A2, 0xFFB8BDC6).map { Color(it) }
internal val Folder.tint get() = folderColors.find { it.toArgb() == color } ?: folderColors[position.mod(6)]
internal val Folder.plainName get() = withoutEmoji(name).ifBlank { "이름 없음" }

private fun path(d: String) = PathParser().parsePathString(d).toPath()
private val folderBack: Path by lazy { path("M0 14a9 9 0 0 1 9-9h27q5 0 8 4l5 7h42a9 9 0 0 1 9 9v96a9 9 0 0 1-9 9H9a9 9 0 0 1-9-9z") }
private val folderFront: Path by lazy { path("M0 38a8 8 0 0 1 8-8h84a8 8 0 0 1 8 8v83a9 9 0 0 1-9 9H9a9 9 0 0 1-9-9z") }
private val folderEdge: Path by lazy { path("M1 38a7 7 0 0 1 7-7h84a7 7 0 0 1 7 7") }

/** 세워 둔 서류철. 노트와 너비도 높이도 같다. 책을 끌어 올리면([over]) 테두리가 생긴다 */
@Composable
internal fun FolderFace(name: String, tint: Color, modifier: Modifier, over: Boolean = false) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier.aspectRatio(COVER).drawBehind {
        scale(size.width / 100f, size.height / 130f, Offset.Zero) {
            // 바닥에 닿은 엷은 그림자
            for (i in 1..3) drawRoundRect(Color(0xFF4A3F2A).copy(alpha = .04f), Offset(-i * .3f, 26f + i), Size(100f + i * .6f, 104f + i * .5f), CornerRadius(10f))
            drawPath(folderBack, tint); drawPath(folderBack, Color.Black.copy(alpha = .12f))
            // 사이에 꽂힌 종이
            drawRoundRect(Color.White.copy(alpha = .85f), Offset(6f, 23f), Size(88f, 40f), CornerRadius(4f))
            drawPath(folderFront, tint); drawPath(folderEdge, Color.White.copy(alpha = .5f), style = Stroke(1.2f))
            if (over) { drawPath(folderBack, p.note, style = Stroke(2.6f)); drawPath(folderFront, p.noteB.copy(alpha = .55f)) }
        }
    }) {
        val e = emojiOf(name)
        val size = with(LocalDensity.current) { (maxWidth * .3f).toSp() }; val top = maxHeight * .23f
        if (e.isNotEmpty()) Box(Modifier.padding(top = top).fillMaxSize(), Alignment.Center) { T(e, size, lines = 1) }
    }
}

/** 폴더와 노트를 나누는 작은 제목. [open]이 있으면 눌러서 접고 편다 */
@Composable
internal fun ShelfHead(text: String, count: Int, open: Boolean? = null, toggle: () -> Unit = {}) {
    val p = LocalPalette.current
    // 칸 사이가 넓어서 제목은 제 아래 것에 가까이 붙인다
    Row(Modifier.layout { m, c -> val box = m.measure(c); layout(box.width, (box.height - 14.dp.roundToPx()).coerceAtLeast(0)) { box.place(0, 0) } }.height(40.dp).then(if (open == null) Modifier else Modifier.tap(onClick = toggle).semantics(mergeDescendants = true) { contentDescription = if (open) "$text 접기" else "$text $count, 펴기" }), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        T(text, 14.sp, color = p.mut, weight = FontWeight.Medium, lines = 1)
        if (open == false) T("$count", 14.sp, color = p.mut, lines = 1)
        if (open != null) Icon(if (open) Glyph.DOWN else Glyph.RIGHT, 13.dp, p.mut)
    }
}

/** 이름 두 줄과 흐린 한 줄. 표지 아래 가운데에 놓는다 */
@Composable
internal fun ShelfLabel(name: String, faint: Boolean, whole: String, sub: @Composable RowScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    BookName(name, Modifier.fillMaxWidth(), faint, whole)
    Row(Modifier.padding(top = 1.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { sub() }
}

/** 책장의 폴더 한 칸 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FolderTile(f: Folder, count: String, list: Boolean, modifier: Modifier = Modifier, over: Boolean = false, open: () -> Unit, menu: () -> Unit) {
    val p = LocalPalette.current
    val press = modifier.combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onLongClickLabel = "폴더 메뉴", onLongClick = menu, onClick = open).semantics { contentDescription = "폴더 ${f.plainName}, $count" }
    if (list) Row(press.fillMaxWidth().heightIn(min = 64.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.width(42.dp), Alignment.Center) { FolderFace(f.name, f.tint, Modifier.width(38.dp), over) }; T(f.plainName, 16.sp, Modifier.weight(1f), weight = FontWeight.SemiBold, lines = 1); T(count, 13.sp, color = p.mut)
    } else Column(press) {
        FolderFace(f.name, f.tint, Modifier.fillMaxWidth(), over)
        ShelfLabel(f.plainName, false, f.plainName) { T(count, 12.sp, color = p.mut, lines = 1) }
    }
}

/** 표지가 첫 쪽이면 이모지를 이름 앞에 적는다 */
internal fun Note.showsPage(book: Boolean, big: Boolean) = Cover.paged(cover, book) || big && !cover.startsWith("photo:")

/** 노트의 표지 없음. 흰 종이에 줄 하나를 긋고 쓴 것을 보인다. 이모지는 아래에 작게 놓인다 */
internal fun Note.white(book: Boolean) = cover == "none" && !book

/** 책 한 권의 앞모습: 고른 표지, 문서는 첫 쪽, 크게 볼 때는 쓴 자리 */
@Composable
internal fun BookFace(note: Note, model: NotesModel, book: Boolean, big: Boolean, modifier: Modifier = Modifier) {
    if (!note.showsPage(book, big)) return BookCover(note.cover, null, modifier, note.emoji, note.line)
    val shape = RoundedCornerShape(4.dp, 10.dp, 10.dp, 4.dp)
    val first by produceState<Sheet?>(null, note.id, note.updatedAt) { value = model.firstSheet(note.id) }
    BoxWithConstraints(modifier.aspectRatio(COVER).shadow(2.dp, shape).clip(shape).background(kr.ocrnote.ui.PaperColors.sheet).clipToBounds(), Alignment.TopStart) {
        val white = note.white(book); val blank = white && first?.let { it.page.pdfId == null && it.written() == null } == true
        // 아직 쓴 것이 없으면 흰 종이에 이름만 작게 적는다
        if (blank && note.plainTitle.isNotBlank()) { val size = with(LocalDensity.current) { (maxWidth * .1f).toSp() }; T(note.plainTitle, size, Modifier.padding(start = maxWidth * .14f, top = maxHeight * .1f, end = maxWidth * .08f), kr.ocrnote.ui.PaperColors.ink, lines = 3) }
        else if (!blank) first?.let { sheet ->
            val zoom = remember(sheet) { if (sheet.page.pdfId != null) null else sheet.written() }
            // 흰 표지에서는 쓴 것이 왼쪽 줄에 가리지 않게 비켜 놓는다
            val left = if (white) maxWidth * .055f else 0.dp; val room = maxWidth - left
            val width = room * (zoom?.let { (sheet.page.width / it.w).coerceIn(1f, 2.4f) } ?: 1f)
            val k = width / sheet.page.width
            val x = zoom?.let { minOf(k * it.x, width - room) } ?: 0.dp; val y = zoom?.let { minOf(k * it.y, (k * sheet.page.height - maxHeight).coerceAtLeast(0.dp)) } ?: 0.dp
            Box(Modifier.wrapContentSize(Alignment.TopStart, true).offset(left - x, -y)) { PaperSheet(sheet, model, width, preview = true) }
        }
        if (white) { CoverLine(note.line); CoverEmoji(note.emoji) } else Box(Modifier.fillMaxHeight().fillMaxWidth(.05f).background(Color.Black.copy(alpha = .05f)))
    }
}

/** 글과 필기가 있는 자리에 여백을 조금 둔 것. 빈 쪽이면 없다 */
internal fun Sheet.written(): PaperBox? {
    val boxes = elements.map { it.frame } + strokes.filter { it.points.samples.isNotEmpty() }.map { inkBounds(it.points.samples, it.width / 2) }
    if (boxes.isEmpty()) return null
    val b = boundsOf(boxes); val pad = page.width * .04f; val x = (b.x - pad).coerceAtLeast(0f); val y = (b.y - pad).coerceAtLeast(0f)
    return PaperBox(x, y, minOf(b.w + 2 * pad, page.width - x).coerceAtLeast(1f), b.h + 2 * pad)
}

/** 목록의 작은 표지 */
@Composable
internal fun SmallFace(note: Note, model: NotesModel, book: Boolean, modifier: Modifier) =
    if (note.showsPage(book, false)) BookFace(note, model, book, false, modifier) else BookCover(note.cover, null, modifier, line = note.line)

/** 책장 밖에서 쓰는 작은 표지 */
@Composable
fun NoteFace(model: NotesModel, note: Note, book: Boolean, modifier: Modifier) = SmallFace(note, model, book, modifier)

@Composable
internal fun ShelfDot(color: Color, on: Boolean, label: String, go: () -> Unit) = Box(Modifier.size(52.dp).tap(onClick = go).semantics { contentDescription = label; selected = on }, Alignment.Center) {
    if (on) Box(Modifier.size(40.dp).border(2.dp, LocalPalette.current.ink, CircleShape)); Box(Modifier.size(30.dp).clip(CircleShape).background(color))
}
