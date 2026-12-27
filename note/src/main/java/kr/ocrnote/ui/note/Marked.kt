package kr.ocrnote.ui.note

import android.content.Context
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.ReadText
import kr.ocrnote.core.note.Spot
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.pdf.pageRows

/** 칠한 글이나 고른 문장 하나. [color]는 흰 종이 위에서 보이는 색이다 */
class Marked(val at: Material, val quote: String, val color: Int)

/** 여러 문서에 칠해 둔 글. 문서 차례, 쪽 차례다 */
suspend fun NotesModel.marks(books: List<String>, most: Int = 300): List<Marked> = books.flatMap { b ->
    val title = nameOf(b) ?: return@flatMap emptyList(); val pages = pagesIn(b).associateBy { it.id }
    highlightsIn(b).filter { it.style != MarkStyle.BOX && it.quote.isNotBlank() }.mapNotNull { m -> pages[m.pageId]?.let { p -> p.position to Marked(Material(b, p.id, p.position, title, true, m.boxes.encodeArea()), m.quote.trim(), kr.ocrnote.data.Tint.fill(m.tint)) } }
        .sortedWith(compareBy({ it.first }, { x -> x.second.at.area!!.split(',').getOrNull(1)?.toFloatOrNull() ?: 0f })).map { it.second }
}.take(most)

/** 고른 부분이 글이면 그 글을 준다. 그림이나 글씨면 없다 */
suspend fun NotesModel.quoteAt(context: Context, m: Material): String? {
    val page = m.pageId ?: return null; val area = m.area ?: return null; if (!m.textbook) return null
    highlightsIn(m.noteId).firstOrNull { it.pageId == page && it.area == area && it.quote.isNotBlank() }?.let { return it.quote.trim() }
    val t = textOf(context, m.noteId, page); val (a, b) = t.ends(kr.ocrnote.core.note.decodeArea(area)) ?: return null
    return t.letters(a, b).text.trim().ifEmpty { null }
}
private suspend fun NotesModel.textOf(context: Context, note: String, page: String): ReadText {
    val p = sheetOf(note, page)?.page ?: return ReadText(emptyList()); if (p.pdfId == null) return ReadText(emptyList())
    val rows = withContext(renderer.textWorker) { try { context.pageRows(p) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() } }
    return withContext(Dispatchers.Default) { ReadText(rows).byColumns(p.width, p.height) }
}
/** 쪽의 글을 문장으로 나눈 것 */
suspend fun NotesModel.sentences(context: Context, m: Material): List<Pair<List<PaperBox>, String>> {
    val t = textOf(context, m.noteId, m.pageId ?: return emptyList()); val out = ArrayList<Pair<List<PaperBox>, String>>(); var at = Spot(0, 0)
    return withContext(Dispatchers.Default) {
        while (at.row < t.rows.size && out.size < 400) {
            val (a, b) = t.sentence(at); val x = t.letters(maxOf(a, at), b); if (x.text.isNotBlank()) out += x.boxes to x.text.trim()
            val next = if (b < at) at else b; at = if (next.cell < t.rows[next.row].lastIndex) Spot(next.row, next.cell + 1) else Spot(next.row + 1, 0)
        }
        out
    }
}
