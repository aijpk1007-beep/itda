package kr.ocrnote.ui.note

import kr.ocrnote.core.note.inks
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush as Gradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kr.ocrnote.core.note.Nib
import kr.ocrnote.data.InkTool

/** 시안의 펜 그림. 층마다 채움 종류와 경로를 적었고 촉이 위를 본다. c는 잉크 색, 큰 글자는 재질의 빛이다 */
private enum class PenShape(val layers: String) {
    BALL("G:M18.600 5.500l.7-2.700q.7-1.200 1.400 0l.7 2.700z|S:M18.300 5.500h3.400L25 20H15z|c:M14.500 20h11l1 5h-13z|O:M14.500 20h11l1 5h-13z|B:M13 25h14v55H13z|c:M13 33h14v7H13z|O:M13 33h14v7H13z|q:M13.500 26.500h13M13.500 28.500h13M13.500 30.500h13"),
    FOUNTAIN("G:M20 1.500C22.500 7 26 11.500 25.200 18L23 24h-6l-2.200-6C14 11.500 17.500 7 20 1.500z|q:M20 3v11|n:M21.3 15.2a1.3 1.3 0 1 1 -2.6 0a1.3 1.3 0 1 1 2.6 0z|K:M15.500 23.500h9l1.500 9H14z|G:M13.500 32.500h13v2.500h-13z|c:M12.500 35h15v45h-15z|O:M12.500 35h15v45h-15z"),
    BRUSH("c:M20.800.8C22 7 25.600 11 25.300 17.500q-.3 4-2.300 6.500h-6q-2-2.500-2.300-6.500C14.400 11.500 19.600 8 20.800.8z|O:M20.800.8C22 7 25.600 11 25.300 17.500q-.3 4-2.300 6.500h-6q-2-2.500-2.300-6.500C14.400 11.500 19.600 8 20.800.8z|l:M20.500 7q-1.500 7-2.500 16M21.300 8q1.500 7 .5 15|S:M15.500 23.500h9l1.500 7H14z|K:M13 30.500h14V80H13z|c:M13 34h14v4H13z|O:M13 34h14v4H13z"),
    // 넓고 납작한 그림붓
    PAINT("c:M12.500 18.500L11.600 6q1.200-2.500 2.300-.6 1-2.600 2.300-.5 1.100-2.700 2.300-.3 1.200-2.600 2.400 0 1.100-2.500 2.300.2 1.200-2.200 2.300.2 1.700-1.600 2.900 1L27.500 18.500z|O:M12.500 18.500L11.600 6q1.200-2.500 2.300-.6 1-2.600 2.300-.5 1.100-2.700 2.300-.3 1.200-2.600 2.400 0 1.100-2.500 2.300.2 1.200-2.200 2.300.2 1.700-1.600 2.900 1L27.500 18.500z|l:M14.900 7.500l.5 10M18.300 7l.2 10.500M21.700 7l-.2 10.500M25.100 7.500l-.5 10|S:M12.300 18h15.400l-1.500 8.500H13.800z|q:M12.800 20.500h14.400M13.300 24h13.400|W:M14 26.500h12q0 5.500-2.100 10-1.100 3-1.100 8V80h-5.600V44.500q0-5-1.100-8Q14 32 14 26.500z"),
    PENCIL("W:M18 9.500h4L27 27H13z|c:M20 2l2.200 8q-2.200 1.200-4.400 0z|O:M20 2l2.200 8q-2.200 1.200-4.400 0z|c:M13 27q2.300-3.600 4.600 0 2.400-3.600 4.800 0 2.300-3.600 4.600 0V80H13z|O:M13 27q2.300-3.600 4.600 0 2.400-3.600 4.800 0 2.300-3.600 4.600 0V80H13z|q:M17.600 27.500V80M22.400 27.500V80"),
    HIGHLIGHT("c:M15.500 13.500v-6l9-4.500v10.500z|O.55:M15.500 13.500v-6l9-4.500v10.500z|B:M14.500 13h11l1.500 9H13z|c:M11 24q0-2.500 2.500-2.500h13Q29 21.500 29 24v56H11z|O.8:M11 24q0-2.500 2.500-2.500h13Q29 21.500 29 24v56H11z|w.75:M11 33h18v7H11z"),
    CALLIGRAPHY("S:M14 6.500L26 3l-2 17h-8z|q:M20 9v8|c:M14 6.500L26 3l-.3 2.300L14.300 8.700z|K:M15.500 19.500h9l1.500 7H14z|B:M13 26.500h14V80H13z|c:M13 30.500h14v9H13z|O:M13 30.500h14v9H13z"),
    SIGN("c:M17.700 12V6.500q0-3 2.300-3t2.300 3V12z|O:M17.700 12V6.500q0-3 2.300-3t2.300 3V12z|S:M16.500 11.500h7v5h-7z|B:M16 16.500h8l3 7H13z|c:M12 23.500h16V80H12z|O:M12 23.500h16V80H12z|w.7:M12 30.500h16v2H12z"),
    LASER("c.3:M29 7a9 9 0 1 1 -18 0a9 9 0 1 1 18 0z|c.55:M25.5 7a5.5 5.5 0 1 1 -11 0a5.5 5.5 0 1 1 11 0z|w:M23 7a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z|G:M16.500 9.500h7l1.500 5h-10z|K:M14.500 14.500h11V80h-11z|c:M18 24h4v8h-4z"),
}

