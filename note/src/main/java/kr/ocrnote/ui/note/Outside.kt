package kr.ocrnote.ui.note

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import kr.ocrnote.core.note.decodeLoop
import kr.ocrnote.core.note.InkPoint
import kr.itda.ui.LocalPalette
import android.app.Application
import android.graphics.Bitmap
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.withContext
import kr.ocrnote.pdf.PdfOptions
import kr.ocrnote.pdf.writeNotePdf
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.data.Document
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.theme.OcrNoteTheme

/** 일정에 이을 수 있는 자료. [pageId]가 없으면 공책 한 권이다 */
data class Material(val noteId: String, val pageId: String?, val page: Int, val title: String, val textbook: Boolean, val area: String? = null)

/** 공책을 어디에 이었는지. 누르면 그 일정이나 날로 가고, 여러 곳이면 고르게 한다 */
class Tied(val text: String, val count: Int = 1, val go: () -> Unit)

/** 편집 화면과 서재에서 일정 쪽으로 나가는 문. 앱이 채운다 */
class Outside(
    /** 지금 보는 자료를 일정이나 날에 잇는 창을 연다 */
    val tie: (options: List<Material>, /** 쪽에서 한 부분을 고르러 간다 */ cut: (() -> Unit)?) -> Unit,
    /** 이 공책과 쪽이 이어진 곳. 없으면 null */
    val tied: (note: String, page: String?) -> Tied?,
    /** 지우기 전에 알려 줄, 이 공책을 쓰는 일정과 날 */
    val uses: (note: String) -> List<String>,
    /** 목록을 일정의 flow로 보낸다 */
    val flow: (String, Material) -> Unit = { _, _ -> },
    /** 공책에 적을 날. 일정에서 열었으면 그 일정 날이다 */
    val day: (note: String, written: LocalDate) -> LocalDate = { _, d -> d },
    /** 달력으로 공책 찾기를 연다 */
    val calendar: (LocalDate) -> Unit = {},
    /** 아직 일정에 없는 시간 줄 수 */
    val lines: (PageText) -> Int = { 0 },
    val addLines: (PageText) -> Unit = {},
    /** 태블릿 오른쪽 옆줄 */
    val side: @Composable (PageText) -> Unit = {},
    /** 옆줄에 보일 날에 일정이 있는지와 다음 일정 시각 */
    val hint: (PageText) -> SideHint = { SideHint(false) },
    /** 교재를 Viewer에서 연다. 자리([area])가 있으면 그곳을 비춘다 */
    val read: ((note: String, page: String?, area: String?) -> Unit)? = null,
    /** 공책을 Note에서 연다 */
    val write: (note: String, page: String?) -> Unit = { _, _ -> },
    /** 화면 아래에 잠깐 알린다 */
    val say: (text: String, go: Pair<String, () -> Unit>?, undo: (() -> Unit)?) -> Unit = { _, _, _ -> },
    /** 이 쪽에서 자리를 정해 이은 것들 */
    val parts: (note: String, page: String) -> List<TiedPart> = { _, _ -> emptyList() },
    val forms: Forms? = null,
    /** 이 문서나 노트의 이음이 몇인지와 그 목록 */
    val knots: (note: String) -> Int = { 0 },
    val list: (note: String, textbook: Boolean) -> Unit = { _, _ -> },
    /** 일정에서 연 노트를 아직 그 일정에 잇지 않았으면 그 일정 이름과 잇는 창 */
    val quick: (List<Material>) -> Pair<String, () -> Unit>? = { null },
    /** 스티커메모를 노트([to])로 옮긴 뒤 원래 자리([from])에 고리를 남긴다. 되돌리는 일을 돌려준다 */
    val settle: ((from: Material, to: Material) -> () -> Unit)? = null,
    /** 오늘 일정과 오늘 날짜에 이어 둔 문서 */
    val today: () -> List<TodayBook> = { emptyList() },
    /** Viewer에서 온 곳으로 돌아간다. 일정에서 열었으면 일정이고, 아니면 첫 화면이다 */
    val leave: () -> Unit = {},
    /** 일정과 노트와 문서를 한 번에 찾는 창 */
    val find: (() -> Unit)? = null,
    /** 책상에서만: 고른 부분이나 글을 이 프로젝트의 판에 놓는다 */
    val board: () -> ((Material, text: String) -> Unit)? = { null },
)
class TodayBook(val noteId: String, val pageId: String?, val title: String, val text: String, val go: () -> Unit)
/** 쪽의 한 부분이 이어진 곳 */
class TiedPart(val area: String, val text: String, /** 이 자료를 쓰는 곳의 수 */ val count: Int = 1, val go: () -> Unit)
/** 일정용 사본에 쓰는 일정 쪽 문 */
class Forms(
    /** 이 양식을 지금 쓴다면 어느 일정인지. 함께 연 일정, 이어 둔 일정 가운데 가장 가까운 것 */
    val next: (form: String, copies: List<String>) -> UseFor?,
    /** 이 사본이 이어진 일정 */
    val of: (copy: String) -> UseFor?,
    val choices: () -> List<UseFor>,
    /** 사본을 일정에 잇는다. 양식의 이음이 있던 자리를 대신한다. 되돌리는 일을 돌려준다 */
    val tie: (UseFor, form: String, copy: Material) -> () -> Unit,
    /** 사본을 지울 때 이음을 양식으로 되돌린다 */
    val untie: (copy: String, form: Material) -> () -> Unit,
)
/** 지금 쪽에 적힌 글 */
data class PageText(val material: Material, val pageId: String, val text: String, val written: LocalDate)
val LocalOutside = compositionLocalOf<Outside?> { null }

