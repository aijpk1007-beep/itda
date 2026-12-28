package kr.ocrnote.ui.note

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import kr.itda.ui.pulls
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
fun sideWidth(want: Float, screen: Int): Dp = want.dp.coerceIn(Least, maxOf(Least, minOf(440.dp, (screen * .45f).dp)))

/**
 * 옆 패널. 앱의 모든 옆 패널이 이것이거나 이 움직임을 따른다. [left]면 왼쪽에 선다. 패널을 바깥으로 밀거나 가운데 손잡이를 누르면 접히고, 손잡이를 끌면 너비가 바뀐다.
 * 접으면 그쪽 끝에 얇은 손잡이가 남는다. 움직이는 동안 본문 너비는 그대로 두고 끝났을 때 한 번만 바꾼다.
 */
@Composable
fun SideDock(open: Boolean, width: Dp, screen: Int, show: (Boolean) -> Unit, resize: (Float) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, hint: SideHint? = null, tab: Modifier = Modifier, left: Boolean = false, name: String = "옆 패널", panel: @Composable () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current; val density = LocalDensity.current; val run = rememberCoroutineScope()
    val full = with(density) { width.toPx() }
    // 보이는 너비(px). 손을 따라 움직인다
    val seen = remember { Animatable(if (open && enabled) full else 0f) }
    var held by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(open, enabled, full, held) { if (!held) { val to = if (open && enabled) full else 0f; if (enabled) seen.animateTo(to, tween(200)) else seen.snapTo(0f); asked = null } }
    val most = with(density) { sideWidth(9999f, screen).toPx() }
    val way = if (left) -1 else 1
    fun move(d: Float, wider: Boolean) { held = true; run.launch { seen.snapTo((seen.value - d * way).coerceIn(0f, if (wider) most else full)) } }
    fun stop(pace: Float, wider: Boolean) {
        val speed = pace * way
        val quick = with(density) { 500.dp.toPx() }; val least = with(density) { Least.toPx() }
        when {
            speed > quick || seen.value < (if (wider && open) least * .75f else full * .6f) && speed > -quick -> show(false)
            else -> { if (wider && open) { val w = seen.value.coerceIn(least, most); asked = w; resize(w / density.density) }; show(true) }
        }
        held = false
    }
    val room = if (open && enabled) width else 0.dp
    Box(modifier.clipToBounds()) {
        CompositionLocalProvider(LocalSideRoom provides if (left) LocalSideRoom.current else room) { Box(Modifier.fillMaxSize().padding(start = if (left) room else 0.dp, end = if (left) 0.dp else room)) { content() } }
        val shown by remember { derivedStateOf { seen.value > .5f } }
        if (enabled && (shown || open)) {
            val wide = with(density) { maxOf(full, seen.value, asked ?: 0f).toDp() }
            Box(Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).fillMaxHeight().width(wide).offset { IntOffset((wide.toPx() - seen.value).roundToInt() * way, 0) }.background(p.bg)
                .pulls(false, stop = { stop(it, false) }) { move(it, false) }) {
                panel()
                // 선 위의 손잡이. 누르면 접히고 끌면 너비가 바뀐다
                Box(Modifier.align(if (left) Alignment.CenterEnd else Alignment.CenterStart).size(20.dp, 96.dp).pointerInput(full, open) {
                    val pace = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectHorizontalDragGestures({ pace.resetTracking() }, { stop(pace.calculateVelocity().x * .5f, true) }, { held = false }) { c, d -> c.consume(); move(d, true); pace.addPosition(c.uptimeMillis, c.position + androidx.compose.ui.geometry.Offset(-seen.value * way, 0f)) }
                }.tap { show(false) }.semantics { contentDescription = "$name 접기" }, if (left) Alignment.CenterEnd else Alignment.CenterStart) {
                    Box(Modifier.padding(horizontal = 5.dp).size(5.dp, 44.dp).clip(RoundedCornerShape(3.dp)).background(p.mut.copy(alpha = .45f)))
                }
            }
        }
        if (enabled && !open && !shown) {
SideTab(left, "$name 펴기", tab.align(if (left) Alignment.CenterStart else Alignment.CenterEnd), hint, { stop(it, false) }, { move(it, false) }) { show(true) }
        }
    }
}

/** 접은 패널이 남기는 얇은 손잡이. 누르거나 당기면 펴진다 */
@Composable
fun SideTab(left: Boolean, label: String, modifier: Modifier = Modifier, hint: SideHint? = null, stop: (Float) -> Unit = {}, move: (Float) -> Unit = {}, open: () -> Unit) {
    val p = LocalPalette.current; val c = if (hint?.due == true) p.sun else p.mut; val shape = if (left) RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp) else RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
    Column(modifier.softCard(12.dp).clip(shape).background(p.sf)
        .pulls(false, stop = stop, move = move)
        .tap(onClick = open).semantics(mergeDescendants = true) { contentDescription = label + (hint?.time?.let { ", 다음 일정 $it" } ?: "") }
        .heightIn(min = 64.dp).widthIn(min = 26.dp).padding(horizontal = 5.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(if (left) Glyph.RIGHT else Glyph.LEFT, 15.dp, c)
        hint?.time?.let { T(it, 12.sp, color = c, weight = FontWeight.Bold, lines = 1) }
    }
}
