package kr.itda.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** 아래로 내려 읽으면 엄지 버튼을 숨기고, 위로 올리면 다시 보인다 */
class ThumbHide(private val far: Float) : NestedScrollConnection {
    var hidden by mutableStateOf(false); private set
    private var sum = 0f
    fun show() { hidden = false; sum = 0f }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val y = consumed.y; if (y != 0f) { if (y > 0 != sum > 0) sum = 0f; sum += y; if (sum < -far) hidden = true else if (sum > far) hidden = false }
        // 끝에 닿으면 더 내릴 곳이 없으니 다시 보인다
        if (available.y < -1 && y == 0f) hidden = false
        return Offset.Zero }
}

private val REACH = 136f
/** 부채꼴에서 [n]번째 자리의 각도. 첫 탭이 위, 마지막 탭이 옆이다 */
private fun angle(n: Int) = 91 - n * 24.5
/** 손가락이 가리키는 자리. 버튼 가까이에서는 아무것도 고르지 않아 되돌아와 떼면 그만둔다 */
internal fun fanAt(dx: Float, dy: Float, left: Boolean): Int { if (hypot(dx, dy) < 48) return -1; val a = atan2(-dy, if (left) dx else -dx) * 180 / PI; return (0..4).minBy { abs(a - angle(it)) }.takeIf { abs(a - angle(it)) < 32 } ?: -1 }

/**
 * 엄지 버튼. 누른 채 가려는 탭 쪽으로 밀고 떼면 옮겨 간다. 톡 누르면 펼친 채로 있어 눌러서 고른다.
 * 왼쪽 위의 메인탭은 그대로 있고 길이 하나 더 생기는 것이다.
 */
@Composable
fun ThumbFan(tab: Int, /** 탭을 놓는 차례 */ order: List<Int>, left: Boolean, shown: Boolean, today: LocalDate, go: (Int) -> Unit) {
    val p = LocalPalette.current; val view = LocalView.current; val density = LocalDensity.current; var open by remember { mutableStateOf(false) }; var hit by remember { mutableIntStateOf(-1) }
    val see by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "thumb"); if (!shown && open) { open = false; hit = -1 }; if (see == 0f) return
    val out by animateFloatAsState(if (open) 1f else 0f, tween(220, easing = Ease), label = "fan"); val goNow by rememberUpdatedState(go); val orderNow by rememberUpdatedState(order); val tabNow by rememberUpdatedState(tab)
    fun shut(n: Int = -1) { open = false; hit = -1; if (n >= 0) orderNow[n].let { if (it != tabNow) goNow(it) } }
    if (open) BackHandler { shut() }
    BoxWithConstraints(Modifier.fillMaxSize().alpha(see)) {
        val x = if (left) 44.dp else maxWidth - 44.dp; val y = maxHeight - 114.dp; val s = if (left) 1 else -1
        fun Modifier.at(cx: Dp, cy: Dp, d: Dp) = offset(cx - d / 2, cy - d / 2).size(d)
        if (out > 0f) {
            Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = .72f * out)).then(if (open) Modifier.pointerInput(Unit) { detectTapGestures { shut() } } else Modifier))
            order.forEachIndexed { n, i -> val a = angle(n) * PI / 180; val far = REACH * out; val on = n == hit; val c = p.tabs[i]; val shape = RoundedCornerShape(16.dp); val big by animateFloatAsState(if (on) 1.24f else .4f + .6f * out, tween(160), label = "hit")
                Box(Modifier.at(x + (s * cos(a) * far).dp, y - (sin(a) * far).dp, 52.dp).graphicsLayer { scaleX = big; scaleY = big; alpha = out }.shadow(4.dp, shape).background(tabBack(i)).then(if (on) Modifier.border(3.dp, c, shape) else if (i == tab) Modifier.border(2.dp, c, shape) else Modifier)
                    .then(if (open) Modifier.tap(TabNames[i]) { shut(n) } else Modifier).semantics { contentDescription = TabNames[i]; selected = i == tab }.padding(7.dp)) { V15Icon(i, today, 0) }
                // 이름은 바깥쪽에. 고르는 중에는 고른 것만 보인다
                val q = REACH + if (n == 0 || n == 4) 41 else 44; val nx = x + (s * cos(a) * (q + if (n > 2) 8 else 0)).dp; val ny = y - (sin(a) * q + if (on) 8 else 0).dp
                if (hit < 0 || on) T(TabNames[i], 13.sp, Modifier.layout { m, k -> val z = m.measure(k.copy(minWidth = 0, minHeight = 0)); layout(z.width, z.height) { z.place((nx.toPx() - z.width / 2).toInt().coerceIn(4, (maxWidth.toPx() - z.width - 4).toInt()), (ny.toPx() - z.height / 2).toInt()) } }
                    .alpha(out).then(if (on) Modifier.clip(RoundedCornerShape(12.dp)).background(c).padding(10.dp, 3.dp) else Modifier), if (on) p.onAccent else p.ink, FontWeight.Medium, 1)
            }
        }
        // 흐리게 할 때 그림자가 잘리지 않게 바깥을 넉넉히 둔다
        Box(Modifier.at(x, y, 84.dp).alpha(.86f + .14f * out), Alignment.Center) { Box(Modifier.size(56.dp).scale(1f - .14f * out).shadow(6.dp, RoundedCornerShape(19.dp)).background(p.bg)
            .semantics { contentDescription = "엄지 버튼"; stateDescription = if (open) "펼침" else "접힘"; onClick("메인탭 펼치기") { open = !open; true } }
            .pointerInput(left) { val unit = density.density
                awaitEachGesture { val down = awaitFirstDown(); down.consume(); val was = open; var moved = false; open = true; hit = -1; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    // 버튼이 눌려 작아져도 가운데는 그대로다
                    val mid = Offset(size.width / 2f, size.height / 2f)
                    while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }; if (c == null || c.isConsumed) { shut(); break }
                        val n = ((c.position - mid) / unit).let { fanAt(it.x, it.y, left) }; if (n >= 0) moved = true
                        if (n != hit) { hit = n; if (n >= 0) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                        if (c.changedToUp()) { c.consume(); if (n >= 0) shut(n) else if (moved || was) shut(); break }
                        c.consume() } } }
            .padding(6.dp).clip(RoundedCornerShape(13.dp)).background(tabBack(tab)).padding(6.dp), Alignment.Center) { V15Icon(tab, today, 0) } }
    }
}
