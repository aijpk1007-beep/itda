package kr.itda.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * 끌면 스스로도 따라 움직이는 손잡이. 손가락의 자리를 손잡이가 아니라 화면에서 잰다.
 * 손잡이에서 재면 손잡이가 따라온 만큼 덜 움직인 것으로 세어 반만 따라오고 떨린다
 */
@Composable
fun Modifier.pulls(upright: Boolean, start: () -> Unit = {}, stop: (Float) -> Unit = {}, move: (Float) -> Unit): Modifier {
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }; val began by rememberUpdatedState(start); val ended by rememberUpdatedState(stop); val moved by rememberUpdatedState(move)
    return onGloballyPositioned { here[0] = it }.pointerInput(upright) {
        fun on(o: Offset) = here[0]?.takeIf { it.isAttached }?.localToRoot(o) ?: o
        fun part(o: Offset) = if (upright) o.y else o.x
        awaitEachGesture {
            val down = awaitFirstDown(false); var last = on(down.position); val from = last; val speed = VelocityTracker(); var going = false
            try { while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; val now = on(c.position); speed.addPosition(c.uptimeMillis, now)
                if (!going && c.isConsumed) break
                if (!going) { val d = now - from; val far = kotlin.math.abs(part(d)); if (far > viewConfiguration.touchSlop && far >= kotlin.math.abs(if (upright) d.x else d.y)) { going = true; last = now; began() } }
                if (going) { c.consume(); val d = part(now - last); last = now; if (d != 0f) moved(d) }
                if (!c.pressed) break
            } } finally { if (going) ended(part(speed.calculateVelocity().let { Offset(it.x, it.y) })) }
        }
    }
}

/** [pulls]와 같지만 어느 쪽으로나 끈다. 떠 있는 창의 띠와 모서리에 쓴다 */
@Composable
fun Modifier.hauls(start: () -> Unit = {}, stop: () -> Unit = {}, move: (Offset) -> Unit): Modifier {
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }; val began by rememberUpdatedState(start); val ended by rememberUpdatedState(stop); val moved by rememberUpdatedState(move)
    return onGloballyPositioned { here[0] = it }.pointerInput(Unit) {
        fun on(o: Offset) = here[0]?.takeIf { it.isAttached }?.localToRoot(o) ?: o
        awaitEachGesture {
            val down = awaitFirstDown(false); var last = on(down.position); val from = last; var going = false
            try { while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; val now = on(c.position)
                if (!going && c.isConsumed) break
                if (!going && (now - from).getDistance() > viewConfiguration.touchSlop) { going = true; last = now; began() }
                if (going) { c.consume(); val d = now - last; last = now; if (d != Offset.Zero) moved(d) }
                if (!c.pressed) break
            } } finally { if (going) ended() }
        }
    }
}
