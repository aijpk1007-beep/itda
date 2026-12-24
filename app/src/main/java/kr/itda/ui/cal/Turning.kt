package kr.itda.ui.cal

import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.abs
import kr.itda.ui.Ease

private const val MIDDLE = 60_000

/**
 * 손가락을 바로 따라오며 넘어가는 화면. 달력의 달과 하루 시간표가 함께 쓴다.
 * [number]는 앞뒤 차례를 세는 수, [value]는 그 수의 것이다. 반을 넘으면 [onTurn]을 부른다. 양옆 것은 미리 그려 둔다.
 */
@Composable
fun <X : Any> Turning(now: X, number: (X) -> Int, value: (Int) -> X, modifier: Modifier = Modifier, enabled: Boolean = true, onTurn: (X) -> Unit, content: @Composable (X) -> Unit) {
    val base = remember { number(now) }
    val pager = rememberPagerState(MIDDLE) { MIDDLE * 2 }
    val here = number(now) - base + MIDDLE
    val seen by rememberUpdatedState(here); val turn by rememberUpdatedState(onTurn)
    // 단추나 날짜로 옮겨 가는 중이면 지나는 것을 알리지 않는다
    var led by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(here) {
        if (pager.currentPage == here) return@LaunchedEffect
        led = true
        try {
            if (abs(pager.currentPage - here) > 2) pager.scrollToPage(here) else pager.animateScrollToPage(here, animationSpec = tween(260, easing = Ease))
        } finally { led = false }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { i ->
            if (!led && i != seen) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); turn(value(i - MIDDLE + base)) }
        }
    }
    HorizontalPager(pager, modifier, beyondViewportPageCount = 1, userScrollEnabled = enabled, verticalAlignment = Alignment.Top, key = { it }) { content(value(it - MIDDLE + base)) }
}
