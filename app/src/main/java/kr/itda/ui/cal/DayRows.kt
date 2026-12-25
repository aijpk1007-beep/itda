package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
        RowOf(s, d, r, accent, spans, said)
    }
    if (rows.size == whole && tied.isNotEmpty()) DayTies(s, d)
    if (!home) { DayMemos(s, d, room = HOURS, end = true); DayTodos(s, d) }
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
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
        Hour("이 날", Modifier.padding(top = 10.dp))
        Rail(null)
        Box(Modifier.weight(1f)) { TieStrip(s, Target(day = d), s.ties(Target(day = d))) }
    }
}

/** 그날 쓴 메모. 옆으로 밀어 보고, 누르면 글을 모두 보며 고친다 */
@Composable
internal fun DayMemos(s: CalState, d: LocalDate, modifier: Modifier = Modifier, room: Dp = Dp.Unspecified, end: Boolean = false) {
    val p = LocalPalette.current; val l = s.wrote(d).ifEmpty { return }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        T("메모", 13.sp, if (room == Dp.Unspecified) Modifier else Modifier.width(room), p.mut, lines = 1, tight = true, align = if (end) TextAlign.End else TextAlign.Start)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(end = 12.dp), Arrangement.spacedBy(8.dp)) {
            l.forEach { m -> Box(Modifier.height(48.dp).tap { s.sheet = Sheet.MemoEdit(m.id) }.semantics(mergeDescendants = true) { contentDescription = "메모 ${m.title}" }, Alignment.Center) {
                HandText(kr.itda.core.MemoText.preview(m.text), 19.sp, Modifier.widthIn(max = 230.dp).clip(RoundedCornerShape(8.dp)).background(p.slip).padding(horizontal = 11.dp, vertical = 5.dp), lines = 1)
            } }
        }
    }
}

private val HOURS = 40.dp
private val RAIL = 18.dp

/** 하루의 가는 줄. 근무하는 시간은 이어지고, 휴가로 빠지는 시간은 끊어진다 */
@Composable
private fun Rail(span: ShiftSpan?, inside: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    val p = LocalPalette.current
    Box(Modifier.width(RAIL).fillMaxHeight().drawBehind {
        val x = size.width / 2
        if (span == null) drawLine(p.ln, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
        else drawLine(p.duty, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx(), pathEffect = if (span.off) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())) else null)
    }, content = inside)
}

@Composable
private fun NowDot(modifier: Modifier = Modifier) = Box(modifier.requiredSize(12.dp).clip(CircleShape).background(LocalPalette.current.sun))

@Composable
private fun Hour(t: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.mut, weight: FontWeight = FontWeight.Normal) =
    T(t, 13.sp, modifier.width(HOURS), color, weight, 1, tight = true, align = TextAlign.End)

@Composable
private fun RowOf(s: CalState, d: LocalDate, r: DayRow, accent: Color, spans: List<ShiftSpan>, home: Boolean) {
    val p = LocalPalette.current
    fun span(at: Int) = spans.firstOrNull { it.record?.whole != true && at in it.start until it.end }
    /** 밤 근무를 서는 시간은 비었다고 하지 않는다 */
    fun night(at: Int) = span(at)?.takeIf { it.shift.night && !it.off }?.shift?.title
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
        when (r) {
            is DayRow.Item -> ItemRow(s, d, r, Modifier.weight(1f), if (r.event.allDay) null else span(r.event.start), home)
            is DayRow.Free -> {
                Spacer(Modifier.width(HOURS)); Rail(span(r.from))
                Row(Modifier.weight(1f).heightIn(min = 44.dp).tap { s.create(d, r.from, minOf(60, r.to - r.from)) }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                    T(night(r.from)?.let { "$it 중, ${duration(r.to - r.from)} 일정 없음" } ?: "${duration(r.to - r.from)} 비어 있어요", 13.sp, Modifier.weight(1f), p.mut); Icon(Glyph.ADD, 15.dp, accent); T("일정", 13.sp, color = accent)
                }
            }
            is DayRow.DutyEnd -> {
                // 휴가로 빠지는 시간은 이름과 끝나는 시각을 적는다
                val off = spans.firstOrNull { it.off && it.start == r.at }
                Hour(clock(r.at), Modifier.padding(top = if (off != null) 9.dp else 3.dp, bottom = 3.dp))
                Rail(span(r.at)) { if (off != null) Dot(p.duty, 13.dp) }
                if (off != null) Column(Modifier.weight(1f).tap { s.sheet = Sheet.Work(d) }.padding(vertical = 6.dp)) {
                    T(off.record!!.name.ifBlank { "휴가" }, 16.sp, color = p.mut, weight = FontWeight.Bold, lines = 1)
                    T("${if (off.end == kr.itda.core.DAY_MINUTES) "자정" else clock(off.end)}까지, 근무에서 빠지는 시간", 13.sp, color = p.mut)
                } else T(r.text, 13.sp, Modifier.weight(1f).padding(vertical = 3.dp), p.mut)
            }
            is DayRow.Now -> {
                Hour(clock(r.at), Modifier.padding(top = 8.dp), p.sun, FontWeight.Bold)
                Rail(span(r.at)) { NowDot(Modifier.align(Alignment.Center)) }
                Box(Modifier.weight(1f).height(34.dp), Alignment.CenterStart) {
                    // Home은 위 문장에서 이미 말했다
                    if (home) Box(Modifier.fillMaxWidth().height(1.5.dp).background(p.sun.copy(alpha = .45f)))
                    else T(night(r.at)?.let { "$it 중" + (r.next?.let { n -> ", ${duration(n - r.at)} 뒤 다음 일정" } ?: "") } ?: r.next?.let { "${duration(it - r.at)} 비어 있어요" } ?: "남은 일정이 없어요", 13.sp, color = p.mut)
                }
            }
        }
    }
}

