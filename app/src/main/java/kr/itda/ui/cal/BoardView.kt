package kr.itda.ui.cal

import kr.itda.ui.BackTile
import androidx.compose.foundation.Canvas
import kotlin.math.roundToInt
import android.view.HapticFeedbackConstants
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kr.itda.core.Board
import kr.itda.core.Event
import kr.itda.core.Memo
import kr.itda.core.MemoText
import kr.itda.core.Spot
import kr.itda.core.StepKind
import kr.itda.core.Tie
import kr.itda.core.Tied
import kr.itda.core.nearDay
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap

/** 판의 카드 하나. [tied]가 없으면 그 일정의 flow다 */
private class Card(val id: String, val tied: Tied?) { val wide = if (tied is Memo) 210f else 230f }

/** 이음 판. 태블릿은 카드를 옮기고 크기를 바꾸고 선으로 잇는다. 휴대폰은 두 줄로 펼쳐 보기만 한다 */
@Composable
fun BoardView(s: CalState, id: String, wide: Boolean) {
    val p = LocalPalette.current
    val target = remember(id) { s.boardTarget(id) }; val e = s.event(target.eventId); val steps = e?.steps.orEmpty()
    if (e == null && target.day == null) { LaunchedEffect(Unit) { s.board = null }; return }
    val ties = s.ties(target); val open = tieOpener(s)
    val cards = remember(ties, steps.isEmpty()) { ties.map { Card(it.id, it) } + if (steps.isEmpty()) emptyList() else listOf(Card(Board.FLOW, null)) }
    // 자료 서랍. 넓은 화면은 옆에, 세운 태블릿은 아래에 열린다
    val drawer = remember(id) { Drawer() }
    var linking by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf<String?>(null) }
    /** 카드의 높이. 판의 단위로 잰다 */
    val tall = remember { mutableStateMapOf<String, Float>() }
    fun size(k: String): Pair<Float, Float> { val c = cards.first { it.id == k }; return c.wide to (tall[k] ?: when (c.tied) { null -> 64f + steps.size * 44; is Memo -> 110f; else -> 200f }) }
    val board = s.boardOf(id)
    drawer.free = { board?.let { b -> b.free(230f, 200f, cards.mapNotNull { c -> b.spots[c.id]?.let { floatArrayOf(it.x, it.y, it.w, tall[c.id] ?: size(c.id).second) } }) } }
    // 처음 펼치면 가지런히 놓는다
    LaunchedEffect(id) { if (wide && s.boardOf(id) == null) s.saveBoard(Board(id).sorted(cards.map { it.id }, ::size)) }

    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { drawer.root = it.positionInRoot() }) { val side = maxWidth >= 840.dp && maxWidth > maxHeight; val high = maxHeight
    Column(Modifier.fillMaxSize().background(p.s2).hold()) {
        Row(Modifier.fillMaxWidth().background(p.bg).heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            BackTile("이음 판 닫기", p.cal, p.calB) { back?.onBackPressedDispatcher?.onBackPressed() }
            Column(Modifier.weight(1f)) {
                T(e?.name ?: nearDay(target.day!!, s.today), 17.sp, weight = FontWeight.Bold, lines = 1)
                T("${if (e != null) nearDay(e.day, s.today) else "날짜에 이은 것"} ${if (e != null) "이음 " else ""}${ties.size}", 13.sp, color = p.mut, lines = 1)
            }
            val ieum = kr.itda.ui.ieum.LocalIeum.current
            if (e != null && ieum != null) IconTap(Glyph.BRANCH, "이음 탭으로", size = 21.dp, box = 46.dp, color = p.tabs[4]) { s.board = null; s.tab = 4; ieum.fromEvent(e.id, e.name) }
            if (wide) {
                Chip("선 긋기", Glyph.TIE, linking) { linking = !linking; first = null }
                Chip("가지런히", Glyph.PAGES, false) { s.tidyBoard(Board(id, lines = board?.lines.orEmpty()).sorted(cards.map { it.id }, ::size)) }
            }
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(if (drawer.on) p.cal else p.calB).tap { if (wide) { drawer.on = !drawer.on; drawer.view = null } else s.sheet = Sheet.BoardAdd(id) }.semantics { contentDescription = if (drawer.on) "자료 서랍 접기" else "판에 넣기" }, Alignment.Center) { Icon(Glyph.ADD, 22.dp, if (drawer.on) p.bg else p.cal) }
        }
        if (linking) T(if (first == null) "선을 시작할 카드를 누르세요. 이어진 둘을 다시 누르면 선이 지워져요" else "이제 이을 카드를 누르세요", 14.sp, Modifier.fillMaxWidth().background(p.calB).padding(horizontal = 18.dp, vertical = 10.dp), p.cal)
        @Composable
        fun inside() = when {
            !wide && cards.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { T("이은 자료가 없어요. 위의 +로 넣어 보세요", 15.sp, color = p.mut) }
            !wide -> Pair(cards, { k, to -> s.reorder(target, k, to) }) { c, m -> CardBody(s, e, c, m.then(if (c.tied != null) Modifier.tap { open(c.tied) } else Modifier)) }
            board != null -> Box(Modifier.fillMaxSize()) {
                Plane(s, e, board, cards, tall, first, linking, drawer, { k ->
                    val a = first; val c = cards.first { it.id == k }
                    // 문서와 노트 카드는 판을 떠나지 않고 서랍에서 크게 본다
                    when { !linking -> c.tied?.let { x -> if (x is Tie && !x.photo && x.pageId != null) { drawer.on = true; drawer.view = x } else open(x) }; a == null -> first = k; else -> { s.saveBoard(board.line(a, k)); first = null } }
                }) { k -> val (w, h) = size(k); s.saveBoard(board.put(k, board.free(w, h, cards.mapNotNull { c -> board.spots[c.id]?.let { floatArrayOf(it.x, it.y, it.w, tall[c.id] ?: size(c.id).second) } }))) }
                if (cards.isEmpty()) T(if (drawer.on) "자료를 끌어서 여기에 놓으세요" else "이은 자료가 없어요. 위의 +로 넣어 보세요", 15.sp, Modifier.align(Alignment.Center), p.mut)
            }
            else -> {}
        }
        if (drawer.on && side) Row(Modifier.fillMaxSize()) { Box(Modifier.weight(1f)) { inside() }; DrawerView(s, target, drawer, true, Modifier.width(380.dp).fillMaxSize()) }
        else if (drawer.on && wide) { Box(Modifier.weight(1f)) { inside() }; DrawerView(s, target, drawer, false, Modifier.fillMaxWidth().height(high * .46f)) }
        else inside()
    }
    // 끄는 동안 손을 따라다니는 그림
    drawer.held?.let { (x, at) -> TieCard(x, Modifier.offset { IntOffset((at.x - drawer.root.x - 75.dp.toPx()).roundToInt(), (at.y - drawer.root.y - 52.dp.toPx()).roundToInt()) }.zIndex(9f).size(150.dp, 104.dp).shadow(10.dp, RoundedCornerShape(8.dp))) }
    }
}

