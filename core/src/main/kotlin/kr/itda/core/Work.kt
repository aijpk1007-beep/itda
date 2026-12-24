package kr.itda.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 근무의 결. 달력에서 색과 글자를 정하고, "야간마다" 같은 되풀이도 이것으로 고른다 */
enum class Tone(val label: String) { DAY("주간"), EVENING("오후"), NIGHT("야간"), FULL("당직"), OFF("쉼") }

/** 근무 하나. 시각은 그날 0시부터 센 분이고, 다음 날 끝나면 1440을 넘는다 */
data class Shift(val label: String, val start: Int, val end: Int, val tone: Tone, val short: String = label.take(1)) {
    val works: Boolean get() = tone != Tone.OFF
    /** 밤을 넘기는 근무 */
    val night: Boolean get() = tone == Tone.NIGHT || tone == Tone.FULL
    val title: String get() = if (works && !label.endsWith("근무")) "${label}근무" else label
    fun encode() = listOf(label, start, end, tone.name, short).joinToString("|") { it.toString().replace(Regex("[|;/\n]"), " ") }

    companion object {
        val DAY = Shift("주간", 8 * 60, 17 * 60, Tone.DAY)
        val NIGHT = Shift("야간", 17 * 60, 32 * 60, Tone.NIGHT)
        val OFF = Shift("비번", 0, 0, Tone.OFF)
        val REST = Shift("휴무", 0, 0, Tone.OFF)
        val EVENING = Shift("오후", 14 * 60, 22 * 60, Tone.EVENING)
        val FULL = Shift("당직", 9 * 60, 33 * 60, Tone.FULL)
        fun decode(text: String): Shift? = text.split('|').takeIf { it.size == 5 }?.let { (l, s, e, t, short) ->
            Shift(l, s.toIntOrNull() ?: return null, e.toIntOrNull() ?: return null, Tone.entries.firstOrNull { it.name == t } ?: return null, short)
        }
    }
}

private val MORNING = Shift("오전", 6 * 60, 14 * 60, Tone.DAY)
private val FIRE_DAY = Shift("주간", 9 * 60, 18 * 60, Tone.DAY)
private val FIRE_NIGHT = Shift("야간", 18 * 60, 33 * 60, Tone.NIGHT)
private val LATE = Shift("야간", 22 * 60, 30 * 60, Tone.NIGHT)

/** 고를 수 있는 근무 형태. 자료로 확인한 순서만 둔다. 나머지는 직접 만든다 */
enum class WorkForm(val label: String, val hint: String, val shifts: List<Shift>, /** [shifts]의 차례 번호를 하루에 하나씩 */ val order: List<Int>) {
    OFFICE("일반근무", "평일에 일하고 주말과 공휴일에 쉼", listOf(Shift("근무", 9 * 60, 18 * 60, Tone.DAY), Shift.REST), emptyList()),
    THREE_TWO("3조 2교대", "주간, 야간, 비번", listOf(Shift.DAY, Shift.NIGHT, Shift.OFF), listOf(0, 1, 2)),
    FOUR_TWO("4조 2교대", "주간, 야간, 비번, 휴무", listOf(Shift.DAY, Shift.NIGHT, Shift.OFF, Shift.REST), listOf(0, 1, 2, 3)),
    THREE_TWO_PAIR("3조 2교대, 이틀씩", "주간 이틀, 야간 이틀, 비번 이틀", listOf(Shift.DAY, Shift.NIGHT, Shift.OFF), listOf(0, 0, 1, 1, 2, 2)),
    FOUR_THREE("4조 3교대", "오전, 오후, 야간, 휴무를 이틀씩", listOf(MORNING, Shift.EVENING, LATE, Shift.REST), listOf(0, 0, 1, 1, 2, 2, 3, 3)),
    FIRE_NINE("소방 9일", "주간 사흘 뒤 야간과 비번을 세 번", listOf(FIRE_DAY, FIRE_NIGHT, Shift.OFF), listOf(0, 0, 0, 1, 2, 1, 2, 1, 2)),
    FIRE_THREE_WEEKS("소방 21일", "주간 닷새, 비번 이틀, 야간과 당직", listOf(FIRE_DAY, FIRE_NIGHT, Shift.FULL, Shift.OFF), listOf(0, 0, 0, 0, 0, 3, 3, 1, 3, 1, 3, 1, 3, 2, 3, 1, 3, 1, 3, 2, 3)),
    ALTERNATE("격일제", "하루 일하고 하루 쉼", listOf(Shift.FULL, Shift.OFF), listOf(0, 1)),
    CUSTOM("직접 만들기", "우리 근무표 순서대로", listOf(Shift.DAY, Shift.EVENING, Shift.NIGHT, Shift.FULL, Shift.OFF, Shift.REST), listOf(0, 2, 4)),
}

