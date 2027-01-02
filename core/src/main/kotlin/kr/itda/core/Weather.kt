package kr.itda.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** 기상청 관측소 하나 */
data class Station(val id: Int, val lon: Double, val lat: Double, val name: String, val place: String = "", /** 예보구역 코드 */ val zone: String = "") {
    /** '부산 중구'처럼 짧게 */
    val area: String get() = place.split(' ').filter { it.isNotBlank() }.take(2).mapIndexed { i, w -> if (i == 0) shortCity(w) else w }.joinToString(" ").ifEmpty { name }
}
internal fun shortCity(w: String): String = mapOf("전남광주통합특별시" to "전남광주", "충청북도" to "충북", "충청남도" to "충남", "전라북도" to "전북", "전라남도" to "전남", "경상북도" to "경북", "경상남도" to "경남")[w]
    ?: listOf("특별자치도", "특별자치시", "특별시", "광역시").firstNotNullOfOrNull { e -> w.removeSuffix(e).takeIf { it != w } } ?: w.removeSuffix("도")

/** 관측소에서 잰 값. 재지 않은 것은 null이다 */
data class Measured(val at: LocalDateTime, val station: Int, val temp: Double?, val rain15: Double? = null, val rain60: Double? = null, val wet: Boolean = false, val wind: Double? = null, val gust: Double? = null, val humid: Double? = null, /** 보이는 거리(m) */ val sight: Int? = null)

/** 한 시간의 예보. [sky] 1 맑음, 3 구름 많음, 4 흐림. [fall] 0 없음, 1 비, 2 비와 눈, 3 눈 */
data class Hourly(val at: LocalDateTime, val temp: Double? = null, val sky: Int = 1, val fall: Int = 0, val chance: Int = 0, val rain: Double = 0.0, val snow: Double = 0.0, val wind: Double = 0.0, val humid: Int = 50, val bolt: Boolean = false)
/** 하루의 가장 낮은 온도와 높은 온도 */
data class DayRange(val day: LocalDate, val low: Double?, val high: Double?)
data class Forecast(val hours: List<Hourly> = emptyList(), val days: List<DayRange> = emptyList()) {
    /** 새로 받은 것을 위에 덮는다. 지난 시간의 예보는 오늘 것만 남긴다 */
    fun over(newer: Forecast, today: LocalDate): Forecast {
        val h = (hours.associateBy { it.at } + newer.hours.associate { n -> n.at to (hours.firstOrNull { it.at == n.at }?.let { o -> n.copy(temp = n.temp ?: o.temp, chance = if (n.chance < 0) o.chance else n.chance, snow = if (n.snow < 0) o.snow else n.snow) } ?: n) }).values
        val d = days.associateBy { it.day }.toMutableMap(); newer.days.forEach { n -> val o = d[n.day]; d[n.day] = DayRange(n.day, n.low ?: o?.low, n.high ?: o?.high) }
        return Forecast(h.map { it.copy(chance = maxOf(it.chance, 0), snow = maxOf(it.snow, 0.0)) }.filter { it.at.toLocalDate() >= today }.sortedBy { it.at }, d.values.filter { it.day >= today }.sortedBy { it.day })
    }
}

