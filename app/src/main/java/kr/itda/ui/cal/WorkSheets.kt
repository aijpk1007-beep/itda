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
    val w = s.work(x.day); val old = s.records.firstOrNull { it.id == x.id }
    val kind = x.kind
    if (kind != null) { RecordEditor(s, x, kind, old); return }
    val p = LocalPalette.current
    Title("${dateText(x.day)} ${nameOf(x.day)}요일")
    T(w?.let(::workText)?.ifEmpty { null } ?: "근무 없음", 17.sp, Modifier.padding(bottom = 10.dp), p.tone(w), FontWeight.Bold)
    w?.records.orEmpty().forEach { r -> Next(r.title + (r.during(w?.base)?.takeIf { r.kind != RecordKind.OVERTIME }?.let { (a, b) -> "  ${clock(a % DAY_MINUTES)} – ${clock(b % DAY_MINUTES)}" } ?: "")) { s.sheet = Sheet.Work(x.day, r.kind, r.id) } }
    Sub("복무 추가")
    Chips { RecordKind.entries.forEach { k -> Choice(k.label) { s.sheet = Sheet.Work(x.day, k, start = x.start, end = x.end) } } }
    if (w?.duty == true) { Spacer(Modifier.height(12.dp)); Next("당번 바꾸기") { s.sheet = null; s.settingsOpen = false; s.dayOpen = false; s.tab = 1; s.workOpen = true } }
    Spacer(Modifier.height(12.dp))
    Next("근무 형태 바꾸기") { s.sheet = null; s.dayOpen = false; s.tab = 1; s.workOpen = true }
}

