package kr.itda.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner

/** 지금 보이는 탭 안인지 */
val LocalShown = compositionLocalOf { true }

private class Own : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }

/** 다녀온 화면을 지우지 않고 둔다. 숨은 동안에는 재지도 그리지도 읽히지도 않고, 뒤로 단추와 목록 읽기도 쉰다 */
@Composable
fun Kept(on: Boolean, content: @Composable () -> Unit) {
    val outer = LocalLifecycleOwner.current; val own = remember { Own() }
    DisposableEffect(on, outer) {
        fun follow() {
            val now = outer.lifecycle.currentState
            if (now == Lifecycle.State.DESTROYED) return
            own.lifecycle.currentState = if (on) now else minOf(now, Lifecycle.State.CREATED)
        }
        val watch = LifecycleEventObserver { _, _ -> follow() }
        follow(); outer.lifecycle.addObserver(watch)
        onDispose { outer.lifecycle.removeObserver(watch) }
    }
    DisposableEffect(own) { onDispose { if (own.lifecycle.currentState != Lifecycle.State.INITIALIZED) own.lifecycle.currentState = Lifecycle.State.DESTROYED } }
    Layout({ CompositionLocalProvider(LocalLifecycleOwner provides own, LocalShown provides on, content = content) }, if (on) Modifier.fillMaxSize() else Modifier.clearAndSetSemantics { }) { l, c ->
        if (!on) return@Layout layout(0, 0) { }
        val all = l.map { it.measure(c) }
        layout(c.maxWidth, c.maxHeight) { all.forEach { it.place(0, 0) } }
    }
}