@Composable
private fun Chip(t: String, g: Glyph, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.cal else p.sf).tap(onClick = onClick).padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(g, 17.dp, if (on) p.bg else p.ink); T(t, 14.sp, color = if (on) p.bg else p.ink, weight = FontWeight.Medium, lines = 1)
    }
}

/** 휴대폰: 두 줄. 꾹 눌러 끌면 차례가 바뀐다 */
@Composable
private fun Pair(cards: List<Card>, move: (String, Int) -> Unit, item: @Composable (Card, Modifier) -> Unit) {
    // flow가 있으면 길어서 오른쪽에 두고 자료를 왼쪽부터 채운다
    val flow = cards.filter { it.tied == null }; val rest = cards - flow.toSet(); val half = if (flow.isEmpty()) (rest.size + 1) / 2 else minOf(rest.size, rest.size / 2 + 1)
    val boxes = remember { HashMap<String, Rect>() }; val now by rememberUpdatedState(rest); val go by rememberUpdatedState(move); val view = LocalView.current
    var held by remember { mutableStateOf<String?>(null) }; var by by remember { mutableStateOf(Offset.Zero) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            listOf(rest.take(half), flow + rest.drop(half)).forEach { l -> Column(Modifier.weight(1f).zIndex(if (l.any { it.id == held }) 1f else 0f), Arrangement.spacedBy(12.dp)) { l.forEach { c -> key(c.id) {
                val up = held == c.id
                item(c, Modifier.fillMaxWidth().zIndex(if (up) 1f else 0f).graphicsLayer { if (up) { translationX = by.x; translationY = by.y; scaleX = 1.03f; scaleY = 1.03f } }.onGloballyPositioned { if (held != c.id) boxes[c.id] = it.let { l -> Rect(l.positionInRoot(), Size(l.size.width.toFloat(), l.size.height.toFloat())) } }.then(if (c.tied == null) Modifier else Modifier.pointerInput(c.id) {
                    detectDragGesturesAfterLongPress({ held = c.id; by = Offset.Zero; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }, {
                        // 손을 뗀 카드의 가운데가 들어간 카드의 자리로 간다
                        val at = boxes[c.id]?.center?.plus(by); val to = now.indexOfFirst { x -> x.id != c.id && at != null && boxes[x.id]?.contains(at) == true }
                        held = null; if (to >= 0) go(c.id, to)
                    }, { held = null }) { x, o -> x.consume(); by += o }
                }))
            } } } }
        }
        if (rest.size > 1) T("카드를 꾹 눌러 끌면 차례를 바꿀 수 있어요", 13.sp, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp), LocalPalette.current.mut, align = TextAlign.Center)
    }
}