/** [from]부터 따르는 근무. [anchor]는 [order]의 첫 근무인 날이다. 근무를 안 쓰는 동안은 [order]가 비고 [office]도 아니다 */
data class WorkPlan(
    val from: LocalDate, val form: WorkForm?, val team: String = "", val shifts: List<Shift> = form?.shifts.orEmpty(),
    val order: List<Int> = form?.order.orEmpty(), val anchor: LocalDate = from,
) {
    fun on(day: LocalDate): Shift? = when {
        form == null || shifts.isEmpty() -> null
        form == WorkForm.OFFICE -> if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY || Holidays.nameOf(day) != null) shifts.last() else shifts.first()
        order.isEmpty() -> null
        else -> shifts.getOrNull(order[Math.floorMod(ChronoUnit.DAYS.between(anchor, day), order.size.toLong()).toInt()])
    }
    /** [day]의 근무가 순서의 [index]번째가 되게 맞춘다 */
    fun fitted(day: LocalDate, index: Int) = copy(anchor = day.minusDays(index.toLong()))
    val name: String get() = listOfNotNull(form?.label ?: "근무 안 씀", team.takeIf { it.isNotBlank() }?.let { "${it}조" }).joinToString(" · ")

    fun encode() = listOf(from.toEpochDay(), form?.name.orEmpty(), team.replace(Regex("[|;/\n]"), " "), shifts.joinToString(";") { it.encode() }, order.joinToString(","), anchor.toEpochDay()).joinToString("/")
    companion object {
        fun decode(text: String): WorkPlan? = text.split('/').takeIf { it.size == 6 }?.let { l ->
            val shifts = l[3].split(';').mapNotNull(Shift::decode)
            WorkPlan(LocalDate.ofEpochDay(l[0].toLongOrNull() ?: return null), WorkForm.entries.firstOrNull { it.name == l[1] }, l[2], shifts,
                l[4].split(',').mapNotNull { it.toIntOrNull() }.filter { it in shifts.indices }, LocalDate.ofEpochDay(l[5].toLongOrNull() ?: return null))
        }
    }
}

/** 당번. [first]부터 [tone] 근무 [every]번마다 한 번이다. 휴가를 써도 차례는 밀리지 않는다 */
data class DutyTurn(val first: LocalDate, val every: Int = 3, val tone: Tone = Tone.NIGHT, /** 근무 시작 몇 분 전에 알릴지. null이면 알리지 않는다 */ val alarm: Int? = null,
    /** 바꾼 날. 앞의 날 대신 뒤의 날에 선다 */ val swaps: List<Pair<LocalDate, LocalDate>> = emptyList()) {
    fun encode() = listOf(first.toEpochDay(), every, tone.name, alarm ?: "", swaps.joinToString(";") { "${it.first.toEpochDay()},${it.second.toEpochDay()}" }).joinToString("/")
    companion object {
        fun decode(text: String): DutyTurn? = text.split('/').takeIf { it.size == 5 }?.let { l ->
            DutyTurn(LocalDate.ofEpochDay(l[0].toLongOrNull() ?: return null), l[1].toIntOrNull()?.coerceAtLeast(1) ?: return null, Tone.entries.firstOrNull { it.name == l[2] } ?: Tone.NIGHT, l[3].toIntOrNull(),
                l[4].split(';').mapNotNull { s -> s.split(',').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }?.let { LocalDate.ofEpochDay(it[0]) to LocalDate.ofEpochDay(it[1]) } })
        }
    }
}

/** 근무 기록의 종류 */
enum class RecordKind(val label: String) { LEAVE("휴가"), COVER("대직"), SWAP("근무 교환"), TRAINING("교육"), TRIP("출장"), OVERTIME("초과근무") }

