package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.UUID
import kr.itda.core.ALWAYS
import kr.itda.core.DAY_MINUTES
import kr.itda.core.DutyTurn
import kr.itda.core.LeaveNames
import kr.itda.core.RecordKind
import kr.itda.core.Shift
import kr.itda.core.Tone
import kr.itda.core.WorkForm
import kr.itda.core.WorkPlan
import kr.itda.core.WorkRecord
import kr.itda.core.clock
import kr.itda.core.duration
import kr.itda.core.nearDay
import kr.itda.ui.Glyph
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.home.Choice
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Sub
import kr.itda.ui.home.Title
import kr.itda.ui.tap

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }
private fun until(m: Int) = if (m >= DAY_MINUTES) "다음 날 ${clock(m % DAY_MINUTES)}" else clock(m)

/** 그날의 근무. 휴가, 대직, 교환, 교육, 출장, 초과근무를 적는다 */
@Composable
fun WorkSheet(s: CalState, x: Sheet.Work) {
    val w = s.work(x.day)
    val p = LocalPalette.current
    Title("${dateText(x.day)} ${nameOf(x.day)}요일")
    T(w?.let(::workText)?.ifEmpty { null } ?: "근무 없음", 17.sp, Modifier.padding(bottom = 10.dp), p.tone(w), FontWeight.Bold)
    w?.records.orEmpty().forEach { r -> Next(r.title + (r.during(w?.base)?.takeIf { r.kind != RecordKind.OVERTIME }?.let { (a, b) -> "  ${clock(a % DAY_MINUTES)} – ${clock(b % DAY_MINUTES)}" } ?: "")) { s.openWork(x.day, r.kind, r.id) } }
    Sub("복무 추가")
    Chips { RecordKind.entries.forEach { k -> Choice(k.label) { s.openWork(x.day, k, start = x.start, end = x.end) } } }
    if (w?.duty == true) { Spacer(Modifier.height(12.dp)); Next("당번 바꾸기") { s.sheet = null; s.settingsOpen = false; s.dayOpen = false; s.tab = 1; s.workOpen = true } }
    Spacer(Modifier.height(12.dp))
    Next("근무 형태 바꾸기") { s.sheet = null; s.dayOpen = false; s.tab = 1; s.workOpen = true }
}

/** 출장을 시작한 뒤 한 번 묻는다. 건너뛸 수 있다 */
@Composable
fun TripEnd(s: CalState, id: String) {
    val base = remember(id) { (s.minute + 9) / 10 * 10 }; var after by remember { mutableIntStateOf(120) }
    Title("출장은 언제 끝나요?")
    Chips { listOf(60, 120, 180, 240).forEach { m -> Choice(duration(m) + " 뒤", on = after == m) { after = m } } }
    var open by remember { mutableStateOf(false) }
    PickRow("종료", (if (base + after >= DAY_MINUTES) "내일 " else "") + clock((base + after) % DAY_MINUTES), open, { open = it }) { TimeWheel(base + after, base + 5..base + 1200, "종료") { after = it - base } }
    Wide("이때 알리기", Glyph.OK, false, Modifier.padding(top = 10.dp), true) { s.tripEnds(id, (base + after) % DAY_MINUTES, s.today.plusDays(((base + after) / DAY_MINUTES).toLong())) }
    Next("아직 몰라요, 건너뛰기", Glyph.CLOSE) { s.sheet = null }
}

