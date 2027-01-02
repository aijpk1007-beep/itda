package kr.itda.core

import java.io.DataInputStream
import java.util.zip.GZIPInputStream

/** 땅의 모양. [key]는 공용 그림 이름의 가운데(z_city1). 앞의 여섯은 ground.bin에 적힌 차례이고, 뒤의 다섯은 [Terrains.look]이 자리를 보고 나눈다 */
enum class Terrain(val key: String) { CITY("city"), RIVER("river"), MOUNT("mount"), FIELD("field"), SEA("sea"), LAKE("lake"), /** 번화가 */ METRO("metro"), /** 서해, 남해, 동해 */ WEST("west"), SOUTH("south"), EAST("east"), /** 제주의 들판과 산 */ JEJU("jeju");
    /** 이 모양의 그림이 아직 없을 때 대신 쓸 모양 */
    val kin: Terrain? get() = when (this) { LAKE -> RIVER; RIVER -> LAKE; METRO -> CITY; WEST, SOUTH, EAST -> SEA; JEJU -> FIELD; else -> null }
    val coast: Boolean get() = this == WEST || this == SOUTH || this == EAST }
/** 전국을 500m쯤으로 나눈 땅 모양. 만드는 법은 design/map/ground.py */
class Terrains(private val w0: Int, private val s0: Int, private val step: Int, private val wide: Int, private val high: Int, private val at: ByteArray) {
    /** 이 자리의 모양. 나라 밖과 먼바다는 null */
    fun at(lat: Double, lon: Double): Terrain? { val x = Math.floor((lon * 1000 - w0) / step + 1e-9).toInt(); val y = Math.floor((lat * 1000 - s0) / step + 1e-9).toInt(); return if (x !in 0 until wide || y !in 0 until high) null else Terrain.entries.getOrNull(at[y * wide + x] - 1) }
    /** [at]을 더 나눈 것: 도시는 번화가와 동네로, 바다는 서해, 남해, 동해로, 제주의 들판과 산은 제주로. [rural]은 가까운 동네가 읍이나 면인가 */
    fun look(lat: Double, lon: Double, rural: Boolean): Terrain? = when (val k = at(lat, lon)) {
        Terrain.CITY -> if (dense(lat, lon) >= if (rural) .62 else .5) Terrain.METRO else k
        Terrain.SEA -> if (jeju(lat, lon)) k else if (lon >= 129 && lat >= 35.08 || lat > 37 && lon > 128) Terrain.EAST else if (lat < 34.6 && lon > 126.5 || lat < 35.3 && lon > 126.9) Terrain.SOUTH else Terrain.WEST
        Terrain.FIELD, Terrain.MOUNT -> if (jeju(lat, lon)) Terrain.JEJU else k
        else -> k }
    private fun jeju(lat: Double, lon: Double) = lat < 33.65 && lon > 126 && lon < 127.05
    /** 둘레 3.5km의 땅 가운데 도시인 몫. 물은 세지 않는다 */
    private fun dense(lat: Double, lon: Double): Double { var land = 0; var city = 0; val s = step / 1000.0; for (y in -3..3) for (x in -3..3) when (at(lat + y * s, lon + x * s)) { Terrain.CITY -> { land++; city++ }; Terrain.MOUNT, Terrain.FIELD -> land++; else -> {} }; return city / maxOf(land, 8).toDouble() } }
fun readTerrains(b: ByteArray): Terrains = DataInputStream(GZIPInputStream(b.inputStream()).buffered()).use { i -> val w = i.readInt(); val s = i.readInt(); val k = i.readUnsignedShort(); val x = i.readUnsignedShort(); val y = i.readUnsignedShort(); Terrains(w, s, k, x, y, ByteArray(x * y).also(i::readFully)) }

/** 풍경이 입는 옷: 비에 젖은 그림(_r)과 눈 쌓인 그림(_s) */
enum class Wear(val tail: String) { WET("_r"), SNOWY("_s") }
private const val COMMON = "z_"
/** 명소가 아니라 함께 쓰는 그림인가 */
val Scene.common: Boolean get() = key.startsWith(COMMON) && name.isEmpty()
/**
 * 그 땅 모양에 맞는 공용 그림. 2km쯤마다 다른 그림이 나오고 같은 자리에서는 늘 같다. 비나 눈이 오면 그 옷이 있는 그림([dressed])을 먼저 쓴다.
 * 공용 그림을 넣지 않았으면 null
 */
fun List<Scene>.common(k: Terrain, lat: Double, lon: Double, dressed: (Scene) -> Boolean = { false }): Scene? { fun of(t: Terrain?) = if (t == null) emptyList() else filter { it.key.removePrefix(COMMON).let { n -> it.common && n.startsWith(t.key) && n.drop(t.key.length).all(Char::isDigit) } }
    val l = (if (k.coast) of(k) + of(Terrain.SEA) else of(k)).ifEmpty { of(k.kin) }.ifEmpty { return null }.let { a -> a.filter(dressed).ifEmpty { a } }.sortedBy { it.key }; val y = Math.floor(lat / .02).toInt(); val x = Math.floor(lon / .02).toInt()
    // 옆 칸과는 거의 늘 다른 그림이 되게 한다
    return l[Math.floorMod(x + y * (l.size / 2).coerceAtLeast(1), l.size)] }