/** 사용자가 적은 근무의 달라진 점. 날마다의 근무는 이것을 얹어 셈하고 근무표 자체는 고치지 않는다 */
data class WorkRecord(
    val id: String, val kind: RecordKind, val day: LocalDate, val lastDay: LocalDate = day,
    /** 휴가 이름, 교육이나 출장의 제목 */ val name: String = "",
    /** 대직하는 근무, 바꿔 들어가는 근무 */ val shift: Shift? = null,
    /** 근무 교환에서 내가 대신 들어가는 날 */ val other: LocalDate? = null,
    /** 시각이 있는 것(출장, 교육, 시간으로 쓰는 휴가)의 시작과 끝. null이면 하루 종일이거나 아직 모른다 */ val start: Int? = null, val end: Int? = null,
    /** 초과근무나 육아시간처럼 시간만 적는 것 */ val minutes: Int = 0,
    val note: String = "",
) {
    operator fun contains(d: LocalDate) = d in day..lastDay || kind == RecordKind.SWAP && d == other
    /** 그날 근무를 통째로 대신하는지 */
    val whole: Boolean get() = when (kind) { RecordKind.LEAVE -> minutes == 0 && start == null; RecordKind.TRAINING -> start == null; else -> false }
    val title: String get() = when (kind) {
        RecordKind.LEAVE -> name.ifBlank { "휴가" } + if (minutes > 0) " ${duration(minutes)}" else ""
        RecordKind.COVER -> "대직" + (shift?.let { " ${it.label}" } ?: "")
        RecordKind.SWAP -> "근무 교환"
        RecordKind.OVERTIME -> "초과근무 ${duration(minutes)}"
        else -> name.ifBlank { kind.label }
    }
}

/** 하루의 근무. 근무표와 기록과 당번을 합친 것 */
data class DayWork(val base: Shift?, val shifts: List<Shift>, val records: List<WorkRecord>, val duty: Boolean) {
    /** 근무를 통째로 비운 기록 */
    val away: WorkRecord? get() = records.firstOrNull { it.whole }
    val main: Shift? get() = shifts.firstOrNull { it.works } ?: if (away == null) shifts.firstOrNull() else null
    val works: Boolean get() = shifts.any { it.works }
    /** 달력 칸의 짧은 글자 */
    val label: String get() = away?.let { short(it) } ?: shifts.filter { it.works }.takeIf { it.size > 1 }?.joinToString("+") { it.short } ?: main?.label.orEmpty()
    /** '주간 → 연가'처럼 바뀐 것까지 */
    val text: String get() = listOfNotNull(
        if (away != null && base?.works == true) "${base.label} → ${away!!.title}" else away?.title ?: shifts.filter { it.works }.ifEmpty { shifts }.joinToString(" + ") { it.label }.takeIf { it.isNotEmpty() },
        "당번".takeIf { duty },
    ).joinToString(" · ")
    private fun short(r: WorkRecord) = if (r.kind == RecordKind.LEAVE) r.name.ifBlank { "휴가" }.let { if (it.length > 4) it.take(3) + "…" else it } else r.kind.label
}

/** 근무표 전부. 달력과 알림과 위젯이 함께 쓴다 */
data class WorkBook(val plans: List<WorkPlan> = emptyList(), val turn: DutyTurn? = null, val records: List<WorkRecord> = emptyList()) {
    val used: Boolean get() = plans.any { it.form != null } || records.isNotEmpty()
    fun planOn(day: LocalDate): WorkPlan? = plans.filter { it.from <= day }.maxByOrNull { it.from }
    fun base(day: LocalDate): Shift? = planOn(day)?.on(day)

    fun on(day: LocalDate): DayWork {
        val base = base(day); val mine = records.filter { day in it }
        var shifts = listOfNotNull(base)
        for (r in mine) when {
            r.whole -> shifts = shifts.filterNot { it == base }
            r.kind == RecordKind.SWAP -> { if (day == r.day) shifts = shifts.filterNot { it == base } + if (r.other == null) listOfNotNull(r.shift) else listOf(Shift.OFF); if (day == r.other) shifts = shifts.filter { it.works } + listOfNotNull(r.shift) }
        }
        shifts = shifts + mine.filter { it.kind == RecordKind.COVER }.mapNotNull { it.shift }
        return DayWork(base, shifts, mine, isDuty(day))
    }
    fun has(day: LocalDate, tone: Tone) = on(day).shifts.any { it.tone == tone }

    fun isDuty(day: LocalDate): Boolean {
        val t = turn ?: return false
        if (t.swaps.any { it.second == day }) return true
        return natural(day) && t.swaps.none { it.first == day }
    }
    /** 바꾸기 전의 차례. 근무표로만 센다 */
    private fun natural(day: LocalDate): Boolean {
        val t = turn ?: return false
        if (day < t.first || base(day)?.tone != t.tone) return false
        // 근무가 같은 순서로 되풀이되는 동안은 한 바퀴의 몫으로 건너뛰며 센다
        var n = 0; var at = t.first
        while (at < day) {
            val plan = planOn(at)
            val round = plan?.takeIf { it.form != WorkForm.OFFICE }?.order?.size ?: 0
            val stop = plans.map { it.from }.filter { it > at }.minOrNull()
            val left = ChronoUnit.DAYS.between(at, minOf(day, stop ?: day)) / maxOf(round, 1)
            if (round > 0 && left > 1) { n += (0 until round).count { base(at.plusDays(it.toLong()))?.tone == t.tone } * left.toInt(); at = at.plusDays(left * round) }
            else { if (base(at)?.tone == t.tone) n++; at = at.plusDays(1) }
        }
        return n % t.every == 0
    }
    fun duties(from: LocalDate, count: Int): List<LocalDate> = if (turn == null) emptyList() else generateSequence(from) { it.plusDays(1) }.take(400).filter(::isDuty).take(count).toList()

