package kr.itda.ui.cal

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.Memo
import kr.itda.core.Tie
import kr.itda.core.Tied
import kr.itda.core.MemoText
import kr.itda.core.StepKind
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.keepWords
import kr.itda.ui.tap

/** 펼친 일정: 할 순서, 버튼, 이음 */
@Composable
fun EventBody(s: CalState, e: Event) {
    val p = LocalPalette.current; val ties = s.ties(Target(e.id))
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        if (e.steps.isEmpty()) Wide("flow 추가", Glyph.ADD, true) { s.sheet = Sheet.FlowEdit(e.id) }
        else {
            FlowLine(e) { s.toggleStep(e, it) }
            val next = Flow.next(e.steps)
            if (next != null) Wide("${e.steps[next].text} 완료", Glyph.OK, false) { s.toggleStep(e, next) }
            else if (e.steps.any { it.kind != StepKind.DOT }) T("다 했어요.", 15.sp, Modifier.padding(vertical = 8.dp), p.cal, FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
            if (e.steps.isNotEmpty()) Small("flow 고치기") { s.sheet = Sheet.FlowEdit(e.id) }
            Small("일정 수정") { s.sheet = null; s.edit(e) }
            LocalBooks.current?.let { b -> Small("노트에 쓰기") { b.write(e) } }
            if (ties.isEmpty()) Small("자료 잇기") { s.sheet = Sheet.Attach(Target(e.id)) }
        }
        if (ties.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                T("이음 ${ties.size}", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold)
                Box(Modifier.height(46.dp).padding(end = 18.dp).tap { s.openBoard(e.id) }, Alignment.Center) { T("펼쳐 보기", 13.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
                Small("고치기") { s.sheet = Sheet.Ties(Target(e.id)) }
            }
            TieStrip(s, Target(e.id), ties)
        }
    }
}

@Composable
private fun Small(t: String, onClick: () -> Unit) = Box(Modifier.height(46.dp).tap(onClick = onClick), Alignment.Center) { T(t, 13.sp, color = LocalPalette.current.mut, lines = 1) }

@Composable
fun Wide(t: String, g: Glyph, lead: Boolean, modifier: Modifier = Modifier, solid: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current; val c = if (solid) p.bg else p.cal
    Row(modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (solid) p.cal else p.calB).tap(onClick = onClick).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (lead) Icon(g, 18.dp, c)
        T(t, 15.sp, Modifier.weight(1f, false), c, FontWeight.Bold, 1)
        if (!lead) Icon(g, 18.dp, c)
    }
}

