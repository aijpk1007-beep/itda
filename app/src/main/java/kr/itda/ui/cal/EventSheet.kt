package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import kr.itda.core.DAY_MINUTES
import kr.itda.core.Event
import kr.itda.core.Reminder
import kr.itda.core.Repeat
import kr.itda.core.clock
import kr.itda.core.duration
import kr.itda.core.overlapping
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun EventSheet(s: CalState, d: Draft, keyboard: Boolean, askNotify: () -> Unit) {
    val p = LocalPalette.current; val e = d.event; val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val typing = focused && keyboard
    var deleting by remember(e.id) { mutableStateOf(false) }
    var coloring by remember(e.id) { mutableStateOf(false) }
    fun field(f: Field) { focus.clearFocus(); s.draft = s.draft?.copy(field = f) }
    fun save() { focus.clearFocus(); s.save() }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        FormTop(s, if (!d.isNew) "일정 고치기" else if (d.memoId != null || d.material != null) "새 일정" else null, Form.EVENT, if (d.isNew) "넣기" else "고치기", ::save)
        FormBody(typing, { Picker(s, d, ::field) }) {
            val face = kr.itda.core.emojiOf(e.name); var choosing by remember(e.id) { mutableStateOf(false) }
            if (choosing) androidx.compose.material3.ModalBottomSheet({ choosing = false }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(true), containerColor = p.bg) {
                kr.itda.ui.EmojiPicker(face, Modifier.padding(horizontal = 18.dp).padding(bottom = 20.dp)) { x -> s.change { it.copy(name = kr.itda.core.withEmoji(x, it.name)) }; choosing = false }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp, 48.dp).tap { focus.clearFocus(); choosing = true }.semantics { contentDescription = if (face.isEmpty()) "이모지 붙이기" else "이모지 바꾸기" }, Alignment.CenterStart) { if (face.isEmpty()) Icon(Glyph.FACE, 24.dp, p.mut) else T(face, 25.sp, lines = 1) }
            BasicTextField(
                kr.itda.core.withoutEmoji(e.name), { v -> s.change { it.copy(name = kr.itda.core.withEmoji(kr.itda.core.emojiOf(v).ifEmpty { face }, v.replace("\n", "").take(40))) } }, Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "일정 이름" },
                textStyle = TextStyle(p.ink, 22.sp, FontWeight.Bold), cursorBrush = SolidColor(p.cal), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() },
            ) { inner ->
                Box(Modifier.heightIn(min = 48.dp).drawBehind { drawLine(if (focused) p.cal else p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.5.dp.toPx()) }, Alignment.CenterStart) {
                    if (e.name.length == face.length) T("무슨 일정인가요?", 22.sp, color = p.mut, weight = FontWeight.Bold)
                    inner()
                }
            }
            }
            d.problem?.let { T(it, 14.sp, Modifier.padding(top = 6.dp), p.sun, FontWeight.Medium) }
            Big("${dateText(e.day)} ${nameOf(e.day)}요일", d.field == Field.DAY, Modifier.padding(top = 10.dp)) { field(Field.DAY) }
            if (e.allDay) Big(if (e.multiDay) "– ${dateText(e.lastDay)}까지" else "하루 종일", d.field == Field.END) { field(Field.END) }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Big(clock(e.start), d.field == Field.START) { field(Field.START) }; T(" – ", 28.sp, weight = FontWeight.Bold); Big(clock(e.end), d.field == Field.END) { field(Field.END) }
            }
            val clash = overlapping(e, s.events); val shift = s.work(e.day)
            T(clash?.let { "${clock(it.start)} – ${clock(it.end)} ${it.name}, 시간이 겹쳐요" } ?: shift?.let(::workText).orEmpty(), 14.sp, color = if (clash != null) p.sun else p.mut)
            Spacer(Modifier.height(12.dp)); Rule()
            // 열두 가지는 누를 때만 펼친다. 늘 펼쳐 두면 알림과 지우기가 화면 아래로 밀린다
            Line(Glyph.TAG, "색", { coloring = !coloring }) { T(e.color.label, 14.sp, color = p.deep(e.color), weight = FontWeight.Medium) }
            if (coloring) ColorDots(e.color, Modifier.padding(bottom = 8.dp)) { x -> s.change { it.copy(color = x) } }
            Line(Glyph.CLOCK, "알림", { val next = Reminder.entries[(e.reminder.ordinal + 1) % Reminder.entries.size]; s.change { it.copy(reminder = next) }; if (next != Reminder.NONE) askNotify() }) { T(e.reminder.label + if (e.allDay && e.reminder != Reminder.NONE) " (아침 9시 기준)" else "", 14.sp, color = p.mut) }
            Line(Glyph.CALENDAR, "D-day", { s.change { it.copy(dday = !it.dday) } }) { T(if (e.dday) e.ddayLabel(s.today) ?: "지난 날" else "안 함", 14.sp, color = if (e.dday) p.cal else p.mut, weight = if (e.dday) FontWeight.Bold else FontWeight.Normal) }
            Line(Glyph.FLOW, "flow", { focus.clearFocus(); s.sheet = Sheet.FlowEdit(null) }) { T(if (e.steps.isEmpty()) "없음" else "${e.steps.size}줄", 14.sp, color = if (e.steps.isEmpty()) p.mut else p.cal) }
            if (!d.isNew) Line(Glyph.TIE, "이음", { focus.clearFocus(); s.sheet = Sheet.Ties(Target(e.id)) }) { val n = s.ties(Target(e.id)).size; T(if (n == 0) "없음" else "${n}개", 14.sp, color = if (n == 0) p.mut else p.cal) }
            else if (d.tie) Line(Glyph.TIE, "이음") { T(s.memo(d.memoId)?.title.orEmpty(), 14.sp, Modifier.widthIn(max = 200.dp), p.cal, lines = 1) }
            d.material?.let { x -> Line(Glyph.TIE, "이음") { T(x.title, 14.sp, Modifier.widthIn(max = 200.dp), p.cal, lines = 1) } }
            if (!d.isNew) {
                val later = s.events.find { it.id == e.id }?.let(s::laterInSeries).orEmpty()
                // 지운 뒤 창이 내려가는 동안에는 남은 일정이 없다
                if (!deleting || later.isEmpty()) Line(Glyph.TRASH, "일정 지우기", { if (later.size > 1) deleting = true else if (later.isNotEmpty()) s.delete(later) }, p.sun) {}
                else {
                    Line(Glyph.TRASH, "${dateText(later.first().day)}만 지우기", { s.delete(later.take(1)) }, p.sun) {}
                    Line(Glyph.TRASH, "이날부터 ${later.size}번 모두 지우기", { s.delete(later) }, p.sun) {}
                }
            }
        }
    }
}