/** 근무 설정 화면 */
@Composable
fun WorkScreen(s: CalState) {
    val p = LocalPalette.current; val now = s.book.planOn(s.today)
    var plan by remember { mutableStateOf(now) }
    var from by remember { mutableStateOf(if (s.prefs.plans.isEmpty()) ALWAYS else s.today) }
    val changed = plan != null && (plan!!.form != now?.form || plan!!.shifts != now?.shifts || plan!!.order != now?.order || plan!!.team != now.team || plan!!.on(s.today) != now.on(s.today) || at(plan!!, s.today) != at(now, s.today))
    Column(Modifier.fillMaxSize().background(p.bg).hold()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { T("근무", 20.sp, Modifier.weight(1f), weight = FontWeight.Bold) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 40.dp)) {
                Sub("형태")
                Chips {
                    WorkForm.entries.forEach { f -> Choice(f.label, on = plan?.form == f) { if (plan?.form != f) plan = WorkPlan(ALWAYS, f, plan?.team.orEmpty(), anchor = s.today) } }
                    Choice("근무 안 씀", on = plan == null || plan!!.form == null) { plan = now?.let { WorkPlan(ALWAYS, null) } }
                }
                val x = plan; val form = x?.form
                if (x != null && form != null) {
                    Help(form.hint)
                    if (form == WorkForm.CUSTOM) {
                        Sub("순서")
                        T(x.order.joinToString(" ") { x.shifts[it].short }.ifEmpty { "아래에서 하루씩 눌러 순서를 만드세요" }, 18.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
                        Chips { x.shifts.forEachIndexed { i, v -> Choice(v.label, Glyph.ADD) { if (x.order.size < 60) plan = x.copy(order = x.order + i) } }; Choice("하루 빼기", Glyph.LESS) { plan = x.copy(order = x.order.dropLast(1)) } }
                    }
                    if (form != WorkForm.OFFICE && x.order.isNotEmpty()) {
                        Sub("오늘 근무")
                        val here = at(x, s.today)
                        Chips { x.order.forEachIndexed { i, k ->
                            // 같은 근무가 이어지면 며칠째인지, 떨어져 있으면 몇 번째인지로 가른다
                            val same = x.order.indices.filter { x.order[it] == k }
                            Choice(x.shifts[k].label + if (same.size > 1) " ${same.indexOf(i) + 1}번째" else "", on = here == i) { plan = x.fitted(s.today, i) }
                        } }
                    }
                    Sub("조")
                    Chips { (listOf("") + listOf("A", "B", "C", "D", "1", "2", "3", "4")).forEach { t -> Choice(t.ifEmpty { "안 적음" }, on = x.team == t) { plan = x.copy(team = t) } } }
                    Sub("시작과 끝"); var part by remember { mutableStateOf("") }
                    x.shifts.forEachIndexed { i, v -> if (v.works && (form == WorkForm.OFFICE || i in x.order)) {
                        fun put(n: Shift) { plan = x.copy(shifts = x.shifts.toMutableList().apply { set(i, n) }) }
                        PickRow("${v.label} 시작", clock(v.start), part == "$i a", { part = if (it) "$i a" else "" }) { TimeWheel(v.start, 0..minOf(v.end, DAY_MINUTES) - 30, "${v.label} 시작") { put(v.copy(start = it)) } }
                        PickRow("${v.label} 끝", until(v.end), part == "$i b", { part = if (it) "$i b" else "" }) { TimeWheel(v.end, v.start + 30..v.start + DAY_MINUTES, "${v.label} 끝") { put(v.copy(end = it)) } }
                    } }
                    Sub("앞으로 2주")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { repeat(14) { n ->
                        val d = s.today.plusDays(n.toLong()); val v = x.on(d)
                        Column(Modifier.widthIn(min = 46.dp).clip(RoundedCornerShape(10.dp)).background(if (n == 0) p.calB else p.sf).border(1.dp, p.ln, RoundedCornerShape(10.dp)).padding(vertical = 7.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            T("${d.dayOfMonth} ${nameOf(d)}", 12.sp, color = p.dateColor(d), lines = 1); T(v?.label ?: "–", 13.5.sp, color = if (v == null || !v.works) p.mut else if (v.night) p.nightText else p.dayText, weight = FontWeight.Bold, lines = 1)
                        }
                    } }
                }
                if (changed) {
                    if (s.prefs.plans.isNotEmpty()) {
                        Sub("언제부터")
                        val next = s.today.withDayOfMonth(1).plusMonths(1)
                        Chips { listOf(ALWAYS to "지난 달력도 모두", s.today to "오늘부터", s.today.plusDays(1) to "내일부터", next to "${next.monthValue}월 1일부터").forEach { (d, n) -> Choice(n, on = from == d) { from = d } } }
                    }
                    Wide("이대로 쓰기", Glyph.OK, false, Modifier.padding(top = 14.dp), true) {
                        val put = plan!!.copy(from = from)
                        if (put.form == WorkForm.CUSTOM && put.order.isEmpty()) s.notice = Notice("순서를 하루씩 눌러 주세요")
                        else { val had = s.prefs; s.setWork(s.prefs.plans.filter { it.from < from } + put); plan = s.book.planOn(s.today); s.notice = Notice(if (put.form == null) "근무 표시를 껐어요" else "${put.name}, 달력에 채웠어요") { s.set(had); plan = s.book.planOn(s.today) } }
                    }
                }
                s.prefs.plans.filter { it.from > s.today }.forEach { f -> Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { T("${dateText(f.from)}부터 ${f.name}", 14.sp, Modifier.weight(1f), p.mut); IconTap(Glyph.TRASH, "${dateText(f.from)} 바뀜 지우기", size = 18.dp, color = p.mut) { s.setWork(s.prefs.plans - f) } } }
                if (s.book.used && !changed) Duty(s)
                Sub("휴가 이름")
                Segments(listOf(true to "공무원 휴가", false to "간단히"), s.prefs.official) { s.set(s.prefs.copy(official = it)) }
                Sub("달력의 근무 글자")
                Segments(listOf(true to "보임", false to "숨김"), s.prefs.dutyText) { s.set(s.prefs.copy(dutyText = it)) }
            }
        }
    }
}
/** 이 날이 순서의 몇 번째인지 */
private fun at(x: WorkPlan?, d: LocalDate) = x?.takeIf { it.order.isNotEmpty() }?.let { Math.floorMod(d.toEpochDay() - it.anchor.toEpochDay(), it.order.size.toLong()).toInt() }

