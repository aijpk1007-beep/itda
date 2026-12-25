package kr.itda.ui.home

import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kr.itda.ui.Ease
import kr.itda.ui.LocalPalette
import kr.itda.ui.T

/** [at]은 저장된 쪽이다. 손으로 반을 넘기면 [onTurn]을 부르고, [at]이 바뀌면 그 쪽으로 미끄러진다 */
@Composable
internal fun homePager(at: Int, count: Int, onTurn: (Int) -> Unit): PagerState {
    val pager = rememberPagerState(at) { count }
    val seen by rememberUpdatedState(at); val turn by rememberUpdatedState(onTurn)
    // 글자를 눌러 옮겨 가는 중에는 지나는 쪽을 알리지 않는다. 도중에 손으로 잡으면 멈춘 쪽을 알린다
    var goal by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(at) {
        if (pager.currentPage == at) return@LaunchedEffect
        goal = at
        try { pager.animateScrollToPage(at, animationSpec = tween(300, easing = Ease)) } finally { if (goal == at) goal = null }
    }
    LaunchedEffect(pager) { snapshotFlow { if (goal == null) pager.currentPage else -1 }.collect { if (it >= 0 && it != seen) turn(it) } }
    return pager
}

/** 손가락을 따라오는 쪽들. 옆의 쪽은 첫 화면이 뜬 뒤에 미리 만들고, 보이지 않는 동안에는 읽히지 않는다 */
@Composable
internal fun HomePages(pager: PagerState, content: @Composable (Int) -> Unit) {
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(600); warm = true }
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = if (warm) 1 else 0, verticalAlignment = Alignment.Top, key = { it }) { i ->
        val away by remember(pager, i) { derivedStateOf { !pager.isScrollInProgress && pager.currentPage != i } }
        Box(if (away) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) { content(i) }
    }
}

/** 글자로만 된 갈래. 고른 것이 진하고, 바로 위의 점이 화면과 함께 미끄러진다 */
@Composable
internal fun Words(items: List<String>, pager: PagerState, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val p = LocalPalette.current; val gap = with(LocalDensity.current) { 16.dp.toPx() }
    val mid = remember(items) { mutableStateListOf(*Array(items.size) { 0f }) }
    Row(modifier.drawBehind {
        val x = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, items.lastIndex.toFloat())
        val i = x.toInt().coerceAtMost(items.size - 2)
        if (mid[i + 1] > 0f) drawCircle(p.home, 3.dp.toPx(), Offset(mid[i] + (mid[i + 1] - mid[i]) * (x - i), 5.dp.toPx()))
    }.selectableGroup(), Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { k, t ->
            val on = pager.currentPage == k
            Box(
                Modifier.onPlaced { mid[k] = it.positionInParent().x + (it.size.width - gap) / 2 }
                    .height(48.dp).selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onPick(k) }.padding(end = 16.dp), Alignment.CenterStart,
            ) {
                // 굵어져도 옆 글자가 밀리지 않게 굵은 폭을 잡아 둔다
                T(t, 18.sp, Modifier.alpha(0f).clearAndSetSemantics { }, weight = FontWeight.ExtraBold, lines = 1)
                T(t, 18.sp, color = if (on) p.ink else p.mut, weight = if (on) FontWeight.ExtraBold else FontWeight.Normal, lines = 1)
            }
        }
    }
}
