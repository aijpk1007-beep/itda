package kr.ocrnote.ui.note

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.data.Paper
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Document
import kr.ocrnote.data.Sheet

/**
 * 필기 보호. 펜이 닿아 있거나 떠 있는 동안, 뗀 지 0.7초가 지나지 않은 동안, 손바닥처럼 넓게 닿은 손가락은
 * 쪽을 움직이지 못한다.
 */
@Composable
internal fun Modifier.palmGuard(): Modifier {
    val pen = LocalHover.current ?: return this
    return pointerInput(pen) {
        awaitEachGesture {
            val first = awaitFirstDown(false, PointerEventPass.Initial)
            var palm = first.type == PointerType.Touch && (pen.guarding() || pen.wide)
            if (palm) first.consume()
            do {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (e.changes.any { it.isPen() && it.pressed } || e.changes.any { it.type == PointerType.Touch } && pen.wide) palm = true
                if (palm) e.changes.forEach { if (it.type == PointerType.Touch) it.consume() }
            } while (e.changes.any { it.pressed })
        }
    }
}

/** 멀리 건너뛰면 잠깐 보이는 '돌아가기'. 다시 누르면 있던 쪽으로 간다 */
@Composable
internal fun BackChip(from: Int?, modifier: Modifier, tint: androidx.compose.ui.graphics.Color = LocalPalette.current.note, gone: () -> Unit, back: (Int) -> Unit) {
    val p = LocalPalette.current
    LaunchedEffect(from) { if (from != null) { delay(7000); gone() } }
    var last by remember { mutableStateOf(from) }
    from?.let { last = it }
    AnimatedVisibility(from != null, modifier, fadeIn(), fadeOut()) {
        Row(Modifier.shadow(5.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(14.dp)).height(44.dp).tap("돌아가기") { last?.let(back); gone() }.padding(start = 10.dp, end = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(Glyph.UNDO, 18.dp, tint); T("${(last ?: 0) + 1}쪽으로 돌아가기", 14.sp, weight = FontWeight.Bold)
        }
    }
}

/** 아무것도 쓰지 않은 쪽 */
internal fun Sheet.isEmpty() = strokes.isEmpty() && elements.none { it.type != BlockType.TEXT || it.text.isNotBlank() } && marks.isEmpty()
/** 마지막 쪽에서 당기거나 눌러 새 쪽을 만들 수 있는가. PDF는 더보기에서만 넣는다 */
internal fun Document.growable() = sheets.lastOrNull()?.let { it.page.pdfId == null && !it.isEmpty() } == true

/** 마지막 쪽에서 더 당긴 만큼 */
@Stable
internal class PullPage(private val reach: Float, private val tick: () -> Unit) : NestedScrollConnection {
    var far by mutableFloatStateOf(0f)
        private set
    var on = false
    var atEnd: () -> Boolean = { false }
    var add: () -> Unit = {}
    val ready get() = far >= reach
    val part get() = (far / reach).coerceIn(0f, 1f)
    private fun move(to: Float) { val was = ready; far = to.coerceIn(0f, reach * 1.25f); if (ready != was) tick() }
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (far <= 0f || available.y <= 0f) return Offset.Zero
        val used = minOf(available.y, far); move(far - used); return Offset(0f, used)
    }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!on || source != NestedScrollSource.UserInput || available.y >= 0f || !atEnd()) return Offset.Zero
        move(far - available.y * .6f); return Offset(0f, available.y)
    }
    override suspend fun onPreFling(available: Velocity): Velocity {
        if (far <= 0f) return Velocity.Zero
        val make = ready; far = 0f; if (make) add()
        return available
    }
}

@Composable
internal fun rememberPullPage(): PullPage {
    val view = LocalView.current; val density = LocalDensity.current.density
    return remember { PullPage(84 * density) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
}

/** 마지막 쪽 아래. 누르면 같은 속지로, 길게 누르면 속지를 골라 새 쪽을 만든다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NewPageFoot(model: NotesModel, pull: PullPage, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var choose by remember { mutableStateOf(false) }
    val lift = with(LocalDensity.current) { (pull.far * .35f).toDp() }
    Column(modifier.padding(bottom = 76.dp + lift), horizontalAlignment = Alignment.CenterHorizontally) {
        val full = pull.ready
        Row(Modifier.clip(RoundedCornerShape(14.dp)).background(if (full) p.note else p.noteB).combinedClickable(onLongClick = { choose = !choose }, onLongClickLabel = "속지 고르기") { model.addPage() }
            .semantics(mergeDescendants = true) { contentDescription = "새 쪽 만들기" }.height(48.dp).padding(start = 12.dp, end = 16.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(Glyph.ADD, 18.dp, if (full) p.onAccent else p.note)
            T(if (full) "놓으면 새 쪽" else if (pull.far > 0f) "위로 당겨 새 쪽" else "새 쪽", 15.sp, color = if (full) p.onAccent else p.note, weight = FontWeight.Bold, lines = 1)
        }
        if (choose) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            for (paper in listOf(Paper.LINED, Paper.BLANK, Paper.GRID, Paper.DOT, Paper.CORNELL)) Box(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(12.dp)).tap { choose = false; model.addPage(paper) }.padding(horizontal = 14.dp), Alignment.Center) { T(paper.label, 14.sp, lines = 1) }
        }
    }
}