/** 당번. 처음에는 꺼져 있다 */
@Composable
private fun Duty(s: CalState) {
    val p = LocalPalette.current; val ask = LocalAsk.current; val t = s.prefs.turn
    var swap by remember { mutableStateOf<LocalDate?>(null) }
    fun put(x: DutyTurn?) = s.setWork(s.prefs.plans, x)
    /** [tone] 근무인 앞으로의 날 */
    fun days(tone: Tone) = generateSequence(s.today) { it.plusDays(1) }.take(60).filter { s.book.base(it)?.tone == tone }.take(6).toList()
    val tones = s.book.planOn(s.today)?.let { x -> x.order.map { x.shifts[it].tone } }.orEmpty().distinct().filter { it != Tone.OFF }
    if (tones.isEmpty()) return
    val tone = t?.tone?.takeIf { it in tones } ?: if (Tone.NIGHT in tones) Tone.NIGHT else tones.last()
    Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("당번", 17.sp, weight = FontWeight.Bold); T("정한 근무 몇 번마다 한 번. 달력에 ★로 보여요", 12.5.sp, color = p.mut) }
        Segments(listOf(false to "끔", true to "켬"), t != null) { on -> put(if (on) days(tone).firstOrNull()?.let { DutyTurn(it, tone = tone) } else null) }
    }
    if (t == null) return
    if (tones.size > 1) { Sub("어느 근무에"); Chips { tones.forEach { k -> Choice(k.label, on = t.tone == k) { days(k).firstOrNull()?.let { put(t.copy(tone = k, first = it, swaps = emptyList())) } } } } }
    var turning by remember { mutableStateOf(false) }
    PickRow("몇 번마다", "${t.every}번", turning, { turning = it }) { CountWheel(t.every, 1..12, "몇 번마다", "번") { put(t.copy(every = it)) } }
    Sub("다음 당번")
    val next = s.book.duties(s.today, 6)
    Chips { days(t.tone).forEach { d -> Choice(shortDay(d), on = d == next.firstOrNull()) { put(t.copy(first = d, swaps = emptyList())) } } }
    Sub("알림")
    Chips { listOf(null to "안 함", 30 to "30분 전", 60 to "1시간 전", 120 to "2시간 전", 720 to "12시간 전").forEach { (v, n) -> Choice(n, on = t.alarm == v) { if (v != null) ask(); put(t.copy(alarm = v)) } } }
    Sub("앞으로의 당번 (누르면 다른 날과 바꿔요)")
    Chips { next.forEach { d -> Choice("★ ${shortDay(d)}", on = swap == d) { swap = if (swap == d) null else d } } }
    swap?.let { d ->
        Help("${shortDay(d)} 당번을 언제로 바꿀까요?")
        Chips {
            days(t.tone).filter { !s.book.isDuty(it) }.forEach { to -> Choice(shortDay(to)) {
                // 이미 바꿔 온 날을 다시 옮기면 처음 날에서 바로 잇는다
                val was = t.swaps.firstOrNull { it.second == d }?.first ?: d; val left = t.swaps.filter { it.second != d }
                put(t.copy(swaps = if (was == to) left else left + (was to to))); swap = null
            } }
        }
    }
    if (t.swaps.isNotEmpty()) { Sub("바꾼 당번"); t.swaps.forEach { (a, b) -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T("${shortDay(a)} → ${shortDay(b)}", 14.5.sp, Modifier.weight(1f)); IconTap(Glyph.UNDO, "${shortDay(a)} 되돌리기", size = 18.dp, color = p.mut) { put(t.copy(swaps = t.swaps - (a to b))) } } } }
}
