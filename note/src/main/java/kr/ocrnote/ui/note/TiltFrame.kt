package kr.ocrnote.ui.note

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.ocrnote.core.note.KNOB_GAP
import kr.ocrnote.core.note.Notch
import kr.ocrnote.core.note.PageScale
import kr.ocrnote.core.note.Tilt
import kr.ocrnote.data.Page
import kr.ocrnote.ui.PaperColors
import kotlin.math.roundToInt

/** 고른 그림의 테두리와 손잡이. 돌리는 동안에는 각도가, 90도마다 기준선이 보인다 */
@Composable
internal fun BoxScope.TiltFrame(t: Tilt, page: Page, scale: PageScale, turning: Notch?) {
    val p = LocalPalette.current
    fun at(q: kr.ocrnote.core.note.InkPoint) = Offset(scale.screen(q.x), scale.screen(q.y))
    val turn = remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString("M19 12a7 7 0 1 1-2.200-5.100M17.500 3v4.200h-4.200").toPath() }
    Canvas(Modifier.matchParentSize().semantics { contentDescription = "그림 테두리" }) {
        val c = PaperColors.selection; val l = t.corners().map(::at); val mid = at(t.center)
        if (turning?.firm == true) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            drawLine(c, Offset(0f, mid.y), Offset(size.width, mid.y), 1.2.dp.toPx(), pathEffect = dash)
            drawLine(c, Offset(mid.x, 0f), Offset(mid.x, size.height), 1.2.dp.toPx(), pathEffect = dash)
        }
        drawPath(Path().apply { moveTo(l[0].x, l[0].y); l.drop(1).forEach { lineTo(it.x, it.y) }; close() }, c, style = Outline(1.6.dp.toPx()))
        for ((i, s) in t.sides().withIndex()) { val a = l[i]; val b = l[(i + 1) % 4]; if ((a - b).getDistance() <= kr.ocrnote.core.note.SIDE_LEAST.dp.toPx()) continue
            val m = at(s); val d = (b - a) / (a - b).getDistance() * 11.dp.toPx(); drawLine(c, m - d, m + d, 9.dp.toPx(), StrokeCap.Round); drawLine(PaperColors.sheet, m - d, m + d, 5.dp.toPx(), StrokeCap.Round) }
        for (q in l) { drawCircle(c, 7.dp.toPx(), q); drawCircle(PaperColors.sheet, 5.dp.toPx(), q) }
        // 돌리는 손잡이
        val k = at(t.knob(scale.points(KNOB_GAP.dp.toPx()), page.width, page.height)); val r = 13.dp.toPx()
        val edge = listOf((l[2] + l[3]) / 2f, (l[0] + l[1]) / 2f).minBy { (it - k).getDistance() }
        drawLine(c, edge, k, 1.6.dp.toPx())
        drawCircle(c, r + 1.4.dp.toPx(), k); drawCircle(PaperColors.sheet, r, k)
        val w = 17.dp.toPx() / 24f
        translate(k.x - 12 * w, k.y - 12 * w) { scale(w, Offset.Zero) { drawPath(turn, c, style = Outline(2f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) } }
    }
    if (turning != null) {
        val a = turning.angle.roundToInt(); val say = "${if (a > 180) a - 360 else a}°"
        Box(Modifier.layout { m, _ -> val it = m.measure(androidx.compose.ui.unit.Constraints()); val c = at(t.center); layout(0, 0) { it.place((c.x - it.width / 2).roundToInt(), (c.y - it.height / 2).roundToInt()) } }
            .background(if (turning.held) p.note else p.ink.copy(alpha = .86f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 4.dp), Alignment.Center) { T(say, 17.sp, color = if (turning.held) p.onAccent else p.bg, weight = FontWeight.Bold) }
    }
}
