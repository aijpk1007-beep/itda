package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kr.itda.core.DAY_MINUTES
import kr.itda.core.LeaveNames
import kr.itda.core.RecordKind
import kr.itda.core.Shift
import kr.itda.core.WorkRecord
import kr.itda.core.clock
import kr.itda.core.duration
import kr.itda.core.named
import kr.itda.core.spend
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.home.Help
import kr.itda.ui.tap

private fun full(d: LocalDate) = "${dateText(d)} ${nameOf(d)}요일"

/** 복무를 넣고 고치는 창. 새 일정과 같은 양식이다. 위에 이름과 날짜와 시간, 가운데에 그 복무에만 있는 줄, 아래에 고르는 판 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkEntry(s: CalState, w: WorkDraft, keyboard: Boolean) {
    val p = LocalPalette.current; val focus = LocalFocusManager.current; val ask = LocalAsk.current
    val r = w.record; val base = s.book.base(r.day)?.takeIf { it.works }; val at = w.field
    var focused by remember { mutableStateOf(false) }
    fun field(f: WorkField) { focus.clearFocus(); s.work = s.work?.copy(field = f) }
    fun save() { focus.clearFocus(); val timed = r.kind == RecordKind.TRIP || r.kind == RecordKind.LEAVE && r.minutes > 0; if (s.saveWork() && timed) ask() }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        FormTop(s, if (w.isNew) null else "${r.kind.label} 고치기", Form.WORK, if (w.isNew) "넣기" else "고치기", ::save)
        if (w.isNew) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 4.dp)) {
            RecordKind.entries.forEach { k -> Small(k.label, r.kind == k) { focus.clearFocus(); s.workKind(k) } }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp)) {
            // 이름
            val hint = when (r.kind) { RecordKind.LEAVE -> "무슨 휴가인가요?"; RecordKind.TRAINING -> "무슨 교육인가요?"; else -> "어디로, 무슨 일로 가나요?" }
            val pick = when (r.kind) { RecordKind.LEAVE -> if (w.free) null else WorkField.KIND; RecordKind.COVER, RecordKind.SWAP -> WorkField.SHIFT; RecordKind.OVERTIME -> WorkField.END; else -> null }
            if (pick != null) {
                val name = when (r.kind) { RecordKind.LEAVE -> r.name; RecordKind.COVER -> "${r.shift?.label.orEmpty()} 대직"; RecordKind.SWAP -> "${r.shift?.label.orEmpty()} 근무 바꾸기"; else -> r.title }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap { field(pick) }.drawBehind { drawLine(if (at == pick) p.cal else p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.5.dp.toPx()) }, verticalAlignment = Alignment.CenterVertically) {
                    T(name.ifEmpty { hint }, 22.sp, Modifier.weight(1f), if (name.isEmpty()) p.mut else p.ink, FontWeight.Bold, 1)
                    if (r.kind != RecordKind.OVERTIME) Icon(Glyph.DOWN, 20.dp, p.mut)
                }
            } else BasicTextField(r.name, { v -> s.changeWork { it.copy(name = v.replace("\n", "").take(40)) } }, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "${r.kind.label} 이름" },
                textStyle = TextStyle(p.ink, 22.sp, FontWeight.Bold), cursorBrush = SolidColor(p.cal), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() },
            ) { inner ->
                Box(Modifier.heightIn(min = 48.dp).drawBehind { drawLine(if (focused) p.cal else p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.5.dp.toPx()) }, Alignment.CenterStart) {
                    if (r.name.isEmpty()) T(if (w.free) "휴가 이름을 적어 주세요" else hint, 22.sp, color = p.mut, weight = FontWeight.Bold, lines = 1)
                    inner()
                }
            }
            w.problem?.let { T(it, 14.sp, Modifier.padding(top = 6.dp), p.sun, FontWeight.Medium) }
            // 날짜와 시간
            @Composable fun span(a: String, b: String) = FlowRow(verticalArrangement = Arrangement.Center) {
                Big(a, at == WorkField.START) { field(WorkField.START) }; Box(Modifier.height(48.dp), Alignment.Center) { T(" – ", 28.sp, weight = FontWeight.Bold) }; Big(b, at == WorkField.END) { field(WorkField.END) }
            }
            /** 둘 다 자정을 넘으면 앞에만 적는다 */
            @Composable fun span(a: Int, b: Int) = span(dayClock(a), if (a > DAY_MINUTES) clock(b % DAY_MINUTES) else dayClock(b))
            @Composable fun whole() = Big(if (r.lastDay > r.day) "– ${dateText(r.lastDay)}까지" else "하루 종일", at == WorkField.END) { field(WorkField.END) }
            if (r.kind == RecordKind.SWAP) {
                @Composable fun line(d: LocalDate, f: WorkField, what: String) = Row(Modifier.padding(top = if (f == WorkField.OUT) 10.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) { Big(full(d), at == f) { field(f) }; T(what, 15.sp, Modifier.padding(start = 8.dp), p.mut, lines = 1) }
                line(r.day, WorkField.OUT, "쉬어요"); line(r.other ?: r.day, WorkField.IN, "일해요")
            } else {
                Big(full(r.day), at == WorkField.DAY, Modifier.padding(top = 10.dp)) { field(WorkField.DAY) }
                when (r.kind) {
                    RecordKind.LEAVE -> if (r.minutes == 0) whole() else leaveSpan(r, base).let { (a, b) -> span(a, b) }
                    RecordKind.TRAINING -> if (r.start == null) whole() else span(clock(r.start!!), (if (r.lastDay > r.day) "${dateText(r.lastDay)} " else "") + clock(r.end ?: DAY_MINUTES))
                    RecordKind.TRIP -> span(clock(r.start ?: 540), r.end?.let { (if (r.lastDay > r.day) "${dateText(r.lastDay)} " else "") + clock(it) } ?: "아직 몰라요")
                    RecordKind.COVER -> r.shift?.let { v -> Big("${clock(v.start)} – ${dayClock(v.end)}", at == WorkField.SHIFT) { field(WorkField.SHIFT) } }
                    else -> r.during(base)?.let { (a, b) -> span(a, b) }
                }
            }
            val wrong = s.book.problem(r) ?: if (r.kind == RecordKind.TRIP && r.day == r.lastDay && r.end != null && r.end!! <= r.start!!) "끝이 시작보다 빨라요. 다음 날 끝나면 ‘끝나는 날’을 바꾸세요" else null
            val mine = s.work(r.day)?.let(::workText)?.ifEmpty { null } ?: "근무 없음"
            T(wrong ?: if (r.kind == RecordKind.COVER || r.kind == RecordKind.SWAP) "${dateText(r.day)} 내 근무: $mine" else mine, 14.sp, color = if (wrong != null) p.sun else p.mut, weight = if (wrong != null) FontWeight.Medium else FontWeight.Normal)
            Spacer(Modifier.height(12.dp)); Rule()
            // 복무마다 다른 줄
            when (r.kind) {
                RecordKind.LEAVE -> {
                    if (r.minutes > 0 && base != null) {
                        val (a, b) = leaveSpan(r, base)
                        Line(Glyph.CLOCK, "쓰는 때") {
                            Small("일찍 퇴근", b == base.end) { s.changeWork(true) { it.copy(start = null) } }
                            Small("늦게 출근", a == base.start && b != base.end) { s.changeWork(true) { it.copy(start = base.start) } }
                            Small("근무 사이", a != base.start && b != base.end) { s.changeWork(true) { it.copy(start = ((base.start + base.end - r.minutes) / 2 / 30 * 30).coerceIn(base.start, maxOf(base.start, base.end - r.minutes))) } }
                        }
                        Line(Glyph.CLOCK, "알림") { T(if (b >= base.end) "${dayClock(a)}에 퇴근" else if (a <= base.start) "${dayClock(b)}에 출근" else "${dayClock(a)}, ${dayClock(b)}", 14.sp, color = p.mut) }
                    }
                    if (r.name.isNotBlank()) {
                        val t = Target(LeaveNames.target(r.name.trim())); val tied = s.ties(t); val n = tied.size
                        Line(Glyph.TIE, "참고 문서", { focus.clearFocus(); s.sheet = if (n > 0) Sheet.Ties(t) else Sheet.Attach(t) }) { T(if (n == 0) "없음, 잇기" else tiedTitle(tied.first()) + if (n > 1) " 외 ${n - 1}개" else "", 14.sp, color = p.cal, lines = 1) }
                    }
                }
                RecordKind.COVER -> Line(Glyph.CLOCK, "내 근무") { T(if (base != null) "그대로 서고 더해져요" else "없어서 대직만 서요", 14.sp, color = p.mut) }
                RecordKind.SWAP -> { val o = r.other ?: r.day; Line(Glyph.CALENDAR, "${dateText(o)} 내 근무") { T(s.work(o)?.let(::workText)?.ifEmpty { null } ?: "없음", 14.sp, color = p.mut) }
                    r.shift?.let { v -> Line(Glyph.CLOCK, "대신 서는 근무", { field(WorkField.SHIFT) }) { T("${clock(v.start)} – ${dayClock(v.end)}", 14.sp, color = p.mut) } } }
                RecordKind.TRIP -> { Line(Glyph.CLOCK, "알림") { T(if (r.end == null) "시작할 때" else "시작과 끝에 두 번", 14.sp, color = p.mut) }; Help(if (r.end == null) "시작을 완료하면 끝나는 시각을 한 번 물어요. 달력에는 한 줄로 보여요." else "달력에는 한 줄로 보여요.") }
                RecordKind.OVERTIME -> Help(if (base != null) "근무가 끝난 뒤에 이어서 보여요. 수당은 셈하지 않아요." else "시간만 적어요. 수당은 셈하지 않아요.")
                RecordKind.TRAINING -> {}
            }
            // 이날 이미 넣은 복무. 쓰던 것이 없을 때만 고치러 간다
            if (w.isNew && r == w.from) s.work(r.day)?.records.orEmpty().forEach { o -> Line(Glyph.PEN, "넣은 복무: ${o.title}", { s.openWork(o.day, o.kind, o.id) }) { T("고치기", 14.sp, color = p.cal) } }
            if (!w.isNew) Line(Glyph.TRASH, "기록 지우기", { focus.clearFocus(); s.dropRecord(w.from) }, p.sun) {}
        }
        // 글을 쓰는 동안에는 자판이 이 자리를 쓴다
        if (!(focused && keyboard)) WorkPicker(s, w, base, ::field)
    }
}

