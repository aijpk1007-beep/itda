package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.BEFORES
import kr.itda.core.DAY_MINUTES
import kr.itda.core.RecordKind
import kr.itda.core.TodoRepeat
import kr.itda.core.clock
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.home.Choice

/** 할 일을 넣는 창. 새 일정, 복무와 같은 양식이다. 한 줄만 쓰고 바로 넣을 수 있고, 글에서 알아들은 날짜와 시각은 아래에 크게 보인다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoEntry(s: CalState, d: TodoDraft, keyboard: Boolean) {
    val p = LocalPalette.current; val focus = LocalFocusManager.current; val ask = LocalAsk.current; val first = remember { FocusRequester() }
    val t = s.made(d); val at = d.field
    var focused by remember { mutableStateOf(false) }
    fun field(f: TodoField) { focus.clearFocus(); s.changeTodo { it.copy(field = f) }; if (f == TodoField.TIME && t.time == null) s.changeTodo { it.copy(time = Own(540)) } }
    fun save() { focus.clearFocus(); if (s.saveTask() && t.ringAt() != null) ask() }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        FormTop(s, null, Form.TODO, "넣기", ::save)
        FormBody(focused && keyboard, { TodoPicker(s, d, ::field) }) {
            BasicTextField(d.text, { v -> s.writeTodo(v.replace("\n", "").let { x -> x.take(if (kr.itda.core.Links.may(x)) 500 else 80) }) }, Modifier.fillMaxWidth().focusRequester(first).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "할 일 적기" },
                textStyle = TextStyle(p.ink, 22.sp, FontWeight.Bold), cursorBrush = SolidColor(p.cal), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save() },
            ) { inner ->
                Box(Modifier.heightIn(min = 48.dp).drawBehind { drawLine(if (focused) p.cal else p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.5.dp.toPx()) }, Alignment.CenterStart) {
                    if (d.text.isEmpty()) T("무슨 할 일인가요?", 22.sp, color = p.mut, weight = FontWeight.Bold, lines = 1)
                    inner()
                }
            }
            if (d.problem != null) T(d.problem, 14.sp, Modifier.padding(top = 6.dp), p.sun, FontWeight.Medium)
            else T(if (d.text.isBlank()) "‘모레 아침 8시 퇴근’처럼 적으면 알아들어요" else if (t.name.isEmpty()) "할 일도 적어 주세요" else if (t.name != d.text.trim()) "할 일 이름: ${t.name}" else " ", 14.sp, Modifier.padding(top = 6.dp), p.mut, lines = 1)
            Big(t.day?.let { "${dateText(it)} ${nameOf(it)}요일" } ?: "날짜 없음", at == TodoField.DAY, Modifier.padding(top = 4.dp)) { field(TodoField.DAY) }
            Big(t.time?.let(::clock) ?: "시각 없음", at == TodoField.TIME) { field(TodoField.TIME) }
            if (d.time == null && s.read(d.text).unsure) Halves(t.time!!) { v -> s.changeTodo { it.copy(late = v) } }
            T(t.day?.let { s.work(it)?.let(::workText) }.orEmpty().ifEmpty { if (t.day == null) "언제든 할 일로 넣어요" else " " }, 14.sp, color = p.mut)
            val often = s.oftenTodos().filter { it != t.name }; val trip = "출장" in t.name
            if (trip || often.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                if (trip) Choice("출장으로 넣기", Glyph.GO, p.cal) { focus.clearFocus(); s.openWork(t.day ?: s.today, RecordKind.TRIP, start = t.time, name = t.name.takeIf { it != "출장" }.orEmpty()) }
                often.forEach { n -> Choice(n) { s.writeTodo(if (t.name.isEmpty()) "${d.text} $n".trim() else d.text.replace(t.name, n)) } }
            }
            Spacer(Modifier.height(12.dp)); Rule()
            Line(Glyph.CLOCK, "알림", if (t.time == null) null else ({ val l = listOf<Int?>(null) + BEFORES.map { it.first }; val n = l[(l.indexOf(d.before) + 1) % l.size]; s.changeTodo { it.copy(before = n, loud = it.loud && n != null) }; if (n != null) ask() })) {
                T(if (t.time == null) "시각을 정하면 알려요" else BEFORES.firstOrNull { it.first == d.before }?.second ?: "안 함", 14.sp, color = p.mut)
            }
            if (t.time != null && d.before != null) Line(Glyph.CLOCK, "크게 울리기", { s.changeTodo { it.copy(loud = !it.loud) }; ask() }) { T(if (d.loud) "켬" else "끔", 14.sp, color = if (d.loud) p.cal else p.mut, weight = if (d.loud) FontWeight.Bold else FontWeight.Normal) }
            Line(Glyph.CALENDAR, "반복", { field(TodoField.REPEAT) }) { T(t.repeat.label, 14.sp, color = if (t.repeat == TodoRepeat.NONE) p.mut else p.cal) }
        }
    }
    LaunchedEffect(d.id) { if (d.quick) runCatching { first.requestFocus() } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodoPicker(s: CalState, d: TodoDraft, onField: (TodoField) -> Unit) {
    val t = s.made(d); val at = d.field
    Column(Modifier.fillMaxWidth().background(Board).padding(top = 10.dp, bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TodoField.entries.forEach { f -> Tab(f.label, at == f, Color.White) { onField(f) } }
            Spacer(Modifier.weight(1f))
            when (at) {
                TodoField.DAY -> Tab("날짜 없이", t.day == null, Picked) { s.changeTodo { if (t.day == null) it.copy(day = Own(s.today)) else it.copy(day = Own(null), time = Own(null), repeat = Own(TodoRepeat.NONE)) } }
                TodoField.TIME -> Tab("시각 없이", t.time == null, Picked) { s.changeTodo { it.copy(time = Own(if (t.time == null) 540 else null)) } }
                else -> {}
            }
        }
        Spacer(Modifier.height(8.dp))
        when (at) {
            TodoField.DAY -> DayPick(s, t.day ?: s.today) { v -> s.changeTodo { it.copy(day = Own(v)) } }
            TodoField.TIME -> t.time?.let { m -> TimeWheel(m, 0..DAY_MINUTES - 1, "시각") { v -> s.changeTodo { it.copy(time = Own(v)) } } }
                ?: T("시각 없이 넣어요. 정하려면 ‘시각 없이’를 끄세요.", 15.sp, Modifier.padding(horizontal = 20.dp, vertical = 14.dp), KeyText)
            TodoField.REPEAT -> FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                TodoRepeat.entries.filter { it.ordinal < TodoRepeat.DAY_SHIFT.ordinal || s.book.used && (it != TodoRepeat.DUTY || s.book.turn != null) || it == t.repeat }.forEach { r -> KeyBox(r.label, r == t.repeat, Modifier.height(48.dp)) {
                    // 되풀이에 맞지 않는 날이면 다음에 맞는 날로 옮긴다
                    val day: LocalDate = t.day ?: s.today
                    s.changeTodo { it.copy(repeat = Own(r), day = if (r == TodoRepeat.NONE) it.day else Own(if (r.fits(day, s.book)) day else r.after(day, s.book) ?: day)) }
                } }
            }
        }
    }
}