/** 적는 곳과 고르는 판. 글을 쓰는 동안에는 자판이 판의 자리를 쓴다. 세로가 낮은 화면에서는 판이 옆에 선다 */
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.FormBody(typing: Boolean, picker: @Composable () -> Unit, form: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val pad = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp)
    if (kr.itda.ui.LocalSpace.current.low) Row(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(pad), content = form)
        if (!typing) Box(Modifier.weight(1f).fillMaxHeight().background(Board).verticalScroll(rememberScrollState())) { picker() }
    } else {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(pad), content = form)
        if (!typing) picker()
    }
}

/** 일정과 복무 창의 윗줄. [title]이 없으면 일정, 할 일, 복무를 바꾸는 단추를 둔다 */
@Composable
internal fun FormTop(s: CalState, title: String?, form: Form, ok: String, onSave: () -> Unit) {
    val p = LocalPalette.current; val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 14.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTap(Glyph.CLOSE, "닫기") { s.closeDraft() }
        if (title != null) T(title, 14.sp, Modifier.weight(1f), p.mut)
        else Box(Modifier.weight(1f)) { kr.itda.ui.Segments(Form.entries.map { it to it.label }, form, Modifier.padding(start = 4.dp).widthIn(max = 204.dp).fillMaxWidth(), true) { to -> if (to != form) { focus.clearFocus(); s.turnTo(to) } } }
        Box(Modifier.size(50.dp).shadow(4.dp, CircleShape).background(p.cal).tap { onSave() }.semantics { contentDescription = ok }, Alignment.Center) { Icon(Glyph.OK, 24.dp, p.bg, 2.3f) }
    }
}

@Composable
internal fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.ln))

@Composable
internal fun Big(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(modifier.heightIn(min = 48.dp).tap(onClick = onClick).semantics { selected = on }, Alignment.CenterStart) { T(text, 28.sp, color = if (on) p.cal else p.ink, weight = FontWeight.Bold, tight = true) }
}

@Composable
internal fun Line(g: Glyph, name: String, onClick: (() -> Unit)? = null, color: Color = LocalPalette.current.ink, tail: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Icon(g, 20.dp, if (color == p.ink) p.mut else color); T(name, 15.sp, Modifier.padding(start = 12.dp).weight(1f), color); tail()
    }
    Rule()
}