@Composable
private fun CardBody(s: CalState, e: Event?, c: Card, modifier: Modifier, /** 선을 긋는 동안에는 할 일을 눌러도 카드가 골라진다 */ checks: Boolean = true) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(6.dp); val t = c.tied
    Column(modifier.shadow(2.dp, shape).clip(shape).background(if (t is Memo) p.slip else p.sf)) {
        when (t) {
            null -> if (e != null) {
                val all = e.steps.filter { it.kind != StepKind.DOT }
                Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { T("할 일", 15.sp, weight = FontWeight.Bold); T("flow ${all.count { it.done }}/${all.size}", 13.sp, color = p.mut) }
                e.steps.forEachIndexed { i, st ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).then(if (st.kind == StepKind.DOT || !checks) Modifier else Modifier.tap { s.toggleStep(e, i) }).semantics(mergeDescendants = true) { contentDescription = st.text + if (st.done) ", 했음" else "" }.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        if (st.kind == StepKind.DOT) Box(Modifier.size(19.dp), Alignment.Center) { Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(p.mut)) }
                        else Box(Modifier.size(19.dp).clip(RoundedCornerShape(5.dp)).then(if (st.done) Modifier.background(p.cal) else Modifier.border(1.8.dp, p.mut, RoundedCornerShape(5.dp))), Alignment.Center) { if (st.done) Icon(Glyph.OK, 14.dp, p.bg, 2.6f) }
                        androidx.compose.material3.Text(st.text, color = if (st.done) p.mut else p.ink, fontSize = 14.sp, textDecoration = if (st.done) TextDecoration.LineThrough else null)
                    }
                }
                Box(Modifier.height(8.dp))
            }
            is Memo -> HandText(MemoText.preview(t.text), 22.sp, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), lines = 8)
            else -> { if (t is Tie && t.photo) PhotoCard(t, Modifier.fillMaxWidth(), whole = true) else TieCard(t, Modifier.fillMaxWidth().aspectRatio((t as? Tie)?.let { kr.ocrnote.ui.note.areaRatio(it.area) } ?: 1.45f)); T(tiedTitle(t), 14.sp, Modifier.padding(horizontal = 12.dp, vertical = 9.dp), lines = 2) }
        }
    }
}