/** 일정이 시작하는 점 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Dot(c: Color, top: Dp, full: Boolean = false) {
    val p = LocalPalette.current
    Box(Modifier.align(Alignment.TopCenter).offset(y = top).size(11.dp).clip(CircleShape).background(if (full) c else p.bg).border(2.5.dp, c, CircleShape))
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ItemRow(s: CalState, d: LocalDate, r: DayRow.Item, modifier: Modifier, span: ShiftSpan?, home: Boolean) {
    val p = LocalPalette.current; val density = LocalDensity.current
    val e = r.event; val gone = s.past(e); val old = gone && s.prefs.past != Past.KEEP
    val live = !e.allDay && d == s.today && s.minute in e.start until e.end
    val open = !e.holiday && s.openId(d) == e.id
    var high by remember { mutableFloatStateOf(0f) }
    // 지금 점은 일정의 줄을 시간만큼 내려간다
    val at = if (live) (18 + (high - 28) * (s.minute - e.start) / (e.end - e.start)).coerceAtLeast(18f) else 0f
    Box(Modifier.width(HOURS).fillMaxHeight()) {
        if (!live || at > 34) Hour(if (e.allDay) "종일" else clock(e.start), Modifier.padding(top = 10.dp))
        if (r.showEnd && (!live || high - at > 34)) Hour(clock(e.end), Modifier.align(Alignment.BottomStart).padding(bottom = 6.dp), p.mut.copy(alpha = .8f))
        if (live) Hour(clock(s.minute), Modifier.offset(y = (at - 8).dp), p.sun, FontWeight.Bold)
    }
    Rail(span) {
        val c = p.of(e)
        Box(Modifier.fillMaxSize().onSizeChanged { high = it.height / density.density }.drawBehind {
            // 끝나는 데까지 일정 색으로 긋고, 지난 만큼 진하게 찬다
            val x = size.width / 2; val a = 18.dp.toPx(); val b = size.height - 6.dp.toPx(); val w = 4.dp.toPx()
            if (!e.allDay && b > a) { drawLine(c.copy(alpha = .28f), Offset(x, a), Offset(x, b), w, androidx.compose.ui.graphics.StrokeCap.Round); if (gone || live) drawLine(c.copy(alpha = if (old) .5f else 1f), Offset(x, a), Offset(x, if (gone) b else at.dp.toPx()), w, androidx.compose.ui.graphics.StrokeCap.Round) }
        })
        Dot(if (old) c.copy(alpha = .5f) else c, 13.dp, gone || live)
        if (live) NowDot(Modifier.align(Alignment.TopCenter).offset(y = (at - 6).dp))
    }
    Column(modifier.padding(bottom = if (e.allDay) 4.dp else 12.dp).alpha(if (old && !open) .7f else 1f)) {
        // 남은 시간은 Home의 문장에 있다. 다른 곳에서도 한 시간 안일 때만 붉다
        val wait = if (!home && d == s.today && nextToday(s.events, d, s.minute)?.id == e.id) (if (live) e.end else e.start) - s.minute else null
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f, false).heightIn(min = 40.dp).tap { if (e.holiday) s.edit(e) else s.toggleRow(d, e.id) }, Alignment.CenterStart) {
                T(e.name, if (open) 20.sp else 17.sp, color = if (e.holiday) p.sun else p.ink, weight = if (open || live) FontWeight.Bold else FontWeight.SemiBold, lines = if (open) 3 else 2)
            }
            if (!e.holiday && e.note.isEmpty()) NoteLine(s, e, Modifier.widthIn(min = 60.dp).weight(1f)) else Spacer(Modifier.weight(.01f))
            wait?.let { T(duration(it) + if (live) " 남음" else " 뒤", 13.sp, color = if (it <= 60) p.sun else p.mut, weight = FontWeight.Bold, lines = 1) }
            e.ddayLabel(s.today)?.let { T(it, 13.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
            if (e.steps.isNotEmpty() && !open) FlowCount(e) { s.toggleRow(d, e.id) }
        }
        if (!e.holiday && e.note.isNotEmpty()) NoteLine(s, e, Modifier.fillMaxWidth())
        if (open) EventBody(s, e) else if (home && !gone && !e.holiday) EventDoors(s, e)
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
        Box(modifier.heightIn(min = if (e.note.isEmpty()) 40.dp else 32.dp).tap { writing = true }.semantics(mergeDescendants = true) { contentDescription = "${e.name} 메모" }, Alignment.CenterStart) {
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