/** 기상청에서 받은 글을 읽는다 */
object Kma {
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMddHHmm")
    private fun time(t: String) = runCatching { LocalDateTime.parse(t.take(12), stamp) }.getOrNull()
    fun text(t: LocalDateTime): String = t.format(stamp)
    private fun lines(t: String) = t.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it[0] != '#' && it[0].isDigit() }
    private fun cells(l: String) = l.trimEnd('=', ',', ' ').split(if (',' in l) Regex("\\s*,\\s*") else Regex("\\s+"))
    private val ZONE = Regex("[12]1[A-H][0-9]{5}")
    /** 재지 못한 자리는 -50보다 작은 수로 온다 */
    private fun num(l: List<String>, i: Int) = l.getOrNull(i)?.toDoubleOrNull()?.takeIf { it > -50 }

    /** 지점 정보. 자리는 종류마다 조금씩 달라서 번호, 경도, 위도 뒤로는 한글을 찾아 읽는다 */
    fun stations(t: String): List<Station> = lines(t).mapNotNull { l ->
        val c = l.split(Regex("\\s+")); val id = c[0].toIntOrNull() ?: return@mapNotNull null
        val lon = c.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 120.0..135.0 } ?: return@mapNotNull null; val lat = c.getOrNull(2)?.toDoubleOrNull()?.takeIf { it in 30.0..44.0 } ?: return@mapNotNull null
        val at = c.indexOfFirst { w -> w.any { it in '가'..'힣' } }; if (at < 0) return@mapNotNull null
        val rest = c.drop(at + 1); val from = rest.indexOfFirst { w -> w.any { it in '가'..'힣' } }
        Station(id, lon, lat, c[at], if (from < 0) "" else rest.drop(from).filter { w -> w.any { it in '가'..'힣' } }.joinToString(" "), rest.firstOrNull { ZONE.matches(it) }.orEmpty())
    }.distinctBy { it.id }.toList()

    /** 매분 자료: 시각, 지점, 풍향, 풍속, 돌풍 풍향, 돌풍, 10분 풍향, 10분 풍속, 기온, 강수 감지, 15분, 60분, 12시간, 하루 강수, 습도 */
    fun measured(t: String): List<Measured> = lines(t).mapNotNull { l -> val c = cells(l); val at = time(c[0]) ?: return@mapNotNull null; val id = c.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
        Measured(at, id, num(c, 8), num(c, 10)?.takeIf { it >= 0 }, num(c, 11)?.takeIf { it >= 0 }, num(c, 9) == 1.0, num(c, 7)?.takeIf { it >= 0 }, num(c, 5)?.takeIf { it >= 0 }, num(c, 14)?.takeIf { it >= 0 }) }.toList()
    /** 시정 자료에서 그 지점의 10분 평균 거리 */
    fun sight(t: String, station: Int): Int? = lines(t).map(::cells).lastOrNull { it.getOrNull(1)?.toIntOrNull() == station }?.let { num(it, 6)?.toInt()?.takeIf { v -> v > 0 } }

    /** 위도와 경도가 든 5km 칸. 이 두 수만 기상청에 보낸다 */
    fun cell(lat: Double, lon: Double): Pair<Int, Int> {
        val d = PI / 180; val re = 6371.00877 / 5.0; val a = 30.0 * d; val b = 60.0 * d
        val sn = ln(cos(a) / cos(b)) / ln(tan(PI * .25 + b * .5) / tan(PI * .25 + a * .5)); val sf = tan(PI * .25 + a * .5).pow(sn) * cos(a) / sn
        val ro = re * sf / tan(PI * .25 + 38.0 * d * .5).pow(sn); val ra = re * sf / tan(PI * .25 + lat * d * .5).pow(sn)
        var th = (lon - 126.0) * d; if (th > PI) th -= 2 * PI; if (th < -PI) th += 2 * PI; th *= sn
        return floor(ra * sin(th) + 43 + .5).toInt() to floor(ro - ra * cos(th) + 136 + .5).toInt()
    }
    /** 지금 받을 수 있는 가장 새로운 단기예보와 초단기예보의 발표 시각 */
    fun shortBase(now: LocalDateTime): LocalDateTime { val t = now.minusMinutes(12); val h = (t.hour - 2).floorDiv(3) * 3 + 2; return t.toLocalDate().atStartOfDay().plusHours(h.toLong()) }
    fun nearBase(now: LocalDateTime): LocalDateTime = now.minusMinutes(76).withMinute(30).withSecond(0).withNano(0)

    /** "1mm 미만", "30.0~50.0mm", "강수없음"처럼 온다 */
    private fun amount(v: String): Double = when { v.isBlank() || "없음" in v || v == "-" || v == "0" -> 0.0; "미만" in v -> .5; else -> Regex("[0-9.]+").find(v)?.value?.toDoubleOrNull()?.takeIf { it < 900 } ?: 0.0 }
    /** 예보의 한 묶음은 안에 다른 묶음이 없는 납작한 꼴이다 */
    fun forecast(json: String, near: Boolean = false): Forecast? {
        val by = LinkedHashMap<LocalDateTime, MutableMap<String, String>>(); val field = Regex("\"(\\w+)\"\\s*:\\s*(?:\"([^\"]*)\"|(-?[0-9.]+))")
        for (m in Regex("\\{[^{}]*\"category\"[^{}]*\\}").findAll(json)) {
            val f = field.findAll(m.value).associate { it.groupValues[1] to it.groupValues[2].ifEmpty { it.groupValues[3] } }
            val at = time((f["fcstDate"] ?: continue) + (f["fcstTime"] ?: continue)) ?: continue; by.getOrPut(at) { HashMap() }[f["category"] ?: continue] = f["fcstValue"] ?: continue
        }
        if (by.isEmpty()) return null
        fun Map<String, String>.d(k: String) = get(k)?.toDoubleOrNull()?.takeIf { abs(it) < 900 }
        val hours = by.mapNotNull { (at, v) -> val temp = v.d("TMP") ?: v.d("T1H") ?: return@mapNotNull null
            val fall = when (v["PTY"]?.toIntOrNull() ?: 0) { 1, 4, 5 -> 1; 2, 6 -> 2; 3, 7 -> 3; else -> 0 }
            Hourly(at, temp, v["SKY"]?.toIntOrNull() ?: 1, fall, v["POP"]?.toIntOrNull() ?: if (near) -1 else 0, amount(v["PCP"] ?: v["RN1"].orEmpty()), if (near) -1.0 else amount(v["SNO"].orEmpty()), v.d("WSD") ?: 0.0, v["REH"]?.toIntOrNull() ?: 50, (v.d("LGT") ?: 0.0) > 0) }
        val days = by.keys.map { it.toLocalDate() }.distinct().mapNotNull { d -> val l = by.filterKeys { it.toLocalDate() == d }.values; val lo = l.firstNotNullOfOrNull { it.d("TMN") }; val hi = l.firstNotNullOfOrNull { it.d("TMX") }; if (lo == null && hi == null) null else DayRange(d, lo, hi) }
        return Forecast(hours, days)
    }
}