private fun Document.isTextbook() = sheets.any { it.page.pdfId != null }
/** 편집 화면에서 지금 이을 수 있는 것. 공책은 한 권과 이 쪽, 교재는 이 쪽이다 */
fun NotesModel.materials(): List<Material> = listOfNotNull(this, partner.takeIf { paired }).flatMap { m ->
    val doc = m.document ?: return@flatMap emptyList()
    val book = doc.isTextbook(); val i = m.current.coerceIn(doc.sheets.indices)
    val page = Material(doc.note.id, doc.sheets[i].page.id, i, doc.note.displayTitle, book)
    if (book) listOf(page) else listOfNotNull(Material(doc.note.id, null, 0, doc.note.displayTitle, false), page.takeIf { doc.sheets.size > 1 })
}
/** 올가미를 들고 이을 부분을 고르러 간다 */
internal fun NotesModel.cutting(): () -> Unit = { ink.erasing = false; ink.lasso = true }
/** 서재에서 고른 자료. 교재는 마지막에 보던 쪽이다 */
suspend fun NotesModel.material(id: String, textbook: Boolean): Material? {
    val title = nameOf(id) ?: return null
    val page = if (textbook) lastSheet(id)?.page else null
    return Material(id, page?.id, page?.position ?: 0, title, textbook)
}
/** 한 권의 모든 쪽 */
suspend fun NotesModel.pages(id: String, textbook: Boolean): List<Material> { val title = nameOf(id) ?: return emptyList(); return pagesIn(id).map { Material(id, it.id, it.position, title, textbook) } }
/** 최근에 보거나 고친 책의 마지막에 보던 쪽 */
suspend fun NotesModel.recentPages(ids: List<Pair<String, Long>>, texts: Set<String>, most: Int): List<Material> =
    ids.sortedByDescending { (id, at) -> maxOf(at, views.getLong("$id.opened", 0)) }.take(most).mapNotNull { (id, _) -> material(id, true)?.copy(textbook = id in texts) }
