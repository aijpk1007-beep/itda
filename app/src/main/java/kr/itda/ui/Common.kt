package kr.itda.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** 도구 아이콘. 시안과 같은 24 칸의 선 그림이다 */
enum class Glyph(val d: String, val dot: String? = null) {
    TAG("M4 12.5V5.5A1.5 1.5 0 0 1 5.5 4h7L20 11.5 12.5 19z", "M8.5 8.5h.01"),
    CLOCK("M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0M12 7v5l3.5 2"),
    CALENDAR("M4 8.5A3 3 0 0 1 7 5.5H17A3 3 0 0 1 20 8.5V17A3 3 0 0 1 17 20H7A3 3 0 0 1 4 17ZM4 10h16M8.5 3.5v4M15.5 3.5v4"),
    CLOSE("M6.5 6.5l11 11M17.5 6.5l-11 11"), OK("M5 12.5l4.5 4.5L19 7.5"), ADD("M12 5v14M5 12h14"),
    LEFT("M15 5l-7 7 7 7"), RIGHT("M9 5l7 7-7 7"), DOWN("M5 9l7 7 7-7"),
    TRASH("M4.5 7h15M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13M10 11v5M14 11v5"),
    GEAR("M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0M12 3.5v2.5M12 18v2.5M3.5 12H6M18 12h2.5M6 6l1.8 1.8M16.2 16.2L18 18M18 6l-1.8 1.8M7.8 16.2L6 18"),
    WRENCH("M14.5 6.5a4 4 0 0 1 5-1.2l-2.7 2.7 1.6 1.7 2.6-2.6a4.2 4.2 0 0 1-5.7 5.2L8.8 19a2.2 2.2 0 0 1-3.1-3.1l6.6-6.6a4 4 0 0 1 2.2-2.8z"),
    CUP("M4 11h16a8 8 0 0 1-5 7.4V20H9v-1.6A8 8 0 0 1 4 11zM9 7.5c0-1.5 1.5-1.5 1.5-3M13.5 7.5c0-1.5 1.5-1.5 1.5-3"),
    PEOPLE("M12 9a3 3 0 1 1-6 0a3 3 0 1 1 6 0M3.5 19c.3-3.3 2.400-5 5.5-5s5.2 1.7 5.5 5M15.5 6.3a3 3 0 0 1 0 5.4M17.500 14.500c1.900 .7 2.900 2.200 3 4.500"),
    TIE("M9.5 14.5l5-5M10.500 6.800l1.700-1.700a4.500 4.500 0 0 1 6.400 6.400l-1.700 1.700M13.500 17.200l-1.700 1.700a4.500 4.500 0 0 1 -6.400-6.400l1.700-1.700"),
    GRIP("M5 9.5h14M5 14.5h14"), FLOW("M8 6.500a2 2 0 1 1-4 0a2 2 0 1 1 4 0M8 17.500a2 2 0 1 1-4 0a2 2 0 1 1 4 0M6 8.500v7M12 6.500h8M12 17.500h8"),
    BOOK("M12 6.500C10 5 7 4.700 4 5v13c3 -.3 6 0 8 1.500 2 -1.500 5 -1.800 8 -1.500V5c-3 -.3 -6 0 -8 1.500zM12 6.500v13"),
}

@Composable
fun Icon(g: Glyph, size: Dp = 22.dp, color: Color = LocalContentColor.current, width: Float = 1.8f) {
    val path = remember(g) { PathParser().parsePathString(g.d).toPath() }
    val dot = remember(g) { g.dot?.let { PathParser().parsePathString(it).toPath() } }
    Box(Modifier.size(size).drawBehind {
        scale(this.size.width / 24f, androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            dot?.let { drawPath(it, color, style = Stroke(3f, cap = StrokeCap.Round)) }
        }
    })
}

/** 글자. 한글은 낱말 단위로 줄을 바꾼다 */
@Composable
fun T(
    text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink, weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Start, height: TextUnit = 1.35.em, tight: Boolean = false, strike: Boolean = false,
) = Text(
    text, modifier, color, size, null, weight, null, if (tight) (-.03).em else TextUnit.Unspecified,
    if (strike) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, align, height, TextOverflow.Ellipsis, true, lines,
    style = TextStyle(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase), fontFeatureSettings = "tnum"),
)

