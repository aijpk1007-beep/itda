package kr.ocrnote.ui.note

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

/** 펜 줄의 묶음. 차례는 사용자가 바꾼다 */
internal enum class StripPart(val label: String) { PENS("내 펜"), INK("색과 굵기"), EDIT("고치기"), HELP("글씨 돕기"), PAGE("쪽") }

/** 옆으로 밀어 보는 줄의 상태. 묶음이 어디 있는지 기억해 이름을 누르면 그리로 간다 */
internal class StripState(val scroll: ScrollState) {
    internal val spots = mutableStateMapOf<Any, IntRange>()
    fun at(keys: List<Any>): Any? {
        if (scroll.maxValue in 1 until Int.MAX_VALUE && scroll.value >= scroll.maxValue - 4) return keys.lastOrNull { it in spots }
        return keys.firstOrNull { k -> spots[k]?.let { it.last - scroll.value > scroll.viewportSize / 4 } == true } ?: keys.lastOrNull()
    }
    suspend fun go(key: Any) { spots[key]?.let { scroll.animateScrollTo(it.first.coerceIn(0, scroll.maxValue)) } }
}
@Composable
internal fun rememberStrip(): StripState { val s = rememberScrollState(); return remember(s) { StripState(s) } }

/** 묶음 사이에 줄을 긋고, 옆으로 밀거나 끝의 화살표로 넘기는 줄 */
@Composable
internal fun Strip(state: StripState, groups: List<Pair<Any, @Composable () -> Unit>>, modifier: Modifier = Modifier, high: Dp = 60.dp, tint: Color = LocalPalette.current.note, ground: Color = MaterialTheme.colorScheme.background) {
    val p = LocalPalette.current; val scope = rememberCoroutineScope(); val scroll = state.scroll
    Box(modifier.height(high)) {
        Row(Modifier.fillMaxHeight().horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
            groups.forEachIndexed { i, (name, body) -> key(name) {
                Row(Modifier.fillMaxHeight().onPlaced { c -> val x = c.positionInParent().x.toInt(); state.spots[name] = x..x + c.size.width }, verticalAlignment = Alignment.CenterVertically) {
                    if (i > 0) Box(Modifier.padding(horizontal = 7.dp).size(1.5.dp, high - 28.dp).background(p.ln))
                    body()
                }
            } }
        }
        @Composable
        fun BoxScope.arrow(next: Boolean) = Box(Modifier.align(if (next) Alignment.CenterEnd else Alignment.CenterStart).size(40.dp, high)
            .background(Brush.horizontalGradient(if (next) listOf(ground.copy(alpha = 0f), ground, ground) else listOf(ground, ground, ground.copy(alpha = 0f))))
            .tap { scope.launch { scroll.animateScrollTo((scroll.value + (if (next) 1 else -1) * scroll.viewportSize * 7 / 10).coerceIn(0, scroll.maxValue)) } }
            .semantics { contentDescription = if (next) "다음 도구" else "앞의 도구" }, if (next) Alignment.CenterEnd else Alignment.CenterStart) { Icon(if (next) Glyph.RIGHT else Glyph.LEFT, 19.dp, tint, 2.2f) }
        if (scroll.canScrollBackward) arrow(false)
        if (scroll.canScrollForward) arrow(true)
    }
}

/** 묶음의 이름들. 누르면 그 묶음으로 간다 */
@Composable
internal fun StripJumps(state: StripState, names: List<Pair<Any, String>>, modifier: Modifier = Modifier, high: Dp = 32.dp) {
    val p = LocalPalette.current; val scope = rememberCoroutineScope(); val keys = names.map { it.first }
    val now by remember(keys) { derivedStateOf { state.at(keys) } }
    Row(modifier.height(high).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        for ((k, name) in names) Box(Modifier.height(high).clip(RoundedCornerShape(10.dp)).background(if (k == now) p.noteB else Color.Transparent).tap { scope.launch { state.go(k) } }
            .semantics(mergeDescendants = true) { contentDescription = "$name 도구로"; selected = k == now }.padding(horizontal = 9.dp), Alignment.Center) {
            T(name, 13.sp, Modifier.clearAndSetSemantics {}, if (k == now) p.note else p.mut, if (k == now) FontWeight.Bold else FontWeight.Normal, 1)
        }
    }
}

/** 이름이 적힌 도구. [on]이 있으면 켜고 끄는 것이고, 길게 누르면 [long]이 열린다 */
@Composable
internal fun StripTap(icon: Glyph, label: String, modifier: Modifier = Modifier, on: Boolean? = null, enabled: Boolean = true, name: String = label, tint: Color = LocalPalette.current.note, soft: Color = LocalPalette.current.noteB, long: ((Rect) -> Unit)? = null, action: (Rect) -> Unit) {
    val p = LocalPalette.current; val at = remember { arrayOf(Rect.Zero) }
    Column(modifier.height(54.dp).widthIn(min = 50.dp).onGloballyPositioned { at[0] = it.boundsInRoot() }.clip(RoundedCornerShape(13.dp)).background(if (on == true) soft else Color.Transparent)
        .combinedClickable(enabled = enabled, role = Role.Button, onLongClickLabel = if (long == null) null else "$label 설정", onLongClick = long?.let { f -> { f(at[0]) } }) { action(at[0]) }
        .semantics { contentDescription = name; if (on != null) selected = on }.alpha(if (enabled) 1f else .35f).padding(horizontal = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, 22.dp, if (on == true) tint else p.ink)
        T(label, 11.sp, Modifier.padding(top = 1.dp).clearAndSetSemantics {}, if (on == true) tint else p.mut, if (on == true) FontWeight.Bold else FontWeight.Normal, 1)
    }
}

/** 묶음 순서 바꾸기 */
@Composable
internal fun OrderPanel(ink: InkSettings, more: () -> Unit) {
    val p = LocalPalette.current; val now = ink.strip
    ToolCard(Modifier.width(300.dp)) {
        T("묶음 순서", 16.sp, Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp), weight = FontWeight.Bold)
        now.forEachIndexed { i, part ->
            fun move(by: Int) = ink.order(now.toMutableList().apply { add(i + by, removeAt(i)) })
            Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                T(part.label, 15.sp, Modifier.weight(1f), lines = 1)
                BarTap(Glyph.UP, "${part.label} 앞으로", enabled = i > 0) { move(-1) }
                BarTap(Glyph.DOWN, "${part.label} 뒤로", enabled = i < now.lastIndex) { move(1) }
            }
        }
        Line()
        TextTap("꺼낼 도구와 펜 줄 자리", Modifier.fillMaxWidth(), Glyph.WRENCH, color = p.note, action = more)
    }
}
