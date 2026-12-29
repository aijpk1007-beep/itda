package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime

enum class TodoRepeat(val label: String) {
    NONE("안 함"), DAILY("매일"), WEEKDAYS("평일마다"), WEEKLY("매주"), MONTHLY("매달"), DAY_SHIFT("주간마다"), NIGHT_SHIFT("야간마다"), DUTY("당번마다");
    /** [day] 다음에 돌아오는 날. 근무표가 없어 정할 수 없으면 null */
    fun after(day: LocalDate, work: WorkBook): LocalDate? = when (this) {
        NONE -> null
        DAILY -> day.plusDays(1)
        WEEKLY -> day.plusWeeks(1)
        MONTHLY -> day.plusMonths(1).let { if (day.dayOfMonth == day.lengthOfMonth()) it.withDayOfMonth(it.lengthOfMonth()) else it }
        WEEKDAYS -> generateSequence(day.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek.value < 6 }
        else -> generateSequence(day.plusDays(1)) { it.plusDays(1) }.take(400).firstOrNull { fits(it, work) }
    }
    fun fits(day: LocalDate, work: WorkBook) = when (this) { DAY_SHIFT -> work.has(day, Tone.DAY); NIGHT_SHIFT -> work.has(day, Tone.NIGHT); DUTY -> work.isDuty(day); WEEKDAYS -> day.dayOfWeek.value < 6; else -> true }
}

/** 따로 있는 할 일 하나. 한 일정 안의 차례인 flow와 다르다. 위젯, Home, 달력이 이것 하나를 함께 보인다 */
data class Todo(
    val id: String, val name: String,
    /** 날짜가 없으면 언제든 할 일 */ val day: LocalDate? = null, val time: Int? = null,
    /** 끝낸 때. null이면 아직이다 */ val done: LocalDateTime? = null,
    /** 정한 시각보다 몇 분 앞서 알릴지. null이면 알리지 않는다 */ val before: Int? = 0,
    /** '5분 뒤'로 미룬 알림. 할 일의 시각은 그대로다 */ val again: LocalDateTime? = null,
    /** 화면을 켜고 크게 울린다 */ val loud: Boolean = false,
    val repeat: TodoRepeat = TodoRepeat.NONE, val order: Long = 0,
    /** 이 할 일을 만든 것. 출장이면 "기록 번호:start"나 "기록 번호:end" */ val from: String? = null,
) {
    /** 다음에 울릴 때 */
    fun ringAt(): LocalDateTime? = if (done != null) null else again ?: if (day == null || time == null || before == null) null else day.atStartOfDay().plusMinutes((time - before).toLong())
    fun late(now: LocalDateTime): Boolean = done == null && day != null && (day < now.toLocalDate() || day == now.toLocalDate() && time != null && time < now.hour * 60 + now.minute)
}

/** 끝내거나 되돌린 결과. 되풀이되는 일은 다음 것을 함께 만든다 */
fun Todo.finish(now: LocalDateTime, work: WorkBook, id: () -> String): List<Todo> {
    if (done != null) return listOf(copy(done = null))
    val from = day ?: now.toLocalDate()
    val next = repeat.takeIf { it != TodoRepeat.NONE }?.let { r -> generateSequence(r.after(from, work)) { r.after(it, work) }.take(1000).firstOrNull { it >= now.toLocalDate() } }
    return listOfNotNull(copy(done = now, again = null, repeat = TodoRepeat.NONE), next?.let { copy(id = id(), day = it, done = null, again = null) })
}
/** 되풀이되는 일을 못 하고 날이 지났으면 다음 차례로 옮긴다. 쌓이지 않게 하려는 것이다 */
fun Todo.rolled(today: LocalDate, work: WorkBook): Todo {
    if (done != null || repeat == TodoRepeat.NONE || day == null || day >= today) return this
    return copy(day = generateSequence(day) { repeat.after(it, work) }.take(1000).firstOrNull { it >= today } ?: return this, again = null)
}

val TODO_ORDER: Comparator<Todo> = compareBy({ it.day == null }, { it.day }, { it.time ?: DAY_MINUTES }, { it.order })
/** 휴가가 만든 퇴근, 출근, 다시 근무. 때가 되면 알리기만 하고 할 일 목록에는 넣지 않는다 */
val Todo.bell: Boolean get() = from?.substringAfterLast(':') in setOf("leave", "back")
/** 위젯과 Home에 보일 것. 지난 것, 오늘 것, 다가오는 것, 날짜 없는 것 차례다 */
fun List<Todo>.open(): List<Todo> = filter { it.done == null && !it.bell }.sortedWith(TODO_ORDER)
fun List<Todo>.on(day: LocalDate): List<Todo> = filter { it.day == day }.sortedWith(TODO_ORDER)

