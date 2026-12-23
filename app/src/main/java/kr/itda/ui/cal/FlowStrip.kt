package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.StepKind
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

/** 시간표에서 flow 한 줄이 차지하는 가장 낮은 높이 */
const val STEP_HEIGHT = 31f

/**
 * 하루 시간표의 일정 옆. 일정 칸에서 선이 갈라져 할 순서로 이어지고 그 옆에 이음이 붙는다.
 * 네 줄이 한 칸이다. 같은 flow는 점선 화살표로 다음 칸에 이어지고, 다른 flow는 일정 칸에서 새 선이 나온다.
 */
@Composable
fun FlowStrip(s: CalState, e: Event, tiesOnly: Boolean, height: Dp, modifier: Modifier) {
    val p = LocalPalette.current; val ties = s.ties(Target(e.id))
    val all = if (tiesOnly && ties.isNotEmpty()) emptyList() else e.steps
    val measure = rememberTextMeasurer(); val density = LocalDensity.current
    val base = androidx.compose.material3.LocalTextStyle.current
    val at = Flow.places(all)
    val gap = if (all.isEmpty()) 0f else minOf(height.value / Flow.rows(all), 38f)
    fun y(i: Int) = gap * (at[i].row + .5f)
    // 칸은 자기 글 길이만큼만 넓다
    val left = remember(all, density) {
        fun w(i: Int) = with(density) { measure.measure(all[i].text, base.copy(fontSize = 13.5.sp)).size.width.toDp().value }
        val out = mutableListOf(0f)
        for (c in 0..(at.lastOrNull()?.column ?: -1)) {
            val mine = all.indices.filter { at[it].column == c }; val last = mine.last()
            val joins = last < all.lastIndex && !Flow.splits(all, last + 1); val x = mine.maxOf(::w)
            out += out.last() + minOf(230f, if (joins) maxOf(x + 80, w(last) + 97) else x + 66)
        }
        out.toList()
    }
    Box(modifier.height(height).clipToBounds().horizontalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (all.isNotEmpty()) Box(Modifier.size(left.last().dp, height).drawBehind {
                scale(density.density, density.density, Offset.Zero) {
                    val thin = Stroke(1.8f, cap = StrokeCap.Round)
                    var fresh = 0
                    for (c in 0..at.last().column) {
                        val mine = all.indices.filter { at[it].column == c }; val i = mine.first(); val many = mine.size > 1
                        val t = 12 + left[c]; val z = 25 + left[c]; val a = y(i); val b = y(mine.last())
                        if (c > 0 && !Flow.splits(all, i)) {
                            val from = y(i - 1); val end = t - 10; val turn = end - 17
                            drawPath(Path().apply {
                                moveTo(47 + left[c - 1], from); lineTo(turn - 8, from); quadraticTo(turn, from, turn, from - 8)
                                lineTo(turn, a + 8); quadraticTo(turn, a, turn + 8, a); lineTo(end - 9, a)
                            }, p.twig, style = Stroke(2.6f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(.1f, 5.5f))))
                            drawPath(Path().apply { moveTo(end - 5, a - 3.5f); lineTo(end + 1, a); lineTo(end - 5, a + 3.5f); close() }, p.twig)
                            drawPath(Path().apply {
                                moveTo(end, a); lineTo(z, a)
                                if (many) { moveTo(t - 5, a); quadraticTo(t + 2, a, t + 2, a + 7); lineTo(t + 2, b - 7); quadraticTo(t + 2, b, t + 9, b); lineTo(z, b) }
                                mine.drop(1).dropLast(1).forEach { moveTo(t + 2, y(it)); lineTo(z, y(it)) }
                            }, p.twig, style = thin)
                        } else {
                            val high = if (c > 0) y(0) - gap / 2 + 2 + 3 * fresh++ else a
                            drawPath(Path().apply {
                                moveTo(0f, high)
                                if (many || c > 0) { lineTo(t - 7, high); quadraticTo(t, high, t, high + 7); lineTo(t, b - 7); quadraticTo(t, b, t + 7, b) }
                                lineTo(z, if (many || c > 0) b else high)
                                mine.dropLast(1).forEachIndexed { k, v -> moveTo(if (k > 0 || c > 0) t else t - 7, y(v)); lineTo(z, y(v)) }
                            }, p.twig, style = thin)
                        }
                    }
                }
            }) {
                all.forEachIndexed { i, st ->
                    val joins = i < all.lastIndex && at[i + 1].column > at[i].column && !Flow.splits(all, i + 1)
                    val room = left[at[i].column + 1] - left[at[i].column] - if (joins) 44 else 32
                    Row(
                        Modifier.offset((28 + left[at[i].column]).dp, (y(i) - gap / 2).dp).height(gap.dp).widthIn(max = room.dp).drawBehind { val h = 11.dp.toPx(); drawRect(p.bg, Offset(0f, size.height / 2 - h), androidx.compose.ui.geometry.Size(size.width, h * 2)) }
                            .then(if (st.kind == StepKind.DOT) Modifier else Modifier.tap { s.toggleStep(e, i) })
                            .semantics(mergeDescendants = true) { contentDescription = st.text + if (st.done) ", 했음" else "" },
                        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
                    ) {
                        val shape = if (st.kind == StepKind.CHECK) RoundedCornerShape(5.dp) else CircleShape
                        Box(Modifier.size(18.dp).background(p.bg, shape), Alignment.Center) {
                            if (st.kind == StepKind.DOT) Box(Modifier.size(7.dp).clip(CircleShape).background(p.mut))
                            else if (st.done) Box(Modifier.size(18.dp).clip(shape).background(p.cal), Alignment.Center) { Icon(Glyph.OK, 13.dp, p.bg, 2.6f) }
                            else Box(Modifier.size(18.dp).border(1.7.dp, p.mut, shape), Alignment.Center) { if (st.kind == StepKind.NUMBER) T("${Flow.number(all, i)}", 12.sp, weight = FontWeight.Bold, lines = 1, tight = true) }
                        }
                        androidx.compose.material3.Text(st.text, Modifier.padding(end = 5.dp), if (st.done) p.mut else p.ink, 13.5.sp, textDecoration = if (st.done) TextDecoration.LineThrough else null, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
            // 이음은 일정 칸이 커지면 함께 커지지만 너무 커지지는 않는다
            val h = (height - 8.dp).coerceIn(34.dp, 110.dp)
            Row(Modifier.padding(start = if (all.isEmpty()) 8.dp else 0.dp, end = 12.dp), Arrangement.spacedBy(8.dp)) {
                val open = tieOpener(s)
                ties.forEach { m -> TieCard(m, Modifier.size((h * 1.35f).coerceIn(78.dp, 140.dp), h).tap { open(m) }.semantics { contentDescription = "${m.title} 열기" }) }
            }
        }
    }
}
