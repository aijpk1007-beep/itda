package kr.itda.core

import java.time.LocalDate
import java.time.LocalDateTime

/** 기상특보 하나. [level] 1 예비, 2 주의보, 3 경보, 4 중대경보 */
data class Alert(/** 한파, 호우처럼 */ val kind: String, val level: Int, /** 특보구역의 이름 */ val zone: String, val up: String, val from: LocalDateTime?) {
    val title: String get() = kind + when (level) { 1 -> " 예비특보"; 3 -> "경보"; 4 -> " 중대경보"; else -> "주의보" }
    /** '한파주의보', 시작 전이면 '내일 21:00부터' */
    fun since(now: LocalDateTime): String? { val f = from ?: return null; if (f <= now) return null; val d = f.toLocalDate(); val day = when (d) { now.toLocalDate() -> "오늘"; now.toLocalDate().plusDays(1) -> "내일"; else -> "${d.dayOfMonth}일" }
        // 예비특보의 시각은 '밤(21~24시)'을 23:59처럼 적는다
        return if (f.minute >= 58) "$day ${part(f)}" else "$day ${clock(f.hour * 60 + f.minute)}부터" }
    private fun part(f: LocalDateTime) = if (f.minute == 58) when { f.hour < 6 -> "새벽"; f.hour < 12 -> "오전"; f.hour < 18 -> "오후"; else -> "밤" } else when (f.hour / 3) { 0, 1 -> "새벽"; 2 -> "아침"; 3 -> "오전"; 4 -> "낮"; 5 -> "늦은 오후"; 6 -> "저녁"; else -> "밤" }
}

/** 중기예보의 하루: 온도와 하늘 */
data class FarDay(val day: LocalDate, val low: Double?, val high: Double?, /** 날씨가 더 궂은 쪽 */ val sky: Hourly?)

private val KINDS = mapOf("W" to "강풍", "R" to "호우", "C" to "한파", "D" to "건조", "O" to "해일", "N" to "지진해일", "V" to "풍랑", "T" to "태풍", "S" to "대설", "Y" to "황사", "H" to "폭염", "F" to "안개")

/** 특보현황(신규). 한 줄에 상위 코드, 상위 이름, 코드, 이름, 발표, 발효, 종류, 수준, 명령, 해제 예고가 온다. 풀린 것은 뺀다 */
fun Kma.alerts(t: String): List<Alert> = t.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it[0] != '#' }.mapNotNull { l ->
    val c = l.trimEnd('=').split(if (',' in l) Regex(",") else Regex("\\s+")).map { it.trim() }; if (c.size < 9 || !c[2].startsWith("L")) return@mapNotNull null
    val what = KINDS[c[6]] ?: c[6].takeIf { w -> w.any { it in '가'..'힣' } } ?: return@mapNotNull null; if ("해제" in c[8] && "예고" !in c[8] || c[8] == "3") return@mapNotNull null
    val level = when { "예비" in c[7] || c[7] == "1" -> 1; "중대" in c[7] || c[7] == "4" -> 4; "경보" in c[7] || c[7] == "3" -> 3; "주의" in c[7] || c[7] == "2" -> 2; else -> return@mapNotNull null }
    Alert(what.removeSuffix("주의보").removeSuffix("경보"), level, c[3], c[1], runCatching { LocalDateTime.of(c[5].substring(0, 4).toInt(), c[5].substring(4, 6).toInt(), c[5].substring(6, 8).toInt(), c[5].substring(8, 10).toInt(), c[5].substring(10, 12).toInt()) }.getOrNull())
}.toList()

/** '경남 양산시'에 내린 특보만. 부산처럼 나뉜 곳은 어느 쪽인지 알 수 없어 구역 이름을 [Alert.zone]에 남긴다. 같은 종류는 가장 센 것 하나 */
fun List<Alert>.at(area: String): List<Alert> { val w = area.split(' '); val city = w[0]; val own = w.getOrNull(1).orEmpty(); val stem = own.removeSuffix("시").removeSuffix("군").removeSuffix("구").ifEmpty { own }
    val metro = own.isEmpty() || own.endsWith("구") && city !in PROVINCES; val head = if (metro) city.removePrefix("전남") else stem
    fun same(up: String): Boolean { val u = shortUp(up); return u == "전국" || u == city || metro && u.startsWith(head) || city == "전남광주" && (u == "전남" || u == "광주") || own == "군위군" && u == "경북" }
    return mapNotNull { a -> val z = shortUp(a.zone); val whole = z == city || a.zone == own || a.zone == stem || metro && z == head
        when { !same(a.up) && !(whole && z == city) -> null; whole -> a.copy(zone = ""); a.zone.startsWith(head) -> a; else -> null } }
        .groupBy { it.kind }.map { (_, l) -> val top = l.maxOf { it.level }; val same = l.filter { it.level == top }; val o = same.firstOrNull { it.zone.isEmpty() } ?: same.first(); if (o.zone.isEmpty()) o else o.copy(zone = same.map { it.zone }.distinct().joinToString(", ")) }.sortedByDescending { it.level } }
