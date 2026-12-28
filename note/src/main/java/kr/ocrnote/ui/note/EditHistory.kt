package kr.ocrnote.ui.note

import kr.ocrnote.core.note.height
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import kr.ocrnote.data.Element
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Stroke

// Keep only the changed vectors or bounds. A later title or text edit must survive undo.
internal sealed class Edit(val pageId: String, val layerId: String) {
    abstract fun apply(sheet: Sheet, undo: Boolean): Sheet

    /** 본문에 친 글. 다음 쪽으로 넘친 것까지 한 번에 되돌린다. 쪽마다 바꾸기 전과 뒤를 둔다 */
    class Body(page: String, layer: String, val id: String, val at: Long, val changes: Map<String, Pair<kr.ocrnote.data.Element?, kr.ocrnote.data.Element?>>, val added: List<Sheet> = emptyList()) : Edit(page, layer) {
        override fun apply(sheet: Sheet, undo: Boolean): Sheet {
            val (before, after) = changes[sheet.page.id] ?: return sheet
            val gone = setOfNotNull(before?.id, after?.id)
            return sheet.copy(elements = (sheet.elements.filterNot { it.id in gone } + listOfNotNull(if (undo) before else after)).sortedBy { it.z })
        }
        /** [next]를 이어 붙여 한 번에 되돌리게 한다 */
        fun and(next: Body) = Body(pageId, layerId, next.id, next.at, changes + next.changes.mapValues { (k, v) -> (if (k in changes) changes.getValue(k).first else v.first) to v.second }, added + next.added)
    }

    class Ink(page: String, layer: String, private val removed: List<Stroke>, private val added: List<Stroke>) :
        Edit(page, layer) {
        override fun apply(sheet: Sheet, undo: Boolean): Sheet {
            val ids = (if (undo) added else removed).mapTo(hashSetOf()) { it.id }
            return sheet.copy(strokes = (sheet.strokes.filterNot { it.id in ids } +
                if (undo) removed else added).sortedBy { it.z })
        }
    }

    /** 교재에 남긴 표시 */
    class Marks(page: String, layer: String, private val before: List<kr.ocrnote.data.Highlight>, private val after: List<kr.ocrnote.data.Highlight>) : Edit(page, layer) {
        override fun apply(sheet: Sheet, undo: Boolean) = (if (undo) after to before else before to after).let { (from, to) ->
            // 그 사이 다른 기기에서 들어온 표시는 그대로 둔다
            if (sheet.marks == from) sheet.copy(marks = to) else { val kept = from.filter { it in to }.mapTo(HashSet()) { it.id }; val ids = (from + to).mapTo(HashSet()) { it.id } - kept; sheet.copy(marks = sheet.marks.filterNot { it.id in ids } + to.filter { it.id in ids }) } }
    }

    class Group(page: String, layer: String, before: Picked, after: Picked, val destination: String) :
        Edit(page, layer) {
        var before = before
            private set
        var after = after
            private set

        override fun apply(sheet: Sheet, undo: Boolean): Sheet {
            val source = if (undo) after else before
            val target = if (undo) before else after
            // Redoing a paste must also restore text typed since the paste.
            if (target.empty && source.elements.isNotEmpty()) {
                val latest = source.copy(elements = sheet.elements.filter { it.id in source.ids })
                if (undo) after = latest else before = latest
            }
            return sheet.replacePicked(source, target)
        }

        fun keeps(path: String) = before.elements.any { it.imagePath == path } || after.elements.any { it.imagePath == path }
    }

    /** 이어서 일어난 둘을 한 번에 되돌린다 */
    class Both(private val first: Edit, private val then: Edit) : Edit(first.pageId, first.layerId) {
        override fun apply(sheet: Sheet, undo: Boolean) = if (undo) first.apply(then.apply(sheet, true), true) else then.apply(first.apply(sheet, false), false)
    }

    class Move(page: String, val before: Element, val after: Element) : Edit(page, before.layerId) {
        override fun apply(sheet: Sheet, undo: Boolean): Sheet {
            val target = if (undo) before else after
            return sheet.copy(elements = sheet.elements.map {
                if (it.id != target.id) it else it.copy(x = target.x, y = target.y, w = target.w,
                    h = if (it.text == target.text && it.formatting == target.formatting) target.h
                    else kr.ocrnote.core.note.Formatting.read(it.formatting, it.text.length)
                        .height(it.text, target.w / target.textScale) * target.textScale)
            })
        }
    }
}

internal class EditHistory {
    private val past = mutableStateListOf<Edit>()
    private val future = mutableStateListOf<Edit>()
    // 획마다 쌓이는 목록이 아니라 되돌릴 것이 있는지만 알린다
    val canUndo by derivedStateOf { past.isNotEmpty() }
    val canRedo by derivedStateOf { future.isNotEmpty() }

    fun record(edit: Edit) {
        future.clear()
        if (past.size == 50) past.removeAt(0)
        past.add(edit)
    }

    /** 바로 앞 필기 때문에 일어난 것이면 그 필기와 묶는다 */
    fun join(edit: Edit) {
        val last = past.lastOrNull()
        if (last is Edit.Ink && last.pageId == edit.pageId && last.layerId == edit.layerId) { future.clear(); past[past.lastIndex] = Edit.Both(last, edit) } else record(edit)
    }

    fun body(edit: Edit.Body, join: Boolean) {
        val last = past.lastOrNull() as? Edit.Body
        if (join && last != null) { future.clear(); past[past.lastIndex] = last.and(edit) } else record(edit)
    }
    fun lastBody() = past.lastOrNull() as? Edit.Body

    fun forget(matches: (Edit) -> Boolean) {
        past.removeAll(matches)
        future.removeAll(matches)
    }

    fun keeps(path: String) = (past.toList().asSequence() + future.toList().asSequence()).any { it is Edit.Group && it.keeps(path) }

    fun peek(undo: Boolean) = (if (undo) past else future).lastOrNull()

    fun take(undo: Boolean): Edit? {
        val source = if (undo) past else future
        if (source.isEmpty()) return null
        return source.removeAt(source.lastIndex).also { (if (undo) future else past).add(it) }
    }
}
