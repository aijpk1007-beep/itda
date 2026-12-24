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
        if (e.steps.isNotEmpty()) {
            Column(Modifier.padding(top = 4.dp)) { FlowSteps(e) { s.toggleStep(e, it) } }
            if (Flow.next(e.steps) == null && e.steps.any { it.kind != StepKind.DOT }) T("다 했어요.", 14.sp, Modifier.padding(vertical = 4.dp), p.cal, FontWeight.Bold)
        }
        EventDoors(s, e)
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

/** 일정 아래의 작은 글자 단추 */
@Composable
fun EventDoors(s: CalState, e: Event) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
    // 아직 없을 때만 색을 넣는다. 만든 뒤에는 단계가 바로 보인다
    if (e.steps.isEmpty()) LocalPalette.current.let { p -> Box(Modifier.height(44.dp).tap { s.sheet = Sheet.FlowEdit(e.id) }, Alignment.Center) { T("+ flow", 13.sp, Modifier.clip(RoundedCornerShape(15.dp)).background(p.calB).padding(horizontal = 13.dp, vertical = 6.dp), p.cal, FontWeight.Bold, 1) } }
    else Small("flow 고치기") { s.sheet = Sheet.FlowEdit(e.id) }
    Small("일정 수정") { s.sheet = null; s.edit(e) }
    LocalBooks.current?.let { b -> Small("노트에 쓰기") { b.write(e) } }
    if (s.ties(Target(e.id)).isEmpty()) Small("잇기") { s.sheet = Sheet.Attach(Target(e.id)) }
}

@Composable
private fun Small(t: String, onClick: () -> Unit) = Box(Modifier.height(44.dp).tap(onClick = onClick), Alignment.Center) { T(t, 13.sp, color = LocalPalette.current.mut, lines = 1) }

@Composable
fun Wide(t: String, g: Glyph, lead: Boolean, modifier: Modifier = Modifier, solid: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current; val c = if (solid) p.bg else p.cal
    Row(modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (solid) p.cal else p.calB).tap(onClick = onClick).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (lead) Icon(g, 18.dp, c)
        T(t, 15.sp, Modifier.weight(1f, false), c, FontWeight.Bold, 1)
        if (!lead) Icon(g, 18.dp, c)
    }
}

/** 할 순서. 줄을 누르면 바로 체크된다 */
@Composable
fun FlowSteps(e: Event, onStep: (Int) -> Unit) {
    val p = LocalPalette.current; val all = e.steps; val next = Flow.next(all)
    all.forEachIndexed { i, st ->
        val dot = st.kind == StepKind.DOT; val on = i == next
        Row(Modifier.fillMaxWidth().padding(top = if (i > 0 && Flow.splits(all, i)) 10.dp else 0.dp).then(if (dot) Modifier else Modifier.tap { onStep(i) }).heightIn(min = if (dot) 32.dp else 42.dp)
            .semantics(mergeDescendants = true) { contentDescription = st.text + if (st.done) ", 했음" else "" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val shape = if (st.kind == StepKind.CHECK) RoundedCornerShape(7.dp) else CircleShape
            Box(Modifier.size(22.dp), Alignment.Center) {
                if (dot) Box(Modifier.size(6.dp).clip(CircleShape).background(p.mut))
                else Box(Modifier.size(22.dp).clip(shape).background(if (st.done) p.cal else Color.Transparent).then(if (st.done) Modifier else Modifier.border(1.8.dp, if (on) p.cal else p.mut.copy(alpha = .55f), shape)), Alignment.Center) {
                    if (st.done) Icon(Glyph.OK, 14.dp, p.bg, 2.6f)
                    else if (st.kind == StepKind.NUMBER) T("${Flow.number(all, i)}", 12.sp, color = if (on) p.cal else p.mut, weight = FontWeight.Bold, lines = 1, tight = true)
                }
            }
            T(keepWords(st.text), 15.sp, Modifier.weight(1f), if (st.done || dot) p.mut else p.ink, if (on) FontWeight.Bold else FontWeight.Normal, 3)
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
        Box(Modifier.size(44.dp, h).tap { s.sheet = Sheet.Attach(t) }.semantics { contentDescription = "자료 잇기" }, Alignment.Center) { Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(p.wd), Alignment.Center) { Icon(Glyph.ADD, 16.dp, p.mut) } }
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