/** 마지막에 연 문서 하나와 노트 하나의 보던 쪽. 연 적이 없는 것은 넣지 않는다. [ids]는 지금 책장에 있는 것이다 */
suspend fun NotesModel.lastStudy(ids: List<String>, texts: Set<String>): List<Material> =
    ids.map { it to views.getLong("$it.opened", 0) }.filter { it.second > 0 }.sortedByDescending { it.second }.distinctBy { it.first in texts }.mapNotNull { (id, _) -> material(id, true)?.copy(textbook = id in texts) }
/** 다른 기기에서 연 것이 들어오면 바뀌는 수 */
@Composable
fun NotesModel.recentTurn(): Int {
    var n by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(this) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k?.endsWith(".opened") == true) n++ }
        views.registerOnSharedPreferenceChangeListener(l); onDispose { views.unregisterOnSharedPreferenceChangeListener(l) }
    }
    return n
}
/** 이름과 쓴 글, 문서와 스캔에서 읽어 둔 글자로 쪽을 찾는다. 뷰어와 책장의 찾기와 같은 곳을 본다 */
suspend fun NotesModel.findPages(word: String, texts: Set<String>, most: Int = 30): List<Material> =
    runCatching { search(word) }.getOrDefault(emptyList()).filter { it.entry.pageId != null && it.pageNumber != null }.distinctBy { it.entry.pageId }.take(most)
        .map { Material(it.entry.noteId, it.entry.pageId, it.pageNumber!! - 1, nameOf(it.entry.noteId) ?: it.title, it.entry.noteId in texts) }
/** 쪽의 가로와 세로. 고른 부분을 적을 때 쓴다 */
suspend fun NotesModel.paperSize(noteId: String, pageId: String): Pair<Float, Float>? = sheetOf(noteId, pageId)?.page?.let { it.width to it.height }
/** 연 뒤에 쓰기 시작한 공책 */
fun NotesModel.written(): Material? = listOfNotNull(partner.takeIf { paired }, this).firstNotNullOfOrNull { m ->
    m.document?.takeIf { !m.isSaved && !it.isTextbook() }?.let { Material(it.note.id, null, 0, it.note.displayTitle, false) }
}
/** 열어 둔 교재나 공책의 번호. 나란히 편 공책도 넣는다 */
fun NotesModel.openIds(): Set<String> = setOfNotNull(document?.note?.id, partner.document?.note?.id?.takeIf { paired })

/** 이은 부분의 가로세로 비율. 카드를 이 모양에 맞춘다 */
fun areaRatio(area: String?): Float? = area?.let(::decodeArea)?.takeIf { it.isNotEmpty() }?.around()?.let { val pad = it.w * .08f; ((it.w + pad) / (it.h + pad)).coerceIn(.55f, 3.2f) }

/** 쪽의 한 부분을 그림으로 저장한다. 내보내기와 똑같이 그려서 필기와 표시도 함께 남는다. 그 쪽이 없으면 하지 않는다 */
suspend fun NotesModel.savePart(noteId: String, pageId: String, area: String, to: File) {
    val sheet = sheetOf(noteId, pageId) ?: return
    val box = decodeArea(area).takeIf { it.isNotEmpty() }?.around() ?: return
    val app = getApplication<Application>()
    withContext(renderer.worker) {
        runCatching {
            to.parentFile!!.mkdirs()
            val pdf = File.createTempFile("part", ".pdf", app.cacheDir); val temp = File.createTempFile("part", null, to.parentFile)
            try {
                pdf.outputStream().use { writeNotePdf(app, listOf(sheet), PdfOptions(), store::image, it) }
                // 고른 부분만 또렷하게 그린다. 쪽 전체를 크게 그린 뒤 자르면 작은 부분이 거칠다
                val pw = sheet.page.width; val ph = sheet.page.height; val pad = 4f
                val l = (box.x - pad).coerceIn(0f, pw - 2); val t = (box.y - pad).coerceIn(0f, ph - 2)
                val w = (box.w + 2 * pad).coerceIn(1f, pw - l); val h = (box.h + 2 * pad).coerceIn(1f, ph - t)
                val part = renderer.open(pdf).use { it.part(0, l / pw, t / ph, w / pw, h / ph, (w * 4).toInt().coerceIn(600, 1800).let { px -> if (px * h / w > 2600) (2600 * w / h).toInt().coerceAtLeast(1) else px }) }.onlyInside(decodeLoop(area).map { InkPoint((it.x - l) / w, (it.y - t) / h) }, -1)
                @Suppress("DEPRECATION") temp.outputStream().use { check(part.compress(Bitmap.CompressFormat.WEBP, 90, it)) }
                check(temp.renameTo(to))
            } finally { pdf.delete(); temp.delete() }
        }
    }
}

