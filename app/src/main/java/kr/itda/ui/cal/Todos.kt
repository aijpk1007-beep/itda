package kr.itda.ui.cal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.delay
import kr.itda.core.BEFORES
import kr.itda.core.DAY_MINUTES
import kr.itda.core.RecordKind
import kr.itda.core.Todo
import kr.itda.core.TODO_ORDER
import kr.itda.core.TodoGuess
import kr.itda.core.TodoRepeat
import kr.itda.core.clock
import kr.itda.core.line
import kr.itda.core.nearDay
import kr.itda.core.open
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.home.Choice
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Sub
import kr.itda.ui.home.Title
import kr.itda.ui.tap

/** 알림을 켜도 되는지 묻는다 */
val LocalAsk = staticCompositionLocalOf<() -> Unit> { {} }

fun todoWhen(t: Todo, today: LocalDate): String = listOfNotNull(t.day?.let { nearDay(it, today) }, t.time?.let(::clock)).joinToString(" ")

/** 할 일 하나의 동그라미. 누르면 끝나고, 다시 누르면 되돌린다 */
@Composable
fun Circle(t: Todo, onClick: () -> Unit) {
    val p = LocalPalette.current; val done = t.done != null
    Box(Modifier.size(40.dp, 48.dp).tap(onClick = onClick).semantics { contentDescription = t.name + if (done) " 완료 취소" else " 완료" }, Alignment.CenterStart) {
        Box(Modifier.size(23.dp).clip(CircleShape).background(if (done) p.cal else Color.Transparent).border(2.dp, if (done) p.cal else p.mut, CircleShape), Alignment.Center) { if (done) Icon(Glyph.OK, 14.dp, p.bg, 2.8f) }
    }
}

@Composable
private fun Row1(s: CalState, t: Todo, time: String) {
    val p = LocalPalette.current; val done = t.done != null; val late = t.late(s.now); val n = s.ties(Target("todo:${t.id}")).size
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }, verticalAlignment = Alignment.CenterVertically) {
        Circle(t) { s.finish(t) }
        Row(Modifier.weight(1f).heightIn(min = 48.dp).tap { s.sheet = Sheet.TodoEdit(t.id) }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            T(t.name, 16.sp, Modifier.weight(1f), if (done) p.mut else p.ink, FontWeight.Medium, 2, strike = done)
            if (n > 0) Icon(Glyph.TIE, 14.dp, p.mut)
            if (t.repeat != TodoRepeat.NONE) Icon(Glyph.LOOP, 14.dp, p.mut)
            if (time.isNotEmpty()) T(time, 13.sp, color = if (late) p.sun else p.mut, weight = if (late) FontWeight.Bold else FontWeight.Normal, lines = 1)
        }
    }
}

/** Home의 할 일. 끝내면 줄이 그어진 채 잠깐 있다가 비켜 준다 */
@Composable
fun TodoBlock(s: CalState) {
    val p = LocalPalette.current; val now = s.home == s.today
    var all by remember { mutableStateOf(false) }
    val list = if (now) (s.todos.open() + s.todos.filter { it.done != null && it.id in s.fading }).sortedWith(TODO_ORDER) else s.todos.filter { it.day == s.home }.sortedWith(TODO_ORDER)
    val late = if (now) list.filter { it.done == null && it.day != null && it.day!! < s.today && it.from == null } else emptyList()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            T(if (now) "할 일" else "${s.home.dayOfMonth}일 할 일", 17.sp, Modifier.weight(1f), weight = FontWeight.Bold)
            IconTap(Glyph.ADD, "할 일 적기", color = p.home) { s.sheet = Sheet.TodoNew(s.home.takeIf { !now }) }
        }
        if (late.isNotEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).tap { s.lateToToday(late) }, verticalAlignment = Alignment.CenterVertically) {
            T("지난 할 일 ${late.size}개", 13.5.sp, Modifier.weight(1f), p.mut); T("모두 오늘로", 14.sp, color = p.cal, weight = FontWeight.Bold)
        }
        (if (all) list else list.take(6)).forEach { t -> key(t.id) {
            val gone = remember { mutableStateOf(false) }
            LaunchedEffect(t.done, t.id in s.fading) { if (t.done != null && t.id in s.fading) { delay(1500); gone.value = now; delay(400); s.fading -= t.id; gone.value = false } else gone.value = false }
            AnimatedVisibility(!gone.value, exit = fadeOut(tween(300)) + shrinkVertically(tween(300))) { Row1(s, t, if (now) todoWhen(t, s.today) else t.time?.let(::clock).orEmpty()) }
        } }
        if (list.isEmpty()) T(if (now) "남은 할 일이 없어요" else "적어 둔 할 일이 없어요", 14.sp, Modifier.padding(vertical = 8.dp), p.mut)
        if (!all && list.size > 6) Box(Modifier.fillMaxWidth().height(46.dp).tap { all = true }, Alignment.Center) { T("${list.size - 6}개 더", 14.sp, color = p.home, weight = FontWeight.Medium) }
    }
}