/** 두 곳의 거리(km) */
fun apart(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double { val d = PI / 180; val c = sin(aLat * d) * sin(bLat * d) + cos(aLat * d) * cos(bLat * d) * cos((aLon - bLon) * d); return 6371 * acos(c.coerceIn(-1.0, 1.0)) }
/** 온도를 잰 관측소 가운데 가장 가까운 곳 */
fun nearest(lat: Double, lon: Double, stations: List<Station>, all: List<Measured>): Pair<Station, Measured>? {
    val last = all.filter { it.temp != null }.groupBy { it.station }.mapValues { (_, l) -> l.maxBy { it.at } }
    return stations.filter { it.id in last }.minByOrNull { apart(lat, lon, it.lat, it.lon) }?.let { it to last.getValue(it.id) }
}

/** 몸으로 느끼는 온도. 여름은 습도, 겨울은 바람을 센다 */
fun feels(temp: Double, humid: Double, windMs: Double, month: Int): Double = when {
    month in 5..9 && temp >= 25 -> { val w = temp * atan(.151977 * sqrt(humid + 8.313659)) + atan(temp + humid) - atan(humid - 1.67633) + .00391838 * humid.pow(1.5) * atan(.023101 * humid) - 4.686035; -.2442 + .55399 * w + .45535 * temp - .0022 * w * w + .00278 * w * temp + 3.0 }
    temp <= 10 && windMs >= 1.3 -> { val v = (windMs * 3.6).pow(.16); 13.12 + .6215 * temp - 11.37 * v + .3965 * v * temp }
    else -> temp
}
/** 해가 뜨고 지는 시각(그날 0시부터의 분, 우리나라 시각) */
fun sunTimes(d: LocalDate, lat: Double, lon: Double): Pair<Int, Int> {
    val g = 2 * PI / 365 * (d.dayOfYear - 1); val eq = 229.18 * (.000075 + .001868 * cos(g) - .032077 * sin(g) - .014615 * cos(2 * g) - .040849 * sin(2 * g))
    val dec = .006918 - .399912 * cos(g) + .070257 * sin(g) - .006758 * cos(2 * g) + .000907 * sin(2 * g) - .002697 * cos(3 * g) + .00148 * sin(3 * g); val r = PI / 180
    val ha = acos((cos(90.833 * r) / (cos(lat * r) * cos(dec)) - tan(lat * r) * tan(dec)).coerceIn(-1.0, 1.0)) / r; val noon = 720 - 4 * lon - eq + 540
    return (noon - 4 * ha).roundToInt() to (noon + 4 * ha).roundToInt()
}

/** 날씨의 갈래. [say]는 특별한 날에만 있다 */
enum class Sky(val label: String, val say: String? = null, val tint: Long = 0) {
    SUN("맑음"), CLOUD("구름"), RAIN("비"), SNOW("눈"), NIGHT("맑은 밤"), FOG("안개"), THUNDER("천둥번개"),
    HEAT("무척 더움", "푹푹 쪄요", 0xFFCF3D1F), COLD("무척 추움", "꽁꽁 얼어요", 0xFF1C6FC0), POUR("세찬 비", "비가 쏟아져요", 0xFF1F63AD), HEAVY("많은 눈", "눈이 펑펑 와요", 0xFF3772B3), WIND("센 바람", "바람이 거세요", 0xFF2B6F8F),
}
/** 그림 하나를 고르는 때 */
enum class Moment { /** 출근 전 */ BEFORE, /** 근무 중 */ ON, /** 퇴근 뒤 */ AFTER, /** 쉬는 날 */ OFF, /** 근무를 쓰지 않거나 그 밖의 때 */ FREE }

/** 온종일의 날씨를 보고 지금의 그림과 말을 정한다 */
class WeatherNow(val now: LocalDateTime, val lat: Double, val lon: Double, val forecast: Forecast, val measured: Measured?, private val book: WorkBook, private val holiday: Boolean = false, /** 어제의 가장 낮은 온도 */ private val lastLow: Double? = null) {
    val today: LocalDate = now.toLocalDate(); private val minute = now.hour * 60 + now.minute
    private val hour: Hourly? = forecast.hours.lastOrNull { it.at <= now && Duration.between(it.at, now).toMinutes() < 180 } ?: forecast.hours.firstOrNull { it.at > now && Duration.between(now, it.at).toMinutes() < 120 }
    /** 잰 지 한 시간 반이 지나면 예보를 쓴다 */
    val fresh: Measured? = measured?.takeIf { it.temp != null && Duration.between(it.at, now).toMinutes() in -10..90 }
    val temp: Double? = fresh?.temp ?: hour?.temp
    private val wind = maxOf(fresh?.wind ?: hour?.wind ?: 0.0, 0.0); private val gust = fresh?.gust ?: 0.0
    val feel: Double? = temp?.let { feels(it, fresh?.humid ?: hour?.humid?.toDouble() ?: 50.0, wind, now.monthValue) }
    private val sun = sunTimes(today, lat, lon); val dark: Boolean = minute < sun.first || minute >= sun.second
    private val ahead = forecast.hours.filter { it.at > now }
    val rainHour: Double = maxOf(fresh?.rain60 ?: 0.0, if ((hour?.fall ?: 0) in 1..2) hour!!.rain else 0.0)
    private val falling: Int = if (fresh != null && (fresh.wet || (fresh.rain15 ?: 0.0) > 0)) (hour?.fall?.takeIf { it > 0 } ?: if ((temp ?: 9.0) <= 1) 3 else 1) else if (fresh != null && (fresh.rain15 != null)) (if (hour?.fall == 3) 3 else 0) else hour?.fall ?: 0
    /** 하늘이 구름에 덮였다 */ val overcast: Boolean = (hour?.sky ?: 1) >= 4
    private val past = forecast.hours.filter { it.at <= now }
    /** 오늘 온 눈과 앞으로 올 눈(cm) */ val snowToday: Double = past.filter { it.at.toLocalDate() == today }.sumOf { it.snow }; val snowNext: Double = ahead.take(12).sumOf { it.snow }
    val low: Double? = range(today)?.low; val high: Double? = range(today)?.high
    fun range(d: LocalDate): DayRange? {
        val h = forecast.hours.filter { it.at.toLocalDate() == d }.mapNotNull { it.temp }; val r = forecast.days.firstOrNull { it.day == d }; if (h.isEmpty() && r == null) return null; val t = if (d == today) temp else null
        return DayRange(d, listOfNotNull(r?.low ?: h.minOrNull(), t).minOrNull(), listOfNotNull(r?.high ?: h.maxOrNull(), t).maxOrNull())
    }
    private val drop = lastLow != null && low != null && lastLow - low >= 10 && low <= 3

    val sky: Sky = when {
        hour?.bolt == true -> Sky.THUNDER
        falling in 1..2 && rainHour >= 20 -> Sky.POUR
        falling == 3 && snowToday + snowNext >= 5 || falling == 0 && snowToday >= 5 && snowNext < 1 && (temp ?: 9.0) <= 3 -> Sky.HEAVY
        wind >= 14 || gust >= 20 -> Sky.WIND
        (feel ?: 0.0) >= 33 -> Sky.HEAT
        (temp ?: 9.0) <= -12 || (feel ?: 9.0) <= -15 || drop && (temp ?: 9.0) <= 0 -> Sky.COLD
        falling == 3 || falling == 0 && past.takeLast(3).any { it.fall == 3 && it.snow > 0 } && (temp ?: 9.0) <= 2 -> Sky.SNOW
        falling > 0 || soon -> Sky.RAIN
        (fresh?.sight ?: 99999) < 1000 -> Sky.FOG
        dark && (hour?.sky ?: 1) < 4 -> Sky.NIGHT
        (hour?.sky ?: 1) >= 3 -> Sky.CLOUD
        else -> Sky.SUN
    }
    /** 풍경이 입을 옷. 비가 오면 젖고, 눈이 오거나 오늘 눈이 쌓일 만큼 왔으면 눈에 덮인다. 올 것이라는 예보만으로는 입지 않는다 */
    val wear: Wear? = when { falling == 3 || snowToday >= 1 && falling == 0 && (temp ?: 9.0) <= 2 -> Wear.SNOWY; falling > 0 || rainHour > 0 && (fresh?.rain15 ?: 0.0) > 0 -> Wear.WET; else -> null }
    /** 두 시간 안에 비가 온다 */
    private val soon: Boolean get() = falling == 0 && ahead.take(2).any { it.fall in 1..2 && Duration.between(now, it.at).toMinutes() <= 120 }

    private val duty = book.nowOn(today, minute); private val mine = book.on(today)
    /** 오늘과 내일에 시작하거나 끝나는 근무. 시각은 오늘 0시부터 센다 */
    private fun shifts(d: LocalDate, move: Int) = book.spans(d).filter { !it.off && it.record?.whole != true }.map { it.start + move to it.end + move }
    private val turns: List<Pair<Int, Int>> = if (!book.used) emptyList() else (shifts(today, 0) + shifts(today.plusDays(1), DAY_MINUTES)).sortedBy { it.first }.fold(ArrayList()) { l, x -> if (l.isNotEmpty() && l.last().second >= x.first) l[l.lastIndex] = l.last().first to maxOf(l.last().second, x.second) else l += x; l }
    private val toStart = turns.firstOrNull { it.first > minute }?.first?.minus(minute); private val sinceEnd = turns.lastOrNull { it.second <= minute }?.second?.let { minute - it }
    val moment: Moment = when { !book.used -> if (holiday) Moment.OFF else Moment.FREE; duty != null -> Moment.ON; toStart != null && toStart <= 240 -> Moment.BEFORE; sinceEnd != null && mine.away == null && sinceEnd <= (if (mine.works) 360 else 180) -> Moment.AFTER; !mine.works || mine.away != null -> Moment.OFF; else -> Moment.FREE }
    private val commute = listOfNotNull(toStart, sinceEnd, duty?.end?.minus(minute)).any { it in 0..60 }

    /** 상황에 맞는 그림의 이름. 급한 것부터 고르고, 상황이 바뀔 때만 바뀐다 */
    val picture: String = when (sky) {
        Sky.SUN -> if (abs(minute - sun.first) <= 40 || abs(minute - sun.second) <= 40) "빛 번짐" else if ((temp ?: 0.0) >= 28) "이글이글" else if (moment == Moment.OFF) "선글라스" else "쨍한 빛살"
        Sky.CLOUD -> if (!dark && ahead.take(3).any { it.sky == 1 && it.fall == 0 }) "종이비행기" else if (moment == Moment.OFF) "구름 양" else if (!dark && (hour?.sky ?: 4) == 3) "해와 구름" else "포개진 구름"
        Sky.RAIN -> if (soon) "접은 우산" else if (moment == Moment.ON) "빗물 흐르는 창" else if (moment == Moment.OFF) "연잎 쓴 개구리" else "비구름"
        Sky.SNOW -> if (falling == 0) "눈 덮인 나무" else if (moment == Moment.BEFORE) "벙어리장갑" else if (moment == Moment.OFF) "스노볼" else "눈구름"
        Sky.NIGHT -> if (duty != null) "부엉이" else when (Lunar.of(today)?.day ?: 8) { in 14..17 -> "보름달"; in 4..13, in 18..26 -> "초승달과 별"; else -> "별똥별" }
        Sky.FOG -> if (dark) "안개 등대" else if (now.hour < 10) "안개 속 해" else "안개 낀 산"
        Sky.THUNDER -> if (falling > 0) "번쩍" else "번개 구름"
        Sky.HEAT -> if (dark) "도는 선풍기" else if (moment == Moment.OFF && (holiday || mine.away != null)) "바닷가 파라솔" else if (high != null && temp != null && temp >= high - .3) "녹는 아이스바" else when (moment) { Moment.ON -> "얼음물 한 컵"; Moment.AFTER -> "팥빙수"; Moment.OFF -> "수박 한 조각"; else -> "녹는 아이스바" }
        Sky.COLD -> when { moment == Moment.BEFORE -> "떠는 펭귄"; dark -> "따뜻한 코코아"; moment == Moment.AFTER -> "김 나는 어묵"; drop && now.hour < 12 -> "언 온도계"; moment == Moment.OFF -> "붕어빵"; else -> "얼음에 갇힌 해" }
        Sky.POUR -> when { rainHour >= 30 -> "양동이로 붓듯"; commute -> "우산에 후두둑"; moment == Moment.OFF -> "비 맞는 오리"; ahead.take(8).count { it.fall in 1..2 } >= 6 -> "떠가는 종이배"; else -> "양동이로 붓듯" }
        Sky.HEAVY -> when { falling == 0 -> "눈 치우는 삽"; moment == Moment.BEFORE -> "눈 덮인 차"; moment == Moment.OFF || dark -> "눈 쌓인 집"; else -> "큰 눈송이" }
        Sky.WIND -> when { falling > 0 -> "뒤집힌 우산"; moment == Moment.BEFORE -> "날아가는 모자"; moment == Moment.ON -> "펄럭이는 빨래"; moment == Moment.AFTER -> "바람개비"; moment == Moment.OFF && !dark && (hour?.sky ?: 4) < 4 -> "연"; else -> "휘는 나무" }
    }
    /** 시간마다와 이번 주에 쓰는 작은 그림 */
    fun plain(h: Hourly): String { val m = h.at.hour * 60; val night = m < sun.first || m >= sun.second; return when { h.bolt -> "번개 구름"; h.fall in 1..2 -> "비구름"; h.fall == 3 -> "눈구름"; h.sky >= 4 -> "포개진 구름"; night -> "초승달과 별"; h.sky == 3 -> "해와 구름"; else -> "쨍한 빛살" } }
    /** 하루를 대표하는 날씨: 비와 눈이 오면 그것, 아니면 낮의 하늘 */
    fun plain(d: LocalDate): Hourly? { val l = forecast.hours.filter { it.at.toLocalDate() == d }; if (l.isEmpty()) return null; val day = l.filter { it.at.hour in 6..20 }.ifEmpty { l }
        val noon = day.minBy { abs(it.at.hour - 12) }.copy(at = d.atTime(12, 0), bolt = false); val wet = l.filter { it.fall > 0 }
        return noon.copy(fall = if (wet.size >= 2) wet.groupingBy { it.fall }.eachCount().maxBy { it.value }.key else 0, sky = day.map { it.sky }.sorted()[day.size / 2], chance = l.maxOf { it.chance }) }

    private fun hourAt(m: Int) = forecast.hours.minByOrNull { abs(Duration.between(it.at, today.atStartOfDay().plusMinutes(m.toLong())).toMinutes()) }?.takeIf { abs(Duration.between(it.at, today.atStartOfDay().plusMinutes(m.toLong())).toMinutes()) <= 90 }
    /** 다음에 집을 나서거나 들어오는 때 */
    private val go: Triple<String, Int, Hourly>? = run {
        val t = when { duty != null -> "퇴근하는" to (turns.firstOrNull { minute in it.first until it.second }?.second ?: duty.end); toStart != null -> "출근하는" to minute + toStart; else -> null } ?: return@run null
        hourAt(t.second)?.let { Triple((if (t.second >= DAY_MINUTES) "내일 " else "") + t.first + " " + clock(t.second % DAY_MINUTES), t.second, it) }
    }
    private fun look(h: Hourly) = when { h.fall in 1..2 -> "비가 오고"; h.fall == 3 -> "눈이 오고"; h.sky >= 4 -> "흐리고"; h.sky == 3 -> "구름이 많고"; else -> "맑고" }
    /** 자세히 보기의 한 문장 */
    val line: List<Said> = buildList {
        fun s(t: String) { add(Said(t)) }; fun b(t: String) { add(Said(t, true)) }
        fun way(dry: Boolean) { val (name, _, h) = go ?: ahead.firstOrNull { it.at.hour == 18 && it.at.toLocalDate() == today }?.let { Triple("저녁", 0, it) } ?: return
            if (h.fall > 0 || h.chance >= 60) { s("${name}에 "); b("${if (h.fall == 3) "눈이" else "비가"} 올 확률이 ${maxOf(h.chance, 0)}%"); s("예요."); s(if (h.fall == 3) " 길이 미끄러울 수 있어요." else " 우산을 챙기세요.") }
            else { s("${name}에는 "); b("${look(h)} ${deg(h.temp)}"); s("예요."); if (dry && ahead.takeWhile { it.at.toLocalDate() == today }.none { it.fall > 0 || it.chance >= 40 }) s(" 비 걱정은 없어요.") } }
        when (sky) {
            Sky.HEAT -> { b("체감 ${deg(feel)}"); s("예요. "); val l = forecast.hours.filter { it.at.toLocalDate() == today && feels(it.temp ?: 0.0, it.humid.toDouble(), it.wind, now.monthValue) >= 33 }
                s(if (l.size >= 2 && l.last().at > now) "${l.first().at.hour}시부터 ${l.last().at.hour}시까지는 바깥일을 줄이고 물을 자주 드세요." else "물을 자주 드세요.") }
            Sky.COLD -> { b("체감 ${deg(feel)}"); s("예요. 두껍게 입으세요."); if ((low ?: 0.0) <= -10) s(" 수도가 얼 수 있어요.") }
            Sky.POUR -> { b("한 시간에 ${rainHour.roundToInt()}mm"); s("가 와요. "); way(false) }
            Sky.HEAVY -> { if (snowNext >= 1) { b("앞으로 ${snowNext.roundToInt()}cm"); s(" 더 와요. ") }; way(false) }
            Sky.WIND -> { b("1초에 ${maxOf(wind, if (wind < 14) gust else 0.0).roundToInt()}m"); s("로 불어요. 날아갈 물건을 묶어 두세요.") }
            Sky.THUNDER -> { b("번개"); s("가 칠 수 있어요. 트인 곳은 피하세요. "); way(false) }
            Sky.FOG -> { b("${((fresh?.sight ?: 0) / 10) * 10}m"); s("까지만 보여요. 운전할 때 조심하세요. "); way(false) }
            else -> way(true)
        }
    }
    companion object { fun deg(t: Double?) = if (t == null) "–" else "${t.roundToInt()}°" }
}
/** 받아 둔 날씨를 글로 담고 되돌린다 */
fun Forecast.pack(): String = (hours.joinToString("\n") { "h,${Kma.text(it.at)},${it.temp ?: ""},${it.sky},${it.fall},${it.chance},${it.rain},${it.snow},${it.wind},${it.humid},${if (it.bolt) 1 else 0}" } + "\n" + days.joinToString("\n") { "d,${it.day},${it.low ?: ""},${it.high ?: ""}" })
fun unpackForecast(t: String): Forecast { val l = t.lines().map { it.split(',') }; val f = DateTimeFormatter.ofPattern("yyyyMMddHHmm")
    return Forecast(l.mapNotNull { c -> runCatching { if (c[0] != "h") null else Hourly(LocalDateTime.parse(c[1], f), c[2].toDoubleOrNull(), c[3].toInt(), c[4].toInt(), c[5].toInt(), c[6].toDouble(), c[7].toDouble(), c[8].toDouble(), c[9].toInt(), c[10] == "1") }.getOrNull() },
        l.mapNotNull { c -> runCatching { if (c[0] != "d") null else DayRange(LocalDate.parse(c[1]), c[2].toDoubleOrNull(), c[3].toDoubleOrNull()) }.getOrNull() }) }
