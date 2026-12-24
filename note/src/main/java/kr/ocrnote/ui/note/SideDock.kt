package kr.ocrnote.ui.note

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.ocrnote.ui.softCard
import kr.itda.ui.tap

/** 접은 옆 패널의 손잡이에 보일 것. [time]은 다음 일정 시각이고, [due]면 그 시각이 됐다 */
class SideHint(val empty: Boolean, val time: String? = null, val due: Boolean = false)

/** 옆 패널이 차지한 너비. 접을 때 쓰던 글씨를 그 자리에 두는 데 쓴다 */
internal val LocalSideRoom = compositionLocalOf { 0.dp }

private val Least = 240.dp
internal fun sideWidth(want: Float, screen: Int): Dp = want.dp.coerceIn(Least, maxOf(Least, minOf(440.dp, (screen * .45f).dp)))

/**
 * 오른쪽 옆 패널. 패널을 오른쪽으로 밀거나 가운데 손잡이를 누르면 접히고, 손잡이를 끌면 너비가 바뀐다.
 * 접으면 오른쪽 끝에 얇은 손잡이가 남는다. 움직이는 동안 본문 너비는 그대로 두고 끝났을 때 한 번만 바꾼다.
 */
@Composable
internal fun SideDock(open: Boolean, width: Dp, screen: Int, show: (Boolean) -> Unit, resize: (Float) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, hint: SideHint? = null, tab: Modifier = Modifier, panel: @Composable () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current; val density = LocalDensity.current; val run = rememberCoroutineScope()
    val full = with(density) { width.toPx() }
    // 보이는 너비(px). 손을 따라 움직인다
    val seen = remember { Animatable(if (open && enabled) full else 0f) }
    var held by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(open, enabled, full, held) { if (!held) { val to = if (open && enabled) full else 0f; if (enabled) seen.animateTo(to, tween(200)) else seen.snapTo(0f); asked = null } }
    val most = with(density) { sideWidth(9999f, screen).toPx() }
    fun move(d: Float, wider: Boolean) { held = true; run.launch { seen.snapTo((seen.value - d).coerceIn(0f, if (wider) most else full)) } }
    fun stop(speed: Float, wider: Boolean) {
        val quick = with(density) { 500.dp.toPx() }; val least = with(density) { Least.toPx() }
        when {
            speed > quick || seen.value < (if (wider && open) least * .75f else full * .6f) && speed > -quick -> show(false)
            else -> { if (wider && open) { val w = seen.value.coerceIn(least, most); asked = w; resize(w / density.density) }; show(true) }
        }
        held = false
    }
    val room = if (open && enabled) width else 0.dp
    Box(modifier.clipToBounds()) {
        CompositionLocalProvider(LocalSideRoom provides room) { Box(Modifier.fillMaxSize().padding(end = room)) { content() } }
        val shown by remember { derivedStateOf { seen.value > .5f } }
        if (enabled && (shown || open)) {
            val wide = with(density) { maxOf(full, seen.value, asked ?: 0f).toDp() }
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(wide).offset { IntOffset((wide.toPx() - seen.value).roundToInt(), 0) }.background(p.bg)
                .draggable(rememberDraggableState { move(it, false) }, Orientation.Horizontal, onDragStopped = { stop(it, false) })) {
                panel()
                // 선 위의 손잡이. 누르면 접히고 끌면 너비가 바뀐다
                Box(Modifier.align(Alignment.CenterStart).size(20.dp, 96.dp).pointerInput(full, open) {
                    val pace = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectHorizontalDragGestures({ pace.resetTracking() }, { stop(pace.calculateVelocity().x * .5f, true) }, { held = false }) { c, d -> c.consume(); move(d, true); pace.addPosition(c.uptimeMillis, c.position + androidx.compose.ui.geometry.Offset(-seen.value, 0f)) }
                }.tap { show(false) }.semantics { contentDescription = "옆 패널 접기" }, Alignment.CenterStart) {
                    Box(Modifier.padding(start = 5.dp).size(5.dp, 44.dp).clip(RoundedCornerShape(3.dp)).background(p.mut.copy(alpha = .45f)))
                }
            }
        }
        if (enabled && !open && !shown) {
            val c = if (hint?.due == true) p.sun else p.mut
            Column(tab.align(Alignment.CenterEnd).softCard(12.dp).clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)).background(p.sf)
                .draggable(rememberDraggableState { move(it, false) }, Orientation.Horizontal, onDragStopped = { stop(it, false) })
                .tap { show(true) }.semantics(mergeDescendants = true) { contentDescription = "옆 패널 펴기" + (hint?.time?.let { ", 다음 일정 $it" } ?: "") }
                .heightIn(min = 64.dp).widthIn(min = 26.dp).padding(horizontal = 5.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(Glyph.LEFT, 15.dp, c)
                hint?.time?.let { T(it, 12.sp, color = c, weight = FontWeight.Bold, lines = 1) }
            }
        }
    }
}
