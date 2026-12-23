package kr.ocrnote.ui.note

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import kr.itda.ui.LocalPalette
import kr.ocrnote.data.Document
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.theme.OcrNoteTheme

/** 일정에 이을 수 있는 자료. [pageId]가 없으면 공책 한 권이다 */
class Material(val noteId: String, val pageId: String?, val page: Int, val title: String, val textbook: Boolean)

/** 공책을 어디에 이었는지. 누르면 그 일정이나 날로 간다 */
class Tied(val text: String, val go: () -> Unit)

/** 편집 화면과 서재에서 일정 쪽으로 나가는 문. 앱이 채운다 */
class Outside(
    /** 지금 보는 자료를 일정이나 날에 잇는 창을 연다 */
    val tie: (List<Material>) -> Unit,
    /** 이 공책과 쪽이 이어진 곳. 없으면 null */
    val tied: (note: String, page: String?) -> Tied?,
    /** 지우기 전에 알려 줄, 이 공책을 쓰는 일정과 날 */
    val uses: (note: String) -> List<String>,
)
val LocalOutside = compositionLocalOf<Outside?> { null }

private fun Document.isTextbook() = sheets.any { it.page.pdfId != null }
/** 편집 화면에서 지금 이을 수 있는 것. 공책은 한 권과 이 쪽, 교재는 이 쪽이다 */
fun NotesModel.materials(): List<Material> = listOfNotNull(this, partner.takeIf { paired }).flatMap { m ->
    val doc = m.document ?: return@flatMap emptyList()
    val book = doc.isTextbook(); val i = m.current.coerceIn(doc.sheets.indices)
    val page = Material(doc.note.id, doc.sheets[i].page.id, i, doc.note.displayTitle, book)
    if (book) listOf(page) else listOfNotNull(Material(doc.note.id, null, 0, doc.note.displayTitle, false), page.takeIf { doc.sheets.size > 1 })
}
/** 서재에서 고른 자료. 교재는 마지막에 보던 쪽이다 */
suspend fun NotesModel.material(id: String, textbook: Boolean): Material? {
    val title = nameOf(id) ?: return null
    val page = if (textbook) lastSheet(id)?.page else null
    return Material(id, page?.id, page?.position ?: 0, title, textbook)
}
/** 연 뒤에 쓰기 시작한 공책 */
fun NotesModel.written(): Material? = listOfNotNull(partner.takeIf { paired }, this).firstNotNullOfOrNull { m ->
    m.document?.takeIf { !m.isSaved && !it.isTextbook() }?.let { Material(it.note.id, null, 0, it.note.displayTitle, false) }
}
/** 열어 둔 교재나 공책의 번호. 나란히 편 공책도 넣는다 */
fun NotesModel.openIds(): Set<String> = setOfNotNull(document?.note?.id, partner.document?.note?.id?.takeIf { paired })

private class Seen(val sheet: Sheet?)
/** 쪽을 작은 그림으로 보인다. 칸보다 길면 위쪽만 보이고, 그 쪽이 없어졌으면 [gone]을 보인다 */
@Composable
fun PagePicture(model: NotesModel, noteId: String, pageId: String?, version: Any?, modifier: Modifier, gone: @Composable () -> Unit) {
    val seen by produceState<Seen?>(null, noteId, pageId, version) { value = Seen(if (pageId == null) model.lastSheet(noteId) else model.sheetOf(noteId, pageId)) }
    OcrNoteTheme(LocalPalette.current.dark) {
        BoxWithConstraints(modifier.clipToBounds(), Alignment.TopStart) {
            val room = maxWidth * 1.45f // 글씨가 보이도록 왼쪽 위를 키워 보인다
            seen?.let { s -> if (s.sheet == null) gone() else Box(Modifier.wrapContentSize(Alignment.TopStart, true)) { PaperSheet(s.sheet, model, room, preview = true) } }
        }
    }
}

@Composable
fun CoverPicture(cover: String, modifier: Modifier) = Box(modifier) { BookCover(cover, null, Modifier.fillMaxSize()) }
