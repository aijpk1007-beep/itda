package kr.ocrnote.ui.note

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.hitCrop
import kr.ocrnote.core.note.wordBox
import kr.ocrnote.core.note.wordBoxes
import kr.ocrnote.pdf.savedRows
import kr.ocrnote.data.Page
import kr.ocrnote.data.pdfFile
import kr.ocrnote.ui.softCard

/** 제목 줄 아래의 찾기 칸. `3 / 12`와 앞뒤 화살표, 목록 */
@Composable
internal fun FindBar(r: Reader, hits: List<Hit>, seeking: Boolean, side: Boolean) {
    val p = LocalPalette.current; val focus = remember { FocusRequester() }; val keys = LocalFocusManager.current
    LaunchedEffect(Unit) { if (r.query.isEmpty()) runCatching { focus.requestFocus() } }
    /** 처음에는 지금 보는 쪽에서 가까운 본문으로 간다 */
    fun step(by: Int) {
        if (hits.isEmpty()) return
        keys.clearFocus()
        val i = if (r.hit in hits.indices) (r.hit + by).mod(hits.size) else hits.indexOfFirst { it.kind != HitKind.TITLE && it.index >= r.book.current }.let { if (it >= 0) it else 0 }
        r.show(hits[i], i)
    }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).padding(start = 12.dp, end = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Glyph.FIND, 18.dp, p.mut)
                BasicTextField(r.query, { r.query = it.take(60) }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "찾을 말" }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(p.view),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { step(1) })) { inner -> Box { if (r.query.isEmpty()) T("이 문서에서 찾기", 16.sp, color = p.mut); inner() } }
                if (r.query.isNotBlank()) T(if (hits.isEmpty()) (if (seeking) "찾는 중" else "없음") else if (r.hit in hits.indices) "${r.hit + 1} / ${hits.size}" else "${hits.size}곳", 14.sp, color = p.mut, weight = FontWeight.Medium, lines = 1)
            }
            BarTap(Glyph.UP, "앞 결과", enabled = hits.isNotEmpty()) { step(-1) }
            BarTap(Glyph.UP, "다음 결과", Modifier.rotate(180f), enabled = hits.isNotEmpty()) { step(1) }
            if (!side) BarTap(Glyph.DOTS, "찾은 곳 모두 보기", enabled = hits.isNotEmpty()) { keys.clearFocus(); r.sheet = ReadSheet.Contents }
            BarTap(Glyph.CLOSE, "찾기 닫기") { r.stopFinding() }
        }
        if (r.query.isNotBlank() && !seeking) FindNote(r, hits.isEmpty(), Modifier.padding(start = 4.dp, top = 6.dp, end = 8.dp))
    }
}

/** 못 찾았다고 없는 것은 아니라는 말과, 아직 읽는 중이라는 말 */
@Composable
internal fun FindNote(r: Reader, none: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current; val at = r.scan.progress
    val say = when {
        r.scan.want == ScanReader.Want.OFF || r.scan.want == ScanReader.Want.ASK -> "스캔한 쪽은 아직 글자를 읽지 않아서 찾지 못해요."
        r.scan.want != ScanReader.Want.ON -> null
        r.scan.failed -> "글자 인식을 준비하지 못했어요. 인터넷에 연결하고 문서를 다시 열어 주세요."
        at != null -> "글자를 읽는 중이에요. ${at.second}쪽 가운데 ${at.first}쪽을 읽었어요."
        none -> "스캔한 글자는 잘못 읽었을 수 있어요. 짧게 줄이거나 목차에서도 찾아보세요."
        else -> null
    }
    HandHint(r.root.hand, modifier, none, p.view)
    if (say != null) Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        T(say, 13.sp, Modifier.weight(1f), p.mut)
        if (r.scan.want == ScanReader.Want.OFF) T("읽기", 14.sp, Modifier.tap { r.scan.answer(true) }.padding(horizontal = 12.dp, vertical = 8.dp), p.view, FontWeight.Bold)
    }
}

