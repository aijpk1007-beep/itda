package kr.ocrnote.ui.note

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import kr.ocrnote.core.note.inks
import kr.ocrnote.core.note.tapeBox
import kr.ocrnote.core.note.tapeCentre
import kr.ocrnote.core.note.tapeTurn
import kr.ocrnote.data.Stroke

private const val SHADE = 0xff3a2f26.toInt()
internal fun tapeDark(color: Int, amount: Float = .17f) = ColorUtils.blendARGB(color, 0xff4a3b30.toInt(), amount)

/** 종이테이프 한 장. 덮인 모습과 말려 올라가는 모습을 그린다. 한 번 만들어 두고 다시 쓴다 */
internal class PaperTape(line: Stroke, private val outline: Path) {
    private val box = line.points.tapeBox(line.width)
    private val turn = line.points.tapeTurn(); private val centre = line.points.tapeCentre()
    /** 종이 위에 놓인 그대로의 테두리 */
    val edge get() = Path(outline).apply { transform(android.graphics.Matrix().apply { setRotate(turn, centre.x, centre.y) }) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line.color }
    private val inks = line.points.cover.inks(box).map { layer ->
        Path().apply { for (shape in layer.shapes) {
            shape.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        } } to Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (layer.dark) tapeDark(line.color) else Color.WHITE
            alpha = (layer.alpha * 255).toInt()
        }
    }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, box.y, 0f, box.y + box.h, intArrayOf(0x66ffffff, 0x00ffffff, 0x00000000, 0x12000000),
            floatArrayOf(0f, .22f, .8f, 1f), Shader.TileMode.CLAMP)
    }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SHADE; alpha = 33 }
    private val under = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line.color; alpha = 33 }
    private val dashes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = tapeDark(line.color, .3f); alpha = 140; strokeWidth = .9f; pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
    }
    private val roll = minOf(4.2f, box.h * .16f)
    private val curl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, roll * 2, 0f, intArrayOf(0x29000000, 0x99ffffff.toInt(), 0x38000000), floatArrayOf(0f, .38f, 1f), Shader.TileMode.CLAMP)
    }

    fun draw(canvas: Canvas) = canvas.withRotation(turn, centre.x, centre.y) { flat(this) }
    private fun flat(canvas: Canvas) {
        canvas.withTranslation(.4f, 1.3f) { drawPath(outline, shadow) }
        canvas.drawPath(outline, fill)
        canvas.withClip(outline) { for ((path, paint) in inks) drawPath(path, paint) }
        canvas.drawPath(outline, shine)
    }

    /** [covered]만큼만 덮는다. 나머지는 자리만 옅게 남아 어디를 가렸는지 보인다 */
    fun draw(canvas: Canvas, covered: Float) = canvas.withRotation(turn, centre.x, centre.y) { flat(this, covered) }
    private fun flat(canvas: Canvas, covered: Float) {
        val right = box.x + box.w
        val bottom = box.y + box.h
        canvas.drawRoundRect(box.x, box.y, right, bottom, 3f, 3f, under)
        canvas.drawRoundRect(box.x, box.y, right, bottom, 3f, 3f, dashes)
        val edge = box.x + box.w * covered
        if (covered > .02f) canvas.withClip(box.x - 2, box.y - 2, edge, bottom + 3) { flat(this) }
        canvas.withTranslation(edge - roll, 0f) {
            drawRoundRect(.5f, box.y + 1, roll * 2 + .5f, bottom + 1.6f, roll * .8f, roll * .8f, shadow)
            drawRoundRect(0f, box.y - .6f, roll * 2, bottom + .6f, roll * .8f, roll * .8f, fill)
            drawRoundRect(0f, box.y - .6f, roll * 2, bottom + .6f, roll * .8f, roll * .8f, curl)
        }
    }
}
