package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.abs
import kr.itda.core.DayRow
import kr.itda.core.Event
import kr.itda.core.Past
import kr.itda.core.ShiftSpan
import kr.itda.core.clock
import kr.itda.core.dayRows
import kr.itda.core.duration
import kr.itda.core.nextToday
import kr.itda.ui.Glyph
import kr.itda.ui.Hand
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

private val glyphs = listOf(
    Regex("점검|순회|정비|수리") to Glyph.WRENCH, Regex("식사|점심|저녁|아침|밥") to Glyph.CUP,
    Regex("회의|교육|모임|면담") to Glyph.PEOPLE, Regex("공부|시험|강의|복습") to Glyph.BOOK,
)

/** 차오르는 하루 목록. Home과 Calendar의 하루가 함께 쓴다. [said]면 위에서 이미 비었다고 말했다 */
@Composable
fun DayRows(s: CalState, d: LocalDate, list: List<Event>, spans: List<ShiftSpan>, accent: Color, said: Boolean = false, /** Home은 할 일을 따로 보인다 */ home: Boolean = false) {
    val p = LocalPalette.current
    val rows = dayRows(list, spans, if (d == s.today) s.minute else null, if (spans.isEmpty()) emptyList() else s.book.marks(d))
    val tied = s.ties(Target(day = d))
    val whole = list.count { it.allDay }
    if (rows.isEmpty() && !said) T(s.work(d)?.main?.takeIf { it.works && spans.isNotEmpty() }?.let { "${it.title}만 있어요." } ?: "아직 적은 일정이 없어요.", 14.sp, Modifier.padding(vertical = 16.dp), p.mut)
    rows.forEachIndexed { i, r ->
        if (i == whole && tied.isNotEmpty()) DayTies(s, d)
        RowOf(s, d, r, accent, spans)
    }
    if (rows.size == whole && tied.isNotEmpty()) DayTies(s, d)
    if (!home) DayTodos(s, d)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Foot(Glyph.ADD, "일정", accent) { s.create(d) }
        if (!home) Foot(Glyph.ADD, "할 일", accent) { s.sheet = Sheet.TodoNew(d) }
        Foot(Glyph.ADD, "복무", accent) { s.sheet = Sheet.Work(d) }
        // 이은 것이 있으면 그림 옆의 +로 넣는다
        if (tied.isEmpty()) Foot(Glyph.ADD, "자료", accent) { s.sheet = Sheet.Attach(Target(day = d)) }
        Spacer(Modifier.weight(1f))
        Row(Modifier.height(48.dp).tap { s.openTimeline(d) }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { T("하루 시간표", 14.sp, color = accent, weight = FontWeight.Medium, lines = 1); Icon(Glyph.RIGHT, 15.dp, accent) }
    }
}

@Composable
internal fun Foot(g: Glyph, t: String, c: Color, onClick: () -> Unit) =
    Row(Modifier.height(48.dp).tap(onClick = onClick), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Icon(g, 17.dp, c); T(t, 14.sp, color = c, weight = FontWeight.Medium, lines = 1) }

@Composable
private fun DayTies(s: CalState, d: LocalDate) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        T("이 날", 12.5.sp, Modifier.width(38.dp).padding(top = 9.dp), p.mut, lines = 1, tight = true)
        Rail()
        Box(Modifier.weight(1f).under(p.ln)) { TieStrip(s, Target(day = d), s.ties(Target(day = d))) }
    }
}