/** 적은 글에서 알아들은 것. [name]은 날짜와 시각을 뺀 나머지다 */
data class TodoGuess(val name: String, val day: LocalDate?, val time: Int?, val repeat: TodoRepeat = TodoRepeat.NONE,
    /** 오전인지 오후인지 적지 않은 시각이다. 화면에서 고르게 한다 */ val unsure: Boolean = false, /** 날짜를 글에 적었다. 아니면 시각을 보고 어림한 날이다 */ val dated: Boolean = false) {
    val found: Boolean get() = day != null || time != null || repeat != TodoRepeat.NONE
}

object TodoText {
    private const val TAIL = "(?:까지|에)?(?=\\s)"
    private val LATER = Regex("\\s(\\d{1,3})\\s*(분|시간)\\s*(?:뒤|후)$TAIL")
    private val EVERY = Regex("\\s(매일|평일|매주|매달|주간|야간|당번)\\s*(마다)?(?=\\s)")
    private val NEAR = Regex("\\s(오늘|내일|모레|글피)$TAIL")
    private val WEEKDAY = Regex("\\s(?:(다음|이번)\\s*주\\s*)?([월화수목금토일])요일$TAIL")
    private val DATE = Regex("\\s(?:(\\d{1,2})월\\s*)?(\\d{1,2})일$TAIL")
    private val SLASH = Regex("\\s(\\d{1,2})/(\\d{1,2})$TAIL")
    private val HOUR = Regex("\\s(새벽|아침|오전|낮|점심|오후|저녁|밤)?\\s*(\\d{1,2})시\\s*(?:(반)|(\\d{1,2})분)?$TAIL")
    private val COLON = Regex("\\s(새벽|아침|오전|낮|점심|오후|저녁|밤)?\\s*(\\d{1,2}):(\\d{2})$TAIL")

    /** '모레 아침 8시 퇴근'에서 날짜와 시각을 찾아 이름에서 뺀다. [cuts]는 사용자가 정한 줄임말. [late]는 오전 오후를 적지 않은 시각에 사용자가 고른 것이고 true가 오후다 */
    fun read(text: String, now: LocalDateTime, cuts: Map<String, String> = emptyMap(), work: WorkBook = WorkBook(), late: Boolean? = null): TodoGuess {
        val today = now.toLocalDate(); val minute = now.hour * 60 + now.minute
        var day: LocalDate? = null; var time: Int? = null; var repeat = TodoRepeat.NONE; var soon = false; var unsure = false
        var t = " " + text.trim().replace(Regex("\\s+"), " ") + " "
        fun cut(r: Regex, use: (List<String>) -> Boolean) { val m = r.find(t) ?: return; if (use(m.groupValues)) t = t.replaceRange(m.range, " ") }
        cut(LATER) { g -> val at = now.plusMinutes(g[1].toLong() * if (g[2] == "분") 1 else 60); day = at.toLocalDate(); time = at.hour * 60 + at.minute; soon = true; true }
        cut(EVERY) { g ->
            val r = when (g[1]) { "매일" -> TodoRepeat.DAILY; "평일" -> TodoRepeat.WEEKDAYS; "매주" -> TodoRepeat.WEEKLY; "매달" -> TodoRepeat.MONTHLY; "주간" -> TodoRepeat.DAY_SHIFT; "야간" -> TodoRepeat.NIGHT_SHIFT; else -> TodoRepeat.DUTY }
            // '야간 준비'처럼 '마다'가 없으면 이름의 일부다
            (g[1].startsWith("매") || g[2].isNotEmpty()).also { if (it) repeat = r }
        }
        cut(NEAR) { g -> day = today.plusDays(listOf("오늘", "내일", "모레", "글피").indexOf(g[1]).toLong()); true }
        if (day == null) cut(WEEKDAY) { g ->
            val want = "월화수목금토일".indexOf(g[2]) + 1; val monday = today.minusDays(today.dayOfWeek.value - 1L)
            day = when (g[1]) { "다음" -> monday.plusDays(6L + want); "이번" -> monday.plusDays(want - 1L); else -> today.plusDays(Math.floorMod(want - today.dayOfWeek.value, 7).toLong()) }; true
        }
        fun date(month: Int?, d: Int): Boolean {
            val at = if (month != null) runCatching { LocalDate.of(today.year, month, d) }.getOrNull()?.let { if (it < today) it.plusYears(1) else it }
                else generateSequence(today.withDayOfMonth(1)) { it.plusMonths(1) }.take(13).firstNotNullOfOrNull { m -> runCatching { m.withDayOfMonth(d) }.getOrNull()?.takeIf { it >= today } }
            if (at != null) day = at
            return at != null
        }
        if (day == null) cut(DATE) { g -> date(g[1].toIntOrNull(), g[2].toInt()) }
        if (day == null) cut(SLASH) { g -> date(g[1].toInt(), g[2].toInt()) }
        fun clock(part: String, h: Int, m: Int): Boolean {
            if (h > 24 || m > 59) return false
            unsure = part.isEmpty() && h in 1..12
            val hour = when { unsure && late != null -> h % 12 + if (late) 12 else 0; part in listOf("낮", "점심", "오후", "저녁") && h < 12 -> h + 12; part == "밤" && h in 6..11 -> h + 12; part == "밤" && h == 12 -> 24; part in listOf("새벽", "아침", "오전") && h == 12 -> 0; part.isEmpty() && h in 1..6 -> h + 12; else -> h }
            time = hour % 24 * 60 + m
            if (hour == 24) day = (day ?: today).plusDays(1)
            return true
        }
        if (time == null) cut(HOUR) { g -> clock(g[1], g[2].toInt(), if (g[3].isNotEmpty()) 30 else g[4].toIntOrNull() ?: 0) }
        // 8:05처럼 쌍점으로 쓴 시각은 24시로 읽는다
        if (time == null) cut(COLON) { g -> clock(g[1].ifEmpty { "그대로" }, g[2].toInt(), g[3].toInt()) }
        var name = t.trim().replace(Regex("\\s+"), " ")
        cuts[name]?.let { name = it }
        name = name.split(' ').joinToString(" ") { cuts[it] ?: it }
        val dated = day != null
        if (day == null && repeat != TodoRepeat.NONE) day = generateSequence(today) { it.plusDays(1) }.take(400).firstOrNull { repeat.fits(it, work) && !(it == today && (time ?: DAY_MINUTES) <= minute) }
        if (day == null && time != null && !soon) day = if (time!! <= minute) today.plusDays(1) else today
        return TodoGuess(name, day, time, repeat, unsure, dated)
    }
}

