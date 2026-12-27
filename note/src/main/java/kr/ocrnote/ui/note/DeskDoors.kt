package kr.ocrnote.ui.note

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Document
import kr.ocrnote.data.table

/** 프로젝트의 책상 안에서 문서와 노트를 펼 때 머리줄에 넣는 것. [lead]는 파일 단추, [views]는 문서, 나란히, 노트다 */
class DeskDoors(val lead: @Composable () -> Unit, val views: @Composable () -> Unit)
val LocalDesk = compositionLocalOf<DeskDoors?> { null }

/** 문서 옆에 노트를 함께 펴고 있는지 */
var Reader.both: Boolean
    get() = mode == ReadMode.BOTH
    set(on) { window = false; pick = null; mode = if (on) ReadMode.BOTH else ReadMode.BOOK }
/** 열던 문서가 다 열렸는지와 그 이름 */
val Reader.settled get() = coming == null || coming == bookId
val Reader.title get() = book.document?.note?.displayTitle.orEmpty()
/** 문서 옆에 펼 노트를 정해 둔다 */
fun Reader.besideNote(note: String, doc: String?) = useNote(note, doc)

/** 책상에서 PDF를 불러온다 */
@Composable
fun deskImport(r: Reader, /** 문서 화면이 떠 있으면 진행 창은 그 화면이 보인다 */ shown: Boolean): () -> Unit { if (!shown) ImportDialog(r.book); return pdfImport(r) }

/** 노트 안의 표나 오려 붙인 조각 */
data class Piece(val pageId: String, val page: Int, val table: Boolean, val text: String)
suspend fun NotesModel.pieces(id: String): List<Piece> = withContext(Dispatchers.IO) {
    val pages = db.notes().pages(id).associate { it.id to it.position }; val layers = db.notes().bookLayers(id).associate { it.id to it.pageId }
    db.notes().bookElements(id).mapNotNull { e ->
        val page = layers[e.layerId] ?: return@mapNotNull null; val at = pages[page] ?: return@mapNotNull null
        if (e.type == BlockType.TABLE) Piece(page, at, true, e.table?.words()?.replace('\n', ' ')?.trim()?.take(24).orEmpty().ifBlank { "표" })
        else if (e.type == BlockType.IMAGE && e.link != null) Piece(page, at, false, e.link.label.ifBlank { "오린 조각" }) else null
    }.sortedWith(compareBy({ it.page }, { !it.table }))
}
/** 원본의 이름을 바꾼다 */
fun NotesModel.rename(id: String, title: String) { val live = listOf(this, reader.book, partner).firstOrNull { it.document?.note?.id == id }
    if (live != null) live.title(title) else perform("이름을 바꾸지 못했습니다.") { withContext(Dispatchers.IO) { db.notes().note(id)?.let { store.update(it.copy(title = title, updatedAt = System.currentTimeMillis())) } } } }

/** 노트나 문서에서 한 일 */
class Work(val note: String, val title: String, val page: String?, val doc: Boolean, val what: String)
/** 고치기 앞뒤를 견주어 무엇을 했는지 짧게 적는다. 바뀐 쪽만 본다 */
internal fun Document.work(next: Document): Work? {
    val was = sheets.associateBy { it.page.id }
    for (s in next.sheets) { val o = was[s.page.id]; if (o === s) continue
        val doc = s.page.pdfId != null; fun say(t: String) = Work(next.note.id, next.note.displayTitle, s.page.id, doc, t)
        if (o == null) return say("새 쪽 넣음")
        if (o.elements !== s.elements) { val new = s.elements.filter { e -> o.elements.none { it.id == e.id } }
            when { new.any { it.type == BlockType.TABLE } -> return say("표 넣음"); new.any { it.link != null } -> return say("조각 붙임"); new.any { it.type == BlockType.IMAGE } -> return say("사진 넣음") } }
        if (s.marks.size > o.marks.size) return say(if (s.marks.last().memo.isNotEmpty()) "스티커메모 붙임" else "칠함")
        if (s.strokes.size > o.strokes.size || s.elements.any { e -> e.type == BlockType.TEXT && e.text.isNotEmpty() && o.elements.firstOrNull { it.id == e.id }?.text != e.text }) return say("씀")
        if (s.elements != o.elements || s.strokes.size != o.strokes.size || s.marks != o.marks) return say("고침")
    }
    return null
}
