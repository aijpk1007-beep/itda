package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.data.Document
import kr.ocrnote.data.Paper
import kr.ocrnote.ui.ConfirmDelete
import kr.ocrnote.ui.popupGuard

/** 쪽 보기. 쪽을 누르면 그 쪽으로 가고, 아래 단추는 지금 쪽에 쓴다 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageBrowser(doc: Document, model: NotesModel, dismiss: () -> Unit) {
    val p = LocalPalette.current
    var index by remember { mutableStateOf(false) }
    var big by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var blank by remember { mutableStateOf(false) }
    var picks by remember { mutableStateOf<Set<String>?>(null) }
    val at = model.current.coerceIn(doc.sheets.indices)
    val page = doc.sheets[at].page
    val free = !model.busy && page.retryFrom == null
    fun jump(i: Int) { model.scrollTo = i; dismiss() }
    naming?.let { i -> NameDialog("내 목차", doc.sheets[i].page.bookmark.orEmpty(), { naming = null }) { if (it.isNotBlank()) model.bookmark(i, it); naming = null } }
    if (deleting) ConfirmDelete("${at + 1}쪽과 이 쪽의 필기를 지울까요?", { deleting = false }) { model.deletePage(page.id); deleting = false }
    if (blank) BlankDialog(model, at, { blank = false }) { jump(at + 1) }
    ModalBottomSheet(dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.bg) {
        Column(popupGuard(dismiss, sheet = true).heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * .9f).dp).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                T(if (index) "목차" else "쪽 ${doc.sheets.size}", 20.sp, Modifier.weight(1f).padding(start = 4.dp), weight = FontWeight.Bold)
                if (!index) TextTap(if (big) "작게 보기" else "크게 보기", Modifier.padding(horizontal = 8.dp)) { big = !big }
                TextTap(if (index) "쪽 그림" else "목차", Modifier.padding(horizontal = 8.dp)) { index = !index }
                TextTap(if (model.ink.pageSidebar) "옆에서 떼기" else "옆에 두기", Modifier.padding(horizontal = 8.dp)) { model.ink.showPageSidebar(!model.ink.pageSidebar); dismiss() }
            }
            if (index) {
                TextTap("지금 쪽에 이름 붙이기", icon = Glyph.ADD) { naming = at }
                if (doc.sheets.none { it.page.outline != null || it.page.bookmark != null }) T("이름을 붙인 쪽이 여기에 모여요.", 14.sp, Modifier.padding(4.dp), p.mut)
                LazyColumn(Modifier.weight(1f, false)) {
                    doc.sheets.forEachIndexed { i, sheet ->
                        sheet.page.outline?.lines()?.forEach { title -> item { Entry("$title · ${i + 1}쪽") { jump(i) } } }
                        sheet.page.bookmark?.let { title ->
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { Entry("$title · ${i + 1}쪽") { jump(i) } }
                                    TextTap("이름 변경", Modifier.padding(horizontal = 8.dp)) { naming = i }
                                    TextTap("빼기", Modifier.padding(horizontal = 8.dp)) { model.bookmark(i, null) }
                                }
                            }
                        }
                    }
                }
            } else {
                PageGrid(doc, model, at, if (big) 210.dp else 104.dp, Modifier.weight(1f, false), { i -> val on = picks; if (on == null) jump(i) else { val id = doc.sheets[i].page.id; picks = if (id in on) on - id else on + id } }, picks) { model.addPage(); dismiss() }
                EmptyBar(doc, model, picks) { picks = it }
                if (picks == null) T("${at + 1}쪽", 13.sp, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp), p.mut)
                if (picks == null) Row(Modifier.fillMaxWidth()) {
                    Tile(Glyph.LEFT, "앞으로", Modifier.weight(1f), !model.busy && at > 0) { model.movePage(at, at - 1) }
                    Tile(Glyph.RIGHT, "뒤로", Modifier.weight(1f), !model.busy && at < doc.sheets.lastIndex) { model.movePage(at, at + 1) }
                    Tile(Glyph.COPY, "복제", Modifier.weight(1f), free) { model.copyPage(at) }
                    Tile(Glyph.NEW_PAGE, "끼우기", Modifier.weight(1f), free) { blank = true }
                    Tile(Glyph.TRASH, "지우기", Modifier.weight(1f), !model.busy && doc.sheets.size > 1) { deleting = true }
                }
                // PDF 쪽과 세트 종이는 바탕을 바꾸지 않는다
                if (picks == null && page.pdfId == null && page.paper != Paper.SET) {
                    T("속지", 13.sp, Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp), p.mut)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                        Paper.entries.filter { it != Paper.SET }.sortedBy { listOf(Paper.LINED, Paper.BLANK, Paper.GRID, Paper.DOT, Paper.CORNELL, Paper.DAY).indexOf(it).let { i -> if (i < 0) 99 else i } }.forEach { paper ->
                            val on = paper == page.paper
                            Box(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else p.sf)
                                .selectable(on, free, Role.RadioButton) { model.paper(at, paper) }.padding(horizontal = 14.dp), Alignment.Center) {
                                T(paper.label, 14.sp, color = if (on) p.note else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
                            }
                        }
                    }
                } else Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun Entry(text: String, go: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap(onClick = go).padding(horizontal = 4.dp), Alignment.CenterStart) { T(text, 15.sp) }

/** 쪽 그림. 길게 눌러 끌면 순서가 바뀐다 */
@Composable
private fun PageGrid(doc: Document, model: NotesModel, at: Int, cell: androidx.compose.ui.unit.Dp, modifier: Modifier, jump: (Int) -> Unit, picks: Set<String>? = null, add: () -> Unit) {
    val p = LocalPalette.current
    val grid = rememberLazyGridState(at)
    var source by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    fun hit(point: Offset) = grid.layoutInfo.visibleItemsInfo.find { IntRect(it.offset, it.size).contains(point.round()) }?.index?.takeIf { it in doc.sheets.indices }
    val target = if (source == null) null else hit(finger)
    val edge = with(LocalDensity.current) { 40.dp.toPx() }
    LaunchedEffect(source) {
        while (source != null) {
            withFrameNanos { }
            val height = grid.layoutInfo.viewportSize.height
            if (finger.y < edge) grid.scrollBy(-edge / 5) else if (finger.y > height - edge) grid.scrollBy(edge / 5)
        }
    }
    val card = RoundedCornerShape(5.dp)
    LazyVerticalGrid(GridCells.Adaptive(cell), modifier.pointerInput(doc.sheets.size) {
        detectDragGesturesAfterLongPress(
            onDragStart = { finger = it; source = hit(it) }, onDragCancel = { source = null },
            onDragEnd = { source?.let { from -> hit(finger)?.let { to -> model.movePage(from, to) } }; source = null },
        ) { change, _ -> change.consume(); finger = change.position }
    }, grid, contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(doc.sheets.size, key = { doc.sheets[it].page.id }) { i ->
            val sheet = doc.sheets[i]
            val on = i == at; val held = i == source || i == target
            Column(Modifier.tap("${i + 1}쪽 열기") { jump(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(.77f).clip(card).background(p.sf).border(if (on || held) 2.5.dp else 1.dp, if (on || held) p.note else p.ln, card).clipToBounds(), Alignment.Center) {
                    // 넓은 쪽은 폭에, 긴 쪽은 높이에 맞춰 전체가 보인다
                    PaperSheet(sheet, model, minOf(maxWidth, maxHeight * (sheet.page.width / sheet.page.height)), preview = true)
                    if (on || held) Box(Modifier.matchParentSize().border(2.5.dp, p.note, card))
                    if (picks != null) PagePicked(sheet.page.id in picks, p.note)
                }
                T(if (i == source) "옮기는 중" else "${i + 1}", 12.sp, Modifier.padding(top = 4.dp).semantics { contentDescription = "${i + 1}쪽" }, if (on) p.note else p.mut, if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
        if (picks == null) item(key = "new") {
            Column(Modifier.fillMaxWidth().aspectRatio(.77f).drawBehind {
                drawRoundRect(p.mut, cornerRadius = CornerRadius(5.dp.toPx()), style = Outline(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
            }.tap(onClick = add), Arrangement.Center, Alignment.CenterHorizontally) { Icon(Glyph.ADD, 24.dp, p.mut); T("새 쪽", 13.sp, color = p.mut) }
        }
    }
}