/** 손으로 쓴 듯한 글자. 메모에만 쓴다 */
val Hand = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(kr.itda.R.font.nanum_pen))

@Composable
fun HandText(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color, size, fontFamily = Hand, lineHeight = 1.15.em, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** 좁은 칸에서도 한글을 낱말 가운데에서 끊지 않게 글자 사이를 붙인다. 낱말이 칸보다 길 때만 끊긴다 */
fun keepWords(text: String): String = buildString {
    text.forEachIndexed { i, c -> if (i > 0 && !c.isWhitespace() && !text[i - 1].isWhitespace()) append('\u2060'); append(c) }
}

/** 물결 없이 누르는 영역 */
@Composable
fun Modifier.tap(label: String? = null, role: Role = Role.Button, onClick: () -> Unit): Modifier =
    clickable(remember { MutableInteractionSource() }, null, true, label, role, onClick)

/** 뒤로 눌림이 새지 않게 막는다. 창 안의 것들은 따로따로 읽힌다 */
fun Modifier.hold(): Modifier = pointerInput(Unit) { detectTapGestures { } }

@Composable
fun IconTap(g: Glyph, label: String, modifier: Modifier = Modifier, size: Dp = 22.dp, box: Dp = 48.dp, color: Color = LocalPalette.current.ink, onClick: () -> Unit) =
    Box(modifier.size(box).tap(onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(g, size, color) }

/** 화면을 바꾸는 토글. 알약 모양이고 고른 쪽을 지금 탭의 색으로 채운다 */
@Composable
fun <X> Pill(items: List<Pair<X, String>>, value: X, accent: Color, modifier: Modifier = Modifier, pad: Dp = 13.dp, onPick: (X) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.height(48.dp).clip(CircleShape).background(p.sf).border(1.5.dp, accent.copy(alpha = .45f), CircleShape).padding(3.dp).selectableGroup()) {
        items.forEach { (k, t) ->
            val on = k == value
            val fill by animateColorAsState(if (on) accent else Color.Transparent, tween(200), label = "pill")
            Box(Modifier.height(42.dp).widthIn(min = 42.dp).clip(CircleShape).background(fill).selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onPick(k) }.padding(horizontal = pad), Alignment.Center) {
                T(t, 14.sp, color = if (on) p.onAccent else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

/** 설정과 거르기의 회색 칸 */
@Composable
fun <X> Segments(items: List<Pair<X, String>>, value: X?, modifier: Modifier = Modifier, fill: Boolean = false, onPick: (X) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.clip(RoundedCornerShape(13.dp)).background(p.s2).padding(3.dp).selectableGroup()) {
        items.forEach { (k, t) ->
            val on = k == value
            Box((if (fill) Modifier.weight(1f) else Modifier).height(42.dp).widthIn(min = 46.dp).clip(RoundedCornerShape(10.dp)).background(if (on) p.sf else Color.Transparent).selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onPick(k) }.padding(horizontal = 12.dp), Alignment.Center) {
                T(t, 14.sp, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

/** 아래에서 올라오는 창. 손잡이를 끌어 내리거나 바깥을 누르면 닫힌다 */
@Composable
fun BoxScope.BottomSheet(open: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    AnimatedVisibility(open, Modifier.matchParentSize(), fadeIn(tween(200)), fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기", onClick = onClose))
    }
    AnimatedVisibility(open, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(300, easing = Ease)) { it }, slideOutVertically(tween(240, easing = Ease)) { it }) {
        var drag by remember { mutableFloatStateOf(0f) }
        BoxWithConstraints(contentAlignment = Alignment.BottomCenter) {
            val far = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.toPx() }
            Column(
                Modifier.offset { IntOffset(0, drag.roundToInt()) }.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxHeight * .88f)
                    .shadow(16.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(p.bg).hold().padding(horizontal = 18.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(28.dp).draggable(rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) }, Orientation.Vertical, onDragStopped = { if (drag > far) onClose() else drag = 0f }),
                    Alignment.Center,
                ) { Box(Modifier.size(42.dp, 5.dp).clip(CircleShape).background(p.mut.copy(alpha = .45f))) }
                content()
            }
        }
    }
}
