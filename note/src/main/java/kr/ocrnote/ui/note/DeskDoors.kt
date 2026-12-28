package kr.ocrnote.ui.note

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.data.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Document
import kr.ocrnote.data.table

/** 프로젝트의 책상 안에서 문서와 노트를 펼 때 머리줄에 넣는 것. [lead]는 파일 단추, [views]는 문서, 나란히, 노트다 */
class DeskDoors(val lead: @Composable () -> Unit, val views: @Composable () -> Unit, /** 문서 옆에 편 이음판. 노트를 폈으면 없다 */ val board: BesideBoard? = null,
    /** 나란히의 오른쪽을 이음판이나 노트로 바꾼다. 태블릿에만 있다 */ val turn: ((board: Boolean) -> Unit)? = null)
/** 문서와 나란히 편 이음판. 문서에서 끌어온 것을 받고, 놓인 카드의 자리를 알려 준다 */
class BesideBoard(val pane: @Composable (Modifier, close: () -> Unit, choose: () -> Unit) -> Unit, /** 끄는 동안의 자리. 끝나면 빈다 */ val hover: (Offset?) -> Unit, val drop: (Material, String, Offset) -> Unit,
    /** 이 쪽에서 온 카드의 번호와 문서의 자리 */ val cards: (note: String, page: String) -> List<Pair<String, String>>, val show: (String) -> Unit) {
    /** 이 칠한 글에서 온 카드 */
    internal fun of(note: String, m: Highlight): String? { val b = m.boxes.takeIf { it.isNotEmpty() }?.around() ?: return null
        return cards(note, m.pageId).firstOrNull { (_, area) -> decodeArea(area).takeIf { it.isNotEmpty() }?.around()?.let { a -> val w = minOf(a.x + a.w, b.x + b.w) - maxOf(a.x, b.x); val h = minOf(a.y + a.h, b.y + b.h) - maxOf(a.y, b.y); w > 0 && h > 0 && w * h > .6f * maxOf(a.w * a.h, b.w * b.h) } == true }?.first }
}
val LocalDesk = compositionLocalOf<DeskDoors?> { null }

/** 문서 옆에 노트를 함께 펴고 있는지 */
var Reader.both: Boolean
    get() = mode == ReadMode.BOTH
    set(on) { window = false; pick = null; mode = if (on) ReadMode.BOTH else ReadMode.BOOK }
/** 쪽의 글이나 표의 칸을 치고 있거나 노트에서 찾고 있다. 키보드가 올라오면 위의 줄을 접는다 */
val NotesModel.typing get() = editing != null || tables.typing != null || finder.open
/** 문서를 보며 글을 치는 중이라 위의 줄을 접어도 된다 */
val Reader.folds get() = finding || (both || window || beside) && root.typing
/** 열던 문서가 다 열렸는지와 그 이름 */
val Reader.settled get() = coming == null || coming == bookId
val Reader.title get() = book.document?.note?.displayTitle.orEmpty()
/** 문서 옆에 펼 노트를 정해 둔다 */
fun Reader.besideNote(note: String, doc: String?) = useNote(note, doc)

/** 책상에서 PDF를 불러온다 */
@Composable
fun deskImport(r: Reader, /** 문서 화면이 떠 있으면 진행 창은 그 화면이 보인다 */ shown: Boolean): () -> Unit { if (!shown) ImportDialog(r.book); return pdfImport(r) }

/** 이음판의 넣기에서 PDF를 불러온다. 문서를 펴지 않고 목록에만 넣는다. [begin]은 가져오기 시작할 때 부른다 */
@Composable
fun panelImport(r: Reader, begin: () -> Unit): () -> Unit { ImportDialog(r.book); return pdfImport(r, begin) }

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
