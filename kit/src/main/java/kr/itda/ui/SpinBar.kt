package kr.itda.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.ocrnote.core.note.Spin
import kr.ocrnote.core.note.notch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** 돌리기와 뒤집기. 이음판, 노트, Viewer, 사진 서랍이 같은 것을 쓴다 */
val SPINS = listOf(Triple(Glyph.TURN_LEFT, "왼쪽으로", Spin.LEFT), Triple(Glyph.TURN_RIGHT, "오른쪽으로", Spin.RIGHT), Triple(Glyph.FLIP_ACROSS, "좌우 뒤집기", Spin.ACROSS), Triple(Glyph.FLIP_DOWN, "상하 뒤집기", Spin.DOWN))

/**
 * 돌리기 네 가지와 각도 눈금. [angle]은 지금 돌아간 각도이고, 여러 개를 함께 돌려서 하나로 말할 수 없으면 null이다. 그때는 0에서 시작한다.
 * [turn]은 눈금을 끄는 동안 시작한 자리에서 얼마나 돌았는지 받는다. 손을 떼면 두 번째 값이 true다.
 */
@Composable
fun SpinBar(angle: Float?, key: Any?, modifier: Modifier = Modifier, spin: (Spin) -> Unit, turn: ((Float, Boolean) -> Unit)? = null) = Column(modifier) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for ((g, name, s) in SPINS) Column(Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(13.dp)).tap { spin(s) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(g, 22.dp, p.ink); T(name, 12.5.sp, weight = FontWeight.Medium, lines = 1, tight = true) } }
    if (turn != null) Dial(angle, key, turn)
}

/** 옆으로 끄는 눈금. 30도와 45도마다 걸리고, 숫자를 누르면 0도로 돌아간다 */
@Composable
private fun Dial(angle: Float?, key: Any?, turn: (Float, Boolean) -> Unit) {
    val p = LocalPalette.current; val view = LocalView.current; val go by rememberUpdatedState(turn)
    var own by remember(key) { mutableFloatStateOf(0f) }; var by by remember(key) { mutableFloatStateOf(0f) }; var held by remember(key) { mutableFloatStateOf(Float.NaN) }
    val base = angle ?: own; val from by rememberUpdatedState(base); val now = if (held.isNaN()) Spin.whole(base) else Spin.whole(held + by); val shown = now.roundToInt().let { if (it > 180) it - 360 else it }
    fun end(d: Float) { if (angle == null) own = Spin.whole(own + d); go(d, true); held = Float.NaN; by = 0f }
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "각도"; progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(shown.toFloat(), -180f..180f); setProgress { end(it - from); true } }.pointerInput(key) {
            val per = 2.6.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume(); val was = from; var raw = was; var stop = notch(was).angle; held = was; by = 0f
                val done = horizontalDrag(down.id) { c -> raw += c.positionChange().x / per; c.consume(); val n = notch(raw)
                    if (n.angle != stop) { if (n.held) view.performHapticFeedback(if (n.firm) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK); stop = n.angle; by = stop - was; go(by, false) } }
                val d = by; if (!done || d == 0f) { held = Float.NaN; by = 0f; go(0f, true) } else end(d)
            }
        }) {
            // 눈금은 손을 따라 움직이고, 오른쪽으로 끌면 시계 방향으로 돈다
            val per = 2.6.dp.toPx(); val mid = size.width / 2; val v = if (shown == 180 && now < 180) -180f else shown.toFloat(); val half = mid / per
            for (t in ceil((v - half) / 5).toInt()..floor((v + half) / 5).toInt()) { val a = t * 5; val x = mid + (v - a) * per; val top = a % 90 == 0; val big = a % 45 == 0 || a % 30 == 0; val h = (if (top) 11 else if (big) 8 else 5).dp.toPx(); val fade = (1 - abs(x - mid) / mid).coerceIn(0f, 1f)
                drawLine((if (top) p.ink else p.mut).copy(alpha = fade), Offset(x, center.y - h), Offset(x, center.y + h), (if (top) 2 else 1).dp.toPx(), StrokeCap.Round) }
            drawLine(p.tabs[4], Offset(mid, center.y - 15.dp.toPx()), Offset(mid, center.y + 15.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        }
        Box(Modifier.width(62.dp).fillMaxHeight().tap("0도로") { if (now != 0f) end((if (now > 180) 360 - now else -now)) }, Alignment.Center) { T("$shown°", 15.sp, weight = FontWeight.Bold, lines = 1) }
    }
}
