package kr.ocrnote.ui.photo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.arrange
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.note.NotesModel

private class Spot(val model: NotesModel, val sheet: Sheet, val at: InkPoint, val origin: Offset, val scale: Float)

/** 펼친 노트에 넣는다. 교재와 나란히 볼 때는 손을 뗀 쪽에 놓는다 */
internal fun notePlace(root: NotesModel, d: PhotoDrawer): DrawerPlace {
    val models = { listOf(root) + if (root.paired) listOf(root.partner) else emptyList() }
    fun spot(p: Offset): Spot? {
        for (m in models()) for (s in m.document?.sheets.orEmpty()) {
            val c = d.pages[s.page.id]?.takeIf { it.isAttached } ?: continue
            val from = c.localToRoot(Offset.Zero); val k = c.size.width / s.page.width
            if (Rect(from, Size(c.size.width.toFloat(), c.size.height.toFloat())).contains(p)) return Spot(m, s, InkPoint((p.x - from.x) / k, (p.y - from.y) / k), from, k)
        }
        return null
    }
    var turn = 0
    /** 서랍에 가리지 않은 곳의 가운데쯤. 잇달아 넣으면 조금씩 비켜 놓는다 */
    fun middle(): Pair<Spot?, Offset> {
        val b = d.bounds; val h = d.host; val under = b.width > h.width * .8f
        val right = if (!under && b.left > h.center.x) b.left else h.right; val left = if (!under && b.right < h.center.x) b.right else h.left; val bottom = if (under && b.top > h.top) b.top else h.bottom
        val slip = (turn++ % 3 - 1) * h.width * .06f; val y = h.top + (bottom - h.top) * .62f; val at = Offset((left + right) / 2 + slip, y)
        return (spot(at) ?: spot(at.copy(x = (left + right) / 2)) ?: spot(at.copy(y = h.top + (bottom - h.top) * .45f))) to at
    }
    return DrawerPlace("note ${root.document?.note?.id}", raise = false,
        has = { x -> models().any { it.hasPhoto(x.key) } },
        spots = { shots, p -> spot(p)?.let { s -> arrange(shots.map { it.shape }, s.at, s.sheet.page.width, s.sheet.page.height).map { Rect(s.origin + Offset(it.x, it.y) * s.scale, Size(it.w, it.h) * s.scale) } } ?: emptyList() },
        put = { shots, p ->
            val s = if (p != null) spot(p) else middle().first
            // 쪽이 하나도 보이지 않으면 지금 쪽 가운데에 둔다
            if (s != null) s.model.putPhotos(d.shelf, shots, s.sheet.page.id, s.at)
            else root.document?.sheets?.getOrNull(root.current)?.let { root.putPhotos(d.shelf, shots, it.page.id, InkPoint(it.page.width / 2, it.page.height / 2)) } ?: false
        })
}