/** 태블릿: 폭 1000인 판을 화면 폭에 맞춘다. 글자와 카드가 함께 커져서 기기가 달라도 놓은 모양이 같다 */
@Composable
private fun Plane(s: CalState, e: Event?, board: Board, cards: List<Card>, tall: MutableMap<String, Float>, first: String?, linking: Boolean, drawer: Drawer, tap: (String) -> Unit, put: (String) -> Unit) {
    val p = LocalPalette.current
    val placed = cards.filter { it.id in board.spots }; val rest = cards.filter { it.id !in board.spots }
    // 끄는 동안의 자리. 손을 떼면 저장한다
    var moving by remember { mutableStateOf<Pair<String, Spot>?>(null) }
    fun spot(k: String) = moving?.takeIf { it.first == k }?.second ?: board.spots.getValue(k)
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned { drawer.view(Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))) }) {
        val old = LocalDensity.current; val k = maxWidth.value / Board.WIDTH; val view = maxHeight.value / k
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            CompositionLocalProvider(LocalDensity provides Density(old.density * k, old.fontScale)) {
                val d = LocalDensity.current.density
                val deep = maxOf(view, placed.maxOfOrNull { spot(it.id).y + (tall[it.id] ?: 200f) + 80 } ?: 0f)
                Box(Modifier.width(Board.WIDTH.dp).height(deep.dp).onGloballyPositioned { drawer.paper(it.positionInRoot(), d) }) {
                    Canvas(Modifier.fillMaxSize()) {
                        val on = placed.mapTo(HashSet()) { it.id }
                        board.lines.filter { it.first in on && it.second in on }.forEach { (a, b) ->
                            fun box(i: String) = spot(i).let { Rect(it.x - 6, it.y - 6, it.x + it.w + 6, it.y + (tall[i] ?: 200f) + 6) }
                            arrow(box(a), box(b), d)?.let { drawPath(it, p.mut, style = Stroke(2 * d, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                        }
                    }
                    placed.forEach { c -> key(c.id) {
                        val at = spot(c.id); val now by rememberUpdatedState(board); val up = moving?.first == c.id
                        fun Modifier.pull(change: (Spot, Offset) -> Spot) = pointerInput(c.id) {
                            var from = Spot(0f, 0f, 0f); var by = Offset.Zero
                            detectDragGestures({ from = now.spots.getValue(c.id); by = Offset.Zero; moving = c.id to from }, { moving?.let { s.saveBoard(now.put(it.first, it.second)) }; moving = null }, { moving = null }) { x, o -> x.consume(); by += o; moving = c.id to change(from, by / density) }
                        }
                        Box(Modifier.offset(at.x.dp, at.y.dp).width(at.w.dp).zIndex(if (up) 1f else 0f).onSizeChanged { tall[c.id] = it.height / d }) {
                            CardBody(s, e, c, Modifier.fillMaxWidth().then(if (first == c.id) Modifier.border(3.dp, p.cal, RoundedCornerShape(6.dp)) else Modifier)
                                .pull { f, o -> f.copy(x = (f.x + o.x).coerceIn(6f, maxOf(6f, Board.WIDTH - f.w - 6)), y = maxOf(6f, f.y + o.y)) }
                                .tap { tap(c.id) }.semantics { contentDescription = (if (c.tied == null) "할 일" else if (c.tied is Memo) "메모" else c.tied.title) + " 카드" }, !linking)
                            Box(Modifier.align(Alignment.BottomEnd).size(40.dp).pull { f, o -> f.copy(w = (f.w + o.x).coerceIn(130f, minOf(460f, Board.WIDTH - f.x - 6))) }.semantics { contentDescription = "카드 크기 바꾸기" }, Alignment.BottomEnd) {
                                Canvas(Modifier.padding(6.dp).size(9.dp)) { val w = size.width; drawPath(Path().apply { moveTo(w, 0f); lineTo(w, w); lineTo(0f, w) }, p.mut.copy(alpha = .6f), style = Stroke(2 * d)) }
                            }
                        }
                    } }
                }
            }
        }
        if (rest.isNotEmpty()) Column(Modifier.align(Alignment.TopEnd).padding(14.dp).width(190.dp).heightIn(max = maxHeight * .7f).shadow(6.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(p.bg).verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(10.dp)) {
            Column { T("안 놓은 자료 ${rest.size}", 14.sp, weight = FontWeight.Bold); T("누르면 판에 놓여요", 12.5.sp, color = p.mut) }
            rest.forEach { c -> key(c.id) { CardBody(s, e, c, Modifier.fillMaxWidth().tap { put(c.id) }) } }
        }
    }
}

/** 두 카드의 가장자리에서 가장자리로 부드럽게 휘는 화살표. 너무 가까우면 그리지 않는다 */
private fun arrow(a: Rect, b: Rect, d: Float): Path? {
    val v = b.center - a.center
    fun reach(r: Rect) = 1 / maxOf(abs(v.x) / (r.width / 2), abs(v.y) / (r.height / 2), .001f)
    val t = reach(a); val u = reach(b); if (t + u >= 1) return null
    val from = a.center + v * t; val to = b.center - v * u
    val mid = Offset((from.x + to.x) / 2 - (to.y - from.y) * .14f, (from.y + to.y) / 2 + (to.x - from.x) * .14f)
    val q = atan2(to.y - mid.y, to.x - mid.x)
    fun head(k: Float) = Offset(to.x - 11 * cos(q + k), to.y - 11 * sin(q + k))
    return Path().apply {
        moveTo(from.x * d, from.y * d); quadraticTo(mid.x * d, mid.y * d, to.x * d, to.y * d)
        head(-.5f).let { moveTo(it.x * d, it.y * d) }; lineTo(to.x * d, to.y * d); head(.5f).let { lineTo(it.x * d, it.y * d) }
    }
}
