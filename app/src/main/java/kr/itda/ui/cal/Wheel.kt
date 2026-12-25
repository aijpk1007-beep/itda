package kr.itda.ui.cal

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kr.itda.core.DAY_MINUTES
import kr.itda.core.clock
import kr.itda.core.typedClock
import kr.itda.core.within
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

/** 고르는 판은 밝은 화면에서도 어둡다. 시안과 같은 색 */
internal val Board = Color(0xFF1C1F24)
internal val Key = Color(0xFF2B2F36)
internal val KeyText = Color(0xFFC9CFD7)
internal val Picked = Color(0xFFA6DCC1)
internal val PickedText = Color(0xFF173426)
private val Band = Color(0xFF2F353D)
private val ROW = 48.dp

/** 휠을 다 굴린 뒤에 남은 움직임이 뒤의 창을 끌지 않게 한다 */
private object Keep : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

/**
 * 위아래로 굴리는 휠. 가운데 걸린 것이 고른 값이고 한 칸마다 짧게 떨린다. 가운데를 누르면 [onType], 다른 칸을 누르면 그 칸으로 간다.
 * 굴리는 동안 [onPick]이 다른 값으로 바꿔 두면 멈춘 뒤 그 값으로 간다.
 */
@Composable
internal fun Wheel(items: List<Int>, value: Int, label: String, modifier: Modifier = Modifier, text: (Int) -> String, onType: () -> Unit, onPick: (Int) -> Unit) {
    val at = items.indexOf(value).coerceAtLeast(0); val state = rememberLazyListState(at)
    val half = with(LocalDensity.current) { ROW.toPx() / 2 }; val view = LocalView.current; val scope = rememberCoroutineScope()
    val mid by remember { derivedStateOf { state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > half) 1 else 0 } }
    val all by rememberUpdatedState(items); val now by rememberUpdatedState(value); val pick by rememberUpdatedState(onPick)
    // 손으로 굴린 것만 값이 된다. 값이나 칸이 바뀌어 저절로 옮겨 가는 것은 아니다
    var led by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        var was = false
        snapshotFlow { mid to state.isScrollInProgress }.collect { (i, moving) ->
            val v = all.getOrNull(i); val hand = (moving || was) && !led; was = moving
            if (hand && v != null && v != now) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); pick(v) }
        }
    }
    val still = !state.isScrollInProgress
    LaunchedEffect(still, items, at) {
        withFrameNanos { }
        if (led || still && (mid != at || state.firstVisibleItemScrollOffset != 0)) { led = true; try { state.scrollToItem(at) } finally { led = false } }
    }
    Box(modifier.height(ROW * 3).semantics(mergeDescendants = true) {
        contentDescription = label; stateDescription = text(value)
        progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..maxOf(1, items.lastIndex).toFloat(), maxOf(0, items.size - 2))
        setProgress { x -> items.getOrNull(x.roundToInt())?.let { onPick(it); true } ?: false }
        onClick("직접 치기") { onType(); true }
    }.nestedScroll(Keep).drawWithContent {
        drawContent(); val h = ROW.toPx() * .8f
        drawRect(Brush.verticalGradient(listOf(Board, Board.copy(alpha = 0f)), 0f, h), size = size.copy(height = h))
        drawRect(Brush.verticalGradient(listOf(Board.copy(alpha = 0f), Board), size.height - h, size.height), Offset(0f, size.height - h), size.copy(height = h))
    }) {
        LazyColumn(Modifier.fillMaxWidth().clearAndSetSemantics { }, state, PaddingValues(vertical = ROW), flingBehavior = rememberSnapFlingBehavior(state)) {
            items(items, key = { it }) { v ->
                val on = items.getOrNull(mid) == v
                Box(Modifier.fillMaxWidth().height(ROW).tap { if (items.getOrNull(mid) == v) onType() else scope.launch { state.animateScrollToItem(items.indexOf(v)) } }, Alignment.Center) {
                    T(text(v), if (on) 23.sp else 17.sp, color = if (on) Picked else KeyText.copy(alpha = .8f), weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
                }
            }
        }
    }
}