/** 시간으로 쓰는 휴가의 시작과 끝 */
private fun leaveSpan(r: WorkRecord, base: Shift?) = r.during(base) ?: (540 to 540 + r.minutes)

@Composable
private fun Small(text: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.heightIn(min = 48.dp).tap(onClick = onClick).semantics { selected = on }.padding(horizontal = 8.dp), Alignment.Center) { T(text, 14.5.sp, color = if (on) p.cal else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkPicker(s: CalState, w: WorkDraft, base: Shift?, onField: (WorkField) -> Unit) {
    val r = w.record; val at = w.field; val whole = (r.kind == RecordKind.LEAVE && r.minutes == 0) || r.kind == RecordKind.TRAINING && r.start == null
    val tabs = when (r.kind) {
        RecordKind.LEAVE -> listOf(WorkField.KIND, WorkField.DAY, WorkField.START, WorkField.END)
        RecordKind.COVER -> listOf(WorkField.SHIFT, WorkField.DAY)
        RecordKind.SWAP -> listOf(WorkField.OUT, WorkField.IN, WorkField.SHIFT)
        RecordKind.TRAINING -> listOf(WorkField.DAY, WorkField.START, WorkField.END)
        RecordKind.TRIP -> listOfNotNull(WorkField.DAY, WorkField.START, WorkField.END, WorkField.LAST)
        RecordKind.OVERTIME -> if (base != null) listOf(WorkField.DAY, WorkField.END) else listOf(WorkField.DAY, WorkField.START, WorkField.END)
    }
    Column(Modifier.fillMaxWidth().background(Board).padding(top = 10.dp, bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { f -> Tab(f.label, at == f, Color.White) { onField(f) } }
            Spacer(Modifier.weight(1f))
            if (r.kind == RecordKind.TRAINING) Tab("하루 종일", whole, Picked) {
                s.changeWork(true) { if (whole) it.copy(start = 540, end = 720, lastDay = it.day) else it.copy(start = null, end = null) }
                if (!whole && at == WorkField.START) onField(WorkField.DAY) else if (whole && at == WorkField.END) onField(WorkField.START)
            }
            if (r.kind == RecordKind.TRIP) Tab("끝은 나중에", r.end == null, Picked) { s.changeWork(true) { it.copy(end = if (it.end == null) minOf(it.start!! + 120, DAY_MINUTES - 5) else null) }; onField(WorkField.END) }
        }
        Spacer(Modifier.height(8.dp))
        fun moved(v: LocalDate) = s.changeWork { x ->
            val b = s.book.base(v)?.takeIf { it.works }; val y = x.copy(day = v, lastDay = v.plusDays(ChronoUnit.DAYS.between(x.day, x.lastDay)))
            when (x.kind) {
                RecordKind.LEAVE -> y.spend(x.minutes, b).copy(lastDay = y.lastDay)
                RecordKind.OVERTIME -> y.copy(start = if (b != null) null else x.start ?: 540)
                RecordKind.SWAP -> y.copy(shift = b ?: x.shift, other = x.other?.let { if (it == v) it.plusDays(1) else it })
                else -> y
            }
        }
        when (at) {
            WorkField.KIND -> LeavePick(s, w)
            WorkField.SHIFT -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                (s.book.planOn(r.day)?.shifts.orEmpty().filter { it.works } + listOfNotNull(r.shift)).ifEmpty { listOf(Shift.DAY, Shift.NIGHT) }.distinct().let { if (it.size == 1) (it + Shift.DAY + Shift.NIGHT).distinctBy { v -> v.label } else it }
                    .forEach { v -> KeyBox(v.label, v == r.shift, Modifier.height(48.dp)) { s.changeWork { it.copy(shift = v) } } }
            }
            WorkField.DAY, WorkField.OUT -> DayPick(s, r.day, ::moved)
            WorkField.IN -> DayPick(s, r.other ?: r.day) { v -> if (v == r.day) s.notice = Notice("쉬는 날과 다른 날을 골라 주세요") else s.changeWork { it.copy(other = v) } }
            WorkField.LAST -> DayPick(s, r.lastDay) { v -> s.changeWork { it.copy(lastDay = maxOf(it.day, v)) } }
            else -> {
                val end = at == WorkField.END
                if (r.kind == RecordKind.LEAVE) Roller((listOf(0, 60, 120, 240) + r.minutes).distinct().sorted(), r.minutes, { if (it == 0) "하루 종일" else duration(it) }) { m -> s.changeWork(true) { it.spend(m, base) } }
                when {
                    whole && !end -> T(if (r.kind == RecordKind.LEAVE) "하루를 다 쉬어요. 시간으로 쓰려면 위에서 길이를 고르세요." else "하루 종일이에요. 시각을 정하려면 위의 ‘하루 종일’을 끄세요.", 15.sp, Modifier.padding(horizontal = 20.dp, vertical = 14.dp), KeyText)
                    whole -> DayPick(s, r.lastDay) { v -> s.changeWork { it.copy(lastDay = maxOf(it.day, v)) } }
                    r.kind == RecordKind.LEAVE -> {
                        val (a, b) = leaveSpan(r, base); val low = base?.start ?: 0; val high = base?.end ?: DAY_MINUTES
                        if (end) TimeWheel(b, a + 5..maxOf(a + 5, high), "끝") { v -> s.changeWork(true) { it.copy(start = if (it.start == null && v == base?.end) null else a, minutes = v - a) } }
                        else TimeWheel(a, low..maxOf(low, high - r.minutes), "시작") { v -> s.changeWork(true) { it.copy(start = if (v + it.minutes == base?.end) null else v) } }
                    }
                    r.kind == RecordKind.OVERTIME -> {
                        val a = r.start ?: base?.end ?: 540
                        if (end) { Roller((listOf(30, 60, 90, 120, 180, 240) + r.minutes).distinct().sorted(), r.minutes, { duration(it) }) { m -> s.changeWork(true) { it.copy(minutes = m) } }
                            TimeWheel(a + r.minutes, a + 5..a + 960, "끝") { v -> s.changeWork(true) { it.copy(minutes = v - a) } } }
                        else TimeWheel(a, 0..DAY_MINUTES - 1, "시작") { v -> s.changeWork(true) { it.copy(start = v) } }
                    }
                    // 교육과 출장
                    end && r.end == null -> T("시작을 완료하면 끝나는 시각을 한 번 물어요. 지금 정하려면 ‘끝은 나중에’를 끄세요.", 15.sp, Modifier.padding(horizontal = 20.dp, vertical = 14.dp), KeyText)
                    else -> {
                        val a = r.start!!; val same = r.lastDay == r.day; val top = if (r.kind == RecordKind.TRIP) DAY_MINUTES - 1 else DAY_MINUTES
                        if (end) {
                            val b = r.end!!
                            if (same) Roller((listOf(30, 60, 90, 120, 180, 240, 480) + (b - a)).filter { it > 0 && a + it <= top }.distinct().sorted(), b - a, { duration(it) }) { m -> s.changeWork(true) { it.copy(end = a + m) } }
                            TimeWheel(b, (if (same && r.kind == RecordKind.TRAINING) a + 5 else 0)..top, "끝") { v -> s.changeWork(true) { it.copy(end = v) } }
                        } else {
                            // 하루 안이면 길이를 지키며 옮긴다
                            val length = remember(r.id) { r.end?.let { it - a }?.takeIf { it > 0 } }
                            TimeWheel(a, 0..DAY_MINUTES - 5, "시작") { v -> s.changeWork(true) { x -> x.copy(start = v, end = if (same && length != null) minOf(v + length, top) else x.end) } }
                        }
                    }
                }
            }
        }
    }
}

/** 휴가 종류. 짧은 이름만 쓸지 공무원 휴가를 다 쓸지는 근무 설정에서 정한다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeavePick(s: CalState, w: WorkDraft) {
    val r = w.record; var more by remember { mutableStateOf(false) }; val official = s.prefs.official
    @Composable fun Keys(l: List<String>, tail: @Composable () -> Unit = {}) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        l.forEach { n -> KeyBox(n, !w.free && r.name == n, Modifier.height(48.dp)) { s.work = s.work?.let { it.copy(record = it.record.named(n, it.timed), free = false, problem = null) } } }; tail()
    }
    Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
        Keys(if (official) LeaveNames.often else LeaveNames.simple) {
            if (official) KeyBox(if (more) "접기" else "더 보기", false, Modifier.height(48.dp)) { more = !more }
            KeyBox("직접 적기", w.free, Modifier.height(48.dp)) { s.work = s.work?.let { it.copy(record = it.record.copy(name = ""), free = !it.free, problem = null) } }
        }
        if (more && official) LeaveNames.groups.forEach { (g, l) -> T(g, 13.sp, Modifier.padding(top = 14.dp, bottom = 8.dp), KeyText); Keys(l) }
    }
}
