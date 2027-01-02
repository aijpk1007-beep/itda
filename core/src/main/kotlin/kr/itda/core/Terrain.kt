package kr.itda.core

import java.io.DataInputStream
import java.util.zip.GZIPInputStream

/** 땅의 모양. [key]는 공용 그림 이름의 가운데(z_city1) */
enum class Terrain(val key: String) { CITY("city"), RIVER("river"), MOUNT("mount"), FIELD("field"), SEA("sea"), LAKE("lake");
    /** 이 모양의 그림이 아직 없을 때 대신 쓸 모양 */
    val kin: Terrain? get() = when (this) { LAKE -> RIVER; RIVER -> LAKE; else -> null } }
/** 전국을 500m쯤으로 나눈 땅 모양. 만드는 법은 design/map/ground.py */
class Terrains(private val w0: Int, private val s0: Int, private val step: Int, private val wide: Int, private val high: Int, private val at: ByteArray) {
    /** 이 자리의 모양. 나라 밖과 먼바다는 null */
    fun at(lat: Double, lon: Double): Terrain? { val x = Math.floor((lon * 1000 - w0) / step + 1e-9).toInt(); val y = Math.floor((lat * 1000 - s0) / step + 1e-9).toInt(); return if (x !in 0 until wide || y !in 0 until high) null else Terrain.entries.getOrNull(at[y * wide + x] - 1) } }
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
    val l = of(k).ifEmpty { of(k.kin) }.ifEmpty { return null }.let { a -> a.filter(dressed).ifEmpty { a } }.sortedBy { it.key }; val y = Math.floor(lat / .02).toInt(); val x = Math.floor(lon / .02).toInt()
    // 옆 칸과는 거의 늘 다른 그림이 되게 한다
    return l[Math.floorMod(x + y * (l.size / 2).coerceAtLeast(1), l.size)] }
