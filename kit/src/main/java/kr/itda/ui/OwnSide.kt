package kr.itda.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/** 안에 있는 줄이 다 밀리고 남은 가로 움직임을 바깥의 넘기는 화면에 주지 않는다 */
@Composable
fun Modifier.keepSide(moves: () -> Boolean = { true }): Modifier {
    val now = rememberUpdatedState(moves)
    return nestedScroll(remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (now.value()) Offset(available.x, 0f) else Offset.Zero
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (now.value()) Velocity(available.x, 0f) else Velocity.Zero
        }
    })
}

/** 저만 옆으로 밀리는 줄. 다 보여서 밀 것이 없으면 바깥 화면이 대신 넘어간다 */
@Composable
fun Modifier.ownSide(state: ScrollState = rememberScrollState()): Modifier = keepSide { state.maxValue in 1..<Int.MAX_VALUE }.horizontalScroll(state)
