package kr.ocrnote.data

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kr.ocrnote.core.note.around

/** 형광펜 네 색: 노랑, 초록, 분홍, 파랑 */
internal val MARK_FILL = intArrayOf(0xffffd94d.toInt(), 0xff8fdca0.toInt(), 0xffff9fb2.toInt(), 0xff8fc1ff.toInt())
/** 같은 색의 밑줄. 흰 종이에서 보이게 진하다 */
internal val MARK_LINE = intArrayOf(0xffc99700.toInt(), 0xff1f8a5c.toInt(), 0xffc23a3a.toInt(), 0xff2f62c4.toInt())
internal val MARK_NAMES = listOf("노랑", "초록", "분홍", "파랑")
internal const val MARK_BOX = 0xffc99700.toInt()
/** 옆줄과 색 띠에서 보이는 색 */
internal val Highlight.color get() = if (style == MarkStyle.BOX) 0xffe0b429.toInt() else MARK_FILL[tint.coerceIn(0, 3)]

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
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    for (m in marks) {
        val tint = m.tint.coerceIn(0, 3)
        when (m.style) {
            MarkStyle.FILL -> { fill.color = MARK_FILL[tint]; fill.alpha = 217; for (b in m.boxes) drawRoundRect(RectF(b.x - u, b.y, b.x + b.w + u, b.y + b.h), 2 * u, 2 * u, fill) }
            MarkStyle.LINE -> { line.color = MARK_LINE[tint]; line.strokeWidth = 2 * u; for (b in m.boxes) drawLine(b.x, b.y + b.h + u, b.x + b.w, b.y + b.h + u, line) }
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