/** 노선도처럼 이어진 점. 네 개씩 한 줄이고, 다른 flow는 새 줄에서 시작한다 */
@Composable
fun FlowLine(e: Event, onStep: (Int) -> Unit) {
    val p = LocalPalette.current; val all = e.steps; val next = Flow.next(all)
    val groups = mutableListOf<MutableList<Int>>()
    all.indices.forEach { if (it == 0 || Flow.splits(all, it)) groups += mutableListOf(it) else groups.last() += it }
    Column(Modifier.fillMaxWidth()) {
        groups.forEach { g -> g.chunked(4).forEachIndexed { line, row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEachIndexed { k, i ->
                    val st = all[i]; val on = i == next
                    Column(
                        Modifier.weight(1f).drawBehind {
                            if (k > 0) drawLine(if (st.done || on) p.cal else p.ln, Offset(-size.width / 2 + 15.dp.toPx(), 20.dp.toPx()), Offset(size.width / 2 - (if (st.kind == StepKind.DOT) 10 else 15).dp.toPx(), 20.dp.toPx()), 4.dp.toPx())
                        }.then(if (st.kind == StepKind.DOT) Modifier else Modifier.tap { onStep(i) }).semantics(mergeDescendants = true) { contentDescription = st.text + if (st.done) ", 했음" else "" }.padding(start = 2.dp, end = 2.dp, top = 5.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StepMark(all, i, on, 30.dp)
                        Spacer(Modifier.height(6.dp))
                        T(keepWords(st.text), 12.5.sp, color = if (on || st.kind == StepKind.DOT) p.ink else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 3, align = TextAlign.Center)
                    }
                }
                if (line > 0) repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        } }
    }
}

@Composable
private fun StepMark(all: List<kr.itda.core.Step>, i: Int, on: Boolean, size: Dp) {
    val p = LocalPalette.current; val st = all[i]
    val shape = if (st.kind == StepKind.CHECK) RoundedCornerShape(9.dp) else CircleShape
    Box(Modifier.size(size), Alignment.Center) {
        when {
            st.kind == StepKind.DOT -> Box(Modifier.size(20.dp).clip(CircleShape).background(p.bg), Alignment.Center) { Box(Modifier.size(12.dp).clip(CircleShape).background(p.mut)) }
            st.done -> Box(Modifier.size(size).clip(shape).background(p.cal), Alignment.Center) { Icon(Glyph.OK, 17.dp, p.bg, 2.4f) }
            else -> Box(Modifier.size(size).clip(shape).background(p.bg).border(3.dp, if (on) p.cal else p.ln, shape), Alignment.Center) {
                if (st.kind == StepKind.NUMBER) T("${Flow.number(all, i)}", 14.sp, color = if (on) p.cal else p.mut, weight = FontWeight.Bold)
            }
        }
    }
}

/** 이음: 메모, 공책, 교재 쪽 */
@Composable
fun TieStrip(s: CalState, t: Target, ties: List<Tied>) {
    val p = LocalPalette.current; val small = t.day != null; val h = if (small) 48.dp else 60.dp
    Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth()) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(top = if (small) 8.dp else 0.dp, bottom = if (s.tieHint) 4.dp else 10.dp, start = 1.dp), Arrangement.spacedBy(10.dp)) {
        ties.forEach { m ->
            TieSpot(s, m, Modifier.width(if (small) 80.dp else 88.dp)) {
                TieCard(m, Modifier.fillMaxWidth().height(h))
                T(if (m is Memo) (if (m.written == s.today) "오늘" else "${m.written.dayOfMonth}일") + " 메모" else tiedTitle(m).let { if (it == s.event(t.eventId)?.name) "노트" else it }, 12.sp, Modifier.padding(top = 4.dp).fillMaxWidth(), p.mut, lines = 1, align = TextAlign.Center)
            }
        }
        Box(Modifier.size(if (small) 44.dp else 52.dp, h).clip(RoundedCornerShape(8.dp)).border(1.5.dp, p.ln, RoundedCornerShape(8.dp)).tap { s.sheet = Sheet.Attach(t) }.semantics { contentDescription = "자료 잇기" }, Alignment.Center) { Icon(Glyph.ADD, 19.dp, p.mut) }
    }
        // 날짜에 이은 것이 둘부터는 판으로도 편다. 일정은 이음 제목 옆에 있다
        if (small && ties.size > 1) Box(Modifier.padding(top = 8.dp).height(h).tap { s.openBoard(t) }.padding(horizontal = 4.dp), Alignment.Center) { T("펼쳐 보기", 13.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
    }
    if (s.tieHint) LaunchedEffect(Unit) { s.tiesSeen() }
    if (s.tieHint) T("꾹 누르면 옮기거나 풀 수 있어요", 12.sp, Modifier.padding(bottom = 8.dp), p.mut, lines = 1)
    }
}

/** 이음 하나. 누르면 열리고 꾹 누르면 메뉴가 나온다. 어디서나 같다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TieSpot(s: CalState, m: Tied, modifier: Modifier, label: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current; val open = tieOpener(s)
    var menu by remember(m.id) { mutableStateOf(false) }
    val up by animateFloatAsState(if (menu) 1.06f else 1f, tween(180, easing = kr.itda.ui.Ease), label = "lift")
    Box {
        Column(
            modifier.graphicsLayer { scaleX = up; scaleY = up }.combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = "이음 메뉴", onLongClick = { menu = true; s.knowsTies() }) { open(m) }
                .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
            content = content,
        )
        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(14.dp), containerColor = p.sf) {
            @Composable fun item(t: String, g: Glyph, c: androidx.compose.ui.graphics.Color, go: () -> Unit) = DropdownMenuItem({ T(t, 15.sp, color = c, weight = FontWeight.Medium, lines = 1) }, { menu = false; go() }, leadingIcon = { Icon(g, 19.dp, c) })
            item("열기", Glyph.RIGHT, p.ink) { open(m) }
            item("다른 날이나 일정으로 옮기기", Glyph.TIE, p.ink) { s.sheet = if (m is Tie) Sheet.PlaceBook(listOf(m)) else Sheet.Place(m.id) }
            item("이음 풀기", Glyph.CLOSE, p.sun) { s.untie(m) }
        }
    }
}

/** 이음을 누르면 메모는 고치는 창, 공책과 교재는 그 자리가 열린다 */
@Composable
fun tieOpener(s: CalState): (Tied) -> Unit {
    val books = LocalBooks.current
    return { x -> if (x is Tie) books?.open?.invoke(x) else s.sheet = Sheet.MemoEdit(x.id) }
}

@Composable
fun SlipCard(m: Memo, modifier: Modifier) {
    val p = LocalPalette.current
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(p.slip).border(1.dp, p.ln, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp)) { HandText(MemoText.preview(m.text), 17.sp, lines = 3) }
}