private class Seen(val sheet: Sheet?)
/** 쪽을 작은 그림으로 보인다. 칸보다 길면 위쪽만 보이고, 그 쪽이 없어졌으면 [gone]을 보인다 */
@Composable
fun PagePicture(model: NotesModel, noteId: String, pageId: String?, version: Any?, modifier: Modifier, area: String? = null, /** 왼쪽 위를 키우지 않고 쪽 전체가 칸에 들어오게 한다 */ whole: Boolean = false, gone: @Composable () -> Unit) {
    val seen by produceState<Seen?>(null, noteId, pageId, version) { value = Seen(if (pageId == null) model.lastSheet(noteId) else model.sheetOf(noteId, pageId)) }
    OcrNoteTheme(LocalPalette.current.dark) {
        BoxWithConstraints(modifier.clipToBounds(), Alignment.TopStart) {
            val part = remember(area) { area?.let(::decodeArea)?.takeIf { it.isNotEmpty() }?.around() }
            val shape = maxHeight / maxWidth; val room = maxWidth * 1.45f // 글씨가 보이도록 왼쪽 위를 키워 보인다
            val sheet = seen?.sheet
            // 한 부분만 이었으면 그 부분이 칸에 다 들어오게 키운다
            if (sheet != null && part != null) {
                val pad = part.w * .04f; val scale = minOf(maxWidth / (part.w + 2 * pad), maxHeight / (part.h + 2 * pad)); val w = scale * sheet.page.width
// 고르지 않은 둘레는 보이지 않게 비운다
                val x = (maxWidth - scale * (part.w + 2 * pad)) / 2; val y = (maxHeight - scale * (part.h + 2 * pad)) / 2
                val loop = remember(area) { area?.let(::decodeLoop).orEmpty() }
                Box(Modifier.fillMaxSize().drawWithContent { drawRect(Color.White); clipRect(x.toPx(), y.toPx(), size.width - x.toPx(), size.height - y.toPx()) {
                    if (loop.isEmpty()) this@drawWithContent.drawContent() else clipPath(loopPath(loop, scale.toPx(), (x + scale * pad - scale * part.x).toPx(), (y + scale * pad - scale * part.y).toPx())) { this@drawWithContent.drawContent() } } }) {
                    Box(Modifier.wrapContentSize(Alignment.TopStart, true).offset(x + scale * pad - scale * part.x, y + scale * pad - scale * part.y)) { CompositionLocalProvider(LocalSharp provides PaperBox(part.x - pad, part.y - pad, part.w + 2 * pad, part.h + 2 * pad)) { PaperSheet(sheet, model, w, preview = true) } }
                }
            } else if (sheet != null && whole) {
                val w = minOf(maxWidth, maxHeight * (sheet.page.width / sheet.page.height))
                Box(Modifier.fillMaxSize(), Alignment.Center) { PaperSheet(sheet, model, w, preview = true) }
            } else seen?.let { s -> if (s.sheet == null) gone() else Box(Modifier.wrapContentSize(Alignment.TopStart, true)) { CompositionLocalProvider(LocalSharp provides PaperBox(0f, 0f, s.sheet.page.width / 1.45f, s.sheet.page.width / 1.45f * shape)) { PaperSheet(s.sheet, model, room, preview = true) } } }
        }
    }
}

