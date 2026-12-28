package kr.ocrnote.ui.note

import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Document
import kr.ocrnote.data.Element
import kr.ocrnote.data.Ledger
import kr.ocrnote.data.Page
import kr.ocrnote.data.Sheet

/** [base]에서 [now]로 고친 것을 [next]에 얹는다. 고치지 않은 것은 [next]를 따른다 */
private fun <T : Any> List<T>.onto(base: List<T>, next: List<T>, id: (T) -> String): List<T> {
    if (this == base) return next
    val was = base.associateBy(id); val here = associateBy(id); val gone = was.keys - here.keys
    val mine = here.filter { (k, v) -> was[k] != v }
    val there = next.mapTo(HashSet(), id)
    return next.mapNotNull { x -> val k = id(x); if (k in gone) null else mine[k] ?: x } + mine.values.filter { id(it) !in there }
}

/** 글자 없는 글상자는 저장하지 않는다. 막 커서를 둔 것이면 화면에는 남아 있어야 한다 */
private fun Element.idle() = type == BlockType.TEXT && link == null && text.isEmpty()

private fun Sheet.onto(base: Sheet, next: Sheet): Sheet {
    val layers = layers.onto(base.layers, next.layers) { it.id }.ifEmpty { layers }.sortedBy { it.position }
    val on = layers.mapTo(HashSet()) { it.id }
    val empty = elements.filter { it.idle() }; val there = next.elements.mapTo(HashSet()) { it.id }
    val drawn = strokes.associateBy { it.id }
    return Sheet(
        if (page.copy(position = 0) == base.page.copy(position = 0)) next.page else page.copy(position = next.page.position),
        layers,
        (elements.onto(base.elements, next.elements) { it.id } + empty.filter { it.id !in there && it in base.elements }).filter { it.layerId in on }.sortedBy { it.z },
        // 같은 획은 그려 둔 것을 그대로 쓴다
        strokes.onto(base.strokes, next.strokes) { it.id }.filter { it.layerId in on }.map { s -> drawn[s.id]?.takeIf { it == s } ?: s }.sortedBy { it.z },
        if (activeId in on) activeId else layers.last().id,
        shortcuts.onto(base.shortcuts, next.shortcuts) { it.id }, marks.onto(base.marks, next.marks) { it.id })
}

/**
 * 열어 둔 노트에 다른 기기의 것이 들어왔다. [base]는 마지막으로 저장한 것, [now]는 화면에 있는 것, [next]는 새로 저장된 것이다.
 * 그 사이에 화면에서 고친 것을 [next]에 얹는다. 달라지지 않은 쪽은 같은 것을 돌려주어 다시 그리지 않는다.
 */
internal fun rebase(base: Document, now: Document, next: Document): Document {
    val was = base.sheets.associateBy { it.page.id }; val here = now.sheets.associateBy { it.page.id }; val gone = was.keys - here.keys
    val sheets = ArrayList<Sheet>()
    for (s in next.sheets) { val id = s.page.id; if (id in gone) continue; val mine = here[id]; val old = was[id]
        sheets += if (mine == null) s else mine.onto(old ?: mine, s).let { if (it == mine) mine else it } }
    // 아직 저장하지 않은 새 쪽은 앞 쪽의 뒤에 끼운다
    now.sheets.forEachIndexed { i, s -> if (s.page.id !in was && sheets.none { it.page.id == s.page.id }) { val before = now.sheets.getOrNull(i - 1)?.page?.id; sheets.add(sheets.indexOfFirst { it.page.id == before } + 1, s) } }
    // 화면에서 쪽의 차례를 바꿨으면 그 차례를 따른다
    val order = now.sheets.map { it.page.id }; val then = base.sheets.map { it.page.id }
    if (order.filter { it in was } != then.filter { it in here }) { val at = order.withIndex().associate { it.value to it.index }; var last = -1; val key = sheets.associate { s -> s.page.id to (at[s.page.id]?.also { last = it } ?: last) }; sheets.sortBy { key.getValue(it.page.id) } }
    val n = now.note; val b = base.note
    val note = if (n == b) next.note else next.note.copy(title = if (n.title != b.title) n.title else next.note.title, updatedAt = maxOf(n.updatedAt, next.note.updatedAt))
    return Document(note, (sheets.ifEmpty { now.sheets }).mapIndexed { i, s -> if (s.page.position == i) s else s.copy(page = s.page.copy(position = i)) })
}

/** 동기화가 노트 쪽에서 쓰는 것. 화면에 열려 있는 노트와 맞물려 적는다 */
class NoteSync(private val model: NotesModel) {
    val ledger = Ledger.notes(model.db)
    /** 들어온 것을 적는다. [quiet]은 손이 화면에서 떨어질 때까지 기다린다 */
    suspend fun land(quiet: suspend () -> Unit, take: () -> kr.ocrnote.data.Landed) = model.absorb(quiet, take)
    /** 쓰던 것을 저장한다 */
    suspend fun settle() = model.settleAll()
    /** 노트와 문서가 쓰는 파일. filesDir 아래의 길이다 */
    fun files(): Set<String> = model.store.files()
    /** 마지막으로 바뀐 때. 바뀐 것이 없으면 0 */
    fun changed(): Long = model.db.openHelper.readableDatabase.query("SELECT ifnull(max(at), 0) FROM journal").use { it.moveToFirst(); it.getLong(0) }
    /** 겹친 것을 되살린다. 열어 둔 노트면 다시 보인다 */
    suspend fun swap(quiet: suspend () -> Unit, c: kr.ocrnote.data.Clash) = model.absorb(quiet) { kr.ocrnote.data.Landed().also { out -> if (ledger.swap(c)) { out.count = 1; (if (c.table == "Note") c.id else pageOf(c.table, c.id)?.first)?.let(out.notes::add) } } }
    fun title(id: String): String? = model.db.notes().note(id)?.title
    fun pageOf(table: String, id: String): Pair<String, Int>? = model.db.openHelper.readableDatabase.query(if (table == "Highlight") "SELECT p.noteId, p.position FROM Page p WHERE p.id = (SELECT pageId FROM Highlight WHERE id = ?)" else "SELECT p.noteId, p.position FROM Page p JOIN Layer l ON l.pageId = p.id WHERE l.id = (SELECT layerId FROM Element WHERE id = ?)", arrayOf(id)).use { if (it.moveToFirst()) it.getString(0) to it.getInt(1) else null }
}