private val PROVINCES = setOf("경기", "강원", "충북", "충남", "전북", "전남", "경북", "경남", "제주")
private fun shortUp(w: String) = when (w) { "전북자치도" -> "전북"; "강원자치도" -> "강원"; else -> shortCity(w) }

/** 중기예보를 받을 수 있는 가장 새로운 발표 시각. 하루 두 번, 6시와 18시 */
fun Kma.farBase(now: LocalDateTime): LocalDateTime { val t = now.minusMinutes(40); val d = t.toLocalDate().atStartOfDay(); return if (t.hour >= 18) d.plusHours(18) else if (t.hour >= 6) d.plusHours(6) else d.minusHours(6) }
/** 온도를 묻는 구역이 든 넓은 구역(하늘과 비를 묻는 곳) */
fun Kma.farLand(zone: String): String? = when (zone.drop(2).take(1)) { "A", "B" -> "11B00000"; "C" -> if (zone.getOrNull(3) == '1') "11C10000" else "11C20000"; "D" -> if (zone.getOrNull(3) == '1') "11D10000" else "11D20000"
    "F" -> if (zone.getOrNull(3) == '1') "11F10000" else "11F20000"; "G" -> "11G00000"; "E" -> "11H10000"; "H" -> if (zone.getOrNull(3) == '1') "11H10000" else "11H20000"; else -> null }

private val one = Regex("\"(\\w+)\"\\s*:\\s*(?:\"([^\"]*)\"|(-?[0-9.]+))")
private fun fields(t: String) = one.findAll(t).associate { it.groupValues[1] to it.groupValues[2].ifEmpty { it.groupValues[3] } }
/** 온도와 하늘을 날마다 묶는다. [base]는 발표 시각이고, 칸의 번호는 발표한 날부터 센 날이다. 온도가 없으면 null */
fun Kma.far(heat: String, land: String?, base: LocalDateTime): List<FarDay>? { val h = fields(heat); val s = land?.let(::fields).orEmpty(); val from = base.toLocalDate()
    return (3..10).mapNotNull { n -> val lo = h["taMin$n"]?.toDoubleOrNull(); val hi = h["taMax$n"]?.toDoubleOrNull(); if (lo == null || hi == null || hi < lo) return@mapNotNull null; val d = from.plusDays(n.toLong())
        val say = listOf("Am", "Pm", "").mapNotNull { p -> s["wf$n$p"]?.takeIf { it.isNotBlank() }?.let { w -> Hourly(d.atTime(12, 0), null, when { "흐" in w -> 4; "구름" in w -> 3; else -> 1 }, when { "비/눈" in w || "눈/비" in w -> 2; "눈" in w -> 3; "비" in w || "소나기" in w -> 1; else -> 0 }, s["rnSt$n$p"]?.toIntOrNull() ?: /* 알 수 없다 */ -1) } }
        FarDay(d, lo, hi, say.maxWithOrNull(compareBy({ it.fall > 0 }, { it.chance }, { it.sky }))?.copy(chance = say.maxOf { it.chance })) }.ifEmpty { null } }
/** 기기에 적어 두는 꼴 */
fun List<FarDay>.packFar(): String = joinToString("\n") { "${it.day}|${it.low}|${it.high}|${it.sky?.sky ?: ""}|${it.sky?.fall ?: ""}|${it.sky?.chance ?: ""}" }
fun unpackFar(t: String): List<FarDay> = t.lines().mapNotNull { l -> runCatching { val c = l.split('|'); val d = LocalDate.parse(c[0]); FarDay(d, c[1].toDoubleOrNull(), c[2].toDoubleOrNull(), c[3].toIntOrNull()?.let { Hourly(d.atTime(12, 0), null, it, c[4].toInt(), c[5].toInt()) }) }.getOrNull() }