/** 달력의 하루에 보이는 할 일과 출장. 끝낸 일은 줄을 그은 채 남는다 */
@Composable
fun DayTodos(s: CalState, d: LocalDate, modifier: Modifier = Modifier) {
    val list = s.todosOn(d); val out = s.work(d)?.records.orEmpty().filter { it.line }
    if (list.isEmpty() && out.isEmpty()) return
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth()) {
        out.forEach { r ->
            val time = listOfNotNull(r.start?.takeIf { d == r.day }?.let(::clock), "–", r.end?.takeIf { d == r.lastDay }?.let(::clock)).joinToString(" ").takeIf { it != "–" }.orEmpty()
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.tap { s.sheet = Sheet.Work(d, r.kind, r.id) }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(start = 9.dp, end = 26.dp).size(5.dp, 24.dp).clip(CircleShape).background(p.cal))
                T(r.title, 16.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 2); T(time, 13.sp, color = p.mut, lines = 1)
            }
        }
        list.forEach { t -> key(t.id) { Row1(s, t, t.time?.let(::clock).orEmpty()) } }
    }
}

/** 달력 칸의 할 일 */
@Composable
fun TodoChip(t: Todo, wide: Boolean) {
    val p = LocalPalette.current; val done = t.done != null
    Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 2.dp).semantics(mergeDescendants = true) { contentDescription = "할 일 ${t.name}" }, Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (done) p.mut else Color.Transparent).border(1.2.dp, p.mut, CircleShape))
        T(t.name, if (wide) 12.5.sp else 12.sp, color = if (done) p.mut else p.ink, lines = 1, tight = true, strike = done)
    }
}

/** 한 줄 적는 칸 */
@Composable
internal fun Input(value: String, hint: String, label: String, modifier: Modifier = Modifier, focus: FocusRequester? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
    val p = LocalPalette.current
    BasicTextField(
        value, { onChange(it.replace("\n", "").take(80)) }, modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = label },
        textStyle = TextStyle(p.ink, 17.sp), cursorBrush = SolidColor(p.cal), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onDone() },
    ) { inner -> Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(13.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(13.dp)).padding(horizontal = 14.dp), Alignment.CenterStart) { if (value.isEmpty()) T(hint, 16.sp, color = p.mut, lines = 1); inner() } }
}

/** 하루나 십 분씩 옮기는 단추 */
@Composable
internal fun Stepper(name: String, value: String, modifier: Modifier = Modifier, onStep: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        T(name, 15.sp, Modifier.weight(1f))
        IconTap(Glyph.LESS, "$name 줄이기", size = 18.dp, color = p.cal) { onStep(-1) }
        T(value, 16.sp, Modifier.widthIn(min = 76.dp), weight = FontWeight.Bold, lines = 1, align = TextAlign.Center)
        IconTap(Glyph.ADD, "$name 늘리기", size = 18.dp, color = p.cal) { onStep(1) }
    }
}
internal fun shortDay(d: LocalDate) = "${d.monthValue}/${d.dayOfMonth} ${nameOf(d)}"

