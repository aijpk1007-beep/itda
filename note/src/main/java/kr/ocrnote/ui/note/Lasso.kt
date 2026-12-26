package kr.ocrnote.ui.note

import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import java.util.UUID

internal val Element.box get() = PaperBox(x, y, w, h)

internal data class Picked(val strokes: List<Stroke> = emptyList(), val elements: List<Element> = emptyList()) {
    val empty get() = strokes.isEmpty() && elements.isEmpty()
    val bounds by lazy { boundsOf(elements.map { it.frame } + strokes.map { inkBounds(it.points.samples, it.width / 2) }) }
    val ids by lazy { (strokes.map { it.id } + elements.map { it.id }).toSet() }

    // keepText: 글상자 모서리를 끌 때는 상자 크기만 바꾸고 글자 크기는 그대로 둔다(줄바꿈만 다시 한다).
    fun transform(change: SelectionTransform, keepText: Boolean = false) = Picked(
        strokes.map { it.copy(points = change.apply(it.points), width = it.width * change.scale) },
        elements.map {
            val box = change.apply(it.box)
            it.table?.let { g -> return@map it.copy(textScale = it.textScale * change.scale).with(g.scale(change.scale), box.x, box.y) }
            if (it.type == BlockType.TEXT && keepText) {
                val wrapped = Formatting.read(it.formatting, it.text.length).height(it.text, box.w / it.textScale) * it.textScale
                it.copy(x = box.x, y = box.y, w = box.w, h = maxOf(box.h, wrapped))
            } else it.copy(x = box.x, y = box.y, w = box.w, h = box.h,
                textScale = if (it.type == BlockType.TEXT) it.textScale * change.scale else it.textScale)
        },
    )

    fun transfer(sheet: Sheet, layer: String, duplicate: Boolean): Picked {
        val start = sheet.nextZ(layer)
        val order = (strokes.map { it.z } + elements.map { it.z }).distinct().sorted().withIndex()
            .associate { it.value to start + it.index }
        fun id(original: String) = if (duplicate) UUID.randomUUID().toString() else original
        // 베낀 표는 새 이름을 지녀서 원래 표의 글씨와 섞이지 않는다
        val keys = if (!duplicate) emptyMap() else elements.mapNotNull { it.table?.key }.associateWith { UUID.randomUUID().toString().take(8) }
        return Picked(
            strokes.map { s -> s.copy(id = id(s.id), layerId = layer, z = order.getValue(s.z), cell = if (!duplicate) s.cell else s.cell?.let { c -> keys[c.substringBefore('/')]?.let { "$it/${c.substringAfter('/')}" } }) },
            elements.map { e -> e.copy(id = id(e.id), layerId = layer, z = order.getValue(e.z)).let { n -> val g = e.table; val key = g?.let { keys[it.key] }; if (key == null) n else n.with(g.copy(key = key)) } },
        )
    }
}

internal data class LassoSelection(val pageId: String, val layerId: String, val items: Picked)

/** [loose]면 일부만 걸린 것도 고른다 */
internal fun Sheet.pick(loop: List<InkPoint>, loose: Boolean = false): LassoSelection? {
    if (!layer.visible) return null
    val lasso = Lasso(loop)
    // 표는 넓어서 가운데만 스쳐도 걸린다. 네 귀퉁이까지 둘러싼 것만 고르고 안의 글씨도 함께 고른다
    val things = elements.filter { it.layerId == activeId && (if (loose && it.type != BlockType.TABLE) lasso.touches(it.box) else lasso.selects(it.box)) && (it.type != BlockType.TABLE || it.box.corners().all { c -> lasso.contains(c.x, c.y) }) }
    val inside = things.flatMap { e -> e.table?.let { inkIn(e, it).all }.orEmpty() }.mapTo(HashSet()) { it.id }
    val items = Picked(strokes.filter { it.layerId == activeId && (it.id in inside || (if (loose) lasso.touches(it.points) else lasso.selects(it.points))) }, things)
    return if (items.empty) null else LassoSelection(page.id, activeId, items)
}

internal fun Sheet.replacePicked(source: Picked, target: Picked): Sheet {
    val current = elements.associateBy { it.id }
    val restored = target.elements.map { old ->
        val latest = current[old.id]
        if (latest == null || old.type == BlockType.TABLE || latest.text == old.text && latest.formatting == old.formatting) old
        else old.withFormatting(latest.text, Formatting.read(latest.formatting, latest.text.length))
    }
    return copy(
        elements = (elements.filterNot { it.id in source.ids } + restored).sortedBy { it.z },
        strokes = (strokes.filterNot { it.id in source.ids } + target.strokes).sortedBy { it.z },
    )
}
