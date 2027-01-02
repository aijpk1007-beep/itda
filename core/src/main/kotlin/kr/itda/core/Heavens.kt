package kr.itda.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** 하늘에 뜬 것 하나. [alt]는 지평선에서 잰 높이(도), [x]는 뜰 때 0, 가장 높을 때 .5, 질 때 1이다 */
data class Orb(val alt: Double, val x: Double)
/** 해와 달의 자리. [phase]는 해에서 달까지의 각(도)이다. 0은 안 보이는 달, 90은 상현, 180은 보름, 270은 하현 */
data class Heavens(val sun: Orb, val moon: Orb, val phase: Double) {
    /** 밤의 짙기 0에서 1 */ val night: Double get() = (-sun.alt / 9).coerceIn(0.0, 1.0)
    /** 해가 뜨고 질 때의 노을 0에서 1 */ val dusk: Double get() = (1 - kotlin.math.abs(sun.alt - 1) / 8.5).coerceIn(0.0, 1.0)
}

/** 날짜와 시각, 자리만으로 셈한다(우리나라 시각). 풍경에 그리는 만큼만 정확하다: 해는 .1도, 달은 1도 안쪽 */
fun heavens(at: LocalDateTime, lat: Double, lon: Double): Heavens {
    val rad = PI / 180; val d = at.toEpochSecond(ZoneOffset.ofHours(9)) / 86400.0 - 10957.5; val tilt = 23.4397 * rad; val g = (357.5291 + .98560028 * d) * rad
    val sun = g + (1.9148 * sin(g) + .02 * sin(2 * g) + 102.9372 + 180) * rad
    val m = (134.963 + 13.064993 * d) * rad; val f = (93.272 + 13.22935 * d) * rad; val moon = (218.316 + 13.176396 * d) * rad + 6.289 * rad * sin(m); val up = 5.128 * rad * sin(f)
    fun orb(l: Double, b: Double): Orb { val dec = asin(sin(b) * cos(tilt) + cos(b) * sin(tilt) * sin(l)); val ra = atan2(sin(l) * cos(tilt) - tan(b) * sin(tilt), cos(l)); val h0 = (280.16 + 360.9856235 * d + lon) * rad - ra; val h = atan2(sin(h0), cos(h0)); val p = lat * rad
        return Orb(asin(sin(p) * sin(dec) + cos(p) * cos(dec) * cos(h)) / rad, .5 + h / (2 * acos((-tan(p) * tan(dec)).coerceIn(-1.0, 1.0)) + .06)) }
    return Heavens(orb(sun, 0.0), orb(moon, up), (((moon - sun) / rad) % 360 + 360) % 360)
}

/**
 * 풍경 그림 하나. [area]는 '경남 양산시'처럼 동네 목록의 이름, [line]은 땅이나 물이 시작하는 높이(0에서 1), [water]면 물에 해와 달이 비친다.
 * [lights]는 밤에 불이 켜지는 창 하나하나다. 왼쪽, 위, 폭, 높이. 앞에 있는 것부터 켜진다
 */
data class Scene(val key: String, val area: String, val line: Float, val water: Boolean, val lights: List<List<Float>>, /** 명소의 자리. 없으면 동네 어디서나 쓴다 */ val lat: Double? = null, val lon: Double? = null, /** 명소가 닿는 거리(km) */ val reach: Double = 2.5,
    /** 명소 이름 */ val name: String = "", /** 줄지어 선 등 */ val lamps: List<Lamps> = emptyList(), /** 도는 등대의 자리 */ val beam: Pair<Float, Float>? = null, /** 내가 넣은 그림의 파일 이름. 앱에 든 그림이면 null */ val file: String? = null,
    /** 물인 자리. 세로 50줄이고 줄마다 가로 100칸 가운데 20~67칸이다 */ val sea: List<Long> = emptyList(), /** 하늘이 없는 실내나 동굴. 해, 달, 구름, 비를 그리지 않는다 */ val inside: Boolean = false, /** 명소의 진짜 자리와 모양. 내 명소에는 없다 */ val shape: Ground? = null, /** 내가 넣은 밤 그림의 파일 이름 */ val dark: String? = null) {
    /** 물 위인가. 자리를 모르면 그렇다고 친다. 물결을 땅이나 다리에 그리지 않게 한다 */
    fun wet(x: Float, y: Float): Boolean { if (sea.isEmpty()) return true; val c = (x * 100).toInt() - 20; val r = (y * 50).toInt(); return c in 0..47 && r in sea.indices && sea[r] shr (47 - c) and 1L == 1L }
    /** 시도 */ val region: String get() = area.substringBefore(' ')
}
/** 줄지어 선 등. [color]가 없으면 빛이 무지개로 흐른다. [at]은 x, y가 번갈아 든다 */
data class Lamps(val color: Int?, val at: List<Float>)
fun readScenes(text: String): List<Scene> = text.lineSequence().filter { it.isNotBlank() && it[0] != '!' }.map { l -> val c = l.split('|'); val row = c.getOrElse(6) { "" }.split('@')
    Scene(c[0], c[1], c[2].toFloat(), c[3] == "1", c.getOrElse(4) { "" }.split(';').filter { it.isNotBlank() }.map { b -> b.split(',').map { it.toFloat() } }, name = c.getOrElse(7) { "" }, inside = c[3] == "2", sea = c.getOrElse(8) { "" }.chunked(12).filter { it.length == 12 }.map { it.toLong(16) },
        lamps = row[0].split(';').filter { ',' in it }.map { b -> val x = b.split(','); Lamps(x[0].toIntOrNull(16), x.drop(1).map { it.toFloat() }) }, beam = row.getOrNull(1)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }).let { s -> c.getOrNull(5)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size >= 2 }?.let { s.copy(lat = it[0], lon = it[1], reach = it.getOrElse(2) { s.reach }) } ?: s } }.toList()