/** 알아들은 날짜와 시각 */
@Composable
fun Heard(g: TodoGuess, day: LocalDate?, today: LocalDate) {
    val p = LocalPalette.current; val d = g.day ?: day
    val at = listOfNotNull(d?.let { nearDay(it, today).let { n -> if (n.any(Char::isDigit)) "$n ${nameOf(it)}요일" else "$n ${it.monthValue}월 ${it.dayOfMonth}일" } }, g.time?.let { clock(it) + "에 알림" }, g.repeat.takeIf { it != TodoRepeat.NONE }?.label)
    Column(Modifier.padding(vertical = 10.dp).fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(p.s2).padding(horizontal = 14.dp, vertical = 9.dp)) {
        T(g.name.ifEmpty { "할 일을 적어 주세요" }, 16.sp, color = if (g.name.isEmpty()) p.mut else p.ink, weight = FontWeight.Bold, lines = 2)
        T(at.joinToString(", ").ifEmpty { "날짜 없이 넣어요" }, 13.5.sp, color = p.mut)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoNew(s: CalState, x: Sheet.TodoNew) {
    var text by remember { mutableStateOf(x.text) }; val ask = LocalAsk.current; val focus = remember { FocusRequester() }
    val g = s.read(text)
    fun add() { if (g.name.isBlank()) return; if (g.time != null) ask(); s.addTodo(g.todo(x.day)) }
    Title("할 일")
    Input(text, "모레 아침 8시 퇴근", "할 일 적기", focus = focus, onDone = ::add) { text = it }
    if (text.isNotBlank()) Heard(g, x.day, s.today) else Help("날짜와 시각을 함께 적으면 알아듣고 제목에서 뺍니다.")
    val often = s.oftenTodos().filter { it != g.name }
    FlowRow(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        if ("출장" in g.name) Choice("출장으로 넣기", Glyph.GO, LocalPalette.current.cal) { s.sheet = Sheet.Work(g.day ?: x.day ?: s.today, RecordKind.TRIP, start = g.time, name = g.name) }
        often.forEach { n -> Choice(n) { text = if (g.name.isEmpty()) "$text $n".trim() else text.replace(g.name, n) } }
    }
    Wide("넣기", Glyph.OK, false, Modifier, true) { add() }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
fun TodoGuess.todo(day: LocalDate? = null) = Todo(UUID.randomUUID().toString(), name, this.day ?: day, time, repeat = repeat, order = System.currentTimeMillis())

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoEditor(s: CalState, t: Todo) {
    val p = LocalPalette.current; val ask = LocalAsk.current; val to = Target("todo:${t.id}"); val tied = s.ties(to)
    var name by remember(t.id) { mutableStateOf(t.name) }
    fun store() { if (name.isNotBlank() && name != t.name) s.todo(t.id)?.let { s.saveTodo(it.copy(name = name.trim())) } }
    // 고르는 때마다 저장한다. 알림을 바꾸면 미뤄 둔 것은 지운다
    fun put(x: Todo) = s.saveTodo(x.copy(name = name.trim().ifEmpty { t.name }, again = null))
    androidx.compose.runtime.DisposableEffect(t.id) { onDispose { store() } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Circle(t) { s.finish(t) }; Input(name, "할 일", "할 일 이름", Modifier.weight(1f)) { name = it } }
    if (tied.isNotEmpty()) TieStrip(s, to, tied)
    t.again?.let { Help("${nearDay(it.toLocalDate(), s.today)} ${clock(it.hour * 60 + it.minute)}에 다시 알려요.") }
    if (t.from != null) Help("출장이나 휴가 기록에서 만든 할 일이에요. 기록을 바꾸면 함께 바뀌어요.")
    val d = t.day
    Sub("날짜")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(null to "없음", s.today to "오늘", s.today.plusDays(1) to "내일").forEach { (v, n) -> Choice(n, on = d == v) { put(t.copy(day = v, time = if (v == null) null else t.time, repeat = if (v == null) TodoRepeat.NONE else t.repeat)) } }
    }
    if (d != null) {
        Stepper("날짜", shortDay(d)) { put(t.copy(day = d.plusDays(it.toLong()))) }
        if (t.time == null) Next("시각 정하기", Glyph.CLOCK) { ask(); put(t.copy(time = 9 * 60)) }
        else {
            val m = t.time!!
            Stepper("시", "${m / 60}시") { put(t.copy(time = Math.floorMod(m + it * 60, DAY_MINUTES))) }
            Stepper("분", "%02d분".format(m % 60)) { put(t.copy(time = m / 60 * 60 + Math.floorMod(m % 60 / 5 * 5 + it * 5, 60))) }
            Sub("알림")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("안 함", on = t.before == null) { put(t.copy(before = null)) }
                BEFORES.forEach { (v, n) -> Choice(n, on = t.before == v) { ask(); put(t.copy(before = v)) } }
            }
            if (t.before != null) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { T("크게 울리기", 15.sp); T("화면을 켜고 큰 단추로 알려요", 12.5.sp, color = p.mut) }
                Segments(listOf(false to "끔", true to "켬"), t.loud) { ask(); put(t.copy(loud = it)) }
            }
            Next("시각 없애기", Glyph.CLOSE) { put(t.copy(time = null)) }
        }
        Sub("반복")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TodoRepeat.entries.filter { it.ordinal < TodoRepeat.DAY_SHIFT.ordinal || s.book.used && (it != TodoRepeat.DUTY || s.book.turn != null) || it == t.repeat }.forEach { r ->
                Choice(r.label, on = r == t.repeat) { put(t.copy(repeat = r, day = if (r.fits(d, s.book)) d else r.after(d, s.book) ?: d)) }
            }
        }
    }
    androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
    Next(if (tied.isEmpty()) "자료 잇기" else "이음 ${tied.size}개", Glyph.TIE) { store(); s.sheet = if (tied.isEmpty()) Sheet.Attach(to) else Sheet.Ties(to) }
    Next("할 일 지우기", Glyph.TRASH) { s.dropTodo(t) }
    Wide("완료", Glyph.OK, false, Modifier.padding(top = 8.dp), true) { store(); s.sheet = null }
}