private fun Modifier.under(c: Color) = drawBehind { drawLine(c, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }

@Composable
private fun Rail(modifier: Modifier = Modifier, align: Alignment = Alignment.Center, inside: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Box(Modifier.width(30.dp).fillMaxHeight().drawBehind { drawRect(p.ln, Offset(size.width / 2 - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height)) }.then(modifier), align) { inside() }
}

@Composable
private fun NowDot() {
    val p = LocalPalette.current
    Box(Modifier.size(20.dp).clip(CircleShape).background(p.bg), Alignment.Center) { Box(Modifier.size(14.dp).clip(CircleShape).background(p.sun)) }
}

@Composable
private fun RowOf(s: CalState, d: LocalDate, r: DayRow, accent: Color, spans: List<ShiftSpan>) {
    val p = LocalPalette.current; val under = Modifier.under(p.ln)
    /** 밤 근무를 서는 시간은 비었다고 하지 않는다 */
    fun night(at: Int) = spans.firstOrNull { it.shift.night && !it.off && it.record?.whole != true && at in it.start until it.end }?.shift?.title
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        when (r) {
            is DayRow.Item -> ItemRow(s, d, r, Modifier.weight(1f).then(under))
            is DayRow.Free -> {
                Spacer(Modifier.width(38.dp)); Rail()
                Row(Modifier.weight(1f).heightIn(min = 48.dp).then(under).tap { s.create(d, r.from, minOf(60, r.to - r.from)) }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                    T(night(r.from)?.let { "$it 중, ${duration(r.to - r.from)} 일정 없음" } ?: "${duration(r.to - r.from)} 비어 있어요", 13.5.sp, Modifier.weight(1f), p.mut); Icon(Glyph.ADD, 16.dp, accent); T("일정", 13.5.sp, color = accent)
                }
            }
            is DayRow.DutyEnd -> {
                T(clock(r.at), 12.sp, Modifier.width(38.dp).padding(vertical = 3.dp), p.mut, lines = 1, tight = true); Rail()
                T(r.text, 12.sp, Modifier.weight(1f).then(under).padding(vertical = 3.dp), p.mut)
            }
            is DayRow.Now -> {
                Box(Modifier.width(38.dp).height(38.dp), Alignment.CenterStart) { T(clock(r.at), 12.5.sp, color = p.sun, weight = FontWeight.Bold, lines = 1, tight = true) }
                Rail { NowDot() }
                Box(Modifier.weight(1f).height(38.dp).then(under), Alignment.CenterStart) { T(night(r.at)?.let { "$it 중" + (r.next?.let { n -> ", ${duration(n - r.at)} 뒤 다음 일정" } ?: "") } ?: r.next?.let { "${duration(it - r.at)} 비어 있어요" } ?: "남은 일정이 없어요", 13.5.sp, color = p.mut) }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ItemRow(s: CalState, d: LocalDate, r: DayRow.Item, modifier: Modifier) {
    val p = LocalPalette.current; val density = LocalDensity.current
    val e = r.event; val old = s.past(e) && s.prefs.past != Past.KEEP
    val live = !e.allDay && d == s.today && s.minute in e.start until e.end
    val open = !e.holiday && s.openId(d) == e.id
    val tall = if (e.allDay) 46 else ((e.end - e.start) * 3 / 4).coerceIn(46, 104)
    var high by remember { mutableFloatStateOf(0f) }
    // 지금 점은 막대 위를 시간만큼 내려간다. 그림과 겹치지 않게 조금 비켜 선다
    val at = if (!live) 0f else {
        val y = high * (s.minute - e.start) / (e.end - e.start)
        if (high >= 90) y.coerceIn(37f, high - 10) else y.coerceIn(10f, maxOf(10f, high - 10))
    }
    Box(Modifier.width(38.dp).fillMaxHeight().heightIn(min = (tall + 6).dp)) {
        if (!live || abs(at - 18) >= 15) T(if (e.allDay) "종일" else clock(e.start), 12.5.sp, Modifier.padding(top = 9.dp), p.mut, lines = 1, tight = true)
        if (r.showEnd && (!live || abs(high - 16 - at) >= 15)) T(clock(e.end), 12.5.sp, Modifier.align(Alignment.BottomStart).padding(bottom = 7.dp), p.mut, lines = 1, tight = true)
        if (live) T(clock(s.minute), 12.5.sp, Modifier.offset(y = (at - 9).dp), p.sun, FontWeight.Bold, 1, tight = true)
    }
    Rail(Modifier.onSizeChanged { high = it.height / density.density }.padding(vertical = 3.dp), Alignment.TopCenter) {
        val done = if (s.past(e)) 1f else if (live && high > 6) ((at - 3) / (high - 6)).coerceIn(0f, 1f) else 0f
        Box(Modifier.width(30.dp).fillMaxHeight().alpha(if (old) .5f else 1f).clip(RoundedCornerShape(15.dp)).background(p.soft(e)).drawBehind { drawRect(p.of(e), size = Size(size.width, size.height * done)) }, Alignment.TopCenter) {
            glyphs.firstOrNull { it.first.containsMatchIn(e.name) }?.second?.takeIf { !live || high >= 90 }?.let { Box(Modifier.padding(top = 7.dp)) { Icon(it, 18.dp, if (done * high > 27) p.bg else p.of(e)) } }
        }
        if (live) Box(Modifier.offset(y = (at - 13).dp)) { NowDot() }
    }
    Column(modifier.fillMaxHeight().wrapContentHeight(Alignment.CenterVertically).alpha(if (old && !open) .75f else 1f)) {
        val wait = if (d == s.today && nextToday(s.events, d, s.minute)?.id == e.id) if (live) "${duration(e.end - s.minute)} 남음" else "${duration(e.start - s.minute)} 뒤" else null
        wait?.let { T(it, 12.5.sp, Modifier.padding(top = 8.dp), p.sun, FontWeight.Bold) }
        Row(Modifier.fillMaxWidth().heightIn(min = if (wait == null) 48.dp else 42.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.widthIn(max = if (e.note.isEmpty()) 220.dp else 160.dp).heightIn(min = 42.dp).tap { if (e.holiday) s.edit(e) else s.toggleRow(d, e.id) }, Alignment.CenterStart) {
                T(e.name, if (open) 18.sp else 16.sp, color = if (e.holiday) p.sun else p.ink, weight = if (open || live) FontWeight.Bold else FontWeight.Medium, lines = if (open) 3 else 1)
            }
            if (!e.holiday) NoteLine(s, e, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            e.ddayLabel(s.today)?.let { T(it, 13.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
            if (e.steps.isNotEmpty() && !open) FlowCount(e) { s.toggleRow(d, e.id) }
        }
        if (open) EventBody(s, e)
    }
}

/** 0/4처럼 접힌 flow */
@Composable
private fun FlowCount(e: Event, onClick: () -> Unit) {
    val p = LocalPalette.current; val n = e.steps.count { it.done }
    Row(Modifier.height(44.dp).tap(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = "flow ${e.steps.size}개 중 ${n}개 함" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        T("$n/${e.steps.size}", 12.5.sp, color = p.mut, lines = 1)
        Box(Modifier.size(26.dp, 4.dp).clip(CircleShape).background(p.ln)) { Box(Modifier.fillMaxHeight().width((26f * n / e.steps.size).dp).background(p.cal)) }
    }
}

/** 일정 옆 한 줄 메모. 누르면 그 자리에서 쓴다 */
@Composable
fun NoteLine(s: CalState, e: Event, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var writing by remember(e.id) { mutableStateOf(false) }
    if (!writing) {
        Box(modifier.heightIn(min = 42.dp).tap { writing = true }.semantics(mergeDescendants = true) { contentDescription = "${e.name} 메모" }, Alignment.CenterStart) {
            if (e.note.isEmpty()) T("메모", 13.sp, color = p.mut) else HandText(e.note, 21.sp, color = p.mut, lines = 1)
        }
        return
    }
    var text by remember { mutableStateOf(e.note) }
    var had by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun end() { if (writing) { writing = false; s.note(s.event(e.id) ?: return, text) } }
    BasicTextField(
        text, { text = it.replace("\n", "").take(40) },
        modifier.height(42.dp).focusRequester(focus).onFocusChanged { if (it.isFocused) had = true else if (had) end() }.semantics { contentDescription = "${e.name} 메모 한 줄" },
        textStyle = TextStyle(p.ink, 21.sp, fontFamily = Hand), cursorBrush = SolidColor(p.note), singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { end() },
    ) { inner ->
        Box(Modifier.drawBehind { drawLine(p.note, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx()) }, Alignment.CenterStart) {
            if (text.isEmpty()) HandText("한 줄 메모", 21.sp, color = p.mut)
            inner()
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
