package kr.ocrnote.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import kr.ocrnote.core.note.*

private val grids = LruCache<String, Grid>(48)
/** 표의 내용. 표가 아니거나 읽지 못하면 null이다 */
internal val Element.table: Grid? get() = grid?.takeIf { type == BlockType.TABLE }?.let { data -> grids.get(data) ?: Grid.decode(data)?.also { grids.put(data, it) } }
internal fun Element.with(g: Grid, x: Float = this.x, y: Float = this.y) = copy(x = x, y = y, w = g.width, h = g.height, text = g.words(), grid = g.encode())

internal val TABLE_INK = listOf(0xff8a8f98, 0xff292e36, 0xffb07a3f, 0xff4f7fb8, 0xff4f9a7b).map { it.toInt() }
internal val TABLE_FILL = listOf(0, -1, 0x30e2c37e, 0x308fafd7, 0x309dc9b7)
/** 칸 색. 0은 없음이다. 제목 줄의 색도 여기서 고른다 */
internal val CELL_FILL = listOf(0, 0xffffeaa0, 0xffd3e2f8, 0xffd3ecdd, 0xfff9d9d6, 0xffe6dcf6, 0xffe8e8e4).map { it.toLong().toInt() }
internal val CELL_NAMES = listOf("없음", "노랑", "하늘", "풀빛", "살구", "보라", "회색")
/** 그 칸의 바탕. 따로 고른 색이 먼저고, 없으면 제목 줄과 줄무늬다 */
internal fun Grid.fillAt(r: Int, c: Int): Int { val own = style(r, c).fill
    return if (own >= 0) CELL_FILL.getOrElse(own) { 0 } else if (look.head && r == 0) if (look.tone == 0) 0x218a8f98 else CELL_FILL.getOrElse(look.tone) { 0 } else if (look.band && r % 2 == 0) 0x148a8f98 else 0 }

/** 칸 글씨의 크기를 잰다. 화면, 줄 높이 셈, PDF가 같은 글꼴로 재서 줄바꿈이 같다 */
internal class CellType(context: Context, val unit: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face(context); textSize = SIZE * unit }
    fun lines(text: String, width: Float) = wrapCell(text, width) { paint.measureText(it) }
    fun width(text: String) = paint.measureText(text)
    fun word(text: String) = text.split(' ', '\n').maxOf { paint.measureText(it) }
    companion object {
        const val SIZE = 15f; const val STEP = 20f; const val PAD = 7f
        @Volatile private var kept: Typeface? = null
        fun face(context: Context): Typeface = kept ?: Typeface.createFromAsset(context.assets, Face.GOTHIC.asset).also { kept = it }
    }
}

internal interface TablePen {
    fun fill(x: Float, y: Float, w: Float, h: Float, argb: Int)
    fun line(x: Float, y: Float, r: Float, b: Float, width: Float, argb: Int)
    fun text(text: String, x: Float, base: Float, size: Float, argb: Int, bold: Boolean)
}

/** 표를 쪽 좌표에 그린다. 글씨(필기)는 획이 따로 그린다. [skip]은 지금 글을 치고 있는 칸이다 */
internal fun Element.drawTable(g: Grid, type: CellType, ink: Int, pen: TablePen, skip: String? = null) {
    val u = type.unit; val w = g.width; val h = g.height; val look = g.look
    TABLE_FILL.getOrElse(look.fill) { 0 }.let { if (it != 0) pen.fill(x, y, w, h, it) }
    for (r in g.rows.indices) {
        // 색이 같은 이웃 칸은 한 번에 칠해 사이에 틈이 보이지 않는다
        var c = 0
        while (c < g.cols.size) {
            val a = g.area(r, c); val color = g.fillAt(a.r0, a.c0); var end = a.c1
            while (end + 1 < g.cols.size && g.area(r, end + 1).let { g.fillAt(it.r0, it.c0) } == color) end = g.area(r, end + 1).c1
            if (color != 0) pen.fill(x + g.left(c), y + g.top(r), g.left(end + 1) - g.left(c), g.rows[r].size, color)
            c = end + 1
        }
    }
    val color = TABLE_INK.getOrElse(look.ink) { TABLE_INK[0] }; val thick = look.weight * u; val half = thick / 2
    /** 합친 칸을 가로지르는 곳은 건너뛰고 이어진 만큼씩 긋는다 */
    fun runs(n: Int, crossed: (Int) -> Boolean, draw: (Int, Int) -> Unit) { var from = -1; for (i in 0..n) if (i == n || crossed(i)) { if (from >= 0) draw(from, i); from = -1 } else if (from < 0) from = i }
    if (!look.open) for (c in 0..g.cols.size) runs(g.rows.size, { r -> c in 1 until g.cols.size && g.area(r, c).c0 < c }) { a, b -> val at = x + g.left(c); pen.line(at, y + g.top(a) - half, at, y + g.top(b) + half, thick, color) }
    for (r in 0..g.rows.size) runs(g.cols.size, { c -> r in 1 until g.rows.size && g.area(r, c).r0 < r }) { a, b -> val at = y + g.top(r); pen.line(x + g.left(a) - half, at, x + g.left(b) + half, at, thick, color) }
    for (r in g.rows.indices) for (c in g.cols.indices) {
        if (g.hidden(r, c)) continue
        val text = g.text(r, c); if (text.isEmpty() || g.name(r, c) == skip) continue
        val b = g.box(r, c); val s0 = g.style(r, c); val bold = s0.bold || look.head && r == 0
        val lines = type.lines(text, b.w - 12 * u); val top = y + b.y + (b.h - lines.size * CellType.STEP * u) / 2
        fun left(s: String) = x + b.x + when (s0.align) { 1 -> (b.w - type.width(s)) / 2; 2 -> b.w - type.width(s) - CellType.PAD * u; else -> CellType.PAD * u }
        lines.forEachIndexed { k, s -> if (s.isNotEmpty()) pen.text(s, left(s), top + (CellType.SIZE + k * CellType.STEP) * u, CellType.SIZE * u, ink, bold) }
    }
}

internal class CanvasPen(private val canvas: Canvas, face: Typeface) : TablePen {
    private val area = Paint(); private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face }
    override fun fill(x: Float, y: Float, w: Float, h: Float, argb: Int) { area.color = argb; canvas.drawRect(x, y, x + w, y + h, area) }
    override fun line(x: Float, y: Float, r: Float, b: Float, width: Float, argb: Int) { rule.color = argb; rule.strokeWidth = width; canvas.drawLine(x, y, r, b, rule) }
    override fun text(text: String, x: Float, base: Float, size: Float, argb: Int, bold: Boolean) { letter.color = argb; letter.textSize = size; letter.isFakeBoldText = bold; canvas.drawText(text, x, base, letter) }
}
