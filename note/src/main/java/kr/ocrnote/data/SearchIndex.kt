package kr.ocrnote.data

import kr.ocrnote.core.note.*
import kr.ocrnote.pdf.readCachedRows
import java.io.File

private fun entry(note: String, page: String?, kind: SearchKind, text: String,
    x: Float = 0f, y: Float = 0f, w: Float = 0f, h: Float = 0f) =
    SearchEntry(noteId = note, pageId = page, kind = kind, text = text, norm = searchKey(text),
        cho = searchInitials(text), x = x, y = y, w = w, h = h)

internal fun titleEntry(note: Note) = entry(note.id, null, SearchKind.TITLE, note.title)

// 제목을 뺀 필기·글상자·그림 글자·연결 칩 색인. PDF 글자는 pdfEntries가 따로 만든다.
internal fun contentEntries(note: Note, sheets: List<Sheet>): List<SearchEntry> = buildList {
    for (sheet in sheets) pageEntry(sheet.page)?.let(::add)
    for (sheet in sheets) for (e in sheet.elements) {
        if (e.text.isNotBlank()) add(entry(note.id, sheet.page.id,
            if (e.type != BlockType.IMAGE) SearchKind.TEXT else SearchKind.OCR, e.text, e.frame.x, e.frame.y, e.frame.w, e.frame.h))
        e.link?.label?.takeIf { it.isNotBlank() }?.let {
            add(entry(note.id, sheet.page.id, SearchKind.LINK, it, e.frame.x, e.frame.y, e.frame.w, e.frame.h))
        }
    }
}

/** 책갈피에 붙인 쪽 이름과 PDF의 목차 */
internal fun pageEntry(page: Page): SearchEntry? =
    (listOfNotNull(page.bookmark) + page.outline?.lines().orEmpty()).map { it.trim() }.filter { it.isNotEmpty() }.distinct().takeIf { it.isNotEmpty() }
        ?.let { entry(page.noteId, page.id, SearchKind.PAGE, it.joinToString("\n")) }

/** 손글씨 한 줄. 후보를 모두 적어 두어 하나라도 맞으면 찾는다 */
internal class HeardRow(val box: PaperBox, val all: List<String>)
internal fun handEntries(page: Page, rows: List<HeardRow>): List<SearchEntry> = rows.mapNotNull { r ->
    val said = r.all.map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.distinct().take(5).joinToString("\n")
    if (said.isEmpty()) null else SearchEntry(noteId = page.noteId, pageId = page.id, kind = SearchKind.HAND, text = said, norm = handKey(said), cho = handInitials(said), x = r.box.x, y = r.box.y, w = r.box.w, h = r.box.h)
} + SearchEntry(noteId = page.noteId, pageId = page.id, kind = SearchKind.READ, text = "", norm = "", cho = "")

/** 후보 가운데 찾는 말이 든 것만 남기고, 줄에서 그 말의 자리로 좁힌다 */
private fun SearchHit.narrow(query: String): SearchHit {
    if (entry.kind != SearchKind.HAND) return this
    val said = handLine(entry.text, query); val at = wordBox(PaperBox(entry.x, entry.y, entry.w, entry.h), said, query)
    return copy(entry = entry.copy(text = said, x = at.x, w = at.w))
}

// 010에서 저장해 둔 글자 위치 파일에서 줄 단위로 읽는다. 아직 저장하지 않은 쪽은 건너뛴다.
internal fun pdfEntries(files: File, page: Page): List<SearchEntry> {
    if (page.pdfId == null) return emptyList()
    val file = File(files, "pdfs/${page.pdfId}/${page.pdfPage}.v2.boxes").takeIf { it.length() > 0 }
        ?: kr.ocrnote.pdf.scannedFile(files, page).takeIf { it.length() > 0 } ?: return emptyList()
    val rows = runCatching { readCachedRows(file) }.getOrDefault(emptyList())
    return rows.mapNotNull { row ->
        val cells = row.sortedBy { it.left }
        val text = buildString {
            var prev: PdfBox? = null
            for (c in cells) {
                if (prev != null && c.left - prev.right > (c.bottom - c.top) * .3f) append(' ')
                append(c.text)
                prev = c
            }
        }.trim()
        if (text.isEmpty()) null else {
            val left = cells.minOf { it.left }
            val top = cells.minOf { it.top }
            entry(page.noteId, page.id, SearchKind.PDF, text, left, top,
                cells.maxOf { it.right } - left, cells.maxOf { it.bottom } - top)
        }
    }
}

// 검색어를 색인에서 찾는다. 초성만 입력하면 초성 열에서, 아니면 띄어쓰기를 없앤 열에서 찾는다.
internal fun SearchDao.find(query: String, note: String? = null): List<SearchHit> {
    val key = searchKey(query)
    if (key.isEmpty()) return emptyList()
    val like = likeEscape(key)
    return (if (isInitialQuery(query)) byInitials(like, note) else byText(like, note)).map { it.narrow(query) }
}

/** 한 문서 안 찾기. [ready]는 글자를 적어 둔 쪽, [on]은 그 가운데 이 말이 든 쪽, [hand]는 손글씨에서 찾은 곳이다 */
class InBook(val ready: Set<String>, val on: Set<String>, val hand: List<SearchHit>)
internal fun SearchDao.inBook(query: String, note: String): InBook {
    val key = searchKey(query); if (key.isEmpty()) return InBook(emptySet(), emptySet(), emptyList())
    val like = likeEscape(key)
    return InBook(textPages(note).toHashSet(), textPages(note, like).toHashSet(), byHand(like, note, isInitialQuery(query)).map { it.narrow(query) })
}