/** 스캔한 문서를 열면 한 번만 묻는다 */
@Composable
internal fun AskScan(r: Reader, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.widthIn(max = 460.dp).softCard(18.dp).clip(RoundedCornerShape(18.dp)).background(p.sf).padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
        T("스캔한 문서예요. 글자를 찾을 수 있게 할까요?", 16.sp, weight = FontWeight.Bold)
        T("앱을 쓰는 동안 이 기기 안에서 한 쪽씩 읽어요. 원본은 그대로 둬요.", 14.sp, Modifier.padding(top = 4.dp), p.mut)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.End) {
            T("나중에", 15.sp, Modifier.tap { r.scan.answer(false) }.padding(horizontal = 14.dp, vertical = 13.dp), p.mut, FontWeight.Medium)
            T("할게요", 15.sp, Modifier.tap { r.scan.answer(true) }.padding(horizontal = 14.dp, vertical = 13.dp), p.view, FontWeight.Bold)
        }
    }
}

/** 찾은 말이 든 자리를 쪽에서 잘라 보인다 */
@Composable
internal fun HitPicture(model: NotesModel, page: Page, boxes: List<PaperBox>, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, LocalPalette.current.ln, RoundedCornerShape(8.dp))) {
    val context = LocalContext.current.applicationContext; val density = LocalDensity.current
    val w = page.width - page.rightMargin; val h = page.height - page.bottomMargin
    val at = boxes.firstOrNull() ?: return@BoxWithConstraints
    val crop = remember(at, maxWidth) { hitCrop(at, w, h, maxWidth / maxHeight) }
    val px = with(density) { maxWidth.roundToPx() }.coerceIn(1, 1400)
    val image by produceState<Bitmap?>(null, page.id, crop, px) {
        try { value = withContext(model.renderer.worker) { model.renderer.renderPart(pdfFile(context.filesDir, page.pdfId!!), page.pdfPage!!, crop.x / w, crop.y / h, crop.w / w, crop.h / h, px) } }
        catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }
    image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    Canvas(Modifier.fillMaxSize()) {
        val k = size.width / crop.w
        for (b in boxes) { val o = Offset((b.x - crop.x) * k - 2.dp.toPx(), (b.y - crop.y) * k - 1.dp.toPx()); val z = Size(b.w * k + 4.dp.toPx(), b.h * k + 2.dp.toPx()); drawRoundRect(Color(0x47FF9D2E), o, z, CornerRadius(3.dp.toPx())); drawRoundRect(Color(0xFFD9720A), o, z, CornerRadius(3.dp.toPx()), Stroke(1.5.dp.toPx())) }
    }
}

/** 찾은 곳이 문서의 글이면 그 자리의 그림 */
@Composable
fun HitCrop(model: NotesModel, hit: kr.ocrnote.data.SearchHit, word: String) { val at = hit.entry
    if (at.kind == kr.ocrnote.data.SearchKind.PDF) HitPicture(model, at.pageId, at.text, word, PaperBox(at.x, at.y, at.w, at.h))
    else if (at.kind == kr.ocrnote.data.SearchKind.HAND) HandPicture(model, at.pageId, PaperBox(at.x, at.y, at.w, at.h)) }

/** 찾기 목록에서 온 찾은 곳. 저장해 둔 글자 자리에서 그 말을 다시 찾아 네모를 맞추고, 없으면 글자 수로 어림한다 */
@Composable
internal fun HitPicture(model: NotesModel, pageId: String?, text: String, query: String, line: PaperBox, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val found by produceState<Pair<Page, List<PaperBox>>?>(null, pageId, line, query) { value = pageId?.let { withContext(Dispatchers.IO) { model.store.page(it)?.takeIf { p -> p.pdfId != null }?.let { p -> p to runCatching { wordBoxes(context.savedRows(p), line, query) }.getOrDefault(emptyList()).ifEmpty { listOf(wordBox(line, text, query)) } } } } }
    found?.let { (page, at) -> HitPicture(model, page, at, modifier) } ?: Spacer(modifier.height(68.dp))
}