    /** 그날 시간표에 칠할 근무 구간. 어제 밤 근무는 오늘 아침까지 이어진다 */
    fun spans(day: LocalDate): List<ShiftSpan> = buildList {
        for (s in on(day.minusDays(1)).shifts) if (s.works && s.end > DAY_MINUTES) add(ShiftSpan(s, 0, s.end - DAY_MINUTES))
        for (s in on(day).shifts) if (s.works) add(ShiftSpan(s, s.start, minOf(s.end, DAY_MINUTES)))
    }

    /** 넣으려는 기록이 있을 수 없거나 겹치면 그 까닭. 막지 않고 알려만 준다 */
    fun problem(r: WorkRecord): String? {
        val rest = copy(records = records.filter { it.id != r.id }); val now = rest.on(r.day)
        return when (r.kind) {
            RecordKind.LEAVE, RecordKind.TRAINING -> when {
                now.away != null -> "이 날은 이미 ${now.away!!.title}이에요"
                r.kind == RecordKind.LEAVE && now.base != null && r.day == r.lastDay && !now.works -> "이 날은 ${now.base.label}이에요"
                rest.isDuty(r.day) -> "이 날은 당번이에요. 당번을 바꿔야 할 수 있어요"
                else -> null
            }
            RecordKind.COVER, RecordKind.SWAP -> {
                val at = if (r.kind == RecordKind.SWAP) r.other ?: return null else r.day; val s = r.shift ?: return null
                val around = rest.on(at).shifts.filter { it.works } + rest.on(at.minusDays(1)).shifts.filter { it.works }.map { it.copy(start = it.start - DAY_MINUTES, end = it.end - DAY_MINUTES) } + rest.on(at.plusDays(1)).shifts.filter { it.works }.map { it.copy(start = it.start + DAY_MINUTES, end = it.end + DAY_MINUTES) }
                val clash = around.filter { it != s || r.kind == RecordKind.COVER }.firstOrNull { it.start < s.end && it.end > s.start }
                when {
                    clash != null -> "내 ${clash.label} 근무와 시간이 겹쳐요"
                    around.any { it.end == s.start } && around.any { it.start == s.end } -> "앞뒤 근무와 쉬지 않고 이어져요"
                    around.any { it.end == s.start || it.start == s.end } -> "다른 근무와 바로 이어져요"
                    else -> null
                }
            }
            RecordKind.TRIP -> if (now.away != null) "이 날은 ${now.away!!.title}이에요" else null
            RecordKind.OVERTIME -> null
        }
    }
}

/** 근무를 처음 정할 때의 시작일. 지난 달도 함께 보인다 */
val ALWAYS: LocalDate = LocalDate.of(2000, 1, 1)
/** [anchor]가 주간근무인 3조 2교대 */
fun threeTwo(anchor: LocalDate) = WorkPlan(ALWAYS, WorkForm.THREE_TWO, anchor = anchor)

data class ShiftSpan(val shift: Shift, val start: Int, val end: Int)

/** 휴가 이름. '국가공무원 복무규정'의 이름을 따르고 날수는 적지 않는다(해마다 바뀌고 소속마다 다르다) */
object LeaveNames {
    val simple = listOf("휴가", "반차", "병가", "대체휴무")
    val often = listOf("연가", "저축연가", "병가", "공가", "포상휴가", "육아시간", "대체휴무")
    val groups = listOf(
        "경조사" to listOf("본인 결혼", "자녀 결혼", "조의", "배우자 출산", "입양"),
        "임신과 출산" to listOf("출산휴가", "임신검진", "임신검진 동행", "모성보호시간", "난임치료", "유산·사산휴가"),
        "돌봄과 건강" to listOf("가족돌봄휴가", "여성보건휴가", "심리안정휴가"),
        "기타" to listOf("장기재직휴가", "재해구호휴가", "수업휴가"),
    )
    /** 하루를 비우지 않고 시간으로 쓰는 것 */
    val hourly = setOf("육아시간", "모성보호시간")
    fun target(name: String) = "leave:$name"
}
