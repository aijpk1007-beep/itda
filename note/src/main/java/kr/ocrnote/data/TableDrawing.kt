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

/** 칸 글씨의 크기를 잰다. 화면, 줄 높이 셈, PDF가 같은 글꼴로 재서 줄바꿈이 같다 */
internal class CellType(context: Context, val unit: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face(context); textSize = SIZE * unit }
    fun lines(text: String, width: Float) = wrapCell(text, width) { paint.measureText(it) }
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
    if (look.head) pen.fill(x, y, w, g.rows[0].size, 0x218a8f98)
    val color = TABLE_INK.getOrElse(look.ink) { TABLE_INK[0] }; val thick = look.weight * u; val half = thick / 2
    for (c in 0..g.cols.size) g.left(c).let { pen.line(x + it, y - half, x + it, y + h + half, thick, color) }
    for (r in 0..g.rows.size) g.top(r).let { pen.line(x - half, y + it, x + w + half, y + it, thick, color) }
    for (r in g.rows.indices) for (c in g.cols.indices) {
        val text = g.text(r, c); if (text.isEmpty() || g.name(r, c) == skip) continue
        val lines = type.lines(text, g.cols[c].size - 12 * u); val top = y + g.top(r) + (g.rows[r].size - lines.size * CellType.STEP * u) / 2
        lines.forEachIndexed { k, s -> if (s.isNotEmpty()) pen.text(s, x + g.left(c) + CellType.PAD * u, top + (CellType.SIZE + k * CellType.STEP) * u, CellType.SIZE * u, ink, look.head && r == 0) }
    }
}

internal class CanvasPen(private val canvas: Canvas, face: Typeface) : TablePen {
    private val area = Paint(); private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face }
    override fun fill(x: Float, y: Float, w: Float, h: Float, argb: Int) { area.color = argb; canvas.drawRect(x, y, x + w, y + h, area) }
    override fun line(x: Float, y: Float, r: Float, b: Float, width: Float, argb: Int) { rule.color = argb; rule.strokeWidth = width; canvas.drawLine(x, y, r, b, rule) }
    override fun text(text: String, x: Float, base: Float, size: Float, argb: Int, bold: Boolean) { letter.color = argb; letter.textSize = size; letter.isFakeBoldText = bold; canvas.drawText(text, x, base, letter) }
}
