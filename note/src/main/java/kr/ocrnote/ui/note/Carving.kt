package kr.ocrnote.ui.note

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.data.InkTool
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.inkBounds
import kr.ocrnote.data.Stroke
import kotlin.math.floor
import kr.ocrnote.core.note.eraseOutside
import kr.ocrnote.core.note.eraseInk
import kr.ocrnote.core.note.TapeCover
import java.util.UUID

private val wipe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
}

/** 부분 지우개가 지나도 처음 획을 그대로 두고 자리만 비울 수 있는 획 */
internal val Stroke.carves get() = tool == InkTool.PEN && points.nib != null && points.figure == null && points.samples.size > 1

/** 지우개가 한 번 지나간 길. [clip]은 그때 가리개에 덮여 있던 자리라 비우지 않는다 */
internal class Rubbed(private val clip: Path?, private val wide: Float) {
    private val path = Path(); private var x = Float.NaN; private var y = Float.NaN
    fun add(a: InkPoint, b: InkPoint) {
        if (a.x != x || a.y != y) path.moveTo(a.x, a.y)
        // 콕 찍은 자리도 동그랗게 비도록 아주 조금 옮긴다
        path.lineTo(if (a.x == b.x && a.y == b.y) b.x + .01f else b.x, b.y); x = b.x; y = b.y
    }
    fun clear(canvas: Canvas) {
        wipe.strokeWidth = wide
        if (clip == null) return canvas.drawPath(path, wipe)
        canvas.save(); canvas.clipOutPath(clip); canvas.drawPath(path, wipe); canvas.restore()
    }
}

/**
 * 부분 지우개로 잘린 획의 겉모습. 저장되는 것은 잘린 조각들이지만, 화면에는 처음 획을 그리고 지나간 자리를 비운다.
 * 조각마다 새로 그리면 쪽 하나에 수천 개가 되고, 끝 모양도 달라져 손을 뗀 뒤 글씨가 바뀌어 보인다.
 * 되돌리거나 조각을 옮기면 조각의 모임이 달라지므로 그때는 맞는 때의 모습을 찾거나 조각을 그대로 그린다
 */
internal class Carved {
    private class Cut(val root: Stroke) {
        val passes = ArrayList<Rubbed>()
        /** (지나간 횟수, 그때 남은 조각) */
        val states = arrayListOf(0 to mapOf(root.id to root))
        var at = 0
        val shown = mutableIntStateOf(0)
        val box: PaperBox by lazy { inkBounds(root.points.samples, root.width * 7 + 8) }
    }
    private val cuts = HashMap<String, Cut>()
    private val home = HashMap<String, Cut>()

    /** 저장된 획 [lines]를 화면에 그릴 획으로 바꾼다. [settle]이면 그 모습으로 맞춘다 */
    @Synchronized fun resolve(lines: List<Stroke>, settle: Boolean): List<Stroke> {
        if (cuts.isEmpty()) return lines
        val groups = HashMap<Cut, ArrayList<Stroke>>()
        for (l in lines) (home[l.id] ?: cuts[l.id])?.let { groups.getOrPut(it) { ArrayList() } += l }
        if (groups.isEmpty()) return lines
        val found = HashMap<Cut, Int>()
        for ((cut, parts) in groups) cut.states.lastOrNull { (_, s) -> s.size == parts.size && parts.all { p -> s[p.id].let { it === p || it == p } } }?.let { found[cut] = it.first; if (settle) cut.at = it.first }
        val out = ArrayList<Stroke>(lines.size); val done = HashSet<Cut>()
        for (l in lines) {
            val cut = home[l.id] ?: cuts[l.id]
            if (cut == null || cut !in found) { if (settle) cuts[l.id]?.at = 0; out += l } else if (done.add(cut)) out += cut.root
        }
        return if (out.size == lines.size && out.indices.all { out[it] === lines[it] }) lines else out
    }

    /** 이 조각이 속한 처음 획. 스스로 그려지는 획이면 null이다 */
    fun roots(lines: List<Stroke>, drawn: List<Stroke>): Map<String, Stroke> {
        if (cuts.isEmpty()) return emptyMap()
        val ids = drawn.mapTo(HashSet()) { it.id }
        val out = HashMap<String, Stroke>()
        for (l in lines) home[l.id]?.root?.takeIf { it.id in ids }?.let { out[l.id] = it }
        return out
    }

    /** 손을 뗐다. [root]에 지우개가 지나간 길을 붙인다. [parts]는 지금 남은 조각들이다. 되돌린 뒤라면 그 뒤의 것은 버린다 */
    @Synchronized fun end(root: Stroke, rubbed: Rubbed, parts: List<Stroke>) {
        val cut = cuts[root.id]?.takeIf { it.root === root || it.root == root } ?: Cut(root).also { cuts[root.id] = it }
        while (cut.passes.size > cut.at) cut.passes.removeAt(cut.passes.lastIndex)
        cut.states.removeAll { it.first > cut.at }
        cut.passes += rubbed; cut.at = cut.passes.size
        cut.states += cut.at to parts.associateBy { it.id }
        for (p in parts) if (p.id != root.id) home[p.id] = cut
    }

    /** 획마다 제 자리를 비운 모습으로 바꾼다. 묶음의 그림이 이때 한 번 다시 만들어진다 */
    @Synchronized fun settle() { for (c in cuts.values) if (c.shown.intValue != c.at) c.shown.intValue = c.at }

    fun draw(canvas: Canvas, line: Stroke, paint: () -> Unit) {
        val cut = cuts[line.id]; val n = cut?.shown?.intValue ?: 0
        if (cut == null || n == 0 || cut.root !== line && cut.root != line) return paint()
        val b = cut.box
        val layer = canvas.saveLayer(b.x, b.y, b.x + b.w, b.y + b.h, null)
        paint(); for (i in 0 until minOf(n, cut.passes.size)) cut.passes[i].clear(canvas)
        canvas.restoreToCount(layer)
    }
}