@Composable
private fun RecordEditor(s: CalState, x: Sheet.Work, kind: RecordKind, old: WorkRecord?) {
    val p = LocalPalette.current; val ask = LocalAsk.current
    val real = (s.book.planOn(x.day)?.shifts.orEmpty().filter { it.works }).ifEmpty { listOf(Shift.DAY, Shift.NIGHT) }
    // 새벽 시간을 골랐으면 어제 시작한 밤 근무의 휴가다
    val late = kind == RecordKind.LEAVE && x.start != null && s.book.base(x.day.minusDays(1))?.let { it.works && it.end > DAY_MINUTES + x.start } == true
    val length = if (x.start != null && x.end != null) x.end - x.start else null
    var r by remember(x) {
        mutableStateOf(old ?: if (kind == RecordKind.LEAVE) WorkRecord(UUID.randomUUID().toString(), kind, if (late) x.day.minusDays(1) else x.day, start = x.start?.let { if (late) it + DAY_MINUTES else it }, minutes = length ?: 0)
        else if (kind == RecordKind.TRAINING) WorkRecord(UUID.randomUUID().toString(), kind, x.day, start = x.start, end = x.start?.let { x.end ?: minOf(it + 60, DAY_MINUTES) })
        else WorkRecord(UUID.randomUUID().toString(), kind, x.day, end = x.end?.takeIf { kind == RecordKind.TRIP && it < DAY_MINUTES }, name = x.name.takeIf { kind == RecordKind.TRIP && it != "출장" }.orEmpty(), start = if (kind == RecordKind.TRIP) x.start ?: 9 * 60 else null,
            shift = if (kind == RecordKind.COVER || kind == RecordKind.SWAP) real.first() else null, minutes = if (kind == RecordKind.OVERTIME) length ?: 60 else 0))
    }
    var more by remember { mutableStateOf(false) }
    Title("${nearDay(r.day, s.today)} ${kind.label}")
    when (kind) {
        RecordKind.LEAVE -> {
            Segments(listOf(true to "공무원 휴가", false to "간단히"), s.prefs.official, Modifier.fillMaxWidth(), true) { s.set(s.prefs.copy(official = it)) }
            Spacer(Modifier.height(10.dp))
            val base = s.book.base(r.day)?.takeIf { it.works }
            // 시간표에서 시간을 골라 왔으면 그 시간을 지킨다
            fun pick(n: String) { r = if (length != null) r.copy(name = n) else (if (n in LeaveNames.hourly) 120 else if (n == "반차") 240 else 0).let { m -> r.copy(name = n, minutes = m, start = if (m == 0) null else r.start, lastDay = if (m > 0) r.day else r.lastDay) } }
            Chips { (if (s.prefs.official) LeaveNames.often else LeaveNames.simple).forEach { n -> Choice(n, on = r.name == n) { pick(n) } }; if (s.prefs.official && !more) Choice("더 보기", Glyph.DOWN) { more = true } }
            if (more && s.prefs.official) LeaveNames.groups.forEach { (g, l) -> Sub(g); Chips { l.forEach { n -> Choice(n, on = r.name == n) { pick(n) } } } }
            Sub("직접 적기"); Input(r.name, "휴가 이름", "휴가 이름") { pick(it) }
            Spacer(Modifier.height(10.dp))
            Segments(listOf(false to "하루 종일", true to "시간으로"), r.minutes > 0, Modifier.fillMaxWidth(), true) { r = if (it) r.copy(minutes = if (r.minutes > 0) r.minutes else 120, lastDay = r.day) else r.copy(minutes = 0, start = null) }
            if (r.minutes > 0) {
                val (a, b) = r.during(base) ?: (540 to 540 + r.minutes)
                val low = base?.start ?: 0; val high = base?.end ?: DAY_MINUTES
                if (base != null) { Spacer(Modifier.height(10.dp)); Chips {
                    Choice("일찍 퇴근", on = b == base.end) { r = r.copy(start = null) }; Choice("늦게 출근", on = a == base.start) { r = r.copy(start = base.start) }
                    Choice("근무 사이", on = a != base.start && b != base.end) { r = r.copy(start = ((base.start + base.end - r.minutes) / 2 / 30 * 30).coerceIn(low, high)) }
                } }
                Stepper("시작", until(a)) { v -> r = r.copy(start = (a + v * 10).coerceIn(low, maxOf(low, high - r.minutes))) }
                Stepper("쓰는 시간", duration(r.minutes)) { v -> r = (r.minutes + v * 30).coerceIn(30, 480).let { m -> r.copy(minutes = m, start = r.start?.coerceAtMost(maxOf(low, high - m))) } }
                T("${until(a)} – ${until(b)}", 14.sp, Modifier.padding(vertical = 4.dp), p.mut)
            } else Stepper("마지막 날", shortDay(r.lastDay)) { r = r.copy(lastDay = maxOf(r.day, r.lastDay.plusDays(it.toLong()))) }
            if (r.minutes > 0 && base != null) r.during(base)?.let { (a, b) -> Help(if (a <= base.start) "${until(b)}에 출근 알림을 넣어요." else if (b >= base.end) "${until(a)}에 퇴근 알림을 넣어요." else "${until(a)}와 ${until(b)}에 알려요.") }
            if (r.name.isNotBlank()) {
                val t = Target(LeaveNames.target(r.name)); val n = s.ties(t).size
                Next(if (n > 0) "${r.name} 규정 보기" else "${r.name} 규정 문서 잇기", Glyph.TIE) { s.sheet = if (n > 0) Sheet.Ties(t) else Sheet.Attach(t) }
            }
        }
        RecordKind.COVER -> { Sub("대신 서는 근무"); Chips { real.forEach { v -> Choice(v.label, on = r.shift == v) { r = r.copy(shift = v) } } }; Help("내 근무에 더해져요.") }
        RecordKind.SWAP -> {
            val days = (1L..21L).map { r.day.plusDays(it) } ; val other = r.other ?: days.first().also { r = r.copy(other = it) }
            Help("${nearDay(r.day, s.today)} 내 근무를 빼고, 다른 날 근무를 대신 섭니다.")
            Stepper("대신 서는 날", shortDay(other)) { v -> r = r.copy(other = other.plusDays(v.toLong()).let { if (it == r.day) it.plusDays(v.toLong()) else it }) }
            T("그날 내 근무: ${s.work(other)?.text?.ifEmpty { null } ?: "없음"}", 13.5.sp, color = p.mut)
            Sub("대신 서는 근무"); Chips { real.forEach { v -> Choice(v.label, on = r.shift == v) { r = r.copy(shift = v) } } }
        }
        RecordKind.TRAINING -> {
            Input(r.name, "교육 이름", "교육 이름") { r = r.copy(name = it) }
            Spacer(Modifier.height(10.dp))
            Segments(listOf(true to "하루 종일", false to "시간 정하기"), r.start == null, Modifier.fillMaxWidth(), true) { r = if (it) r.copy(start = null, end = null) else r.copy(start = 9 * 60, end = 12 * 60) }
            r.start?.let { b -> Stepper("시작", clock(b)) { r = r.copy(start = (b + it * 10).coerceIn(0, r.end!! - 10)) }; Stepper("끝", clock(r.end!!)) { r = r.copy(end = (r.end!! + it * 10).coerceIn(b + 10, DAY_MINUTES)) } }
            if (r.start == null) Stepper("마지막 날", shortDay(r.lastDay)) { r = r.copy(lastDay = maxOf(r.day, r.lastDay.plusDays(it.toLong()))) }
        }
        RecordKind.TRIP -> {
            Input(r.name, "어디로, 무슨 일로 (비워도 돼요)", "출장 이름") { r = r.copy(name = it) }
            Stepper("출장 시작", clock(r.start ?: 540)) { r = r.copy(start = Math.floorMod((r.start ?: 540) + it * 10, DAY_MINUTES)) }
            Sub("출장 종료")
            Chips { Choice("아직 몰라요", on = r.end == null) { r = r.copy(end = null) }; Choice("시각 정하기", on = r.end != null) { r = r.copy(end = r.end ?: minOf(r.start!! + 120, DAY_MINUTES - 10)) } }
            r.end?.let { e -> Stepper("종료", clock(e)) { r = r.copy(end = Math.floorMod(e + it * 10, DAY_MINUTES)) } }
            Stepper("종료하는 날", shortDay(r.lastDay)) { r = r.copy(lastDay = maxOf(r.day, r.lastDay.plusDays(it.toLong()))) }
            Help(if (r.end == null) "시작할 때 알리고, 시작을 완료하면 끝나는 시각을 한 번 물어요." else "시작과 종료 두 번 알려요. 달력에는 한 줄로 보여요.")
        }
        RecordKind.OVERTIME -> { Stepper("시간", duration(r.minutes)) { r = r.copy(minutes = (r.minutes + it * 30).coerceIn(30, 960)) }
            if (s.work(r.day)?.works != true) (r.start ?: 540).let { a -> LaunchedStart(r.start == null) { r = r.copy(start = a) }; Stepper("시작", clock(a)) { r = r.copy(start = Math.floorMod(a + it * 10, DAY_MINUTES)) } }
            Help(if (s.work(r.day)?.works == true) "근무가 끝난 뒤에 이어서 보여요. 수당은 셈하지 않아요." else "시간만 적어요. 수당은 셈하지 않아요.") }
    }
    val wrong = s.book.problem(r) ?: if (kind == RecordKind.TRIP && r.day == r.lastDay && r.end != null && r.end!! <= r.start!!) "종료가 시작보다 빨라요" else null
    wrong?.let { T(it, 14.sp, Modifier.padding(vertical = 8.dp), p.sun, FontWeight.Medium) }
    Wide(if (old == null) "넣기" else "고치기", Glyph.OK, false, Modifier.padding(top = 10.dp), true) {
        if (kind == RecordKind.LEAVE && r.name.isBlank()) s.notice = Notice("휴가 종류를 골라 주세요") else { if (kind == RecordKind.TRIP || r.minutes > 0 && kind == RecordKind.LEAVE) ask(); s.putRecord(r) }
    }
    if (old != null) Next("기록 지우기", Glyph.TRASH) { s.dropRecord(old) }
}