/** 숫자를 직접 치는 칸 */
@Composable
private fun Typing(label: String, hint: String, help: String, read: (String) -> Int?, wrong: String, close: () -> Unit, done: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }; var bad by remember { mutableStateOf(false) }; val focus = remember { FocusRequester() }
    fun ok() { if (text.isBlank()) { close(); return }; val v = read(text); if (v == null) bad = true else done(v) }
    Column(Modifier.fillMaxWidth().height(ROW * 3).padding(horizontal = 16.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            BasicTextField(text, { text = it.filter { c -> c.isDigit() || c == ':' }.take(5); bad = false }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "$label 치기" },
                textStyle = TextStyle(Picked, 28.sp, FontWeight.Bold, textAlign = TextAlign.Center), cursorBrush = SolidColor(Picked), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { ok() },
            ) { inner -> Box(Modifier.height(58.dp).background(Band, RoundedCornerShape(11.dp)).border(2.dp, Picked, RoundedCornerShape(11.dp)), Alignment.Center) { if (text.isEmpty()) T(hint, 28.sp, color = KeyText.copy(alpha = .4f), weight = FontWeight.Bold, lines = 1); inner() } }
            Box(Modifier.height(58.dp).clip(RoundedCornerShape(11.dp)).background(Picked).tap { ok() }.padding(horizontal = 20.dp), Alignment.Center) { T("확인", 15.sp, color = PickedText, weight = FontWeight.Bold) }
        }
        T(if (bad) wrong else help, 14.sp, Modifier.padding(top = 10.dp), if (bad) Color(0xFFF1A3AE) else KeyText, lines = 2, align = TextAlign.Center)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun Band(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Alignment.Center) { Box(Modifier.fillMaxWidth().height(ROW).background(Band, RoundedCornerShape(11.dp))); content() }

/** 시와 분. [range]는 고를 수 있는 분이고 자정을 넘으면 1440을 더한다. 분은 5분씩이고 치면 1분까지 된다 */
@Composable
internal fun TimeWheel(value: Int, range: IntRange, label: String, onPick: (Int) -> Unit) = androidx.compose.runtime.key(label) {
    var typing by remember(label) { mutableStateOf(false) }
    val last = range.last / 60
    fun face(h: Int) = "%02d".format(if (h == 24 && last == 24 && range.first < DAY_MINUTES && range.last == DAY_MINUTES) 24 else h % 24)
    if (typing) Typing(label, clock(value).takeLast(5), "1830처럼 숫자만 치면 됩니다", { x -> typedClock(x)?.let { within(it, range) } },
        if (range.last - range.first >= DAY_MINUTES - 60) "0930이나 1830처럼 적어 주세요" else "${dayClock(range.first)}부터 ${dayClock(range.last)}까지만 돼요", { typing = false }) { onPick(it); typing = false }
    else {
        // 5분에 맞지 않는 시각은 그 분도 휠에 둔다
        var odd by remember { mutableStateOf(-1) }
        if (value % 5 != 0 && odd != value % 60) odd = value % 60
        val minutes = remember(odd) { ((0..55 step 5) + listOf(odd).filter { it >= 0 }).distinct().sorted() }
        // 끝에 닿아 분이 잠깐 바뀌어도 시를 되돌리면 고른 분으로 돌아온다
        var mine by remember { mutableStateOf(value) }; var minute by remember { mutableStateOf(value % 60) }
        if (value != mine) { mine = value; minute = value % 60 }
        fun put(v: Int) { mine = v.coerceIn(range); onPick(mine) }
        Band {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Wheel((range.first / 60..last).toList(), value / 60, "$label 시", Modifier.width(112.dp), ::face, { typing = true }) { put(it * 60 + minute) }
                T(":", 23.sp, Modifier.padding(horizontal = 6.dp), Picked, FontWeight.Bold)
                Wheel(minutes, value % 60, "$label 분", Modifier.width(112.dp), { "%02d".format(it) }, { typing = true }) { minute = it; put(value / 60 * 60 + it) }
            }
        }
    }
}
internal fun dayClock(m: Int) = if (m > DAY_MINUTES) "다음 날 ${clock(m % DAY_MINUTES)}" else clock(m)

/** 횟수처럼 하나만 고르는 휠 */
@Composable
internal fun CountWheel(value: Int, range: IntRange, label: String, unit: String, onPick: (Int) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    if (typing) Typing(label, "$value", "숫자만 치면 됩니다", { x -> x.filter(Char::isDigit).toIntOrNull()?.takeIf { it in range } }, "${range.first}부터 ${range.last}까지만 돼요", { typing = false }) { onPick(it); typing = false }
    else Band { Wheel(range.toList(), value, label, Modifier.width(160.dp), { "$it$unit" }, { typing = true }, onPick) }
}

/** 창 안에서 값을 보이고, 누르면 아래에 어두운 판을 펴는 줄 */
@Composable
internal fun PickRow(name: String, value: String, open: Boolean, onOpen: (Boolean) -> Unit, board: @Composable () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap { onOpen(!open) }.semantics(mergeDescendants = true) { contentDescription = "$name $value"; stateDescription = if (open) "펴짐" else "접힘" }, verticalAlignment = Alignment.CenterVertically) {
        T(name, 15.sp, Modifier.weight(1f)); T(value, 17.sp, color = if (open) p.cal else p.ink, weight = FontWeight.Bold, lines = 1)
    }
    if (open) Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Board).padding(vertical = 8.dp)) { board() }
}