private val metals = mapOf(
    'S' to Gradient.horizontalGradient(0f to Color(0xff8e98a4), .3f to Color(0xfff7f9fb), .52f to Color(0xffd5dbe2), .78f to Color(0xffa3acb8), 1f to Color(0xff7d8793), startX = 12f, endX = 28f),
    'W' to Gradient.horizontalGradient(0f to Color(0xffc99f68), .35f to Color(0xfff3d9ae), .65f to Color(0xffe5bf88), 1f to Color(0xffb98b54), startX = 12f, endX = 28f),
    'B' to Gradient.horizontalGradient(0f to Color(0xffc9d0d8), .28f to Color.White, .6f to Color(0xfff3f5f8), 1f to Color(0xffb9c1cb), startX = 12f, endX = 28f),
    'K' to Gradient.horizontalGradient(0f to Color(0xff14171c), .26f to Color(0xff5c6573), .55f to Color(0xff2b313a), 1f to Color(0xff0d0f13), startX = 12f, endX = 28f),
    'G' to Gradient.horizontalGradient(0f to Color(0xffa9782a), .32f to Color(0xffffe9ae), .6f to Color(0xffe2b75a), 1f to Color(0xff99691d), startX = 12f, endX = 28f),
    'O' to Gradient.horizontalGradient(0f to Color.Black.copy(alpha = .26f), .3f to Color.White.copy(alpha = .42f), .55f to Color.White.copy(alpha = 0f), 1f to Color.Black.copy(alpha = .3f), startX = 12f, endX = 28f),
)

private class Layer1(val kind: Char, val alpha: Float, val path: Path)
private fun PenShape.read() = layers.split('|').map { part ->
    val head = part.substringBefore(':')
    Layer1(head[0], head.drop(1).toFloatOrNull() ?: 1f, PathParser().parsePathString(part.substringAfter(':')).toPath())
}
private val drawings by lazy { PenShape.entries.associateWith { it.read() } }

private fun MyPen.shape() = when {
    laser -> PenShape.LASER
    brush.tool == InkTool.HIGHLIGHTER -> PenShape.HIGHLIGHT
    else -> when (brush.nib) {
        Nib.BALL -> PenShape.BALL
        Nib.FOUNTAIN -> PenShape.FOUNTAIN
        Nib.BRUSH -> PenShape.BRUSH
        Nib.PAINT -> PenShape.PAINT
        Nib.PENCIL -> PenShape.PENCIL
        Nib.CALLIGRAPHY -> PenShape.CALLIGRAPHY
        Nib.SIGN -> PenShape.SIGN
        Nib.MARKER, Nib.HIGHLIGHT -> PenShape.HIGHLIGHT
    }
}

/** 필통에서 위로 솟은 펜. 가리개는 두루마리 테이프다 */
@Composable
internal fun PenPicture(pen: MyPen, color: Color, width: Dp = 36.dp, height: Dp = 54.dp) {
    val layers = remember(pen.shape()) { drawings.getValue(pen.shape()) }
    val tape = remember(pen.brush.cover, color) { pen.brush.cover.inks(kr.ocrnote.core.note.PaperBox(0f, 10f, 40f, 34f)).map { layer ->
        Path().apply { for (s in layer.shapes) { s.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() } } to
            (if (layer.dark) Color(tapeDark(color.toArgb())) else Color.White).copy(alpha = layer.alpha)
    } }
    Canvas(Modifier.size(width, height)) {
        val u = size.width / 32f
        if (!pen.laser && pen.brush.tool == InkTool.TAPE) return@Canvas roll(color, tape)
        clipRect {
            scale(u, Offset.Zero) {
                translate(-4f) {
                    for (l in layers) when (l.kind) {
                        'c' -> drawPath(l.path, color, l.alpha)
                        'q' -> drawPath(l.path, Color.Black.copy(alpha = .2f), style = Stroke(.7f))
                        'l' -> drawPath(l.path, Color.White.copy(alpha = .35f), style = Stroke(.7f))
                        'w' -> drawPath(l.path, Color.White, l.alpha)
                        'n' -> drawPath(l.path, Color(0xff5d4012), l.alpha)
                        else -> drawPath(l.path, metals.getValue(l.kind), l.alpha)
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.roll(color: Color, inks: List<Pair<Path, Color>>) {
    val u = size.width / 40f
    scale(u, Offset.Zero) {
        // 풀려 나온 테이프, 두루마리, 안쪽 심
        val tail = Path().apply { moveTo(19f, 33f); lineTo(36f, 33f); lineTo(37.5f, 35.2f); lineTo(36f, 37.4f); lineTo(37.500f, 39.600f); lineTo(36f, 41.8f); lineTo(19f, 41.8f); close() }
        val round = Path().apply { addOval(androidx.compose.ui.geometry.Rect(4f, 12f, 34f, 42f)) }
        for (part in listOf(tail, round)) {
            drawPath(part, color)
            clipPath(part) { for ((path, ink) in inks) drawPath(path, ink) }
        }
        drawCircle(Color.White.copy(alpha = .28f), 12.4f, Offset(19f, 27f), style = Stroke(1.2f))
        drawCircle(Color.Black.copy(alpha = .1f), 15f, Offset(19f, 27f), style = Stroke(.8f))
        drawCircle(Color(0xffd8c4a5), 7.6f, Offset(19f, 27f))
        drawCircle(Color(0xfffffdf7), 5.6f, Offset(19f, 27f))
        drawCircle(Color.Black.copy(alpha = .14f), 5.6f, Offset(19f, 27f), style = Stroke(.7f))
    }
}