@Composable
fun TodoSettings(s: CalState) {
    val c = androidx.compose.ui.platform.LocalContext.current
    Title("할 일과 알림")
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("위젯에서 제목 가리기", 15.sp); T("남이 화면을 볼 때 제목만 가려요", 12.5.sp, color = LocalPalette.current.mut) }
        Segments(listOf(false to "끔", true to "켬"), s.prefs.hideTitles) { s.set(s.prefs.copy(hideTitles = it)) }
    }
    Next("내 줄임말 ${s.prefs.cuts.size}개") { s.sheet = Sheet.Cuts }
    if (kr.itda.data.Reminders.fullBlocked(c)) Next("크게 울리기가 화면을 켤 수 있게 허용하기") { kr.itda.data.Reminders.askFull(c) }
    Sub("첫 화면에 위젯 놓기")
    kr.itda.widget.WIDGETS.forEach { (kind, n) -> Next(n, Glyph.ADD) { if (!kr.itda.widget.pin(c, kind)) s.notice = Notice("첫 화면을 꾹 눌러 위젯에서 it:da를 고르세요") } }
}

/** 사용자가 정하는 줄임말. 처음에는 비어 있다 */
@Composable
fun CutsSheet(s: CalState) {
    val p = LocalPalette.current
    var short by remember { mutableStateOf("") }; var full by remember { mutableStateOf("") }
    Title("내 줄임말")
    Help("짧게 적으면 정한 말로 바꿔 넣어요. 한 낱말로 적은 것만 바꿉니다.")
    s.prefs.cuts.forEach { (k, v) -> Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) { T("$k → $v", 15.sp, Modifier.weight(1f)); IconTap(Glyph.TRASH, "$k 지우기", size = 18.dp, color = p.mut) { s.set(s.prefs.copy(cuts = s.prefs.cuts - k)) } } }
    Input(short, "줄임말", "줄임말") { short = it.replace("\t", "").replace(" ", "") }
    Input(full, "바꿀 말", "바꿀 말", Modifier.padding(vertical = 8.dp)) { full = it.replace("\t", " ") }
    Wide("줄임말 넣기", Glyph.ADD, false, Modifier, true) { if (short.isNotBlank() && full.isNotBlank()) { s.set(s.prefs.copy(cuts = s.prefs.cuts + (short to full.trim()))); short = ""; full = "" } }
}