/** 그 동네의 그림. 구, 시군, 시도 차례로 찾고 없으면 목록의 첫 그림이다 */
fun List<Scene>.at(area: String): Scene? { val w = area.split(' '); return (w.size downTo 1).firstNotNullOfOrNull { n -> val a = w.take(n).joinToString(" "); firstOrNull { it.area == a } } ?: firstOrNull() }
/**
 * 그 자리의 그림. 같은 시군구에서는 [Scene.reach] 안, 옆 시군구라도 1.2km 안이면 가장 가까운 명소가 나오고, 없으면 동네의 첫 그림이다.
 * [was]는 지금 보이는 그림. 두 명소의 가운데에서 그림이 오락가락하지 않게 조금 더 벗어나야 바뀐다
 */
fun List<Scene>.near(area: String, lat: Double, lon: Double, was: String? = null, /** 근처에 가면 그림을 보일 내 명소 */ mine: List<Scene> = emptyList()): Scene? = beside(area, lat, lon, was, mine) ?: at(area)
/** [near]에서 가까운 명소만. 없으면 null. [most]는 명소가 닿는 거리를 더 좁힐 때 쓴다 */
fun List<Scene>.beside(area: String, lat: Double, lon: Double, was: String? = null, mine: List<Scene> = emptyList(), most: Double = 99.0): Scene? =
    (this + mine).filter { it.lat != null }.map { it to it.rank(lat, lon) - if (it.key == was) .5 else 0.0 }.filter { (s, d) -> d <= if (s.area == area) minOf(s.reach, most) else 1.2 }.minWithOrNull(compareBy({ it.second }, { apart(lat, lon, it.first.lat!!, it.first.lon!!) }))?.first
/** 풍경에 다는 이름표. 앞말, 명소 이름, 거리로 나뉜다 */
data class SceneWord(val before: String, val name: String, val after: String) { override fun toString() = before + name + after }
/**
 * 풍경의 이름표. 명소에 와 있으면 이름만, [Scene.reach] 안이면 거리도, 그 동네를 지나갈 뿐이면 `수영구 명소 · 이름`이다. 거기 있는 것처럼 보이지 않게 한다.
 * [at]은 지금 있는 자리. 모르거나 이름으로 고른 동네면 null이다. [place]는 구와 동(`수영구 광안동`). 명소에 가까우면 이름 앞에, 공용 그림이면 이름 대신 적는다
 */
fun Scene.label(at: Pair<Double, Double>?, place: String = ""): SceneWord { if (common) return SceneWord("", place.ifEmpty { area.substringAfterLast(' ') }, ""); val lead = if (place.isEmpty()) "" else "$place "
    val d = if (at == null || lat == null) null else off(at.first, at.second)
    return when { d != null && d <= .3 -> SceneWord(lead, name, ""); d != null && d <= reach -> { val m = Math.round(d * 10); SceneWord(lead, name, if (m < 10) " ${m * 100}m" else " ${m / 10}.${m % 10}km") }
        area.isBlank() -> SceneWord("", name, ""); else -> SceneWord("${area.substringAfterLast(' ')} 명소 · ", name, "") } }
/** 와 있는 명소. 그림이 바뀌는 거리보다 좁게, 모양의 둘레 안(내 명소는 1km 안)에서 가장 가까운 곳이다. [kept]는 이미 가봤거나 물어본 곳 */
fun List<Scene>.here(lat: Double, lon: Double, kept: Set<String>): Scene? =
    filter { it.lat != null && it.name.isNotEmpty() }.map { it to it.rank(lat, lon) }.filter { (s, d) -> d <= (s.shape?.margin?.coerceIn(.3, 1.0) ?: minOf(s.reach, 1.0)) }.minByOrNull { it.second }?.first?.takeIf { it.key !in kept }