@Composable
private fun Picker(s: CalState, d: Draft, onField: (Field) -> Unit) {
    val e = d.event
    Column(Modifier.fillMaxWidth().background(Board).padding(top = 10.dp, bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Field.entries.filter { d.isNew || it != Field.REPEAT }.forEach { f -> Tab(f.label, d.field == f, Color.White) { onField(f) } }
            Spacer(Modifier.weight(1f))
            Tab("하루 종일", e.allDay, Picked) {
                s.change { it.copy(allDay = !it.allDay, lastDay = it.day) }
                if (!e.allDay && d.field == Field.START) onField(Field.DAY)
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            d.field == Field.DAY -> DayPick(s, e.day) { v -> s.change { it.movedTo(v) } }
            d.field == Field.REPEAT -> Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                Repeat.entries.chunked(2).forEach { two ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { two.forEach { r -> KeyBox(r.label, r == d.repeat, Modifier.weight(1f).height(54.dp)) { s.draft = s.draft?.copy(repeat = r, problem = null) } } }
                }
                if (d.repeat != Repeat.NONE) T("앞으로 1년 동안 넣어요", 13.sp, color = KeyText)
            }
            e.allDay && d.field == Field.START -> T("하루 종일이라 시작 시각이 없어요.", 15.sp, Modifier.padding(horizontal = 20.dp, vertical = 14.dp), KeyText)
            e.allDay -> DayPick(s, e.lastDay) { v -> s.change { it.copy(lastDay = maxOf(it.day, v)) } }
            else -> {
                // 늦은 시각을 지나가도 길이를 잃지 않는다
                val length = e.end - e.start; val kept = remember(e.id, d.field) { length }
                val end = d.field == Field.END; val t = if (end) e.end else e.start
                fun set(v: Int) = s.change {
                    if (end) it.copy(end = v.coerceIn(it.start + 5, DAY_MINUTES))
                    else { val st = v.coerceIn(0, DAY_MINUTES - 5); it.copy(start = st, end = (st + kept).coerceIn(st + 5, DAY_MINUTES)) }
                }
                if (end) Roller((listOf(30, 60, 90, 120, 180, 240, 480) + length).filter { it == length || e.start + it <= DAY_MINUTES }.distinct().sorted(), length, { duration(it) }) { set(e.start + it) }
                TimeWheel(t, if (end) e.start + 5..DAY_MINUTES else 0..DAY_MINUTES - 5, if (end) "끝" else "시작", ::set)
            }
        }
    }
}

@Composable
internal fun Tab(text: String, on: Boolean, color: Color, onClick: () -> Unit) =
    Box(Modifier.height(48.dp).tap(onClick = onClick).semantics { selected = on }.padding(horizontal = 12.dp), Alignment.Center) { T(text, 15.sp, color = if (on) color else KeyText, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }

@Composable
internal fun KeyBox(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(if (on) Picked else Key).tap(onClick = onClick).semantics { selected = on }.padding(horizontal = 11.dp), Alignment.Center) { T(text, 15.5.sp, color = if (on) PickedText else KeyText, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }

@Composable
internal fun Roller(items: List<Int>, value: Int, text: (Int) -> String, onPick: (Int) -> Unit) {
    val state = rememberLazyListState((items.indexOf(value) - 2).coerceAtLeast(0))
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items) { v -> KeyBox(text(v), v == value, Modifier.widthIn(min = 58.dp).height(48.dp)) { onPick(v) } }
    }
}

@Composable
internal fun DayPick(s: CalState, value: LocalDate, onPick: (LocalDate) -> Unit) {
    val p = LocalPalette.current; val m = YearMonth.from(value); val base = remember { m }
    val months = remember { (-12L..24L).map { base.plusMonths(it) } }
    val top = rememberLazyListState(11); val row = rememberLazyListState((value.dayOfMonth - 3).coerceAtLeast(0))
    LaunchedEffect(m) { row.scrollToItem((value.dayOfMonth - 3).coerceAtLeast(0)) }
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), top, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(months) { x -> KeyBox(if (x.year == s.today.year) "${x.monthValue}월" else "${x.year % 100}년 ${x.monthValue}월", x == m, Modifier.widthIn(min = 58.dp).height(48.dp)) { onPick(x.atDay(minOf(value.dayOfMonth, x.lengthOfMonth()))) } }
    }
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), row, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items((1..m.lengthOfMonth()).map { m.atDay(it) }) { d ->
            val on = d == value; val c = if (on) PickedText else KeyText
            Column(Modifier.widthIn(min = 58.dp).height(82.dp).clip(RoundedCornerShape(9.dp)).background(if (on) Picked else Key).tap { onPick(d) }.semantics(mergeDescendants = true) { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) {
                val name = p.dateColor(d)
                T(nameOf(d), 12.5.sp, color = if (on || name == p.ink) c else if (name == p.sun) Color(0xFFF1A3AE) else Color(0xFFA3C3EF))
                T("${d.dayOfMonth}", 23.sp, color = c, weight = if (on) FontWeight.Bold else FontWeight.Normal, align = TextAlign.Center)
                T(s.work(d)?.let(::cellText)?.ifEmpty { null } ?: " ", 12.5.sp, color = c)
            }
        }
    }
}