/** 알림을 미루는 간격 */
enum class Later(val label: String, val minutes: Long) {
    FIVE("5분 뒤", 5), TEN("10분 뒤", 10), HALF("30분 뒤", 30), HOUR("1시간 뒤", 60), TOMORROW("내일 이 시각", 1440);
    fun from(now: LocalDateTime, t: Todo): LocalDateTime = if (this != TOMORROW) now.plusMinutes(minutes) else now.toLocalDate().plusDays(1).atStartOfDay().plusMinutes((t.time ?: (now.hour * 60 + now.minute)).toLong())
}
/** 미리 알림 */
val BEFORES = listOf(0 to "정각", 5 to "5분 전", 10 to "10분 전", 30 to "30분 전", 60 to "1시간 전")

/** 기록이 만드는 할 일. 출장은 시작과 종료 둘이다. 시간으로 쓰는 휴가는 당긴 퇴근 하나거나, 근무 사이면 시작과 다시 근무 둘, 처음이면 늦춘 출근 하나다. 이미 있으면 끝냈는지와 알림 방식을 잇는다 */
fun WorkRecord.todos(base: Shift?, old: List<Todo> = emptyList()): List<Todo> {
    fun one(key: String, name: String, day: LocalDate, time: Int?): Todo {
        val was = old.firstOrNull { it.from == "$id:$key" }
        return was?.copy(name = name, day = day, time = time, done = was.done?.takeIf { was.day == day }, again = null) ?: Todo("$id:$key", name, day, time, from = "$id:$key")
    }
    return when {
        kind == RecordKind.TRIP -> { val n = name.ifBlank { "출장" }; listOf(one("start", "$n 시작", day, start), one("end", "$n 종료", lastDay, end)) }
        kind == RecordKind.LEAVE && minutes > 0 && base?.works == true -> during(base)!!.let { (a, b) ->
            fun at(key: String, name: String, t: Int) = one(key, name, day.plusDays(Math.floorDiv(t, DAY_MINUTES).toLong()), Math.floorMod(t, DAY_MINUTES))
            when {
                a <= base.start -> listOf(at("back", "$title, 출근", b))
                b >= base.end -> listOf(at("leave", "$title, 퇴근", a))
                else -> listOf(at("leave", "${name.ifBlank { "휴가" }} 시작", a), at("back", "다시 근무", b))
            }
        }
        else -> emptyList()
    }
}
/** 달력에 따로 한 줄로 보이는 기록 */
val WorkRecord.line: Boolean get() = kind == RecordKind.TRIP || kind == RecordKind.TRAINING && start != null
/** 끝냄과 되돌림. 되돌리면 끝낼 때 만든 다음 차례를 거두고 반복을 돌려준다. 저장할 것과 지울 번호를 돌려준다 */
fun List<Todo>.toggled(t: Todo, now: LocalDateTime, work: WorkBook, id: () -> String): Pair<List<Todo>, List<String>> {
    if (t.done == null) return t.finish(now, work, id) to emptyList()
    val next = firstOrNull { it.id != t.id && it.order == t.order && it.name == t.name && it.done == null && it.repeat != TodoRepeat.NONE }
    return listOf(t.copy(done = null, repeat = next?.repeat ?: t.repeat)) to listOfNotNull(next?.id)
}
