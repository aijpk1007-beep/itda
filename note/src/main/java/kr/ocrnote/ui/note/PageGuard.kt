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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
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

/** 마지막 쪽에서 당기거나 눌러 새 쪽을 만들 수 있는가. 비어 있어도 된다. PDF는 더보기에서만 넣는다 */
internal fun Document.growable() = sheets.lastOrNull()?.let { it.page.pdfId == null } == true

/** 마지막 쪽에서 더 당긴 만큼. 종이가 손가락을 따라 [far]만큼 올라가고 아래에 틈이 열린다. 모르는 사이에 쪽이 늘지 않게 셋을 지킨다:
 * 끝까지 넘긴 손짓은 끝에서 멈추고 새로 당겨야 한다, 처음부터 묵직하고 당길수록 더 무겁다, 다 찬 채로 잠깐 머물러야 된다(튕긴 것은 세지 않는다) */
@Stable
internal class PullPage(private val reach: Float, private val tick: () -> Unit) : NestedScrollConnection {
    var far by mutableFloatStateOf(0f)
        private set
    var on = false
    var atEnd: () -> Boolean = { false }
    /** 당긴 만큼을 받아, 보던 자리를 지킨 채 쪽을 붙인다 */
    var add: (Float) -> Unit = {}
    /** 손가락을 댈 때 이미 끝이었다 */
    private var armed = false
    /** 동그라미가 다 찼다. 잠깐 머물면 [ready]가 된다 */
    val full by androidx.compose.runtime.derivedStateOf { far >= reach }
    var ready by mutableStateOf(false)
        private set
    val part get() = (far / reach).coerceIn(0f, 1f)
    fun down() { armed = atEnd() }
    fun held() { if (full && !ready) { ready = true; tick() } }
    private fun move(to: Float) { far = to.coerceIn(0f, reach * 1.25f); if (far < reach) ready = false }
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (far <= 0f || available.y <= 0f) return Offset.Zero
        val used = minOf(available.y, far); move(far - used); return Offset(0f, used)
    }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f) armed = false
        if (!on || !armed || source != NestedScrollSource.UserInput || available.y >= 0f || !atEnd()) return Offset.Zero
        // 손가락으로 4~5cm를 당겨야 다 찬다
        move(far - available.y * if (full) .12f else .62f - .36f * part); return Offset(0f, available.y)
    }
    override suspend fun onPreFling(available: Velocity): Velocity {
        val from = far; if (from <= 0f) return Velocity.Zero
        if (ready) { add(from); far = 0f; ready = false; armed = false }
        else androidx.compose.animation.core.animate(from, 0f, animationSpec = androidx.compose.animation.core.spring(.85f, 420f)) { v, _ -> far = v.coerceAtLeast(0f) }
        return available
    }
}

/** 다 찬 채로 머물러야 하는 동안 */
private const val HOLD = 160L

@Composable
internal fun rememberPullPage(): PullPage {
    val view = LocalView.current; val density = LocalDensity.current.density
    val pull = remember { PullPage(112 * density) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) } }
    LaunchedEffect(pull.full) { if (pull.full) { delay(HOLD); pull.held() } }
    return pull
}

/** 손가락을 댄 때를 알려 준다 */
internal fun Modifier.pulls(pull: PullPage) = pointerInput(pull) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); pull.down() } }.nestedScroll(pull)

/** 당겨서 열린 틈. 새로 올 종이가 흐리게 비치고, 가운데 동그라미가 차오르다가 ＋가 된다. [top]은 새 종이가 놓일 자리다 */
@Composable
internal fun ComingPage(middle: () -> Float, doc: Document, model: NotesModel, pull: PullPage, width: androidx.compose.ui.unit.Dp, top: () -> Float, modifier: Modifier = Modifier) {
    val p = LocalPalette.current; val last = doc.sheets.last().page; val sheet = remember(last.id, last.paper, last.paperData, last.paperColor) { doc.newSheet(doc.sheets.size) }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().clearAndSetSemantics { }, Alignment.TopCenter) {
        val low = constraints.maxHeight.toFloat()
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, top().roundToInt()) }.wrapContentHeight(Alignment.Top, true).graphicsLayer { alpha = .25f + .35f * pull.part; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }) { PaperSheet(sheet, model, width, preview = true) }
        val full = pull.ready; val grow by androidx.compose.animation.core.animateFloatAsState(if (full) 1f else 0f, androidx.compose.animation.core.spring(.6f, 700f), label = "plus")
        Column(Modifier.offset { val gap = low - top().coerceAtMost(low); androidx.compose.ui.unit.IntOffset(middle().roundToInt(), (low - gap / 2 - with(density) { 38.dp.toPx() }).roundToInt()) }.graphicsLayer { alpha = (pull.part * 2.5f).coerceAtMost(1f) }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(46.dp).drawBehind {
                val w = 3.dp.toPx(); val r = size.minDimension / 2 - w / 2
                drawCircle(p.bg); drawCircle(p.note, r * grow + w / 2 * grow, alpha = grow.coerceIn(0f, 1f)); drawCircle(p.noteB, r, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                drawArc(p.note, -90f, 360f * pull.part, false, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }, Alignment.Center) { Icon(Glyph.ADD, (18 + 6 * grow).dp, if (full) p.onAccent else p.note, 2.2f) }
            Box(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(p.bg.copy(alpha = .9f)).padding(horizontal = 9.dp, vertical = 2.dp)) { T(if (full) "손가락을 떼면 추가" else "위로 당겨 새 쪽", 13.sp, color = if (full) p.note else p.mut, weight = if (full) FontWeight.Bold else FontWeight.Medium, lines = 1) }
        }
    }
}

/** 마지막 쪽 아래. 누르면 같은 속지로, 길게 누르면 속지를 골라 새 쪽을 만든다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NewPageFoot(model: NotesModel, pull: PullPage, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var choose by remember { mutableStateOf(false) }
    Column(modifier.padding(bottom = 76.dp).graphicsLayer { alpha = (1f - pull.part * 4).coerceAtLeast(0f) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.clip(RoundedCornerShape(14.dp)).background(p.noteB).combinedClickable(onLongClick = { choose = !choose }, onLongClickLabel = "속지 고르기") { model.addPage() }
            .semantics(mergeDescendants = true) { contentDescription = "새 쪽 만들기" }.height(48.dp).padding(start = 12.dp, end = 16.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.ADD, 18.dp, p.note); T("새 쪽", 15.sp, color = p.note, weight = FontWeight.Bold, lines = 1) }
        if (choose) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            for (paper in listOf(Paper.LINED, Paper.BLANK, Paper.GRID, Paper.DOT, Paper.CORNELL)) Box(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(12.dp)).tap { choose = false; model.addPage(paper) }.padding(horizontal = 14.dp), Alignment.Center) { T(paper.label, 14.sp, lines = 1) }
        }
    }
}