/** 쉬는 날의 초과근무는 시작이 있어야 시간표에 놓인다 */
@Composable
private fun LaunchedStart(need: Boolean, put: () -> Unit) = androidx.compose.runtime.LaunchedEffect(need) { if (need) put() }

/** 출장을 시작한 뒤 한 번 묻는다. 건너뛸 수 있다 */
@Composable
fun TripEnd(s: CalState, id: String) {
    val base = remember(id) { (s.minute + 9) / 10 * 10 }; var after by remember { mutableIntStateOf(120) }
    Title("출장은 언제 끝나요?")
    Chips { listOf(60, 120, 180, 240).forEach { m -> Choice(duration(m) + " 뒤", on = after == m) { after = m } } }
    Stepper("종료", (if (base + after >= DAY_MINUTES) "내일 " else "") + clock((base + after) % DAY_MINUTES)) { after = (after + it * 10).coerceIn(10, 1200) }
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
                    Sub("시작과 끝")
                    x.shifts.forEachIndexed { i, v -> if (v.works && (form == WorkForm.OFFICE || i in x.order)) {
                        fun put(n: Shift) { plan = x.copy(shifts = x.shifts.toMutableList().apply { set(i, n) }) }
                        Stepper("${v.label} 시작", clock(v.start)) { put(v.copy(start = (v.start + it * 30).coerceIn(0, minOf(v.end, DAY_MINUTES) - 30))) }
                        Stepper("${v.label} 끝", until(v.end)) { put(v.copy(end = (v.end + it * 30).coerceIn(v.start + 30, v.start + DAY_MINUTES))) }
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
    Stepper("몇 번마다", "${t.every}번") { put(t.copy(every = (t.every + it).coerceIn(1, 12))) }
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