/** 지우개를 대볼 만한 자리. 가장 굵은 붓까지 넉넉히 담는다 */
internal fun Stroke.reach() = if (points.samples.isEmpty()) PaperBox(0f, 0f, 0f, 0f) else inkBounds(points.samples, width * 6)

/**
 * 글씨를 뒤에서 자른다. 화면은 [Plate]가 바로 비우므로 이 셈이 조금 늦어도 보이는 것은 같다.
 * [lines]는 저장된 획, [drawn]은 화면에 그려진 처음 획, [roots]는 조각에서 처음 획을 찾는 표다. [finish]를 부르기 전에는 밖에서 읽지 않는다
 */
internal class Carver(private val lines: List<Stroke>, private val drawn: List<Stroke>, private val roots: HashMap<String, Stroke>, private val clip: Path?, private val radius: Float) {
    private class Soft(val line: Stroke) { val area = line.reach(); var parts: List<Stroke>? = null }
    private val soft by lazy { lines.map { Soft(it) } }
    private val pool by lazy { drawn.map { it to it.reach() } }
    private val cuts = LinkedHashMap<String, List<Stroke>>()
    /** 지우개가 닿은 처음 획과 지나간 길 */
    val passes = LinkedHashMap<String, Pair<Stroke, Rubbed>>()
    private var last: java.util.concurrent.Future<*>? = null

    fun cut(from: InkPoint, to: InkPoint, covers: List<TapeCover>) { last = worker.submit { step(from, to, covers) } }
    fun finish(): Map<String, List<Stroke>> { last?.get(); return cuts }

    private fun step(from: InkPoint, to: InkPoint, covers: List<TapeCover>) {
        val left = minOf(from.x, to.x) - radius; val right = maxOf(from.x, to.x) + radius
        val top = minOf(from.y, to.y) - radius; val bottom = maxOf(from.y, to.y) + radius
        fun far(b: PaperBox) = b.x > right || b.x + b.w < left || b.y > bottom || b.y + b.h < top
        for ((line, area) in pool) if (!far(area) && eraseInk(line.points, line.width, from, to, radius, whole = true) != null)
            passes.getOrPut(line.id) { line to Rubbed(clip, radius * 2) }.second.add(from, to)
        for (s in soft) {
            if (far(s.area)) continue
            val now = s.parts ?: listOf(s.line); var next: ArrayList<Stroke>? = null
            for ((i, line) in now.withIndex()) {
                val pieces = line.points.eraseOutside(covers, line.width, from, to, radius)
                if (pieces == null) { next?.add(line); continue }
                if (next == null) next = ArrayList(now.subList(0, i))
                for (p in pieces) next.add(line.copy(id = UUID.randomUUID().toString(), points = p).also { roots[it.id] = roots[line.id] ?: line })
            }
            if (next != null) { s.parts = next; cuts[s.line.id] = next }
        }
    }
    companion object { private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "carve").apply { isDaemon = true } } }
}

/**
 * 지우는 동안 쪽 위에 얹는 빈자리. 글씨는 한 장으로 겹쳐 둔 채 다시 그리지 않고,
 * 지우개가 닿은 칸만 새로 비운다. 그래서 획이 아무리 많아도 한 장면에 드는 품이 같다
 */
internal class Plate {
    class Tile(val x: Float, val y: Float) {
        val turn = mutableIntStateOf(0)
        val passes = ArrayList<Pair<Int, Rubbed>>()
    }
    val tiles = mutableStateMapOf<Long, Tile>()
    /** 손을 떼어 저장됐다. 그 뒤에도 [lines]가 그대로인 동안은 얹어 둔다 */
    var done = false
    var lines = emptyList<Stroke>()
    /** 지우기 전과 저장된 뒤의 획 목록. 되돌리면 겉모습의 목록은 같아도 이것이 다르다 */
    var before: List<Stroke>? = null
    private var after: List<Stroke>? = null
    private var pass = 0
    private var clip: Path? = null
    private var wide = 0f
    fun begin(clip: Path?, wide: Float) { pass++; done = false; after = null; this.clip = clip; this.wide = wide }
    fun add(a: InkPoint, b: InkPoint) {
        val r = wide / 2 + 1
        for (i in floor((minOf(a.x, b.x) - r) / SIDE).toInt()..floor((maxOf(a.x, b.x) + r) / SIDE).toInt())
            for (j in floor((minOf(a.y, b.y) - r) / SIDE).toInt()..floor((maxOf(a.y, b.y) + r) / SIDE).toInt()) {
                val key = (i.toLong() shl 32) xor (j.toLong() and 0xffffffffL)
                val tile = tiles.getOrPut(key) { Tile(i * SIDE, j * SIDE) }
                if (tile.passes.lastOrNull()?.first != pass) tile.passes += pass to Rubbed(clip, wide)
                tile.passes.last().second.add(a, b); tile.turn.intValue++
            }
    }
    /** 저장된 뒤에 새로 쓰거나 되돌린 것이 있으면 맞지 않는다. 통째로 지워진 획이 빠진 것은 괜찮다 */
    fun fits(strokes: List<Stroke>, drawn: List<Stroke>): Boolean {
        if (!done || strokes === before) return false
        if (after == null) after = strokes else if (after !== strokes) return false
        val now = drawn.filter { it.tool != InkTool.TAPE }; val had = lines.filter { it.tool != InkTool.TAPE }; var at = 0
        for (l in now) { while (at < had.size && had[at] !== l) at++; if (at++ >= had.size) return false }
        return true
    }
    companion object { const val SIDE = 96f }
}
