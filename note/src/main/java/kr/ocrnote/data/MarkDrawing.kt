package kr.ocrnote.data

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kr.ocrnote.core.note.around

/** 형광펜 여덟 색. 앞의 넷은 예전부터 있던 차례다 */
internal val MARK_FILL = intArrayOf(0xffffd94d.toInt(), 0xff8fdca0.toInt(), 0xffff9fb2.toInt(), 0xff8fc1ff.toInt(), 0xffffb870.toInt(), 0xffcbb0f7.toInt(), 0xff83dcd6.toInt(), 0xffc9ced6.toInt())
/** 같은 색의 밑줄. 흰 종이에서 보이게 진하다 */
internal val MARK_LINE = intArrayOf(0xffc99700.toInt(), 0xff1f8a5c.toInt(), 0xffc23a3a.toInt(), 0xff2f62c4.toInt(), 0xffc4690e.toInt(), 0xff7a4fc0.toInt(), 0xff0f827b.toInt(), 0xff5d6673.toInt())
internal val MARK_NAMES = listOf("노랑", "초록", "분홍", "파랑", "주황", "보라", "청록", "회색")
internal const val MARK_BOX = 0xffc99700.toInt()

/** 진하기. 흰 종이에 고른 색을 얼마나 섞는지다 */
internal enum class Strength(val label: String, val mix: Float) { LIGHT("옅게", .45f), MIDDLE("보통", .7f), STRONG("진하게", 1f) }

/**
 * 표시의 tint에는 색과 진하기를 함께 담는다.
 * 0..7은 여덟 색이고 거기에 16을 더할 때마다 옅게, 보통, 진하게다(0은 진하기가 없던 때의 것이라 보통). 음수는 직접 만든 색이고 알파 자리에 진하기를 둔다.
 */
internal object Tint {
    fun of(color: Int, strength: Strength): Int = if (color in 0..7) color + 16 * (strength.ordinal + 1) else (color and 0xffffff) or ((0x81 + strength.ordinal) shl 24)
    /** 0..7, 또는 직접 만든 색(ARGB) */
    fun color(tint: Int): Int = if (tint < 0) tint or 0xff000000.toInt() else tint % 16 % 8
    fun strength(tint: Int): Strength = Strength.entries.getOrElse(if (tint < 0) (tint ushr 24) - 0x81 else tint / 16 - 1) { Strength.MIDDLE }
    fun base(color: Int): Int = if (color < 0) color else MARK_FILL[color.coerceIn(0, 7)]
    /** 흰 종이 위에 보이는 색 */
    fun fill(tint: Int): Int = base(color(tint)).let { c -> val k = strength(tint).mix; val f = { v: Int -> (255 - (255 - v) * k).toInt() }; Color.rgb(f(Color.red(c)), f(Color.green(c)), f(Color.blue(c))) }
    fun line(tint: Int): Int = color(tint).let { c -> if (c >= 0) MARK_LINE[c] else Color.rgb((Color.red(c) * .6f).toInt(), (Color.green(c) * .6f).toInt(), (Color.blue(c) * .6f).toInt()) }
    /** 자유롭게 칠하는 형광펜 획은 41%로 비쳐 보인다. 비친 뒤에 [fill]과 같아 보이는 색을 준다 */
    fun ink(tint: Int): Int = fill(tint).let { c -> val f = { v: Int -> (255 - (255 - v) * 255 / 105).coerceIn(0, 255) }; Color.rgb(f(Color.red(c)), f(Color.green(c)), f(Color.blue(c))) }
}
/** Viewer에서 자유롭게 그은 형광펜. 굵기가 고르고, 겹쳐도 어두워지지 않는다. 저장 구조를 바꾸지 않고 이 안정화 값으로 알아본다 */
internal const val FLAT_MARK = 31
internal val Stroke.flatMark get() = tool == InkTool.HIGHLIGHTER && points.nib == null && points.smoothing == FLAT_MARK
/** 41%로 비친 뒤에 흰 종이에서 보이는 색 */
internal fun flatColor(ink: Int): Int { val f = { v: Int -> 255 - (255 - v) * 105 / 255 }; return Color.rgb(f(Color.red(ink)), f(Color.green(ink)), f(Color.blue(ink))) }

/** 옆줄과 색 띠에서 보이는 색 */
internal val Highlight.color get() = if (style == MarkStyle.BOX) 0xffe0b429.toInt() else Tint.base(Tint.color(tint))

/** 쪽 너비 360을 기준으로 잡은 굵기를 실제 쪽에 맞춘다 */
internal val Page.unit get() = (width - rightMargin) / 360f

/** 메모 쪽지가 놓이는 자리(왼쪽 위와 한 변) */
internal fun Highlight.memoSpot(page: Page): RectF {
    val b = boxes.around(); val u = page.unit
    // 이어지는 글자를 가리지 않게 같은 줄의 오른쪽 여백에 둔다
    val x = page.width - 24 * u
    return RectF(x, b.y - u, x + 18 * u, b.y + 19 * u)
}

/** 쪽 좌표의 화폭에 표시를 그린다. 화면과 내보내기가 함께 쓴다 */
internal fun Canvas.drawMarks(page: Page, marks: List<Highlight>) {
    val u = page.unit
    // 겹쳐 칠해도 어두워지지 않고 글자는 그대로 비친다
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DARKEN) }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    for (m in marks) {
        when (m.style) {
            MarkStyle.FILL -> { fill.color = Tint.fill(m.tint); for (b in m.boxes) drawRoundRect(RectF(b.x - u, b.y, b.x + b.w + u, b.y + b.h), 2 * u, 2 * u, fill) }
            MarkStyle.LINE -> { line.color = Tint.line(m.tint); line.strokeWidth = 2 * u; for (b in m.boxes) drawLine(b.x, b.y + b.h + u, b.x + b.w, b.y + b.h + u, line) }
            MarkStyle.BOX -> { line.color = MARK_BOX; line.strokeWidth = 1.6f * u; for (b in m.boxes) drawRoundRect(RectF(b.x, b.y, b.x + b.w, b.y + b.h), 5 * u, 5 * u, line) }
        }
        if (m.memo.isNotEmpty() && m.boxes.isNotEmpty()) {
            val r = m.memoSpot(page)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 226, 122) }
            drawRoundRect(r, 2.5f * u, 2.5f * u, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = .8f * u; p.color = Color.rgb(201, 162, 39); drawRoundRect(r, 2.5f * u, 2.5f * u, p)
            p.strokeWidth = 1.3f * u; p.strokeCap = Paint.Cap.ROUND; p.color = Color.rgb(138, 106, 0)
            for ((y, w) in listOf(6f to 10f, 10f to 10f, 14f to 5f)) drawLine(r.left + 4 * u, r.top + y * u, r.left + (4 + w) * u, r.top + y * u, p)
        }
    }
}
